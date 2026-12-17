package com.ciunix.sentinella;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Fa suonare un tracker: lo cerca, si collega, accende le risposte, manda il comando, ascolta che
 * cosa risponde e chiude. Le regole stanno in Chime, qui c'è solo il Bluetooth. Con un Tile della
 * persona, che obbedisce solo alla sua chiave, il dialogo lo fa TileTalk: qui lo si porta.
 *
 * Android consegna ogni cosa su un thread diverso, a volte tardi e a volte due volte. Qui tutto
 * torna in fila su un thread solo: ogni passo trova concluso quello prima, e chi arriva tardi non
 * conta più. Ogni attesa ha una scadenza, e l'uscita è una sola: end(), che chiude sempre il
 * collegamento.
 *
 * Un comando consegnato non è un suono: RINGING vale solo dopo il sì del tracker.
 * Un tocco, un suono: mi ricollego da solo finché nessun comando è partito, mai dopo. Ogni
 * oggetto si usa una volta sola: per riprovare se ne crea un altro.
 */
class Ringer {

    /** A che punto è. Da STOPPED in poi è finita, e il collegamento è chiuso. */
    enum Stage {
        /** Aspetto un suo annuncio. */
        SEARCHING,
        /** L'ho sentito: mi collego e gli mando il comando. */
        CONNECTING,
        /** Ha risposto che sta suonando. */
        RINGING,
        /** Ha ricevuto il comando, ma non dice se suona. */
        SENT,
        /** Gli chiedo di smettere. */
        STOPPING,
        /** Gli ho chiesto di smettere; o chi guardava se n'è andato prima del comando. */
        STOPPED,
        /** Suonava e ha finito. */
        FINISHED,
        /** Suonava, poi ho perso il collegamento. */
        CUT,
        /** Il comando è partito, ma non so se ha suonato. */
        UNCONFIRMED,
        /** Ha risposto di no. */
        REFUSED,
        /** È un Tile, e la chiave scritta dalla persona non è la sua. */
        WRONG_KEY,
        /** Non offre nessuna delle funzioni aperte a tutti. */
        CLOSED,
        /** Nessun annuncio: è lontano, spento, o ha cambiato identità. */
        NOT_FOUND,
        /** Lo sento, ma il collegamento non riesce. */
        SILENT,
        /** È il Bluetooth del telefono che adesso non cerca o non si collega. */
        BUSY,
        /** Mancano il Bluetooth, la posizione o un permesso. */
        UNAVAILABLE;

        boolean isOver() {
            return compareTo(STOPPED) >= 0;
        }
    }

    /** Racconta come va. Sempre sul thread grafico, e mai più dopo leave(). */
    interface Watcher {
        /**
         * stoppable: vero se questo tracker ha un comando per smettere.
         * trace: che cosa ci siamo detti finora, per la grafica tecnica.
         */
        void onStage(Stage stage, boolean stoppable, String trace);
    }

    /** Che cosa sto aspettando, e per quanto al massimo. */
    private enum Phase {
        /** Un annuncio: un tracker ne manda uno ogni 2-4 secondi. */
        SIGHTING(15000L),
        /** Il collegamento, contando tutti i tentativi. */
        LINK(30000L),
        /** L'elenco dei servizi. */
        SERVICES(10000L),
        /** La conferma che le risposte sono accese. */
        REPLIES(5000L),
        /** La conferma che il comando è arrivato. */
        DELIVERY(5000L),
        /** Il sì o il no. */
        ANSWER(4000L),
        /** La fine del suono, che per regola dura al massimo 30 secondi. */
        SOUND(35000L),
        /** La fine del suono dopo «Ferma». */
        SILENCE(2000L);

        final long limitMs;

        Phase(long limitMs) {
            this.limitMs = limitMs;
        }
    }

