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
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Il telecomando di un apparecchio Bluetooth a basso consumo già accoppiato: si collega, guarda
 * quali funzioni accettano un comando (le regole stanno in BleRules) e manda i codici uno per
 * volta. Come in Ringer, ogni risposta di Android torna in fila su un thread solo e ogni attesa ha
 * una scadenza; qui però il collegamento resta aperto finché si guarda la pagina.
 *
 * Riprova a collegarsi da solo solo se il tentativo è caduto subito, e mai dopo essere stato
 * pronto: lì ci sono già stati comandi.
 */
class BleLink extends RemoteLink {

    private static final int MAX_ATTEMPTS = 3;
    /** Tutto il collegamento, con i tentativi. */
    private static final long LINK_MS = 20000L;
    private static final long SERVICES_MS = 10000L;
    /** Una scrittura o una lettura: lo standard dà al più 30 secondi, chi c'è risponde subito. */
    private static final long JOB_MS = 6000L;
    private static final long LABEL_MS = 2000L;
    /**
     * Attesa prima di chiedere le funzioni a un apparecchio già accoppiato: la stessa della
     * libreria di Nordic. Prima, Android darebbe l'elenco che ricorda, anche se è cambiato.
     */
    private static final long SETTLE_MS = 1600L;
    /** Vedi Ringer: fino ad Android 12 close() subito dopo la richiesta non chiude. */
    private static final long CLOSE_MS = 500L;
    private static final long REST_MS = 200L;
    private static final long PULSE_MS = 1000L;
    /** Comandi in attesa: chi tocca in fretta li ritrova tutti, ma non una valanga. */
    private static final int MAX_WAITING = 8;
    private static final int MAX_FUNCTIONS = 60;
    private static final int MAX_LABELS = 12;
    private static final int MAX_LABEL = 40;
    private static final int MAX_SPEAKERS = 4;
    /** Quanto sta in un messaggio se non se ne chiede uno più grande. */
    private static final int SHORT_BYTES = 20;
    private static final int LARGE_MTU = 517;
    private static final int MTU_HEAD = 3;
    private static final UUID LABEL = BleRules.id("2901");
    private static final UUID REPLY_SWITCH = BleRules.id("2902");

    /** A quale richiesta risponde Android: la misura dei messaggi, per dire, può arrivare da sé. */
    private enum Kind { NOTHING, LABEL, SWITCH, SIZE, READ, WRITE }

    private final BluetoothDevice device;
    /** Solo le chiusure, sullo stesso thread: queste non le butta via nessuno. */
    private Handler closer;

    // Da qui in giù solo sul thread a parte
    private BluetoothGatt gatt = null;
    private int attempts = 0;
    private long linkLimit = 0;
    private boolean listed = false;
    /** Vero da quando la pagina sa che è pronto: da lì possono essere partiti comandi. */
    private boolean presented = false;
    /** Vero se a chiedere i nomi delle funzioni l'apparecchio si è bloccato. */
    private boolean nameless = false;
    private boolean closing = false;
    private int mtu = SHORT_BYTES + MTU_HEAD;
    private boolean mtuAsked = false;
    private final List<BleRules.Function> found = new ArrayList<BleRules.Function>();
    /** Le stesse, come le conosce Android: allo stesso posto nell'elenco. */
    private final List<BluetoothGattCharacteristic> items =
        new ArrayList<BluetoothGattCharacteristic>();
    private final ArrayDeque<Job> waiting = new ArrayDeque<Job>();
    private Job job = null;
    /** Servizi di cui ho già acceso le risposte. */
    private final Set<UUID> listening = new HashSet<UUID>();
    /** Funzioni di cui la pagina mostra il valore: ciò che dicono non è una risposta. */
    private final Set<String> watched = new HashSet<String>();

    BleLink(Context context, BluetoothDevice device, Lang lang, Watcher watcher) {
        super(context, lang, "sentinella-remote", watcher);
        this.device = device;
    }

