package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Il radar in cima a una sezione: pannello scuro, il radar (o le onde, l'altra vista degli stessi
 * segnali), la didascalia che dice che cosa non mostra e, sotto, nel pannello, la cosa scelta
 * con «Localizza». Ogni sezione dice solo che cosa metterci.
 */
class RadarPanel {

    /** Ciò che la sezione mette sul radar, chiesto di nuovo a ogni refresh(). */
    interface Source {
        List<Radar.Blip> blips();
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int RADAR_DP = 290;
    private static final int SWITCH_DP = 96;

    /** Radar oppure onde: la scelta vale per tutte le sezioni finché l'app resta aperta. */
    private static boolean wavesChosen = false;

    private final MainActivity host;
    private final Ui ui;
    private final Source source;
    // Sopravvive ai render: ricorda dove sta ogni punto, così nessuno salta
    private final Radar radar = new Radar();
    private RadarView view;
    private View waveBox;
    private TextView emptyLabel;
    private TextView caption;
    private LinearLayout switcher;
    private LinearLayout chosenBox;
    private String selected = "";
    private String shownCard = "";
    private String emptyText = "";
    private boolean busy = false;
    /** Le onde, seconda vista degli stessi segnali; null dove non ci sono. */
    private WavePanel waves = null;

    RadarPanel(MainActivity host, Ui ui, Source source) {
        this.host = host;
        this.ui = ui;
        this.source = source;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Aggiunge le onde come seconda vista: si passa dall'una all'altra in un angolo. */
    void setWaves(WavePanel newWaves) {
        waves = newWaves;
        if (waves != null) {
            waves.attach(this);
        }
    }

    /** Che cosa dire quando sul radar non c'è nulla. */
    void setEmptyText(String text) {
        emptyText = text;
    }

    /** Mette il radar nella pagina, nel punto in cui si è arrivati. Va chiamato a ogni render. */
    void addTo(LinearLayout box) {
        switcher = null;
        LinearLayout panel = ui.night();
        panel.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        FrameLayout stage = new FrameLayout(host);
        view = new RadarView(host, ui);
        view.setRadar(radar);
        view.setBusy(busy);
        view.setPicker(new RadarView.Picker() {
            @Override
            public void onPick(Radar.Blip blip) {
                choose(blip.key);
            }
        });
        stage.addView(view, new FrameLayout.LayoutParams(MATCH, ui.dp(RADAR_DP)));
        waveBox = null;
        if (waves != null) {
            waveBox = waves.build();
            stage.addView(waveBox, new FrameLayout.LayoutParams(MATCH, WRAP));
        }
        emptyLabel = ui.label("", 15, Ui.NIGHT_TEXT, false);
        emptyLabel.setGravity(Gravity.CENTER);
        emptyLabel.setBackground(ui.rounded(Ui.NIGHT_RAISED, 18));
        emptyLabel.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        emptyLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(WRAP, WRAP,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        low.bottomMargin = ui.dp(30);
        low.leftMargin = ui.dp(16);
        low.rightMargin = ui.dp(16);
        stage.addView(emptyLabel, low);
        if (waves != null) {
            // In alto a destra, dove il radar non mette simboli e le onde lasciano posto
            switcher = ui.line();
            switcher.setBackground(ui.rounded(Ui.NIGHT_RAISED, 24));
            stage.addView(switcher, new FrameLayout.LayoutParams(WRAP, WRAP,
                Gravity.TOP | Gravity.END));
            view.keepTopEnd(ui.dp(SWITCH_DP + 4), ui.dp(52));
        }
        panel.addView(stage, ui.below(0));
        panel.addView(footer(), ui.below(4));
        chosenBox = ui.column();
        panel.addView(chosenBox, ui.below(0));
        shownCard = "";
        box.addView(panel, ui.below(8));
        showView();
        refresh();
    }

    /** Sotto il radar, la didascalia: che cosa il disegno dice e che cosa no. */
    private TextView footer() {
        caption = ui.label("", 13, Ui.NIGHT_SOFT, false);
        caption.setGravity(Gravity.CENTER);
        return caption;
    }

    private FrameLayout viewButton(int drawable, String name, final boolean toWaves,
                                   boolean on) {
        int back = 0x00000000;
        int ink = Ui.NIGHT_SOFT;
        if (on) {
            back = Ui.MINT;
            ink = Ui.NIGHT;
        }
        FrameLayout button = new FrameLayout(host);
        button.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        View disc = new View(host);
        disc.setBackground(ui.circle(back));
        button.addView(disc, new FrameLayout.LayoutParams(ui.dp(38), ui.dp(38), Gravity.CENTER));
        button.addView(ui.icon(drawable, ink, 1),
            new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
        button.setSelected(on);
        ui.makeButton(button, name, new View.OnClickListener() {
            @Override
            public void onClick(View clicked) {
                wavesChosen = toWaves;
                showView();
                refresh();
            }
        });
        return button;
    }

    /** Mostra il radar o le onde, e accende il tasto giusto subito. */
    private void showView() {
        boolean onWaves = wavesChosen && waveBox != null;
        view.setVisibility(View.VISIBLE);
        if (onWaves) {
            view.setVisibility(View.GONE);
        }
        if (waveBox != null) {
            waveBox.setVisibility(View.GONE);
            if (onWaves) {
                waveBox.setVisibility(View.VISIBLE);
            }
        }
        caption.setText(s(R.string.radar_caption));
        if (onWaves) {
            caption.setText(s(R.string.home_wave_caption));
        }
        if (switcher == null || waveBox == null) {
            return;
        }
        switcher.removeAllViews();
        switcher.addView(viewButton(R.drawable.ic_scan, s(R.string.radar_show_radar), false,
            !onWaves));
        switcher.addView(viewButton(R.drawable.ic_waves, s(R.string.radar_show_waves), true,
            onWaves));
    }

    /** Una scelta fatta toccando il radar o le onde. */
    void choose(String key) {
        selected = key;
        refresh();
    }

    /** I segnali sono cambiati, o la scelta: si aggiornano solo il radar e la scheda. */
    void refresh() {
        if (view == null) {
            return;
        }
        List<Radar.Blip> blips = source.blips();
        Radar.Blip chosen = null;
        for (Radar.Blip blip : blips) {
            if (blip.key.equals(selected)) {
                chosen = blip;
            }
        }
        // Resta la cosa scelta finché c'è; se sparisce, la più importante
        if (chosen == null && !blips.isEmpty()) {
            chosen = blips.get(0);
            for (Radar.Blip blip : blips) {
                if (Radar.isFlagged(blip) && !Radar.isFlagged(chosen)) {
                    chosen = blip;
                }
            }
            selected = chosen.key;
        }
        view.show(blips);
        view.select(selected);
        if (waves != null && waveBox != null && waveBox.getVisibility() == View.VISIBLE) {
            waves.update(selected);
        }
        renderEmpty(blips);
        renderChosen(chosen);
    }

    private void renderEmpty(List<Radar.Blip> blips) {
        boolean onWaves = waveBox != null && waveBox.getVisibility() == View.VISIBLE;
        if (!blips.isEmpty() || onWaves) {
            emptyLabel.setVisibility(View.GONE);
            return;
        }
        String text = emptyText;
        if (!host.signals().hasHeard()) {
            text = s(R.string.wave_listening);
        } else if (text.isEmpty()) {
            text = s(R.string.wave_no_signal);
        }
        emptyLabel.setText(text);
        emptyLabel.setVisibility(View.VISIBLE);
    }

    /** La cosa scelta, dentro il pannello: si rifà solo se è cambiato ciò che dice. */
    private void renderChosen(final Radar.Blip blip) {
        if (blip == null) {
            chosenBox.removeAllViews();
            shownCard = "";
            return;
        }
        String near = view.nearness(blip);
        String state = near;
        if (blip.tone == Waves.Tone.OWN && blip.finding == null && blip.key.startsWith("wifi:")) {
            state = s(R.string.wave_connected_network) + " · " + near;
        } else if (!blip.about.isEmpty() && !blip.about.equals(blip.label)) {
            state = blip.about + " · " + near;
        }
        String technical = "";
        if (host.isTechnical()) {
            technical = blip.technical;
            if (blip.rssi != Radar.UNHEARD) {
                technical = blip.rssi + " dBm";
                if (!blip.technical.isEmpty()) {
                    technical = technical + " · " + blip.technical;
                }
            }
        }
        String card = blip.key + "|" + blip.label + "|" + state + "|" + technical + "|"
            + blip.tone + "|" + (blip.finding != null);
        if (card.equals(shownCard)) {
            return;
        }
        shownCard = card;
        chosenBox.removeAllViews();
        LinearLayout box = ui.column();
        box.setBackground(ui.rounded(Ui.NIGHT_RAISED, 20));
        box.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout line = ui.line();
        line.setGravity(Gravity.CENTER_VERTICAL);
        int ink = Ui.glowOf(blip.tone);
        line.addView(ui.badge(Ui.drawableOf(blip.symbol), ink, Ui.NIGHT, 48,
            RadarView.markOf(blip)));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(blip.label, 17, Ui.NIGHT_TEXT, true), 2));
        texts.addView(ui.label(state, 14, Ui.NIGHT_SOFT, false), ui.below(2));
        if (!technical.isEmpty()) {
            texts.addView(ui.mono(technical, 12, Ui.NIGHT_SOFT), ui.below(4));
        }
        line.addView(texts, ui.rest(12));
        if (!blip.key.isEmpty()) {
            line.addView(ui.icon(R.drawable.ic_chevron, Ui.NIGHT_SOFT, 22), ui.beside(6));
            line.setBackground(ui.pressable(ui.rounded(0x00FFFFFF, 14)));
            line.setMinimumHeight(ui.dp(48));
            ui.makeButton(line, s(R.string.radar_open_card, blip.label),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View clicked) {
                        String key = blip.key;
                        if (blip.finding != null) {
                            key = blip.finding.key;
                        }
                        host.openDetail(key);
                    }
                });
        }
        box.addView(line, ui.below(0));
        LinearLayout locate = ui.button(R.drawable.ic_locate, s(R.string.locate_action),
            Ui.MINT, Ui.NIGHT, new View.OnClickListener() {
                @Override
                public void onClick(View clicked) {
                    host.openLocate(blip);
                }
            });
        locate.setContentDescription(s(R.string.locate_name, blip.label));
        box.addView(locate, ui.below(12));
        chosenBox.addView(box, ui.below(10));
    }

    /** Vero mentre un controllo è in corso. */
    void setBusy(boolean isBusy) {
        busy = isBusy;
        if (view != null) {
            view.setBusy(isBusy);
        }
    }
}
