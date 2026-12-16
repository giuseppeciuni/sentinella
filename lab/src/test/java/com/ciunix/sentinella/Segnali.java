package com.ciunix.sentinella;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** «Localizza», «Avvicinati» sul radar: a punti per una rete letta con le ricerche, e il Bluetooth. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Segnali {
    MainActivity a;
    LocatePages sp;
    Finder f;
    Finder.Steps steps;
    LiveSignals live;
    long now;

    void open(String key, String name, Symbol symbol) throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a); a.render();
        sp = (LocatePages) Fake.get(MainActivity.class, "locatePages", a);
        Aiuti.localizza(a, key, name, symbol);
        live = a.signals().live();
        live.stop();
        live.scans().setUnlimited(false);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        f = (Finder) Fake.get(LocatePages.class, "finder", sp);
        // Sul telefono l'orologio dall'accensione è avanti di ore, qui parte da zero
        android.os.SystemClock.sleep(60000);
        now = android.os.SystemClock.elapsedRealtime();
        steps = new Finder.Steps();
        Fake.set(Motion.class, "steps", Fake.get(LocatePages.class, "motion", sp), steps);
    }
    void walk(long from, long to) {
        for (long t = from; t <= to; t += 20) steps.add(t, 0, 9.8 + 2.5 * Math.sin(t / 1000.0 * 2 * Math.PI * 1.8), 1);
    }
    void stand(long from, long to) {
        for (long t = from; t <= to; t += 20) steps.add(t, 0, 9.8 + 0.05 * Math.sin(t / 37.0), 1);
    }
    void spot(int rssi) throws Exception {
        f.addScan(now, rssi); f.addSpot(now, rssi);
        Fake.set(LocatePages.class, "spotDone", sp, now);
    }
    void show(String name) throws Exception {
        a.render(); Shot.take(a, name, true);
    }
    void camera() throws Exception {
        open("wifi:0C:8C:24:11:22:33", "ACCQ-046396-NNMPZ", Symbol.CAMERA);
    }

    @Test public void italiano() throws Exception {
        camera();
        walk(now - 3000, now);
        show("s1-cammina");
        for (int i = 0; i < 4; i++) live.scans().granted(now - 30000);
        steps = new Finder.Steps();
        Fake.set(Motion.class, "steps", Fake.get(LocatePages.class, "motion", sp), steps);
        walk(now - 5000, now - 2600); stand(now - 2580, now);
        show("s2-limite");
        steps.mark(now);
        spot(-72); show("s3-prima");
        spot(-63); show("s4-piu-forte");
        spot(-71); show("s5-piu-debole");
    }
    @Test public void bluetooth() throws Exception {
        open("ble:C1:00:00:00:00:01", "AirTag", Symbol.TRACKER);
        for (int i = 0; i < 100; i++) {
            int hole = 0;
            if (i % 3 == 2) hole = 12;
            f.add(now - 25000 + i * 250, (int) (-82 + i * 0.25) - hole);
        }
        show("s6-bluetooth");
    }
    @Test public void english() throws Exception {
        Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "en");
        try {
            camera();
            stand(now - 3000, now); steps.mark(now);
            spot(-72); spot(-66); show("s8-inglese");
        } finally {
            Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "");
        }
    }
    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception {
        camera();
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        stand(now - 3000, now); steps.mark(now);
        spot(-60); spot(-58); spot(-61); spot(-75);
        show("s9-stretto");
    }
}
