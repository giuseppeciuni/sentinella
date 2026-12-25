package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

/**
 * Le sezioni Bluetooth e Tracker: pochi apparecchi, tanti, sospetti, tracker presenti e no, un
 * tracker che segue, nessuno, senza permesso, Bluetooth spento, grafica tecnica, schermo stretto
 * e inglese. Protegge due comportamenti: le righe non scappano da sotto il dito mentre i segnali
 * cambiano, e un tracker visto in più posti sta in cima e lo dice. Le immagini r*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RadioLab {

    private static final long MIN = 60000L;

    private MainActivity a;

    private void apri(boolean technical) throws Exception {
        Aiuti.prepara();
        Fake.set(Inspector.class, "lastOutcome", null, null);
        Fake.set(TrackerPages.class, "markedAt", null, 0L);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        if (technical) {
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        }
    }

    private static RadioRules.BleDevice ble(String addr, String name, int rssi, int company) {
        return Fake.ble(addr, name, rssi, null, 0, company);
    }

    private static RadioRules.BleDevice airtag(String addr, int rssi, boolean away) {
        int length = 2;
        if (away) {
            length = 0x19;
        }
        return Fake.ble(addr, "", rssi, Fake.apple(length, 0x10), 0, 0x4C);
    }

    /** Tanti apparecchi, nessun tracker. */
    private static List<RadioRules.BleDevice> tanti() {
        List<RadioRules.BleDevice> b = new ArrayList<RadioRules.BleDevice>();
        b.add(ble("D1:00:00:00:00:01", "Galaxy Watch6", -58, 0x75));
        b.add(ble("D1:00:00:00:00:02", "JBL Flip 6", -66, 0x57));
        b.add(ble("D1:00:00:00:00:03", "", -72, 0x06));
        b.add(ble("D1:00:00:00:00:04", "[TV] Samsung 7 Series", -61, 0x75));
        b.add(ble("D1:00:00:00:00:05", "", -88, 0));
        b.add(ble("D1:00:00:00:00:06", "Mi Smart Band 8", -79, 0x38F));
        b.add(ble("D1:00:00:00:00:07", "Bose QC45", -83, 0x9E));
        b.add(ble("D1:00:00:00:00:08", "", -91, 0x4C));
        b.add(ble("D1:00:00:00:00:09", "Hue lightstrip", -69, 0x60F));
        b.add(ble("D1:00:00:00:00:0A", "LE-Bose Home Speaker", -77, 0x9E));
        b.add(ble("D1:00:00:00:00:0B", "", -95, 0));
        b.add(ble("D1:00:00:00:00:0C", "Pixel Buds Pro", -74, 0xE0));
        return b;
    }

    /** Due che vanno guardati, qualche altro e due tracker. */
    private static List<RadioRules.BleDevice> sospetti() {
        List<RadioRules.BleDevice> b = new ArrayList<RadioRules.BleDevice>();
        b.add(ble("D2:00:00:00:00:01", "MV12345678", -64, 0));
        b.add(ble("D2:00:00:00:00:02", "", -71, 0x0E25));
        b.add(ble("D2:00:00:00:00:03", "Galaxy Watch6", -55, 0x75));
        b.add(ble("D2:00:00:00:00:04", "JBL Flip 6", -80, 0x57));
        b.add(airtag("D2:00:00:00:00:05", -60, true));
        b.add(Fake.ble("D2:00:00:00:00:06", "", -77, null, 0xFD5A, 0));
        return b;
    }

    /** Un esito con questi apparecchi e questo registro, come dopo «Cerca tracker adesso». */
    private void esito(List<RadioRules.BleDevice> bluetooth, RadioRules.TrackerLog log,
                       long ago) throws Exception {
        Verdict.Input in = new Verdict.Input();
        in.bluetooth = bluetooth;
        in.trackerLog = log;
        Inspector.Outcome o = new Inspector.Outcome();
        o.input = in;
        o.verdict = Verdict.build(in);
        o.time = System.currentTimeMillis() - ago;
        Fake.set(Inspector.class, "lastOutcome", null, o);
        Inspector.preferences(a).edit().putString("tracker_log", log.serialize()).commit();
    }

    /** Un AirTag lontano dal proprietario visto qui e in un altro posto mezz'ora prima. */
    private static RadioRules.TrackerLog segue(RadioRules.BleDevice tag) {
        RadioRules.TrackerLog log = new RadioRules.TrackerLog();
        long now = System.currentTimeMillis();
        int first = log.resolvePlace(java.util.Arrays.asList("AA:00:00:00:00:01"));
        log.record(tag, first, now - 45 * MIN);
        int second = log.resolvePlace(java.util.Arrays.asList("BB:00:00:00:00:02"));
        log.record(tag, second, now - 20 * MIN);
        log.record(tag, second, now - MIN);
        return log;
    }

    /** Come se la pagina fosse stata chiusa e riaperta: l'ordine riparte. */
    private void daCapo() throws Exception {
        Fake.set(BluetoothPages.class, "touched", Fake.get(MainActivity.class, "bluetoothPages",
            a), -BluetoothPages.CLOSED_MS);
    }

    private void foto(String name) throws Exception {
        Shot.take(a, name, false);
        Shot.take(a, name + "-tutta", true);
    }

    /** I testi della pagina, nell'ordine in cui si leggono. */
    private List<String> testi() {
        List<String> out = new ArrayList<String>();
        raccogli(a.root(), out);
        return out;
    }

    private static void raccogli(View view, List<String> out) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (view instanceof TextView) {
            out.add(((TextView) view).getText().toString());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                raccogli(group.getChildAt(i), out);
            }
        }
    }

    /** Posizione del nome nella lista sotto il radar (l'ultima volta che compare). */
    private int posto(String nome) {
        return testi().lastIndexOf(nome);
    }

    // ---------------------------------------------------------------- Bluetooth

    @Test public void bluetooth() throws Exception {
        apri(false);
        a.goTo(Section.BLUETOOTH);
        foto("r1-ascolto");
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        foto("r2-pochi");
        daCapo();
        Aiuti.senti(a, Fake.networks(), tanti());
        foto("r3-tanti");
        daCapo();
        Aiuti.senti(a, Fake.networks(), sospetti());
        foto("r4-sospetti");
        View riga = Aiuti.testo(a.root(), "2 tracker nei paraggi");
        assertNotNull("la riga che porta ai tracker", riga);
        Aiuti.senti(a, Fake.networks(), new ArrayList<RadioRules.BleDevice>());
        daCapo();
        Aiuti.senti(a, Fake.networks(), new ArrayList<RadioRules.BleDevice>());
        foto("r5-nessuno");
        assertNotNull(Aiuti.testo(a.root(), "Non sento apparecchi Bluetooth adesso."));
    }

    /** Mentre la pagina è aperta l'ordine non cambia: i nuovi in fondo, chi tace sbiadisce. */
    /** «Leggi con l'NFC»: dalla sezione Tracker, con l'NFC acceso spiega come leggere. */
    @Test public void nfc() throws Exception {
        // Android ricorda la prima risposta sull'NFC: l'NFC finto va messo prima di aprire l'app
        org.robolectric.shadows.ShadowNfcAdapter.setNfcHardwareExists(true);
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager())
            .setSystemFeature(PackageManager.FEATURE_NFC, true);
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(RuntimeEnvironment.getApplication());
        assertNotNull("l'NFC finto", adapter);
        Shadows.shadowOf(adapter).setEnabled(true);
        apri(false);
        a.goTo(Section.TRACKERS);
        Aiuti.tocca(Aiuti.testo(a.root(), "Leggi con l'NFC"));
        assertEquals("nfc", a.currentPage());
        assertNotNull("acceso", Aiuti.testo(a.root(), "L'NFC è acceso"));
        assertNotNull("come si legge", Aiuti.testo(a.root(), "Leggi un tracker o un'etichetta"));
        foto("rf-nfc");
    }

    @Test public void righeFerme() throws Exception {
        apri(false);
        a.goTo(Section.BLUETOOTH);
        List<RadioRules.BleDevice> prima = new ArrayList<RadioRules.BleDevice>();
        prima.add(ble("D3:00:00:00:00:01", "Uno Watch", -60, 0x75));
        prima.add(ble("D3:00:00:00:00:02", "Due Speaker", -70, 0x57));
        prima.add(ble("D3:00:00:00:00:03", "Tre Band", -80, 0x38F));
        Aiuti.senti(a, null, prima);
        assertTrue(posto("Uno Watch") < posto("Due Speaker"));
        assertTrue(posto("Due Speaker") < posto("Tre Band"));
        List<RadioRules.BleDevice> dopo = new ArrayList<RadioRules.BleDevice>();
        dopo.add(ble("D3:00:00:00:00:03", "Tre Band", -50, 0x38F));
        dopo.add(ble("D3:00:00:00:00:01", "Uno Watch", -85, 0x75));
        dopo.add(ble("D3:00:00:00:00:04", "Quattro Buds", -40, 0xE0));
        Aiuti.senti(a, null, dopo);
        foto("r6-ferme");
        assertTrue("l'ordine resta", posto("Uno Watch") < posto("Due Speaker"));
        assertTrue(posto("Due Speaker") < posto("Tre Band"));
        assertTrue("il nuovo in fondo", posto("Tre Band") < posto("Quattro Buds"));
        assertTrue("chi tace resta, sbiadito", posto("Due Speaker") > 0
            && testi().toString().contains("sentito poco fa"));
        // Un nome da telecamera che arriva dopo sale fra quelli da guardare
        dopo.set(1, ble("D3:00:00:00:00:01", "ipcam-uno", -85, 0));
        Aiuti.senti(a, null, dopo);
        assertTrue(posto("Da guardare") < posto("ipcam-uno"));
        assertTrue(posto("ipcam-uno") < posto("Tre Band"));
    }

    /**
     * Scelte del proprietario (dicembre 2026): ogni 4 s il più vicino sale in cima, mai con il
     * dito sullo schermo né per 3 s dopo; i tentativi di collegarsi si vedono nella riga.
     */
    @Test public void vicinanzaETentativi() throws Exception {
        Attempts.clear();
        apri(false);
        a.goTo(Section.BLUETOOTH);
        List<RadioRules.BleDevice> prima = new ArrayList<RadioRules.BleDevice>();
        prima.add(ble("D3:00:00:00:00:01", "Uno Watch", -80, 0x75));
        prima.add(ble("D3:00:00:00:00:02", "Due Speaker", -70, 0x57));
        prima.add(ble("D3:00:00:00:00:03", "Tre Band", -60, 0x38F));
        Aiuti.senti(a, null, prima);
        assertTrue("dal più vicino", posto("Tre Band") < posto("Due Speaker"));
        assertTrue(posto("Due Speaker") < posto("Uno Watch"));
        // Uno si avvicina: dopo 4 s sale in cima
        prima.set(0, ble("D3:00:00:00:00:01", "Uno Watch", -45, 0x75));
        ShadowSystemClock.advanceBy(Duration.ofMillis(BluetoothPages.REORDER_MS));
        Aiuti.senti(a, null, prima);
        assertTrue("il più vicino sale", posto("Uno Watch") < posto("Tre Band"));
        // Con il dito sullo schermo l'ordine non si muove, nemmeno dopo 4 s
        long t = android.os.SystemClock.uptimeMillis();
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 10f, 10f, 0));
        prima.set(1, ble("D3:00:00:00:00:02", "Due Speaker", -40, 0x57));
        ShadowSystemClock.advanceBy(Duration.ofMillis(BluetoothPages.REORDER_MS));
        Aiuti.senti(a, null, prima);
        assertTrue("fermo sotto il dito", posto("Uno Watch") < posto("Due Speaker"));
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, 10f, 10f, 0));
        ShadowSystemClock.advanceBy(Duration.ofMillis(BluetoothPages.HOLD_MS - 1000));
        Aiuti.senti(a, null, prima);
        assertTrue("fermo subito dopo", posto("Uno Watch") < posto("Due Speaker"));
        ShadowSystemClock.advanceBy(Duration.ofMillis(1000));
        Aiuti.senti(a, null, prima);
        assertTrue("poi si riordina", posto("Due Speaker") < posto("Uno Watch"));
        // Un beacon dice che cos'è, e che non è un tracker
        RadioRules.BleDevice beacon = ble("C0:00:00:00:00:07", "", -75, 0);
        beacon.beacon = RadioRules.beaconOf(new byte[] {0x05, 0x16, (byte) 0xAA, (byte) 0xFE,
            0x20, 0x00});
        prima.add(beacon);
        Aiuti.senti(a, null, prima);
        assertNotNull("il beacon", Aiuti.testo(a.root(), "fermo, non è un tracker · nei paraggi"));
        prima.remove(beacon);
        // I tentativi: verde riuscito, rosso con il motivo, grigio in corso
        Attempts.done("ble:D3:00:00:00:00:01", Attempts.Kind.PAIR);
        Attempts.failed("ble:D3:00:00:00:00:02", Attempts.Kind.REMOTE, Attempts.Why.NO_ANSWER);
        Attempts.trying("ble:D3:00:00:00:00:03", Attempts.Kind.READ);
        Aiuti.senti(a, null, prima);
        foto("rc-tentativi");
        assertNotNull(Aiuti.testo(a.root(), "Accoppia: riuscito"));
        assertNotNull(Aiuti.testo(a.root(), "Telecomando: non riuscito · non ha risposto"));
        assertNotNull(Aiuti.testo(a.root(), "Chiedi all'apparecchio: in corso"));
        // Nella scheda di un tracker «Fallo suonare» sta subito sotto «Localizza»
        RadioRules.BleDevice tag = airtag("D4:00:00:00:00:01", -62, true);
        List<RadioRules.BleDevice> trovati = new ArrayList<RadioRules.BleDevice>();
        trovati.add(tag);
        esito(trovati, segue(tag), MIN);
        Aiuti.senti(a, null, trovati);
        Attempts.failed("ble:D4:00:00:00:00:01", Attempts.Kind.RING, Attempts.Why.NOT_HEARD);
        a.openDetail("ble:D4:00:00:00:00:01");
        foto("rd-scheda-suono");
        List<String> scheda = testi();
        int suona = scheda.indexOf(a.getString(R.string.ring_button));
        assertTrue("c'è «Fallo suonare»", suona >= 0);
        int fare = scheda.indexOf(a.getString(R.string.dev_what_to_do));
        assertTrue("prima di «Che cosa fare»", fare < 0 || suona < fare);
        a.goTo(Section.TRACKERS);
        Aiuti.senti(a, null, trovati);
        foto("re-tracker-tentativo");
        assertNotNull(Aiuti.testo(a.root(), "Fallo suonare: non riuscito · adesso non si sente"));
        Attempts.clear();
    }

    /**
     * Il Bluetooth classico, chiesto dal proprietario: la ricerca parte dal pulsante, Android le
     * manda gli apparecchi come al telefono, un microfono dichiarato diventa da verificare ed
     * entra nell'esito e nello storico, le cuffie restano cuffie.
     */
    @Test public void classico() throws Exception {
        try {
            cercaClassico();
        } finally {
            // Le altre prove girano nella stessa JVM: il microfono finto non deve restare
            Fake.set(Inspector.class, "classic", null, new ArrayList<RadioRules.BleDevice>());
            Fake.set(Inspector.class, "classicAt", null, 0L);
            Fake.set(Inspector.class, "lastOutcome", null, null);
        }
    }

    private void cercaClassico() throws Exception {
        apri(false);
        Fake.set(Inspector.class, "classic", null, new ArrayList<RadioRules.BleDevice>());
        Fake.set(Inspector.class, "classicAt", null, 0L);
        Timeline timeline = new Timeline();
        Fake.set(Inspector.class, "timeline", null, timeline);
        esito(tanti(), new RadioRules.TrackerLog(), MIN);
        a.goTo(Section.BLUETOOTH);
        Aiuti.senti(a, Fake.networks(), tanti());
        Aiuti.tocca(Aiuti.testo(a.root(), a.getString(R.string.radio_classic_search)));
        assertNotNull("sta cercando", Aiuti.testo(a.root(),
            a.getString(R.string.radio_classic_running)));
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        trovato(adapter, "AA:BB:CC:00:00:01", "BT-REC 01", 0x0410, -61);
        trovato(adapter, "AA:BB:CC:00:00:02", "Cuffie Sony", 0x0404, -70);
        trovato(adapter, "AA:BB:CC:00:00:01", "", 0x0410, -55);
        // Android la chiude da sé; qui arriva prima il limite di 15 secondi
        org.robolectric.shadows.ShadowLooper.idleMainLooper(ClassicSearch.MAX_MS + 1000,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        foto("rb-classico");
        assertNotNull("il microfono, con il suo nome", Aiuti.testo(a.root(), "BT-REC 01"));
        assertTrue("dice perché", testi().toString().contains("Si dichiara microfono · "));
        assertTrue("fra quelli da guardare, con l'ora della ricerca e non del controllo",
            testi().toString().contains("Bluetooth classico, ricerca di oggi alle"));
        assertNotNull("le cuffie", Aiuti.testo(a.root(), "Cuffie Sony"));
        assertEquals("una riga per apparecchio", 2, Inspector.recentClassic().size());
        assertEquals("il segnale più forte", -55, Inspector.recentClassic().get(0).rssi);
        Verdict.Finding voce = BluetoothPages.findingOf("ble:AA:BB:CC:00:00:01");
        assertNotNull("il microfono entra nell'esito", voce);
        assertEquals("da verificare, senza Localizza", "WARN|", voce.level + "|" + voce.signal);
        assertNull("le cuffie no", BluetoothPages.findingOf("ble:AA:BB:CC:00:00:02"));
        assertEquals("nello storico", 2, timeline.size());
        a.goTo(Section.CHECK);
        a.goTo(Section.BLUETOOTH);
        assertNotNull("ritornando, l'ultima ricerca è ancora lì",
            Aiuti.testo(a.root(), "BT-REC 01"));
    }

    private void trovato(BluetoothAdapter adapter, String address, String name, int kind,
                         int rssi) throws Exception {
        android.content.Intent found = new android.content.Intent(
            android.bluetooth.BluetoothDevice.ACTION_FOUND);
        found.putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE,
            adapter.getRemoteDevice(address));
        found.putExtra(android.bluetooth.BluetoothDevice.EXTRA_NAME, name);
        found.putExtra(android.bluetooth.BluetoothDevice.EXTRA_RSSI, (short) rssi);
        java.lang.reflect.Constructor<android.bluetooth.BluetoothClass> make =
            android.bluetooth.BluetoothClass.class.getDeclaredConstructor(int.class);
        make.setAccessible(true);
        found.putExtra(android.bluetooth.BluetoothDevice.EXTRA_CLASS, make.newInstance(kind));
        a.sendBroadcast(found);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
    }

    // ---------------------------------------------------------------- Tracker

    @Test public void tracker() throws Exception {
        apri(false);
        a.goTo(Section.TRACKERS);
        Aiuti.senti(a, Fake.networks(), tanti());
        foto("r7-tracker-nessuno");
        assertNotNull(Aiuti.testo(a.root(), "Non sento tracker adesso."));
        esito(tanti(), new RadioRules.TrackerLog(), 3 * MIN);
        a.render();
        foto("r8-tracker-ricerca-vuota");
        RadioRules.BleDevice tag = airtag("D4:00:00:00:00:01", -62, true);
        List<RadioRules.BleDevice> trovati = sospetti();
        trovati.add(tag);
        trovati.add(airtag("D4:00:00:00:00:02", -80, false));
        esito(trovati, segue(tag), 2 * MIN);
        a.goTo(Section.TRACKERS);
        // Adesso si sente l'AirTag che segue e un tracker nuovo; lo SmartTag della ricerca tace
        List<RadioRules.BleDevice> ora = new ArrayList<RadioRules.BleDevice>();
        ora.add(airtag("D4:00:00:00:00:01", -58, true));
        ora.add(airtag("D2:00:00:00:00:05", -66, true));
        ora.add(Fake.ble("D4:00:00:00:00:09", "", -73, null, 0xFD5A, 0));
        Aiuti.senti(a, Fake.networks(), ora);
        foto("r9-tracker-segue");
        String segue = "visto in 2 posti · lontano dal proprietario · nella stanza";
        assertNotNull("chi segue lo dice", Aiuti.testo(a.root(), segue));
        List<String> testi = testi();
        assertTrue("chi segue sta in cima", testi.indexOf(segue) < testi.indexOf("Altri tracker"));
        assertNotNull("due righe dello stesso tipo possono essere lo stesso tracker",
            Aiuti.testo(a.root(), a.getString(R.string.radio_same_maybe)));
        Aiuti.tocca(Aiuti.testo(a.root(), "Sono in un altro posto"));
        assertNotNull(Aiuti.testo(a.root(),
            "Segnato: la prossima ricerca conta come un posto nuovo"));
    }

    @Test public void senzaPermesso() throws Exception {
        apri(false);
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
        a.goTo(Section.BLUETOOTH);
        foto("ra-permesso-bluetooth");
        a.goTo(Section.TRACKERS);
        foto("ra-permesso-tracker");
    }

    private void giro(String prefix) throws Exception {
        RadioRules.BleDevice tag = airtag("D4:00:00:00:00:01", -62, true);
        List<RadioRules.BleDevice> trovati = sospetti();
        trovati.add(tag);
        esito(trovati, segue(tag), 2 * MIN);
        a.goTo(Section.BLUETOOTH);
        Aiuti.senti(a, Fake.networks(), trovati);
        foto(prefix + "-bluetooth");
        a.goTo(Section.TRACKERS);
        Aiuti.senti(a, Fake.networks(), trovati);
        foto(prefix + "-tracker");
    }

}
