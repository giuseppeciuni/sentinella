package com.ciunix.sentinella;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * I tentativi di collegarsi a un apparecchio, e com'è andata l'ultimo: «Accoppia», «Chiedi
 * all'apparecchio», «Fallo suonare», «Telecomando». Gli elenchi li colorano, così la persona
 * vede a chi ha già provato. Restano in memoria finché l'app è aperta, mai in un file: l'ha
 * deciso il proprietario.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class Attempts {

    /** Che cosa si è provato. */
    enum Kind { PAIR, READ, RING, REMOTE }

    /** A che punto è. */
    enum Result { TRYING, DONE, FAILED }

    /** Perché non è riuscito. */
    enum Why {
        NOT_HEARD,
        NO_ANSWER,
        REFUSED,
        LOCKED,
        RADIO,
        WRONG_KEY,
        CLOSED,
        LOST,
        UNCONFIRMED,
        STOPPED
    }

    /** L'ultimo tentativo su un apparecchio. */
    static final class Attempt {
        final Kind kind;
        final Result result;
        /** Null se non è fallito. */
        final Why why;

        Attempt(Kind kind, Result result, Why why) {
            this.kind = kind;
            this.result = result;
            this.why = why;
        }

        /** Ciò che si vede nella riga: se cambia, la riga si rifà. */
        String look() {
            return kind + "|" + result + "|" + why;
        }
    }

    /** Oltre, via i più vecchi: una notte con mille tentativi non deve riempire la memoria. */
    static final int MAX_KEYS = 200;

    private static final Map<String, Attempt> ALL = new LinkedHashMap<String, Attempt>();

    private Attempts() {
    }

    static synchronized void trying(String key, Kind kind) {
        put(key, new Attempt(kind, Result.TRYING, null));
    }

    static synchronized void done(String key, Kind kind) {
        put(key, new Attempt(kind, Result.DONE, null));
    }

    static synchronized void failed(String key, Kind kind, Why why) {
        put(key, new Attempt(kind, Result.FAILED, why));
    }

    /**
     * Chiuso prima di sapere com'è andata: se era ancora in corso diventa «interrotto»; se era già
     * riuscito resta riuscito.
     */
    static synchronized void stopped(String key, Kind kind) {
        Attempt last = ALL.get(key);
        if (last != null && last.kind == kind && last.result == Result.TRYING) {
            put(key, new Attempt(kind, Result.FAILED, Why.STOPPED));
        }
    }

    /** L'ultimo tentativo, oppure null. */
    static synchronized Attempt of(String key) {
        return ALL.get(key);
    }

    /** Per il collaudo. */
    static synchronized void clear() {
        ALL.clear();
    }

    private static void put(String key, Attempt attempt) {
        if (key == null || key.isEmpty()) {
            return;
        }
        // Rimetterlo in fondo: il più vecchio resta il primo, e se ne va per primo
        ALL.remove(key);
        ALL.put(key, attempt);
        Iterator<String> oldest = ALL.keySet().iterator();
        while (ALL.size() > MAX_KEYS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    // ---------------------------------------------------------------- parole

    /** «Accoppia: riuscito», «Fallo suonare: non riuscito · non ha risposto». */
    static String label(Attempt attempt, Lang lang) {
        String what = kindName(attempt.kind, lang);
        if (attempt.result == Result.TRYING) {
            return what + lang.pick(": in corso", ": in progress");
        }
        if (attempt.result == Result.DONE) {
            return what + lang.pick(": riuscito", ": succeeded");
        }
        return what + lang.pick(": non riuscito · ", ": failed · ") + whyName(attempt.why, lang);
    }

    static String kindName(Kind kind, Lang lang) {
        switch (kind) {
            case PAIR:
                return lang.pick("Accoppia", "Pair");
            case READ:
                return lang.pick("Chiedi all'apparecchio", "Ask the device");
            case RING:
                return lang.pick("Fallo suonare", "Make it ring");
            default:
                return lang.pick("Telecomando", "Remote control");
        }
    }

    static String whyName(Why why, Lang lang) {
        if (why == null) {
            return "";
        }
        switch (why) {
            case NOT_HEARD:
                return lang.pick("adesso non si sente", "not heard right now");
            case NO_ANSWER:
                return lang.pick("non ha risposto", "no answer");
            case REFUSED:
                return lang.pick("ha detto di no", "it said no");
            case LOCKED:
                return lang.pick("chiede un accoppiamento", "it asks for pairing");
            case RADIO:
                return lang.pick("Bluetooth spento, occupato o senza permesso",
                    "Bluetooth off, busy or not allowed");
            case WRONG_KEY:
                return lang.pick("la chiave non è la sua", "the key is not its own");
            case CLOSED:
                return lang.pick("non accetta comandi aperti a tutti",
                    "it takes no commands open to everyone");
            case LOST:
                return lang.pick("il collegamento è caduto", "the link dropped");
            case UNCONFIRMED:
                return lang.pick("nessuna conferma", "no confirmation");
            default:
                return lang.pick("interrotto prima di finire", "stopped before the end");
        }
    }
}
