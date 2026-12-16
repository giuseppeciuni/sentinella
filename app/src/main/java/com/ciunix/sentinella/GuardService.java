package com.ciunix.sentinella;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Controllo continuo: esamina ogni rete Wi-Fi a cui il telefono si collega e poi, ogni pochi
 * minuti, guarda chi è entrato, chi è uscito e quali tracker ci sono nei paraggi. È ciò che
 * riempie lo storico dei dispositivi. Se trova qualcosa di sospetto avvisa con una notifica.
 */
public class GuardService extends Service {

    public static final String KEY_ENABLED = "guard_enabled";
    private static final String KEY_ALERT_SIGNATURE = "alert_signature";
    private static final String KEY_ALERT_TIME = "alert_time";
    private static final String CHANNEL_STATUS = "status";
    private static final String CHANNEL_ALERT = "alert";
    private static final int STATUS_ID = 1;
    private static final int ALERT_ID = 2;
    private static final long SETTLE_MS = 3000L;
    private static final long REPEAT_AFTER_MS = 30L * 60L * 1000L;
    private static final long REUSE_MS = 2L * 60L * 1000L;
    /**
     * Distanza fra due giri. A telefono fermo e schermo spento Android la allunga da solo a
     * circa dieci minuti.
     */
    private static final long TICK_MS = 5L * 60L * 1000L;
    /** Ogni quanto rifare il controllo completo della stessa rete. */
    private static final long FULL_EVERY_MS = 3L * 60L * 60L * 1000L;
    private static final long TRACKERS_EVERY_MS = 15L * 60L * 1000L;
    private static final long RENOTIFY_AFTER_MS = 12L * 60L * 60L * 1000L;

    /** Servizio acceso in questo momento, oppure null: la sveglia lo cerca qui. */
    private static volatile GuardService running = null;

    private HandlerThread workerThread;
    private Handler worker;
    private ConnectivityManager.NetworkCallback callback;
    private String lastKey = "";
    private long lastCheck = 0;
    private long lastTrackers = 0;
    private volatile boolean destroyed = false;

    private final Runnable networkJob = new Runnable() {
        @Override
        public void run() {
            checkNetwork();
        }
    };

