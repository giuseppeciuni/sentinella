package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.widget.ScrollView;


import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * Il guscio: indietro, sezione ritrovata dopo che Android ricrea la schermata, Intent da fuori,
 * numeri nella barra, scorrimento ritrovato al ritorno, ascolto acceso solo dove serve. Le
 * immagini n* mostrano la barra laterale sui vari schermi.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Navigazione {

    private ActivityController<MainActivity> c;
    private MainActivity a;

    private void apri(Intent intent) throws Exception {
        Aiuti.prepara();
        c = Robolectric.buildActivity(MainActivity.class, intent);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.CHECK);
    }

    private View pagina() {
        return a.getWindow().getDecorView();
    }

    @Test public void indietro() throws Exception {
        apri(null);
        a.goTo(Section.WIFI);
        a.open(MainActivity.PAGE_GUARD);
        a.onBackPressed();
        assertEquals(MainActivity.PAGE_WIFI, a.currentPage());
        a.onBackPressed();
        assertEquals(MainActivity.PAGE_HOME, a.currentPage());
        assertFalse(a.isFinishing());
        a.onBackPressed();
        assertTrue("da Controllo si esce", a.isFinishing());
    }

    @Test public void ricreata() throws Exception {
        apri(null);
        a.goTo(Section.BLUETOOTH);
        c.recreate();
        a = c.get();
        assertEquals(MainActivity.PAGE_BLUETOOTH, a.currentPage());
        // «Localizza» ha perso la cosa che seguiva: si torna alla sezione
        a.goTo(Section.TRACKERS);
        Aiuti.localizza(a, "ble:AA:BB:CC:DD:EE:01", "AirTag", Symbol.TRACKER);
        c.recreate();
        a = c.get();
        assertEquals(MainActivity.PAGE_TRACKERS, a.currentPage());
        // Il controllo guidato si ritrova come prima
        a.open(MainActivity.PAGE_ROOM);
        c.recreate();
        a = c.get();
        assertEquals(MainActivity.PAGE_ROOM, a.currentPage());
        assertEquals(Section.ROOM, a.section());
    }

    @Test public void intentDaFuori() throws Exception {
        Intent strano = new Intent(RuntimeEnvironment.getApplication(), MainActivity.class);
        strano.putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_LOCATE);
        apri(strano);
        assertEquals(MainActivity.PAGE_HOME, a.currentPage());
        Intent rete = new Intent(RuntimeEnvironment.getApplication(), MainActivity.class);
        rete.putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_WIFI);
        a.goTo(Section.TRACKERS);
        a.open(MainActivity.PAGE_SETTINGS);
        Fake.call(a, "onNewIntent", new Class<?>[] {Intent.class}, rete);
        assertEquals(MainActivity.PAGE_WIFI, a.currentPage());
        assertEquals(Section.WIFI, a.section());
    }

    @Test public void numeri() throws Exception {
        apri(null);
        int wifi = a.overview().watch(Section.WIFI).size();
        assertTrue("i dati finti hanno cose da guardare", wifi > 0);
        View voce = Aiuti.descritta(pagina(), "Wi-Fi, " + wifi + " da guardare");
        assertNotNull("la barra dice quante cose ci sono da guardare", voce);
        a.goTo(Section.WIFI);
        voce = Aiuti.descritta(pagina(), "Wi-Fi, " + wifi + " da guardare");
        assertTrue("la sezione in cui si è si dice scelta", voce.isSelected());
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void numeriSenzaBarra()
            throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        apri(null);
        View menu = Aiuti.descritta(pagina(), "Apri il menu, ");
        assertNotNull("senza barra il numero sta sul pulsante del menu", menu);
        assertTrue(menu.getContentDescription().toString().endsWith("da guardare"));
    }

    @Test public void scorrimentoRitrovato() throws Exception {
        apri(null);
        a.goTo(Section.WIFI);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        ScrollView scroll = (ScrollView) Fake.get(MainActivity.class, "scroll", a);
        Shot.take(a, "n0-prova", false);
        scroll.scrollTo(0, 700);
        int lasciato = scroll.getScrollY();
        assertTrue("la pagina deve poter scorrere", lasciato > 300);
        a.open(MainActivity.PAGE_GUARD);
        assertEquals(0, scroll.getScrollY());
        a.onBackPressed();
        Shot.take(a, "n0-prova", false);
        assertEquals("al ritorno si riparte da dove si era", lasciato, scroll.getScrollY());
        a.goTo(Section.BLUETOOTH);
        assertEquals("una sezione nuova parte dall'alto", 0, scroll.getScrollY());
    }

    @Test public void ascolto() throws Exception {
        apri(null);
        Signals signals = a.signals();
        assertFalse("Controllo non ascolta", signals.isOn());
        a.goTo(Section.WIFI);
        assertTrue(signals.isOn());
        a.goTo(Section.BLUETOOTH);
        assertTrue("passando di sezione l'ascolto resta", signals.isOn());
        a.open(MainActivity.PAGE_GUARD);
        assertTrue("sulla pagina figlia si ascolta ancora un poco", signals.isOn());
        assertNull("ma la pagina figlia non riceve nulla", Fake.get(Signals.class, "listener",
            signals));
        a.onBackPressed();
        ShadowLooper.idleMainLooper(30, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue("tornati in tempo l'ascolto non si è mai spento", signals.isOn());
        a.open(MainActivity.PAGE_GUARD);
        ShadowLooper.idleMainLooper(30, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse("dopo un po' sulla pagina figlia si spegne", signals.isOn());
        a.onBackPressed();
        assertTrue(signals.isOn());
        a.goTo(Section.GUIDE);
        assertFalse("la Guida non ascolta", signals.isOn());
        a.goTo(Section.TRACKERS);
        c.pause().stop();
        assertFalse("da nascosta l'app non ascolta", signals.isOn());
        assertNull(Fake.get(Signals.class, "listener", signals));
    }

    // ---------------------------------------------------------------- immagini

    private void giro(String prefix) throws Exception {
        apri(null);
        Shot.take(a, prefix + "1-controllo", false);
        a.goTo(Section.WIFI);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        Shot.take(a, prefix + "2-wifi", false);
        a.goTo(Section.TRACKERS);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        Shot.take(a, prefix + "3-tracker", false);
        a.open(MainActivity.PAGE_SETTINGS);
        Shot.take(a, prefix + "4-impostazioni", false);
        Aiuti.localizza(a, "ble:AA:BB:CC:DD:EE:01", "AirTag", Symbol.TRACKER);
        Shot.take(a, prefix + "5-localizza", false);
        a.goTo(Section.WIFI);
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        Fake.call(Fake.get(MainActivity.class, "side", a), "setOpen",
            new Class<?>[] {boolean.class}, true);
        Shot.take(a, prefix + "6-barra", false);
    }

    @Test public void foto411() throws Exception {
        giro("n411-");
    }

    @Test @Config(qualifiers = "it-w360dp-h780dp-xhdpi") public void foto360() throws Exception {
        giro("n360-");
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void foto330() throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        giro("n330-");
    }

    @Test @Config(qualifiers = "it-w891dp-h411dp-land-xhdpi") public void fotoOrizzontale()
            throws Exception {
        giro("nland-");
    }

    @Test @Config(qualifiers = "it-w800dp-h1280dp-mdpi") public void fotoTablet()
            throws Exception {
        giro("ntab-");
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xhdpi") public void fotoInglese()
            throws Exception {
        giro("nen-");
    }
}
