package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Percorso dal telefono a un apparecchio della rete locale, a salti: chiede al `ping` del sistema
 * di fermarsi dopo 1, 2, 3 passaggi e guarda chi risponde. Solo verso la rete locale: la
 * promessa dell'app è che nulla esce da lì.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Trace {

    /** Fa un ping con un certo numero massimo di passaggi e ne restituisce l'uscita, o null. */
    public interface Pinger {
        String ping(String ip, int ttl);
    }

    /** Un passaggio del percorso. */
    public static class Hop {
        /** Numero del passaggio, da 1. */
        public final int ttl;
        /** Chi ha risposto; vuoto se nessuno. */
        public final String ip;
        /** Tempo di risposta in millisecondi; negativo se non si sa. */
        public final double ms;
        /** Vero se ha risposto proprio l'apparecchio cercato. */
        public final boolean target;
        /** Nome noto dal censimento: lo mette chi mostra il percorso. */
        public String name = "";

        Hop(int ttl, String ip, double ms, boolean target) {
            this.ttl = ttl;
            this.ip = ip;
            this.ms = ms;
            this.target = target;
        }
    }

    /** Che cosa vuol dire il percorso. */
    public enum Meaning { DIRECT, ROUTER_BETWEEN, SILENT, CANCELLED }

    public static final int MAX_HOPS = 8;
    private static final int MAX_OUTPUT = 4096;

    public final String ip;
    public final List<Hop> hops = new ArrayList<Hop>();
    public Meaning meaning = Meaning.SILENT;
    /** Distanza dell'apparecchio dichiarata dalla sua risposta (TTL), 0 se non si sa. */
    public int replyTtl = 0;

    private volatile boolean cancelled = false;

    Trace(String ip) {
        this.ip = ip;
    }

    /** Ferma il percorso al più presto: il passaggio in corso finisce da solo. */
    public void cancel() {
        cancelled = true;
    }

    /** Riceve un passaggio appena trovato. */
    public interface HopListener {
        void onHop(Hop hop);
    }

    /** Percorre i passaggi verso ip, fino all'apparecchio o a MAX_HOPS. */
    public static Trace run(String ip, Pinger pinger, HopListener listener) {
        Trace trace = new Trace(ip);
        trace.walk(pinger, listener);
        return trace;
    }

    void walk(Pinger pinger, HopListener listener) {
        int silent = 0;
        for (int ttl = 1; ttl <= MAX_HOPS && !cancelled; ttl++) {
            Hop hop = parse(ttl, ip, pinger.ping(ip, ttl));
            hops.add(hop);
            if (listener != null) {
                listener.onHop(hop);
            }
            if (hop.target) {
                if (ttl == 1) {
                    meaning = Meaning.DIRECT;
                } else {
                    meaning = Meaning.ROUTER_BETWEEN;
                }
                return;
            }
            if (hop.ip.isEmpty()) {
                silent = silent + 1;
                // Tre passaggi muti di fila: inutile insistere
                if (silent >= 3) {
                    break;
                }
            } else {
                silent = 0;
            }
        }
        if (cancelled) {
            meaning = Meaning.CANCELLED;
        } else {
            meaning = Meaning.SILENT;
        }
    }

    /**
     * Legge l'uscita di un ping. Accetta solo indirizzi IPv4 scritti per intero: l'uscita può
     * contenere ciò che un apparecchio ostile ha messo nel suo nome.
     */
    static Hop parse(int ttl, String target, String output) {
        if (output == null) {
            return new Hop(ttl, "", -1, false);
        }
        String text = output;
        if (text.length() > MAX_OUTPUT) {
            text = text.substring(0, MAX_OUTPUT);
        }
        for (String line : text.split("\n")) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.startsWith("from ") && (lower.contains("exceeded")
                    || lower.contains("time to live"))) {
                String ip = firstAddress(line.substring(5));
                if (!ip.isEmpty()) {
                    return new Hop(ttl, ip, -1, ip.equals(target));
                }
            }
            int bytes = lower.indexOf(" bytes from ");
            if (bytes > 0) {
                String ip = firstAddress(line.substring(bytes + 12));
                if (!ip.isEmpty()) {
                    return new Hop(ttl, ip, number(lower, "time="), ip.equals(target));
                }
            }
        }
        return new Hop(ttl, "", -1, false);
    }

    /** Il TTL della risposta di un ping riuscito, 0 se manca. */
    static int replyTtl(String output) {
        if (output == null) {
            return 0;
        }
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.length() > MAX_OUTPUT) {
            lower = lower.substring(0, MAX_OUTPUT);
        }
        double value = number(lower, "ttl=");
        if (value < 1 || value > 255) {
            return 0;
        }
        return (int) value;
    }

    /** Tempo della risposta di un ping riuscito in millisecondi, negativo se manca. */
    static double replyTime(String output) {
        if (output == null) {
            return -1;
        }
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.length() > MAX_OUTPUT) {
            lower = lower.substring(0, MAX_OUTPUT);
        }
        if (lower.indexOf(" bytes from ") < 0) {
            return -1;
        }
        return number(lower, "time=");
    }

    /** Primo indirizzo IPv4 completo all'inizio del testo, ripulito da ":" e parentesi. */
    private static String firstAddress(String text) {
        String word = text.trim();
        int space = word.indexOf(' ');
        if (space > 0) {
            word = word.substring(0, space);
        }
        word = word.replace(":", "").replace("(", "").replace(")", "");
        if (!word.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
            return "";
        }
        for (String part : word.split("\\.")) {
            if (Integer.parseInt(part) > 255) {
                return "";
            }
        }
        return word;
    }

    private static double number(String lower, String key) {
        int at = lower.indexOf(key);
        if (at < 0) {
            return -1;
        }
        int from = at + key.length();
        int to = from;
        while (to < lower.length() && to - from < 12
                && (Character.isDigit(lower.charAt(to)) || lower.charAt(to) == '.')) {
            to = to + 1;
        }
        try {
            return Double.parseDouble(lower.substring(from, to));
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    /** Che cosa vuol dire il percorso, in parole. */
    public String explain(Lang lang) {
        if (meaning == Meaning.DIRECT) {
            return lang.pick("È nella stessa rete: nessun altro apparecchio in mezzo.",
                "It is on the same network: no other device in between.");
        }
        if (meaning == Meaning.ROUTER_BETWEEN) {
            return lang.pick("C'è un altro router in mezzo: l'apparecchio sta in una rete "
                + "vicina, raggiunta passando da lì.",
                "There is another router in between: the device is on a nearby network, "
                + "reached through it.");
        }
        if (meaning == Meaning.CANCELLED) {
            return lang.pick("Percorso fermato.", "Route stopped.");
        }
        return lang.pick("Non risponde: non si può dire. Molti apparecchi ignorano il ping.",
            "No answer: it cannot be told. Many devices ignore ping.");
    }

    /** Tipo di sistema che di solito parte da quel TTL: un'ipotesi, non una prova. */
    static String systemOf(int ttl, Lang lang) {
        if (ttl <= 0) {
            return "";
        }
        if (ttl <= 64) {
            return lang.pick("di solito Linux, Android, iOS o macOS",
                "usually Linux, Android, iOS or macOS");
        }
        if (ttl <= 128) {
            return lang.pick("di solito Windows", "usually Windows");
        }
        return lang.pick("di solito un apparecchio di rete o un sistema embedded",
            "usually a network appliance or an embedded system");
    }

    // ---------------------------------------------------------------- ping del sistema

    /**
     * Il ping del sistema. Un processo figlio non eredita il legame del processo al Wi-Fi:
     * con -I e l'indirizzo del telefono nel Wi-Fi il sistema sceglie la rete da quell'indirizzo.
     * source vuoto: lascia scegliere al sistema.
     */
    public static Pinger system(final String source) {
        return new Pinger() {
            @Override
            public String ping(String ip, int ttl) {
                if (!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
                    return null;
                }
                List<String> command = new ArrayList<String>();
                command.add("ping");
                command.add("-n");
                command.add("-c");
                command.add("1");
                command.add("-W");
                command.add("1");
                command.add("-t");
                command.add(String.valueOf(ttl));
                if (source != null && source.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
                    command.add("-I");
                    command.add(source);
                }
                command.add(ip);
                return runCommand(command);
            }
        };
    }

    private static String runCommand(List<String> command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            InputStream input = process.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (out.size() < MAX_OUTPUT && System.nanoTime() < deadline) {
                if (input.available() > 0) {
                    int count = input.read(buffer);
                    if (count < 0) {
                        break;
                    }
                    out.write(buffer, 0, count);
                } else if (process.waitFor(50, TimeUnit.MILLISECONDS)
                        && input.available() == 0) {
                    break;
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            return null;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return null;
        } catch (RuntimeException error) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }
}
