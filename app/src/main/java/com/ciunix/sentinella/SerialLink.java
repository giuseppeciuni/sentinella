package com.ciunix.sentinella;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Il telecomando di un apparecchio Bluetooth classico già accoppiato: gli scrive dalla sua porta
 * seriale, o da una porta del produttore. La porta si apre al primo comando e non prima, perché
 * finché è aperta nessun altro può usarla. Casse, cuffie e auto di solito non ne hanno una:
 * quelle si comandano dal volume e dal lettore del telefono.
 */
class SerialLink extends RemoteLink {

    private static final int MAX_PORTS = 8;
    /** Oltre, chi non risponde non risponderà: aprire una porta blocca il thread. */
    private static final long OPEN_MS = 15000L;
    /** Quanto si aspetta una risposta, e il silenzio che la chiude. */
    private static final long ANSWER_MS = 1500L;
    private static final long PAUSE_MS = 150L;
    private static final long STEP_MS = 30L;
    private static final int MAX_ANSWER = 512;
    private static final int MAX_WAITING = 8;

    private final BluetoothDevice device;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final AtomicInteger queued = new AtomicInteger();
    /** Si chiude da qualunque thread, ed è l'unico modo di interrompere un'attesa. */
    private volatile BluetoothSocket socket = null;
    private String openTarget = "";

    private final Runnable tooLong = new Runnable() {
        @Override
        public void run() {
            cut();
        }
    };

    SerialLink(Context context, BluetoothDevice device, Lang lang, Watcher watcher) {
        super(context, lang, "sentinella-serial", watcher);
        this.device = device;
    }

    /** Le porte che l'apparecchio ha dichiarato quando lo si è accoppiato. */
    static List<BleRules.Function> portsOf(BluetoothDevice device) {
        List<UUID> declared = new ArrayList<UUID>();
        try {
            ParcelUuid[] uuids = device.getUuids();
            if (uuids != null) {
                for (ParcelUuid uuid : uuids) {
                    if (uuid != null && !declared.contains(uuid.getUuid())) {
                        declared.add(uuid.getUuid());
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Permesso tolto in questo momento: non si può sapere
        }
        List<BleRules.Function> ports = BleRules.ports(declared);
        return new ArrayList<BleRules.Function>(
            ports.subList(0, Math.min(ports.size(), MAX_PORTS)));
    }

    @Override
    void begin() {
        if (!Inspector.isBluetoothOn(context) || !BleLink.isAllowed(context)) {
            show(State.UNAVAILABLE, "");
            return;
        }
        final List<BleRules.Function> ports = portsOf(device);
        if (ports.isEmpty()) {
            show(State.CLOSED, lang.pick("Non offre una porta per ricevere comandi da un'app. "
                + "Casse, cuffie e auto si comandano dal volume e dal lettore del telefono.",
                "It offers no port to receive commands from an app. Speakers, headphones and cars "
                + "are controlled with the phone's volume and player."));
            return;
        }
        show(new Update() {
            @Override
            void apply() {
                functions = ports;
                open = true;
                state = State.READY;
            }
        });
    }

    @Override
    void send(final String target, final byte[] code) {
        if (queued.get() >= MAX_WAITING) {
            report(Result.FAILED, "");
            return;
        }
        queued.incrementAndGet();
        worker.post(new Runnable() {
            @Override
            public void run() {
                queued.decrementAndGet();
                if (!over) {
                    deliver(target, code);
                }
            }
        });
    }

    private void deliver(String target, byte[] code) {
        if (!open(target)) {
            report(Result.FAILED, "");
            return;
        }
        try {
            socket.getOutputStream().write(code);
            socket.getOutputStream().flush();
            report(Result.SENT, "");
            byte[] answer = listen(socket.getInputStream());
            if (answer.length > 0) {
                heard(answer, false);
            }
        } catch (IOException error) {
            lose();
        } catch (RuntimeException error) {
            // La porta è stata chiusa da leave() proprio adesso
            lose();
        }
    }

    private void lose() {
        cut();
        report(Result.UNKNOWN, "");
        show(State.LOST, "");
    }

    /** Apre la porta se non è già quella. Falso se non risponde. */
    private boolean open(String target) {
        if (socket != null && target.equals(openTarget)) {
            return true;
        }
        cut();
        UUID port = null;
        for (BleRules.Function function : portsOf(device)) {
            if (function.target.equals(target)) {
                port = function.id;
            }
        }
        if (port == null) {
            return false;
        }
        show(State.CONNECTING, "");
        clock.postDelayed(tooLong, OPEN_MS);
        try {
            BluetoothSocket fresh = device.createRfcommSocketToServiceRecord(port);
            socket = fresh;
            if (over) {
                cut();
                return false;
            }
            fresh.connect();
            openTarget = target;
            show(State.READY, "");
            return true;
        } catch (IOException error) {
            cut();
            show(State.SILENT, "");
            return false;
        } catch (RuntimeException error) {
            // Bluetooth spento o permesso tolto in questo momento
            cut();
            show(State.UNAVAILABLE, "");
            return false;
        } finally {
            clock.removeCallbacks(tooLong);
        }
    }

    /**
     * Ciò che risponde subito dopo. Leggere bloccherebbe per sempre chi sta zitto: si guarda
     * quanto è arrivato, e ci si ferma se c'è già un altro comando da mandare.
     */
    private byte[] listen(InputStream input) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        long end = SystemClock.elapsedRealtime() + ANSWER_MS;
        while (!over && SystemClock.elapsedRealtime() < end && data.size() < MAX_ANSWER
                && queued.get() == 0) {
            int count = Math.min(input.available(), MAX_ANSWER - data.size());
            if (count > 0) {
                byte[] chunk = new byte[count];
                count = input.read(chunk);
                data.write(chunk, 0, Math.max(0, count));
                end = Math.min(end, SystemClock.elapsedRealtime() + PAUSE_MS);
            }
            SystemClock.sleep(STEP_MS);
        }
        return data.toByteArray();
    }

    /** Chiude la porta: un'attesa in corso su un altro thread finisce con un errore. */
    private void cut() {
        BluetoothSocket old = socket;
        socket = null;
        openTarget = "";
        if (old != null) {
            try {
                old.close();
            } catch (IOException ignored) {
                // Già chiusa
            }
        }
    }

    @Override
    void finish() {
        clock.removeCallbacks(tooLong);
        cut();
        quit();
    }
}
