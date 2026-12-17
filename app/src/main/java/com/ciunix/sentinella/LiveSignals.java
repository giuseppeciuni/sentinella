package com.ciunix.sentinella;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Ascolto dal vivo di reti Wi-Fi e annunci Bluetooth, per il grafico a onde e per la ricerca
 * a piedi. Il Bluetooth arriva in tempo reale; l'elenco delle reti Wi-Fi no, perché Android
 * concede alle app quattro ricerche ogni due minuti. Fa eccezione la rete a cui si è
 * collegati, di cui il telefono rilegge il segnale ogni tre secondi circa.
 */
class LiveSignals {

    /** Riceve tutto sul thread grafico. */
    interface Listener {
        /** Circa una volta al secondo. Null ciò che Android non lascia leggere. */
        void onSignals(List<RadioRules.WifiNet> networks, List<RadioRules.BleDevice> bluetooth);

        /**
         * Una nuova lettura del segnale seguito, in dBm. taken: istante in cui è stata presa
         * al più tardi, in millisecondi dall'accensione.
         */
        void onReading(int rssi, long taken);
    }

    private static final long TICK_MS = 1000L;
    private static final long WIFI_SCAN_MS = 30000L;
    /** Senza il limite di Android basta aspettare che la ricerca di prima sia finita. */
    private static final long FREE_SCAN_MS = 6000L;
    /** Dopo questo silenzio un dispositivo Bluetooth sparisce dal grafico. */
    private static final long FORGET_MS = 12000L;

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Finder.Scans scans = new Finder.Scans();
    private HandlerThread thread;
    private Handler worker;
    private BleSession bluetooth;
    private volatile String followed = "";
    private volatile boolean running = false;
    /** Falso mentre si gira a tappe: le ricerche si fanno solo quando servono. */
    private volatile boolean periodic = true;
    private volatile long lastWifiScan = 0;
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

    /** Accende o spegne le ricerche Wi-Fi ogni mezzo minuto. */
    void setPeriodic(boolean on) {
        periodic = on;
    }

    Finder.Scans scans() {
        return scans;
    }

    /** Quando partirà la prossima ricerca a intervalli, in millisecondi dall'accensione. */
    long nextPeriodicScan(long now) {
        long next = lastWifiScan + WIFI_SCAN_MS;
        if (scans.isUnlimited()) {
            next = lastWifiScan + FREE_SCAN_MS;
        }
        return Math.max(next, scans.nextAt(now));
    }

    /**
     * Chiede subito una ricerca Wi-Fi, se il conto lo permette. Falso se Android la rifiuta:
     * startScan() lo dice con il valore restituito.
     */
    boolean scanNow() {
        long now = SystemClock.elapsedRealtime();
        if (scans.nextAt(now) > now) {
            return false;
        }
        boolean done = false;
        try {
            WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                done = wifi.startScan();
            }
        } catch (RuntimeException ignored) {
            // Permesso mancante o Wi-Fi spento: conta come un rifiuto
        }
        if (done) {
            scans.granted(now);
            lastWifiScan = now;
        } else {
            scans.refused(now);
        }
        return done;
    }

    /** Dalle opzioni sviluppatore di Android 11 e successivi si può togliere il limite. */
    private void readThrottle() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        try {
            WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                scans.setUnlimited(!wifi.isScanThrottleEnabled());
            }
        } catch (RuntimeException ignored) {
            // Senza risposta vale il limite
        }
    }

    void start() {
        if (running) {
            return;
        }
        running = true;
        readThrottle();
        bluetooth = BleSession.startLive(context, new BleSession.Reader() {
            @Override
            public void onReading(String address, int rssi) {
                if (followed.equals("ble:" + address)) {
                    deliver(rssi, SystemClock.elapsedRealtime());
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

    /** L'apparecchio di Android dell'ultimo annuncio sentito da quell'indirizzo, oppure null. */
    BluetoothDevice remote(String address) {
        BleSession session = bluetooth;
        if (session == null || address == null) {
            return null;
        }
        return session.remote(address);
    }

    /** Gira sul thread a parte: leggere le reti può richiedere qualche decimo di secondo. */
    private void listen() {
        long now = SystemClock.elapsedRealtime();
        if (periodic && (lastWifiScan == 0 || nextPeriodicScan(now) <= now)) {
            lastWifiScan = now;
            scanNow();
        }
        final List<RadioRules.WifiNet> networks = Inspector.readNetworks(context);
        if (networks != null) {
            followNetwork(networks, now);
        }
        BleSession session = bluetooth;
        List<RadioRules.BleDevice> heard = null;
        if (session != null) {
            heard = new ArrayList<RadioRules.BleDevice>(session.recent(FORGET_MS));
            Inspector.nameMakers(context, heard);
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

    private void followNetwork(List<RadioRules.WifiNet> networks, long now) {
        for (RadioRules.WifiNet net : networks) {
            if (followed.equals("wifi:" + net.bssid)) {
                if (net.connected) {
                    // Il valore può avere fino a tre secondi: conta come preso allora
                    deliver(net.rssi, now - Finder.RSSI_POLL_MS);
                } else if (net.age < lastAge) {
                    // Un'età che cala vuol dire che la lettura è nuova; i secondi sono troncati
                    deliver(net.rssi, now - (net.age + 1) * 1000L);
                }
                lastAge = net.age;
            }
        }
    }

    private void deliver(final int rssi, final long taken) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (running) {
                    listener.onReading(rssi, taken);
                }
            }
        });
    }
}
