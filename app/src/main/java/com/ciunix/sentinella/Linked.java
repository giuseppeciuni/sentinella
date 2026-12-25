package com.ciunix.sentinella;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Quali apparecchi accoppiati sono collegati al telefono adesso: audio (A2DP), chiamate
 * (Headset) e Bluetooth a basso consumo (GATT). Sono domande pubbliche e di sola lettura.
 * Collegare o scollegare invece non è pubblico per le app fino ad Android 16: la scheda porta
 * alle impostazioni di Android (docs/trappole.md, Telecomando).
 */
final class Linked {

    /** Fra una domanda e l'altra: chi ridisegna spesso non deve aprire un profilo ogni volta. */
    private static final long GAP_MS = 5000L;
    private static final int[] PROFILES = {BluetoothProfile.A2DP, BluetoothProfile.HEADSET};

    private static final Set<String> CONNECTED = new HashSet<String>();
    private static boolean known = false;
    private static long askedAt = -GAP_MS;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Linked() {
    }

    /** Vero o falso se lo so, null se non l'ho ancora chiesto o il Bluetooth è spento. */
    static synchronized Boolean isConnected(String key) {
        if (!known) {
            return null;
        }
        return Boolean.valueOf(CONNECTED.contains(key));
    }

    /**
     * Vero se il telefono adesso suona attraverso questo apparecchio (A2DP). Da Android 9 l'uscita
     * audio dice il suo indirizzo; prima, o se non lo dice, basta un'uscita Bluetooth e che sia
     * collegato lui. Domanda di sola lettura, senza permessi.
     */
    static boolean playsAudio(Context context, String key) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) {
            return false;
        }
        boolean any = false;
        boolean named = false;
        for (AudioDeviceInfo out : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (out.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                continue;
            }
            any = true;
            String address = "";
            if (Build.VERSION.SDK_INT >= 28 && out.getAddress() != null) {
                address = out.getAddress().toUpperCase(Locale.ROOT);
            }
            if (!address.isEmpty()) {
                named = true;
                if (key.equals("ble:" + address)) {
                    return true;
                }
            }
        }
        return any && !named && Boolean.TRUE.equals(isConnected(key));
    }

    /** Da LeftBehind: Android ha appena detto che si è collegato o scollegato. */
    static synchronized void heard(String key, boolean connected) {
        if (connected) {
            CONNECTED.add(key);
        } else {
            CONNECTED.remove(key);
        }
    }

    /**
     * Richiede ad Android chi è collegato. changed, sul thread grafico, solo se qualcosa è
     * cambiato: chi ridisegna lì non torna a chiedere all'infinito.
     */
    static void refresh(Context context, final Runnable changed) {
        long now = SystemClock.elapsedRealtime();
        synchronized (Linked.class) {
            if (now - askedAt < GAP_MS) {
                return;
            }
            askedAt = now;
        }
        final Context app = context.getApplicationContext();
        final BluetoothAdapter adapter = Inspector.bluetoothAdapter(app);
        final Set<String> found = new HashSet<String>();
        try {
            if (adapter == null || !adapter.isEnabled()) {
                settle(null, changed);
                return;
            }
            BluetoothManager manager =
                (BluetoothManager) app.getSystemService(Context.BLUETOOTH_SERVICE);
            add(found, manager.getConnectedDevices(BluetoothProfile.GATT));
        } catch (RuntimeException error) {
            // Permesso tolto o Bluetooth che si spegne: non lo so
            settle(null, changed);
            return;
        }
        final int[] waiting = {PROFILES.length};
        for (int profile : PROFILES) {
            BluetoothProfile.ServiceListener listener = new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int which, BluetoothProfile proxy) {
                    try {
                        add(found, proxy.getConnectedDevices());
                        adapter.closeProfileProxy(which, proxy);
                    } catch (RuntimeException error) {
                        // Un profilo che non risponde non toglie ciò che dicono gli altri
                    }
                    answered(waiting, found, changed);
                }

                @Override
                public void onServiceDisconnected(int which) {
                }
            };
            boolean asked = false;
            try {
                asked = adapter.getProfileProxy(app, listener, profile);
            } catch (RuntimeException error) {
                asked = false;
            }
            if (!asked) {
                answered(waiting, found, changed);
            }
        }
    }

    private static void add(Set<String> found, List<BluetoothDevice> devices) {
        if (devices == null) {
            return;
        }
        synchronized (found) {
            for (BluetoothDevice device : devices) {
                found.add(Bonds.keyOf(device));
            }
        }
    }

    private static void answered(int[] waiting, Set<String> found, Runnable changed) {
        boolean last = false;
        synchronized (waiting) {
            waiting[0] = waiting[0] - 1;
            last = waiting[0] == 0;
        }
        if (last) {
            settle(found, changed);
        }
    }

    /** found null: Bluetooth spento o permesso tolto, quindi non lo so. */
    private static void settle(Set<String> found, final Runnable changed) {
        boolean different;
        synchronized (Linked.class) {
            if (found == null) {
                different = known;
                known = false;
                CONNECTED.clear();
            } else {
                different = !known || !CONNECTED.equals(found);
                known = true;
                CONNECTED.clear();
                CONNECTED.addAll(found);
            }
        }
        if (different && changed != null) {
            MAIN.post(changed);
        }
    }
}
