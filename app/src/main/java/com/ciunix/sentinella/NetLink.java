package com.ciunix.sentinella;

import android.content.Context;

import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Il telecomando di un apparecchio della rete di casa: cerca un modo di comandarlo fra quelli che
 * l'app conosce (Dialects), si collega e manda un tasto per ogni tocco. I pulsanti fatti dalla
 * persona (NetCommand) funzionano anche se nessun modo va bene. Parla solo con l'indirizzo
 * dell'apparecchio, e solo dal Wi-Fi.
 */
class NetLink extends RemoteLink {

    private static final int MAX_WAITING = 8;

    private final NetworkScanner.Device device;
    private final Dialect.Memory memory;
    private final AtomicInteger queued = new AtomicInteger();

    // Solo per la pagina: i modi trovati, e quello in uso
    List<String> ways = new ArrayList<String>();
    int way = 0;

    // Solo sul thread a parte
    private Link link = null;
    private InetAddress address = null;
    /** Si chiudono da un altro thread, l'unico modo di interrompere un'attesa. */
    private volatile List<Dialects.Found> found = new ArrayList<Dialects.Found>();
    private volatile Dialect dialect = null;
    /** Vero da quando si è usato un modo: per tornarci se ne prende uno nuovo. */
    private boolean used = false;

    NetLink(Context context, NetworkScanner.Device device, Dialect.Memory memory, Lang lang,
            Watcher watcher) {
        super(context, lang, "sentinella-remote", watcher);
        this.device = device;
        this.memory = memory;
    }

    /** Un lavoro che parla con la rete: se non riesce il collegamento è caduto. */
    private abstract class Task implements Runnable {
        abstract void work() throws IOException;

        @Override
        public void run() {
            if (over) {
                return;
            }
            try {
                work();
            } catch (IOException error) {
                failed();
            } catch (RuntimeException error) {
                // Una risposta scritta apposta per far danni non deve far chiudere l'app
                failed();
            }
        }

        void failed() {
            show(State.SILENT, "");
        }
    }

