package com.ciunix.sentinella;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * La ricerca attiva del Bluetooth classico, solo quando la persona la chiede: microspie audio,
 * auricolari e apparecchi vecchi non si annunciano in LE, e rispondono solo a questa. Android la
 * chiude da sé dopo circa 12 secondi; qui al massimo dopo MAX_MS. Intanto le altre ricerche
 * rallentano, perciò non parte mai da sola e non si ripete. Gli apparecchi solo LE li sente già
 * l'ascolto comune (Signals): qui si tengono solo i classici.
 */
class ClassicSearch {

    /** Chi aspetta la fine, sul thread grafico. */
    interface Done {
        void onDone(List<RadioRules.BleDevice> found);
    }

    static final long MAX_MS = 15000L;
    private static final int MAX_DEVICES = 200;
    /**
     * Una ricerca fermata poco prima annuncia la sua fine anche dopo che la nuova è partita:
     * una fine così presto non è la nostra.
     */
    private static final long EARLY_MS = 2000L;

    private final Context app;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, RadioRules.BleDevice> found =
        new LinkedHashMap<String, RadioRules.BleDevice>();
    private Done done = null;
    private long startedAt = 0;
    private boolean running = false;

    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            finish();
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!running || intent == null) {
                return;
            }
            if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                take(intent);
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(intent.getAction())
                    && SystemClock.elapsedRealtime() - startedAt > EARLY_MS) {
                finish();
            }
        }
    };

    ClassicSearch(Context context) {
        app = context.getApplicationContext();
    }

    boolean isRunning() {
        return running;
    }

    /** Falso se non è partita: Bluetooth spento, permesso mancante, Android che rifiuta. */
    boolean start(Done listener) {
        if (running) {
            return true;
        }
        BluetoothAdapter adapter = Inspector.bluetoothAdapter(app);
        if (adapter == null) {
            return false;
        }
        found.clear();
        done = listener;
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        app.registerReceiver(receiver, filter);
        boolean started = false;
        try {
            if (adapter.isEnabled()) {
                if (adapter.isDiscovering()) {
                    adapter.cancelDiscovery();
                }
                started = adapter.startDiscovery();
            }
        } catch (RuntimeException denied) {
            // Permesso tolto in questo momento
            started = false;
        }
        if (!started) {
            unregister();
            return false;
        }
        running = true;
        startedAt = SystemClock.elapsedRealtime();
        handler.postDelayed(timeout, MAX_MS);
        return true;
    }

    /** La pagina se ne va: la ricerca si ferma e nessuno viene avvisato. */
    void cancel() {
        if (!running) {
            return;
        }
        running = false;
        handler.removeCallbacks(timeout);
        unregister();
        stopDiscovery();
    }

    /** Un apparecchio trovato: nome e classe li scrive lui, si leggono con limiti. */
    private void take(Intent intent) {
        BluetoothDevice device = extra(intent, BluetoothDevice.EXTRA_DEVICE,
            BluetoothDevice.class);
        if (device == null) {
            return;
        }
        String address;
        int type;
        String name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME);
        try {
            address = device.getAddress();
            type = device.getType();
            if (name == null) {
                name = device.getName();
            }
        } catch (RuntimeException denied) {
            return;
        }
        if (address == null || type == BluetoothDevice.DEVICE_TYPE_LE) {
            return;
        }
        int rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) -100);
        int declared = 0;
        BluetoothClass kind = extra(intent, BluetoothDevice.EXTRA_CLASS, BluetoothClass.class);
        if (kind != null) {
            declared = kind.getDeviceClass();
        }
        RadioRules.BleDevice heard = RadioRules.classifyClassic(address, name, declared, rssi);
        RadioRules.BleDevice before = found.get(heard.address);
        if (before == null && found.size() >= MAX_DEVICES) {
            return;
        }
        // Lo stesso apparecchio risponde più volte: tengo il segnale più forte e il nome
        if (before != null) {
            heard.rssi = Math.max(heard.rssi, before.rssi);
            if (heard.name.isEmpty()) {
                heard.name = before.name;
                heard.nameReason = before.nameReason;
            }
        }
        found.put(heard.address, heard);
    }

    /** Come Pairing.deviceOf: da Android 13 la lettura vecchia è deprecata. */
    @SuppressWarnings("deprecation")
    private static <T extends Parcelable> T extra(Intent intent, String name, Class<T> type) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(name, type);
        }
        return intent.getParcelableExtra(name);
    }

    private void finish() {
        if (!running) {
            return;
        }
        running = false;
        handler.removeCallbacks(timeout);
        unregister();
        stopDiscovery();
        if (done != null) {
            done.onDone(new ArrayList<RadioRules.BleDevice>(found.values()));
        }
    }

    private void stopDiscovery() {
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(app);
            if (adapter != null && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
        } catch (RuntimeException ignored) {
            // Già ferma, o permesso tolto
        }
    }

    private void unregister() {
        try {
            app.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
            // Mai registrato o già tolto
        }
    }
}
