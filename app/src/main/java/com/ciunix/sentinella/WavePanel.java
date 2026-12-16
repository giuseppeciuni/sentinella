package com.ciunix.sentinella;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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
 * Mentre i segnali arrivano si aggiornano solo il grafico e la scheda: ridisegnando tutto non
 * si riuscirebbe a toccare nulla.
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
    private LinearLayout chosenBox;
    private TextView freshness;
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

    /** Mette il grafico nella pagina, nel punto in cui si è arrivati. */
    void addTo(LinearLayout box) {
        tabsBox = ui.column();
        box.addView(tabsBox, ui.below(10));
        LinearLayout panel = ui.night();
        panel.setPadding(ui.dp(10), ui.dp(14), ui.dp(10), ui.dp(10));
        chart = new WaveView(host, ui);
        chart.setPicker(new WaveView.Picker() {
            @Override
            public void onPick(Waves.Wave wave) {
                selected = wave.key;
                refresh();
            }
        });
        int height = 270;
        if (isOnAxis()) {
            panel.addView(chart, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        } else {
            HorizontalScrollView slider = new HorizontalScrollView(host);
            slider.setFillViewport(true);
            slider.setHorizontalScrollBarEnabled(false);
            slider.addView(chart, new ViewGroup.LayoutParams(WRAP, MATCH));
            panel.addView(slider, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        }
        box.addView(panel, ui.below(12));
        chosenBox = ui.column();
        box.addView(chosenBox, ui.below(0));
        freshness = ui.label("", 14, Ui.SOFT, false);
        box.addView(freshness, ui.below(12));
        renderBands();
        refresh();
    }

    /** I segnali sono cambiati, o la scelta. */
    void refresh() {
        if (chart == null) {
            return;
        }
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        for (Waves.Wave wave : allWaves()) {
            if (isShown(wave)) {
                waves.add(wave);
            }
        }
        Waves.Wave chosen = null;
        for (Waves.Wave wave : waves) {
            if (wave.key.equals(selected)) {
                chosen = wave;
            }
        }
        if (chosen == null && !waves.isEmpty()) {
            chosen = waves.get(0);
            selected = chosen.key;
        }
        if (isOnAxis()) {
            chart.showOnAxis(waves, Waves.axisFor(band, waves));
        } else {
            chart.showSide(stable(waves), false);
        }
        chart.select(selected);
        renderChosen(chosen);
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
            Math.max(0, bands.indexOf(band)), false, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    band = bands.get(index);
                    selected = "";
                    refresh();
                }
            }));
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

    private void renderChosen(final Waves.Wave wave) {
        chosenBox.removeAllViews();
        if (wave == null) {
            return;
        }
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(waveBadge(wave, 50));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(wave.label, 18, Ui.TEXT, true), 2));
        String about = RadioRules.nearness(wave.rssi, ui.lang);
        if (wave.tone == Waves.Tone.OWN) {
            about = s(R.string.wave_connected_network) + " · " + about;
        } else if (!wave.symbol.label(ui.lang).equals(wave.label)) {
            about = wave.symbol.label(ui.lang) + " · " + about;
        }
        texts.addView(ui.label(about, 15, Ui.SOFT, false));
        if (host.isTechnical()) {
            texts.addView(ui.mono(wave.technical, 12, Ui.SOFT), ui.below(4));
        }
        line.addView(texts, ui.rest(12));
        box.addView(line);
        box.addView(ui.primary(R.drawable.ic_locate, s(R.string.locate_action),
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openLocate(Radar.of(wave, ui.lang));
            }
        }), ui.below(12));
        chosenBox.addView(box, ui.below(12));
    }

    private FrameLayout waveBadge(Waves.Wave wave, int sizeDp) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (wave.tone == Waves.Tone.ALERT) {
            ink = Ui.ALERT;
            mark = "!";
        } else if (wave.tone == Waves.Tone.WARN) {
            ink = Ui.WARN;
        } else if (wave.tone == Waves.Tone.OWN) {
            ink = Ui.BRAND;
        }
        return ui.badge(Ui.drawableOf(wave.symbol), ink, Ui.tintOf(ink), sizeDp, mark);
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
