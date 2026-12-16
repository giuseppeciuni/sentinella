package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Il radar in ogni suo stato, da solo nella pagina: pochi, tanti, tutti sul bordo, nessuno, in
 * ascolto, una cosa scelta, una sospetta, piccolo, tecnico, onde, schermo stretto, inglese.
 * Protegge ciò che una persona vede per prima in ogni sezione: si guarda nelle immagini r*.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RadarLab {

    private MainActivity a;
    private Ui ui;
    private List<Radar.Blip> blips = new ArrayList<>();

    private void apri(boolean heard) throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        a.goTo(Section.GUIDE);
        a.signals().live().stop();
        Fake.set(Signals.class, "heard", a.signals(), heard);
        ui = new Ui(a);
    }

    private RadarPanel pannello(String empty) {
        a.root().removeAllViews();
        RadarPanel panel = new RadarPanel(a, ui, () -> blips);
        if (empty != null) {
            panel.setEmptyText(empty);
        }
        panel.addTo(a.root());
        return panel;
    }

    private static Radar.Blip blip(String key, String name, Symbol symbol, int rssi,
                                   Waves.Tone tone) {
        Radar.Blip blip = new Radar.Blip();
        blip.key = key;
        blip.label = name;
        blip.symbol = symbol;
        blip.rssi = rssi;
        blip.tone = tone;
        blip.technical = key.replace("ble:", "");
        return blip;
    }

    private static Radar.Blip sospetta() {
        Verdict.Finding finding = new Verdict.Finding();
        finding.key = "dev:aa:bb:cc:00:00:01";
        finding.name = "Telecamera IP Tapo C200";
        finding.type = "Telecamera";
        finding.symbol = Symbol.CAMERA;
        finding.level = Verdict.Level.ALERT;
        finding.technical = "192.168.1.23 · aa:bb:cc:00:00:01 · porte 554, 8000";
        return Radar.of(finding, -52);
    }

    private void pochi() {
        blips.clear();
        blips.add(sospetta());
        blips.add(blip("ble:11", "AirTag", Symbol.TRACKER, -63, Waves.Tone.WARN));
        blips.add(blip("ble:12", "Galaxy Watch6", Symbol.WATCH, -50, Waves.Tone.OWN));
        blips.add(blip("ble:13", "JBL Flip 5", Symbol.SPEAKER, -78, Waves.Tone.NORMAL));
        blips.add(blip("ble:14", "Smart TV del soggiorno", Symbol.TV, -90, Waves.Tone.NORMAL));
        blips.add(blip("dev:15", "Router", Symbol.ROUTER, Radar.UNHEARD, Waves.Tone.NORMAL));
    }

    private void tanti() {
        blips.clear();
        blips.add(sospetta());
        blips.add(blip("ble:t", "Tile Mate", Symbol.TRACKER, -88, Waves.Tone.WARN));
        Symbol[] kinds = {Symbol.PHONE, Symbol.HEADPHONES, Symbol.WATCH, Symbol.TV,
            Symbol.BLUETOOTH, Symbol.SPEAKER, Symbol.COMPUTER, Symbol.UNKNOWN};
        for (int i = 0; i < 34; i++) {
            blips.add(blip("ble:" + i, "Cosa " + i, kinds[i % kinds.length],
                -44 - (i * 37) % 56, Waves.Tone.NORMAL));
        }
        for (int i = 0; i < 6; i++) {
            blips.add(blip("dev:" + i, "In rete " + i, Symbol.SMART, Radar.UNHEARD,
                Waves.Tone.NORMAL));
        }
    }

    private void bordo() {
        blips.clear();
        Symbol[] kinds = {Symbol.ROUTER, Symbol.PHONE, Symbol.COMPUTER, Symbol.TV, Symbol.SMART,
            Symbol.PRINTER, Symbol.CAMERA, Symbol.UNKNOWN, Symbol.CONSOLE};
        for (int i = 0; i < kinds.length; i++) {
            Waves.Tone tone = Waves.Tone.NORMAL;
            if (i == 6) {
                tone = Waves.Tone.ALERT;
            } else if (i == 1) {
                tone = Waves.Tone.OWN;
            }
            blips.add(blip("dev:" + i, "Dispositivo " + i, kinds[i], Radar.UNHEARD, tone));
        }
    }

    @Test public void stati() throws Exception {
        apri(true);
        pochi();
        RadarPanel panel = pannello(null);
        Shot.take(a, "r01-pochi", false);
        RadarView view = trova(a.root(), RadarView.class);
        assertNotNull(view);
        assertTrue(view.getContentDescription().toString().contains("Tapo"));

        // Toccare un simbolo lo sceglie; la scelta resta anche se i segnali cambiano
        Radar.Blip tracker = blips.get(1);
        float[] at = posizione(view, tracker);
        assertEquals("ble:11", view.pick(at[0], at[1]).key);
        panel.choose("ble:11");
        blips.add(0, blip("ble:99", "Nuovo", Symbol.CAMERA, -45, Waves.Tone.ALERT));
        panel.refresh();
        Shot.take(a, "r02-scelto", false);
        assertNotNull(Aiuti.testo(a.root(), "AirTag"));
        blips.remove(0);

        panel.choose(blips.get(0).key);
        Shot.take(a, "r03-sospetto", false);

        tanti();
        pannello(null);
        Shot.take(a, "r04-tanti", false);

        bordo();
        pannello(null);
        Shot.take(a, "r05-bordo", false);

        blips.clear();
        pannello("Nessun dispositivo Bluetooth intorno");
        Shot.take(a, "r06-nessuno", false);

        Fake.set(Signals.class, "heard", a.signals(), false);
        pannello(null);
        Shot.take(a, "r07-ascolto", false);

        pochi();
        a.root().removeAllViews();
        LinearLayout night = ui.night();
        night.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        RadarView small = new RadarView(a, ui);
        small.setCompact(true);
        small.show(blips);
        night.addView(small, new LinearLayout.LayoutParams(ui.dp(136), ui.dp(136)));
        RadarView busy = new RadarView(a, ui);
        busy.setCompact(true);
        busy.setBusy(true);
        busy.show(blips);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(ui.dp(136), ui.dp(136));
        beside.topMargin = ui.dp(12);
        night.addView(busy, beside);
        a.root().addView(night, ui.below(8));
        Shot.take(a, "r08-compatto", false);
    }

    @Test public void tecnica() throws Exception {
        apri(true);
        Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        a.goTo(Section.GUIDE);
        pochi();
        RadarPanel panel = pannello(null);
        panel.choose(blips.get(0).key);
        Shot.take(a, "r09-tecnica", false);
    }

    @Test public void onde() throws Exception {
        apri(true);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
        blips.clear();
        for (RadioRules.WifiNet net : Fake.networks()) {
            blips.add(Radar.of(Waves.of(net, ui.lang), ui.lang));
        }
        a.root().removeAllViews();
        RadarPanel panel = new RadarPanel(a, ui, () -> blips);
        WavePanel waves = new WavePanel(a, ui, false);
        panel.setWaves(waves);
        waves.addTo(a.root());
        panel.addTo(a.root());
        Shot.take(a, "r10-reti-radar", false);
        Aiuti.tocca(Aiuti.descritta(a.root(), "Mostra le onde"));
        Shot.take(a, "r11-reti-onde", false);
        // La scelta resta finché l'app è aperta: un pannello nuovo parte dalle onde
        RadarPanel again = new RadarPanel(a, ui, () -> blips);
        again.setWaves(new WavePanel(a, ui, false));
        a.root().removeAllViews();
        again.addTo(a.root());
        assertEquals(View.GONE, trova(a.root(), RadarView.class).getVisibility());
        Aiuti.tocca(Aiuti.descritta(a.root(), "Mostra il radar"));
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void stretto() throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        apri(true);
        a.goTo(Section.GUIDE);
        pochi();
        pannello(null);
        Shot.take(a, "r12-stretto", false);
        tanti();
        pannello(null);
        Shot.take(a, "r13-stretto-tanti", false);
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xhdpi") public void inglese() throws Exception {
        apri(true);
        pochi();
        pannello(null);
        Shot.take(a, "r14-inglese", false);
        bordo();
        pannello(null);
        Shot.take(a, "r15-inglese-bordo", false);
    }

    private static float[] posizione(RadarView view, Radar.Blip blip) throws Exception {
        java.lang.reflect.Method x = RadarView.class.getDeclaredMethod("xOf", Radar.Blip.class);
        java.lang.reflect.Method y = RadarView.class.getDeclaredMethod("yOf", Radar.Blip.class);
        x.setAccessible(true);
        y.setAccessible(true);
        return new float[] {(Float) x.invoke(view, blip), (Float) y.invoke(view, blip)};
    }

    private static <T> T trova(View root, Class<T> type) {
        if (type.isInstance(root)) {
            return type.cast(root);
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = trova(group.getChildAt(i), type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
