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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Controllo continuo: esamina ogni rete Wi-Fi a cui il telefono si collega e poi, ogni pochi
 * minuti, guarda chi è entrato, chi è uscito e quali tracker ci sono nei paraggi. È ciò che
 * riempie lo storico dei dispositivi. Se trova qualcosa di sospetto avvisa con una notifica;
 * se l'utente lo chiede, avvisa anche di ogni dispositivo nuovo, su un canale a parte.
 */
public class GuardService extends Service {

    public static final String KEY_ENABLED = "guard_enabled";
    private static final String KEY_TELL_NEW = "guard_tell_new";
    private static final String KEY_ALERT_SIGNATURE = "alert_signature";
    private static final String KEY_ALERT_TIME = "alert_time";
    private static final String CHANNEL_STATUS = "status";
    private static final String CHANNEL_ALERT = "alert";
    private static final String CHANNEL_NEW = "new_devices";
    private static final String CHANNEL_COMEBACK = "comeback";
    /** Un numero per cosa ricomparsa, lontano dagli altri avvisi. */
    private static final int COMEBACK_ID = 5000;
    private static final int STATUS_ID = 1;
    private static final int ALERT_ID = 2;
    private static final int NEW_ID = 3;
    /** Nomi elencati in un avviso di dispositivi nuovi: gli altri sono solo contati. */
    private static final int MAX_NAMES = 8;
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
            Timers.rearm(context);
            startIfEnabled(context);
            // Un riavvio spegne l'ascolto di «Avvisami se mi allontano»: lo riaccendo
            Tethers.rearm(context);
            // E il collegamento di «Trova il telefono», se un apparecchio è scelto
            FindPhone.apply(context);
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

    /** Vero se l'utente vuole un avviso per ogni dispositivo nuovo, non solo per i sospetti. */
    public static boolean isTellingNew(Context context) {
        return Inspector.preferences(context).getBoolean(KEY_TELL_NEW, false);
    }

    public static void setTellingNew(Context context, boolean tell) {
        Inspector.preferences(context).edit().putBoolean(KEY_TELL_NEW, tell).apply();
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
        // Canale suo, d'importanza normale: si può zittire senza perdere gli avvisi di sicurezza
        NotificationChannel newcomers = new NotificationChannel(CHANNEL_NEW,
            localized.getString(R.string.notif_channel_new),
            NotificationManager.IMPORTANCE_DEFAULT);
        newcomers.setDescription(localized.getString(R.string.notif_channel_new_text));
        manager.createNotificationChannel(newcomers);
    }

