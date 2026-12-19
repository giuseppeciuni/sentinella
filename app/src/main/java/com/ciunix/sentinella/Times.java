package com.ciunix.sentinella;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Date e durate scritte come le direbbe una persona: "ieri alle 18:22", "da 2 giorni".
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Times {

    private static final long MINUTE = 60000L;
    private static final long HOUR = 60L * MINUTE;
    private static final long DAY = 24L * HOUR;

    private static ZonedDateTime at(long time, ZoneId zone) {
        return Instant.ofEpochMilli(time).atZone(zone);
    }

    private static String format(long time, ZoneId zone, String pattern, Lang lang) {
        Locale locale = Locale.ITALIAN;
        if (lang.isEnglish()) {
            locale = Locale.ENGLISH;
        }
        return at(time, zone).format(DateTimeFormatter.ofPattern(pattern, locale));
    }

    private static long daysAgo(long time, long now, ZoneId zone) {
        return ChronoUnit.DAYS.between(at(time, zone).toLocalDate(), at(now, zone).toLocalDate());
    }

    /** Solo l'ora: "18:22". */
    public static String clock(long time, ZoneId zone) {
        return format(time, zone, "HH:mm", Lang.IT);
    }

    /** Il giorno: "Oggi", "Ieri", "Lunedì 14" ("Today", "Yesterday", "Monday 14"). */
    public static String day(long time, long now, ZoneId zone, Lang lang) {
        long days = daysAgo(time, now, zone);
        if (days == 0) {
            return lang.pick("Oggi", "Today");
        }
        if (days == 1) {
            return lang.pick("Ieri", "Yesterday");
        }
        String name = format(time, zone, "EEEE d", lang);
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /** Il momento: "oggi alle 14:05", "ieri alle 18:22", "lunedì alle 09:00". */
    public static String moment(long time, long now, ZoneId zone, Lang lang) {
        long days = daysAgo(time, now, zone);
        String hour = lang.pick(" alle ", " at ") + clock(time, zone);
        if (days == 0) {
            return lang.pick("oggi", "today") + hour;
        }
        if (days == 1) {
            return lang.pick("ieri", "yesterday") + hour;
        }
        if (days > 1 && days < 7) {
            return lang.pick("", "on ") + format(time, zone, "EEEE", lang) + hour;
        }
        if (lang.isEnglish()) {
            return "on " + format(time, zone, "d MMMM", lang) + hour;
        }
        return italianDate(time, zone) + hour;
    }

    /** "il 7 dicembre", ma "l'8 dicembre", "l'11 dicembre" e "il 1º dicembre". */
    private static String italianDate(long time, ZoneId zone) {
        int day = at(time, zone).getDayOfMonth();
        if (day == 8 || day == 11) {
            return "l'" + format(time, zone, "d MMMM", Lang.IT);
        }
        if (day == 1) {
            return "il 1º " + format(time, zone, "MMMM", Lang.IT);
        }
        return "il " + format(time, zone, "d MMMM", Lang.IT);
    }

    /** Da quando: "dalle 13:20", "da ieri", "da 3 giorni" ("since 13:20", "for 3 days"). */
    public static String since(long start, long now, ZoneId zone, Lang lang) {
        long days = daysAgo(start, now, zone);
        // Appena passata la mezzanotte, "da ieri" per un'ora fa farebbe pensare a molto di più
        if (days <= 0 || now - start < 12 * HOUR) {
            return lang.pick("dalle ", "since ") + clock(start, zone);
        }
        if (days == 1) {
            return lang.pick("da ieri", "since yesterday");
        }
        return lang.pick("da " + days + " giorni", "for " + days + " days");
    }

    /** Quanto tempo fa, per le ore vicine: "adesso", "5 min fa", "3 h fa" ("now", "5 min ago"). */
    public static String ago(long time, long now, Lang lang) {
        long passed = Math.max(0, now - time);
        if (passed < MINUTE) {
            return lang.pick("adesso", "now");
        }
        if (passed < HOUR) {
            return lang.pick(passed / MINUTE + " min fa", passed / MINUTE + " min ago");
        }
        return lang.pick(passed / HOUR + " h fa", passed / HOUR + " h ago");
    }

    /** Durata: "meno di un minuto", "25 min", "3 h 20 min", "2 giorni". */
    public static String duration(long milliseconds, Lang lang) {
        if (milliseconds < MINUTE) {
            return lang.pick("meno di un minuto", "less than a minute");
        }
        if (milliseconds < HOUR) {
            return milliseconds / MINUTE + " min";
        }
        if (milliseconds < DAY) {
            long minutes = milliseconds % HOUR / MINUTE;
            if (minutes == 0) {
                return milliseconds / HOUR + " h";
            }
            return milliseconds / HOUR + " h " + minutes + " min";
        }
        long days = milliseconds / DAY;
        if (days == 1) {
            return lang.pick("un giorno", "one day");
        }
        return days + lang.pick(" giorni", " days");
    }

    /** Mezzanotte del giorno che cade tanti giorni prima di adesso: tiene conto dell'ora legale. */
    public static long midnight(long now, int daysBefore, ZoneId zone) {
        LocalDate date = at(now, zone).toLocalDate().minusDays(daysBefore);
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }
}
