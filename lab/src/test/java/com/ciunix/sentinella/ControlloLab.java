package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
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
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

/**
 * La sezione Controllo in ogni suo stato, la pagina del controllo continuo e le Impostazioni.
 * Protegge: l'esito detto con le parole del motore, gli stessi numeri della barra laterale, le
 * prime due schede visibili sotto il pannello, la versione letta dal pacchetto. Il resto si
 * guarda nelle immagini c* di build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ControlloLab {

    private MainActivity a;
    private ActivityController<MainActivity> c;

    private void apri() throws Exception {
        c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
    }

    /** Niente dai giri di prima: la classe statica di Inspector resta fra una prova e l'altra. */
    private static void vuoto() throws Exception {
        Aiuti.prepara();
        Fake.set(Inspector.class, "lastOutcome", null, null);
        Fake.set(Inspector.class, "census", null, null);
        Fake.set(Inspector.class, "shownCensus", null, null);
        Fake.set(Inspector.class, "running", null, false);
    }

    /** Un esito costruito dal motore vero: chi in rete (sigle di Fake.scan), reti, Bluetooth. */
    private Inspector.Outcome esito(String who, List<RadioRules.WifiNet> nets,
                                    List<RadioRules.BleDevice> ble) throws Exception {
        long now = System.currentTimeMillis();
        Census census = new Census();
        Verdict.Input in = new Verdict.Input();
        NetworkScanner.Result scan = null;
        if (who != null) {
            scan = Fake.scan(who);
            census.record("Casa Vacanze Mare", "192.168.1.1", scan, true, now - 2 * Fake.MIN);
            census.setKnown("mac:10:20:30:00:00:01", "Modem TIM", Symbol.ROUTER);
            census.setKnown("mac:9E:22:71:40:5D:11", "iPhone di Anna", Symbol.PHONE);
            in.networkName = "Casa Vacanze Mare";
            in.networkKey = "Casa Vacanze Mare|192.168.1.1|10:20:30:00:00:01";
            in.connectedCapabilities = "[WPA2-PSK-CCMP][ESS]";
        }
        Fake.set(Inspector.class, "census", null, census);
        Fake.set(Inspector.class, "shownCensus", null, census.copy());
        in.scan = scan; in.networks = nets; in.bluetooth = ble;
        in.trackerLog = new RadioRules.TrackerLog(); in.census = census; in.trusted = census.knownKeys();
        Inspector.Outcome o = new Inspector.Outcome();
        o.input = in; o.verdict = Verdict.build(in); o.time = now - 2 * Fake.MIN;
        o.wifiConnected = who != null; o.bluetoothOff = ble == null;
        o.networkKey = "Casa Vacanze Mare|192.168.1.1";
        Fake.set(Inspector.class, "lastOutcome", null, o);
        return o;
    }

    private static List<RadioRules.BleDevice> soloTelefoni() {
        List<RadioRules.BleDevice> b = new ArrayList<RadioRules.BleDevice>();
        b.add(Fake.ble("C1:00:00:00:00:02", "Galaxy Watch6", -70, null, 0, 0x75));
        b.add(Fake.ble("C1:00:00:00:00:03", "", -81, null, 0, 0));
        return b;
    }

    private void foto(String name) throws Exception {
        a.goTo(Section.CHECK);
        Shot.take(a, name, false);
        // Lo scatto lungo allungherebbe la barra laterale: si scorre la pagina fino in fondo
        android.widget.ScrollView scroll = (android.widget.ScrollView) Fake.get(MainActivity.class, "scroll", a);
        scroll.scrollTo(0, 100000);
        Shot.take(a, name + "-giu", false);
        scroll.scrollTo(0, 0);
    }

    /** Il riquadro toccabile dentro la pagina (non nella barra) che comincia con start. */
    private View nellaPagina(String start) {
        return Aiuti.descritta(a.root(), start);
    }

    private int fondo(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[1] + view.getHeight();
    }

    /**
     * Un controllo che finisce mentre l'app è nascosta (lo schermo si spegne: dura un minuto) non
     * lascia la barra a metà: il controllo dopo parte da zero. Segnalato dal proprietario.
     */
    @Test public void nuovoControlloDaZero() throws Exception {
        vuoto();
        apri();
        esito("rcetai", Fake.networks(), Fake.bluetooth());
        Fake.set(Inspector.class, "running", null, true);
        a.render();
        Inspector.Watcher w = (Inspector.Watcher) Fake.get(MainActivity.class, "watcher", a);
        w.onProgress(90, "Cerco tracker e dispositivi Bluetooth");
        c.pause().stop();
        Fake.set(Inspector.class, "running", null, false);
        c.start().resume();
        ProgressBar bar;
        boolean old;
        // Il controllo vero aspetta il suo turno, come dietro a uno del controllo continuo: qui,
        // senza Wi-Fi, finirebbe prima che la pagina si disegni
        synchronized (Fake.get(Inspector.class, "SCAN_LOCK", null)) {
            a.startCheck(Inspector.MODE_FULL);
            bar = (ProgressBar) Fake.get(MainActivity.class, "progressBar", a);
            old = Aiuti.testo(a.root(), "Cerco tracker e dispositivi Bluetooth") != null;
        }
        for (int i = 0; i < 1200 && Inspector.isRunning(); i++) {
            Inspector.cancel();
            Thread.sleep(50);
            ShadowLooper.idleMainLooper();
        }
        assertNotNull("si vede la barra", bar);
        assertEquals("la nuova parte da zero", 0, bar.getProgress());
        assertFalse("senza le parole del controllo di prima", old);
    }

    /**
     * Il controllo dei soli tracker (sezione Tracker) parte da zero e avanza mentre ascolta il
     * Bluetooth: saltava al 90% e restava fermo i dieci secondi dell'ascolto. Segnalato dal
     * proprietario.
     */
    @Test public void trackerDaZero() throws Exception {
        vuoto();
        List<Integer> seen = new ArrayList<>();
        List<String> said = new ArrayList<>();
        Inspector.setWatcher(new Inspector.Watcher() {
            @Override public void onProgress(int percent, String message) {
                seen.add(percent);
                said.add(message);
            }
            @Override public void onFinished(Inspector.Outcome outcome) { }
        });
        try {
            assertTrue(Inspector.startCheck(RuntimeEnvironment.getApplication(),
                Inspector.MODE_TRACKERS));
            for (int i = 0; i < 400 && Inspector.isRunning(); i++) {
                Thread.sleep(50);
            }
            // Qui l'orologio di Android corre finto e l'ascolto finisce subito: i suoi annunci
            // aspettano il thread grafico, che li consegna solo a controllo in corso
            Fake.set(Inspector.class, "manualPending", null, true);
            ShadowLooper.idleMainLooper();
        } finally {
            Fake.set(Inspector.class, "manualPending", null, false);
            Inspector.setWatcher(null);
        }
        assertFalse("si sente qualcosa", seen.isEmpty());
        assertEquals("parte da zero: " + seen, 0, (int) seen.get(0));
        assertEquals("Cerco tracker e dispositivi Bluetooth", said.get(0));
        assertTrue("avanza a piccoli passi: " + seen, seen.size() > 20);
        for (int i = 1; i < seen.size(); i++) {
            assertTrue("solo avanti: " + seen, seen.get(i) > seen.get(i - 1));
        }
        assertEquals("arriva in fondo", 100, (int) seen.get(seen.size() - 1));
    }

    /**
     * Lo storico, chiesto dal proprietario: «5 minuti fa c'era un tracker o un telefonino», poi
     * diviso per rete. Ciò che la radio consegna all'ascolto comune finisce nella pagina e nel
     * file; un tracker sentito in albergo e a casa va in cima, e la scheda del Controllo lo dice;
     * dentro una rete i filtri lasciano solo i tracker o solo la rete; «Cancella lo storico di
     * questa rete» toglie solo quella, «Cancella lo storico» i Bluetooth di tutte.
     */
    @Test public void storico() throws Exception {
        vuoto();
        apri();
        Fake.install(a);
        Timeline timeline = new Timeline();
        Fake.set(Inspector.class, "timeline", null, timeline);
        Fake.set(Inspector.class, "place", null, null);
        long now = System.currentTimeMillis();
        Timeline.Place casa = new Timeline.Place("Casa Vacanze Mare", "192.168.1.1",
            "10:20:30:00:00:01");
        Timeline.Place hotel = new Timeline.Place("Hotel Centrale", "10.0.0.1", "");
        // Ieri in albergo e tre ore fa a casa lo stesso tracker lontano dal suo proprietario
        RadioRules.BleDevice away = Fake.ble("C1:00:00:00:00:09", "", -66, null, 0xFD5A, 0);
        away.tracker = new RadioRules.Tracker(away.tracker.type, RadioRules.OwnerState.SEPARATED);
        away.seenAt = 1000;
        timeline.heard(Arrays.asList(away), hotel, now - 20 * Fake.HOUR, 1000);
        timeline.heard(Arrays.asList(away), casa, now - 3 * Fake.HOUR, 1000);
        RadioRules.BleDevice phone = Fake.ble("C1:00:00:00:00:0A", "Pixel 8", -74, null, 0, 0xE0);
        phone.seenAt = 1000;
        timeline.heard(Arrays.asList(phone), casa, now - 40 * Fake.MIN, 1000);

        // La radio parla a Signals come nell'app: il gestore che LiveSignals chiama ogni secondo
        a.goTo(Section.BLUETOOTH);
        Signals signals = a.signals();
        signals.live().stop();
        LiveSignals.Listener radio =
            (LiveSignals.Listener) Fake.get(LiveSignals.class, "listener", signals.live());
        radio.onSignals(Fake.networks(), Fake.bluetooth());
        assertEquals("l'ascolto dal vivo finisce nello storico", 8, timeline.size());
        Timeline.Place live = Inspector.currentPlace(a, true);

        a.goTo(Section.CHECK);
        View card = nellaPagina(a.getString(R.string.hist_title) + ", ");
        assertNotNull("la scheda dello storico", card);
        assertTrue("dice del tracker che forse segue: " + card.getContentDescription(),
            card.getContentDescription().toString()
                .endsWith(a.getString(R.string.hist_card_follow)));
        foto("c11-storico-scheda");
        Aiuti.tocca(nellaPagina(a.getString(R.string.hist_title) + ", "));
        Shot.take(a, "c12-storico", true);
        assertNotNull("in cima il tracker sentito in due reti", contiene(a.root(),
            "«Casa Vacanze Mare» e «Hotel Centrale»"));
        assertNotNull("la scheda di casa", nellaPagina("Casa Vacanze Mare, "));
        assertNotNull("la scheda dell'albergo", nellaPagina("Hotel Centrale, "));
        assertNull("le righe stanno dentro le reti", Aiuti.testo(a.root(), "Pixel 8"));

        Aiuti.tocca(nellaPagina("Casa Vacanze Mare, "));
        Shot.take(a, "c13-storico-rete", true);
        assertNotNull("il telefono di prima", Aiuti.testo(a.root(), "Pixel 8"));
        assertNotNull("quanto tempo fa", contiene(a.root(), "· 40 min fa"));
        assertNotNull("chi entra in rete", Aiuti.testo(a.root(), a.getString(R.string.history_joins)));
        assertNotNull("l'allarme anche qui", contiene(a.root(), "«Hotel Centrale»"));

        Aiuti.tocca(nellaPagina(a.getString(R.string.hist_trackers_only)));
        Shot.take(a, "c14-storico-tracker", true);
        assertNull("solo tracker: niente telefoni", Aiuti.testo(a.root(), "Pixel 8"));
        assertNull("solo tracker: niente rete", Aiuti.testo(a.root(), a.getString(R.string.history_joins)));
        assertNotNull("il tracker lontano dal suo proprietario", contiene(a.root(),
            RadioRules.ownerText(RadioRules.OwnerState.SEPARATED, Lang.IT)));
        Aiuti.tocca(nellaPagina(a.getString(R.string.hist_net_only)));
        assertNull("solo rete: niente Bluetooth", Aiuti.testo(a.root(), "Pixel 8"));
        assertNotNull("solo rete: i movimenti", Aiuti.testo(a.root(), a.getString(R.string.history_joins)));

        // Uscendo dalle sezioni con il radar l'ascolto si ferma e lo storico va sul file
        File file = new File(a.getFilesDir(), "storico.txt");
        for (int i = 0; i < 100 && !(file.exists() && new String(Files.readAllBytes(file.toPath()),
                StandardCharsets.UTF_8).contains("Hotel Centrale")); i++) {
            Thread.sleep(20);
        }
        Fake.set(Inspector.class, "timeline", null, null);
        assertEquals("si rilegge dal file, con le reti", 8, Inspector.timeline(a).size());

        Aiuti.tocca(nellaPagina(a.getString(R.string.hist_all)));
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        Shot.take(a, "c15-storico-tecnico", true);
        assertNotNull("indirizzo e segnale più forte", contiene(a.root(), "C1:00:00:00:00:0A · -74\u00A0dBm"));
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, false);
        Aiuti.tocca(nellaPagina(a.getString(R.string.hist_clear_net)));
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("via solo le visite di casa", 6, Inspector.timeline(a).size());
        assertNull(Aiuti.testo(a.root(), "Pixel 8"));
        assertNull("e i suoi movimenti", Aiuti.testo(a.root(), a.getString(R.string.history_joins)));

        a.onBackPressed();
        String liveName = a.getString(R.string.hist_no_wifi);
        if (live.isWifi()) {
            liveName = live.name;
        }
        assertNull("casa non c'è più", nellaPagina("Casa Vacanze Mare, "));
        Aiuti.tocca(nellaPagina(liveName + ", "));
        assertNotNull("l'orologio sentito adesso", Aiuti.testo(a.root(), "Galaxy Watch6"));
        a.onBackPressed();
        Aiuti.tocca(nellaPagina(a.getString(R.string.history_clear)));
        dialog = ShadowAlertDialog.getLatestAlertDialog();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("cancellato", 0, Inspector.timeline(a).size());
        assertNull("niente più allarme", contiene(a.root(), "«Hotel Centrale»"));
        Fake.set(Inspector.class, "timeline", null, null);
        assertEquals("cancellato anche nel file", 0, Inspector.timeline(a).size());
        c.pause().stop().destroy();
    }

    @Test public void stati() throws Exception {
        vuoto();
        apri();
        foto("c01-prima-volta");
        assertNotNull("il grande pulsante", Aiuti.descritta(a.root(), "Controlla questa stanza"));

        esito("rcetai", Fake.networks(), Fake.bluetooth());
        Fake.set(Inspector.class, "running", null, true);
        a.render();
        Inspector.Watcher w = (Inspector.Watcher) Fake.get(MainActivity.class, "watcher", a);
        w.onProgress(40, "Cerco i dispositivi collegati alla rete…");
        foto("c02-in-corso");
        assertNotNull("si può fermare", Aiuti.descritta(a.root(), a.getString(R.string.action_stop)));
        Fake.set(Inspector.class, "running", null, false);

        Inspector.Outcome alert = esito("rcmetai", Fake.networks(), Fake.bluetooth());
        foto("c03-allarme");
        assertEquals(Verdict.Level.ALERT, alert.verdict.level);
        assertNotNull("l'esito con le parole del motore", Aiuti.testo(a.root(), alert.verdict.headline));
        int count = a.overview().watch(Section.WIFI).size();
        assertTrue(count > 0);
        assertNotNull("lo stesso numero della barra", nellaPagina("Wi-Fi, " + count + " da guardare"));
        View second = nellaPagina("Bluetooth");
        assertNotNull(second);
        assertTrue("seconda scheda sotto lo schermo: " + fondo(second), fondo(second) <= a.getResources().getDisplayMetrics().heightPixels);

        Inspector.Outcome warn = esito("retai", Fake.networks(), soloTelefoni());
        foto("c04-avviso");
        assertNotEquals(Verdict.Level.ALERT, warn.verdict.level);
        // Aspetto tecnico: la posizione del telefono si dice con la precisione, mai le coordinate
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        assertNotNull("senza lettura lo dice", contiene(a.root(),
            "Posizione del telefono: non disponibile"));
        warn.fix = Fix.of(41.9028, 12.4964, 12f, System.currentTimeMillis() - 60000L, "gps");
        a.render();
        Shot.take(a, "c04-avviso-tecnico", false);
        assertNotNull("con la lettura, precisione e fonte",
            contiene(a.root(), "Posizione del telefono: ± 12 m, GPS"));
        assertNull("mai le coordinate", contiene(a.root(), "41.90"));
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, false);

        Inspector.Outcome none = esito("rea", new ArrayList<RadioRules.WifiNet>(Fake.networks().subList(0, 2)),
            soloTelefoni());
        foto("c05-niente");
        assertNotNull(Aiuti.testo(a.root(), none.verdict.headline));

        Shadows.shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(false);
        esito("retai", Fake.networks(), null);
        foto("c06-incompleto");
        assertNotNull("che cosa manca, con il rimedio", Aiuti.descritta(a.root(), a.getString(R.string.fix_turn_on_bluetooth)));

        esito(null, Fake.networks(), null);
        foto("c07-senza-wifi");
        Shadows.shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true);

        esito("rcmetai", Fake.networks(), Fake.bluetooth());
        Inspector.preferences(a).edit().putBoolean(GuardService.KEY_ENABLED, true).apply();
        foto("c08-continuo-acceso");
        Aiuti.vai(a, "guard");
        Shot.take(a, "c09-pagina-continuo", true);
        Aiuti.vai(a, "settings");
        Shot.take(a, "c10-impostazioni", true);
        View version = cerca(a.root(), "Sentinella ");
        assertNotNull("la versione", version);
        Inspector.preferences(a).edit().putBoolean(GuardService.KEY_ENABLED, false).apply();
        c.pause().stop().destroy();
    }

    /** Il primo testo che contiene part, oppure null. */
    private static View contiene(View view, String part) {
        if (view instanceof android.widget.TextView
                && ((android.widget.TextView) view).getText().toString().contains(part)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                View found = contiene(((ViewGroup) view).getChildAt(i), part);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static View cerca(View view, String start) {
        if (view instanceof android.widget.TextView
                && ((android.widget.TextView) view).getText().toString().startsWith(start)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                View found = cerca(((ViewGroup) view).getChildAt(i), start);
                if (found != null) return found;
            }
        }
        return null;
    }

}
