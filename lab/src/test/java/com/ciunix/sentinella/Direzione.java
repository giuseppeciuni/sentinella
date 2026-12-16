package com.ciunix.sentinella;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Schermate di «Trova un segnale» per una rete Wi-Fi letta con le ricerche. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Direzione {
    MainActivity a;
    SignalPages sp;
    Finder f;
    long now;

    void open() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a); a.render();
        sp = (SignalPages) Fake.get(MainActivity.class, "signalPages", a);
        a.openFinder("wifi:0C:8C:24:11:22:33", "ACCQ-046396-NNMPZ", Symbol.CAMERA);
        LiveSignals live = (LiveSignals) Fake.get(SignalPages.class, "live", sp);
        live.stop();
        // Robolectric dice che il limite delle ricerche è spento: sul telefono di norma c'è
        live.scans().setUnlimited(false);
        f = (Finder) Fake.get(SignalPages.class, "finder", sp);
        now = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < 3; i++) f.add(now - 60000 + i * 30000, -62 - i * 3);
    }
    void heading(double value) throws Exception {
        Fake.set(Compass.class, "heading", Fake.get(SignalPages.class, "compass", sp), value);
    }
    void turn() throws Exception {
        Fake.set(SignalPages.class, "turning", sp, true);
        Fake.call(sp, "startTurn", new Class<?>[] {long.class}, now);
        heading(0);
    }
    void stop(int heading, int rssi) throws Exception {
        heading(heading);
        f.turned(now, heading);
        f.addStill(now + 2000, rssi, heading);
    }
    @Test public void italiano() throws Exception {
        open();
        LiveSignals live = (LiveSignals) Fake.get(SignalPages.class, "live", sp);
        Fake.set(LiveSignals.class, "lastWifiScan", live, now - 18000L);
        a.render(); Shot.take(a, "d1-attesa", true);
        turn(); stop(0, -70);
        heading(90); f.turned(now, 90);
        a.render(); Shot.take(a, "d2-tappa", true);
        f.addStill(now + 2000, -60, 90);
        heading(120); a.render(); Shot.take(a, "d3-girati", true);
        stop(180, -66); stop(270, -72);
        heading(270); a.render(); Shot.take(a, "d4-direzione", true);
        Finder.Scans scans = live.scans();
        for (int i = 0; i < 4; i++) scans.granted(now - 30000);
        turn(); a.render(); Shot.take(a, "d5-limite", true);
    }
    @Test public void english() throws Exception {
        Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "en");
        try {
            open();
            turn(); stop(0, -70);
            heading(40); a.render(); Shot.take(a, "d6-inglese", true);
        } finally {
            Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "");
        }
    }
    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception {
        open();
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        turn(); stop(0, -70);
        heading(40); a.render(); Shot.take(a, "d7-stretto", true);
    }
}
