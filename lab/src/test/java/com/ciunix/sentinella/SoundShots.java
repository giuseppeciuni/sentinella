package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.view.View;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** I beep: scelta, silenzioso, rilascio, fine di un controllo, riflessi; e le due pagine. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi", shadows = {FakeLens.Builder.class, FakeLens.Request.class, FakeLens.Session.class, FakeLens.Manager.class, FakeLens.Reader.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SoundShots {
    LensShots lens = new LensShots();

    @Before public void up() { FakeLens.reset(); }
    @After public void down() { lens.down(); }

    static Context app() { return RuntimeEnvironment.getApplication(); }
    static AudioManager audio() { return (AudioManager) app().getSystemService(Context.AUDIO_SERVICE); }
    static AudioTrack track(Beeper b) throws Exception { return (AudioTrack) Fake.get(Beeper.class, "track", b); }
    // Robolectric non accetta dati nelle tracce statiche (write restituisce 0): si contano i suoni passati al telefono
    // e dopo il primo rifiuto si torna a provare, come farebbe un telefono vero
    static int played(Beeper b) throws Exception { Fake.set(Beeper.class, "refused", b, false); return b.played; }

    @Test public void beeper() throws Exception {
        assertTrue("acceso di norma", Beeper.isOn(app()));
        Beeper b = new Beeper(app());
        b.tick(0.7); assertEquals("suona", 1, played(b));
        b.tick(Double.NaN); played(b); b.found(); played(b); b.tick(-3); played(b); b.tick(9);
        assertEquals("valori strani: suona lo stesso", 5, played(b));
        Beeper.setOn(app(), false);
        b.found(); assertEquals("spento: muto", 5, played(b));
        Beeper.setOn(app(), true);
        audio().setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        b.found(); assertEquals("vibrazione: muto", 5, played(b));
        audio().setRingerMode(AudioManager.RINGER_MODE_SILENT);
        b.tick(1); assertEquals("silenzioso: muto", 5, played(b));
        audio().setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        audio().setMode(AudioManager.MODE_IN_CALL);
        b.found(); assertEquals("chiamata: muto", 5, played(b));
        audio().setMode(AudioManager.MODE_NORMAL);
        b.release();
        b.tick(0.5); b.found();
        assertEquals("dopo il rilascio tace", 5, played(b));
        assertNull(track(b));
    }

    @Test public void pulsante() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = ctl.get(); ctl.create().start().resume().visible();
        View t = Beeper.toggle(a, new Ui(a), 0xFFFFFFFF);
        assertEquals("Spegni i suoni", t.getContentDescription());
        audio().setRingerMode(AudioManager.RINGER_MODE_SILENT);
        t.performClick();
        assertFalse(Beeper.isOn(app()));
        assertEquals("Accendi i suoni", t.getContentDescription());
        t.performClick();
        assertTrue(Beeper.isOn(app()));
        assertEquals("Il telefono è in silenzioso: finché resta così non suono.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        audio().setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        ctl.pause().stop().destroy();
    }

    @Test public void fineControllo() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = ctl.get(); ctl.create().start().resume().visible();
        Inspector.Outcome found = Fake.install(a); a.render();
        assertTrue(found.verdict.activeCount() > 0);
        Inspector.Watcher w = (Inspector.Watcher) Fake.get(MainActivity.class, "watcher", a);
        Beeper b = (Beeper) Fake.get(MainActivity.class, "beeper", a);
        w.onFinished(found);
        assertEquals("giro automatico: muto", 0, played(b));
        Inspector.Outcome none = new Inspector.Outcome();
        Verdict.Input in = new Verdict.Input();
        in.networks = new ArrayList<RadioRules.WifiNet>(); in.bluetooth = new ArrayList<RadioRules.BleDevice>(); in.trackerLog = new RadioRules.TrackerLog();
        none.input = in; none.verdict = Verdict.build(in);
        assertEquals(0, none.verdict.activeCount());
        Fake.set(MainActivity.class, "awaitingCheck", a, true);
        w.onFinished(none);
        assertEquals("niente da guardare: muto", 0, played(b));
        assertFalse((Boolean) Fake.get(MainActivity.class, "awaitingCheck", a));
        Fake.set(MainActivity.class, "awaitingCheck", a, true);
        w.onFinished(found);
        assertEquals("trovato: due note", 1, played(b));
        Fake.call(a, "goTo", new Class<?>[] {String.class}, "settings");
        Shot.take(a, "s01-impostazioni", true);
        ctl.pause().stop().destroy();
        b.found(); assertEquals("rilasciato con la schermata", 1, played(b));
    }

    void lensSearch(String name) throws Exception {
        FakeLens.plug(true); lens.open(false, true);
        Bitmap scene = LensShots.scene(); lens.search("BLINKING", scene);
        Beeper b = (Beeper) Fake.get(LensActivity.class, "beeper", lens.a);
        ArrayList<Glints.Mark> sliding = new ArrayList<Glints.Mark>();
        sliding.add(LensShots.marks().get(2));
        lens.sight(Glints.Hint.CHECK, sliding, false);
        assertEquals("riflesso che scivola: muto", 0, played(b));
        lens.sight(Glints.Hint.CHECK, LensShots.marks(), false);
        assertEquals("riflesso nuovo: beep", 1, played(b));
        long first = (Long) Fake.get(LensActivity.class, "beepTime", lens.a);
        lens.sight(Glints.Hint.CHECK, new ArrayList<Glints.Mark>(java.util.Arrays.asList(LensShots.mark(9, 600, 900, 1, false))), false);
        assertEquals("al più uno al secondo", first, (long) (Long) Fake.get(LensActivity.class, "beepTime", lens.a));
        assertEquals("al più uno al secondo", 1, played(b));
        lens.shot(name, false);
    }

    @Test public void lente() throws Exception { lensSearch("s02-lente"); }

    @Test public void inglese() throws Exception {
        Locales.setLanguage(app(), "en");
        Aiuti.prepara();
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = ctl.get(); ctl.create().start().resume().visible();
        Fake.call(a, "goTo", new Class<?>[] {String.class}, "settings");
        Shot.take(a, "s04-en-impostazioni", true);
        ctl.pause().stop().destroy();
        lensSearch("s03-en-lente");
    }
}
