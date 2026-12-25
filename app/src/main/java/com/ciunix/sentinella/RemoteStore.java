package com.ciunix.sentinella;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/**
 * Ciò che l'app ricorda per comandare gli apparecchi della persona, una voce per ogni apparecchio e
 * con la sua stessa chiave: i pulsanti fatti da lei, ciò che una TV ha dato dopo il permesso, la
 * chiave del suo Tile. Le ultime due aprono un apparecchio a chi le ha: sono cifrate (vedi Vault).
 * Tutto resta nelle preferenze private dell'app, escluse dal backup.
 */
class RemoteStore {

    private static final String BUTTONS = "buttons:";
    private static final String TOKENS = "tokens:";
    private static final String TILE = "tile:";

    private RemoteStore() {
    }

    static List<RemoteButton> buttons(Context context, String key) {
        return RemoteButton.load(Inspector.preferences(context).getString(BUTTONS + key, ""));
    }

    static void saveButtons(Context context, String key, List<RemoteButton> buttons) {
        SharedPreferences.Editor editor = Inspector.preferences(context).edit();
        if (buttons.isEmpty()) {
            editor.remove(BUTTONS + key);
        } else {
            editor.putString(BUTTONS + key, RemoteButton.save(buttons));
        }
        editor.apply();
    }

    /** Ciò che un modo di comandare ricorda di questo apparecchio. Si usa da qualunque thread. */
    static Dialect.Memory tokens(final Context context, final String key) {
        return new Dialect.Memory() {
            @Override
            public synchronized String get(String name) {
                Json saved = Json.parse(unlock(context, TOKENS + key));
                if (!saved.has(name)) {
                    return null;
                }
                return saved.get(name).text();
            }

            @Override
            public synchronized void put(String name, String value) {
                Json saved = Json.parse(unlock(context, TOKENS + key));
                StringBuilder out = new StringBuilder();
                for (String other : saved.names()) {
                    if (!other.equals(name)) {
                        add(out, other, saved.get(other).text());
                    }
                }
                if (value != null) {
                    add(out, name, value);
                }
                String text = "";
                if (out.length() > 0) {
                    text = "{" + out + "}";
                }
                lock(context, TOKENS + key, text);
            }

            private void add(StringBuilder out, String name, String value) {
                if (out.length() > 0) {
                    out.append(',');
                }
                out.append(Json.quote(name)).append(':').append(Json.quote(value));
            }
        };
    }

    /** La chiave che il proprietario ha scritto per far suonare il suo Tile; vuota se non c'è. */
    static String tileKey(Context context, String key) {
        return unlock(context, TILE + key);
    }

    /** Con un testo vuoto la si dimentica. */
    static void saveTileKey(Context context, String key, String tileKey) {
        lock(context, TILE + key, tileKey);
    }

    private static String unlock(Context context, String name) {
        String text = Vault.open(Inspector.preferences(context).getString(name, ""));
        if (text == null) {
            return "";
        }
        return text;
    }

    private static void lock(Context context, String name, String text) {
        SharedPreferences.Editor editor = Inspector.preferences(context).edit();
        if (text.isEmpty()) {
            editor.remove(name);
        } else {
            editor.putString(name, Vault.close(text));
        }
        editor.apply();
    }

    /** L'apparecchio non è più fra quelli della persona: se ne va tutto. */
    static void forget(Context context, String key) {
        Inspector.preferences(context).edit().remove(BUTTONS + key).remove(TOKENS + key).apply();
        Timers.forget(context, key, null);
    }

    /** Il censimento ha trovato una chiave più solida per lo stesso apparecchio. */
    static void rename(Context context, String oldKey, String newKey) {
        SharedPreferences preferences = Inspector.preferences(context);
        SharedPreferences.Editor editor = preferences.edit();
        for (String prefix : new String[] {BUTTONS, TOKENS}) {
            String saved = preferences.getString(prefix + oldKey, null);
            if (saved != null) {
                editor.putString(prefix + newKey, saved).remove(prefix + oldKey);
            }
        }
        editor.apply();
        Timers.rename(context, oldKey, null, newKey, null);
    }
}
