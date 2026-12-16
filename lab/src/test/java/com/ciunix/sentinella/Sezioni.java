package com.ciunix.sentinella;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Le sei sezioni e la barra laterale, con dati e segnali finti: su un telefono comune, in inglese,
 * nella grafica tecnica e su uno schermo stretto con caratteri grandi. Protegge l'impianto
 * dell'app: si controlla guardando le immagini z* in build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Sezioni {

    private MainActivity a;

    private void giro(String prefix, boolean technical) throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        if (technical) {
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        }
        for (Section section : Section.values()) {
            a.goTo(section);
            if (section != Section.CHECK && section != Section.GUIDE) {
                Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
            }
            Shot.take(a, prefix + (section.ordinal() + 1) + "-" + section.name().toLowerCase(), false);
            Shot.take(a, prefix + (section.ordinal() + 1) + "-" + section.name().toLowerCase() + "-tutta", true);
        }
        a.goTo(Section.CHECK);
        Fake.call(Fake.get(MainActivity.class, "side", a), "setOpen", new Class<?>[] {boolean.class}, true);
        Shot.take(a, prefix + "7-barra", false);
    }

    @Test public void italiano() throws Exception {
        giro("z", false);
    }

    @Test public void tecnica() throws Exception {
        giro("zt", true);
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void stretto() throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        giro("zs", false);
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xhdpi") public void inglese() throws Exception {
        giro("ze", false);
    }
}
