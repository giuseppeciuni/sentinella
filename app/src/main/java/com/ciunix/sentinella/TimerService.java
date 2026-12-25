package com.ciunix.sentinella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Manda il pulsante o la sequenza di un orario quando suona la sua sveglia: un collegamento
 * senza pagina, un solo tentativo e mai ripetuto, al più 30 secondi, poi un avviso con com'è
 * andata. È un servizio in primo piano perché Android lo lasci finire a schermo spento:
 * BroadcastReceiver.goAsync dà 10 secondi, 30 solo a volte, e un Bluetooth che si collega e
 * chiede le funzioni ne può volere di più. Con targetSdk 29 Android lascia avviare un servizio in
 * primo piano dallo sfondo; lo avvia la sveglia stessa (PendingIntent.getForegroundService).
 * Chiesto dal proprietario (dicembre 2026): sono orari che la persona ha messo lei, per i suoi
 * apparecchi.
 */
public class TimerService extends Service {

    static final String EXTRA_ID = "timer_id";
    static final String EXTRA_AT = "timer_at";
    /** Quanto può durare un orario, collegamento compreso: dopo, non parte più nulla. */
    static final long DEADLINE_MS = 30000L;
    private static final long STEP_GAP_MS = 800L;
    private static final String CHANNEL = "timers";
    private static final int WORKING_ID = 7000;
    private static final int FIRST_ID = 7001;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Le sveglie arrivate mentre un altro orario era in corso: uno per volta. */
    private final List<long[]> waiting = new ArrayList<long[]>();
    private Job job = null;
    private PowerManager.WakeLock wake = null;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Subito: Android chiude chi non si mette in primo piano entro pochi secondi
        startForeground(WORKING_ID, working());
        if (wake == null) {
            PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sentinella:orario");
                wake.setReferenceCounted(false);
            }
        }
        if (intent != null) {
            waiting.add(new long[] {intent.getIntExtra(EXTRA_ID, 0),
                intent.getLongExtra(EXTRA_AT, 0)});
        }
        next();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (job != null) {
            job.close();
        }
        main.removeCallbacksAndMessages(null);
        if (wake != null && wake.isHeld()) {
            wake.release();
        }
        super.onDestroy();
    }

    private void next() {
        if (job != null) {
            return;
        }
        if (waiting.isEmpty()) {
            if (wake != null && wake.isHeld()) {
                wake.release();
            }
            stopForeground(true);
            stopSelf();
            return;
        }
        long[] first = waiting.remove(0);
        if (wake != null) {
            // Lo schermo è spento: senza, il telefono si riaddormenta a metà collegamento
            wake.acquire(DEADLINE_MS + 5000L);
        }
        job = new Job((int) first[0], first[1]);
        job.begin();
    }

    // ---------------------------------------------------------------- un orario

    /** Come finisce un orario, per l'avviso. */
    private enum End { SENT, FAILED, UNKNOWN, STOPPED }

    private final class Job implements RemoteLink.Watcher {
        private final int id;
        private final long planned;
        private Schedule timer = null;
        private RemoteLink link = null;
        private boolean network = false;
        private List<RemoteButton> steps = new ArrayList<RemoteButton>();
        /** Quanti passi sono partiti; -1 finché non è partito nulla. */
        private int at = -1;
        /** Vero dal momento in cui un passo è stato mandato e non si sa ancora com'è andato. */
        private boolean asked = false;
        private boolean over = false;

        Job(int id, long planned) {
            this.id = id;
            this.planned = planned;
        }

        private final Runnable deadline = new Runnable() {
            @Override
            public void run() {
                if (asked) {
                    end(End.UNKNOWN, "");
                } else {
                    end(End.FAILED, s(R.string.rem_timer_slow));
                }
            }
        };

        private final Runnable step = new Runnable() {
            @Override
            public void run() {
                if (over || !RemotePages.canSend(link, network)) {
                    end(End.STOPPED, "");
                    return;
                }
                RemoteButton button = steps.get(at);
                asked = true;
                link.send(button.target, button.code);
            }
        };

        void begin() {
            timer = Timers.get(TimerService.this, id);
            if (timer == null) {
                // Tolto intanto: nessun avviso, non c'era più nulla da mandare
                finish();
                return;
            }
            if (timer.isOnce()) {
                Timers.remove(TimerService.this, id);
            } else {
                Timers.rearm(TimerService.this);
            }
            if (System.currentTimeMillis() - planned > Schedule.LATE_MS) {
                end(End.FAILED, s(R.string.rem_timer_late));
                return;
            }
            if (RemoteLink.isBusy()) {
                // Un collegamento nuovo chiuderebbe quello della pagina che la persona sta usando
                end(End.FAILED, s(R.string.rem_timer_busy));
                return;
            }
            List<RemoteButton> all = RemoteStore.buttons(TimerService.this, timer.key);
            for (RemoteButton button : all) {
                if (button.name.equals(timer.button) && button.isSequence()) {
                    steps = RemoteButton.stepsOf(button, all);
                } else if (button.name.equals(timer.button)) {
                    steps.add(button);
                }
            }
            if (steps.isEmpty()) {
                end(End.FAILED, s(R.string.rem_timer_gone));
                return;
            }
            link = linkFor(timer.key, Locales.lang(TimerService.this), this);
            if (link == null) {
                end(End.FAILED, s(R.string.rem_timer_unreachable));
                return;
            }
            main.postDelayed(deadline, DEADLINE_MS);
            link.start();
        }

        /** Il collegamento senza pagina: solo a ciò che la persona ha segnato suo, come lì. */
        private RemoteLink linkFor(String key, Lang lang, RemoteLink.Watcher watcher) {
            Context context = TimerService.this;
            if (DevicePages.isSignal(key)) {
                if (!Inspector.trustedKeys(context).contains(key)) {
                    return null;
                }
                Verdict.Finding finding = Bonds.describe(context, key, lang);
                if (finding != null && !RemotePages.suits(finding)) {
                    return null;
                }
                BluetoothDevice device = Bonds.reach(context, key);
                if (device == null) {
                    return null;
                }
                // Chi non si accoppia non ha porta seriale; per gli altri BleLink rifiuta da sé
                // apparecchi medici, tracker e funzioni riservate
                if (finding != null && device.getType() == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
                    return new SerialLink(context, device, lang, watcher);
                }
                return new BleLink(context, device, lang, watcher);
            }
            Census census = Inspector.census(context);
            Census.Net net = Inspector.shownNet(context);
            Census.Entry entry = null;
            if (net != null) {
                entry = census.entry(net, key);
            }
            if (entry == null) {
                return null;
            }
            Verdict.Finding finding = Verdict.describe(entry.device, entry.key,
                census.knownFor(entry.key), lang);
            if (!finding.trusted || !RemotePages.suits(finding)) {
                return null;
            }
            network = true;
            // NetLink controlla da sé che il telefono sia nella rete dell'apparecchio, e il MAC
            return new NetLink(context, entry.device, RemoteStore.tokens(context, key), lang,
                watcher);
        }

        @Override
        public void onState() {
            if (over || link == null) {
                return;
            }
            if (at < 0 && RemotePages.canSend(link, network)) {
                at = 0;
                step.run();
                return;
            }
            RemoteLink.State state = link.state;
            boolean stuck = state == RemoteLink.State.SILENT || state == RemoteLink.State.LOST
                || state == RemoteLink.State.REFUSED || state == RemoteLink.State.UNAVAILABLE
                || state == RemoteLink.State.CLOSED && !network;
            if (stuck && !asked && at < 0) {
                end(End.FAILED, s(R.string.rem_timer_unreachable));
            }
        }

        @Override
        public void onResult(RemoteLink.Result result, String words) {
            if (over) {
                return;
            }
            asked = false;
            boolean good = result == RemoteLink.Result.DONE || result == RemoteLink.Result.SENT;
            if (good && at + 1 < steps.size()) {
                at = at + 1;
                main.postDelayed(step, STEP_GAP_MS);
            } else if (good) {
                end(End.SENT, "");
            } else if (result == RemoteLink.Result.UNKNOWN) {
                end(End.UNKNOWN, "");
            } else if (at > 0) {
                end(End.STOPPED, words);
            } else {
                end(End.FAILED, words);
            }
        }

        @Override
        public void onHeard(byte[] value, boolean wanted) {
            // Ciò che l'apparecchio dice da sé non cambia com'è andato l'orario
        }

        /** Mai più di una volta: poi il collegamento si chiude e si dice com'è andata. */
        private void end(End how, String why) {
            if (over) {
                return;
            }
            over = true;
            tell(how, why);
            finish();
        }

        private void finish() {
            over = true;
            close();
            job = null;
            next();
        }

        void close() {
            main.removeCallbacks(deadline);
            main.removeCallbacks(step);
            if (link != null) {
                link.leave();
                link = null;
            }
        }

        private void tell(End how, String why) {
            Context localized = Locales.wrap(TimerService.this);
            String name = timer.button;
            String title = localized.getString(R.string.rem_timer_sent, name);
            String text = timer.describe(Locales.lang(TimerService.this));
            if (how == End.FAILED) {
                title = localized.getString(R.string.rem_timer_failed, name);
                text = why;
            } else if (how == End.UNKNOWN) {
                title = localized.getString(R.string.rem_timer_unknown, name);
                text = localized.getString(R.string.rem_unknown);
            } else if (how == End.STOPPED) {
                title = localized.getString(R.string.rem_timer_stopped, name);
                text = localized.getString(R.string.rem_timer_steps, at, steps.size()) + " " + why;
            }
            notice(FIRST_ID + id, title, text.trim(), timer.key);
        }

        private String s(int resource) {
            return Locales.wrap(TimerService.this).getString(resource);
        }
    }

    // ---------------------------------------------------------------- avvisi

    private NotificationManager channel() {
        Context localized = Locales.wrap(this);
        NotificationManager manager = (NotificationManager)
            getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel made = new NotificationChannel(CHANNEL,
            localized.getString(R.string.rem_timer_channel),
            NotificationManager.IMPORTANCE_DEFAULT);
        made.setDescription(localized.getString(R.string.rem_timer_channel_text));
        manager.createNotificationChannel(made);
        return manager;
    }

    private Notification working() {
        channel();
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_remote)
            .setContentTitle(Locales.wrap(this).getString(R.string.rem_timer_working))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build();
    }

    /** Toccato, apre il telecomando dell'apparecchio: senza il segreto, non manda nulla. */
    private void notice(int noticeId, String title, String text, String key) {
        NotificationManager manager = channel();
        Intent open = new Intent(this, MainActivity.class);
        open.setAction(RemotePages.ACTION_SHORTCUT);
        open.putExtra(RemotePages.EXTRA_KEY, key);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_remote)
            .setContentTitle(title)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(this, noticeId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true);
        if (!text.isEmpty()) {
            builder.setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text));
        }
        manager.notify(noticeId, builder.build());
    }
}
