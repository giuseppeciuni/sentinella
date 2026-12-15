package com.ciunix.sentinella;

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
 * Protezione automatica: controlla ogni rete Wi-Fi a cui il telefono si collega e,
 * ogni tanto, i tracker Bluetooth nei paraggi. Se trova qualcosa, avvisa con una notifica.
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
    private static final long TRACKERS_EVERY_MS = 15L * 60L * 1000L;
    private static final long RENOTIFY_AFTER_MS = 12L * 60L * 60L * 1000L;
    private static final String WAITING = "In attesa di una rete Wi-Fi";

    private HandlerThread workerThread;
    private Handler worker;
    private ConnectivityManager.NetworkCallback callback;
    private String lastKey = "";
    private long lastCheck = 0;
    private volatile boolean destroyed = false;

    private final Runnable networkJob = new Runnable() {
        @Override
        public void run() {
            checkNetwork();
        }
    };

    private final Runnable trackerJob = new Runnable() {
        @Override
        public void run() {
            checkTrackers();
            worker.postDelayed(this, TRACKERS_EVERY_MS);
        }
    };

    /** Riattiva la protezione dopo il riavvio del telefono o l'aggiornamento dell'app. */
    public static class BootReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            startIfEnabled(context);
        }
    }

    public static boolean isEnabled(Context context) {
        return Inspector.preferences(context).getBoolean(KEY_ENABLED, false);
    }

    /** Accende o spegne la protezione automatica e lo ricorda. */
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

    /** Crea i canali. Da Android 13 la prima creazione fa comparire la richiesta per le notifiche. */
    public static void createChannels(Context context) {
        NotificationManager manager = (NotificationManager)
            context.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel alert = new NotificationChannel(CHANNEL_ALERT,
            "Avvisi di sicurezza", NotificationManager.IMPORTANCE_HIGH);
        alert.setDescription("Telecamere, microfoni, tracker e altri sospetti trovati");
        manager.createNotificationChannel(alert);
        NotificationChannel status = new NotificationChannel(CHANNEL_STATUS,
            "Protezione attiva", NotificationManager.IMPORTANCE_LOW);
        status.setDescription("Notifica fissa che tiene accesa la protezione automatica");
        manager.createNotificationChannel(status);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels(this);
        workerThread = new HandlerThread("sentinella-guard");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        try {
            startForeground(STATUS_ID, statusNotification(WAITING));
        } catch (RuntimeException error) {
            // Senza il permesso richiesto dal sistema il servizio non può restare attivo
            stopSelf();
            return;
        }
        registerCallback();
        worker.postDelayed(trackerJob, TRACKERS_EVERY_MS);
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
                showStatus(WAITING);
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
                showStatus(WAITING);
                return;
            }
            long now = SystemClock.elapsedRealtime();
            // Evito controlli ripetuti quando il segnale va e viene
            if (key.equals(lastKey) && now - lastCheck < REPEAT_AFTER_MS) {
                return;
            }
            Inspector.Outcome outcome = recentOutcome(key);
            if (outcome == null) {
                showStatus("Sto controllando la rete " + Inspector.networkName(this));
                outcome = Inspector.check(this, Inspector.MODE_FULL, true);
            }
            boolean valid = outcome.input.scan != null && !outcome.input.scan.cancelled
                && key.equals(Inspector.currentNetworkKey(this));
            if (!valid) {
                // Rete cambiata o controllo interrotto: l'esito non è affidabile.
                // Se c'è una rete nuova, il sistema lo segnala e il controllo riparte.
                showStatus("Controllo interrotto: ripartirà al prossimo collegamento");
                return;
            }
            lastKey = key;
            lastCheck = now;
            report(outcome, true);
        } catch (RuntimeException error) {
            showStatus("Controllo non riuscito: apri Sentinella e riprova");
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
        // Non disturbo un controllo già in corso
        if (Inspector.isRunning() || !Inspector.hasLocationPermission(this)) {
            return;
        }
        PowerManager.WakeLock lock = acquireWakeLock();
        try {
            Inspector.Outcome outcome = Inspector.check(this, Inspector.MODE_TRACKERS, true);
            report(outcome, false);
        } catch (RuntimeException ignored) {
            // Riproverà al prossimo giro
        } finally {
            lock.release();
        }
    }

    // ---------------------------------------------------------------- notifiche

    private void report(Inspector.Outcome outcome, boolean updateStatus) {
        Verdict verdict = outcome.verdict;
        String name = outcome.input.networkName;
        if (name.isEmpty()) {
            name = "Nei paraggi";
        }
        String title = verdict.alertTitle();
        if (title == null) {
            notifications().cancel(ALERT_ID);
            if (updateStatus) {
                if (verdict.level == Verdict.Level.CLEAR) {
                    showStatus(name + ": nessun sospetto trovato (non è una garanzia)");
                } else if (verdict.level == Verdict.Level.INCOMPLETE) {
                    showStatus(name + ": controllo incompleto, apri per i dettagli");
                } else {
                    showStatus(name + ": qualcosa da verificare, apri per i dettagli");
                }
            }
            return;
        }
        int count = verdict.notifiableCount();
        if (updateStatus) {
            showStatus(name + ": apri per vedere che cosa ho trovato");
        }
        if (alreadyNotified(outcome.networkKey + "#" + verdict.signature())) {
            return;
        }
        String text = "Tocca per sapere che cosa fare.";
        if (count > 1) {
            text = "E altre " + (count - 1) + " cose da guardare. " + text;
        }
        if (outcome.wifiConnected) {
            text = "Rete " + name + ". " + text;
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
            .setContentTitle("Protezione automatica attiva")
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
