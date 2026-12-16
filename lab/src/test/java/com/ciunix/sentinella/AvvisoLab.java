package com.ciunix.sentinella;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Avviso per ogni dispositivo nuovo: la notifica, e le schermate su un foglio. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AvvisoLab {
    static final String NEWCOMER = "mac:DA:A1:19:7C:00:07";
    MainActivity a;

    MainActivity start() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
        Fake.install(a); a.render();
        return a;
    }

    void go(String page, String name) throws Exception {
        Fake.call(a, "goTo", new Class<?>[] {String.class}, page);
        Shot.take(a, name, true);
    }

    void guard(boolean on, boolean tellNew, String name) throws Exception {
        Inspector.preferences(a).edit().putBoolean(GuardService.KEY_ENABLED, on)
            .putBoolean("guard_tell_new", tellNew).apply();
        go("guard", name);
    }

    @Test public void italiano() throws Exception {
        start();
        guard(false, false, "a1-continuo-spento");
        guard(true, true, "a2-continuo-acceso-nuovi");
        go("devices", "a3-elenco");
        a.openDetail(NEWCOMER); Shot.take(a, "a4-scheda-nuovo", true);
    }

    @Test public void english() throws Exception {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), "en");
        try {
            start(); Inspector.relocalize(a); a.render();
            guard(true, false, "b1-en-guard");
            go("devices", "b2-en-devices");
        } finally {
            Locales.setLanguage(RuntimeEnvironment.getApplication(), "");
            java.util.Locale.setDefault(java.util.Locale.ITALIAN);
        }
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception {
        start();
        guard(false, true, "c1-stretto-continuo");
        go("devices", "c2-stretto-elenco");
        a.openDetail(NEWCOMER); Shot.take(a, "c3-stretto-scheda", true);
    }

    /** Un giro con un ospite nuovo e una telecamera nuova: un solo avviso, per l'ospite. */
    @Test public void notifica() throws Exception {
        Aiuti.prepara();
        Context app = RuntimeEnvironment.getApplication();
        Fake.install(app);
        Inspector.preferences(app).edit().putBoolean(GuardService.KEY_ENABLED, true)
            .putBoolean("guard_tell_new", true).apply();
        ServiceController<GuardService> sc = Robolectric.buildService(GuardService.class);
        GuardService service = sc.create().get();
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);

        long now = System.currentTimeMillis();
        // La telecamera ha un MAC mai visto: nuova anche lei, ma la segnala già l'avviso di sicurezza
        round(service, now + 10 * Fake.MIN, "rcetaG");
        List<Notification> posted = news(nm);
        Assert.assertEquals("un solo avviso", 1, posted.size());
        Notification n = posted.get(0);
        String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        System.out.println("AVVISO " + title + " | " + text);
        Assert.assertTrue(title, title.startsWith("Nuovo dispositivo in rete: "));
        Intent saved = Shadows.shadowOf(n.contentIntent).getSavedIntent();
        Assert.assertEquals("devices", saved.getStringExtra(MainActivity.EXTRA_PAGE));
        MainActivity opened = Robolectric.buildActivity(MainActivity.class, saved).create().start().resume().get();
        Assert.assertEquals("devices", opened.currentPage());

        nm.cancelAll();
        round(service, now + 20 * Fake.MIN, "rcetaG");
        Assert.assertEquals("il giro dopo nessun avviso", 0, news(nm).size());
        sc.destroy();
    }

    /** Registra un giro come fa l'Inspector e chiama l'avviso con l'inizio del giro. */
    static void round(GuardService service, long time, String who) throws Exception {
        long start = time - Fake.MIN;
        NetworkScanner.Result scan = Fake.scan(who.replace("G", ""));
        if (who.contains("G")) {
            scan.devices.add(Fake.named(Fake.dev("192.168.1.130", "A0:BD:1D:00:00:02", null, null), "Ospite-laptop"));
            NetworkScanner.Device cam = Fake.dev("192.168.1.65", "44:19:B6:99:99:99", null, null, 554);
            cam.confirmRtsp(554); cam.addCamera("Trasmette video in rete (servizio RTSP attivo)", 65);
            scan.devices.add(cam);
        }
        Census census = (Census) Fake.get(Inspector.class, "census", null);
        census.record("Casa Vacanze Mare", "192.168.1.1", scan, true, time);
        Fake.set(Inspector.class, "shownCensus", null, census.copy());
        Verdict.Input in = new Verdict.Input();
        in.networkName = "Casa Vacanze Mare"; in.networkKey = "Casa Vacanze Mare|192.168.1.1|10:20:30:00:00:01";
        in.scan = scan; in.networks = Fake.networks(); in.bluetooth = new ArrayList<RadioRules.BleDevice>();
        in.trackerLog = new RadioRules.TrackerLog(); in.census = census.copy(); in.trusted = census.knownKeys();
        Inspector.Outcome o = new Inspector.Outcome();
        o.input = in; o.verdict = Verdict.build(in); o.time = time; o.wifiConnected = true;
        o.networkKey = "Casa Vacanze Mare|192.168.1.1";
        Method m = GuardService.class.getDeclaredMethod("reportNew", Inspector.Outcome.class, long.class);
        m.setAccessible(true);
        m.invoke(service, o, start);
        ShadowLooper.idleMainLooper();
    }

    static List<Notification> news(NotificationManager nm) {
        List<Notification> out = new ArrayList<Notification>();
        for (Notification n : Shadows.shadowOf(nm).getAllNotifications()) {
            if ("new_devices".equals(n.getChannelId())) out.add(n);
        }
        return out;
    }
}
