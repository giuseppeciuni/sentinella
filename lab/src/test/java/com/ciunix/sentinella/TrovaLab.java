package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServerCallback;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNotificationManager;

/**
 * «Trova il telefono» dal tasto di un Bluetooth «È mio». Protegge tre comportamenti: l'azione
 * compare solo per un Bluetooth a basso consumo segnato «È mio»; una scrittura 0x02 sul nostro
 * Alert Level fa suonare il telefono solo se viene dall'apparecchio scelto, e «Ferma» lo ferma;
 * la funzione del tasto si sceglie fra quelle viste. Le immagini trova-*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TrovaLab {

    private static final String FOB = "D1:00:00:00:00:02";
    private static final String NEIGHBOUR = "D1:00:00:00:00:07";
    private static final String TAG = "C1:00:00:00:00:09";

    private MainActivity a;

    private void apri() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        Shadows.shadowOf(BluetoothAdapter.getDefaultAdapter()).setState(BluetoothAdapter.STATE_ON);
        a.goTo(Section.BLUETOOTH);
        List<RadioRules.BleDevice> list = new ArrayList<RadioRules.BleDevice>();
        list.add(Fake.ble(FOB, "iTag", -61, null, 0, 0));
        list.add(Fake.ble(TAG, "", -70, Fake.apple(2, 0x10), 0, 0x4C));
        Aiuti.senti(a, Fake.networks(), list);
    }

    private View root() {
        return a.getWindow().getDecorView();
    }

    @Test
    public void ilTastoFaSuonareIlTelefono() throws Exception {
        apri();
        String key = "ble:" + FOB;
        a.openDetail(key);
        assertNull("prima di «È mio» non c'è",
            Aiuti.testo(root(), "Fai suonare il telefono dal suo tasto"));
        a.openDetail("ble:" + TAG);
        assertNull("mai per un tracker",
            Aiuti.testo(root(), "Fai suonare il telefono dal suo tasto"));

        Inspector.setTrusted(a, key, true);
        a.openDetail(key);
        Shot.take(a, "scheda-riquadri", true);
        // Di ciò che è suo «Trova il telefono» sta nel suo riquadro
        Aiuti.tocca(Aiuti.descritta(root(), "Trova il telefono"));
        Aiuti.tocca(Aiuti.testo(root(), "Fai suonare il telefono dal suo tasto"));
        assertTrue("la scelta resta", FindPhone.isOn(a, key));
        assertNotNull(Aiuti.testo(root(), "Non far più suonare il telefono dal suo tasto"));
        Shot.take(a, "trova-acceso", true);

        // Il primo collegamento ha visto le funzioni che notificano: la persona ne sceglie una
        String button = FindMe.targetOf(BleRules.id("ffe0"), BleRules.id("ffe1"), 0);
        FindMe saved = FindPhone.load(a);
        saved.offer(key, Arrays.asList(button));
        Inspector.preferences(a).edit().putString("findme", saved.serialize()).commit();
        a.render();
        Aiuti.tocca(Aiuti.testo(root(), "Scegli la funzione del tasto"));
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        Shadows.shadowOf(dialog).clickOnItem(1);
        ShadowLooper.idleMainLooper();
        assertEquals("il tasto scelto", button, FindPhone.load(a).buttonOf(key));
        assertNotNull(Aiuti.testo(root(), "Non collegato: mi ricollego da solo quando torna "
            + "vicino. Tasto: Funzione 0xFFE1, servizio 0xFFE0."));
        Shot.take(a, "trova-tasto", true);

        ServiceController<FindPhone> service = Robolectric.buildService(FindPhone.class);
        service.create();
        BluetoothGattServerCallback door = door(service.get());
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothGattCharacteristic level = new BluetoothGattCharacteristic(FindMe.ALERT_LEVEL,
            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE);
        door.onCharacteristicWriteRequest(adapter.getRemoteDevice(NEIGHBOUR), 1, level, false,
            false, 0, new byte[] {2});
        ShadowLooper.idleMainLooper();
        assertFalse("un vicino non lo fa suonare", FindPhone.isRinging());

        door.onCharacteristicWriteRequest(adapter.getRemoteDevice(FOB), 2, level, false, false,
            0, new byte[] {2});
        ShadowLooper.idleMainLooper();
        assertTrue("il portachiavi scelto sì", FindPhone.isRinging());
        NotificationManager manager = (NotificationManager)
            a.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager notices = Shadows.shadowOf(manager);
        Notification ringing = null;
        for (Notification notice : notices.getAllNotifications()) {
            if (notice.actions != null && notice.actions.length == 1) {
                ringing = notice;
            }
        }
        assertNotNull("la notifica con «Ferma»", ringing);
        assertEquals("Ferma", ringing.actions[0].title.toString());
        String title = ringing.extras.getCharSequence(Notification.EXTRA_TITLE).toString();
        assertEquals("iTag fa suonare il telefono", title);

        Intent stop = Shadows.shadowOf(ringing.actions[0].actionIntent).getSavedIntent();
        service.withIntent(stop).startCommand(0, 1);
        assertFalse("«Ferma» lo ferma", FindPhone.isRinging());
        for (Notification notice : notices.getAllNotifications()) {
            assertTrue("la notifica del suono se ne va",
                notice.actions == null || notice.actions.length == 0);
        }

        Aiuti.tocca(Aiuti.testo(root(), "Non far più suonare il telefono dal suo tasto"));
        assertFalse("spento", FindPhone.isOn(a, key));
        service.destroy();
    }

    private static BluetoothGattServerCallback door(FindPhone phone) throws Exception {
        Field field = FindPhone.class.getDeclaredField("door");
        field.setAccessible(true);
        return (BluetoothGattServerCallback) field.get(phone);
    }
}