    @Override
    void begin() {
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                look();
            }
        });
    }

    /** Solo il Wi-Fi: mai i dati mobili. Il laboratorio ci mette la rete del PC. */
    Link link() {
        return Inspector.wifiLink(context);
    }

    private void look() throws IOException {
        link = link();
        if (link == null || device.ip.isEmpty()) {
            show(State.UNAVAILABLE, "");
            return;
        }
        InetAddress there = link.resolve(device.ip);
        List<Dialects.Found> all = Dialects.find(new Dialect.Target(link, there, memory));
        found = all;
        if (over) {
            closeAll();
            return;
        }
        // Il router può aver dato l'indirizzo a un altro: i comandi sono per il suo, non per chi
        // adesso sta lì. Le domande appena fatte hanno rinfrescato l'elenco dei vicini
        String now = NetworkScanner.neighbours().get(device.ip);
        if (now != null && RadioRules.isMac(device.mac) && !now.equalsIgnoreCase(device.mac)) {
            show(State.CLOSED, lang.pick("A questo indirizzo adesso risponde un altro "
                + "apparecchio. Rifai un controllo della rete, poi riprova.",
                "Another device now answers at this address. Check the network again, then try "
                + "again."));
            return;
        }
        address = there;
        final List<String> names = new ArrayList<String>();
        for (Dialects.Found one : all) {
            names.add(one.dialect.name(lang));
        }
        show(new Update() {
            @Override
            void apply() {
                open = true;
                ways = names;
            }
        });
        if (names.isEmpty()) {
            show(State.CLOSED, lang.pick("Sulla rete di casa non risponde a nessuno dei modi che "
                + "conosco. Molti apparecchi, e quasi tutti i climatizzatori, prendono comandi "
                + "solo dai server del produttore: per quelli serve la sua app. Se conosci i suoi "
                + "comandi puoi farti un pulsante.",
                "On the home network it answers none of the ways I know. Many devices, and almost "
                + "all air conditioners, only take commands from their maker's servers: those "
                + "need the maker's app. If you know its commands you can make your own button."));
            return;
        }
        use(0);
    }

    private void use(final int index) throws IOException {
        Dialects.Found one = found.get(index);
        if (used) {
            Dialect fresh = Dialects.find(one.number, new Dialect.Target(link, address, memory));
            if (fresh == null) {
                throw new IOException("Non risponde più");
            }
            one.dialect = fresh;
        }
        used = true;
        dialect = one.dialect;
        final Dialect chosen = dialect;
        if (over) {
            closeLater(chosen);
            return;
        }
        show(new Update() {
            @Override
            void apply() {
                way = index;
                title = chosen.name(lang);
                keys = new ArrayList<RemoteKey>();
                state = State.CONNECTING;
                words = "";
            }
        });
        follow(dialect.open(new Dialect.Prompt() {
            @Override
            public void onConsent() {
                show(State.CONSENT, "");
            }
        }));
    }

    /** Che cosa fare dopo open() o enter(). */
    private void follow(Dialect.Reply reply) {
        if (reply == Dialect.Reply.CODE) {
            show(State.CODE, "");
        } else if (reply == Dialect.Reply.REFUSED) {
            show(State.REFUSED, "");
        } else {
            refresh();
        }
    }

    /** Tasti e stato possono cambiare a ogni comando. */
    private void refresh() {
        final List<RemoteKey> accepted = new ArrayList<RemoteKey>(dialect.keys());
        final String says = dialect.state(lang);
        show(new Update() {
            @Override
            void apply() {
                keys = accepted;
                state = State.READY;
                words = says;
            }
        });
    }

    /** Passa a un altro dei modi trovati. */
    void choose(final int index) {
        // Un open() che aspetta un sì sullo schermo non deve bloccare la scelta
        closeLater(dialect);
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                use(index);
            }
        });
    }

    @Override
    void press(final RemoteKey key) {
        if (queued.get() >= MAX_WAITING) {
            report(Result.FAILED, "");
            return;
        }
        queued.incrementAndGet();
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                queued.decrementAndGet();
                Dialect.Reply reply = dialect.press(key);
                if (reply == Dialect.Reply.DONE) {
                    report(Result.DONE, "");
                } else if (reply == Dialect.Reply.SENT) {
                    report(Result.SENT, "");
                } else {
                    // Può dirlo lui, o chi gli parla: un grado in più mentre deumidifica
                    report(Result.REFUSED, lang.pick("adesso l'apparecchio non lo permette",
                        "the device does not allow it right now"));
                }
                refresh();
            }

            @Override
            void failed() {
                report(Result.UNKNOWN, "");
                // Ciò che aspettava dietro a un comando caduto non deve partire più tardi
                worker.removeCallbacksAndMessages(null);
                queued.set(0);
                show(State.LOST, "");
            }
        });
    }

    @Override
    void enter(final String code) {
        show(State.CONNECTING, "");
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                Dialect.Reply reply = dialect.enter(code);
                if (reply == Dialect.Reply.REFUSED) {
                    // Di solito è un errore nello scrivere: il codice è ancora sullo schermo
                    show(State.CODE, lang.pick("Non è questo: guardalo di nuovo. Se sullo "
                        + "schermo non c'è più, tocca «Riprova» per averne un altro.",
                        "That is not it: look at it again. If it is no longer on the screen, "
                        + "tap “Try again” to get another one."));
                } else {
                    follow(reply);
                }
            }
        });
    }

    @Override
    void send(final String target, final byte[] code) {
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                NetCommand command = NetCommand.of(target);
                if (command == null || address == null) {
                    report(Result.FAILED, "");
                    return;
                }
                NetCommand.Answer answer = command.send(link, address, code);
                if (answer.refused) {
                    report(Result.REFUSED, lang.pick("l'apparecchio ha risposto ",
                        "the device answered ") + answer.status);
                } else if (answer.status > 0) {
                    report(Result.DONE, "");
                } else {
                    report(Result.SENT, "");
                }
                if (answer.value.length > 0) {
                    heard(answer.value, false);
                }
            }

            @Override
            void failed() {
                report(Result.FAILED, "");
            }
        });
    }

    /** Il segnale che sveglia un apparecchio spento: nessuno risponde, si riprova a cercarlo. */
    void wake() {
        worker.post(new Task() {
            @Override
            void work() throws IOException {
                if (link == null) {
                    throw new IOException("Senza Wi-Fi");
                }
                NetCommand.wake(link, device.mac);
                report(Result.SENT, "");
            }

            @Override
            void failed() {
                report(Result.FAILED, "");
            }
        });
    }

    @Override
    void finish() {
        worker.removeCallbacksAndMessages(null);
        closeAll();
        quit();
    }

    private void closeAll() {
        for (Dialects.Found one : found) {
            closeLater(one.dialect);
        }
    }

    /** Chiudere una connessione cifrata scrive in rete, e dal thread grafico non si può. */
    private static void closeLater(final Dialect old) {
        if (old == null) {
            return;
        }
        new Thread("sentinella-close") {
            @Override
            public void run() {
                old.close();
            }
        }.start();
    }
}
