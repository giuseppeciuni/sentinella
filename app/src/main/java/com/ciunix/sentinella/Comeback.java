package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * «Avvisami se ricompare»: le cose che la persona ha scelto, e quando le ho sentite l'ultima
 * volta. Una cosa «ricompare» se torna dopo almeno AWAY_MS di silenzio, o se non c'era quando
 * la persona l'ha scelta. Scelta del proprietario (dicembre 2026).
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class Comeback {

    /**
     * Silenzio che vale come «se n'era andato». Più lungo di un giro del controllo continuo (5
     * minuti, che Android allunga fino a 10) e di un giro saltato: se no, ogni giro in cui il
     * Bluetooth non l'ha sentito per caso farebbe un falso avviso.
     */
    static final long AWAY_MS = 30L * 60L * 1000L;
    /** Oltre, via le scelte più vecchie: il file viene da fuori, e potrebbe essere enorme. */
    static final int MAX_KEYS = 100;
    private static final int MAX_KEY = 200;

    /** Chiave → ultima volta sentita, 0 se adesso non c'è. */
    private final Map<String, Long> last = new LinkedHashMap<String, Long>();

    synchronized boolean isEmpty() {
        return last.isEmpty();
    }

    synchronized boolean isWatched(String key) {
        return last.containsKey(key);
    }

    /** heardNow: se adesso si sente; se no, la prima volta che si sente è già «ricomparsa». */
    synchronized void watch(String key, long now, boolean heardNow) {
        if (key == null || key.isEmpty() || key.length() > MAX_KEY) {
            return;
        }
        long at = 0L;
        if (heardNow) {
            at = now;
        }
        last.remove(key);
        last.put(key, at);
        Iterator<String> oldest = last.keySet().iterator();
        while (last.size() > MAX_KEYS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    synchronized void unwatch(String key) {
        last.remove(key);
    }

    /** Le cose sentite adesso; restituisce quelle scelte che sono appena ricomparse. */
    synchronized List<Trail.Sighting> heard(List<Trail.Sighting> things, long now) {
        List<Trail.Sighting> back = new ArrayList<Trail.Sighting>();
        for (Trail.Sighting thing : things) {
            Long before = last.get(thing.key);
            if (before == null) {
                continue;
            }
            if (before.longValue() == 0L || now - before.longValue() >= AWAY_MS) {
                back.add(thing);
            }
            last.put(thing.key, now);
        }
        return back;
    }

    // ---------------------------------------------------------------- file

    /** Una riga per cosa: chiave, «|», ultima volta. */
    synchronized String serialize() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Long> entry : last.entrySet()) {
            out.append(entry.getKey()).append('|').append(entry.getValue()).append('\n');
        }
        return out.toString();
    }

    /** Ostile: righe rotte, chiavi lunghe e troppe righe si scartano. */
    static Comeback parse(String text) {
        Comeback comeback = new Comeback();
        if (text == null) {
            return comeback;
        }
        for (String line : text.split("\n")) {
            int bar = line.lastIndexOf('|');
            if (bar <= 0) {
                continue;
            }
            try {
                long at = Long.parseLong(line.substring(bar + 1));
                // heardNow vero: tiene l'ora scritta, anche 0 se allora non c'era
                comeback.watch(line.substring(0, bar), Math.max(0L, at), true);
            } catch (NumberFormatException error) {
                // Riga rotta: la salto
            }
        }
        return comeback;
    }
}
