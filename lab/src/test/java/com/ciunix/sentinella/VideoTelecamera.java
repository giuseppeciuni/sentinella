package com.ciunix.sentinella;

import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/** Schermate della telecamera propria: impostazione, video nei suoi stati, problemi, due lingue. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VideoTelecamera {
    private static final String CAM = "mac:44:19:B6:12:34:56";

    private CameraActivity open(String lang, boolean saved, boolean technical) throws Exception {
        Aiuti.prepara();
        Locales.setLanguage(RuntimeEnvironment.getApplication(), lang);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.get(); c.create().start().resume().visible();
        Fake.install(a);
        Inspector.setKnown(a, CAM, "Telecamera ingresso", Symbol.CAMERA);
        Inspector.preferences(a).edit().putBoolean(MainActivity.KEY_TECHNICAL, technical).apply();
        c.pause().stop().destroy();
        if (saved) Streams.save(a, CAM, new Streams.Config("rtsp://192.168.1.64:554/Streaming/Channels/101", new Login("admin", "Pa@ss/w:rd %21?"), "192.168.1.64"));
        else Streams.forget(a, CAM);
        Intent i = new Intent(RuntimeEnvironment.getApplication(), CameraActivity.class);
        i.putExtra("key", CAM); i.putExtra("name", "Telecamera ingresso"); i.putExtra("ip", "192.168.1.70");
        i.putExtra("vendor", "Hikvision"); i.putExtra("port", 554);
        CameraActivity activity = Robolectric.buildActivity(CameraActivity.class, i).create().start().resume().visible().get();
        ShadowLooper.idleMainLooper();
        return activity;
    }

    private static CameraPlayer.Watcher watcher(CameraActivity a) throws Exception {
        return (CameraPlayer.Watcher) Aiuti.ascoltatore(CameraActivity.class, a);
    }

    private static String told(CameraActivity a) throws Exception {
        android.widget.LinearLayout box = (android.widget.LinearLayout) Fake.get(CameraActivity.class, "stateBox", a);
        return String.valueOf(((android.widget.TextView) box.getChildAt(1)).getText());
    }

    @Test public void setup() throws Exception {
        Shot.take(open("it", false, false), "50-video-impostazione-it", true);
        Shot.take(open("en", false, false), "51-video-impostazione-en", true);
    }

    @Test public void video() throws Exception {
        CameraActivity a = open("it", true, true);
        // Aperta con un IP nuovo: l'indirizzo salvato deve seguirla
        System.out.println("INDIRIZZO " + Streams.get(a, CAM).url + " " + Streams.get(a, CAM).login.password);
        Shot.take(a, "52-video-collegamento", false);
        CameraPlayer.Watcher w = watcher(a);
        w.onSize(1920, 1080); w.onAudio(true); w.onLive();
        android.widget.TextView line = (android.widget.TextView) Fake.get(CameraActivity.class, "summary", a);
        line.setText("H.264 · 1920×1080 · 25 fps · 2,1 Mbit/s"); line.setVisibility(0);
        Shot.take(a, "53-video-diretta", false);
        w.onFrozen(); Shot.take(a, "54-video-fermo", false);
        w.onFailed(Rtsp.Problem.PASSWORD_WRONG, ""); Shot.take(a, "55-video-password", false);
        w.onFailed(Rtsp.Problem.WRONG_PATH, "404 Not Found"); Shot.take(a, "56-video-percorso", false);
        w.onFailed(Rtsp.Problem.UNSUPPORTED, "MJPEG"); Shot.take(a, "57-video-formato", false);
        Fake.call(a, "showSetup", new Class<?>[0]); Shot.take(a, "58-video-modifica", true);
        // Non più conosciuta: se ne vanno anche le credenziali, e la pagina non si apre
        Inspector.forget(a, CAM);
        System.out.println("DOPO NON LO CONOSCO PIÙ " + Streams.get(a, CAM));
    }

    /** Password rifiutata, Modifica, Indietro: deve tornare la spiegazione, senza un altro tentativo. */
    @Test public void indietroNonRiprova() throws Exception {
        CameraActivity a = open("it", true, false);
        watcher(a).onFailed(Rtsp.Problem.PASSWORD_WRONG, "");
        Fake.call(a, "showSetup", new Class<?>[0]);
        a.onBackPressed(); ShadowLooper.idleMainLooper();
        Fake.set(CameraActivity.class, "surfaceReady", a, true);
        Fake.call(a, "startIfReady", new Class<?>[0]);
        org.junit.Assert.assertNull("nessun lettore nuovo", Fake.get(CameraActivity.class, "player", a));
        org.junit.Assert.assertNotNull("spiegazione di nuovo visibile", Fake.get(CameraActivity.class, "panel", a));
        org.junit.Assert.assertFalse(a.isFinishing());
    }

    @Test @Config(qualifiers = "it-w800dp-h380dp-land-xhdpi") public void fullScreen() throws Exception {
        CameraActivity a = open("it", true, false);
        CameraPlayer.Watcher w = watcher(a);
        w.onSize(1920, 1080); w.onAudio(true); w.onLive();
        Shot.take(a, "59-video-intero", false);
    }
}