    /**
     * Sveglia periodica. Passa dal sistema e non da un timer interno, perché a schermo spento
     * il processore si ferma e un timer interno con lui.
     */
    public static class TickReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            GuardService service = running;
            if (service != null) {
                service.tick();
            } else {
                // Il sistema aveva chiuso il servizio: lo riaccendo
                startIfEnabled(context);
            }
        }
    }

    /** Riaccende il controllo dopo il riavvio del telefono o l'aggiornamento dell'app. */
    public static class BootReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            startIfEnabled(context);
        }
    }

    public static boolean isEnabled(Context context) {
        return Inspector.preferences(context).getBoolean(KEY_ENABLED, false);
    }

    /** Accende o spegne il controllo continuo e lo ricorda. */
    public static void setEnabled(Context context, boolean enabled) {
        Inspector.preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
        Intent intent = new Intent(context, GuardService.class);
        if (enabled) {
            start(context, intent);
        } else {
            context.stopService(intent);
        }
    }

    public static void startIfEnabled(Context context) {
        if (isEnabled(context)) {
            start(context, new Intent(context, GuardService.class));
        }
    }

    private static void start(Context context, Intent intent) {
        try {
            context.startForegroundService(intent);
        } catch (RuntimeException error) {
            // Il sistema può vietare l'avvio in certi momenti: riproverà all'apertura dell'app
        }
    }

    /**
     * Crea i canali. Da Android 13 la prima creazione fa comparire la richiesta per le
     * notifiche.
     */
    public static void createChannels(Context context) {
        NotificationManager manager = (NotificationManager)
            context.getSystemService(Context.NOTIFICATION_SERVICE);
        Context localized = Locales.wrap(context.getApplicationContext());
        NotificationChannel alert = new NotificationChannel(CHANNEL_ALERT,
            localized.getString(R.string.notif_channel_alert),
            NotificationManager.IMPORTANCE_HIGH);
        alert.setDescription(localized.getString(R.string.notif_channel_alert_text));
        manager.createNotificationChannel(alert);
        NotificationChannel status = new NotificationChannel(CHANNEL_STATUS,
            localized.getString(R.string.menu_guard), NotificationManager.IMPORTANCE_LOW);
        status.setDescription(localized.getString(R.string.notif_channel_status_text));
        manager.createNotificationChannel(status);
    }

    /** Dopo un cambio di lingua: i canali prendono il nome nuovo, le notifiche al prossimo giro. */
    public static void onLanguageChanged(Context context) {
        createChannels(context);
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    /** Testo nella lingua scelta adesso: il servizio può essere nato prima del cambio. */
    private String text(int id, Object... args) {
        return Locales.wrap(getApplicationContext()).getString(id, args);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels(this);
        workerThread = new HandlerThread("sentinella-guard");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        try {
            startForeground(STATUS_ID, statusNotification(text(R.string.notif_waiting)));
        } catch (RuntimeException error) {
            // Senza il permesso richiesto dal sistema il servizio non può restare attivo
            stopSelf();
            return;
        }
        running = this;
        registerCallback();
        scheduleTick();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        running = null;
        alarms().cancel(tickIntent());
        if (callback != null) {
            try {
                connectivity().unregisterNetworkCallback(callback);
            } catch (RuntimeException ignored) {
                // Già rimosso
            }
        }
        if (worker != null) {
            worker.removeCallbacksAndMessages(null);
        }
        if (workerThread != null) {
            workerThread.quitSafely();
        }
        super.onDestroy();
    }

    private AlarmManager alarms() {
        return (AlarmManager) getSystemService(Context.ALARM_SERVICE);
    }

    private PendingIntent tickIntent() {
        return PendingIntent.getBroadcast(this, 0, new Intent(this, TickReceiver.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void scheduleTick() {
        alarms().setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + TICK_MS, tickIntent());
    }

    /** Un giro di controllo, avviato dalla sveglia. */
    private void tick() {
        if (destroyed) {
            return;
        }
        // Preso subito: il processore può riaddormentarsi appena la sveglia è stata consegnata
        final PowerManager.WakeLock lock = acquireWakeLock();
        worker.post(new Runnable() {
            @Override
            public void run() {
                try {
                    patrol();
                } catch (RuntimeException ignored) {
                    // Riproverà al prossimo giro
                } finally {
                    if (!destroyed) {
                        scheduleTick();
                    }
                    lock.release();
                }
            }
        });
    }

    /** Guarda chi c'è in rete; senza Wi-Fi cerca soltanto i tracker. */
    private void patrol() {
        // Non disturbo un controllo avviato dall'utente
        if (Inspector.isRunning()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        String key = Inspector.currentNetworkKey(this);
        if (key == null) {
            if (lastTrackers == 0 || now - lastTrackers >= TRACKERS_EVERY_MS) {
                checkTrackers();
            }
            return;
        }
        int mode = Inspector.MODE_QUICK;
        if (!Inspector.hadFullCheck(key, FULL_EVERY_MS)) {
            mode = Inspector.MODE_FULL;
        }
        Inspector.Outcome outcome = Inspector.check(this, mode, true);
        lastTrackers = now;
        boolean valid = outcome.input.scan != null && !outcome.input.scan.cancelled;
        if (valid) {
            report(outcome, true);
        }
    }

    private ConnectivityManager connectivity() {
        return (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private void registerCallback() {
        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                scheduleNetworkCheck();
            }

            @Override
            public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
                // L'indirizzo arriva dopo il collegamento: ricontrollo quando cambia
                scheduleNetworkCheck();
            }

            @Override
            public void onLost(Network network) {
                worker.removeCallbacks(networkJob);
                showStatus(text(R.string.notif_waiting));
            }
        };
        // Accetto anche reti senza Internet, come quelle create dalle telecamere
        NetworkRequest request = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build();
        try {
            connectivity().registerNetworkCallback(request, callback);
        } catch (RuntimeException error) {
            callback = null;
        }
    }

    /** Più segnali ravvicinati producono un solo controllo, a rete assestata. */
    private void scheduleNetworkCheck() {
        worker.removeCallbacks(networkJob);
        worker.postDelayed(networkJob, SETTLE_MS);
    }

    private PowerManager.WakeLock acquireWakeLock() {
        PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock lock =
            power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sentinella:check");
        lock.setReferenceCounted(false);
        lock.acquire(7L * 60L * 1000L);
        return lock;
    }

    // ---------------------------------------------------------------- controllo della rete

    private void checkNetwork() {
        PowerManager.WakeLock lock = acquireWakeLock();
        try {
            String key = waitForNetwork();
            if (key == null) {
                showStatus(text(R.string.notif_waiting));
                return;
            }
            long now = SystemClock.elapsedRealtime();
            // Evito controlli ripetuti quando il segnale va e viene
            if (key.equals(lastKey) && now - lastCheck < REPEAT_AFTER_MS) {
                return;
            }
            Inspector.Outcome outcome = recentOutcome(key);
            if (outcome == null) {
                showStatus(text(R.string.notif_checking, Inspector.networkName(this)));
                outcome = Inspector.check(this, Inspector.MODE_FULL, true);
            }
            boolean valid = outcome.input.scan != null && !outcome.input.scan.cancelled
                && key.equals(Inspector.currentNetworkKey(this));
            if (!valid) {
                // Rete cambiata o controllo interrotto: l'esito non è affidabile.
                // Se c'è una rete nuova, il sistema lo segnala e il controllo riparte.
                showStatus(text(R.string.notif_interrupted));
                return;
            }
            lastKey = key;
            lastCheck = now;
            report(outcome, true);
        } catch (RuntimeException error) {
            showStatus(text(R.string.notif_failed));
        } finally {
            lock.release();
        }
    }

    /** Attende che il router assegni un indirizzo al telefono. */
    private String waitForNetwork() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String key = Inspector.currentNetworkKey(this);
            if (key != null) {
                return key;
            }
            SystemClock.sleep(2000);
        }
        return null;
    }

    /** Se l'utente ha appena controllato a mano la stessa rete, uso quell'esito. */
    private Inspector.Outcome recentOutcome(String key) {
        Inspector.Outcome last = Inspector.getLastOutcome();
        if (last == null || last.input == null || last.input.scan == null) {
            return null;
        }
        boolean recent = System.currentTimeMillis() - last.time < REUSE_MS;
        if (recent && key.equals(last.networkKey) && !Inspector.isRunning()) {
            return last;
        }
        return null;
    }

    // ---------------------------------------------------------------- controllo dei tracker

    private void checkTrackers() {
        if (!Inspector.hasLocationPermission(this)) {
            return;
        }
        lastTrackers = SystemClock.elapsedRealtime();
        report(Inspector.check(this, Inspector.MODE_TRACKERS, true), false);
    }

    // ---------------------------------------------------------------- notifiche

    private void report(Inspector.Outcome outcome, boolean updateStatus) {
        Verdict verdict = outcome.verdict;
        String name = outcome.input.networkName;
        if (name.isEmpty()) {
            name = text(R.string.notif_nearby);
        }
        String title = verdict.alertTitle();
        if (title == null) {
            // Tolgo l'avviso solo se un controllo completo non trova davvero nulla da segnalare,
            // e allora dimentico la firma così un eventuale ritorno torna ad avvisare. Se il giro
            // è incompleto, o un apparecchio ha solo saltato una risposta, lascio l'avviso dov'è:
            // un sospetto non deve sparire per un giro storto.
            if (verdict.level == Verdict.Level.CLEAR) {
                notifications().cancel(ALERT_ID);
                clearAlertMemory();
            }
            if (updateStatus) {
                if (verdict.level == Verdict.Level.CLEAR) {
                    showStatus(text(R.string.notif_clear, name));
                } else if (verdict.level == Verdict.Level.INCOMPLETE) {
                    showStatus(text(R.string.notif_incomplete, name));
                } else {
                    showStatus(text(R.string.notif_to_check, name));
                }
            }
            return;
        }
        int count = verdict.notifiableCount();
        if (updateStatus) {
            showStatus(text(R.string.notif_found, name));
        }
        if (alreadyNotified(outcome.networkKey + "#" + verdict.signature())) {
            return;
        }
        String text = text(R.string.notif_tap);
        if (count > 1) {
            text = text(R.string.notif_and_more, count - 1) + " " + text;
        }
        if (outcome.wifiConnected) {
            text = text(R.string.notif_network, name) + " " + text;
        }
        Notification alert = new Notification.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build();
        notifications().notify(ALERT_ID, alert);
    }

    /** Vero se lo stesso avviso è già stato dato da poco: non lo ripeto a ogni collegamento. */
    private boolean alreadyNotified(String signature) {
        SharedPreferences preferences = Inspector.preferences(this);
        long now = System.currentTimeMillis();
        boolean same = signature.equals(preferences.getString(KEY_ALERT_SIGNATURE, ""));
        long elapsed = now - preferences.getLong(KEY_ALERT_TIME, 0L);
        if (same && elapsed >= 0 && elapsed < RENOTIFY_AFTER_MS) {
            return true;
        }
        preferences.edit().putString(KEY_ALERT_SIGNATURE, signature)
            .putLong(KEY_ALERT_TIME, now).apply();
        return false;
    }

    /** Dimentica l'ultimo avviso dato, così lo stesso sospetto, se ritorna, viene rinotificato. */
    private void clearAlertMemory() {
        Inspector.preferences(this).edit()
            .remove(KEY_ALERT_SIGNATURE).remove(KEY_ALERT_TIME).apply();
    }

    private NotificationManager notifications() {
        return (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private void showStatus(String text) {
        // Un controllo che finisce dopo lo spegnimento non deve far ricomparire la notifica
        if (destroyed) {
            return;
        }
        notifications().notify(STATUS_ID, statusNotification(text));
    }

    private Notification statusNotification(String text) {
        return new Notification.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(text(R.string.notif_active))
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build();
    }

    private PendingIntent openApp() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
