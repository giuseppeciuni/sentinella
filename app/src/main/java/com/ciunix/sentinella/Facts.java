package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Una scheda tecnica: tutto ciò che si sa di una cosa trovata, a gruppi di voci, da leggere, da
 * copiare o da condividere. Non giudica: riporta ciò che l'apparecchio ha dichiarato e ciò che il
 * telefono ha misurato.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Facts {

    /** Una voce: "Canale", "6 (2437 MHz)". */
    public static class Row {
        public final String name;
        public final String value;

        Row(String name, String value) {
            this.name = name;
            this.value = value;
        }
    }

    /** Voci dello stesso argomento. */
    public static class Group {
        public final String title;
        public final List<Row> rows = new ArrayList<Row>();

        Group(String title) {
            this.title = title;
        }

        /** Aggiunge una voce; senza valore non si scrive nulla. */
        Group add(String name, String value) {
            String clean = tidy(value, MAX_VALUE);
            if (!clean.isEmpty()) {
                rows.add(new Row(tidy(name, MAX_NAME), clean));
            }
            return this;
        }
    }

    /** Lunghezza massima di una voce: ci sta un annuncio Bluetooth esteso intero in byte. */
    private static final int MAX_VALUE = 6000;
    private static final int MAX_NAME = 120;

    public final List<Group> groups = new ArrayList<Group>();

    /**
     * Ultima difesa su tutto ciò che si scrive: via i caratteri di controllo e quelli invisibili
     * che invertono il verso del testo, con cui un nome può fingersi un altro.
     */
    private static String tidy(String text, int max) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < text.length() && out.length() < max; index++) {
            char letter = text.charAt(index);
            int type = Character.getType(letter);
            if (type == Character.CONTROL || type == Character.FORMAT) {
                out.append(' ');
            } else {
                out.append(letter);
            }
        }
        return out.toString().trim();
    }

    /** Comincia un gruppo. Un gruppo rimasto vuoto non si mostra. */
    Group group(String title) {
        Group group = new Group(title);
        groups.add(group);
        return group;
    }

    // ---------------------------------------------------------------- byte

    /**
     * Byte da from a to (escluso) in esadecimale, a coppie separate da spazi. Oltre max byte
     * scrive quanti ne mancano: una riga non deve diventare un romanzo.
     */
    static String hex(byte[] data, int from, int to, int max) {
        if (data == null) {
            return "";
        }
        int start = Math.max(0, from);
        int end = Math.min(data.length, to);
        StringBuilder text = new StringBuilder();
        for (int index = start; index < end && index - start < max; index++) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(String.format(Locale.ROOT, "%02X", data[index] & 0xFF));
        }
        if (end - start > max) {
            text.append(" … (+").append(end - start - max).append(')');
        }
        return text.toString();
    }

    /** Un numero in esadecimale con le cifre chieste: hexNumber(0x4C, 4) è "0x004C". */
    static String hexNumber(int value, int digits) {
        return "0x" + String.format(Locale.ROOT, "%0" + digits + "X", value);
    }

    /** Intero senza segno di due byte, il primo meno significativo. */
    static int le16(byte[] data, int at) {
        return (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8);
    }

    /** Intero senza segno di due byte, il primo più significativo. */
    static int be16(byte[] data, int at) {
        return ((data[at] & 0xFF) << 8) | (data[at + 1] & 0xFF);
    }

    /** Testo arrivato da un apparecchio: UTF-8, senza caratteri di controllo, corto. */
    static String text(byte[] data, int from, int to, int max) {
        int start = Math.max(0, from);
        int end = Math.min(data.length, to);
        if (end <= start) {
            return "";
        }
        return NetworkScanner.clean(new String(data, start, end - start,
            StandardCharsets.UTF_8), max);
    }

    /** Tutto in righe di testo, per gli appunti. */
    public String text() {
        StringBuilder text = new StringBuilder();
        for (Group group : groups) {
            if (group.rows.isEmpty()) {
                continue;
            }
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(group.title).append('\n');
            for (Row row : group.rows) {
                text.append(row.name).append(": ").append(row.value).append('\n');
            }
        }
        return text.toString();
    }
}
