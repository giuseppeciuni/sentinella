package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.os.Build;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowBluetoothGatt;
import org.robolectric.shadows.ShadowBluetoothLeScanner;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Tutte le uscite di Ringer con un tracker finto, severo più di uno vero: una scrittura per volta,
 * risposte da un altro thread, in ritardo, doppie o mai. Su Android 8 e su Android 14.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = {RingLab.Wire.class})
public class RingLab {

    static final String ADDRESS = "C1:00:00:00:00:01";
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");
    static final byte[] YES = {2, 3, 0, 3, 0, 0};
    static final byte[] ALREADY = {2, 3, 0, 3, 1, 0};
    static final byte[] NO = {2, 3, 0, 3, (byte) 0xFF, (byte) 0xFF};
    static final byte[] DONE = {3, 3};
    static final byte[] YES_FD44 = {1, 2, 3, 0, 3, 0, 0};
    static final byte[] DONE_FD44 = {1, 3, 3};
    static final int NEVER = -1;

    /** Come si comporta il tracker in un caso. I tempi sono in millisecondi. */
    static class Tag {
        Chime.Function[] offers = {Chime.Function.DULT};
        /** Esito di ogni collegamento; NEVER: non arriva nessuna risposta. Finiti, vale l'ultimo. */
        int[] links = {0};
        /** Cade dopo tanto dal collegamento, per i primi tentativi: {quanti, ms, codice}. */
        int[] earlyDrop = {0, 0, 0};
        int discovery = 0;
        int switched = 0;
        int delivered = 0;
        boolean noDescriptor = false;
        boolean noCharacteristic = false;
        boolean answerFirst = false;
        boolean twice = false;
        boolean obeysStop = true;
        boolean forbidden = false;
        boolean dead = false;
        /** Risposta per ogni comando di partenza ricevuto, null se tace. */
        byte[][] answers = {YES};
        long answerAfter = 100;
        byte[] done = DONE;
        long doneAfter = 12000;
        long dropAfterStart = NEVER;
        int dropStatus = 19;
        Integer refusesService = null;

        final List<Wire> wires = new ArrayList<Wire>();
        final List<String> log = new ArrayList<String>();
        final List<String> faults = new ArrayList<String>();
        int starts = 0;

        void log(String what) {
            log.add(String.format("%5d %s", SystemClock.uptimeMillis() - t0, what));
            if (!Thread.currentThread().getName().equals("sentinella-ring")) {
                faults.add(what + " su " + Thread.currentThread().getName());
            }
        }
    }

    static Tag tag;
    static long t0;

    private static class Event {
        long at;
        Runnable job;
    }

    static final List<Event> EVENTS = new ArrayList<Event>();

    static synchronized void later(long ms, Runnable job) {
        synchronized (EVENTS) {
            Event event = new Event();
            event.at = SystemClock.uptimeMillis() + ms;
            event.job = job;
            EVENTS.add(event);
        }
    }

    /** Il BluetoothGatt finto: registra ogni chiamata e pretende ordine. */
    @Implements(BluetoothGatt.class)
    public static class Wire extends ShadowBluetoothGatt {
        @RealObject BluetoothGatt real;
        BluetoothGattCallback callback;
        boolean up = false;
        boolean busy = false;
        boolean switchAcked = false;
        int disconnects = 0;
        int closes = 0;
        long disconnectAt = 0;
        long closeAt = 0;
        int number;
        final List<BluetoothGattService> offered = new ArrayList<BluetoothGattService>();

