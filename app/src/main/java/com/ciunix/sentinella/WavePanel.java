package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Le onde dal vivo di una sezione, l'altra vista del radar: ogni segnale è una parabola, più
 * alta quanto più è forte. Nella grafica tecnica le reti Wi-Fi stanno ognuna sul suo canale.
 * Sta dentro il pannello del radar (RadarPanel.setWaves), che mostra la cosa scelta: qui ci
 * sono solo il grafico e, nella grafica tecnica, le bande.
 */
class WavePanel {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity host;
    private final Ui ui;
    /** Vero per il Bluetooth, falso per le reti Wi-Fi. */
    private final boolean bluetooth;
    private Waves.Band band = Waves.Band.WIFI_2;
    private String selected = "";
    private WaveView chart;
    private LinearLayout tabsBox;
    private TextView freshness;
    /** Il pannello del radar che la ospita, oppure null se sta da sola. */
    private RadarPanel owner = null;
    /** Ordine in cui le onde stanno nel grafico semplice. */
    private List<String> order = new ArrayList<String>();

    WavePanel(MainActivity host, Ui ui, boolean bluetooth) {
        this.host = host;
        this.ui = ui;
        this.bluetooth = bluetooth;
        if (bluetooth) {
            band = Waves.Band.BLUETOOTH;
        }
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** La ospita un pannello del radar: è lui a metterla nella pagina e a dire la scelta. */
    void attach(RadarPanel panel) {
        owner = panel;
    }

    /**
     * Da sola, senza radar: un pannello scuro con le onde. Dentro un pannello del radar non fa
     * nulla, perché le onde le mostra lui.
     */
    void addTo(LinearLayout box) {
        if (owner != null) {
            return;
        }
        LinearLayout panel = ui.night();
        panel.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), ui.dp(12));
        panel.addView(build(), ui.below(0));
        box.addView(panel, ui.below(12));
        update(selected);
    }

    /** Il grafico, le bande della grafica tecnica e quanto sono fresche le letture. */
    View build() {
        LinearLayout box = ui.column();
        tabsBox = ui.column();
        if (owner != null) {
            // In alto a destra ci sono i tasti del pannello per tornare al radar
            LinearLayout top = ui.line();
            top.setMinimumHeight(ui.dp(52));
            top.addView(tabsBox, ui.rest(0));
            top.addView(new View(host), new LinearLayout.LayoutParams(ui.dp(104), 1));
            box.addView(top, ui.below(0));
        } else {
            box.addView(tabsBox, ui.below(0));
        }
        chart = new WaveView(host, ui);
        chart.setPicker(new WaveView.Picker() {
            @Override
            public void onPick(Waves.Wave wave) {
                selected = wave.key;
                if (owner != null) {
                    owner.choose(wave.key);
                } else {
                    update(selected);
                }
            }
        });
        int height = 250;
        if (isOnAxis()) {
            box.addView(chart, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        } else {
            HorizontalScrollView slider = new HorizontalScrollView(host);
            slider.setFillViewport(true);
            slider.setHorizontalScrollBarEnabled(false);
            slider.addView(chart, new ViewGroup.LayoutParams(WRAP, MATCH));
            box.addView(slider, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        }
        freshness = ui.label("", 12, Ui.NIGHT_SOFT, false);
        freshness.setGravity(Gravity.CENTER);
        box.addView(freshness, ui.below(8));
        renderBands();
        return box;
    }

    /** I segnali sono cambiati: dentro il radar aggiorna tutto il pannello. */
    void refresh() {
        if (owner != null) {
            owner.refresh();
        } else {
            update(selected);
        }
    }

    /** Ridisegna il grafico con questa scelta. */
    void update(String key) {
        if (chart == null) {
            return;
        }
        selected = key;
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        for (Waves.Wave wave : allWaves()) {
            if (isShown(wave)) {
                waves.add(wave);
            }
        }
        if (isOnAxis()) {
            chart.showOnAxis(waves, Waves.axisFor(band, waves));
        } else {
            chart.showSide(stable(waves), false);
        }
        chart.select(selected);
        renderFreshness(waves);
    }

    /** I segnali di questa sezione sentiti adesso, i sospetti per primi. */
    private List<Waves.Wave> allWaves() {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        List<RadioRules.WifiNet> networks = host.signals().networks();
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (!bluetooth && networks != null) {
            for (RadioRules.WifiNet net : networks) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (bluetooth && devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.BLUETOOTH) {
                    waves.add(Waves.of(device, ui.lang));
                }
            }
        }
        Waves.sort(waves);
        return waves;
    }

    /** Nella grafica tecnica ogni rete sta sul suo canale; il Bluetooth lo cambia di continuo. */
    private boolean isOnAxis() {
        return host.isTechnical() && !bluetooth;
    }

    /** Nella grafica tecnica si sceglie la banda: i canali di bande diverse non si confrontano. */
    private void renderBands() {
        tabsBox.removeAllViews();
        if (!isOnAxis()) {
            return;
        }
        final List<Waves.Band> bands = new ArrayList<Waves.Band>();
        bands.add(Waves.Band.WIFI_2);
        bands.add(Waves.Band.WIFI_5);
        if (hasSixGigahertz()) {
            bands.add(Waves.Band.WIFI_6);
        }
        List<String> names = new ArrayList<String>();
        for (Waves.Band item : bands) {
            names.add(item.label);
        }
        tabsBox.addView(ui.segments(null, names.toArray(new String[0]),
            Math.max(0, bands.indexOf(band)), true, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    band = bands.get(index);
                    update(selected);
                }
            }), ui.below(0));
    }

    private boolean hasSixGigahertz() {
        List<RadioRules.WifiNet> networks = host.signals().networks();
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (Waves.bandOf(net) == Waves.Band.WIFI_6) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isShown(Waves.Wave wave) {
        if (band == Waves.Band.BLUETOOTH || wave.band == Waves.Band.BLUETOOTH) {
            return wave.band == band;
        }
        return !host.isTechnical() || wave.band == band;
    }

    /** Nel grafico semplice le onde tengono il posto: se si scambiassero non si toccherebbero. */
    private List<Waves.Wave> stable(List<Waves.Wave> waves) {
        Map<String, Waves.Wave> byKey = new HashMap<String, Waves.Wave>();
        for (Waves.Wave wave : waves) {
            byKey.put(wave.key, wave);
        }
        List<Waves.Wave> ordered = new ArrayList<Waves.Wave>();
        List<String> kept = new ArrayList<String>();
        for (String key : order) {
            if (byKey.containsKey(key)) {
                ordered.add(byKey.remove(key));
                kept.add(key);
            }
        }
        for (Waves.Wave wave : waves) {
            if (byKey.containsKey(wave.key)) {
                // I sospetti nuovi vanno davanti a tutti, gli altri in coda
                if (Waves.isFlagged(wave)) {
                    ordered.add(0, wave);
                    kept.add(0, wave.key);
                } else {
                    ordered.add(wave);
                    kept.add(wave.key);
                }
            }
        }
        order = kept;
        return ordered;
    }

    private void renderFreshness(List<Waves.Wave> waves) {
        String text;
        if (!host.signals().hasHeard()) {
            text = s(R.string.wave_listening);
        } else if (bluetooth && host.signals().devices() == null) {
            text = s(R.string.wave_no_bluetooth);
        } else if (!bluetooth && host.signals().networks() == null) {
            text = s(R.string.wave_no_wifi);
        } else if (waves.isEmpty()) {
            text = s(R.string.wave_no_signal);
        } else if (bluetooth) {
            text = s(R.string.wave_live);
        } else {
            int age = Integer.MAX_VALUE;
            for (RadioRules.WifiNet net : host.signals().networks()) {
                if (!net.connected) {
                    age = Math.min(age, net.age);
                }
            }
            text = s(R.string.wave_tap);
            if (age != Integer.MAX_VALUE) {
                text = text + " " + s(R.string.wave_wifi_age, age);
            }
        }
        freshness.setText(text);
    }
}
