package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.bluetooth.BluetoothAdapter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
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
