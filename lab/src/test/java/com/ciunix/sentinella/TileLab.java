package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.le.ScanResult;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowBluetoothGatt;
import org.robolectric.shadows.ShadowSystemClock;

/**
 * Il Tile della persona: con la sua chiave suona una volta per tocco e si ferma, e solo allora è
 * segnato suo; con una chiave sbagliata non suona, lo dice, e resta da guardare; senza chiave non
 * si prova nemmeno; se tace non si dice che ha ricevuto un comando. Il Tile finto rifà ogni firma
 * per conto suo, conta i messaggi e vuole le risposte accese prima. Immagini tile*.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi", shadows = {TileLab.Wire.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TileLab {

    private static final String TILE = "D1:76:AA:BB:CC:DD";
    private static final byte[] KEY = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};
    private static final String GOOD = "AAECAwQFBgcICQoLDA0ODw==";
    private static final String BAD = "/////////////////////w==";

    static final List<String> DONE = Collections.synchronizedList(new ArrayList<String>());
    static final List<String> FAULTS = Collections.synchronizedList(new ArrayList<String>());
    /** Riceve e tace. */
    static volatile boolean mute = false;
    /** Cade appena finiti i saluti, una volta. */
    static volatile boolean drops = false;

    static byte[] sign(byte[] key, byte[]... parts) {
        try {
            byte[] data = new byte[0];
            for (byte[] part : parts) {
                int from = data.length;
                data = Arrays.copyOf(data, from + part.length);
                System.arraycopy(part, 0, data, from, part.length);
            }
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(Arrays.copyOf(data, 32));
        } catch (Exception error) {
            throw new AssertionError(error);
        }
    }

    /** Il Tile. */
    @Implements(BluetoothGatt.class)
    public static class Wire extends ShadowBluetoothGatt {
        @RealObject BluetoothGatt real;
        private BluetoothGattCallback callback;
        private final BluetoothGattService feed = new BluetoothGattService(TileTalk.SERVICE, 0);
        private final BluetoothGattCharacteristic mouth =
            new BluetoothGattCharacteristic(TileTalk.ANSWER, 0x10, 0);
        private boolean listening = false;
        private byte[] session;
        private long count = 0;
        private final byte[] mine = {7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7};

        @Override
        public void setGattCallback(BluetoothGattCallback newCallback) {
            callback = newCallback;
            mouth.addDescriptor(new BluetoothGattDescriptor(
                UUID.fromString("00002902-0000-1000-8000-00805F9B34FB"), 16));
            feed.addCharacteristic(mouth);
            feed.addCharacteristic(new BluetoothGattCharacteristic(TileTalk.COMMAND, 0x04, 16));
            binder(() -> callback.onConnectionStateChange(real, 0, 2));
        }

        @Implementation
        @Override
        protected boolean discoverServices() {
            binder(() -> callback.onServicesDiscovered(real, 0));
            return true;
        }

        @Implementation
        @Override
        protected List<BluetoothGattService> getServices() {
            return Collections.singletonList(feed);
        }

        @Implementation
        @Override
        protected BluetoothGattService getService(UUID id) {
            if (id.equals(TileTalk.SERVICE)) {
                return feed;
            }
            return null;
        }

        @Implementation
        @Override
        protected boolean setCharacteristicNotification(BluetoothGattCharacteristic c, boolean on) {
            return true;
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeDescriptor(BluetoothGattDescriptor descriptor, byte[] value) {
            listening = value[0] == 1;
            binder(() -> callback.onDescriptorWrite(real, descriptor, 0));
            return 0;
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeCharacteristic(BluetoothGattCharacteristic item, byte[] value, int type) {
            if (type != 1 || !item.getUuid().equals(TileTalk.COMMAND) || !listening) {
                FAULTS.add("scrittura sbagliata: tipo " + type + ", risposte accese " + listening);
            }
            List<byte[]> answers = new ArrayList<byte[]>();
            if (!mute) {
                answers = answer(value);
            }
            boolean falls = drops && value[0] == 0 && value[5] == 0x10;
            drops = drops && !falls;
            List<byte[]> said = answers;
            binder(() -> {
                callback.onCharacteristicWrite(real, item, 0);
                for (byte[] each : said) {
                    callback.onCharacteristicChanged(real, mouth, each);
                }
                if (falls) {
                    callback.onConnectionStateChange(real, 19, 0);
                }
            });
            return 0;
        }

        private List<byte[]> answer(byte[] frame) {
            List<byte[]> out = new ArrayList<byte[]>();
            if (frame[0] == 0) {
                byte[] token = Arrays.copyOfRange(frame, 1, 5);
                byte[] random = Arrays.copyOfRange(frame, 6, frame.length);
                if (frame[5] == 0x14) {
                    out.add(join(new byte[] {0}, token, new byte[] {0x15}, new byte[14]));
                } else if (frame[5] == 0x10) {
                    session = Arrays.copyOf(sign(KEY, random, mine, new byte[] {3}, token), 16);
                    out.add(join(new byte[] {0}, token, new byte[] {0x12, 3}, mine));
                }
                return out;
            }
            byte[] message = Arrays.copyOfRange(frame, 1, frame.length - 4);
            count = count + 1;
            byte[] expected = Arrays.copyOf(sign(session, new byte[] {(byte) count, 0, 0, 0, 0, 0,
                0, 0}, new byte[] {1, (byte) message.length}, message), 4);
            if (!Arrays.equals(expected, Arrays.copyOfRange(frame, frame.length - 4,
                    frame.length))) {
                out.add(new byte[] {3, 0x13, 1, 0, 0, 0, 0});
                return out;
            }
            if (message[0] == 0x12) {
                out.add(new byte[] {3, 1, 14, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0});
            } else if (message[0] == 5 && message[1] == 2) {
                DONE.add("suona");
                out.add(new byte[] {3, 7, 2, 0, 0, 0, 0});
            } else if (message[0] == 5 && message[1] == 3) {
                DONE.add("smette");
                out.add(new byte[] {3, 7, 3, 0, 0, 0, 0});
            }
            return out;
        }

        private static byte[] join(byte[]... parts) {
            byte[] all = new byte[0];
            for (byte[] part : parts) {
                int from = all.length;
                all = Arrays.copyOf(all, from + part.length);
                System.arraycopy(part, 0, all, from, part.length);
            }
            return all;
        }

        private static void binder(Runnable job) {
            new Thread(job, "binder").start();
        }
    }

    private MainActivity a;

    @Before
    public void apri() throws Exception {
        DONE.clear();
        FAULTS.clear();
        mute = false;
        drops = false;
        Aiuti.prepara();
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions("android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT");
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.TRACKERS);
        Aiuti.senti(a, Fake.networks(), Collections.singletonList(
            Fake.ble(TILE, "Tile", -60, null, 0xFEED, 0)));
        a.openDetail("ble:" + TILE);
    }

    private View root() {
        return a.getWindow().getDecorView();
    }

    private void tocca(String text) {
        View view = Aiuti.testo(root(), text);
        assertNotNull("c'è «" + text + "»", view);
        Aiuti.tocca(view);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void scriviChiave(String pulsante, String chiave) {
        tocca(pulsante);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        Aiuti.campo(dialog.getWindow().getDecorView()).setText(chiave);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private boolean segnatoSuo() {
        return Inspector.trustedKeys(a).contains("ble:" + TILE);
    }

    /** Il Tile si è appena sentito: il telefono non deve cercarlo. */
    private void sentito() throws Exception {
        Fake.set(Ringer.class, "lastHeard", null, new ScanResult(
            BluetoothAdapter.getDefaultAdapter().getRemoteDevice(TILE), null, -60,
            SystemClock.elapsedRealtimeNanos()));
    }

    private void passa(long ms) throws Exception {
        for (long step = 0; step < ms; step = step + 100) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(100));
            Thread.sleep(3);
            Ringer ringer = (Ringer) Fake.get(Ringer.class, "current", null);
            if (ringer != null) {
                Handler worker = (Handler) Fake.get(Ringer.class, "worker", ringer);
                if (worker.getLooper().getThread().isAlive()) {
                    try {
                        shadowOf(worker.getLooper()).idle();
                    } catch (RuntimeException quitting) {
                        // Il thread sta finendo
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test
    public void conLaSuaChiaveSuonaESiFerma() throws Exception {
        assertNull("senza chiave non si prova", Aiuti.testo(root(), "Fallo suonare"));
        Shot.take(a, "tile1-senza-chiave", true);
        scriviChiave("È mio: ho la sua chiave", "una frase qualunque");
        assertNull("ciò che non è una chiave non si salva",
            Aiuti.testo(root(), "Fallo suonare"));
        scriviChiave("È mio: ho la sua chiave", GOOD);
        Shot.take(a, "tile2-con-chiave", true);
        assertFalse("scrivere una chiave non prova nulla", segnatoSuo());
        sentito();
        tocca("Fallo suonare");
        passa(2500);
        assertNotNull("lo conferma il Tile", Aiuti.testo(root(), "Sta suonando"));
        assertTrue("obbedisce: è suo", segnatoSuo());
        assertEquals("[suona]", DONE.toString());
        Shot.take(a, "tile3-suona", true);
        tocca("Ferma");
        passa(1500);
        assertNotNull(Aiuti.testo(root(), "Gli ho chiesto di smettere"));
        assertEquals("[suona, smette]", DONE.toString());
        assertEquals("[]", FAULTS.toString());
    }

    @Test
    public void conUnaChiaveSbagliataLoDice() throws Exception {
        scriviChiave("È mio: ho la sua chiave", BAD);
        sentito();
        tocca("Fallo suonare");
        passa(2500);
        assertNotNull(Aiuti.testo(root(), "La chiave non è la sua"));
        assertFalse("può essere quello di chi la segue", segnatoSuo());
        assertEquals("[]", DONE.toString());
        assertEquals("[]", FAULTS.toString());
        Shot.take(a, "tile4-chiave-sbagliata", true);
    }

    @Test
    public void seTaceOCadeNonHaRicevutoIlComando() throws Exception {
        scriviChiave("È mio: ho la sua chiave", GOOD);
        mute = true;
        sentito();
        tocca("Fallo suonare");
        passa(6000);
        assertNotNull(Aiuti.testo(root(), "Non risponde"));
        assertFalse(segnatoSuo());
        mute = false;
        drops = true;
        sentito();
        tocca("Riprova");
        passa(5000);
        assertNotNull("si ricollega e ricomincia da capo", Aiuti.testo(root(), "Sta suonando"));
        assertEquals("[suona]", DONE.toString());
        assertEquals("[]", FAULTS.toString());
    }
}
