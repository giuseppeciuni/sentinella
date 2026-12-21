package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.content.Intent;
import android.webkit.WebView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.lang.reflect.Method;

/**
 * Ogni pagina si apre nelle due grafiche senza errori, «Lo conosco» resiste alla rilettura del
 * censimento, la pagina di amministrazione non espone file e il controllo continuo si avvia e si
 * ferma senza lasciare sveglie.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OgniPagina {
    @Test public void everyPageOpens() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.get(); c.create().start().resume().visible();
        Fake.install(a);
        for (int mode = 0; mode < 2; mode++) {
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, mode == 1);
            for (String page : new String[] {"home", "wifi", "bluetooth", "trackers", "look", "guide", "room", "guard", "settings", "history", "historyNet", "positions", "position", "chapter"}) {
                Aiuti.vai(a, page);
                Shot.take(a, "y", false);
            }
            a.openDetail("mac:44:19:B6:12:34:56"); Shot.take(a, "y", false);
            a.open("name"); Shot.take(a, "y", false);
            a.openTech("mac:44:19:B6:12:34:56"); Shot.take(a, "y", false);
            a.openBlock("mac:44:19:B6:12:34:56", RouterSteps.Aim.BLOCK); Shot.take(a, "y", false);
        }
        // L'utente dice di conoscere la telecamera: sparisce dai sospetti, anche dopo la rilettura del file
        int before = Inspector.getLastOutcome().verdict.activeCount();
        Inspector.setKnown(a, "mac:44:19:B6:12:34:56", "Telecamera del cortile", Symbol.CAMERA);
        assertEquals(before - 1, Inspector.getLastOutcome().verdict.activeCount());
        Fake.set(Inspector.class, "census", null, null); Fake.set(Inspector.class, "shownCensus", null, null);
        assertEquals("Telecamera del cortile", Inspector.census(a).knownFor("mac:44:19:B6:12:34:56").name);
        c.pause().stop().destroy();
    }
    @Test public void adminPage() throws Exception {
        Intent i = new Intent(RuntimeEnvironment.getApplication(), AdminActivity.class);
        i.putExtra("name", "IPC Salotto"); i.putExtra("ip", "192.168.1.64"); i.putExtra("url", "http://192.168.1.64/");
        ActivityController<AdminActivity> c = Robolectric.buildActivity(AdminActivity.class, i);
        AdminActivity a = c.create().start().resume().visible().get();
        Shot.take(a, "30-pagina-senza-wifi", false);
        Method m = AdminActivity.class.getDeclaredMethod("createWeb"); m.setAccessible(true);
        assertTrue((Boolean) m.invoke(a));
        Fake.call(a, "hidePanel", new Class<?>[0]);
        WebView w = (WebView) Fake.get(AdminActivity.class, "web", a);
        assertTrue(w.getSettings().getJavaScriptEnabled());
        assertFalse(w.getSettings().getAllowFileAccess());
        assertEquals("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36",
            AdminActivity.anonymous("Mozilla/5.0 (Linux; Android 14; moto g(7) Build/X; wv) AppleWebKit/537.36 Version/4.0 Chrome/130.0.0.0 Mobile Safari/537.36"));
        Fake.call(a, "askPassword", new Class<?>[] {boolean.class}, true);
        Shot.take(a, "31-pagina", false);
        c.pause().stop().destroy();
    }
    @Test public void guardStartsAndTicks() throws Exception {
        Aiuti.prepara();
        GuardService s = Robolectric.buildService(GuardService.class).create().get();
        assertNotNull(Fake.get(GuardService.class, "running", null));
        android.app.AlarmManager am = (android.app.AlarmManager) s.getSystemService("alarm");
        assertNotNull(org.robolectric.Shadows.shadowOf(am).peekNextScheduledAlarm());
        s.onDestroy();
        assertNull(Fake.get(GuardService.class, "running", null));
        assertNull(org.robolectric.Shadows.shadowOf(am).peekNextScheduledAlarm());
    }
}
