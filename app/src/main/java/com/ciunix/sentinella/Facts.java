package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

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
            if (value != null && !value.trim().isEmpty()) {
                rows.add(new Row(name, value.trim()));
            }
            return this;
        }
    }

    public final List<Group> groups = new ArrayList<Group>();

    /** Comincia un gruppo. Un gruppo rimasto vuoto non si mostra. */
    Group group(String title) {
        Group group = new Group(title);
        groups.add(group);
        return group;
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
