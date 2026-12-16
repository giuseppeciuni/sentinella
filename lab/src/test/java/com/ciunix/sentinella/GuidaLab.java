package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.Intent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * La Guida: l'indice, ogni capitolo, che cosa fare con una telecamera e con un tracker, su un
 * telefono comune, stretto con caratteri grandi e in inglese. Protegge una cosa sola che
 * farebbe male: «Componi il 112» apre il telefono con il numero scritto e non chiama da sé.
 * Il resto si controlla guardando le immagini g* in build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GuidaLab {

    private MainActivity apri() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        a.goTo(Section.GUIDE);
        return a;
    }

    private static Verdict.Finding telecamera(Lang lang) {
        Verdict.Finding f = new Verdict.Finding();
        f.key = "mac:00:BC:99:12:34:56";
        f.level = Verdict.Level.ALERT;
        f.symbol = Symbol.CAMERA;
        f.name = "Telecamera Hikvision";
        f.type = Symbol.CAMERA.label(lang);
        f.steps = Advice.forLens(lang);
        return f;
    }

    private static Verdict.Finding tracker(Lang lang) {
        Verdict.Finding f = new Verdict.Finding();
        f.key = "ble:tracker";
        f.source = Verdict.Source.BLUETOOTH;
        f.level = Verdict.Level.ALERT;
        f.symbol = Symbol.TRACKER;
        f.name = "AirTag";
        f.type = Symbol.TRACKER.label(lang);
        f.steps = Advice.forTracker(true, lang);
        return f;
    }

    private void giro(String prefix, boolean every) throws Exception {
        MainActivity a = apri();
        Shot.take(a, prefix + "0-indice", true);
        for (Guide.Topic topic : Guide.order()) {
            if (every || topic == Guide.Topic.FOUND || topic == Guide.Topic.RADAR) {
                a.goTo(Section.GUIDE);
                a.openGuide(topic);
                Shot.take(a, prefix + (Guide.order().indexOf(topic) + 1) + "-"
                    + topic.name().toLowerCase(), true);
            }
        }
        Lang lang = Locales.lang(a);
        a.goTo(Section.GUIDE);
        a.openSteps(telecamera(lang));
        Shot.take(a, prefix + "t-telecamera", true);
        a.goTo(Section.GUIDE);
        a.openSteps(tracker(lang));
        Shot.take(a, prefix + "u-tracker", true);
    }

    /** Uno schermo altissimo: ogni capitolo si vede tutto in una immagine. */
    @Test @Config(qualifiers = "it-w411dp-h4200dp-xhdpi") public void italiano()
        throws Exception {
        giro("g", true);
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void stretto() throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        giro("gs", false);
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xhdpi") public void inglese() throws Exception {
        giro("ge", false);
    }

    /** Il pulsante compone il numero e lascia la chiamata alla persona. */
    @Test public void componeSenzaChiamare() throws Exception {
        MainActivity a = apri();
        a.openSteps(telecamera(Lang.IT));
        View button = Aiuti.testo(a.getWindow().getDecorView(), "Componi il 112");
        assertNotNull("manca «Componi il 112» fra i passi di una telecamera", button);
        Aiuti.tocca(button);
        Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("il pulsante non apre nulla", started);
        assertEquals(Intent.ACTION_DIAL, started.getAction());
        assertEquals("tel:112", String.valueOf(started.getData()));
    }
}
