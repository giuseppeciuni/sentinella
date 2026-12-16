package com.ciunix.sentinella;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Ascolto dal vivo di reti Wi-Fi e annunci Bluetooth, per il grafico a onde e per la ricerca
 * a piedi. Il Bluetooth arriva in tempo reale; l'elenco delle reti Wi-Fi no, perché Android
 * concede alle app quattro aggiornamenti ogni due minuti. Fa eccezione la rete a cui si è
 * collegati, di cui il telefono conosce il segnale in ogni momento.
 */
class LiveSignals {

    /** Riceve tutto sul thread grafico. */
    interface Listener {
        /** Circa una volta al secondo. Null ciò che Android non lascia leggere. */
        void onSignals(List<RadioRules.WifiNet> networks, List<RadioRules.BleDevice> bluetooth);

        /** Una nuova lettura del segnale seguito, in dBm. */
        void onReading(int rssi);
    }

    private static final long TICK_MS = 1000L;
    private static final long WIFI_SCAN_MS = 30000L;
    /** Dopo questo silenzio un dispositivo Bluetooth sparisce dal grafico. */
    private static final long FORGET_MS = 12000L;

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private BleSession bluetooth;
    private volatile String followed = "";
    private volatile boolean running = false;
    private long lastWifiScan = 0;
    private int lastAge = Integer.MAX_VALUE;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            listen();
            if (running) {
                worker.postDelayed(this, TICK_MS);
            }
        }
    };

    LiveSignals(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    /** Sceglie il segnale di cui ricevere ogni lettura ("wifi:..." o "ble:..."). */
    void follow(String key) {
        followed = key;
        lastAge = Integer.MAX_VALUE;
    }

    void start() {
        if (running) {
            return;
        }
        running = true;
        bluetooth = BleSession.startLive(context, new BleSession.Reader() {
            @Override
            public void onReading(String address, int rssi) {
                if (followed.equals("ble:" + address)) {
                    deliver(rssi);
                }
            }
        });
        thread = new HandlerThread("sentinella-live");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(tick);
    }

    void stop() {
        if (!running) {
            return;
        }
        running = false;
        worker.removeCallbacks(tick);
        thread.quitSafely();
        if (bluetooth != null) {
            bluetooth.stop();
            bluetooth = null;
        }
        main.removeCallbacksAndMessages(null);
    }

    /** Gira sul thread a parte: leggere le reti può richiedere qualche decimo di secondo. */
    private void listen() {
        long now = SystemClock.elapsedRealtime();
        if (lastWifiScan == 0 || now - lastWifiScan >= WIFI_SCAN_MS) {
            lastWifiScan = now;
            Inspector.requestWifiScan(context);
        }
        final List<RadioRules.WifiNet> networks = Inspector.readNetworks(context);
        if (networks != null) {
            followNetwork(networks);
        }
        BleSession session = bluetooth;
        List<RadioRules.BleDevice> heard = null;
        if (session != null) {
            heard = new ArrayList<RadioRules.BleDevice>(session.recent(FORGET_MS));
        }
        final List<RadioRules.BleDevice> devices = heard;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (running) {
                    listener.onSignals(networks, devices);
                }
            }
        });
    }

    private void followNetwork(List<RadioRules.WifiNet> networks) {
        for (RadioRules.WifiNet net : networks) {
            if (followed.equals("wifi:" + net.bssid)) {
                // Un'età che non cresce vuol dire che la lettura è nuova, non la solita di prima
                if (net.connected || net.age < lastAge) {
                    deliver(net.rssi);
                }
                lastAge = net.age;
            }
        }
    }

    private void deliver(final int rssi) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (running) {
                    listener.onReading(rssi);
                }
            }
        });
    }
}
