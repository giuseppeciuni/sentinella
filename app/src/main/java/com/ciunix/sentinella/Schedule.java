package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Un orario a cui parte da solo un pulsante o una sequenza della persona: «ogni giorno alle 7:30»
 * nei giorni che sceglie, oppure «una volta, alle 22:00». Qui si calcola la prossima volta, nel
 * fuso del telefono e attraverso il cambio dell'ora legale, e si salvano e rileggono gli orari.
 * Chiesto dal proprietario (dicembre 2026).
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Schedule {

    /** Orari in tutto, per tutti gli apparecchi: di più, nessuno ricorda che cosa parte quando. */
    static final int MAX = 10;
    static final int VERSION = 1;
    /** Tutti i giorni: il lunedì è il primo bit, la domenica il settimo. */
    static final int EVERY_DAY = 0x7F;
    /**
     * Una sveglia arrivata così tardi (telefono spento, o tenuto addormentato da Android) non manda
     * più nulla: chi aveva chiesto «alle 7:30» non si aspetta il cancello aperto alle 9.
     */
    static final long LATE_MS = 15 * 60 * 1000L;
    private static final String HEADER = "orari";
    private static final int MAX_KEY = 200;
    private static final int MAX_LINES = 200;

    /** Da 1 a MAX: è anche il numero della sveglia di Android. */
    int id = 0;
    /** La chiave dell'apparecchio, come in RemoteStore. */
    String key = "";
    /** Il nome del pulsante o della sequenza. */
    String button = "";
    int hour = 0;
    int minute = 0;
    /** I giorni della settimana, un bit per giorno; 0 per una volta sola. */
    int days = 0;
    /** Per una volta sola, quando; 0 se si ripete. */
    long at = 0;

    boolean isOnce() {
        return days == 0;
    }

    /** Ogni settimana, nei giorni scelti; null se mancano i giorni o qualcosa non va. */
    static Schedule weekly(String key, String button, int hour, int minute, int days) {
        Schedule found = make(key, button, hour, minute);
        if (found == null || (days & EVERY_DAY) == 0) {
            return null;
        }
        found.days = days & EVERY_DAY;
        return found;
    }

    /** Una volta sola, la prossima volta che sono le hour:minute; null se qualcosa non va. */
    static Schedule once(String key, String button, int hour, int minute, long now,
                         TimeZone zone) {
        Schedule found = make(key, button, hour, minute);
        if (found == null) {
            return null;
        }
        found.days = EVERY_DAY;
        found.at = found.next(now, zone);
        found.days = 0;
        return found;
    }

    private static Schedule make(String key, String button, int hour, int minute) {
        if (!fits(key, MAX_KEY) || !fits(button, RemoteButton.MAX_NAME) || hour < 0 || hour > 23
                || minute < 0 || minute > 59) {
            return null;
        }
        Schedule found = new Schedule();
        found.key = key;
        found.button = button;
        found.hour = hour;
        found.minute = minute;
        return found;
    }

    /** Né vuoto, né troppo lungo, né con ciò che separa le righe e i campi salvati. */
    private static boolean fits(String text, int max) {
        return text != null && !text.isEmpty() && text.length() <= max
            && text.indexOf('\t') < 0 && text.indexOf('\n') < 0 && text.indexOf('\r') < 0;
    }

    // ---------------------------------------------------------------- quando

    /**
     * La prossima volta dopo now, in millisecondi; 0 se non ce n'è più (una volta sola già
     * passata). Un'ora che quel giorno non esiste, nel salto dell'ora legale, diventa quella
     * dopo: le 2:30 sono le 3:30. Una che esiste due volte parte una volta sola.
     */
    long next(long now, TimeZone zone) {
        if (isOnce()) {
            if (at > now) {
                return at;
            }
            return 0;
        }
        Calendar today = Calendar.getInstance(zone, Locale.ROOT);
        today.setTimeInMillis(now);
        for (int ahead = 0; ahead <= 7; ahead++) {
            Calendar when = (Calendar) today.clone();
            // Prima il giorno, poi l'ora: così resta quella dell'orologio anche dopo il cambio
            when.add(Calendar.DAY_OF_MONTH, ahead);
            when.set(Calendar.HOUR_OF_DAY, hour);
            when.set(Calendar.MINUTE, minute);
            when.set(Calendar.SECOND, 0);
            when.set(Calendar.MILLISECOND, 0);
            if (when.getTimeInMillis() > now && (days & bitOf(when)) != 0) {
                return when.getTimeInMillis();
            }
        }
        return 0;
    }

    /** Il bit del giorno della settimana: lunedì 1, domenica 64. */
    static int bitOf(Calendar day) {
        return 1 << ((day.get(Calendar.DAY_OF_WEEK) + 5) % 7);
    }

    // ---------------------------------------------------------------- per chi legge

    private static final String[] DAYS_IT = {"lun", "mar", "mer", "gio", "ven", "sab", "dom"};
    private static final String[] DAYS_EN = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    /** "ogni giorno alle 7:30", "lun, mer alle 7:30", "una volta, alle 22:00". */
    String describe(Lang lang) {
        String time = String.format(Locale.ROOT, "%d:%02d", hour, minute);
        if (isOnce()) {
            return lang.pick("una volta, alle ", "once, at ") + time;
        }
        if (days == EVERY_DAY) {
            return lang.pick("ogni giorno alle ", "every day at ") + time;
        }
        StringBuilder out = new StringBuilder();
        for (int day = 0; day < 7; day++) {
            if ((days & (1 << day)) != 0) {
                if (out.length() > 0) {
                    out.append(", ");
                }
                out.append(lang.pick(DAYS_IT[day], DAYS_EN[day]));
            }
        }
        return out + lang.pick(" alle ", " at ") + time;
    }

    // ---------------------------------------------------------------- elenco

    /** Gli orari di un pulsante, o di tutto l'apparecchio se button è null. */
    static List<Schedule> of(List<Schedule> all, String key, String button) {
        List<Schedule> found = new ArrayList<Schedule>();
        for (Schedule one : all) {
            if (one.key.equals(key) && (button == null || one.button.equals(button))) {
                found.add(one);
            }
        }
        return found;
    }

    /** Il primo numero libero da 1 a MAX; 0 se sono tutti presi. */
    static int freeId(List<Schedule> all) {
        for (int id = 1; id <= MAX; id++) {
            boolean used = false;
            for (Schedule one : all) {
                used = used || one.id == id;
            }
            if (!used) {
                return id;
            }
        }
        return 0;
    }

    // ---------------------------------------------------------------- memoria

    /** Una riga di versione, poi un orario per riga, a campi separati da tabulazioni. */
    static String save(List<Schedule> all) {
        StringBuilder out = new StringBuilder(HEADER + " " + VERSION + "\n");
        for (Schedule one : all) {
            out.append(VERSION).append('\t').append(one.id).append('\t').append(one.days)
                .append('\t').append(one.hour).append('\t').append(one.minute).append('\t')
                .append(one.at).append('\t').append(one.key).append('\t').append(one.button)
                .append('\n');
        }
        return out.toString();
    }

    /**
     * Gli orari salvati, al più MAX. Una riga rovinata, o scritta da una versione futura che
     * questa non capisce, si salta: meglio un orario in meno che uno che parte quando non deve.
     */
    static List<Schedule> load(String saved) {
        List<Schedule> found = new ArrayList<Schedule>();
        if (saved == null) {
            return found;
        }
        String[] lines = saved.split("\n", MAX_LINES + 1);
        for (int index = 0; index < Math.min(lines.length, MAX_LINES); index++) {
            Schedule one = parse(lines[index]);
            if (one != null && found.size() < MAX && !hasId(found, one.id)) {
                found.add(one);
            }
        }
        return found;
    }

    private static boolean hasId(List<Schedule> all, int id) {
        for (Schedule one : all) {
            if (one.id == id) {
                return true;
            }
        }
        return false;
    }

    private static Schedule parse(String line) {
        String[] parts = line.split("\t", -1);
        if (parts.length != 8 || !parts[0].equals(String.valueOf(VERSION))) {
            return null;
        }
        try {
            Schedule one = make(parts[6], parts[7], Integer.parseInt(parts[3]),
                Integer.parseInt(parts[4]));
            if (one == null) {
                return null;
            }
            one.id = Integer.parseInt(parts[1]);
            one.days = Integer.parseInt(parts[2]);
            one.at = Long.parseLong(parts[5]);
            boolean timed = one.days == 0 && one.at > 0 || one.days > 0 && one.at == 0;
            if (one.id < 1 || one.id > MAX || one.days < 0 || one.days > EVERY_DAY || !timed) {
                return null;
            }
            return one;
        } catch (NumberFormatException broken) {
            return null;
        }
    }
}