    /**
     * «Avvisami se ricompare»: una cosa scelta dalla persona è tornata. Anche ad app aperta:
     * l'ascolto dal vivo la sente prima di tutti, e la persona può non guardare lo schermo.
     */
    static void tellComeback(Context context, String key, String label) {
        Context app = context.getApplicationContext();
        Context localized = Locales.wrap(app);
        NotificationManager manager = (NotificationManager)
            app.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL_COMEBACK,
            localized.getString(R.string.back_channel), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(localized.getString(R.string.back_channel_text));
        manager.createNotificationChannel(channel);
        String name = label;
        if (name == null || name.trim().isEmpty()) {
            name = localized.getString(R.string.back_unnamed);
        }
        String text = localized.getString(R.string.back_text);
        Intent open = new Intent(app, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification notice = new Notification.Builder(app, CHANNEL_COMEBACK)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(localized.getString(R.string.back_title, name))
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(app, 4, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build();
        manager.notify(COMEBACK_ID + (key.hashCode() & 0x3FF), notice);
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
        // Non disturbo un controllo avviato dall'utente, né un tracker che sta suonando: mentre è
        // collegato tace, e questo giro non lo troverebbe più. Lo stesso mentre la persona chiede
        // i dati a un apparecchio o lo accoppia: la ricerca disturberebbe il collegamento
        if (Inspector.isRunning() || Ringer.isBusy() || BleReader.isBusy() || Pairing.isBusy()
                || RemoteLink.isBusy()) {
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
        long start = System.currentTimeMillis();
        Inspector.Outcome outcome = Inspector.check(this, mode, true);
        lastTrackers = now;
        boolean valid = outcome.input.scan != null && !outcome.input.scan.cancelled;
        if (valid) {
            report(outcome, true);
            reportNew(outcome, start);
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
            // Un esito riusato viene da un controllo fatto a mano, che l'utente ha già sotto gli
            // occhi: è più vecchio di start e quindi non porta avvisi di dispositivi nuovi
            long start = System.currentTimeMillis();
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
            reportNew(outcome, start);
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

    /**
     * Avviso per i dispositivi comparsi in questo giro, tutti in una notifica: una per giro
     * finirebbe per superare il limite di Android, che allora scarta anche gli avvisi di
     * sicurezza. Restano fuori quelli già segnalati come sospetti e quelli che l'utente conosce.
     * start: inizio del giro, per non ripetere i nomi di un controllo precedente.
     */
    private void reportNew(Inspector.Outcome outcome, long start) {
        if (!isTellingNew(this)) {
            return;
        }
        NetworkScanner.Result scan = outcome.input.scan;
        Census census = Inspector.census(this);
        Census.Net net = census.find(outcome.input.networkName, scan.gatewayIp, scan.gatewayMac);
        if (net == null) {
            return;
        }
        Map<String, Verdict.Finding> findings = new HashMap<String, Verdict.Finding>();
        for (Verdict.Finding finding : outcome.verdict.findings) {
            findings.put(finding.key, finding);
        }
        List<String> names = new ArrayList<String>();
        for (Census.Entry entry : census.newcomers(net, start)) {
            Verdict.Finding finding = findings.get(entry.key);
            boolean ownPhone = entry.device.ip.equals(scan.localIp);
            if (finding == null || finding.trusted || finding.isNotifiable() || ownPhone) {
                continue;
            }
            names.add(finding.name);
        }
        if (names.isEmpty()) {
            return;
        }
        String title = text(R.string.notif_new_one, names.get(0));
        String body = text(R.string.notif_network, outcome.input.networkName) + " "
            + text(R.string.notif_new_open);
        if (names.size() > 1) {
            title = text(R.string.notif_new_many, names.size());
            body = listNames(names) + "\n" + body;
        }
        int today = countNew(census, net);
        if (today > names.size()) {
            // Un avviso nuovo prende il posto di quello non ancora letto: dico che ce n'erano altri
            body = body + "\n" + text(R.string.notif_new_today, today);
        }
        Notification notice = new Notification.Builder(this, CHANNEL_NEW)
            .setSmallIcon(R.drawable.ic_devices)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openDevices())
            .setAutoCancel(true)
            .build();
        notifications().notify(NEW_ID, notice);
    }

    private String listNames(List<String> names) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < names.size() && index < MAX_NAMES; index++) {
            if (index > 0) {
                out.append(", ");
            }
            out.append(names.get(index));
        }
        if (names.size() > MAX_NAMES) {
            out.append(' ').append(text(R.string.notif_new_others, names.size() - MAX_NAMES));
        }
        return out.toString();
    }

    /** Nuovi delle ultime 24 ore che l'utente non conosce: quelli col segno «nuovo». */
    private int countNew(Census census, Census.Net net) {
        long now = System.currentTimeMillis();
        int count = 0;
        for (Census.Entry entry : census.entries(net)) {
            if (census.isNew(net, entry, now) && census.knownFor(entry.key) == null
                    && !entry.device.gateway) {
                count = count + 1;
            }
        }
        return count;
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

    /** Apre l'elenco dei dispositivi. Codice 1: con lo 0 Android riuserebbe l'intent di openApp. */
    private PendingIntent openDevices() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_WIFI);
        return PendingIntent.getActivity(this, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
