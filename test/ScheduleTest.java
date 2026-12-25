package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

/**
 * Collaudi degli orari del telecomando: la prossima volta è quella giusta anche attraverso il
 * cambio dell'ora legale e nei soli giorni scelti; una volta sola non si ripete; ciò che si salva
 * si ritrova, e una riga rovinata o di una versione futura si salta.
 */
public class ScheduleTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final TimeZone ROME = TimeZone.getTimeZone("Europe/Rome");

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name + ": atteso «" + expected + "», ottenuto «"
                + actual + "»");
        }
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        GregorianCalendar when = new GregorianCalendar(ROME);
        when.clear();
        when.set(year, month - 1, day, hour, minute, 0);
        return when.getTimeInMillis();
    }

    /** "29/3 7:30", nel fuso di Roma. */
    private static String clock(long millis) {
        GregorianCalendar when = new GregorianCalendar(ROME);
        when.setTimeInMillis(millis);
        return when.get(Calendar.DAY_OF_MONTH) + "/" + (when.get(Calendar.MONTH) + 1) + " "
            + when.get(Calendar.HOUR_OF_DAY) + ":" + when.get(Calendar.MINUTE);
    }

    public static void main(String[] args) {
        // Il 29 marzo 2026 in Italia le 2:00 diventano le 3:00; il 25 ottobre le 3:00 tornano 2:00
        Schedule morning = Schedule.weekly("ble:AA", "Accendi", 7, 30, Schedule.EVERY_DAY);
        long spring = morning.next(at(2026, 3, 28, 8, 0), ROME);
        check("Ogni giorno: domani alla stessa ora dell'orologio, anche dopo il cambio",
            "29/3 7:30 " + (22 * 60 + 30), clock(spring) + " "
            + (spring - at(2026, 3, 28, 8, 0)) / 60000);
        Schedule night = Schedule.weekly("ble:AA", "Spegni", 2, 30, Schedule.EVERY_DAY);
        check("Un'ora che quel giorno non esiste diventa quella dopo", "29/3 3:30",
            clock(night.next(at(2026, 3, 28, 12, 0), ROME)));
        long autumn = night.next(at(2026, 10, 25, 1, 0), ROME);
        check("Un'ora che esiste due volte parte una volta sola", "25/10 2:30 26/10 2:30",
            clock(autumn) + " " + clock(night.next(autumn, ROME)));

        // Il 27 dicembre 2026 è domenica
        Schedule monday = Schedule.weekly("ble:AA", "Accendi", 7, 30, 1);
        long first = monday.next(at(2026, 12, 27, 10, 0), ROME);
        check("Solo nei giorni scelti, e mai due volte nello stesso minuto", "28/12 7:30 4/1 7:30",
            clock(first) + " " + clock(monday.next(first, ROME)));
        check("Senza giorni non c'è", "null",
            Schedule.weekly("ble:AA", "Accendi", 7, 30, 0));

        Schedule once = Schedule.once("ble:AA", "Cancello", 7, 30, at(2026, 12, 27, 10, 0), ROME);
        check("Una volta: la prossima, poi mai più", "28/12 7:30 0",
            clock(once.next(at(2026, 12, 27, 10, 1), ROME)) + " " + once.next(once.at, ROME));

        List<Schedule> all = new ArrayList<Schedule>();
        morning.id = Schedule.freeId(all);
        all.add(morning);
        once.id = Schedule.freeId(all);
        all.add(once);
        monday.id = 7;
        all.add(monday);
        String saved = Schedule.save(all);
        List<Schedule> back = Schedule.load(saved);
        check("Si ritrovano uguali", Schedule.save(all), Schedule.save(back));
        check("Per chi legge", "ogni giorno alle 7:30 | una volta, alle 7:30 | Mon at 7:30",
            back.get(0).describe(Lang.IT) + " | " + back.get(1).describe(Lang.IT) + " | "
            + back.get(2).describe(Lang.EN));
        String broken = saved + "2\t3\t127\t7\t30\t0\tble:AA\tFuturo\n"
            + "1\t4\t127\t25\t30\t0\tble:AA\tOra sbagliata\n"
            + "1\t5\t0\t7\t30\t0\tble:AA\tUna volta senza quando\n"
            + "1\t1\t127\t7\t30\t0\tble:AA\tNumero già usato\n"
            + "1\tx\n\u0000\t\t\n";
        check("Righe rovinate o di versioni future si saltano", 3, Schedule.load(broken).size());
        StringBuilder many = new StringBuilder();
        for (int id = 1; id <= 30; id++) {
            many.append("1\t").append(id).append("\t127\t7\t30\t0\tble:AA\tP").append(id)
                .append('\n');
        }
        check("Mai più del massimo", Schedule.MAX, Schedule.load(many.toString()).size());
        check("Un nome con una tabulazione non si salva", "null",
            Schedule.weekly("ble:AA", "a\tb", 7, 30, 1));

        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
