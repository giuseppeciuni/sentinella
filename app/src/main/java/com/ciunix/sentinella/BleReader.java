package com.ciunix.sentinella;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * «Chiedi all'apparecchio»: si collega a un apparecchio Bluetooth, legge le poche
 * caratteristiche standard aperte a tutti (nome e aspetto, scheda del produttore, batteria),
 * elenca i servizi per nome e chiude. Mai altre letture, che potrebbero essere dati di salute di
 * qualcuno; mai scritture, mai risposte accese. Se l'apparecchio chiede un accoppiamento si
 * smette lì. Pochi secondi in tutto: da collegato, il suo proprietario potrebbe non poterlo usare.
 *
 * Come Ringer: tutto in fila su un thread solo, ogni attesa con la sua scadenza, una sola
 * uscita, end(), che chiude sempre il collegamento.
 */
class BleReader {

    /** Come è finita. */
    enum Outcome {
        /** Letto tutto ciò che offriva fra le voci permesse. */
        READ,
        /** Ha chiesto un accoppiamento o un'autorizzazione: mi sono fermato. */
        LOCKED,
        /** Adesso non si sente. */
        UNHEARD,
        /** Lo sento, ma il collegamento non riesce o si è interrotto. */
        SILENT,
        /** Bluetooth spento, permesso tolto o radio occupata. */
        UNAVAILABLE
    }

    /** Sempre sul thread grafico, una volta sola, e mai dopo leave(). */
    interface Watcher {
        void onRead(Outcome outcome, Facts facts);
    }

    private static final long LINK_MS = 8000L;
    private static final long SERVICES_MS = 5000L;
    private static final long READ_MS = 2500L;
    /** Tutto il tentativo: oltre, chiudo comunque con ciò che ho. */
    private static final long WHOLE_MS = 15000L;
    private static final long SETTLE_MS = 300L;
    /** Vedi Ringer: fino ad Android 12 close() subito dopo la richiesta non chiude. */
    private static final long CLOSE_MS = 500L;
    private static final int MAX_SERVICES = 30;
    private static final int MAX_BYTES = 64;
    private static final int MAX_TEXT = 64;

    private static final String BASE = "-0000-1000-8000-00805f9b34fb";
    /** Le sole caratteristiche lette, nell'ordine: servizio, caratteristica. */
    private static final int[][] ALLOWED = {
        {0x1800, 0x2A00}, {0x1800, 0x2A01},
        {0x180A, 0x2A29}, {0x180A, 0x2A24}, {0x180A, 0x2A25}, {0x180A, 0x2A27},
        {0x180A, 0x2A26}, {0x180A, 0x2A28}, {0x180A, 0x2A23}, {0x180A, 0x2A50},
        {0x180F, 0x2A19}
    };

    private static volatile BleReader current = null;

    private final Context context;
    private final BluetoothDevice device;
    private final Lang lang;
    /** Null dopo leave(). Solo per il thread grafico. */
    private Watcher watcher;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("sentinella-read");
    private Handler worker;
    private Handler closer;

    // Da qui in giù solo sul thread a parte
    private boolean over = false;
    private BluetoothGatt gatt = null;
    private final List<BluetoothGattCharacteristic> queue =
        new ArrayList<BluetoothGattCharacteristic>();
    private final Facts facts = new Facts();
    private Facts.Group read = null;

    /** Un passo sul nostro thread: chi arriva a cose finite o da un altro collegamento no. */
    private abstract class Step implements Runnable {
        private final BluetoothGatt source;

        Step(BluetoothGatt source) {
            this.source = source;
        }

        abstract void take();

        @Override
        public void run() {
            if (over || (source != null && source != gatt)) {
                return;
            }
            try {
                take();
            } catch (RuntimeException error) {
                // Bluetooth spento, o permesso tolto, proprio in questo momento
                end(Outcome.UNAVAILABLE);
            }
        }
    }

    private final Step deadline = new Step(null) {
        @Override
        void take() {
            if (read == null) {
                end(Outcome.SILENT);
            } else {
                // Una lettura senza risposta: chiudo con ciò che ho
                end(Outcome.READ);
            }
        }
    };

