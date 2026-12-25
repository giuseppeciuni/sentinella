package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;

/**
 * La scheda di ogni cosa trovata, «Accoppia», le informazioni tecniche e le azioni sulla rete.
 * Protegge quattro comportamenti: un apparecchio Bluetooth qualunque, sentito solo dal vivo, ha una
 * scheda che resta anche quando tace; «Accoppia» non c'è mai per un tracker; bloccare e sospendere
 * rimandano al router, con le prove prima di tutto davanti a una telecamera; un dispositivo in rete
 * non si toglie dall'elenco, uno andato via sì. Le immagini t*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SchedaLab {

    private static final String SPEAKER = "D1:00:00:00:00:02";
    private static final String TAG = "C1:00:00:00:00:09";
    private static final String CAMERA = "mac:44:19:B6:12:34:56";
    private static final String PRINTER = "mac:30:05:5C:18:44:30";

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
        Shot.take(a, "t1-scheda-bluetooth", true);
        // Tace mentre la scheda è aperta: resta, e dice da quando
        Aiuti.senti(a, Fake.networks(), vicini(false));
        a.render();
        assertNotNull("la scheda resta", Aiuti.testo(root(), "JBL Flip 6"));
        Shot.take(a, "t2-scheda-tace", false);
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
        String[] names = {"t3-attesa", "t4-accoppiato", "t5-rifiutato", "t6-nessuna-risposta"};
        Pairing.State[] states = {Pairing.State.WAITING, Pairing.State.PAIRED,
            Pairing.State.REFUSED, Pairing.State.SILENT};
        for (int i = 0; i < states.length; i++) {
            pairing.show(states[i]);
            Shot.take(a, names[i], true);
        }
        assertNotNull(Aiuti.testo(root(), "Nessuna risposta"));
        // Il telefono ce l'ha già: lo dice, anche se la sua finestra aveva coperto la risposta
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        Shadows.shadowOf(adapter).setBondedDevices(
            Collections.singleton(adapter.getRemoteDevice(SPEAKER)));
        a.render();
        assertNotNull(Aiuti.testo(root(), "Già accoppiato"));
    }

    /**
     * «Avvisami se resta indietro», chiesto dal proprietario: solo per un accoppiato «È mio»;
     * avvisa se si scollega e non torna, tace se torna subito.
     */
    @Test
    public void restaIndietro() throws Exception {
        apri();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        Shadows.shadowOf(adapter).setState(BluetoothAdapter.STATE_ON);
        android.bluetooth.BluetoothDevice speaker = adapter.getRemoteDevice(SPEAKER);
        Shadows.shadowOf(adapter).setBondedDevices(Collections.singleton(speaker));
        String key = "ble:" + SPEAKER;
        a.openDetail(key);
        assertNull("prima va segnato come suo", Aiuti.testo(root(), "Avvisami se resta indietro"));
        assertNotNull("ciò che non è suo può avvisare se ricompare",
            Aiuti.testo(root(), "Avvisami se ricompare"));
        Inspector.setTrusted(a, key, true);
        a.render();
        assertNotNull("collegare si fa nelle impostazioni",
            Aiuti.testo(root(), "Collega o scollega nelle impostazioni"));
        // Di ciò che è suo gli avvisi stanno nel riquadro «Avvisi»
        Aiuti.tocca(Aiuti.descritta(root(), "Avvisi"));
        Aiuti.tocca(Aiuti.testo(root(), "Avvisami se resta indietro"));
        assertTrue("la scelta resta", LeftBehind.watched(a).contains(key));
        assertNotNull(Aiuti.testo(root(), "Non avvisarmi più se resta indietro"));
        Shot.take(a, "tn-resta-indietro", true);

        android.app.NotificationManager manager = (android.app.NotificationManager)
            a.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
        org.robolectric.shadows.ShadowNotificationManager notices = Shadows.shadowOf(manager);
        // Si scollega e torna subito: nessun avviso
        a.sendBroadcast(acl(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED, speaker));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        a.sendBroadcast(acl(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED, speaker));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(LeftBehind.WAIT_MS + 500,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("tornato subito: niente", 0, notices.size());
        // Si scollega e non torna: avviso
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1));
        a.sendBroadcast(acl(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED, speaker));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(LeftBehind.WAIT_MS + 500,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("rimasto indietro: un avviso", 1, notices.size());
        String title = notices.getAllNotifications().get(0).extras
            .getCharSequence(android.app.Notification.EXTRA_TITLE).toString();
        assertTrue(title, title.endsWith("si è scollegato"));
        // Il Bluetooth del telefono si spegne: scollega tutto, ma non è una cosa dimenticata
        manager.cancelAll();
        Shadows.shadowOf(adapter).setState(BluetoothAdapter.STATE_TURNING_OFF);
        a.sendBroadcast(acl(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED, speaker));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(LeftBehind.WAIT_MS + 500,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("Bluetooth spento: niente", 0, notices.size());
        Shadows.shadowOf(adapter).setState(BluetoothAdapter.STATE_ON);
        LeftBehind.setWatched(a, key, false);
    }

    /**
     * «Avvisami se mi allontano», chiesto dal proprietario per il suo Tile: per un Bluetooth «È
     * mio» non accoppiato; il chip dice che non lo sente più, e dopo la conferma arriva l'avviso.
     */
    @Test
    public void miAllontano() throws Exception {
        apri();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        Shadows.shadowOf(adapter).setState(BluetoothAdapter.STATE_ON);
        String key = "ble:" + SPEAKER;
        Inspector.setTrusted(a, key, true);
        a.openDetail(key);
        Aiuti.tocca(Aiuti.descritta(root(), "Avvisi"));
        assertNull("chi è accoppiato ha «resta indietro»",
            Aiuti.testo(root(), "Avvisami se resta indietro"));
        Aiuti.tocca(Aiuti.testo(root(), "Avvisami se mi allontano"));
        assertTrue("la scelta resta", Tethers.isWatched(a, key));
        assertNotNull(Aiuti.testo(root(), "Non avvisarmi più se mi allontano"));
        Shot.take(a, "to-mi-allontano", true);

        android.app.NotificationManager manager = (android.app.NotificationManager)
            a.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
        org.robolectric.shadows.ShadowNotificationManager notices = Shadows.shadowOf(manager);
        android.content.Intent lost = new android.content.Intent(a, Tethers.class);
        lost.setAction("com.ciunix.sentinella.TETHER_SCAN");
        java.util.ArrayList<android.bluetooth.le.ScanResult> results =
            new java.util.ArrayList<android.bluetooth.le.ScanResult>();
        results.add(new android.bluetooth.le.ScanResult(adapter.getRemoteDevice(SPEAKER), null,
            -90, 0));
        lost.putParcelableArrayListExtra(
            android.bluetooth.le.BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, results);
        lost.putExtra(android.bluetooth.le.BluetoothLeScanner.EXTRA_CALLBACK_TYPE,
            android.bluetooth.le.ScanSettings.CALLBACK_TYPE_MATCH_LOST);
        new Tethers().onReceive(a, lost);
        android.content.Intent check = new android.content.Intent(a, Tethers.class);
        check.setAction("com.ciunix.sentinella.TETHER_CHECK");
        new Tethers().onReceive(a, check);
        assertEquals("prima della conferma: niente", 0, notices.size());
        // Il motore usa l'orologio vero, che Robolectric non sposta: la perdita torna indietro
        String saved = Inspector.preferences(a).getString("tether", "");
        java.util.regex.Matcher times = java.util.regex.Pattern
            .compile("\\|(\\d{13})\\|(\\d{13})\\|false\\|").matcher(saved);
        assertTrue(saved, times.find());
        long back = Tether.CONFIRM_MS + 1000;
        String moved = "|" + (Long.parseLong(times.group(1)) - back) + "|"
            + (Long.parseLong(times.group(2)) - back) + "|false|";
        Inspector.preferences(a).edit().putString("tether",
            saved.replace(times.group(0), moved)).apply();
        new Tethers().onReceive(a, check);
        assertEquals("lontano: un avviso", 1, notices.size());
        String title = notices.getAllNotifications().get(0).extras
            .getCharSequence(android.app.Notification.EXTRA_TITLE).toString();
        assertTrue(title, title.endsWith("ti stai allontanando"));
        Tethers.setWatched(a, key, "", false);
        assertEquals("tolto: anche l'avviso", 0, notices.size());
    }

    private static android.content.Intent acl(String action,
                                              android.bluetooth.BluetoothDevice device) {
        android.content.Intent intent = new android.content.Intent(action);
        intent.putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, device);
        return intent;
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
        Shot.take(a, "t7-tecniche-bluetooth", true);

        RadioRules.WifiNet home = Fake.networks().get(0);
        a.openTech("wifi:" + home.bssid);
        Shot.take(a, "t8-tecniche-rete", true);
    }

    /** La pagina tecnica aperta, senza le risposte vere: nel laboratorio non c'è una rete. */
    private TechPages tecnica(String key, TechPages.Mode mode) throws Exception {
        a.openTech(key, mode);
        Inspector.stopPing();
        TechPages tech = (TechPages) Fake.get(MainActivity.class, "techPages", a);
        Fake.set(TechPages.class, "run", tech, (Integer) Fake.get(TechPages.class, "run", tech) + 1);
        return tech;
    }

    @Test
    public void portePercorsoEPingDiUnaTelecamera() throws Exception {
        apri();
        a.goTo(Section.WIFI);
        a.openDetail(CAMERA);
        Shot.take(a, "t9-scheda-telecamera", true);
        a.openTech(CAMERA);
        Shot.take(a, "ta-tecniche-telecamera", true);

        TechPages tech = tecnica(CAMERA, TechPages.Mode.PORTS);
        tech.onProgress(12, "80 HTTP, dalla risposta");
        tech.onProgress(40, "554 RTSP, dalla risposta");
        // Solo il numero cambia, e spesso: «Interrompi» resta lo stesso, sotto il dito
        View stop = Aiuti.testo(root(), "Interrompi");
        tech.onProgress(55, "554 RTSP, dalla risposta");
        assertSame("«Interrompi» non si rifà a ogni passo", stop, Aiuti.testo(root(), "Interrompi"));
        assertNotNull("la riga dice il passo", Aiuti.testo(root(), "55% · 554 RTSP, dalla risposta"));
        Shot.take(a, "tb-porte-in-corso", false);
        tech.onExamined(Fake.dev("192.168.1.64", "44:19:B6:12:34:56", null, null, 80, 554, 8000));
        assertNotNull("tutte le porte solo se lo chiede", Aiuti.testo(root(), "Tutte le porte"));
        Shot.take(a, "tc-porte", true);

        tech = tecnica(CAMERA, TechPages.Mode.PATH);
        Trace trace = new Trace("192.168.1.64");
        final TechPages page = tech;
        trace.walk(new Trace.Pinger() {
            @Override
            public String ping(String ip, int ttl) {
                if (ttl == 1) {
                    return "From 192.168.1.1: icmp_seq=1 Time to live exceeded";
                }
                return "64 bytes from 192.168.1.64: icmp_seq=1 ttl=63 time=9.12 ms";
            }
        }, new Trace.HopListener() {
            @Override
            public void onHop(Trace.Hop hop) {
                page.onHop(hop);
            }
        });
        tech.onTraced(trace);
        assertNotNull(Aiuti.testo(root(), "C'è un altro router in mezzo: Modem TIM (192.168.1.1)."));
        Shot.take(a, "td-percorso", false);

        tech = tecnica(CAMERA, TechPages.Mode.PING);
        PingPanel ping = (PingPanel) Fake.get(TechPages.class, "ping", tech);
        double[] times = {4.1, 3.6, 5.2, 3.9, 22, 4.4, 3.7, 4.0, 61, 4.8, 3.5, 4.2, 3.9, 8.4, 4.1};
        for (int round = 0; round < 3; round++) {
            for (double ms : times) {
                ping.onAnswer(ms);
            }
        }
        assertNotNull(Aiuti.testo(root(), "Risponde"));
        Shot.take(a, "te-ping", false);
        for (int lost = 0; lost < 4; lost++) {
            ping.onAnswer(-1);
        }
        assertNotNull("la spina staccata si vede", Aiuti.testo(root(), "Ha smesso di rispondere"));
        Shot.take(a, "tf-ping-smette", false);
    }

    @Test
    public void bloccaSospendiETogli() throws Exception {
        apri();
        a.goTo(Section.WIFI);
        a.openDetail(CAMERA);
        Aiuti.tocca(Aiuti.testo(root(), "Blocca dal router"));
        assertNotNull("prima le prove",
            Aiuti.testo(root(), "Prima le prove: fotografala com'è. Chi la guarda può accorgersi che "
                + "si è staccata."));
        assertNotNull("l'indirizzo da cercare", Aiuti.testo(root(), "44:19:B6:12:34:56"));
        assertNotNull("lo fa la persona", Aiuti.testo(root(), "Apri il router"));
        Shot.take(a, "tg-blocca", true);
        // Con la marca riconosciuta, i suoi passi; se si fa da un'app la pagina resta in secondo piano
        NetworkScanner.Device router =
            DevicePages.routerOf(Inspector.census(a), Inspector.shownNet(a));
        router.offerName("FRITZ!Box 7590", 9);
        a.render();
        assertNotNull(Aiuti.testo(root(), "Con FRITZ!Box di solito si fa così"));
        Shot.take(a, "th-blocca-fritz", true);
        router.offerName("Vodafone Station", 10);
        a.openDetail("mac:D8:1F:12:60:3B:20");
        Aiuti.tocca(Aiuti.testo(root(), "Sospendi Internet"));
        assertNotNull(Aiuti.testo(root(), "Con Vodafone Station di solito si fa così"));
        Shot.take(a, "ti-sospendi-app", true);

        // In rete: non si toglie, perché tornerebbe e un sospetto non deve sparire per un tocco
        a.openDetail(CAMERA);
        Aiuti.tocca(Aiuti.testo(root(), "Togli dall'elenco"));
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE)
            .performClick();
        assertNotNull(Inspector.census(a).entry(Inspector.shownNet(a), CAMERA));
        // Andata via: si toglie, e la scheda si chiude
        a.openDetail(PRINTER);
        Aiuti.tocca(Aiuti.testo(root(), "Togli dall'elenco"));
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull("non è più in elenco", Inspector.census(a).entry(Inspector.shownNet(a), PRINTER));
        assertNull("la sua scheda è chiusa", Aiuti.testo(root(), "Brother HL-L2350DW"));
    }

    /**
     * Sotto le porte, che cosa si può aprire: la pagina e la sua analisi per tutti, lo schermo
     * VNC solo dopo «Lo conosco», il desktop remoto con un'altra app, l'indirizzo per il resto.
     * Le immagini tj, tk e tl si guardano.
     */
    @Test
    public void serviziDiUnaPorta() throws Exception {
        apri();
        a.goTo(Section.WIFI);
        NetworkScanner.Device pc = Fake.dev("192.168.1.90", "30:05:5C:18:44:30", null, null,
            80, 5900, 3389, 22);
        List<Ports.Open> open = new ArrayList<Ports.Open>();
        open.add(porta(80, "HTTP", true));
        open.add(porta(5900, "VNC", true));
        open.add(porta(3389, "RDP", false));
        open.add(porta(22, "SSH", true));
        pc.setServices(open);

        TechPages tech = tecnica(PRINTER, TechPages.Mode.PORTS);
        tech.onExamined(pc);
        assertNotNull("la pagina si apre per tutti", Aiuti.testo(root(), "Apri la pagina"));
        assertNotNull("VNC chiede «Lo conosco»", parte(root(),
            "Lo apro solo per un apparecchio tuo"));
        assertNull("niente schermo per un altro", Aiuti.testo(root(),
            "Guarda e usa lo schermo (VNC)"));
        assertNotNull("desktop remoto", Aiuti.testo(root(), "Desktop remoto, con un'altra app"));
        assertNotNull("SSH: solo l'indirizzo", Aiuti.testo(root(), "Copia l'indirizzo"));
        Shot.take(a, "tj-servizi", true);

        // Una richiesta: nel laboratorio non c'è Wi-Fi, e lo dice
        Aiuti.tocca(Aiuti.testo(root(), "Analizza HTTP"));
        for (int i = 0; i < 100 && parte(root(), "non è nella rete") == null; i++) {
            Thread.sleep(20);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
        }
        assertNotNull("senza la rete dell'apparecchio non chiede", parte(root(),
            "non è nella rete di questo apparecchio"));

        Inspector.setKnown(a, PRINTER, "PC dello studio", Symbol.COMPUTER);
        tech = tecnica(PRINTER, TechPages.Mode.PORTS);
        tech.onExamined(pc);
        Shot.take(a, "tk-servizi-miei", true);
        Aiuti.tocca(Aiuti.testo(root(), "Guarda e usa lo schermo (VNC)"));
        android.content.Intent opened = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("lo schermo si apre", opened);
        VncActivity vnc = Robolectric.buildActivity(VncActivity.class, opened).setup().get();
        assertNotNull("la password la scrive la persona", Aiuti.testo(
            vnc.getWindow().getDecorView(), "Password VNC (vuota se non serve)"));
        Shot.take(vnc, "tl-vnc", false);

        // Wake-on-LAN nella scheda di ciò che è suo; nel laboratorio non c'è Wi-Fi: non parte
        a.openDetail(PRINTER);
        View wake = Aiuti.testo(root(), "Accendi (Wake-on-LAN)");
        assertNotNull("accendi, per un apparecchio suo", wake);
        Shot.take(a, "tm-accendi", true);
        Aiuti.tocca(wake);
        assertEquals("fuori dalla sua rete non manda nulla",
            a.getString(R.string.dev_wake_failed),
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    private static Ports.Open porta(int port, String protocol, boolean answered) {
        Ports.Open open = new Ports.Open(port, false);
        open.protocol = protocol;
        if (answered) {
            open.how = Ports.How.ANSWER;
        }
        return open;
    }

    /** Il primo testo che contiene part, o null. */
    private static View parte(View view, String part) {
        if (view instanceof android.widget.TextView
                && ((android.widget.TextView) view).getText().toString().contains(part)) {
            return view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = parte(group.getChildAt(i), part);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
