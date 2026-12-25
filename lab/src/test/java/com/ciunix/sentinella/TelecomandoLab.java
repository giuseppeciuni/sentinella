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
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Looper;
import android.os.ParcelUuid;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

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
import org.robolectric.shadows.AudioDeviceInfoBuilder;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowBluetoothGatt;
import org.robolectric.shadows.ShadowBluetoothSocket;
import org.robolectric.shadows.ShadowSystemClock;

/**
 * «Telecomando» e «Disaccoppia». Protegge ciò che può fare un danno: un tocco manda solo il codice
 * scritto, alla funzione scelta, una volta sola; le funzioni di aggiornamento non si possono
 * scegliere; nessun collegamento prima che la persona dica che l'apparecchio è suo; mai un
 * telecomando per un tracker, una telecamera, un telefono o un apparecchio non accoppiato; un
 * tocco che aspettava dietro a uno non riuscito non parte più. Le immagini tel*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi",
    shadows = {TelecomandoLab.Wire.class, TelecomandoLab.Gate.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TelecomandoLab {

    private static final String LAMP = "A4:C1:38:00:00:07";
    private static final String SPEAKER = "D1:00:00:00:00:02";
    private static final String TAG = "C1:00:00:00:00:09";
    private static final String CAMERA = "mac:44:19:B6:12:34:56";
    private static final String TV = "mac:8C:79:F5:33:20:AB";

    /** Ciò che l'apparecchio finto ha ricevuto: funzione, poi byte. */
    static final List<String> RECEIVED = Collections.synchronizedList(new ArrayList<String>());
    static int links = 0;
    static int closes = 0;

    /** Una luce: comandi in FFF3, risposte da FFF1, e l'aggiornamento del produttore di Nordic. */
    @Implements(BluetoothGatt.class)
    public static class Wire extends ShadowBluetoothGatt {
        @RealObject BluetoothGatt real;
        private BluetoothGattCallback callback;
        private final List<BluetoothGattService> offered = new ArrayList<BluetoothGattService>();

        @Override
        public void setGattCallback(BluetoothGattCallback newCallback) {
            callback = newCallback;
            links = links + 1;
            BluetoothGattService light = new BluetoothGattService(BleRules.id("FFF0"), 0);
            light.addCharacteristic(item("FFF1", 0x10 | 0x02, null));
            light.addCharacteristic(item("FFF3", 0x08 | 0x02, "Comandi"));
            light.addCharacteristic(item("FFF4", 0x04, null));
            BluetoothGattService update = new BluetoothGattService(BleRules.id("FE59"), 0);
            update.addCharacteristic(new BluetoothGattCharacteristic(
                UUID.fromString("8EC90003-F315-4F60-9FB8-838830DAEA50"), 0x08, 16));
            // Funzioni dello standard: batteria, «Quando lo lascio lontano», nome
            BluetoothGattService battery = new BluetoothGattService(BleRules.id("180F"), 0);
            battery.addCharacteristic(item("2A19", 0x02 | 0x10, null));
            BluetoothGattService away = new BluetoothGattService(BleRules.id("1803"), 0);
            away.addCharacteristic(item("2A06", 0x08 | 0x02, null));
            BluetoothGattService access = new BluetoothGattService(BleRules.id("1800"), 0);
            access.addCharacteristic(item("2A00", 0x08 | 0x02, null));
            offered.addAll(Arrays.asList(light, update, battery, away, access));
            binder(() -> callback.onConnectionStateChange(real, 0, 2));
        }

        private static BluetoothGattCharacteristic item(String id, int can, String label) {
            BluetoothGattCharacteristic item =
                new BluetoothGattCharacteristic(BleRules.id(id), can, 17);
            if ((can & 0x10) != 0) {
                item.addDescriptor(new BluetoothGattDescriptor(BleRules.id("2902"), 16));
            }
            if (label != null) {
                BluetoothGattDescriptor name = new BluetoothGattDescriptor(BleRules.id("2901"), 1);
                item.addDescriptor(name);
            }
            return item;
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
            return offered;
        }

        @Implementation
        protected boolean readDescriptor(BluetoothGattDescriptor descriptor) {
            binder(() -> callback.onDescriptorRead(real, descriptor, 0, "Comandi".getBytes()));
            return true;
        }

        @Implementation
        protected boolean readCharacteristic(BluetoothGattCharacteristic item) {
            byte[] value = new byte[] {0x7E, 1};
            if (item.getUuid().equals(BleRules.id("2A19"))) {
                value = new byte[] {87};
            } else if (item.getUuid().equals(BleRules.id("2A06"))) {
                value = new byte[] {2};
            }
            byte[] answer = value;
            binder(() -> callback.onCharacteristicRead(real, item, answer, 0));
            return true;
        }

        @Implementation
        @Override
        protected boolean setCharacteristicNotification(BluetoothGattCharacteristic c, boolean on) {
            return true;
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeDescriptor(BluetoothGattDescriptor descriptor, byte[] value) {
            binder(() -> callback.onDescriptorWrite(real, descriptor, 0));
            return 0;
        }

        @Implementation(minSdk = 33)
        @Override
        protected int writeCharacteristic(BluetoothGattCharacteristic item, byte[] value, int type) {
            RECEIVED.add(BleRules.shortOf(item.getUuid()) + " " + RingLab.hex(value));
            binder(() -> callback.onCharacteristicWrite(real, item, 0));
            return 0;
        }

        @Implementation
        @Override
        protected void disconnect() {
        }

        @Implementation
        @Override
        protected void close() {
            closes = closes + 1;
        }

        /** Android risponde da thread suoi. */
        private static void binder(Runnable job) {
            new Thread(job, "binder").start();
        }
    }

    /** Un cancello con la porta seriale: la prima volta è lontano, poi ci si avvicina. */
    @Implements(BluetoothSocket.class)
    public static class Gate extends ShadowBluetoothSocket {
        static volatile boolean near;
        /** Il telefono ha cominciato a provare; poi, quando ha aspettato abbastanza. */
        static volatile CountDownLatch trying;
        static volatile CountDownLatch enough;

        @Implementation
        @Override
        protected void connect() throws IOException {
            if (near) {
                return;
            }
            near = true;
            trying.countDown();
            try {
                enough.await();
            } catch (InterruptedException stopped) {
                throw new IOException(stopped);
            }
            throw new IOException("read failed, socket might closed or timeout");
        }

        @Implementation
        @Override
        protected OutputStream getOutputStream() {
            return new OutputStream() {
                @Override
                public void write(int one) {
                }

                @Override
                public void write(byte[] code) {
                    RECEIVED.add(new String(code));
                }
            };
        }

        @Implementation
        @Override
        protected InputStream getInputStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Implementation
        @Override
        protected void close() {
        }
    }

    private MainActivity a;
    private ActivityController<MainActivity> c;
    private BluetoothAdapter adapter;

    @Before
    public void apri() throws Exception {
        RECEIVED.clear();
        links = 0;
        closes = 0;
        Aiuti.prepara();
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions("android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT");
        adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothDevice lamp = adapter.getRemoteDevice(LAMP);
        shadowOf(lamp).setName("Luce letto");
        shadowOf(lamp).setType(BluetoothDevice.DEVICE_TYPE_LE);
        shadowOf(adapter).setBondedDevices(Collections.singleton(lamp));
        c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.BLUETOOTH);
        List<RadioRules.BleDevice> near = new ArrayList<RadioRules.BleDevice>();
        near.add(Fake.ble(SPEAKER, "JBL Flip 6", -61, null, 0, 0x57));
        near.add(Fake.ble(TAG, "", -70, Fake.apple(2, 0x10), 0, 0x4C));
        Aiuti.senti(a, Fake.networks(), near);
    }

    private View root() {
        return a.getWindow().getDecorView();
    }

    private RemotePages pages() throws Exception {
        return (RemotePages) Fake.get(MainActivity.class, "remotePages", a);
    }

    /** Il tempo passa, per la pagina e per il thread del collegamento. */
    private void passa(long ms) throws Exception {
        for (long step = 0; step < ms; step = step + 100) {
            RemoteLink link = pages().link();
            ShadowSystemClock.advanceBy(Duration.ofMillis(100));
            if (link != null && link.worker != null && link.worker.getLooper().getThread().isAlive()) {
                // Le risposte arrivano da un altro thread: un attimo vero perché si mettano in fila
                Thread.sleep(3);
                shadowOf(link.worker.getLooper()).idle();
            }
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static List<EditText> campi(View view) {
        List<EditText> found = new ArrayList<EditText>();
        if (view instanceof EditText) {
            found.add((EditText) view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                found.addAll(campi(((ViewGroup) view).getChildAt(i)));
            }
        }
        return found;
    }

    private void tocca(String text) {
        View view = Aiuti.testo(root(), text);
        assertNotNull("c'è «" + text + "»", view);
        Aiuti.tocca(view);
    }

    @Test
    public void unPulsanteMandaSoloIlSuoCodice() throws Exception {
        assertNotNull("un accoppiato c'è anche se tace", Aiuti.testo(root(), "Luce letto"));
        Shot.take(a, "tel1-accoppiati", true);
        tocca("Luce letto");
        Shot.take(a, "tel2-scheda-accoppiato", true);
        tocca("Telecomando");
        assertEquals("prima chiede se è suo", 0, links);
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        passa(4000);
        assertNotNull(Aiuti.testo(root(), "Pronto"));
        Shot.take(a, "tel3-telecomando", true);
        assertEquals("guardare non manda nulla", "[]", RECEIVED.toString());

        tocca("Nuovo pulsante");
        assertNull("mai l'aggiornamento", Aiuti.testo(root(),
            "8EC90003-F315-4F60-9FB8-838830DAEA50"));
        List<EditText> fields = campi(root());
        fields.get(0).setText("Accendi");
        tocca("Comandi");
        tocca("Leggi il valore di adesso");
        passa(300);
        Shot.take(a, "tel4-pulsante", true);
        fields.get(1).setText("7e0004 0");
        tocca("Prova");
        passa(300);
        assertEquals("un codice a metà non parte", "[]", RECEIVED.toString());
        fields.get(1).setText("7e0004 01");
        tocca("Prova");
        passa(300);
        assertEquals("[0xFFF3 7E 00 04 01]", RECEIVED.toString());
        assertNotNull("dice com'è andata", Aiuti.testo(root(), "Ricevuto."));
        tocca("Salva");
        shadowOf(Looper.getMainLooper()).idle();
        tocca("Accendi");
        passa(300);
        assertEquals("[0xFFF3 7E 00 04 01, 0xFFF3 7E 00 04 01]", RECEIVED.toString());
        Shot.take(a, "tel5-con-pulsante", true);
        assertEquals("sempre lo stesso collegamento", 1, links);

        RemoteLink link = pages().link();
        a.goTo(Section.CHECK);
        for (int i = 0; i < 30 && link.worker.getLooper().getThread().isAlive(); i++) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(100));
            try {
                shadowOf(link.worker.getLooper()).idle();
            } catch (RuntimeException quitting) {
                // Il thread sta finendo
            }
            Thread.sleep(3);
        }
        assertEquals("andando via si chiude", 1, closes);
        assertEquals("e nulla riparte", 2, RECEIVED.size());
    }

    /** La pagina legge da sola batteria e livello, e scrive solo ciò che si tocca. */
    @Test
    public void comeStaAdesso() throws Exception {
        tocca("Luce letto");
        tocca("Telecomando");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        passa(4000);
        assertNotNull("la batteria letta", Aiuti.testo(root(), "Batteria 87 %"));
        assertNotNull(Aiuti.testo(root(), "Quando lo lascio lontano"));
        View loud = Aiuti.testo(root(), "Forte");
        assertTrue("acceso il livello letto", ((View) loud.getParent()).isSelected());
        Shot.take(a, "tel-come-sta", true);
        assertEquals("leggere non manda nulla", "[]", RECEIVED.toString());
        tocca("Piano");
        passa(300);
        assertEquals("[0x2A06 01]", RECEIVED.toString());
        tocca("Cambia il nome dell'apparecchio");
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        campi(dialog.getWindow().getDecorView()).get(0).setText("Luce");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        passa(300);
        assertEquals("[0x2A06 01, 0x2A00 4C 75 63 65]", RECEIVED.toString());
    }

    /** Chi non si accoppia (una striscia di luci) si comanda, se la persona l'ha segnato suo. */
    @Test
    public void ancheSenzaAccoppiamento() throws Exception {
        a.openDetail("ble:" + SPEAKER);
        tocca("È mio, non segnalarlo più");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("segnarlo non collega", 0, links);
        tocca("Telecomando");
        shadowOf(Looper.getMainLooper()).idle();
        passa(4000);
        assertEquals(1, links);
        assertNotNull(Aiuti.testo(root(), "Pronto"));
        assertEquals("guardare non manda nulla", "[]", RECEIVED.toString());
    }

    /** Casse e cuffie che suonano la musica del telefono: i tasti vanno al lettore del telefono. */
    @Test
    public void musicaDelTelefono() throws Exception {
        AudioManager audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        shadowOf(audio).setOutputDevices(Collections.singletonList(AudioDeviceInfoBuilder
            .newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()));
        Fake.set(Linked.class, "known", null, true);
        Linked.heard("ble:" + LAMP, true);
        tocca("Luce letto");
        tocca("Telecomando");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        passa(4000);
        assertNotNull(Aiuti.testo(root(), "Musica del telefono, che esce da qui"));
        Shot.take(a, "tel-musica", true);
        Aiuti.descritta(root(), "Brano dopo").performClick();
        assertEquals("giù e su, al lettore del telefono", 2,
            shadowOf(audio).getDispatchedMediaKeyEvents().size());
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT,
            shadowOf(audio).getDispatchedMediaKeyEvents().get(0).getKeyCode());
        assertEquals("all'apparecchio non va nulla", "[]", RECEIVED.toString());
        Linked.heard("ble:" + LAMP, false);
    }

    /** Una sequenza manda i pulsanti nell'ordine scelto, uno dopo la risposta dell'altro. */
    @Test
    public void sequenza() throws Exception {
        String target = "gatt/" + BleRules.id("FFF0") + "/" + BleRules.id("FFF3") + "/0";
        List<RemoteButton> saved = new ArrayList<RemoteButton>();
        for (String name : new String[] {"Accendi", "Blu", "Spegni"}) {
            RemoteButton button = new RemoteButton();
            button.name = name;
            button.target = target;
            button.code = new byte[] {(byte) name.length()};
            saved.add(button);
        }
        Inspector.setTrusted(a, "ble:" + LAMP, true);
        RemoteStore.saveButtons(a, "ble:" + LAMP, saved);
        a.openRemote("ble:" + LAMP);
        passa(4000);
        tocca("Nuova sequenza");
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        View box = dialog.getWindow().getDecorView();
        campi(box).get(0).setText("Sera");
        Aiuti.tocca(Aiuti.testo(box, "Blu"));
        Aiuti.tocca(Aiuti.testo(box, "Accendi"));
        assertNotNull("l'ordine si vede", Aiuti.testo(box, "2. Accendi"));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        Shot.take(a, "tel-sequenza", true);
        tocca("Sera");
        passa(3000);
        assertEquals("[0xFFF3 03, 0xFFF3 07]", RECEIVED.toString());
        assertNotNull(Aiuti.testo(root(), "«Sera» è partita tutta."));
    }

    /** I pulsanti della luce, salvati: un «Accendi» e un «Blu». */
    private void pulsantiDellaLuce() {
        String target = "gatt/" + BleRules.id("FFF0") + "/" + BleRules.id("FFF3") + "/0";
        List<RemoteButton> saved = new ArrayList<RemoteButton>();
        for (String name : new String[] {"Accendi", "Blu"}) {
            RemoteButton button = new RemoteButton();
            button.name = name;
            button.target = target;
            button.code = new byte[] {(byte) name.length()};
            saved.add(button);
        }
        Inspector.setTrusted(a, "ble:" + LAMP, true);
        RemoteStore.saveButtons(a, "ble:" + LAMP, saved);
    }

    /** Aspetta il thread dei file, che poi scrive nella pagina. */
    private void aspettaIlFile(String wanted) throws Exception {
        for (int i = 0; i < 100 && Aiuti.testo(root(), wanted) == null; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * Un file da fuori: si aggiunge in fondo, senza cancellare; un nome già usato prende « (2)»,
     * un pulsante rovinato si salta, e nulla parte verso l'apparecchio.
     */
    @Test
    public void importaDaUnFile() throws Exception {
        pulsantiDellaLuce();
        a.openRemote("ble:" + LAMP);
        passa(4000);
        tocca("Importa pulsanti da un file");
        Intent asked = shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.getAction());
        String target = "gatt/" + BleRules.id("FFF0") + "/" + BleRules.id("FFF3") + "/0";
        String file = "{\"device\":\"Altra luce\",\"v\":1,\"buttons\":["
            + "{\"name\":\"Accendi\",\"target\":\"" + target + "\",\"code\":\"09\"},"
            + "{\"name\":\"Rotto\",\"target\":\"" + target + "\",\"code\":\"zz\"},"
            + "{\"name\":\"Rosso\",\"target\":\"" + target + "\",\"code\":\"05\"}]}";
        android.net.Uri uri = android.net.Uri.parse("content://documenti/pulsanti.json");
        shadowOf(a.getContentResolver()).registerInputStream(uri,
            new ByteArrayInputStream(file.getBytes("UTF-8")));
        shadowOf(a).receiveResult(asked, android.app.Activity.RESULT_OK,
            new Intent().setData(uri));
        aspettaIlFile("Aggiunti in fondo: 2. Saltati: 1. I pulsanti di un altro apparecchio "
            + "possono non funzionare con questo: provali uno per uno.");
        List<RemoteButton> now = RemoteStore.buttons(a, "ble:" + LAMP);
        assertEquals(4, now.size());
        assertEquals("quelli che c'erano restano", "Accendi", now.get(0).name);
        assertEquals("Accendi (2)", now.get(2).name);
        assertEquals("Rosso", now.get(3).name);
        assertNotNull(Aiuti.testo(root(), "Accendi (2)"));
        Shot.take(a, "tel-importa", true);
        assertEquals("importare non manda nulla", "[]", RECEIVED.toString());

        tocca("Esporta i pulsanti in un file");
        Intent export = shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, export.getAction());
    }

    private static Intent scorciatoia(String button, String secret) {
        Intent intent = new Intent(RemotePages.ACTION_SHORTCUT);
        intent.putExtra(RemotePages.EXTRA_KEY, "ble:" + LAMP);
        intent.putExtra(RemotePages.EXTRA_BUTTON, button);
        intent.putExtra(RemotePages.EXTRA_SECRET, secret);
        return intent;
    }

    /**
     * MainActivity si apre da qualunque app: una scorciatoia senza il segreto giusto apre il
     * telecomando e basta; con il segreto il pulsante parte una volta, appena è pronto.
     */
    @Test
    public void scorciatoiaConIlSegreto() throws Exception {
        pulsantiDellaLuce();
        String secret = RemotePages.secret(a);
        assertEquals("128 bit", 32, secret.length());
        c.newIntent(scorciatoia("Blu", "0123456789abcdef0123456789abcdef"));
        passa(4000);
        assertEquals(MainActivity.PAGE_REMOTE, a.currentPage());
        assertNotNull(Aiuti.testo(root(), "Pronto"));
        assertEquals("senza segreto non parte nulla", "[]", RECEIVED.toString());

        a.goTo(Section.CHECK);
        passa(300);
        c.newIntent(scorciatoia("Blu", secret));
        passa(4000);
        assertEquals("con il segreto, una volta", "[0xFFF3 03]", RECEIVED.toString());
        Shot.take(a, "tel-scorciatoia", true);
        passa(3000);
        assertEquals("e non si ripete", 1, RECEIVED.size());
    }

    /** Fotografa una finestra di dialogo, larga quanto lo schermo. */
    private void finestra(View decor, String name) throws Exception {
        int width = a.getResources().getDisplayMetrics().widthPixels;
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        decor.layout(0, 0, width, decor.getMeasuredHeight());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width,
            Math.max(1, decor.getMeasuredHeight()), android.graphics.Bitmap.Config.ARGB_8888);
        decor.draw(new android.graphics.Canvas(bitmap));
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(Shot.cartella(), name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** «A orario» mette l'orario, arma una sveglia esatta e lo scrive sotto il pulsante. */
    @Test
    public void aOrario() throws Exception {
        pulsantiDellaLuce();
        a.openRemote("ble:" + LAMP);
        passa(4000);
        Aiuti.descritta(root(), "Modifica Accendi").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        tocca("A orario");
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        finestra(dialog.getWindow().getDecorView(), "tel-orario-finestra");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        android.app.TimePickerDialog clock =
            (android.app.TimePickerDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        clock.updateTime(7, 30);
        clock.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        List<Schedule> timers = Timers.load(a);
        assertEquals(1, timers.size());
        assertEquals("ogni giorno alle 7:30", timers.get(0).describe(Lang.IT));
        android.app.AlarmManager alarms =
            (android.app.AlarmManager) a.getSystemService(Context.ALARM_SERVICE);
        org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm next =
            shadowOf(alarms).peekNextScheduledAlarm();
        assertNotNull("la sveglia c'è", next);
        assertEquals(android.app.AlarmManager.RTC_WAKEUP, next.getType());
        assertEquals(timers.get(0).next(System.currentTimeMillis(),
            java.util.TimeZone.getDefault()), next.getTriggerAtMs());
        a.onBackPressed();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull("si vede sotto il pulsante", Aiuti.testo(root(), "ogni giorno alle 7:30"));
        Shot.take(a, "tel-orario", true);
        assertEquals("mettere un orario non manda nulla", "[]", RECEIVED.toString());
    }

    @Test
    public void disaccoppia() throws Exception {
        BluetoothDevice lamp = adapter.getRemoteDevice(LAMP);
        tocca("Luce letto");
        tocca("Disaccoppia");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        // Il telefono non lo lascia fare: si va nelle impostazioni
        assertNotNull(Aiuti.testo(root(), "Da qui non ci riesco"));
        assertNotNull(Aiuti.testo(root(), "Impostazioni Bluetooth"));
        Shot.take(a, "tel6-non-riesco", true);

        a.goTo(Section.BLUETOOTH);
        shadowOf(lamp).setCreatedBond(true);
        tocca("Luce letto");
        a.openDetail("ble:" + SPEAKER);
        a.openDetail("ble:" + LAMP);
        tocca("Disaccoppia");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(Aiuti.testo(root(), "Lo sto disaccoppiando"));
        shadowOf(adapter).setBondedDevices(new HashSet<BluetoothDevice>());
        RuntimeEnvironment.getApplication().sendBroadcast(
            new Intent(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, lamp)
                .putExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE));
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(Aiuti.testo(root(), "Disaccoppiato"));
        assertNull("non si comanda più", Aiuti.testo(root(), "Telecomando"));
        Shot.take(a, "tel7-disaccoppiato", true);
    }

    @Test
    public void maiACiòCheNonÈSuo() throws Exception {
        a.openDetail("ble:" + TAG);
        assertNull("mai un tracker", Aiuti.testo(root(), "Telecomando"));
        a.openDetail("ble:" + SPEAKER);
        assertNull("senza accoppiamento solo se è segnato «È mio»",
            Aiuti.testo(root(), "Telecomando"));
        // Nemmeno per un'altra strada: la pagina aperta su un apparecchio non suo non si collega
        a.openRemote("ble:" + LAMP);
        passa(500);
        a.openRemote("ble:" + TAG);
        passa(500);
        assertEquals(0, links);
        a.goTo(Section.WIFI);
        a.openDetail(CAMERA);
        assertNull("mai una telecamera", Aiuti.testo(root(), "Telecomando"));
        a.openDetail("mac:10:20:30:00:00:01");
        assertNull("mai il router", Aiuti.testo(root(), "Telecomando"));
        a.openDetail(TV);
        assertNotNull("una TV sì", Aiuti.testo(root(), "Telecomando"));
    }

    /** Una porta seriale, sapendo com'è andato ogni tocco. */
    private SerialLink porta(String address, int kind, List<RemoteLink.Result> results) {
        BluetoothDevice device = adapter.getRemoteDevice(address);
        shadowOf(device).setUuids(new ParcelUuid[] {new ParcelUuid(BleRules.PORT)});
        shadowOf(device).setBluetoothClass(new BluetoothClass(kind));
        SerialLink link = new SerialLink(a, device, Lang.IT, new RemoteLink.Watcher() {
            @Override
            public void onState() {
            }

            @Override
            public void onResult(RemoteLink.Result result, String words) {
                results.add(result);
            }

            @Override
            public void onHeard(byte[] value, boolean asked) {
            }
        });
        link.start();
        shadowOf(Looper.getMainLooper()).idle();
        return link;
    }

    @Test
    public void ciòCheAspettavaNonPartePiùTardi() throws Exception {
        List<RemoteLink.Result> results = new ArrayList<RemoteLink.Result>();
        SerialLink gate = porta("00:21:13:00:00:07", 0, results);
        String port = gate.functions.get(0).target;
        Gate.near = false;
        Gate.trying = new CountDownLatch(1);
        Gate.enough = new CountDownLatch(1);
        for (int tap = 0; tap < 3; tap++) {
            gate.send(port, "APRI".getBytes());
        }
        Gate.trying.await();
        Gate.enough.countDown();
        shadowOf(gate.worker.getLooper()).idle();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("i tocchi dietro a quello non riuscito si buttano", "[]",
            RECEIVED.toString());
        assertEquals("[FAILED]", results.toString());
        gate.send(port, "APRI".getBytes());
        shadowOf(gate.worker.getLooper()).idle();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("uno nuovo parte", "[APRI]", RECEIVED.toString());
        assertEquals("[FAILED, SENT]", results.toString());
        gate.leave();

        SerialLink phone = porta("00:21:13:00:00:08", BluetoothClass.Device.PHONE_SMART, results);
        assertEquals("mai un telefono", RemoteLink.State.CLOSED, phone.state);
        assertFalse(phone.open);
        phone.leave();
    }

    /** Un collegamento finto con tutti i tasti, per guardare la pagina. */
    private static class Finto extends RemoteLink {
        Finto(MainActivity host, Watcher watcher, List<RemoteKey> all) {
            super(host, Lang.IT, "finto", watcher);
            state = State.READY;
            title = "TV Samsung";
            keys = all;
        }

        @Override
        void begin() {
        }

        @Override
        void finish() {
            quit();
        }

        @Override
        void send(String target, byte[] code) {
        }
    }

    @Test
    public void tuttiITasti() throws Exception {
        a.goTo(Section.WIFI);
        a.openDetail(TV);
        tocca("Telecomando");
        passa(300);
        Shot.take(a, "tel8-tv-cerco", true);
        pages().stopLink();
        Finto link = new Finto(a, (RemoteLink.Watcher) Fake.get(RemotePages.class, "watcher",
            pages()), Arrays.asList(RemoteKey.values()));
        Fake.set(RemotePages.class, "link", pages(), link);
        a.render();
        Shot.take(a, "tel9-tutti-i-tasti", true);
        // Una riga con un posto vuoto si schiacciava a un pixel, con i tasti dentro
        int touch = Math.round(48 * a.getResources().getDisplayMetrics().density);
        for (RemoteKey key : RemoteKey.values()) {
            View tile = Aiuti.descritta(root(), key.label(Lang.IT));
            if (key != RemoteKey.POWER && key != RemoteKey.PLAY_PAUSE) {
                assertNotNull(key + " c'è", tile);
                assertTrue(key + " si può toccare", tile.getHeight() >= touch);
            }
        }
        link.state = RemoteLink.State.CODE;
        a.render();
        Shot.take(a, "tela-codice", true);
        Fake.set(RemotePages.class, "link", pages(), null);
    }
}
