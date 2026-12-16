package com.ciunix.sentinella;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Le pagine principali in italiano, in inglese e su uno schermo stretto con caratteri grandi:
 * protegge l'aspetto dell'app, che si controlla guardando build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Schermate {
    MainActivity a;
    void go(String page, String name, boolean tall) throws Exception {
        Fake.call(a, "goTo", new Class<?>[] {String.class}, page);
        Shot.take(a, name, tall);
    }
    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void narrow() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a); a.render();
        Shot.take(a, "20-stretto-home", true);
        go("devices", "21-stretto-dispositivi", true);
        a.openDetail("mac:0C:8C:24:5A:10:9E"); Shot.take(a, "22-stretto-scheda", true);
    }
    @Test public void all() throws Exception {
        Aiuti.prepara();
        for (String f : new String[] {"lastOutcome", "census", "shownCensus"}) Fake.set(Inspector.class, f, null, null);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Shot.take(a, "01-vuota", false);
        Fake.install(a);
        a.render();
        Shot.take(a, "02-home", true);
        go("devices", "03-dispositivi", true);
        a.openDetail("mac:44:19:B6:12:34:56"); Shot.take(a, "04-telecamera", true);
        a.openDetail("mac:0C:8C:24:5A:10:9E"); Shot.take(a, "05-mini", true);
        DevicePages dp = (DevicePages) Fake.get(MainActivity.class, "devicePages", a);
        Fake.set(DevicePages.class, "listTab", dp, 1); go("devices", "06-movimenti", true); Fake.set(DevicePages.class, "listTab", dp, 0);
        a.open("name"); Shot.take(a, "07-nome", true);
        go("trackers", "08-tracker", true);
        go("guard", "09-continuo", true);
        go("guide", "10-guida", true);
        SignalPages sp = (SignalPages) Fake.get(MainActivity.class, "signalPages", a);
        go("waves", "x", false);
        ((LiveSignals) Fake.get(SignalPages.class, "live", sp)).stop();
        Fake.call(sp, "receive", new Class<?>[] {java.util.List.class, java.util.List.class}, Fake.networks(), Fake.bluetooth());
        Shot.take(a, "11-onde", true);
        Fake.set(SignalPages.class, "band", sp, Waves.Band.BLUETOOTH); a.render();
        Shot.take(a, "11b-onde-bluetooth", true);
        Fake.set(SignalPages.class, "band", sp, Waves.Band.WIFI_2);
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        Fake.call(sp, "receive", new Class<?>[] {java.util.List.class, java.util.List.class}, Fake.networks(), Fake.bluetooth());
        Shot.take(a, "12-onde-tecnica", true);
        go("home", "13-home-tecnica", true);
        go("devices", "14-dispositivi-tecnica", true);
        a.openDetail("mac:44:19:B6:12:34:56"); Shot.take(a, "15-telecamera-tecnica", true);
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, false);
        a.openFinder("ble:C1:00:00:00:00:01", "AirTag", Symbol.TRACKER);
        Finder f = (Finder) Fake.get(SignalPages.class, "finder", sp);
        long now = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < 100; i++) f.add(now - 25000 + i * 250, (int) (-82 + i * 0.28 + 4 * Math.sin(i / 4.0)));
        Fake.call(sp, "updateFinder", new Class<?>[0]);
        Shot.take(a, "16-avvicinati", false);
        Fake.set(SignalPages.class, "turning", sp, true); a.render();
        for (int d = 0; d < 360; d += 10) f.add(now + d, (int) (-70 + 9 * Math.cos(Math.toRadians(d - 60))), d);
        Fake.call(sp, "updateFinder", new Class<?>[0]);
        Shot.take(a, "17-direzione", false);
        go("home", "x", false);
        Fake.call(a, "setDrawer", new Class<?>[] {boolean.class}, true);
        Shot.take(a, "18-menu", false);
    }
    @Test public void english() throws Exception {
        Aiuti.prepara();
        for (String f : new String[] {"lastOutcome", "census", "shownCensus"}) Fake.set(Inspector.class, f, null, null);
        Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "en");
        try {
            ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
            a = c.get(); c.create().start().resume().visible();
            Shot.take(a, "30-en-vuota", false);
            Fake.install(a);
            Inspector.relocalize(a);
            a.render();
            Shot.take(a, "31-en-home", true);
            go("devices", "32-en-devices", true);
            a.openDetail("mac:44:19:B6:12:34:56"); Shot.take(a, "33-en-camera", true);
            go("settings", "34-en-settings", true);
            go("guide", "35-en-guide", true);
            go("trackers", "36-en-trackers", true);
            go("guard", "37-en-guard", true);
            go("home", "x", false);
            Fake.call(a, "setDrawer", new Class<?>[] {boolean.class}, true);
            Shot.take(a, "38-en-menu", false);
        } finally {
            Locales.setLanguage(org.robolectric.RuntimeEnvironment.getApplication(), "");
            java.util.Locale.setDefault(java.util.Locale.ITALIAN);
        }
    }
    @Test public void settings() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a); a.render();
        go("settings", "19-impostazioni", true);
    }
}
