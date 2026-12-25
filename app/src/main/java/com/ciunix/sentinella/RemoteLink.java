package com.ciunix.sentinella;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Un apparecchio della persona da comandare, visto dalla pagina del telecomando: a che punto è il
 * collegamento, che cosa accetta, com'è andato l'ultimo comando. Come ci si arriva lo sa chi lo
 * estende: BleLink e SerialLink per il Bluetooth, NetLink per la rete di casa.
 *
 * Un tocco, un comando: se non arriva non riparte da solo, nemmeno dopo essersi ricollegati. Il
 * lavoro sta su un thread a parte; i campi li cambia solo il thread grafico, poco prima di
 * avvisare chi guarda. Ogni oggetto si usa una volta sola: per riprovare se ne crea un altro.
 */
abstract class RemoteLink {

    /** A che punto è il collegamento. */
    enum State {
        CONNECTING,
        /** Sullo schermo dell'apparecchio c'è una domanda: aspetto che qualcuno dica di sì. */
        CONSENT,
        /** Sullo schermo dell'apparecchio c'è un codice da scrivere qui. */
        CODE,
        /** Si può comandare. */
        READY,
        /** Era pronto, poi il collegamento è caduto. */
        LOST,
        /** Non risponde: è spento, lontano, o occupato con un altro telefono. */
        SILENT,
        /** Ha detto di no, o la persona non ha dato il permesso. */
        REFUSED,
        /** Da qui non si comanda: perché lo dice words. */
        CLOSED,
        /** Bluetooth o Wi-Fi spenti, o un permesso tolto. */
        UNAVAILABLE
    }

    /** Com'è andato un comando, o una lettura. */
    enum Result {
        /** L'apparecchio ha confermato. */
        DONE,
        /** Spedito: questa funzione non dà conferme. */
        SENT,
        /** L'apparecchio ha detto di no: perché lo dice words. */
        REFUSED,
        /** Il collegamento è caduto intanto: non si sa se è arrivato. */
        UNKNOWN,
        /** Non è partito. */
        FAILED
    }

    /** Sempre sul thread grafico, e mai più dopo leave(). */
    interface Watcher {
        /** Il collegamento o ciò che l'apparecchio accetta è cambiato. */
        void onState();

        void onResult(Result result, String words);

        /** L'apparecchio ha detto qualcosa. asked: era la lettura chiesta da read(). */
        void onHeard(byte[] value, boolean asked);
    }

    private static final int MAX_WAITING = 8;
    /**
     * Quanto un tocco può aspettare dietro a un altro. Oltre, chi l'ha dato non se l'aspetta più:
     * un cancello si aprirebbe da solo.
     */
    private static final long PATIENCE_MS = 5000L;

    /** Quello in corso in tutta l'app, oppure null. Si scrive solo dal thread grafico. */
    private static volatile RemoteLink current = null;

    final Context context;
    final Lang lang;
    private Watcher watcher;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread;
    /** Il lavoro in fila, sul thread a parte. */
    Handler worker;
    /** Vero quando è finita: ciò che arriva dopo non conta più. */
    volatile boolean over = false;
    private final AtomicInteger waiting = new AtomicInteger();
    /** Cambia quando un comando non riesce: i tocchi dati prima non partono più. */
    private volatile int round = 0;

    // Ciò che la pagina disegna
    State state = State.CONNECTING;
    String words = "";
    /** Come si presenta ciò che si comanda: "TV Samsung". Vuoto se non lo dice. */
    String title = "";
    /** Funzioni a cui un pulsante fatto dalla persona può parlare. */
    List<BleRules.Function> functions = new ArrayList<BleRules.Function>();
    List<BleRules.Ready> ready = new ArrayList<BleRules.Ready>();
    /** Tasti già pronti. */
    List<RemoteKey> keys = new ArrayList<RemoteKey>();
    /** Vero se i pulsanti fatti dalla persona possono partire. */
    boolean open = false;
    /** Misure dello standard da mostrare: batteria, temperatura... */
    List<BleRules.Function> senses = new ArrayList<BleRules.Function>();
    /** «Quando lo lascio lontano», null se l'apparecchio non lo offre. */
    BleRules.Function far = null;
    /** Il nome dell'apparecchio, se accetta che lo si cambi; null se no. */
    BleRules.Function rename = null;
    /** L'ultimo valore letto o detto da ogni funzione, per target. */
    final Map<String, byte[]> values = new HashMap<String, byte[]>();

