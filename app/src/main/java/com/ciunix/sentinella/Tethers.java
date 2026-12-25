package com.ciunix.sentinella;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * «Avvisami se mi allontano» per un Bluetooth «È mio» che non si collega, come un Tile. L'ascolto
 * lo fa Android, con un filtro sull'indirizzo dentro il chip Bluetooth (startScan con un
 * PendingIntent): l'app non resta accesa e si sveglia solo per una notizia. Prima scelta: il chip
 * dice «trovato» e «non lo sento più» (CALLBACK_TYPE_FIRST_MATCH e MATCH_LOST), e l'app si sveglia
 * solo quando l'apparecchio sparisce o ricompare. Dove il chip non lo sa fare, Android dà le
 * letture a gruppi e un controllo ogni cinque minuti guarda chi tace da troppo. Lo stesso
 * controllo riaccende l'ascolto dopo un Bluetooth spento o un riavvio. Chiesto dal proprietario
 * (dicembre 2026), per il suo Tile.
 */
public class Tethers extends BroadcastReceiver {

    private static final String ACTION_SCAN = "com.ciunix.sentinella.TETHER_SCAN";
    private static final String ACTION_CHECK = "com.ciunix.sentinella.TETHER_CHECK";
    private static final String KEY_STATE = "tether";
    /** "lost" se il chip dice «non lo sento più», "batch" se no. */
    private static final String KEY_WAY = "tether_way";
    private static final String WAY_BATCH = "batch";
    static final long CHECK_MS = 5 * 60 * 1000L;
    private static final long BATCH_MS = 30 * 1000L;
    private static final String CHANNEL = "tether";
    private static final int FIRST_ID = 6000;
    /** Codice di ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED: il chip non sa farlo. */
    private static final int FEATURE_UNSUPPORTED = 4;
    private static final Object LOCK = new Object();

    // ---------------------------------------------------------------- scelta della persona

    static Tether load(Context context) {
        return Tether.parse(Inspector.preferences(context).getString(KEY_STATE, ""));
    }

    private static void save(Context context, Tether tether) {
        Inspector.preferences(context).edit().putString(KEY_STATE, tether.serialize()).apply();
    }

    static boolean isWatched(Context context, String key) {
        return load(context).isWatched(key);
    }