    /** Da Android 12 collegarsi è un permesso a parte, che si può togliere. */
    static boolean isAllowed(Context context) {
        return Build.VERSION.SDK_INT < 31
            || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Un passo sul nostro thread: chi arriva a cose finite o da un altro collegamento no. */
    private abstract class Step implements Runnable {
        private final BluetoothGatt source;

        Step(BluetoothGatt source) {
            this.source = source;
        }

        abstract void take();

        @Override
        public void run() {
            if (over || closing || (source != null && source != gatt)) {
                return;
            }
            try {
                take();
            } catch (RuntimeException error) {
                // Bluetooth spento, o permesso tolto, proprio in questo momento
                stop(State.UNAVAILABLE, "");
            }
        }
    }

    /** Una richiesta all'apparecchio. Android ne porta avanti una per volta. */
    private abstract class Job {
        final Kind kind;

        Job(Kind kind) {
            this.kind = kind;
        }

        /** La spedisce; falso se Android non può. */
        abstract boolean begin();

        /** Finita: status è la risposta dell'apparecchio, value ciò che ha letto. */
        abstract void done(int status, byte[] value);

        long limitMs() {
            return JOB_MS;
        }

        /** Non è partita, o il collegamento è caduto mentre era in viaggio. */
        void lost(boolean left) {
        }
    }

    private final Step deadline = new Step(null) {
        @Override
        void take() {
            // Android resta in attesa di quella risposta e non spedisce altro: si ricomincia
            if (job != null && job.kind == Kind.LABEL) {
                nameless = true;
                linkLimit = SystemClock.elapsedRealtime() + LINK_MS;
            }
            drop();
        }
    };

    private final Step pulse = new Step(null) {
        @Override
        void take() {
            if (Inspector.isBluetoothOn(context)) {
                worker.postDelayed(this, PULSE_MS);
            } else {
                stop(State.UNAVAILABLE, "");
            }
        }
    };

    // ---------------------------------------------------------------- collegamento

    @Override
    void begin() {
        closer = new Handler(worker.getLooper());
        worker.post(new Step(null) {
            @Override
            void take() {
                if (!Inspector.isBluetoothOn(context) || !isAllowed(context)) {
                    stop(State.UNAVAILABLE, "");
                    return;
                }
                String refusal = BleRules.refusal(Bonds.classOf(device), lang);
                if (refusal != null) {
                    stop(State.CLOSED, refusal);
                    return;
                }
                linkLimit = SystemClock.elapsedRealtime() + LINK_MS;
                worker.postDelayed(pulse, PULSE_MS);
                connect();
            }
        });
    }

    private void connect() {
        attempts = attempts + 1;
        gatt = device.connectGatt(context, false, replies, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            stop(State.UNAVAILABLE, "");
            return;
        }
        expect(linkLimit - SystemClock.elapsedRealtime());
    }

    /** Android risponde su thread suoi: qui ogni risposta si rimette in fila sul nostro. */
    private final BluetoothGattCallback replies = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt source, final int status,
                                            final int newState) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    if (status == BluetoothGatt.GATT_SUCCESS
                            && newState == BluetoothProfile.STATE_CONNECTED) {
                        askServices();
                    } else if (status != BluetoothGatt.GATT_SUCCESS
                            || newState == BluetoothProfile.STATE_DISCONNECTED) {
                        drop();
                    }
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
                                      int status) {
            answer(source, Kind.SWITCH, status, null);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt source,
                                          BluetoothGattCharacteristic written, int status) {
            answer(source, Kind.WRITE, status, null);
        }

        @Override
        public void onMtuChanged(BluetoothGatt source, final int newMtu, final int status) {
            worker.post(new Step(source) {
                @Override
                void take() {
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        mtu = newMtu;
                    }
                }
            });
            answer(source, Kind.SIZE, status, null);
        }

        // Da Android 13. Non chiama super, che darebbe la stessa risposta anche al metodo vecchio
        @Override
        public void onDescriptorRead(BluetoothGatt source, BluetoothGattDescriptor descriptor,
                                     int status, byte[] value) {
            answer(source, Kind.LABEL, status, value);
        }

        // Fino ad Android 12. Il valore si copia subito: la lettura dopo lo sovrascrive
        @Override
        @SuppressWarnings("deprecation")
        public void onDescriptorRead(BluetoothGatt source, BluetoothGattDescriptor descriptor,
                                     int status) {
            answer(source, Kind.LABEL, status, copy(descriptor.getValue()));
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt source, BluetoothGattCharacteristic item,
                                         byte[] value, int status) {
            answer(source, Kind.READ, status, value);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicRead(BluetoothGatt source, BluetoothGattCharacteristic item,
                                         int status) {
            answer(source, Kind.READ, status, copy(item.getValue()));
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt source,
                                            BluetoothGattCharacteristic speaker, byte[] value) {
            said(source, speaker, value);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt source,
                                            BluetoothGattCharacteristic speaker) {
            said(source, speaker, copy(speaker.getValue()));
        }
    };

    private static byte[] copy(byte[] value) {
        if (value == null) {
            return new byte[0];
        }
        return value.clone();
    }

    /** La risposta alla richiesta in corso: ce n'è una sola per volta. */
    private void answer(BluetoothGatt source, final Kind kind, final int status,
                        final byte[] value) {
        worker.post(new Step(source) {
            @Override
            void take() {
                if (job != null && job.kind == kind) {
                    Job finished = job;
                    job = null;
                    worker.removeCallbacks(deadline);
                    finished.done(status, value);
                    next();
                }
            }
        });
    }

    /** L'apparecchio ha parlato da sé, di solito per rispondere a un comando. */
    private void said(BluetoothGatt source, final BluetoothGattCharacteristic speaker,
                      final byte[] value) {
        worker.post(new Step(source) {
            @Override
            void take() {
                String target = targetOf(speaker);
                if (target != null && watched.contains(target)) {
                    store(target, value);
                } else if (value.length <= LARGE_MTU) {
                    heard(value, false);
                }
            }
        });
    }

    private void askServices() {
        if (listed) {
            return;
        }
        expect(SETTLE_MS + SERVICES_MS);
        worker.postDelayed(new Step(gatt) {
            @Override
            void take() {
                if (!listed && !gatt.discoverServices()) {
                    drop();
                }
            }
        }, SETTLE_MS);
    }

    private void onServices(int status) {
        if (listed) {
            return;
        }
        if (status != BluetoothGatt.GATT_SUCCESS) {
            drop();
            return;
        }
        listed = true;
        worker.removeCallbacks(deadline);
        Set<UUID> services = new HashSet<UUID>();
        for (BluetoothGattService service : gatt.getServices()) {
            services.add(service.getUuid());
            list(service);
        }
        String refusal = BleRules.refusal(services, lang);
        if (refusal != null) {
            stop(State.CLOSED, refusal);
            return;
        }
        final List<BleRules.Function> usable = BleRules.usable(found);
        if (usable.isEmpty() && BleRules.senses(found).isEmpty()
                && BleRules.nameOf(found) == null) {
            stop(State.CLOSED, lang.pick("Non offre nessuna funzione che accetti comandi da "
                + "un'app.", "It offers no function that accepts commands from an app."));
            return;
        }
        int labels = 0;
        for (BleRules.Function function : usable) {
            BluetoothGattCharacteristic item = find(function.target);
            if (!nameless && labels < MAX_LABELS && item.getDescriptor(LABEL) != null) {
                labels = labels + 1;
                waiting.add(new AskLabel(function, item.getDescriptor(LABEL)));
            }
        }
        waiting.add(new Present(usable));
        watch();
        next();
    }

    /**
     * Legge subito le misure e lo stato delle funzioni che si lasciano leggere, e accende le
     * notizie delle misure: così la pagina mostra com'è l'apparecchio adesso.
     */
    private void watch() {
        for (BleRules.Function function : BleRules.watched(found)) {
            BluetoothGattCharacteristic item = find(function.target);
            watched.add(function.target);
            if (BleRules.senseOf(function) != null && function.can(BleRules.NOTIFY)) {
                waiting.add(new TurnOn(item));
            }
            if (function.can(BleRules.READ)) {
                waiting.add(new Look(item, function.target));
            }
        }
    }

    /** Ricorda un valore letto o detto, e lo dà alla pagina. */
    private void store(final String target, final byte[] value) {
        if (value.length > LARGE_MTU) {
            return;
        }
        show(new Update() {
            @Override
            void apply() {
                values.put(target, value);
            }
        });
    }

    /** Il target di una caratteristica, null se non è fra quelle trovate. */
    private String targetOf(BluetoothGattCharacteristic item) {
        for (int index = 0; index < items.size(); index++) {
            if (items.get(index) == item) {
                return found.get(index).target;
            }
        }
        return null;
    }

    private void list(BluetoothGattService service) {
        List<UUID> seen = new ArrayList<UUID>();
        for (BluetoothGattCharacteristic item : service.getCharacteristics()) {
            if (found.size() == MAX_FUNCTIONS) {
                return;
            }
            int number = 0;
            for (UUID other : seen) {
                if (other.equals(item.getUuid())) {
                    number = number + 1;
                }
            }
            seen.add(item.getUuid());
            items.add(item);
            found.add(new BleRules.Function(service.getUuid(), item.getUuid(), number,
                item.getProperties()));
        }
    }

    /** La caratteristica di una funzione, null se adesso non c'è. */
    private BluetoothGattCharacteristic find(String target) {
        for (int index = 0; index < found.size(); index++) {
            if (found.get(index).target.equals(target)) {
                return items.get(index);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- richieste

    private void next() {
        while (job == null && !waiting.isEmpty()) {
            Job candidate = waiting.poll();
            if (candidate.begin()) {
                job = candidate;
                expect(candidate.limitMs());
            } else {
                candidate.lost(false);
            }
        }
    }

    /** Come l'apparecchio chiama una sua funzione. */
    private class AskLabel extends Job {
        private final BleRules.Function function;
        private final BluetoothGattDescriptor descriptor;

        AskLabel(BleRules.Function function, BluetoothGattDescriptor descriptor) {
            super(Kind.LABEL);
            this.function = function;
            this.descriptor = descriptor;
        }

        @Override
        boolean begin() {
            return gatt.readDescriptor(descriptor);
        }

        @Override
        long limitMs() {
            return LABEL_MS;
        }

        @Override
        void done(int status, byte[] value) {
            if (status == BluetoothGatt.GATT_SUCCESS && value != null) {
                function.label = Facts.text(value, 0, value.length, MAX_LABEL);
            }
        }
    }

    /** Non chiede nulla: finiti i nomi, dice alla pagina che è tutto pronto. */
    private class Present extends Job {
        private final List<BleRules.Function> usable;

        Present(List<BleRules.Function> usable) {
            super(Kind.NOTHING);
            this.usable = usable;
        }

        @Override
        boolean begin() {
            presented = true;
            final List<BleRules.Ready> commands = BleRules.ready(usable, lang);
            final List<BleRules.Function> measures = BleRules.senses(found);
            final BleRules.Function alarm = BleRules.far(found);
            final BleRules.Function naming = BleRules.nameOf(found);
            show(new Update() {
                @Override
                void apply() {
                    functions = usable;
                    senses = measures;
                    far = alarm;
                    rename = naming;
                    ready = commands;
                    open = true;
                    state = State.READY;
                    words = "";
                }
            });
            return false;
        }

        @Override
        void done(int status, byte[] value) {
        }
    }

    /** Accende le risposte di una funzione: se non si può si va avanti senza. */
    private class TurnOn extends Job {
        private final BluetoothGattCharacteristic speaker;

        TurnOn(BluetoothGattCharacteristic speaker) {
            super(Kind.SWITCH);
            this.speaker = speaker;
        }

        @Override
        boolean begin() {
            BluetoothGattDescriptor descriptor = speaker.getDescriptor(REPLY_SWITCH);
            if (!gatt.setCharacteristicNotification(speaker, true) || descriptor == null) {
                return false;
            }
            byte[] on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            if ((speaker.getProperties() & BleRules.NOTIFY) == 0) {
                on = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            }
            return write(descriptor, on);
        }

        @Override
        void done(int status, byte[] value) {
        }
    }

    /** Chiede messaggi più grandi: se l'apparecchio non li accetta si resta con i piccoli. */
    private class Enlarge extends Job {
        Enlarge() {
            super(Kind.SIZE);
        }

        @Override
        boolean begin() {
            return gatt.requestMtu(LARGE_MTU);
        }

        @Override
        void done(int status, byte[] value) {
        }
    }

    private class Read extends Job {
        private final BluetoothGattCharacteristic item;

        Read(BluetoothGattCharacteristic item) {
            super(Kind.READ);
            this.item = item;
        }

        @Override
        boolean begin() {
            return gatt.readCharacteristic(item);
        }

        @Override
        void done(int status, byte[] value) {
            if (status == BluetoothGatt.GATT_SUCCESS && value != null) {
                heard(value, true);
                String target = targetOf(item);
                if (target != null && watched.contains(target)) {
                    store(target, value);
                }
            } else {
                report(Result.REFUSED, BleRules.failure(status, lang));
            }
        }

        @Override
        void lost(boolean left) {
            report(Result.FAILED, "");
        }
    }

    /** Legge in silenzio il valore da mostrare: se non riesce, la pagina non lo mostra. */
    private class Look extends Job {
        private final BluetoothGattCharacteristic item;
        private final String target;

        Look(BluetoothGattCharacteristic item, String target) {
            super(Kind.READ);
            this.item = item;
            this.target = target;
        }

        @Override
        boolean begin() {
            return gatt.readCharacteristic(item);
        }

        @Override
        void done(int status, byte[] value) {
            if (status == BluetoothGatt.GATT_SUCCESS && value != null) {
                store(target, value);
            }
        }
    }

    private class Send extends Job {
        private final BluetoothGattCharacteristic item;
        private final byte[] code;
        private final boolean confirmed;
        private final long tapped = SystemClock.elapsedRealtime();

        Send(BluetoothGattCharacteristic item, byte[] code) {
            super(Kind.WRITE);
            this.item = item;
            this.code = code;
            this.confirmed = (item.getProperties() & BleRules.WRITE) != 0;
        }

        @Override
        boolean begin() {
            // Senza conferma Android taglierebbe ciò che non ci sta, e senza dirlo
            return !isLate(tapped) && (confirmed || code.length <= mtu - MTU_HEAD)
                && write(item, code, confirmed);
        }

        @Override
        void done(int status, byte[] value) {
            String target = targetOf(item);
            if (status == BluetoothGatt.GATT_SUCCESS && target != null
                    && watched.contains(target) && (item.getProperties() & BleRules.READ) != 0) {
                // Dopo un comando si rilegge: il pulsante deve dire com'è adesso
                waiting.add(new Look(item, target));
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                report(Result.REFUSED, BleRules.failure(status, lang));
            } else if (confirmed) {
                report(Result.DONE, "");
            } else {
                report(Result.SENT, "");
            }
        }

        @Override
        void lost(boolean left) {
            if (left) {
                report(Result.UNKNOWN, "");
            } else if (isLate(tapped)) {
                reportLate();
            } else if (code.length > mtu - MTU_HEAD) {
                report(Result.FAILED, lang.pick("Il codice è più lungo di quanto l'apparecchio "
                    + "riceve in una volta.", "The code is longer than the device can receive at "
                    + "once."));
            } else {
                report(Result.FAILED, "");
            }
        }
    }

    @Override
    void send(final String target, final byte[] code) {
        worker.post(new Step(null) {
            @Override
            void take() {
                BluetoothGattCharacteristic item = find(target);
                if (item == null || !isUsable(target) || waiting.size() >= MAX_WAITING) {
                    report(Result.FAILED, "");
                    return;
                }
                hearFrom(item.getService());
                if (code.length > SHORT_BYTES && !mtuAsked) {
                    mtuAsked = true;
                    waiting.add(new Enlarge());
                }
                waiting.add(new Send(item, code));
                next();
            }
        });
    }

    /** Un pulsante salvato può venire da un altro programma dell'apparecchio: si ricontrolla. */
    private boolean isUsable(String target) {
        for (BleRules.Function function : BleRules.writable(found)) {
            if (function.target.equals(target)) {
                return true;
            }
        }
        return false;
    }

    @Override
    void read(final BleRules.Function function) {
        worker.post(new Step(null) {
            @Override
            void take() {
                BluetoothGattCharacteristic item = find(function.target);
                if (item == null || waiting.size() >= MAX_WAITING) {
                    report(Result.FAILED, "");
                    return;
                }
                waiting.add(new Read(item));
                next();
            }
        });
    }

    /** Le risposte arrivano da funzioni vicine a quella comandata: si accendono una volta. */
    private void hearFrom(BluetoothGattService service) {
        if (service == null || !listening.add(service.getUuid())) {
            return;
        }
        int count = 0;
        for (BluetoothGattCharacteristic item : service.getCharacteristics()) {
            if ((item.getProperties() & (BleRules.NOTIFY | BleRules.INDICATE)) != 0
                    && count < MAX_SPEAKERS) {
                count = count + 1;
                waiting.add(new TurnOn(item));
            }
        }
    }

    /** Falso se Android non la può spedire. */
    @SuppressWarnings("deprecation")
    private boolean write(BluetoothGattCharacteristic item, byte[] value, boolean confirmed) {
        int type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        if (confirmed) {
            type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            return gatt.writeCharacteristic(item, value, type) == BluetoothStatusCodes.SUCCESS;
        }
        item.setWriteType(type);
        return item.setValue(value) && gatt.writeCharacteristic(item);
    }

    @SuppressWarnings("deprecation")
    private boolean write(BluetoothGattDescriptor descriptor, byte[] value) {
        if (Build.VERSION.SDK_INT >= 33) {
            return gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS;
        }
        return descriptor.setValue(value) && gatt.writeDescriptor(descriptor);
    }

    // ---------------------------------------------------------------- attese e uscita

    /** Una sola scadenza per volta. */
    private void expect(long limitMs) {
        worker.removeCallbacks(deadline);
        worker.postDelayed(deadline, Math.max(0, limitMs));
    }

    /** Il collegamento è caduto, non è mai nato, o non risponde più. */
    private void drop() {
        if (presented) {
            stop(State.LOST, "");
            return;
        }
        if (attempts >= MAX_ATTEMPTS || SystemClock.elapsedRealtime() + REST_MS >= linkLimit) {
            stop(State.SILENT, "");
            return;
        }
        worker.removeCallbacks(deadline);
        release(gatt);
        gatt = null;
        listed = false;
        job = null;
        waiting.clear();
        found.clear();
        items.clear();
        watched.clear();
        worker.postDelayed(new Step(null) {
            @Override
            void take() {
                connect();
            }
        }, CLOSE_MS + REST_MS);
    }

    /** Fine per un motivo da dire alla pagina. Ciò che aspettava non parte più. */
    private void stop(final State last, final String why) {
        closing = true;
        Job left = job;
        job = null;
        while (!waiting.isEmpty()) {
            waiting.poll().lost(false);
        }
        if (left != null) {
            // Per ultimo, perché resta scritto: questo può essere arrivato
            left.lost(true);
        }
        show(new Update() {
            @Override
            void apply() {
                open = false;
                state = last;
                words = why;
            }
        });
        shut();
    }

    @Override
    void finish() {
        worker.post(new Runnable() {
            @Override
            public void run() {
                if (!closing) {
                    closing = true;
                    shut();
                }
            }
        });
    }

    private void shut() {
        worker.removeCallbacksAndMessages(null);
        release(gatt);
        gatt = null;
        closer.postDelayed(new Runnable() {
            @Override
            public void run() {
                quit();
            }
        }, CLOSE_MS * 2);
    }

    private void release(final BluetoothGatt old) {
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
                    // Non c'è più nulla da chiudere
                }
            }
        }, CLOSE_MS);
    }
}
