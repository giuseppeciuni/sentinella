package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;

import android.os.Looper;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;
import java.util.List;

/**
 * «Localizza» per esclusione, con una risposta finta alla domanda "ci sei?". Protegge ciò che
 * spaventerebbe o ingannerebbe: «non risponde più» solo dopo due silenzi di fila e solo se prima
 * rispondeva, «non so» mai contato come staccato, una domanda alla volta, nessuna domanda e
 * nessuna risposta valida dopo l'uscita dalla pagina. Le immagini x* in build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LocalizzaLab {

    /** La pagina, con la rete e le risposte decise dalla prova. */
    static class Finta extends LocatePages {
        Inspector.PresenceWatcher pending;
        int asked = 0;
        Where where = Where.SAME;

        Finta(MainActivity host, Ui ui) {
            super(host, ui);
        }

        @Override
        void askPresence(NetworkScanner.Device which, Inspector.PresenceWatcher watcher) {
            if (pending != null) {
                throw new AssertionError("due domande insieme");
            }
            asked++;
            pending = watcher;
        }

        @Override
        Where whereIsPhone(NetworkScanner.Device which) {
            return where;
        }

        void answer(NetworkScanner.Presence presence) {
            Inspector.PresenceWatcher watcher = pending;
            pending = null;
            watcher.onPresence(presence);
        }
    }

    MainActivity a;
    Finta sp;

    void open() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        sp = new Finta(a, (Ui) Fake.get(MainActivity.class, "ui", a));
        Fake.set(MainActivity.class, "locatePages", a, sp);
        a.render();
        Verdict.Finding f = new Verdict.Finding();
        f.key = "mac:44:19:B6:12:34:56";
        f.name = "IPC Salotto";
        f.symbol = Symbol.CAMERA;
        f.device = Fake.named(Fake.dev("192.168.1.64", "44:19:B6:12:34:56", null, null, 554),
            "IPC Salotto");
        a.openLocate(f);
    }

    /** Lascia passare il tempo: la pagina fa da sé la domanda successiva. */
    void passa(int millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    String hint() throws Exception {
        return ((TextView) Fake.get(LocatePages.class, "hint", sp)).getText().toString();
    }

    String s(int id) {
        return a.getString(id);
    }

    void step(NetworkScanner.Presence presence) {
        passa(2100);
        sp.answer(presence);
    }

    @Test public void italiano() throws Exception {
        open();
        Shot.take(a, "x1-chiedo", true);
        assertEquals(1, sp.asked);
        passa(15000);
        assertEquals("una domanda alla volta", 1, sp.asked);
        sp.answer(NetworkScanner.Presence.HERE);
        assertEquals(s(R.string.localizza_here), hint());
        step(NetworkScanner.Presence.HERE);
        Shot.take(a, "x2-risponde", true);
        step(NetworkScanner.Presence.GONE);
        assertEquals(s(R.string.localizza_gone_once), hint());
        Shot.take(a, "x3-ricontrollo", true);
        step(NetworkScanner.Presence.UNSURE);
        assertEquals(s(R.string.localizza_unsure), hint());
        Shot.take(a, "x4-non-so", true);
        step(NetworkScanner.Presence.GONE);
        assertEquals("un «non so» in mezzo non vale come silenzio",
            s(R.string.localizza_gone_once), hint());
        step(NetworkScanner.Presence.GONE);
        assertEquals(s(R.string.localizza_gone), hint());
        Shot.take(a, "x5-staccato", true);
        step(NetworkScanner.Presence.HERE);
        assertEquals(s(R.string.localizza_back), hint());
        Shot.take(a, "x6-di-nuovo", true);
        // Fuori dalla pagina: la domanda in volo non conta e non ne partono altre
        passa(2100);
        int asked = sp.asked;
        a.onBackPressed();
        List<?> answers = (List<?>) Fake.get(LocatePages.class, "answers", sp);
        int before = answers.size();
        sp.answer(NetworkScanner.Presence.GONE);
        passa(20000);
        assertEquals(asked, sp.asked);
        assertEquals(before, answers.size());
    }

    @Test public void maiStaccatoSenzaRisposta() throws Exception {
        open();
        sp.answer(NetworkScanner.Presence.GONE);
        step(NetworkScanner.Presence.GONE);
        step(NetworkScanner.Presence.GONE);
        assertEquals(s(R.string.localizza_silent), hint());
        Shot.take(a, "x7-mai-risposto", true);
    }

    @Test public void senzaWifi() throws Exception {
        open();
        sp.answer(NetworkScanner.Presence.HERE);
        sp.where = LocatePages.Where.NO_WIFI;
        passa(6000);
        assertEquals(s(R.string.localizza_no_wifi), hint());
        Shot.take(a, "x8-senza-wifi", true);
    }

    /** Segnale forse suo, poi muto da un pezzo: si propone l'esclusione. */
    @Test public void forseLui() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        a.render();
        LocatePages.Target t = new LocatePages.Target();
        t.name = "TV della camera";
        t.symbol = Symbol.TV;
        t.signal = "ble:D0:00:00:00:00:03";
        t.guess = true;
        t.device = Fake.dev("192.168.1.55", "8C:79:F5:33:20:AB", "Samsung", null, 8080);
        Fake.call(a, "openLocate", new Class<?>[] {LocatePages.Target.class}, t);
        passa(21000);
        Shot.take(a, "x9-forse-e-muto", true);
    }

    @Test @Config(qualifiers = "en-w330dp-h700dp-xhdpi", fontScale = 1.3f)
    public void english() throws Exception {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), "en");
        try {
            open();
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
            sp.answer(NetworkScanner.Presence.HERE);
            step(NetworkScanner.Presence.GONE);
            step(NetworkScanner.Presence.GONE);
            Shot.take(a, "x10-inglese-stretto", true);
        } finally {
            Locales.setLanguage(RuntimeEnvironment.getApplication(), "");
        }
    }
}