    private static final int MAX_ATTEMPTS = 3;
    /** Chi cade dopo tanto tempo non c'è più: riprovare farebbe solo aspettare. */
    private static final long EARLY_MS = 20000L;
    /** Attesa prudente prima di chiedere i servizi: la stessa della libreria di Nordic. */
    private static final long SETTLE_MS = 300L;
    /**
     * Fra disconnect() e close(). Almeno fino ad Android 12 close() non fa nulla se il
     * collegamento è stato chiesto da pochi istanti: nascerebbe lo stesso, e resterebbe acceso.
     */
    private static final long CLOSE_MS = 500L;
    /** Fra una chiusura e il tentativo dopo. */
    private static final long REST_MS = 200L;
    private static final long PULSE_MS = 1000L;
    /**
     * Per quanto vale un annuncio già sentito. Android concede cinque ricerche in mezzo minuto, e
     * almeno fino alla 12 la sesta resta muta senza dirlo: chi riprova subito non ne consuma.
     */
    private static final long FRESH_MS = 60000L;
    /** Più della somma di tutte le attese: oltre, il telefono può comunque addormentarsi. */
    private static final long AWAKE_MS = 150000L;
    /** Con questo codice Android dice che il collegamento è saltato: non è un no del tracker. */
    private static final int GATT_ERROR = 133;
    /** Descrittore che accende le risposte di una caratteristica (Bluetooth SIG, 0x2902). */
    private static final UUID REPLY_SWITCH =
        UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");
    private static final int MAX_TRACE = 1500;
    private static final int MAX_BYTES = 12;

    /** Quello in corso in tutta l'app, oppure null. Si scrive solo dal thread grafico. */
    private static volatile Ringer current = null;
    private static volatile ScanResult lastHeard = null;

    private final Context context;
    private final String address;
    private final RadioRules.Tracker tracker;
    /** Null dopo leave(). Solo per il thread grafico. */
    private Watcher watcher;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("sentinella-ring");
    /** Passi e scadenze: end() li butta via tutti insieme. */
    private Handler worker;
    /** Solo le chiusure, sullo stesso thread: queste non le butta via nessuno. */
    private Handler closer;
    private PowerManager.WakeLock lock;

    // Da qui in giù solo sul thread a parte
    private Stage stage = Stage.SEARCHING;
    private Phase phase = Phase.SIGHTING;
    private boolean over = false;
    private BluetoothLeScanner scanner = null;
    /** Vero se la ricerca ha sentito almeno un dispositivo qualunque. */
    private volatile boolean hearing = false;
    private BluetoothDevice device = null;
    private BluetoothGatt gatt = null;
    private int attempts = 0;
    private long attemptStart = 0;
    private long linkLimit = 0;
    /** Funzioni offerte dal tracker e non ancora provate. */
    private List<Chime.Function> functions = new ArrayList<Chime.Function>();
    private Chime.Function function = null;
    private BluetoothGattCharacteristic characteristic = null;
    /** Null se il tracker non è un Tile con la sua chiave. */
    private TileTalk tile;
    /** Un messaggio per il Tile che Android non ha ancora potuto spedire. */
    private byte[] unsent = null;
    /** Vero da quando un comando è partito: da lì può aver suonato. */
    private boolean commanded = false;
    private boolean stopSent = false;
    /** Ha detto di non aver capito prima che arrivasse la conferma della scrittura. */
    private boolean misread = false;
    private final StringBuilder trace = new StringBuilder();

    /** Un passo sul nostro thread. source: il collegamento che lo riguarda, null se nessuno. */
    private abstract class Step implements Runnable {
        private final BluetoothGatt source;

        Step(BluetoothGatt source) {
            this.source = source;
        }

        abstract void take();

        @Override
        public void run() {
            // Arrivato a cose finite, o da un collegamento che ho già chiuso
            if (over || (source != null && source != gatt)) {
                return;
            }
            try {
                take();
            } catch (RuntimeException error) {
                // Bluetooth spento, o permesso tolto, proprio in questo momento
                note(error.getClass().getSimpleName());
                end(broken(Stage.UNAVAILABLE));
            }
        }
    }

    private final Step deadline = new Step(null) {
        @Override
        void take() {
            expire();
        }
    };