    RemoteLink(Context context, Lang lang, String threadName, Watcher watcher) {
        this.context = context.getApplicationContext();
        this.lang = lang;
        this.watcher = watcher;
        this.thread = new HandlerThread(threadName);
    }

    /** Vero mentre la pagina di un telecomando è aperta: intanto la radio serve lì. */
    static boolean isBusy() {
        return current != null;
    }

    /** Comincia. Dal thread grafico, una volta sola. */
    final void start() {
        if (current != null) {
            current.leave();
        }
        current = this;
        thread.start();
        worker = new Handler(thread.getLooper());
        begin();
    }

    /** Chi guardava se ne va: si chiude tutto, e ciò che era in attesa non parte più. */
    final void leave() {
        watcher = null;
        main.removeCallbacksAndMessages(null);
        if (current == this) {
            current = null;
        }
        if (!over) {
            over = true;
            finish();
        }
    }

    // ---------------------------------------------------------------- per chi estende

    /** Il primo passo, dal thread grafico: di solito mette in fila il collegamento. */
    abstract void begin();

    /** Chiude il collegamento, e alla fine chiama quit(). Dal thread grafico, una volta sola. */
    abstract void finish();

    /** Manda un codice a una funzione, una volta sola. */
    abstract void send(String target, byte[] code);

    /** Legge il valore di una funzione, se si lascia leggere. */
    void read(BleRules.Function function) {
    }

    /** Preme un tasto già pronto. */
    void press(RemoteKey key) {
    }

    /** Il codice letto sullo schermo dell'apparecchio, quando lo stato è CODE. */
    void enter(String code) {
    }

    final void quit() {
        thread.quitSafely();
    }

    /** Mette in fila il comando di un tocco. Dal thread grafico. */
    final void queue(final Runnable command) {
        if (waiting.get() >= MAX_WAITING) {
            report(Result.FAILED, "");
            return;
        }
        waiting.incrementAndGet();
        final int mine = round;
        final long tapped = SystemClock.elapsedRealtime();
        worker.post(new Runnable() {
            @Override
            public void run() {
                waiting.decrementAndGet();
                if (over || mine != round) {
                    return;
                }
                if (isLate(tapped)) {
                    reportLate();
                } else {
                    command.run();
                }
            }
        });
    }

    /** Vero se un tocco dato allora ha aspettato troppo: non deve più partire. */
    static boolean isLate(long tapped) {
        return SystemClock.elapsedRealtime() - tapped > PATIENCE_MS;
    }

    final void reportLate() {
        report(Result.FAILED, lang.pick("Aveva aspettato troppo dietro a un altro tocco.",
            "It had waited too long behind another tap."));
    }

    /** Vero se c'è già un altro tocco in fila. */
    final boolean hasWaiting() {
        return waiting.get() > 0;
    }

    /**
     * Un comando non è riuscito: ciò che aspettava dietro non deve partire più tardi, da solo. Dal
     * thread a parte.
     */
    final void forget() {
        round = round + 1;
    }

    /** Aggiorna i campi sul thread grafico, se c'è ancora chi guarda. */
    abstract class Update implements Runnable {
        abstract void apply();

        @Override
        public void run() {
            if (watcher != null) {
                apply();
                watcher.onState();
            }
        }
    }

    final void show(Update update) {
        main.post(update);
    }

    final void show(final State newState, final String newWords) {
        main.post(new Update() {
            @Override
            void apply() {
                state = newState;
                words = newWords;
            }
        });
    }

    final void report(final Result result, final String why) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (watcher != null) {
                    watcher.onResult(result, why);
                }
            }
        });
    }

    final void heard(final byte[] value, final boolean asked) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (watcher != null) {
                    watcher.onHeard(value, asked);
                }
            }
        });
    }
}
