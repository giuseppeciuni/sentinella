package com.ciunix.sentinella;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;

/**
 * L'ascolto dal vivo, uno solo per tutte le pagine: passare da una sezione all'altra non deve
 * spegnerlo e riaccenderlo, perché Android concede cinque ricerche Bluetooth in mezzo minuto e
 * su molte versioni la sesta resta muta senza dirlo.
 */
class Signals {

    /** La pagina che si vede adesso. Tutto arriva sul thread grafico. */
    interface Listener {
        /** Circa una volta al secondo: le liste nuove sono già in networks() e devices(). */
        void onSignals();

        /** Una nuova lettura del segnale seguito: vedi LiveSignals.Listener. */
        void onReading(int rssi, long taken);
    }

    /** Distanza minima fra due riprese dell'ascolto. */
    private static final long RESUME_GAP_MS = 8000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LiveSignals live;
    private Listener listener;
    private List<RadioRules.WifiNet> networks = null;
    private List<RadioRules.BleDevice> devices = null;
    private boolean on = false;
    private boolean paused = false;
    private boolean heard = false;
    /** Da quando dura l'ascolto del Bluetooth, in millisecondi dall'accensione. */
    private long since = 0;

    private final Runnable resume = new Runnable() {
        @Override
        public void run() {
            if (on && !paused) {
                begin();
            }
        }
    };

    Signals(Context context) {
        live = new LiveSignals(context, new LiveSignals.Listener() {
            @Override
            public void onSignals(List<RadioRules.WifiNet> newNetworks,
                                  List<RadioRules.BleDevice> newDevices) {
                networks = newNetworks;
                devices = newDevices;
                heard = true;
                if (listener != null) {
                    listener.onSignals();
                }
            }

            @Override
            public void onReading(int rssi, long taken) {
                if (listener != null) {
                    listener.onReading(rssi, taken);
                }
            }
        });
    }

    /** Chi riceve i segnali: la pagina disegnata adesso, oppure null. */
    void setListener(Listener newListener) {
        listener = newListener;
    }

    void start() {
        if (!on) {
            on = true;
            paused = false;
            begin();
        }
    }

    private void begin() {
        since = SystemClock.elapsedRealtime();
        live.start();
    }

    void stop() {
        handler.removeCallbacks(resume);
        if (on) {
            on = false;
            heard = false;
            live.stop();
        }
    }

    /**
     * Mentre un tracker suona non si ascolta: il telefono ha una radio sola, e cercare disturba
     * il collegamento. Da collegato, poi, il tracker di solito non si annuncia più.
     */
    void pause(boolean pause) {
        handler.removeCallbacks(resume);
        paused = pause;
        if (pause) {
            live.stop();
        } else if (on) {
            long gone = SystemClock.elapsedRealtime() - since;
            handler.postDelayed(resume, Math.max(0, RESUME_GAP_MS - gone));
        }
    }

    /** Vero se dall'accensione è arrivato almeno un elenco. */
    boolean hasHeard() {
        return heard;
    }

    /** Reti Wi-Fi nei paraggi, oppure null se Android non le lascia leggere. */
    List<RadioRules.WifiNet> networks() {
        return networks;
    }

    /** Apparecchi Bluetooth sentiti negli ultimi secondi, oppure null se non si può ascoltare. */
    List<RadioRules.BleDevice> devices() {
        return devices;
    }

    /** Forza di un segnale in dBm, oppure Radar.UNHEARD se adesso non si sente. */
    int rssiOf(String signal) {
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (signal.equals("wifi:" + net.bssid)) {
                    return net.rssi;
                }
            }
        }
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (signal.equals("ble:" + device.address)) {
                    return device.rssi;
                }
            }
        }
        return Radar.UNHEARD;
    }

    /** L'ascolto vero e proprio, per chi deve seguire un segnale o misurare le ricerche. */
    LiveSignals live() {
        return live;
    }
}
