package com.ciunix.sentinella;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.List;
import java.util.TimeZone;

/**
 * Gli orari della persona sul telefono: dove stanno (Schedule, nelle preferenze private) e le
 * sveglie di Android che li fanno partire. Sveglie esatte anche a schermo spento
 * (setExactAndAllowWhileIdle, API 23): con targetSdk 29 non serve SCHEDULE_EXACT_ALARM, che
 * Android chiede solo alle app fatte per l'API 31 o più. La sveglia avvia TimerService, che
 * manda il comando. Un riavvio cancella le sveglie: le riarma GuardService.BootReceiver.
 */
class Timers {

    private static final String KEY = "remote_timers";
    private static final Object LOCK = new Object();

    private Timers() {
    }

    static List<Schedule> load(Context context) {
        return Schedule.load(Inspector.preferences(context).getString(KEY, ""));
    }

    private static void save(Context context, List<Schedule> all) {
        Inspector.preferences(context).edit().putString(KEY, Schedule.save(all)).apply();
    }

    /** Gli orari di un pulsante, o di tutto l'apparecchio se button è null. */
    static List<Schedule> of(Context context, String key, String button) {
        return Schedule.of(load(context), key, button);
    }

    /** Lo aggiunge e arma la sua sveglia; falso se gli orari sono già tutti presi. */
    static boolean add(Context context, Schedule timer) {
        synchronized (LOCK) {
            List<Schedule> all = load(context);
            timer.id = Schedule.freeId(all);
            if (timer.id == 0) {
                return false;
            }
            all.add(timer);
            save(context, all);
        }
        rearm(context);
        return true;
    }

    static void remove(Context context, int id) {
        synchronized (LOCK) {
            List<Schedule> all = load(context);
            for (int index = all.size() - 1; index >= 0; index--) {
                if (all.get(index).id == id) {
                    all.remove(index);
                }
            }
            save(context, all);
        }
        rearm(context);
    }

    /** Il pulsante, o con button null l'apparecchio, non c'è più: i suoi orari se ne vanno. */
    static void forget(Context context, String key, String button) {
        for (Schedule timer : of(context, key, button)) {
            remove(context, timer.id);
        }
    }

    /** Un pulsante ha un nome nuovo, o un apparecchio una chiave nuova: gli orari lo seguono. */
    static void rename(Context context, String key, String oldButton, String newKey,
                       String newButton) {
        synchronized (LOCK) {
            List<Schedule> all = load(context);
            for (Schedule timer : all) {
                if (timer.key.equals(key)
                        && (oldButton == null || timer.button.equals(oldButton))) {
                    timer.key = newKey;
                    if (newButton != null) {
                        timer.button = newButton;
                    }
                }
            }
            save(context, all);
        }
    }

    /** L'orario con questo numero, null se non c'è più. */
    static Schedule get(Context context, int id) {
        for (Schedule timer : load(context)) {
            if (timer.id == id) {
                return timer;
            }
        }
        return null;
    }

    /**
     * Riarma tutte le sveglie dalla lista salvata: ognuna alla sua prossima volta. Una volta sola
     * già passata (il telefono era spento) si toglie senza partire.
     */
    static void rearm(Context context) {
        Context app = context.getApplicationContext();
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) {
            return;
        }
        long now = System.currentTimeMillis();
        TimeZone zone = TimeZone.getDefault();
        try {
            for (int id = 1; id <= Schedule.MAX; id++) {
                alarms.cancel(pending(app, id, 0));
            }
            synchronized (LOCK) {
                List<Schedule> all = load(app);
                for (int index = all.size() - 1; index >= 0; index--) {
                    long when = all.get(index).next(now, zone);
                    if (when == 0) {
                        all.remove(index);
                    } else {
                        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when,
                            pending(app, all.get(index).id, when));
                    }
                }
                save(app, all);
            }
        } catch (RuntimeException refused) {
            // Un telefono che rifiuta le sveglie esatte: gli orari restano, e si riprova al
            // prossimo riavvio o al prossimo orario messo
        }
    }

    /** La sveglia di un orario: avvia TimerService in primo piano, anche ad app chiusa. */
    private static PendingIntent pending(Context app, int id, long when) {
        Intent intent = new Intent(app, TimerService.class);
        intent.putExtra(TimerService.EXTRA_ID, id);
        intent.putExtra(TimerService.EXTRA_AT, when);
        return PendingIntent.getForegroundService(app, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