        @Override
        public void setGattCallback(BluetoothGattCallback newCallback) {
            callback = newCallback;
            number = tag.wires.size();
            tag.log("connectGatt");
            if (tag.forbidden) {
                throw new SecurityException("BLUETOOTH_CONNECT");
            }
            tag.wires.add(this);
            for (Chime.Function function : tag.offers) {
                BluetoothGattService service = new BluetoothGattService(function.service, 0);
                int properties = BluetoothGattCharacteristic.PROPERTY_WRITE;
                if (function.answers) {
                    properties |= BluetoothGattCharacteristic.PROPERTY_INDICATE;
                }
                BluetoothGattCharacteristic characteristic =
                    new BluetoothGattCharacteristic(function.characteristic, properties, 16);
                if (function.answers && !tag.noDescriptor) {
                    characteristic.addDescriptor(new BluetoothGattDescriptor(CCCD, 16));
                }
                if (!tag.noCharacteristic) {
                    service.addCharacteristic(characteristic);
                }
                offered.add(service);
            }
            final int status = tag.links[Math.min(number, tag.links.length - 1)];
            if (status == NEVER) {
                return;
            }
            later(200, new Runnable() {
                @Override
                public void run() {
                    if (status != 0) {
                        link(status, 0);
                        return;
                    }
                    if (disconnects > 0) {
                        return;
                    }
                    up = true;
                    link(0, 2);
                    if (number < tag.earlyDrop[0]) {
                        drop(tag.earlyDrop[1], tag.earlyDrop[2]);
                    }
                }
            });
        }

        void link(final int status, final int state) {
            binder(new Runnable() {
                @Override
                public void run() {
                    callback.onConnectionStateChange(real, status, state);
                }
            });
        }

        void drop(long ms, final int status) {
            later(ms, new Runnable() {
                @Override
                public void run() {
                    if (up) {
                        up = false;
                        busy = false;
                        link(status, 0);
                    }
                }
            });
        }

        private void check(String what) {
            if (tag.dead) {
                throw new IllegalStateException("Bluetooth spento");
            }
            if (closes > 0) {
                tag.faults.add(what + " dopo close");
            }
        }

        @Implementation
        @Override
        protected boolean discoverServices() {
            tag.log("discoverServices");
            check("discover");
            if (tag.discovery != NEVER) {
                later(800, new Runnable() {
                    @Override
                    public void run() {
                        if (up) {
                            binder(new Runnable() {
                                @Override
                                public void run() {
                                    callback.onServicesDiscovered(real, tag.discovery);
                                }
                            });
                        }
                    }
                });
            }
            return up;
        }

        @Implementation
        @Override
        protected List<BluetoothGattService> getServices() {
            return offered;
        }

        @Implementation
        @Override
        protected BluetoothGattService getService(UUID uuid) {
            for (BluetoothGattService service : offered) {
                if (service.getUuid().equals(uuid)) {
                    return service;
                }
            }
            return null;
        }

        @Implementation
        @Override
        protected boolean setCharacteristicNotification(BluetoothGattCharacteristic c, boolean on) {
            tag.log("setCharacteristicNotification " + on);
            return true;
        }