    static void setWatched(Context context, String key, String name, boolean on) {
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Tether tether = load(app);
            if (on) {
                tether.watch(key, System.currentTimeMillis(), name);
            } else {
                tether.unwatch(key);
                cancelNotice(app, key);
            }
            save(app, tether);
        }
        rearm(app);
    }

    /** Vero se il chip di questo telefono dice da solo «non lo sento più». */
    static boolean chipTellsLoss(Context context) {
        return !WAY_BATCH.equals(Inspector.preferences(context).getString(KEY_WAY, ""));
    }

    static int wakesToday(Context context) {
        return load(context).wakesOn(today());
    }

    private static long today() {
        return LocalDate.now(ZoneId.systemDefault()).toEpochDay();
    }

    // ---------------------------------------------------------------- ascolto

    /** Riaccende l'ascolto e il controllo, o li spegne se non c'è più nulla da seguire. */
    static void rearm(Context context) {
        Context app = context.getApplicationContext();
        Tether tether = load(app);
        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        PendingIntent check = pending(app, ACTION_CHECK, 1);
        PendingIntent scan = pending(app, ACTION_SCAN, 2);
        BluetoothLeScanner scanner = scanner(app);
        try {
            if (scanner != null) {
                scanner.stopScan(scan);
            }
        } catch (RuntimeException e) {
            // Bluetooth spento nel frattempo: non c'era nulla da fermare
        }
        if (tether.isEmpty()) {
            alarms.cancel(check);
            return;
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + CHECK_MS, check);
        if (scanner == null) {
            return;
        }
        List<ScanFilter> filters = new ArrayList<ScanFilter>();
        for (String key : tether.keys()) {
            String address = addressOf(key);
            if (BluetoothAdapter.checkBluetoothAddress(address)) {
                filters.add(new ScanFilter.Builder().setDeviceAddress(address).build());
            }
        }
        if (filters.isEmpty()) {
            return;
        }
        ScanSettings.Builder settings = new ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER);
        if (chipTellsLoss(app)) {
            settings.setCallbackType(ScanSettings.CALLBACK_TYPE_FIRST_MATCH
                | ScanSettings.CALLBACK_TYPE_MATCH_LOST)
                .setMatchMode(ScanSettings.MATCH_MODE_STICKY)
                .setNumOfMatches(ScanSettings.MATCH_NUM_ONE_ADVERTISEMENT);
        } else if (isBatching(app)) {
            settings.setReportDelay(BATCH_MS);
        }
        try {
            scanner.startScan(filters, settings.build(), scan);
        } catch (RuntimeException e) {
            // Senza permesso o con il Bluetooth spento: ci riprova il prossimo controllo
        }
    }

    private static boolean isBatching(Context context) {
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            return adapter != null && adapter.isOffloadedScanBatchingSupported();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static BluetoothLeScanner scanner(Context context) {
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            if (adapter == null || adapter.getState() != BluetoothAdapter.STATE_ON) {
                return null;
            }
            return adapter.getBluetoothLeScanner();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Senza FLAG_CANCEL_CURRENT: con quello stopScan non fermerebbe nulla, dice Android. */
    private static PendingIntent pending(Context app, String action, int code) {
        Intent intent = new Intent(app, Tethers.class);
        intent.setAction(action);
        // Mutabile: Android ci aggiunge i risultati dell'ascolto
        return PendingIntent.getBroadcast(app, code, intent, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static String addressOf(String key) {
        if (key.startsWith("ble:")) {
            return key.substring(4);
        }
        return key;
    }

    // ---------------------------------------------------------------- notizie

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        String action = intent.getAction();
        try {
            if (ACTION_SCAN.equals(action)) {
                onScan(app, intent);
            } else if (ACTION_CHECK.equals(action)) {
                onCheck(app);
            }
        } catch (RuntimeException e) {
            // Permesso tolto o Bluetooth sparito proprio adesso: nessun avviso, nessuna chiusura
        }
    }

    private static void onScan(Context app, Intent intent) {
        int error = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0);
        if (error == FEATURE_UNSUPPORTED && chipTellsLoss(app)) {
            // Questo chip non segnala la perdita: letture a gruppi e controllo a tempo
            Inspector.preferences(app).edit().putString(KEY_WAY, WAY_BATCH).apply();
            rearm(app);
            return;
        }
        List<ScanResult> results = resultsOf(intent);
        if (results == null) {
            return;
        }
        int type = intent.getIntExtra(BluetoothLeScanner.EXTRA_CALLBACK_TYPE,
            ScanSettings.CALLBACK_TYPE_ALL_MATCHES);
        long now = System.currentTimeMillis();
        boolean confirm = false;
        synchronized (LOCK) {
            Tether tether = load(app);
            tether.woke(today());
            for (ScanResult result : results) {
                if (result == null || result.getDevice() == null) {
                    continue;
                }
                String key = "ble:" + result.getDevice().getAddress();
                if (type == ScanSettings.CALLBACK_TYPE_MATCH_LOST) {
                    tether.lost(key, now);
                    confirm = true;
                } else if (tether.heard(key, now)) {
                    cancelNotice(app, key);
                }
            }
            save(app, tether);
        }
        if (confirm) {
            // Il controllo arriva dopo la conferma: se intanto torna, non si avvisa
            AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + Tether.CONFIRM_MS + 1000L,
                pending(app, ACTION_CHECK, 1));
        }
    }

    private static List<ScanResult> resultsOf(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT,
                ScanResult.class);
        }
        return intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT);
    }

    private static void onCheck(Context app) {
        long now = System.currentTimeMillis();
        List<String> far;
        synchronized (LOCK) {
            Tether tether = load(app);
            tether.woke(today());
            if (scanner(app) == null) {
                // Bluetooth spento: non è una cosa lasciata indietro, si riprende alla riaccensione
                tether.pause(now);
                far = new ArrayList<String>();
            } else {
                far = tether.due(now, chipTellsLoss(app));
            }
            save(app, tether);
        }
        for (String key : far) {
            tell(app, key);
        }
        rearm(app);
    }

    // ---------------------------------------------------------------- avviso

    private static int idOf(String key) {
        return FIRST_ID + (key.hashCode() & 0x3FF);
    }

    private static void cancelNotice(Context app, String key) {
        NotificationManager manager = (NotificationManager)
            app.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.cancel(idOf(key));
    }

    private static void tell(Context app, String key) {
        Context localized = Locales.wrap(app);
        NotificationManager manager = (NotificationManager)
            app.getSystemService(Context.NOTIFICATION_SERVICE);
        // Canale suo, importante: è l'avviso che la persona ha chiesto per non perdere le cose
        NotificationChannel channel = new NotificationChannel(CHANNEL,
            localized.getString(R.string.away_channel), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(localized.getString(R.string.away_channel_text));
        manager.createNotificationChannel(channel);
        String name = load(app).nameOf(key);
        if (name.isEmpty()) {
            name = addressOf(key);
        }
        String text = localized.getString(R.string.away_text);
        Intent open = new Intent(app, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification notice = new Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_bluetooth)
            .setContentTitle(localized.getString(R.string.away_title, name))
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(app, 6, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build();
        manager.notify(idOf(key), notice);
    }
}