    private final Step whole = new Step(null) {
        @Override
        void take() {
            deadline.take();
        }
    };

    /** device: quello dell'ultimo annuncio, null se adesso non si sente. */
    BleReader(Context context, BluetoothDevice device, Lang lang, Watcher watcher) {
        this.context = context.getApplicationContext();
        this.device = device;
        this.lang = lang;
        this.watcher = watcher;
    }

    /** Vero mentre l'app è collegata per leggere: intanto il Bluetooth serve qui. */
    static boolean isBusy() {
        return current != null;
    }

    /** Comincia. Dal thread grafico, una volta sola. */
    void start() {
        if (current != null) {
            current.leave();
        }
        current = this;
        thread.start();
        worker = new Handler(thread.getLooper());
        closer = new Handler(thread.getLooper());
        worker.post(new Step(null) {
            @Override
            void take() {
                connect();
            }
        });
    }

    /** Chi guardava se ne va: chiudo subito, e non racconto più nulla. */
    void leave() {
        watcher = null;
        worker.post(new Step(null) {
            @Override
            void take() {
                end(Outcome.READ);
            }
        });
    }

    // ---------------------------------------------------------------- collegamento

    private void connect() {
        if (!Inspector.isBluetoothOn(context)) {
            end(Outcome.UNAVAILABLE);
            return;
        }
        if (device == null) {
            end(Outcome.UNHEARD);
            return;
        }
        worker.postDelayed(whole, WHOLE_MS);
        gatt = device.connectGatt(context, false, replies, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            end(Outcome.UNAVAILABLE);
            return;
        }
        expect(LINK_MS);
    }

