package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * «Avvisami se mi allontano» per un Bluetooth segnato «È mio» che non resta collegato al
 * telefono, come un Tile: chi è lontano e va detto. Le notizie arrivano da un ascolto che fa
 * Android con un filtro nel chip (Tethers): «sentito», oppure «non lo sento più» dove il chip lo
 * sa dire. Un segnale che va e viene al limite della portata non deve suonare ogni minuto: si
 * avvisa una volta per allontanamento, e solo dopo una conferma.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class Tether {

    /** Senza la notizia «non lo sento più»: dopo tanto silenzio è lontano. */
    static final long AWAY_MS = 2 * 60 * 1000L;
    /** Con la notizia del chip: si aspetta ancora un poco, se torna era un attimo. */
    static final long CONFIRM_MS = 45 * 1000L;
    static final int MAX_KEYS = 20;
    private static final int MAX_KEY = 40;
    private static final int MAX_NAME = 60;

    /** Ciò che so di un apparecchio scelto. */
    static final class State {
        long lastSeen;
        /** Come la persona lo vede nell'app, per l'avviso. */
        final String name;
        /** Quando il chip ha detto «non lo sento più»; 0 se non l'ha detto. */
        long lostAt = 0;
        /** Vero dopo l'avviso, finché non torna vicino. */
        boolean told = false;

        State(long lastSeen, String name) {
            this.lastSeen = lastSeen;
            this.name = name;
        }
    }

    private final Map<String, State> states = new LinkedHashMap<String, State>();
    /** Quante volte oggi Android ha svegliato l'app per questo: dice quanto costa. */
    private long day = 0;
    private int wakes = 0;

    boolean isEmpty() {
        return states.isEmpty();
    }

    boolean isWatched(String key) {
        return states.containsKey(key);
    }

    List<String> keys() {
        return new ArrayList<String>(states.keySet());
    }

    /** Chi viene scelto si dà per vicino adesso: l'avviso arriva quando sparisce. */
    boolean watch(String key, long now, String name) {
        if (key.length() > MAX_KEY || states.containsKey(key) || states.size() >= MAX_KEYS) {
            return false;
        }
        String clean = name.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        if (clean.length() > MAX_NAME) {
            clean = clean.substring(0, MAX_NAME);
        }
        states.put(key, new State(now, clean));
        return true;
    }

    /** Il nome scelto, vuoto se non c'è. */
    String nameOf(String key) {
        State state = states.get(key);
        if (state == null) {
            return "";
        }
        return state.name;
    }

    void unwatch(String key) {
        states.remove(key);
    }

    /** Sentito: torna vicino. Vero se era già stato detto lontano, per togliere l'avviso. */
    boolean heard(String key, long now) {
        State state = states.get(key);
        if (state == null) {
            return false;
        }
        boolean back = state.told;
        state.lastSeen = Math.max(state.lastSeen, now);
        state.lostAt = 0;
        state.told = false;
        return back;
    }

    /** Il chip dice che non lo sente più: si conferma con due(). */
    void lost(String key, long now) {
        State state = states.get(key);
        if (state != null && state.lostAt == 0 && !state.told) {
            state.lostAt = now;
        }
    }

    /**
     * Chi va detto lontano adesso, e da ora in poi resta detto finché non torna. Con il chip che
     * segnala la perdita conta la sua notizia, confermata; senza, il silenzio.
     */
    List<String> due(long now, boolean chipTellsLoss) {
        List<String> far = new ArrayList<String>();
        for (Map.Entry<String, State> entry : states.entrySet()) {
            State state = entry.getValue();
            if (state.told) {
                continue;
            }
            boolean away = false;
            if (state.lostAt > 0) {
                away = now - state.lostAt >= CONFIRM_MS && state.lastSeen <= state.lostAt;
            } else if (!chipTellsLoss) {
                away = now - state.lastSeen >= AWAY_MS;
            }
            if (away) {
                state.told = true;
                far.add(entry.getKey());
            }
        }
        return far;
    }

    /** Il Bluetooth del telefono è spento: nessuno è lontano, si ricomincia da adesso. */
    void pause(long now) {
        for (State state : states.values()) {
            state.lastSeen = now;
            state.lostAt = 0;
        }
    }

    /** Conta un risveglio; il giorno è quello del fuso del telefono, dato da fuori. */
    void woke(long today) {
        if (today != day) {
            day = today;
            wakes = 0;
        }
        wakes = wakes + 1;
    }

    int wakesOn(long today) {
        if (today != day) {
            return 0;
        }
        return wakes;
    }

    // ---------------------------------------------------------------- salvataggio

    /** Una riga per apparecchio: «chiave|visto|perso|detto|nome»; la prima conta i risvegli. */
    String serialize() {
        StringBuilder out = new StringBuilder();
        out.append("#|").append(day).append('|').append(wakes).append('\n');
        for (Map.Entry<String, State> entry : states.entrySet()) {
            State state = entry.getValue();
            out.append(entry.getKey()).append('|').append(state.lastSeen).append('|')
                .append(state.lostAt).append('|').append(state.told).append('|')
                .append(state.name).append('\n');
        }
        return out.toString();
    }

    /** Il testo salvato è dell'app, ma un file rovinato non deve far danni. */
    static Tether parse(String text) {
        Tether tether = new Tether();
        if (text == null) {
            return tether;
        }
        for (String line : text.split("\n")) {
            String[] fields = line.split("\\|", -1);
            if (fields.length != 3 && fields.length != 5) {
                continue;
            }
            try {
                if (fields[0].equals("#") && fields.length == 3) {
                    tether.day = Long.parseLong(fields[1]);
                    tether.wakes = Integer.parseInt(fields[2]);
                } else if (fields.length == 5 && !fields[0].isEmpty()
                        && tether.watch(fields[0], Long.parseLong(fields[1]), fields[4])) {
                    State state = tether.states.get(fields[0]);
                    state.lostAt = Long.parseLong(fields[2]);
                    state.told = Boolean.parseBoolean(fields[3]);
                }
            } catch (NumberFormatException e) {
                // Riga rovinata: la salto
            }
        }
        return tether;
    }
}
