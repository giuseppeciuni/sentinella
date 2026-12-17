package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Un valore JSON, quanto basta per leggere le risposte degli apparecchi di casa. Ciò che manca o
 * è di un altro tipo si legge come vuoto, zero o falso: chi chiede non deve controllare ogni passo.
 * Misura, profondità e numero dei valori hanno un limite: chi risponde può essere ostile.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Json {

    private static final int MAX_DEPTH = 32;
    private static final int MAX_VALUES = 20000;
    private static final int MAX_CHARS = 512 * 1024;

    /** Ciò che non c'è. */
    static final Json NONE = new Json();

    private final Map<String, Json> fields = new LinkedHashMap<String, Json>();
    private final List<Json> items = new ArrayList<Json>();
    /** Testo, numero, "true" o "false"; null per oggetti, elenchi, null e ciò che manca. */
    private String value = null;
    private boolean quoted = false;

    private Json() {
    }

    /** Legge un testo; NONE se non è JSON per intero o supera i limiti. */
    static Json parse(String text) {
        if (text == null || text.length() > MAX_CHARS) {
            return NONE;
        }
        Reader reader = new Reader(text);
        Json json = reader.value(0);
        reader.skip();
        if (reader.bad || reader.at < text.length()) {
            return NONE;
        }
        return json;
    }

    /** Campo di un oggetto, NONE se manca. */
    Json get(String name) {
        Json found = fields.get(name);
        if (found == null) {
            return NONE;
        }
        return found;
    }

    boolean has(String name) {
        return fields.containsKey(name);
    }

    /** Nomi dei campi, nell'ordine in cui sono arrivati. */
    Set<String> names() {
        return fields.keySet();
    }

    /** Elemento di un elenco, NONE se non c'è. */
    Json at(int index) {
        if (index < 0 || index >= items.size()) {
            return NONE;
        }
        return items.get(index);
    }

    /** Quanti elementi ha l'elenco. */
    int size() {
        return items.size();
    }

    /** Testo o numero com'è scritto; vuoto per tutto il resto. */
    String text() {
        if (value == null) {
            return "";
        }
        return value;
    }

    /** Numero, anche scritto fra virgolette; other se non è un numero. */
    double number(double other) {
        try {
            double found = Double.parseDouble(text());
            if (Double.isNaN(found) || Double.isInfinite(found)) {
                return other;
            }
            return found;
        } catch (NumberFormatException error) {
            return other;
        }
    }

    boolean isTrue() {
        return !quoted && "true".equals(value);
    }

    /** Un testo fra virgolette, pronto da mettere in un messaggio JSON. */
    static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int index = 0; index < text.length(); index++) {
            char letter = text.charAt(index);
            if (letter == '"' || letter == '\\') {
                out.append('\\').append(letter);
            } else if (letter < 0x20 || letter == 0x2028 || letter == 0x2029) {
                out.append(String.format(Locale.ROOT, "\\u%04x", (int) letter));
            } else {
                out.append(letter);
            }
        }
        return out.append('"').toString();
    }

    /** Legge in una passata sola. Al primo errore smette: bad, e il resto non conta. */
    private static class Reader {
        private final String text;
        private int at = 0;
        private int count = 0;
        private boolean bad = false;

        Reader(String text) {
            this.text = text;
        }

        private void skip() {
            while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) {
                at = at + 1;
            }
        }

        /** Vero se il prossimo carattere è quello dato; allora lo passa. */
        private boolean take(char wanted) {
            skip();
            if (at < text.length() && text.charAt(at) == wanted) {
                at = at + 1;
                return true;
            }
            return false;
        }

        private Json fail() {
            bad = true;
            return NONE;
        }

        Json value(int depth) {
            skip();
            count = count + 1;
            if (bad || at >= text.length() || depth > MAX_DEPTH || count > MAX_VALUES) {
                return fail();
            }
            Json json = new Json();
            if (take('{')) {
                readFields(json, depth);
            } else if (take('[')) {
                readItems(json, depth);
            } else if (text.charAt(at) == '"') {
                json.value = string();
                json.quoted = true;
            } else {
                readWord(json);
            }
            return json;
        }

        private void readFields(Json json, int depth) {
            if (take('}')) {
                return;
            }
            do {
                skip();
                String name = string();
                if (bad || !take(':')) {
                    fail();
                    return;
                }
                json.fields.put(name, value(depth + 1));
            } while (!bad && take(','));
            if (bad || !take('}')) {
                fail();
            }
        }

        private void readItems(Json json, int depth) {
            if (take(']')) {
                return;
            }
            do {
                json.items.add(value(depth + 1));
            } while (!bad && take(','));
            if (bad || !take(']')) {
                fail();
            }
        }

        /** Numeri, true, false, null: tutto ciò che non ha virgolette né parentesi. */
        private void readWord(Json json) {
            int from = at;
            while (at < text.length() && "{}[],:\" \t\r\n".indexOf(text.charAt(at)) < 0) {
                at = at + 1;
            }
            String word = text.substring(from, at);
            if (word.equals("true") || word.equals("false")
                    || word.matches("-?[0-9]{1,30}(\\.[0-9]{1,30})?([eE][-+]?[0-9]{1,3})?")) {
                json.value = word;
            } else if (!word.equals("null")) {
                fail();
            }
        }

        private String string() {
            if (at >= text.length() || text.charAt(at) != '"') {
                bad = true;
                return "";
            }
            at = at + 1;
            StringBuilder out = new StringBuilder();
            while (at < text.length()) {
                char letter = text.charAt(at);
                at = at + 1;
                if (letter == '"') {
                    return out.toString();
                }
                if (letter == '\\') {
                    letter = escape();
                }
                out.append(letter);
            }
            bad = true;
            return "";
        }

        private char escape() {
            if (at >= text.length()) {
                bad = true;
                return ' ';
            }
            char letter = text.charAt(at);
            at = at + 1;
            switch (letter) {
                case 'n':
                    return '\n';
                case 'r':
                    return '\r';
                case 't':
                    return '\t';
                case 'b':
                    return '\b';
                case 'f':
                    return '\f';
                case 'u':
                    if (at + 4 <= text.length()
                            && text.substring(at, at + 4).matches("[0-9a-fA-F]{4}")) {
                        at = at + 4;
                        return (char) Integer.parseInt(text.substring(at - 4, at), 16);
                    }
                    bad = true;
                    return ' ';
                default:
                    return letter;
            }
        }
    }
}
