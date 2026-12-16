package com.ciunix.sentinella;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.List;

/**
 * Il radar in cima a una sezione: pannello scuro, la didascalia che dice che cosa non mostra e,
 * sotto, la cosa scelta con «Localizza». Ogni sezione dice solo che cosa metterci.
 */
class RadarPanel {

    /** Ciò che la sezione mette sul radar, chiesto di nuovo a ogni refresh(). */
    interface Source {
        List<Radar.Blip> blips();
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private final MainActivity host;
    private final Ui ui;
    private final Source source;
    private RadarView view;
    private LinearLayout chosenBox;
    private String selected = "";
    private String emptyText = "";
    /** Le onde, seconda vista degli stessi segnali; null dove non ci sono. */
    private WavePanel waves = null;

    RadarPanel(MainActivity host, Ui ui, Source source) {
        this.host = host;
        this.ui = ui;
        this.source = source;
    }

    /** Aggiunge le onde come seconda vista: si passa dall'una all'altra in un angolo. */
    void setWaves(WavePanel newWaves) {
        waves = newWaves;
    }

    /** Che cosa dire quando sul radar non c'è nulla. */
    void setEmptyText(String text) {
        emptyText = text;
    }

    /** Mette il radar nella pagina, nel punto in cui si è arrivati. Va chiamato a ogni render. */
    void addTo(LinearLayout box) {
        LinearLayout panel = ui.night();
        panel.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), ui.dp(12));
        view = new RadarView(host, ui);
        view.setPicker(new RadarView.Picker() {
            @Override
            public void onPick(Radar.Blip blip) {
                selected = blip.key;
                refresh();
            }
        });
        panel.addView(view, new LinearLayout.LayoutParams(MATCH, ui.dp(300)));
        panel.addView(ui.label(host.getString(R.string.radar_caption), 13, Ui.NIGHT_SOFT, false),
            ui.below(6));
        box.addView(panel, ui.below(8));
        chosenBox = ui.column();
        box.addView(chosenBox, ui.below(0));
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
        if (chosen == null && !blips.isEmpty()) {
            chosen = blips.get(0);
            selected = chosen.key;
        }
        view.show(blips);
        view.select(selected);
        chosenBox.removeAllViews();
        if (chosen != null) {
            chosenBox.addView(host.rows().of(chosen), ui.below(10));
        }
    }

    /** Vero mentre un controllo è in corso. */
    void setBusy(boolean busy) {
        if (view != null) {
            view.setBusy(busy);
        }
    }
}
