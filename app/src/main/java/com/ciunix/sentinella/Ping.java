package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Una serie di ping verso un apparecchio della rete: quante domande hanno avuto risposta, in
 * quanto tempo, e che cosa vuol dire in parole. Serve a sapere se c'è ancora e a capire qual è
 * la sua spina: staccandola, smette di rispondere.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Ping {

    /** Fa una domanda sola a un apparecchio. */
    public interface Asker {
        /** Millisecondi fino alla risposta; negativo se non è arrivata entro timeoutMs. */
        double ask(String ip, int timeoutMs);
    }

    /** Che cosa vuol dire la serie fino a qui. */
    public enum Meaning { WAITING, ANSWERS, SOMETIMES, STOPPED, NEVER }

    /** Risposte ricordate per il disegno: un minuto, una al secondo. */
    static final int KEPT = 60;
    /** Domande di fila senza risposta dopo cui ha smesso davvero: una persa capita a tutti. */
    static final int SILENT = 3;
    /** Prima di dire che risponde a tratti servono abbastanza domande. */
    private static final int ENOUGH = 10;

    /** Tempi delle ultime domande, in millisecondi; negativo se senza risposta. */
    private final List<Double> times = new ArrayList<Double>();
    private int sent = 0;
    private int answered = 0;
    private int silent = 0;
    private boolean returned = false;
    private double total = 0;
    private double least = -1;
    private double most = -1;

    /** Aggiunge l'esito di una domanda: i millisecondi, negativi se nessuno ha risposto. */
    public void add(double ms) {
        sent = sent + 1;
        if (times.size() == KEPT) {
            times.remove(0);
        }
        // Un tempo non numerico non è una risposta
        if (!(ms >= 0)) {
            times.add(-1.0);
            silent = silent + 1;
            return;
        }
        times.add(ms);
        if (answered > 0 && silent >= SILENT) {
            returned = true;
        }
        silent = 0;
        answered = answered + 1;
        total = total + ms;
        if (least < 0 || ms < least) {
            least = ms;
        }
        if (ms > most) {
            most = ms;
        }
    }

    public int getSent() {
        return sent;
    }

    public int getAnswered() {
        return answered;
    }

    /** Media delle risposte in millisecondi, negativa se non ce n'è nessuna. */
    public double average() {
        if (answered == 0) {
            return -1;
        }
        return total / answered;
    }

    public double getLeast() {
        return least;
    }

    public double getMost() {
        return most;
    }

    /** Tempo dell'ultima domanda, negativo se non ha avuto risposta o se non ce n'è ancora una. */
    public double last() {
        if (times.isEmpty()) {
            return -1;
        }
        return times.get(times.size() - 1);
    }

    /** Copia dei tempi delle ultime domande, dalla più vecchia. */
    public List<Double> times() {
        return new ArrayList<Double>(times);
    }

    public Meaning meaning() {
        if (answered == 0) {
            if (sent < SILENT) {
                return Meaning.WAITING;
            }
            return Meaning.NEVER;
        }
        if (silent >= SILENT) {
            return Meaning.STOPPED;
        }
        // Più di una su dieci senza risposta: non è il caso, è un collegamento difficile
        if (sent >= ENOUGH && (sent - answered) * 10 > sent) {
            return Meaning.SOMETIMES;
        }
        return Meaning.ANSWERS;
    }

    /** In breve, per il titolo. */
    public String title(Lang lang) {
        switch (meaning()) {
            case ANSWERS:
                if (returned) {
                    return lang.pick("Ha ripreso a rispondere", "It answers again");
                }
                return lang.pick("Risponde", "It answers");
            case SOMETIMES:
                return lang.pick("Risponde a tratti", "It answers now and then");
            case STOPPED:
                return lang.pick("Ha smesso di rispondere", "It stopped answering");
            case NEVER:
                return lang.pick("Non risponde al ping", "It does not answer ping");
            default:
                return lang.pick("Chiedo", "Asking");
        }
    }

    /** Che cosa vuol dire, senza promettere ciò che un ping non può sapere. */
    public String explain(Lang lang) {
        switch (meaning()) {
            case ANSWERS:
                if (returned) {
                    return lang.pick("È tornato in rete. Se hai riattaccato una spina, "
                        + "probabilmente è la sua.",
                        "It is back on the network. If you plugged something back in, it is "
                        + "probably this one.");
                }
                return lang.pick("È acceso e in rete. Stacca una spina alla volta: quando smette, "
                    + "probabilmente è la sua.",
                    "It is on and on the network. Unplug one thing at a time: when it stops, "
                    + "that is probably its plug.");
            case SOMETIMES:
                return lang.pick("Di solito è lontano dal router, o sta risparmiando energia.",
                    "It is usually far from the router, or saving power.");
            case STOPPED:
                return lang.pick("Se hai appena staccato una spina, probabilmente è la sua: "
                    + "riattaccala e guarda se risponde di nuovo.",
                    "If you have just unplugged something, it is probably this one: plug it back "
                    + "in and see whether it answers again.");
            case NEVER:
                return lang.pick("Non vuol dire che sia spento: molti apparecchi, anche "
                    + "telecamere, ignorano il ping.",
                    "It does not mean it is off: many devices, cameras included, ignore ping.");
            default:
                return "";
        }
    }

    /** Un tempo da leggere: "3,4 ms", "12 ms". Vuoto se negativo. */
    public static String time(double ms, Lang lang) {
        if (!(ms >= 0)) {
            return "";
        }
        if (ms >= 10) {
            return Math.round(ms) + " ms";
        }
        Locale locale = Locale.ITALIAN;
        if (lang.isEnglish()) {
            locale = Locale.ENGLISH;
        }
        return String.format(locale, "%.1f ms", ms);
    }
}