    private final BluetoothGattCallback replies = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt source, final int status,
                                            final int state) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onLink(status, state);
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt source, final int status) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onServices(status);
                }
            });
        }

        // Da Android 13. Non chiama super, che darebbe la stessa risposta anche al metodo vecchio
        @Override
        public void onCharacteristicRead(BluetoothGatt source,
                                         final BluetoothGattCharacteristic item,
                                         final byte[] value, final int status) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onValue(item, value, status);
                }
            });
        }

        // Fino ad Android 12. Il valore si copia subito: la lettura dopo lo sovrascrive
        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicRead(BluetoothGatt source, BluetoothGattCharacteristic item,
                                         int status) {
            byte[] value = item.getValue();
            if (value == null) {
                value = new byte[0];
            }
            onCharacteristicRead(source, item, value.clone(), status);
        }
    };

    private void onLink(int status, int state) {
        if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
            if (read == null) {
                read = facts.group(lang.pick("Letto dall'apparecchio", "Read from the device"));
                expect(SERVICES_MS);
                worker.postDelayed(new Step(gatt) {
                    @Override
                    void take() {
                        if (!gatt.discoverServices()) {
                            end(Outcome.SILENT);
                        }
                    }
                }, SETTLE_MS);
            }
        } else if (isLocked(status)) {
            end(Outcome.LOCKED);
        } else {
            // Caduto: se ho già letto qualcosa lo tengo
            if (read != null && !read.rows.isEmpty()) {
                end(Outcome.READ);
            } else {
                end(Outcome.SILENT);
            }
        }
    }

    private void onServices(int status) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            end(Outcome.SILENT);
            return;
        }
        List<BluetoothGattService> services = gatt.getServices();
        Facts.Group listed = facts.group(lang.pick("Servizi", "Services"));
        if (services != null) {
            int count = 0;
            for (BluetoothGattService service : services) {
                if (count == MAX_SERVICES) {
                    listed.add("…", lang.pick("altri non elencati", "more not listed"));
                    break;
                }
                count = count + 1;
                // Il nome a sinistra, l'UUID lungo a destra dove può andare a capo
                listed.add(serviceName(service.getUuid()), shortOf(service.getUuid()));
            }
        }
        for (int[] pair : ALLOWED) {
            BluetoothGattService service = gatt.getService(uuid(pair[0]));
            if (service == null) {
                continue;
            }
            BluetoothGattCharacteristic item = service.getCharacteristic(uuid(pair[1]));
            if (item != null
                    && (item.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                queue.add(item);
            }
        }
        next();
    }

    /** Una lettura per volta: il client Bluetooth ne fa una sola alla volta. */
    private void next() {
        while (!queue.isEmpty()) {
            BluetoothGattCharacteristic item = queue.remove(0);
            if (gatt.readCharacteristic(item)) {
                expect(READ_MS);
                return;
            }
        }
        end(Outcome.READ);
    }

    private void onValue(BluetoothGattCharacteristic item, byte[] value, int status) {
        if (isLocked(status)) {
            // Vuole un accoppiamento: non lo chiedo io, e non continuo
            end(Outcome.LOCKED);
            return;
        }
        if (status == BluetoothGatt.GATT_SUCCESS && value != null) {
            int length = Math.min(value.length, MAX_BYTES);
            byte[] bytes = new byte[length];
            System.arraycopy(value, 0, bytes, 0, length);
            describe(item.getUuid(), bytes);
        }
        next();
    }

    private static boolean isLocked(int status) {
        return status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION
            || status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION
            || status == BluetoothGatt.GATT_INSUFFICIENT_AUTHORIZATION;
    }

    // ---------------------------------------------------------------- valori

    /** Ciò che l'apparecchio scrive è ostile: lunghezza limitata, testo ripulito. */
    private void describe(UUID uuid, byte[] value) {
        int code = codeOf(uuid);
        if (code == 0x2A01) {
            if (value.length >= 2) {
                int appearance = (value[0] & 0xFF) | (value[1] & 0xFF) << 8;
                read.add(lang.pick("Aspetto dichiarato", "Declared appearance"),
                    appearanceName(appearance) + " (0x" + hex4(appearance) + ")");
            }
        } else if (code == 0x2A19) {
            if (value.length >= 1 && (value[0] & 0xFF) <= 100) {
                read.add(lang.pick("Batteria", "Battery"), (value[0] & 0xFF) + "%");
            }
        } else if (code == 0x2A23) {
            read.add("System ID", hex(value));
        } else if (code == 0x2A50) {
            read.add("PnP ID", pnp(value));
        } else {
            String text = NetworkScanner.clean(new String(value, StandardCharsets.UTF_8),
                MAX_TEXT);
            read.add(characteristicName(code), text);
        }
    }

    private String characteristicName(int code) {
        switch (code) {
            case 0x2A00:
                return lang.pick("Nome dichiarato", "Declared name");
            case 0x2A29:
                return lang.pick("Produttore", "Manufacturer");
            case 0x2A24:
                return lang.pick("Modello", "Model");
            case 0x2A25:
                return lang.pick("Numero di serie", "Serial number");
            case 0x2A27:
                return "Hardware";
            case 0x2A26:
                return "Firmware";
            default:
                return "Software";
        }
    }

    /** Fonte, produttore, prodotto e versione (Device Information, PnP ID). */
    private String pnp(byte[] value) {
        if (value.length < 7) {
            return hex(value);
        }
        String source = "USB";
        if (value[0] == 1) {
            source = "Bluetooth SIG";
        }
        int vendor = (value[1] & 0xFF) | (value[2] & 0xFF) << 8;
        int product = (value[3] & 0xFF) | (value[4] & 0xFF) << 8;
        int version = (value[5] & 0xFF) | (value[6] & 0xFF) << 8;
        return source + " 0x" + hex4(vendor) + ", " + lang.pick("prodotto", "product") + " 0x"
            + hex4(product) + ", " + lang.pick("versione", "version") + " 0x" + hex4(version);
    }

    /** Categoria dell'aspetto (Bluetooth SIG, Assigned Numbers 2.6): i dieci bit alti. */
    private String appearanceName(int appearance) {
        switch (appearance >> 6) {
            case 1:
                return lang.pick("telefono", "phone");
            case 2:
                return "computer";
            case 3:
                return lang.pick("orologio", "watch");
            case 5:
                return "display";
            case 6:
                return lang.pick("telecomando", "remote control");
            case 7:
                return lang.pick("occhiali", "eyeglasses");
            case 8:
                return "tag";
            case 9:
                return lang.pick("portachiavi", "keyring");
            case 10:
                return lang.pick("lettore multimediale", "media player");
            case 12:
                return lang.pick("termometro", "thermometer");
            case 13:
                return lang.pick("cardiofrequenzimetro", "heart rate sensor");
            case 15:
                return lang.pick("tastiera, mouse o simili (HID)",
                    "keyboard, mouse or similar (HID)");
            default:
                return lang.pick("categoria", "category") + " " + (appearance >> 6);
        }
    }

    /** Nome dei servizi più comuni (Bluetooth SIG); gli altri restano con il loro UUID. */
    private String serviceName(UUID uuid) {
        if (!isStandard(uuid)) {
            return lang.pick("servizio del produttore", "vendor service");
        }
        switch (codeOf(uuid)) {
            case 0x1800:
                return "Generic Access";
            case 0x1801:
                return "Generic Attribute";
            case 0x1802:
                return "Immediate Alert";
            case 0x1803:
                return "Link Loss";
            case 0x1804:
                return "Tx Power";
            case 0x1805:
                return "Current Time";
            case 0x180A:
                return "Device Information";
            case 0x180D:
                return "Heart Rate";
            case 0x180F:
                return "Battery";
            case 0x1812:
                return "Human Interface Device";
            case 0x181C:
                return "User Data";
            case 0x184E:
                return "Audio Stream Control";
            case 0xFD44:
                return "Apple Find My";
            case 0xFE2C:
                return "Google Fast Pair";
            case 0xFEAA:
                return "Eddystone";
            default:
                return lang.pick("servizio standard", "standard service");
        }
    }

    private static UUID uuid(int code) {
        return UUID.fromString(String.format(Locale.ROOT, "0000%04x", code) + BASE);
    }

    private static boolean isStandard(UUID uuid) {
        String text = uuid.toString().toLowerCase(Locale.ROOT);
        return text.startsWith("0000") && text.endsWith(BASE);
    }

    private static int codeOf(UUID uuid) {
        if (!isStandard(uuid)) {
            return -1;
        }
        return Integer.parseInt(uuid.toString().substring(4, 8), 16);
    }

    /** 0x180A per i servizi standard, l'UUID intero per gli altri. */
    private static String shortOf(UUID uuid) {
        if (isStandard(uuid)) {
            return "0x" + uuid.toString().substring(4, 8).toUpperCase(Locale.ROOT);
        }
        return uuid.toString().toUpperCase(Locale.ROOT);
    }

    private static String hex4(int value) {
        return String.format(Locale.ROOT, "%04X", value);
    }

    private static String hex(byte[] value) {
        StringBuilder text = new StringBuilder();
        for (byte item : value) {
            text.append(String.format(Locale.ROOT, "%02X ", item));
        }
        return text.toString().trim();
    }

    // ---------------------------------------------------------------- attese e uscita

    /** Una sola scadenza per volta, oltre a quella di tutto il tentativo. */
    private void expect(long limitMs) {
        worker.removeCallbacks(deadline);
        worker.postDelayed(deadline, limitMs);
    }

    private void end(final Outcome outcome) {
        if (over) {
            return;
        }
        over = true;
        worker.removeCallbacksAndMessages(null);
        final BluetoothGatt old = gatt;
        gatt = null;
        if (old != null) {
            try {
                old.disconnect();
            } catch (RuntimeException ignored) {
                // Bluetooth spento o permesso tolto: close() va chiamato lo stesso
            }
        }
        closer.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (old != null) {
                    try {
                        old.close();
                    } catch (RuntimeException ignored) {
                        // Non c'è più nulla da chiudere
                    }
                }
                thread.quitSafely();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (current == BleReader.this) {
                            current = null;
                        }
                        if (watcher != null) {
                            watcher.onRead(outcome, facts);
                            watcher = null;
                        }
                    }
                });
            }
        }, CLOSE_MS);
    }
}
