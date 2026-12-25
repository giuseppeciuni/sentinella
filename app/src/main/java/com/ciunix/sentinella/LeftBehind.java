package com.ciunix.sentinella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashSet;
import java.util.Set;

/**
 * «Avvisami se resta indietro»: per un apparecchio accoppiato e segnato «È mio», un avviso
 * quando si scollega e non torna. Android manda la notizia anche ad app chiusa (ACL_DISCONNECTED
 * è fra le eccezioni ai messaggi impliciti), quindi non serve il controllo continuo né altra
 * batteria. Vale solo per ciò che si collega al telefono: cuffie, orologi, casse, auto.
 * Scelta del proprietario (dicembre 2026).
 */
public class LeftBehind extends BroadcastReceiver {

    /** Le chiavi "ble:..." degli apparecchi da tenere d'occhio. */
    static final String KEY_WATCHED = "left_behind";
    /** Più "ble:...": quando si è ricollegato l'ultima volta (elapsedRealtime). */
    private static final String KEY_BACK = "left_behind_back|";
    /**
     * Quanto aspetto prima di avvisare: un collegamento che cade un istante e torna non è una cosa
     * rimasta indietro. Sotto i 10 s che Android concede a un ricevitore che lavora in differita.
     */
    static final long WAIT_MS = 8000L;
    private static final String CHANNEL = "left_behind";
    /** Un numero per apparecchio, lontano da quelli di GuardService. */
    private static final int FIRST_ID = 4000;

    // ---------------------------------------------------------------- scelta della persona

    static Set<String> watched(Context context) {
        // Copia obbligatoria: l'insieme restituito da Android non va modificato
        return new HashSet<String>(Inspector.preferences(context)
            .getStringSet(KEY_WATCHED, new HashSet<String>()));
    }

    static void setWatched(Context context, String key, boolean on) {
        Set<String> keys = watched(context);
        if (on) {
            keys.add(key);
        } else {
            keys.remove(key);
        }
        Inspector.preferences(context).edit().putStringSet(KEY_WATCHED, keys).apply();
    }

    // ---------------------------------------------------------------- notizie di Android

    @Override
    public void onReceive(Context context, Intent intent) {
        final BluetoothDevice device = Pairing.deviceOf(intent);
        if (device == null) {
            return;
        }
        final Context app = context.getApplicationContext();
        final String key = Bonds.keyOf(device);
        // Per tutti, non solo per chi è tenuto d'occhio: la scheda dice chi è collegato
        Linked.heard(key, BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction()));
        if (!watched(app).contains(key)) {
            return;
        }
        final SharedPreferences preferences = Inspector.preferences(app);
        final long now = SystemClock.elapsedRealtime();
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) {
            preferences.edit().putLong(KEY_BACK + key, now).apply();
            return;
        }
        if (!BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(intent.getAction()) || !isOn(app)) {
            // Chi spegne il Bluetooth del telefono scollega tutto: non è una cosa dimenticata
            return;
        }
        final PendingResult pending = goAsync();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean back = preferences.getLong(KEY_BACK + key, 0L) >= now;
                    if (!back && isOn(app) && Bonds.get(app, key) != null) {
                        tell(app, key, nameOf(device));
                    }
                } catch (RuntimeException error) {
                    // Permesso tolto proprio adesso: meglio nessun avviso che un'app che si chiude
                } finally {
                    if (pending != null) {
                        pending.finish();
                    }
                }
            }
        }, WAIT_MS);
    }

    private static boolean isOn(Context context) {
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            return adapter != null && adapter.getState() == BluetoothAdapter.STATE_ON;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static String nameOf(BluetoothDevice device) {
        String name = null;
        try {
            name = device.getName();
        } catch (RuntimeException error) {
            // Senza permesso il nome non c'è: resta l'indirizzo
        }
        if (name == null || name.trim().isEmpty()) {
            return device.getAddress();
        }
        return name;
    }

    // ---------------------------------------------------------------- avviso

    private static void tell(Context app, String key, String name) {
        Context localized = Locales.wrap(app);
        NotificationManager manager = (NotificationManager)
            app.getSystemService(Context.NOTIFICATION_SERVICE);
        // Canale suo: chi lo zittisce non perde gli avvisi di sicurezza
        NotificationChannel channel = new NotificationChannel(CHANNEL,
            localized.getString(R.string.left_channel), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(localized.getString(R.string.left_channel_text));
        manager.createNotificationChannel(channel);
        String title = localized.getString(R.string.left_title, name);
        String text = localized.getString(R.string.left_text);
        Intent open = new Intent(app, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification notice = new Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_bluetooth)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(app, 3, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build();
        manager.notify(FIRST_ID + (key.hashCode() & 0x3FF), notice);
    }
}
