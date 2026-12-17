package com.ciunix.sentinella;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * La scheda di ogni cosa trovata, «Accoppia» e le informazioni tecniche. Protegge due
 * comportamenti: un apparecchio Bluetooth qualunque, sentito solo dal vivo, ha una scheda che
 * resta anche quando tace; «Accoppia» non c'è mai per un tracker. Le immagini s*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SchedaLab {

    private static final String SPEAKER = "D1:00:00:00:00:02";
    private static final String TAG = "C1:00:00:00:00:09";
    private static final String CAMERA = "mac:44:19:B6:12:34:56";

    private MainActivity a;

    private void apri() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.BLUETOOTH);
        Aiuti.senti(a, Fake.networks(), vicini(true));
    }

    private View root() {
        return a.getWindow().getDecorView();
    }

    private static List<RadioRules.BleDevice> vicini(boolean speaker) {
        List<RadioRules.BleDevice> list = new ArrayList<RadioRules.BleDevice>();
        if (speaker) {
            list.add(Fake.ble(SPEAKER, "JBL Flip 6", -61, null, 0, 0x57));
        }
        list.add(Fake.ble(TAG, "", -70, Fake.apple(2, 0x10), 0, 0x4C));
        return list;
    }

    @Test
    public void unApparecchioQualunqueHaLaSuaScheda() throws Exception {
        apri();
        a.openDetail("ble:" + SPEAKER);
        assertNotNull("la scheda dice chi è", Aiuti.testo(root(), "JBL Flip 6"));
        assertNotNull("si può accoppiare", Aiuti.testo(root(), "Accoppia"));
        assertNotNull("i dati sono a un tocco", Aiuti.testo(root(), "Informazioni tecniche"));
        Shot.take(a, "s1-scheda-bluetooth", true);
        // Tace mentre la scheda è aperta: resta, e dice da quando
        Aiuti.senti(a, Fake.networks(), vicini(false));
        a.render();
        assertNotNull("la scheda resta", Aiuti.testo(root(), "JBL Flip 6"));
        Shot.take(a, "s2-scheda-tace", false);
    }

    @Test
    public void unTrackerNonSiAccoppia() throws Exception {
        apri();
        a.openDetail("ble:" + TAG);
        assertNull("mai «Accoppia» per un tracker", Aiuti.testo(root(), "Accoppia"));
        assertNotNull("i dati ci sono", Aiuti.testo(root(), "Informazioni tecniche"));
    }

    @Test
    public void statiDellAccoppiamento() throws Exception {
        apri();
        a.openDetail("ble:" + SPEAKER);
        Object devices = Fake.get(MainActivity.class, "devicePages", a);
        Pairing pairing = (Pairing) Fake.get(DevicePages.class, "pairing", devices);
        String[] names = {"s3-attesa", "s4-accoppiato", "s5-rifiutato", "s6-nessuna-risposta"};
        Pairing.State[] states = {Pairing.State.WAITING, Pairing.State.PAIRED,
            Pairing.State.REFUSED, Pairing.State.SILENT};
        for (int i = 0; i < states.length; i++) {
            pairing.show(states[i]);
            Shot.take(a, names[i], true);
        }
        assertNotNull(Aiuti.testo(root(), "Nessuna risposta"));
    }

    @Test
    public void informazioniTecniche() throws Exception {
        apri();
        a.openDetail("ble:" + SPEAKER);
        a.openTech("ble:" + SPEAKER);
        TechPages tech = (TechPages) Fake.get(MainActivity.class, "techPages", a);
        Facts read = new Facts();
        read.group("Letto dall'apparecchio").add("Nome dichiarato", "JBL Flip 6")
            .add("Produttore", "Harman International").add("Firmware", "4.2.1")
            .add("PnP ID", "Bluetooth SIG 0x0057, prodotto 0x1F2A, versione 0x0102");
        read.group("Servizi").add("Generic Access", "0x1800").add("Device Information", "0x180A")
            .add("servizio del produttore", "65786365-6C70-6F69-6E74-2E636F6D0000");
        tech.onAsked(BleReader.Outcome.READ, read);
        assertNotNull("ciò che ha risposto si vede", Aiuti.testo(root(), "Harman International"));
        Shot.take(a, "s7-tecniche-bluetooth", true);

        RadioRules.WifiNet home = Fake.networks().get(0);
        a.openTech("wifi:" + home.bssid);
        Shot.take(a, "s8-tecniche-rete", true);
    }

    @Test
    public void portePercorsoDiUnaTelecamera() throws Exception {
        apri();
        a.goTo(Section.WIFI);
        a.openDetail(CAMERA);
        Shot.take(a, "s9-scheda-telecamera", true);
        a.openTech(CAMERA);
        Shot.take(a, "sa-tecniche-telecamera", true);

        a.openTech(CAMERA, TechPages.Mode.PORTS);
        TechPages tech = (TechPages) Fake.get(MainActivity.class, "techPages", a);
        // Il segnaposto di Inspector.examine risponde subito di no: qui l'esame è in corso
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        Fake.set(TechPages.class, "portsRunning", tech, true);
        Fake.set(TechPages.class, "portsFailed", tech, false);
        tech.onProgress(12, "80 HTTP, dalla risposta");
        tech.onProgress(40, "554 RTSP, dalla risposta");
        Shot.take(a, "sb-porte-in-corso", false);
        NetworkScanner.Device camera = Fake.dev("192.168.1.64", "44:19:B6:12:34:56", null, null,
            80, 554, 8000);
        tech.onExamined(camera);
        Shot.take(a, "sc-porte", true);

        a.openTech(CAMERA, TechPages.Mode.PATH);
        // Il segnaposto di Inspector.trace risponde subito di no: prima lui, poi i passi finti
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        TechPages.Hop first = new TechPages.Hop();
        first.ttl = 1;
        first.ip = "192.168.1.1";
        first.ms = 3;
        TechPages.Hop second = new TechPages.Hop();
        second.ttl = 2;
        second.ip = "192.168.1.64";
        second.ms = 9;
        tech.onHop(first);
        tech.onHop(second);
        tech.onTraced(true);
        assertNotNull(Aiuti.testo(root(), "C'è un altro router in mezzo: Modem TIM (192.168.1.1)."));
        Shot.take(a, "sd-percorso", false);
    }
}
