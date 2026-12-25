package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Executor;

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
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * «Tastiera e mouse». Robolectric non ha il profilo HID: qui lo fa `Hid`, un profilo finto che
 * registra, collega e conta i report. Protegge ciò che conta: senza profilo la pagina lo dice; il
 * telefono è una tastiera solo con la pagina aperta e visibile (lasciarla o nascondere l'app
 * cancella la registrazione); il testo parte un tasto per volta, giù e su, e ciò che la
 * disposizione non ha si salta e si dice. Le immagini hid-*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi", shadows = {TastieraLab.Hid.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TastieraLab {

    private static final String LAPTOP = "5C:F3:70:00:00:21";

    /** Il profilo HID di Android, finto: risponde subito, sul thread che la pagina gli dà. */
    @Implements(BluetoothHidDevice.class)
    public static class Hid {
        static BluetoothHidDevice.Callback callback;
        static Executor executor;
        static int registered;
        static int unregistered;
        static final List<String> sent = Collections.synchronizedList(new ArrayList<String>());

        static void reset() {
            callback = null;
            executor = null;
            registered = 0;
            unregistered = 0;
            sent.clear();
        }

        @Implementation
        protected void __constructor__(Context context, BluetoothProfile.ServiceListener listener,
                                       BluetoothAdapter adapter) {
        }

        @Implementation
        protected boolean registerApp(BluetoothHidDeviceAppSdpSettings sdp,
                                      BluetoothHidDeviceAppQosSettings in,
                                      BluetoothHidDeviceAppQosSettings out, Executor run,
                                      BluetoothHidDevice.Callback answer) {
            callback = answer;
            executor = run;
            registered++;
            run.execute(() -> answer.onAppStatusChanged(null, true));
            return true;
        }

        @Implementation
        protected boolean unregisterApp() {
            unregistered++;
            return true;
        }

        @Implementation
        protected boolean connect(BluetoothDevice device) {
            executor.execute(() -> callback.onConnectionStateChanged(device,
                BluetoothProfile.STATE_CONNECTED));
            return true;
        }

        @Implementation
        protected boolean disconnect(BluetoothDevice device) {
            return true;
        }

        @Implementation
        protected boolean sendReport(BluetoothDevice device, int id, byte[] data) {
            sent.add(id + ":" + data[0] + "," + data[2]);
            return true;
        }

        @Implementation
        protected List<BluetoothDevice> getConnectedDevices() {
            return new ArrayList<BluetoothDevice>();
        }
    }

    private MainActivity a;
    private ActivityController<MainActivity> c;

    private void apri() throws Exception {
        Aiuti.prepara();
        Hid.reset();
        Inspector.preferences(RuntimeEnvironment.getApplication()).edit().clear().commit();
        c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
    }

    private Object hidPages() throws Exception {
        return Fake.get(MainActivity.class, "hidPages", a);
    }

    /** Senza risposta dal profilo HID la pagina dice che il telefono non può. */
    @Test public void senzaProfilo() throws Exception {
        apri();
        a.goTo(Section.BLUETOOTH);
        Aiuti.tocca(Aiuti.testo(a.root(), "Tastiera e mouse"));
        assertEquals("hid", a.currentPage());
        // Robolectric dice sì a getProfileProxy e poi tace, come certi telefoni senza il profilo
        ShadowLooper.idleMainLooper(5, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull("lo dice", Aiuti.testo(a.root(),
            "Questo telefono non offre il modo Bluetooth per fare da tastiera."));
        Shot.take(a, "hid-senza", false);
    }

    /** Registrata solo con la pagina aperta; il testo parte tasto per tasto, giù e su. */
    @Test public void soloConLaPagina() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothHidDevice proxy = ReflectionHelpers.callConstructor(BluetoothHidDevice.class,
            ClassParameter.from(Context.class, app),
            ClassParameter.from(BluetoothProfile.ServiceListener.class, null),
            ClassParameter.from(BluetoothAdapter.class, adapter));
        shadowOf(adapter).setProfileProxy(BluetoothProfile.HID_DEVICE, proxy);
        BluetoothDevice laptop = adapter.getRemoteDevice(LAPTOP);
        shadowOf(laptop).setName("Portatile di casa");
        shadowOf(laptop).setBluetoothClass(ReflectionHelpers.callConstructor(
            BluetoothClass.class, ClassParameter.from(int.class, 0x010C)));
        HashSet<BluetoothDevice> bonded = new HashSet<BluetoothDevice>();
        bonded.add(laptop);
        shadowOf(adapter).setBondedDevices(bonded);
        apri();
        Inspector.setTrusted(a, "ble:" + LAPTOP, true);
        a.goTo(Section.BLUETOOTH);
        a.openHid("");
        ShadowLooper.idleMainLooper();
        assertEquals("registrata all'apertura", 1, Hid.registered);
        assertNotNull("pronta", Aiuti.testo(a.root(), "Pronto come tastiera, non collegato"));
        Shot.take(a, "hid-pronto", true);
        Aiuti.tocca(Aiuti.testo(a.root(), "Portatile di casa"));
        Aiuti.tocca(Aiuti.testo(a.root(), "Collega a Portatile di casa"));
        ShadowLooper.idleMainLooper();
        assertNotNull("collegata", Aiuti.testo(a.root(), "Collegato a Portatile di casa"));
        Shot.take(a, "hid-collegato", true);

        EditText field = Aiuti.campo(a.root());
        field.setText("Ciao~");
        Aiuti.tocca(Aiuti.testo(a.root(), "Scrivi sul computer"));
        String done = "Caratteri scritti: 4. Caratteri saltati: 1, la disposizione scelta non li"
            + " ha.";
        for (int round = 0; round < 200 && Aiuti.testo(a.root(), done) == null; round++) {
            Thread.sleep(20);
            ShadowLooper.idleMainLooper();
        }
        assertNotNull("detto che cosa ha scritto e saltato", Aiuti.testo(a.root(), done));
        assertEquals("quattro tasti, giù e su", 8, Hid.sent.size());
        assertEquals("«C» con le Maiuscole", "1:2,6", Hid.sent.get(0));
        assertEquals("poi tutto su", "1:0,0", Hid.sent.get(1));
        Shot.take(a, "hid-scritto", true);

        a.onBackPressed();
        assertEquals("lasciata la pagina, non più tastiera", 1, Hid.unregistered);
        assertNull(Fake.get(HidPages.class, "profile", hidPages()));
        // closeProfileProxy toglie il profilo finto: Android ne darebbe uno nuovo
        shadowOf(adapter).setProfileProxy(BluetoothProfile.HID_DEVICE, proxy);
        a.openHid("");
        ShadowLooper.idleMainLooper();
        assertEquals("riaperta, di nuovo", 2, Hid.registered);
        c.pause().stop();
        assertEquals("app nascosta, non più tastiera", 2, Hid.unregistered);
        assertTrue(Fake.get(HidPages.class, "profile", hidPages()) == null);
    }
}