        @Implementation
        @Override
        protected boolean writeDescriptor(BluetoothGattDescriptor descriptor) {
            if (Build.VERSION.SDK_INT >= 33) {
                tag.faults.add("scrittura vecchia su Android nuovo");
            }
            return turnOn(descriptor, descriptor.getValue());
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeDescriptor(BluetoothGattDescriptor descriptor, byte[] value) {
            return code(turnOn(descriptor, value));
        }

        private int code(boolean sent) {
            if (sent) {
                return 0;
            }
            return 201;
        }

        private boolean turnOn(final BluetoothGattDescriptor descriptor, byte[] value) {
            tag.log("writeDescriptor " + hex(value));
            check("descrittore");
            if (busy) {
                tag.faults.add("descrittore mentre una scrittura è in volo");
                return false;
            }
            if (value.length != 2 || value[0] != 2) {
                tag.faults.add("indicazioni non accese: " + hex(value));
            }
            busy = true;
            if (tag.switched != NEVER) {
                later(60, new Runnable() {
                    @Override
                    public void run() {
                        if (up) {
                            busy = false;
                            switchAcked = true;
                            binder(new Runnable() {
                                @Override
                                public void run() {
                                    callback.onDescriptorWrite(real, descriptor, tag.switched);
                                }
                            });
                        }
                    }
                });
            }
            return true;
        }

        @Implementation
        @Override
        protected boolean writeCharacteristic(BluetoothGattCharacteristic characteristic) {
            if (Build.VERSION.SDK_INT >= 33) {
                tag.faults.add("scrittura vecchia su Android nuovo");
            }
            if (characteristic.getWriteType() != 2) {
                tag.faults.add("scrittura senza conferma");
            }
            return send(characteristic, characteristic.getValue().clone());
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeCharacteristic(BluetoothGattCharacteristic characteristic, byte[] value,
                                          int type) {
            if (type != 2) {
                tag.faults.add("scrittura senza conferma");
            }
            return code(send(characteristic, value.clone()));
        }

        private boolean send(final BluetoothGattCharacteristic characteristic, final byte[] value) {
            final Chime.Function function = functionOf(characteristic);
            final boolean stop = function.stop != null && Arrays.equals(value, function.stop);
            tag.log("write " + function + " " + hex(value) + (busy ? " (rifiutata: occupato)" : ""));
            check("write");
            if (busy) {
                if (!stop) {
                    tag.faults.add("comando mentre una scrittura è in volo");
                }
                return false;
            }
            if (!stop) {
                tag.starts++;
                if (!Arrays.equals(value, function.start)) {
                    tag.faults.add("comando sconosciuto " + hex(value));
                }
                if (function.answers && !tag.noDescriptor && !switchAcked) {
                    tag.faults.add("comando prima della conferma delle risposte");
                }
                switchAcked = false;
            }
            busy = true;
            byte[] reply = null;
            if (!stop && tag.starts <= tag.answers.length) {
                reply = tag.answers[tag.starts - 1];
            }
            final byte[] answer = reply;
            Runnable ack = new Runnable() {
                @Override
                public void run() {
                    if (!up) {
                        return;
                    }
                    busy = false;
                    final boolean rejected = tag.refusesService != null
                        && function.ordinal() == tag.refusesService;
                    binder(new Runnable() {
                        @Override
                        public void run() {
                            int status = tag.delivered;
                            if (rejected) {
                                status = 3;
                            }
                            callback.onCharacteristicWrite(real, characteristic, status);
                        }
                    });
                }
            };
            if (tag.delivered != NEVER) {
                long after = 60;
                if (tag.answerFirst) {
                    after = tag.answerAfter + 100;
                }
                later(after, ack);
            }
            if (stop) {
                if (tag.obeysStop) {
                    say(characteristic, new byte[] {2, 3, 1, 3, 0, 0}, 80);
                    say(characteristic, tag.done, 160);
                }
            } else {
                if (answer != null) {
                    say(characteristic, answer, 60 + tag.answerAfter);
                    if (tag.doneAfter != NEVER && answer[answer.length - 1] == 0) {
                        say(characteristic, tag.done, 60 + tag.answerAfter + tag.doneAfter);
                    }
                }
                if (tag.dropAfterStart != NEVER) {
                    drop(tag.dropAfterStart, tag.dropStatus);
                }
            }
            return true;
        }

        void say(final BluetoothGattCharacteristic characteristic, final byte[] value, long ms) {
            later(ms, new Runnable() {
                @Override
                public void run() {
                    if (up) {
                        binder(new Runnable() {
                            @Override
                            public void run() {
                                if (Build.VERSION.SDK_INT >= 33) {
                                    callback.onCharacteristicChanged(real, characteristic, value);
                                } else {
                                    characteristic.setValue(value);
                                    callback.onCharacteristicChanged(real, characteristic);
                                }
                            }
                        });
                    }
                }
            });
        }

        @Implementation
        @Override
        protected void disconnect() {
            tag.log("disconnect #" + number);
            disconnects++;
            disconnectAt = SystemClock.uptimeMillis();
            check("disconnect");
            // Come Android: la conferma arriva dopo, quando non interessa più a nessuno
            if (up) {
                up = false;
                later(30, new Runnable() {
                    @Override
                    public void run() {
                        link(0, 0);
                    }
                });
            }
        }

        @Implementation
        @Override
        protected void close() {
            tag.log("close #" + number);
            closes++;
            closeAt = SystemClock.uptimeMillis();
            if (tag.dead) {
                throw new IllegalStateException("Bluetooth spento");
            }
        }
    }

    static Chime.Function functionOf(BluetoothGattCharacteristic characteristic) {
        for (Chime.Function function : Chime.Function.values()) {
            if (function.characteristic.equals(characteristic.getUuid())) {
                return function;
            }
        }
        throw new AssertionError("caratteristica sconosciuta");
    }

    static String hex(byte[] value) {
        StringBuilder text = new StringBuilder();
        for (byte item : value) {
            text.append(String.format("%02X ", item));
        }
        return text.toString().trim();
    }

    /** Consegna da un altro thread, e se richiesto due volte. */
    static void binder(Runnable job) {
        int times = 1;
        if (tag.twice) {
            times = 2;
        }
        for (int time = 0; time < times; time++) {
            final Throwable[] error = {null};
            Thread thread = new Thread(job, "binder");
            thread.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    error[0] = e;
                }
            });
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            if (error[0] != null) {
                tag.faults.add("eccezione nella risposta: " + error[0]);
            }
        }
    }

    // ---------------------------------------------------------------- motore del tempo

    private BluetoothAdapter adapter;
    private Ringer ringer;
    private HandlerThread thread;
    private final List<String> told = new ArrayList<String>();
    private String lastTrace = "";
    private boolean heard = true;
    private boolean others = true;

    @Before
    public void prepare() throws Exception {
        Aiuti.prepara();
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions("android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT");
        adapter = BluetoothAdapter.getDefaultAdapter();
        fresh();
    }

    @After
    public void clean() {
        EVENTS.clear();
    }

    private void fresh() throws Exception {
        tag = new Tag();
        EVENTS.clear();
        told.clear();
        heard = true;
        others = true;
        Fake.set(Ringer.class, "lastHeard", null, null);
        shadowOf(adapter).setEnabled(true);
        t0 = SystemClock.uptimeMillis();
    }

    private Ringer make(String type, RadioRules.OwnerState state) throws Exception {
        java.lang.reflect.Constructor<RadioRules.Tracker> maker =
            RadioRules.Tracker.class.getDeclaredConstructor(String.class,
                RadioRules.OwnerState.class);
        final Ringer[] self = {null};
        self[0] = new Ringer(RuntimeEnvironment.getApplication(), ADDRESS,
            maker.newInstance(type, state), new Ringer.Watcher() {
                @Override
                public void onStage(Ringer.Stage stage, boolean stoppable, String trace) {
                    if (Looper.myLooper() != Looper.getMainLooper()) {
                        tag.faults.add("avviso fuori dal thread grafico");
                    }
                    String mark = "";
                    if (stoppable && (stage == Ringer.Stage.RINGING || stage == Ringer.Stage.SENT)) {
                        mark = "+Ferma";
                    }
                    told.add(stage + mark);
                    lastTrace = trace;
                }
            });
        return self[0];
    }

    private void begin(String type) throws Exception {
        ringer = make(type, RadioRules.OwnerState.SEPARATED);
        ringer.start();
        thread = (HandlerThread) Fake.get(Ringer.class, "thread", ringer);
    }

    private ShadowBluetoothLeScanner scanner() {
        return shadowOf(adapter.getBluetoothLeScanner());
    }

    private void advertise() {
        if (!adapter.isEnabled()) {
            return;
        }
        for (ScanCallback callback : new ArrayList<ScanCallback>(scanner().getScanCallbacks())) {
            if (others) {
                callback.onScanResult(1, result("AA:BB:CC:00:00:09"));
            }
            if (heard) {
                callback.onScanResult(1, result(ADDRESS));
                callback.onScanResult(1, result(ADDRESS));
            }
        }
    }

    private ScanResult result(String address) {
        BluetoothDevice device = adapter.getRemoteDevice(address);
        return new ScanResult(device, null, -60, SystemClock.elapsedRealtimeNanos());
    }

    private void settle(HandlerThread worker) {
        for (int round = 0; round < 3; round++) {
            if (worker.isAlive()) {
                try {
                    shadowOf(worker.getLooper()).idle();
                } catch (RuntimeException quitting) {
                    // Il thread sta finendo
                }
            }
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /** Quando c'è qualcosa da fare nella coda di un thread; mai, se non c'è nulla. */
    private static long next(Looper looper) {
        long when = shadowOf(looper).getNextScheduledTaskTime().toMillis();
        if (when == 0) {
            return Long.MAX_VALUE;
        }
        return when;
    }

    private long nextAdvert = 0;

    /** Porta avanti l'orologio finto saltando da un fatto al successivo. */
    private void run(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        settle(thread);
        while (true) {
            long now = SystemClock.uptimeMillis();
            if (nextAdvert <= now) {
                nextAdvert = now + 1000;
            }
            long next = Math.min(nextAdvert, next(Looper.getMainLooper()));
            if (thread.isAlive()) {
                try {
                    next = Math.min(next, next(thread.getLooper()));
                } catch (RuntimeException quitting) {
                    // Il thread sta finendo
                }
            }
            synchronized (EVENTS) {
                for (Event event : EVENTS) {
                    next = Math.min(next, event.at);
                }
            }
            if (next > end) {
                break;
            }
            if (next > now) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(next - now));
            }
            if (nextAdvert <= SystemClock.uptimeMillis()) {
                advertise();
            }
            List<Event> due = new ArrayList<Event>();
            synchronized (EVENTS) {
                for (Event event : new ArrayList<Event>(EVENTS)) {
                    if (event.at <= SystemClock.uptimeMillis()) {
                        due.add(event);
                        EVENTS.remove(event);
                    }
                }
            }
            for (Event event : due) {
                event.job.run();
                settle(thread);
            }
            settle(thread);
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(Math.max(0,
            end - SystemClock.uptimeMillis())));
        settle(thread);
    }

    /** Ciò che deve valere sempre, comunque sia finita. */
    private void finish(String name, String expected) throws Exception {
        thread.join(2000);
        shadowOf(Looper.getMainLooper()).idle();
        System.out.println(String.format("[%d] %-46s %s", Build.VERSION.SDK_INT, name, told));
        for (Wire wire : tag.wires) {
            assertEquals(name + ": un disconnect per collegamento " + tag.log, 1, wire.disconnects);
            assertEquals(name + ": un close per collegamento " + tag.log, 1, wire.closes);
            assertTrue(name + ": close dopo disconnect", wire.closeAt - wire.disconnectAt >= 500);
        }
        assertEquals(name + " " + tag.log, "[]", tag.faults.toString());
        assertEquals(name + " " + tag.log, expected, String.join(" ", told));
        assertFalse(name + ": il thread è finito", thread.isAlive());
        assertFalse(name + ": non è più occupato", Ringer.isBusy());
        PowerManager.WakeLock lock = (PowerManager.WakeLock) Fake.get(Ringer.class, "lock", ringer);
        assertFalse(name + ": il telefono può dormire", lock.isHeld());
        if (adapter.isEnabled()) {
            assertEquals(name + ": nessuna ricerca accesa", 0, scanner().getScanCallbacks().size());
        }
    }

    /** Un caso: parte, passa il tempo, si controlla. */
    private void scenario(String name, String type, long ms, String expected) throws Exception {
        begin(type);
        run(ms);
        finish(name, expected);
    }

    private void printLog(String name) {
        System.out.println("--- " + name);
        for (String line : tag.log) {
            System.out.println("    " + line);
        }
        System.out.println("    traccia: " + lastTrace.replace("\n", " | "));
    }

    private static final String DULT = "Tracker della rete Apple";
    private static final String START = "SEARCHING CONNECTING ";

    // ---------------------------------------------------------------- casi

    @Test
    public void suona() throws Exception {
        scenario("DULT: sì, poi ha finito", DULT, 25000, START + "RINGING+Ferma FINISHED");
        assertEquals(1, tag.starts);
        printLog("DULT");
        fresh();
        tag.answers = new byte[][] {ALREADY};
        tag.doneAfter = 4000;
        // Invalid_state: non finisce per 0, quindi la fine la mando a parte
        begin(DULT);
        run(5000);
        tag.wires.get(0).say(tag.wires.get(0).offered.get(0).getCharacteristics().get(0), DONE, 10);
        run(3000);
        finish("DULT: suonava già", START + "RINGING+Ferma FINISHED");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.FIND_MY};
        tag.answers = new byte[][] {YES_FD44};
        tag.done = DONE_FD44;
        scenario("FD44: sì con il byte davanti", "AirPods", 25000, START + "RINGING+Ferma FINISHED");
        printLog("FD44");
        fresh();
        tag.answerFirst = true;
        scenario("La risposta arriva prima della conferma", DULT, 25000,
            START + "RINGING+Ferma FINISHED");
        fresh();
        tag.twice = true;
        scenario("Ogni risposta arriva due volte", DULT, 25000, START + "RINGING+Ferma FINISHED");
        assertEquals(1, tag.starts);
        assertEquals(1, tag.wires.size());
        fresh();
        tag.doneAfter = NEVER;
        scenario("Non dice di aver finito", DULT, 45000, START + "RINGING+Ferma FINISHED");
        fresh();
        tag.noDescriptor = true;
        scenario("Senza interruttore delle risposte", DULT, 25000, START + "RINGING+Ferma FINISHED");
    }

    @Test
    public void airTag() throws Exception {
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG};
        tag.dropAfterStart = 8000;
        // Un AirTag non risponde: anche se lo facesse, senza risposte accese non va creduto
        scenario("AirTag: comando, poi chiude lui", "AirTag", 15000, START + "SENT UNCONFIRMED");
        assertEquals(1, tag.starts);
        assertFalse(tag.log.toString().contains("writeDescriptor"));
        printLog("AirTag");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG};
        tag.earlyDrop = new int[] {2, 300, 19};
        tag.dropAfterStart = 8000;
        scenario("AirTag: cade due volte prima del comando", "AirTag", 18000,
            START + "SENT UNCONFIRMED");
        assertEquals(3, tag.wires.size());
        assertEquals(1, tag.starts);
        printLog("AirTag che cade due volte");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG};
        tag.earlyDrop = new int[] {9, 300, 19};
        scenario("AirTag: cade sempre prima del comando", "AirTag", 18000, START + "SILENT");
        assertEquals(3, tag.wires.size());
        assertEquals(0, tag.starts);
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG, Chime.Function.DULT};
        tag.refusesService = Chime.Function.AIRTAG.ordinal();
        tag.answers = new byte[][] {null, YES};
        scenario("AirTag: rifiuta la scrittura, c'è il DULT", "AirTag", 25000,
            START + "RINGING+Ferma FINISHED");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG};
        tag.refusesService = Chime.Function.AIRTAG.ordinal();
        scenario("AirTag: rifiuta la scrittura", "AirTag", 10000, START + "REFUSED");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.AIRTAG};
        tag.answers = new byte[][] {null};
        scenario("AirTag: non chiude mai", "AirTag", 45000, START + "SENT UNCONFIRMED");
    }

    @Test
    public void nonSuona() throws Exception {
        tag.answers = new byte[][] {NO};
        tag.offers = new Chime.Function[] {Chime.Function.DULT, Chime.Function.FIND_MY};
        scenario("Rifiuta: non insisto", DULT, 10000, START + "REFUSED");
        assertEquals(1, tag.starts);
        fresh();
        tag.answers = new byte[][] {null};
        scenario("Consegnato, nessuna risposta", DULT, 50000, START + "SENT+Ferma UNCONFIRMED");
        fresh();
        tag.offers = new Chime.Function[] {Chime.Function.DULT, Chime.Function.FIND_MY};
        tag.answers = new byte[][] {null, YES_FD44};
        tag.done = DONE_FD44;
        scenario("Il DULT tace, risponde FD44", DULT, 30000, START + "RINGING+Ferma FINISHED");
        assertEquals(2, tag.starts);
        printLog("DULT muto, poi FD44");
        fresh();
        tag.offers = new Chime.Function[] {};
        scenario("Nessuna funzione aperta", DULT, 10000, START + "CLOSED");
        fresh();
        tag.noCharacteristic = true;
        scenario("Servizio senza caratteristica", DULT, 10000, START + "CLOSED");
        fresh();
        tag.answers = new byte[][] {{2, 3, 0, 3}};
        scenario("Risposta troncata: non è un sì", DULT, 50000, START + "SENT+Ferma UNCONFIRMED");
        fresh();
        tag.switched = 3;
        tag.answers = new byte[][] {null};
        scenario("Le risposte non si accendono", DULT, 50000, START + "SENT+Ferma UNCONFIRMED");
    }

    @Test
    public void nonSiCollega() throws Exception {
        heard = false;
        scenario("Non si sente, altri sì", DULT, 16500, "SEARCHING NOT_FOUND");
        assertEquals(0, tag.wires.size());
        fresh();
        heard = false;
        others = false;
        scenario("Non si sente nessuno: è il telefono", DULT, 16500, "SEARCHING BUSY");
        fresh();
        tag.links = new int[] {133};
        scenario("133 tre volte", DULT, 10000, START + "SILENT");
        assertEquals(3, tag.wires.size());
        printLog("133 tre volte");
        fresh();
        tag.links = new int[] {133, 147, 0};
        scenario("133, 147, poi riesce", DULT, 25000, START + "RINGING+Ferma FINISHED");
        assertEquals(3, tag.wires.size());
        fresh();
        tag.links = new int[] {NEVER};
        scenario("Nessuna risposta al collegamento", DULT, 33000, START + "SILENT");
        assertEquals(1, tag.wires.size());
        fresh();
        tag.discovery = NEVER;
        scenario("I servizi non arrivano", DULT, 14000, START + "SILENT");
        fresh();
        tag.discovery = 129;
        scenario("I servizi danno errore", DULT, 14000, START + "SILENT");
        assertEquals(3, tag.wires.size());
        fresh();
        tag.switched = NEVER;
        scenario("L'interruttore non conferma", DULT, 14000, START + "SILENT");
        assertEquals(0, tag.starts);
        fresh();
        tag.switched = 133;
        scenario("L'interruttore salta con il collegamento", DULT, 14000, START + "SILENT");
        assertEquals(0, tag.starts);
        fresh();
        tag.delivered = NEVER;
        tag.answers = new byte[][] {null};
        scenario("Il comando non conferma", DULT, 14000, START + "UNCONFIRMED");
        assertEquals(1, tag.starts);
        fresh();
        tag.delivered = 133;
        tag.answers = new byte[][] {null};
        scenario("Il collegamento salta col comando", DULT, 14000, START + "UNCONFIRMED");
        assertEquals("dopo il comando non si ritenta", 1, tag.wires.size());
        fresh();
        tag.dropAfterStart = 5000;
        tag.dropStatus = 8;
        scenario("Cade mentre suona", DULT, 14000, START + "RINGING+Ferma CUT");
        fresh();
        tag.forbidden = true;
        scenario("Permesso tolto al momento di collegarsi", DULT, 5000, START + "UNAVAILABLE");
    }

    @Test
    public void chiLascia() throws Exception {
        begin(DULT);
        run(5000);
        ringer.stop();
        run(2500);
        finish("«Ferma» mentre suona", START + "RINGING+Ferma STOPPING STOPPED");
        assertTrue(tag.log.toString().contains("write DULT 01 03"));
        printLog("Ferma");
        fresh();
        tag.obeysStop = false;
        begin(DULT);
        run(5000);
        ringer.stop();
        run(4000);
        finish("«Ferma» ignorato dal tracker", START + "RINGING+Ferma STOPPING STOPPED");
        // «Ferma» col comando ancora in volo: parte appena arriva la conferma
        fresh();
        tag.answerFirst = true;
        begin(DULT);
        while (tag.starts == 0) {
            run(20);
        }
        ringer.stop();
        run(4000);
        finish("«Ferma» col comando in volo", START + "STOPPING STOPPED");
        assertTrue(tag.log.toString(), tag.log.toString().contains("(rifiutata: occupato)"));
        // Lascio la pagina in ogni momento: ogni 60 ms, dalla ricerca al suono
        for (int moment = 0; moment < 4000; moment = moment + 60) {
            fresh();
            tag.links = new int[] {133, 0};
            begin(DULT);
            run(moment);
            ringer.leave();
            int before = told.size();
            run(3500);
            assertEquals("nessun avviso dopo aver lasciato", before, told.size());
            List<String> so = new ArrayList<String>(told);
            finish("lascio a " + moment + " ms", String.join(" ", so));
        }
        // Appena chiesto il collegamento, su Android vecchio, close() va rimandato
        fresh();
        tag.links = new int[] {NEVER};
        begin(DULT);
        while (tag.wires.isEmpty()) {
            run(20);
        }
        ringer.leave();
        run(1500);
        finish("Lascio appena chiesto il collegamento", "SEARCHING CONNECTING");
    }

    @Test
    public void bluetoothSpento() throws Exception {
        begin(DULT);
        run(5000);
        shadowOf(adapter).setEnabled(false);
        tag.dead = true;
        run(3000);
        finish("Bluetooth spento mentre suona", START + "RINGING+Ferma CUT");
        fresh();
        heard = false;
        begin(DULT);
        run(2000);
        shadowOf(adapter).setEnabled(false);
        run(3000);
        finish("Bluetooth spento mentre cerco", "SEARCHING UNAVAILABLE");
        fresh();
        shadowOf(adapter).setEnabled(false);
        scenario("Bluetooth già spento", DULT, 2000, "SEARCHING UNAVAILABLE");
        fresh();
        heard = false;
        begin(DULT);
        run(1000);
        for (ScanCallback callback : new ArrayList<ScanCallback>(scanner().getScanCallbacks())) {
            callback.onScanFailed(2);
        }
        run(1500);
        finish("Ricerca rifiutata da Android", "SEARCHING BUSY");
        fresh();
        if (Build.VERSION.SDK_INT >= 31) {
            shadowOf((Application) RuntimeEnvironment.getApplication())
                .denyPermissions("android.permission.BLUETOOTH_CONNECT");
            scenario("Permesso mancante da Android 12", DULT, 2000, "SEARCHING UNAVAILABLE");
            assertEquals(0, tag.wires.size());
        }
    }

    @Test
    public void dueInsieme() throws Exception {
        tag.answers = new byte[][] {YES, YES};
        begin(DULT);
        run(5000);
        Ringer first = ringer;
        HandlerThread firstThread = thread;
        begin(DULT);
        run(1000);
        settle(firstThread);
        run(20000);
        firstThread.join(2000);
        assertFalse("il primo ha finito", firstThread.isAlive());
        finish("Un secondo suono ferma il primo",
            START + "RINGING+Ferma SEARCHING CONNECTING RINGING+Ferma FINISHED");
        assertEquals(2, tag.wires.size());
        // Riprovare subito non consuma un'altra ricerca
        tag = new Tag();
        told.clear();
        heard = false;
        others = false;
        begin(DULT);
        run(25000);
        finish("Riprovo subito: nessuna ricerca nuova", START + "RINGING+Ferma FINISHED");
        assertTrue(first != ringer);
        // Dopo un minuto invece si cerca di nuovo
        ShadowSystemClock.advanceBy(Duration.ofSeconds(61));
        tag = new Tag();
        told.clear();
        heard = false;
        scenario("Dopo un minuto si cerca di nuovo", DULT, 16500, "SEARCHING BUSY");
    }

    /** Un apparecchio ostile che parla senza fermarsi non allunga nulla e non fa cadere l'app. */
    @Test
    public void ostile() throws Exception {
        tag.answers = new byte[][] {YES};
        tag.doneAfter = NEVER;
        begin(DULT);
        run(4000);
        java.util.Random random = new java.util.Random(7);
        BluetoothGattCharacteristic mouth = tag.wires.get(0).offered.get(0).getCharacteristics()
            .get(0);
        for (int round = 0; round < 400; round++) {
            byte[] noise = new byte[random.nextInt(40)];
            random.nextBytes(noise);
            if (noise.length > 1 && noise[0] == 3 && noise[1] == 3) {
                noise[0] = 9;
            }
            tag.wires.get(0).say(mouth, round % 5 == 0 ? YES : noise, round * 70);
        }
        run(40000);
        finish("Parla senza fermarsi", START + "RINGING+Ferma FINISHED");
        assertTrue("traccia limitata: " + lastTrace.length(), lastTrace.length() <= 3000);
        assertNull(null);
    }
}