    /** Se il Bluetooth si spegne non sempre Android avvisa chi era collegato: guardo da me. */
    private final Step pulse = new Step(null) {
        @Override
        void take() {
            if (Inspector.isBluetoothOn(context)) {
                worker.postDelayed(this, PULSE_MS);
            } else {
                end(broken(Stage.UNAVAILABLE));
            }
        }
    };

    Ringer(Context context, String address, RadioRules.Tracker tracker, Watcher watcher) {
        this(context, address, tracker, null, watcher);
    }

    /** tileKey: la chiave di un Tile della persona, null per ogni altro tracker. */
    Ringer(Context context, String address, RadioRules.Tracker tracker, byte[] tileKey,
           Watcher watcher) {
        this.context = context.getApplicationContext();
        this.address = address;
        this.tracker = tracker;
        this.watcher = watcher;
        if (tileKey == null) {
            this.tile = null;
        } else {
            this.tile = new TileTalk(tileKey);
        }
    }

    // ---------------------------------------------------------------- comandi

    /** Vero se l'app sta parlando con un tracker: intanto è meglio non usare il Bluetooth. */
    static boolean isBusy() {
        return current != null;
    }

    /** Comincia. Dal thread grafico, una volta sola. */
    void start() {
        // Uno per volta: se ce n'è un altro, smette
        if (current != null) {
            current.leave();
        }
        current = this;
        // Se lo schermo si spegne il processore si ferma, e con lui le scadenze e la chiusura
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sentinella:ring");
        lock.setReferenceCounted(false);
        lock.acquire(AWAKE_MS);
        thread.start();
        worker = new Handler(thread.getLooper());
        closer = new Handler(thread.getLooper());
        worker.post(new Step(null) {
            @Override
            void take() {
                search();
            }
        });
    }

    /** «Ferma»: se il comando è già partito chiedo al tracker di smettere, poi chiudo. */
    void stop() {
        worker.post(new Step(null) {
            @Override
            void take() {
                hush();
            }
        });
    }

    /** Chi guardava se ne va: come stop(), ma da qui in poi non racconto più nulla. */
    void leave() {
        watcher = null;
        stop();
    }

    // ---------------------------------------------------------------- ricerca

    private void search() {
        show(Stage.SEARCHING);
        if (!isReady()) {
            end(Stage.UNAVAILABLE);
            return;
        }
        worker.postDelayed(pulse, PULSE_MS);
        ScanResult last = lastHeard;
        if (last != null && address.equals(last.getDevice().getAddress()) && isFresh(last)) {
            found(last);
            return;
        }
        scanner = Inspector.bluetoothAdapter(context).getBluetoothLeScanner();
        if (scanner == null) {
            end(Stage.UNAVAILABLE);
            return;
        }
        enter(Phase.SIGHTING);
        ScanSettings settings = new ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(null, settings, ears);
    }

    private boolean isReady() {
        return Inspector.isBluetoothOn(context) && Inspector.hasLocationPermission(context)
            && Inspector.isLocationOn(context) && isAllowed();
    }

    /** Da Android 12 cercare e collegarsi sono permessi a parte, che si possono togliere. */
    private boolean isAllowed() {
        return Build.VERSION.SDK_INT < 31
            || (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED
            && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED);
    }

    private static boolean isFresh(ScanResult result) {
        long age = SystemClock.elapsedRealtime() - result.getTimestampNanos() / 1000000L;
        return age < FRESH_MS;
    }

