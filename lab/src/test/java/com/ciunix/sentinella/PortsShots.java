package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Porte aperte verso Internet: la scheda nelle sue forme, la pagina di un dispositivo, la segnalazione. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PortsShots {
    private static final String CAMERA = "mac:44:19:B6:12:34:56";
    MainActivity a;

    static Gateway.Opening opening(String address, int outside, int inside, String protocol, String text, long expiry) {
        Gateway.Opening o = new Gateway.Opening();
        o.address = address; o.outside = outside; o.inside = inside; o.protocol = protocol; o.description = text; o.expiry = expiry;
        return o;
    }

    static Gateway.Opening[] some() {
        long now = System.currentTimeMillis();
        return new Gateway.Opening[] {
            opening("192.168.1.24", 51820, 51820, "UDP", "WhatsApp (1765879000)", now + Fake.HOUR),
            opening("192.168.1.64", 8080, 80, "TCP", "web cam", 0),
            opening("192.168.1.64", 8554, 554, "TCP", "rtsp", 0),
            opening("192.168.1.99", 37777, 37777, "TCP", "", 0)
        };
    }

    void start(String language) throws Exception {
        Aiuti.prepara();
        Locales.setLanguage(RuntimeEnvironment.getApplication(), language);
        for (String f : new String[] {"lastOutcome", "census", "shownCensus"}) Fake.set(Inspector.class, f, null, null);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
    }

    void answer(Gateway.Outcome outcome, Gateway.Reach reach, boolean partial, Gateway.Opening... openings) {
        Inspector.Outcome last = Inspector.getLastOutcome();
        Gateway.Report report = new Gateway.Report();
        report.outcome = outcome; report.reach = reach; report.partial = partial; report.time = System.currentTimeMillis() - 5 * Fake.MIN;
        report.openings.addAll(java.util.Arrays.asList(openings));
        last.input.gateway = report;
        last.verdict = Verdict.build(last.input);
    }

    /** Fotografa la pagina dei dispositivi e dice dove comincia la scheda, per ritagliarla. */
    void card(String name) throws Exception {
        a.goTo(Section.WIFI);
        // Dalla 3.0 è una riga con l'esito, che si apre sul posto
        View row = Aiuti.descritta(a.getWindow().getDecorView(), a.getString(R.string.ports_title));
        assertNotNull(row);
        // Aperta, la scheda elenca chi si raggiunge da fuori o dice che cosa il router non ha detto
        if (!Boolean.TRUE.equals(Fake.get(DevicePages.class, "portsOpen", Fake.get(MainActivity.class, "devicePages", a)))) row.performClick();
        Shot.take(a, name, true);
        View heading = Aiuti.testo(a.getWindow().getDecorView(), a.getString(R.string.ports_title));
        assertNotNull(heading);
        int[] at = new int[2];
        heading.getLocationInWindow(at);
        System.out.println("RITAGLIO " + name + " " + at[1]);
    }

    static String risk() {
        for (Verdict.Finding f : Inspector.getLastOutcome().verdict.findings) if (f.key.startsWith("risk:exposed|" + CAMERA)) return f.key;
        return null;
    }

    @Test public void italian() throws Exception {
        start("it");
        answer(Gateway.Outcome.OPEN, Gateway.Reach.PUBLIC, false, some());
        card("p1-aperture");
        a.openDetail(CAMERA); Shot.take(a, "p5-dispositivo", true);
        a.openDetail(risk()); Shot.take(a, "p6-segnalazione", true);
        // «È normale» spegne l'avviso ma la voce resta nell'elenco
        String key = risk();
        Inspector.setTrusted(a, key, true);
        for (Verdict.Exposure e : Inspector.getLastOutcome().verdict.exposures) if (e.risk != null && e.risk.key.equals(key)) assertFalse(e.risk.isActive());
        Inspector.setTrusted(a, key, false);
        answer(Gateway.Outcome.EMPTY, Gateway.Reach.UNKNOWN, false);
        card("p2-nessuna");
        answer(Gateway.Outcome.SILENT, Gateway.Reach.UNKNOWN, false);
        card("p3-silenzio");
        answer(Gateway.Outcome.PARTIAL, Gateway.Reach.UNKNOWN, true);
        Inspector.getLastOutcome().input.gateway.firewall = Gateway.Firewall.OFF;
        card("p4-parziale");
        answer(Gateway.Outcome.OPEN, Gateway.Reach.BEHIND, true, some());
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        card("p7-tecnica");
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, false);
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void narrow() throws Exception {
        start("it");
        answer(Gateway.Outcome.OPEN, Gateway.Reach.UNKNOWN, false, some());
        card("p8-stretto");
    }

    @Test public void english() throws Exception {
        try {
            start("en");
            answer(Gateway.Outcome.OPEN, Gateway.Reach.PUBLIC, false, some());
            card("p9-inglese");
        } finally {
            Locales.setLanguage(RuntimeEnvironment.getApplication(), "");
            java.util.Locale.setDefault(java.util.Locale.ITALIAN);
        }
    }
}