    private final ScanCallback ears = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, final ScanResult result) {
            hearing = true;
            if (result.getDevice() != null
                    && address.equals(result.getDevice().getAddress())) {
                worker.post(new Step(null) {
                    @Override
                    void take() {
                        found(result);
                    }
                });
            }
        }

        @Override
        public void onScanFailed(final int errorCode) {
            worker.post(new Step(null) {
                @Override
                void take() {
                    // Dopo stopScan() non conta più: il collegamento è già partito
                    if (scanner != null) {
                        note("scan " + errorCode);
                        end(Stage.BUSY);
                    }
                }
            });
        }
    };

    private void stopScan() {
        if (scanner != null) {
            try {
                scanner.stopScan(ears);
            } catch (RuntimeException ignored) {
                // Bluetooth spento nel frattempo
            }
            scanner = null;
        }
    }

    /**
     * Sentito. Mi collego al dispositivo che arriva con l'annuncio e non al solo indirizzo: i
     * tracker ne usano uno casuale, e Android deve saperlo per raggiungerli.
     */
    private void found(ScanResult result) {
        if (device != null) {
            // Un altro annuncio, che era già in coda
            return;
        }
        lastHeard = result;
        device = result.getDevice();
        note(address + " " + result.getRssi() + " dBm");
        // Cercare e collegarsi insieme riesce male
        stopScan();
        show(Stage.CONNECTING);
        linkLimit = SystemClock.elapsedRealtime() + Phase.LINK.limitMs;
        connect();
    }

    // ---------------------------------------------------------------- collegamento

    private void connect() {
        attempts = attempts + 1;
        attemptStart = SystemClock.elapsedRealtime();
        gatt = device.connectGatt(context, false, replies, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            end(Stage.BUSY);
            return;
        }
        enter(Phase.LINK, linkLimit - attemptStart);
    }

    /** Android risponde su thread suoi: qui ogni risposta si rimette in fila sul nostro. */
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

        @Override
        public void onDescriptorWrite(BluetoothGatt source, BluetoothGattDescriptor descriptor,
                                      final int status) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onSwitched(status);
                }
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt source,
                                          BluetoothGattCharacteristic written,
                                          final int status) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onDelivered(status);
                }
            });
        }

        // Da Android 13. Non chiama super, che darebbe la stessa risposta anche al metodo vecchio
        @Override
        public void onCharacteristicChanged(BluetoothGatt source,
                                            final BluetoothGattCharacteristic speaker,
                                            final byte[] value) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    onAnswer(speaker, value);
                }
            });
        }

        // Fino ad Android 12. Il valore si copia subito: la risposta dopo lo sovrascrive
        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt source,
                                            BluetoothGattCharacteristic speaker) {
            byte[] value = speaker.getValue();
            if (value != null) {
                onCharacteristicChanged(source, speaker, value.clone());
            }
        }
    };

    private void onLink(int status, int state) {
        note("GATT " + status + "/" + state);
        if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
            if (phase == Phase.LINK) {
                enter(Phase.SERVICES);
                askServices();
            }
        } else if (status != BluetoothGatt.GATT_SUCCESS
                || state == BluetoothProfile.STATE_DISCONNECTED) {
            dropped();
        }
    }

    private void askServices() {
        long settle = SETTLE_MS;
        if (Chime.isHasty(tracker)) {
            settle = 0;
        }
        worker.postDelayed(new Step(gatt) {
            @Override
            void take() {
                if (phase == Phase.SERVICES && !gatt.discoverServices()) {
                    dropped();
                }
            }
        }, settle);
    }

    /** Il collegamento è caduto, o non è mai nato. */
    private void dropped() {
        long now = SystemClock.elapsedRealtime();
        boolean again = !commanded && attempts < MAX_ATTEMPTS && now < linkLimit
            && now - attemptStart < EARLY_MS;
        if (!again) {
            // Per un AirTag di prima generazione, dopo il comando, è la fine normale
            end(broken(Stage.SILENT));
            return;
        }
        release();
        if (tile != null) {
            tile = tile.again();
            unsent = null;
        }
        worker.removeCallbacks(deadline);
        worker.postDelayed(new Step(null) {
            @Override
            void take() {
                connect();
            }
        }, CLOSE_MS + REST_MS);
    }

    private void onServices(int status) {
        if (phase != Phase.SERVICES) {
            return;
        }
        if (status != BluetoothGatt.GATT_SUCCESS) {
            note("= " + status);
            dropped();
            return;
        }
        List<UUID> services = new ArrayList<UUID>();
        StringBuilder names = new StringBuilder();
        for (BluetoothGattService service : gatt.getServices()) {
            services.add(service.getUuid());
            names.append(service.getUuid().toString(), 0, 8).append(' ');
        }
        note(names.toString());
        if (tile != null) {
            openTile();
            return;
        }
        functions = Chime.functions(tracker, services);
        if (!next()) {
            end(Stage.CLOSED);
        }
    }

    // ---------------------------------------------------------------- Tile della persona

    /** Accende le risposte; il dialogo comincia in command(), quando sono accese. */
    private void openTile() {
        characteristic = tilePart(TileTalk.ANSWER);
        if (characteristic == null || tilePart(TileTalk.COMMAND) == null) {
            end(Stage.CLOSED);
        } else if (!turnOnReplies()) {
            end(broken(Stage.SILENT));
        }
    }

    private BluetoothGattCharacteristic tilePart(UUID id) {
        BluetoothGattService service = gatt.getService(TileTalk.SERVICE);
        if (service == null) {
            return null;
        }
        return service.getCharacteristic(id);
    }

    /** Se un'altra scrittura è ancora in viaggio non parte: ci riprovo alla sua conferma. */
    private void tell(byte[] message) {
        if (message != null && !write(message)) {
            unsent = message;
        }
    }

    private void onTile(byte[] value) {
        byte[] next = tile.hear(value);
        if (next != null) {
            commanded = tile.hasAsked();
            enter(Phase.ANSWER);
            tell(next);
        }
        TileTalk.State told = tile.state();
        if (told == TileTalk.State.WRONG_KEY) {
            end(Stage.WRONG_KEY);
        } else if (told == TileTalk.State.REFUSED && !commanded) {
            // Ha chiuso durante i saluti: della chiave non ha ancora detto nulla
            end(Stage.SILENT);
        } else if (told == TileTalk.State.REFUSED) {
            end(Stage.REFUSED);
        } else if (told == TileTalk.State.STOPPED) {
            end(Stage.STOPPED);
        } else if (told == TileTalk.State.RINGING && phase == Phase.ANSWER) {
            show(Stage.RINGING);
            enter(Phase.SOUND);
        }
    }

    // ---------------------------------------------------------------- comando e risposte

    /** Passa alla prossima funzione offerta dal tracker. Falso se non ce ne sono altre. */
    private boolean next() {
        while (!functions.isEmpty()) {
            Chime.Function candidate = functions.remove(0);
            BluetoothGattService service = gatt.getService(candidate.service);
            BluetoothGattCharacteristic target = null;
            if (service != null) {
                target = service.getCharacteristic(candidate.characteristic);
            }
            if (target != null) {
                function = candidate;
                characteristic = target;
                misread = false;
                if (!function.answers || !turnOnReplies()) {
                    command();
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Accende le risposte; il comando parte quando arriva la conferma, perché Android porta
     * avanti una scrittura per volta. Falso se non si può: si va avanti senza.
     */
    private boolean turnOnReplies() {
        gatt.setCharacteristicNotification(characteristic, true);
        BluetoothGattDescriptor descriptor = characteristic.getDescriptor(REPLY_SWITCH);
        if (descriptor == null) {
            return false;
        }
        byte[] on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
        if ((characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE)
                != 0) {
            on = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        }
        enter(Phase.REPLIES);
        return write(descriptor, on);
    }

    private void onSwitched(int status) {
        note("= " + status);
        if (phase == Phase.REPLIES && status == GATT_ERROR) {
            dropped();
        } else if (phase == Phase.REPLIES) {
            // Anche se il tracker non le ha accese: può suonare lo stesso, senza dirlo
            command();
        } else if (phase == Phase.SILENCE) {
            sendStop();
        }
    }

    private void command() {
        if (tile != null) {
            characteristic = tilePart(TileTalk.COMMAND);
            enter(Phase.ANSWER);
            tell(tile.begin());
            return;
        }
        enter(Phase.DELIVERY);
        if (write(function.start)) {
            commanded = true;
        } else if (!next()) {
            end(broken(Stage.SILENT));
        }
    }

    private void onDelivered(int status) {
        note("= " + status);
        if (tile != null) {
            byte[] left = unsent;
            unsent = null;
            tell(left);
        } else if (phase == Phase.SILENCE) {
            sendStop();
        } else if (phase == Phase.DELIVERY) {
            // In un'altra fase la risposta è arrivata prima di questa conferma
            if (status == GATT_ERROR) {
                dropped();
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                // Il tracker non accetta la scrittura: se ha un'altra funzione provo quella
                if (!next()) {
                    end(Stage.REFUSED);
                }
            } else if (misread) {
                misunderstood();
            } else if (function.answers) {
                enter(Phase.ANSWER);
            } else {
                listen();
            }
        }
    }

    /** Il comando è arrivato ma non ho un sì: non posso dire che suona, solo di ascoltare. */
    private void listen() {
        show(Stage.SENT);
        enter(Phase.SOUND);
    }

    private void onAnswer(BluetoothGattCharacteristic speaker, byte[] value) {
        note("< " + hex(value));
        if (tile != null) {
            onTile(value);
            return;
        }
        for (Chime.Function candidate : Chime.Function.values()) {
            if (candidate.characteristic.equals(speaker.getUuid())) {
                onReply(candidate, speaker, Chime.read(candidate, value));
                return;
            }
        }
    }

    private void onReply(Chime.Function from, BluetoothGattCharacteristic speaker,
                         Chime.Reply reply) {
        if (phase == Phase.SILENCE) {
            if (reply == Chime.Reply.HUSHED || reply == Chime.Reply.FINISHED) {
                end(Stage.STOPPED);
            }
        } else if (commanded && reply == Chime.Reply.FINISHED) {
            end(Stage.FINISHED);
        } else if (commanded && stage != Stage.RINGING) {
            if (reply == Chime.Reply.RINGING) {
                // Può essere un sì in ritardo della funzione di prima: è a lei che va lo stop
                function = from;
                characteristic = speaker;
                show(Stage.RINGING);
                enter(Phase.SOUND);
            } else if (reply == Chime.Reply.REFUSED) {
                // Un no è una risposta: non insisto con un'altra funzione
                end(Stage.REFUSED);
            } else if (reply == Chime.Reply.MISUNDERSTOOD && phase == Phase.DELIVERY) {
                // Android porta avanti una scrittura per volta: aspetto che finisca questa
                misread = true;
            } else if (reply == Chime.Reply.MISUNDERSTOOD
                    && (phase == Phase.ANSWER || phase == Phase.SOUND)) {
                // Mentre accendo le risposte di un'altra funzione parla ancora quella lasciata
                misunderstood();
            }
        }
    }

    /** Il comando non è stato capito: provo la prossima funzione, se il tracker ne offre. */
    private void misunderstood() {
        if (!next()) {
            end(Stage.CLOSED);
        }
    }

    private void hush() {
        if (phase == Phase.SILENCE) {
            return;
        }
        if (!commanded || (tile == null && function.stop == null)) {
            end(Stage.STOPPED);
            return;
        }
        show(Stage.STOPPING);
        enter(Phase.SILENCE);
        if (tile != null) {
            tell(tile.stop());
        } else {
            sendStop();
        }
    }

    /** Se un'altra scrittura è ancora in viaggio non parte: ci riprovo alla sua conferma. */
    private void sendStop() {
        if (!stopSent) {
            stopSent = write(function.stop);
        }
    }

    /** Falso se Android non la può spedire. */
    @SuppressWarnings("deprecation")
    private boolean write(byte[] value) {
        note("> " + hex(value));
        int type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        if (tile != null) {
            // Il suo canale dei comandi non dà conferme: la risposta è un messaggio a parte
            type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            return gatt.writeCharacteristic(characteristic, value, type)
                == BluetoothStatusCodes.SUCCESS;
        }
        characteristic.setWriteType(type);
        return characteristic.setValue(value) && gatt.writeCharacteristic(characteristic);
    }

    @SuppressWarnings("deprecation")
    private boolean write(BluetoothGattDescriptor descriptor, byte[] value) {
        note("2902 > " + hex(value));
        if (Build.VERSION.SDK_INT >= 33) {
            return gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS;
        }
        return descriptor.setValue(value) && gatt.writeDescriptor(descriptor);
    }

    // ---------------------------------------------------------------- attese e uscita

    private void enter(Phase next) {
        enter(next, next.limitMs);
    }

    /** Comincia un'attesa, e con lei la sua scadenza: ce n'è sempre una sola. */
    private void enter(Phase next, long limitMs) {
        phase = next;
        worker.removeCallbacks(deadline);
        worker.postDelayed(deadline, limitMs);
    }

    private void expire() {
        if (phase == Phase.SIGHTING && hearing) {
            end(Stage.NOT_FOUND);
        } else if (phase == Phase.SIGHTING) {
            // Non ho sentito nessuno, nemmeno altri: il problema è il telefono, non il tracker
            end(Stage.BUSY);
        } else if (phase == Phase.ANSWER && !commanded) {
            // Un Tile che non risponde ai saluti: il comando non l'ha mai ricevuto
            end(Stage.SILENT);
        } else if (phase == Phase.ANSWER) {
            // Consegnato, ma né sì né no: se il tracker ha un'altra funzione provo quella
            if (!next()) {
                listen();
            }
        } else if (phase == Phase.SOUND && tile != null) {
            // Un Tile non dice quando ha finito, né quanto dura: gli chiedo di smettere
            hush();
        } else if (phase == Phase.SOUND && stage == Stage.RINGING) {
            // Nessun suono dura tanto: ha finito e non l'ha detto
            end(Stage.FINISHED);
        } else {
            end(broken(Stage.SILENT));
        }
    }

    /**
     * Che cosa dire quando qualcosa si rompe. Dopo il comando può aver suonato, e dopo un sì ha
     * suonato di certo: dire soltanto che non risponde non sarebbe più vero.
     */
    private Stage broken(Stage failure) {
        if (phase == Phase.SILENCE) {
            return Stage.STOPPED;
        }
        if (stage == Stage.RINGING) {
            return Stage.CUT;
        }
        if (commanded) {
            return Stage.UNCONFIRMED;
        }
        return failure;
    }

    /** L'unica uscita. Dopo di lei nessun passo viene più fatto. */
    private void end(Stage last) {
        if (over) {
            return;
        }
        over = true;
        worker.removeCallbacksAndMessages(null);
        stopScan();
        release();
        // In coda dopo tutte le chiusure: solo allora il thread può finire
        closer.postDelayed(new Runnable() {
            @Override
            public void run() {
                thread.quitSafely();
                lock.release();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (current == Ringer.this) {
                            current = null;
                        }
                    }
                });
            }
        }, CLOSE_MS);
        show(last);
    }

    /** Ogni collegamento passa di qui una volta sola: gatt torna subito null. */
    private void release() {
        final BluetoothGatt old = gatt;
        gatt = null;
        if (old == null) {
            return;
        }
        try {
            old.disconnect();
        } catch (RuntimeException ignored) {
            // Bluetooth spento o permesso tolto: close() va chiamato lo stesso
        }
        closer.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    old.close();
                } catch (RuntimeException ignored) {
                    // Come sopra: non c'è più nulla da chiudere
                }
            }
        }, CLOSE_MS);
    }

    private void show(Stage next) {
        stage = next;
        final Stage shown = next;
        final boolean stoppable = tile != null || (function != null && function.stop != null);
        final String text = trace.toString();
        main.post(new Runnable() {
            @Override
            public void run() {
                if (watcher != null) {
                    watcher.onStage(shown, stoppable, text);
                }
            }
        });
    }

    /** Il tracker decide che cosa scrive e quante volte: oltre un certo punto smetto di segnare. */
    private void note(String line) {
        if (trace.length() < MAX_TRACE) {
            if (trace.length() > 0) {
                trace.append('\n');
            }
            trace.append(line, 0, Math.min(line.length(), MAX_TRACE));
        }
    }

    private static String hex(byte[] value) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < value.length && index < MAX_BYTES; index++) {
            text.append(String.format(Locale.ROOT, "%02X ", value[index]));
        }
        return text.toString().trim();
    }
}
