package com.ciunix.sentinella;

import android.view.View;
import android.widget.LinearLayout;

/**
 * Le righe degli elenchi, uguali in ogni sezione: a sinistra che cos'è, in mezzo il nome e lo
 * stato, a destra il pulsante tondo che la localizza. Toccando la riga si apre la sua scheda.
 */
class Rows {

    private final MainActivity host;
    private final Ui ui;

    Rows(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    /**
     * Una riga qualunque. said: ciò che ne dice chi legge lo schermo a voce; open: null se non
     * ha una scheda; locate: null se non c'è nulla da localizzare.
     */
    LinearLayout row(View badge, View texts, String name, String said, View.OnClickListener open,
                     View.OnClickListener locate) {
        View button = null;
        if (locate != null) {
            button = ui.iconButton(R.drawable.ic_locate, host.getString(R.string.locate_name,
                name), Ui.BRAND, locate);
            button.setBackground(ui.pressable(ui.circle(Ui.BRAND_TINT)));
        }
        LinearLayout box = ui.actionRow(badge, texts, button, Ui.CARD);
        if (open != null) {
            ui.makeButton(box, said, open);
        }
        return box;
    }

    /** Nome e stato, e nella grafica tecnica i dati. */
    LinearLayout texts(String name, String state, String technical) {
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(name, 17, Ui.TEXT, true), 2));
        if (!state.isEmpty()) {
            texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        }
        if (host.isTechnical() && !technical.isEmpty()) {
            texts.addView(ui.mono(technical, 12, Ui.SOFT), ui.below(4));
        }
        return texts;
    }

    /** La riga di una cosa sul radar. */
    LinearLayout of(final Radar.Blip blip) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (blip.tone == Waves.Tone.ALERT) {
            ink = Ui.ALERT;
            mark = "!";
        } else if (blip.tone == Waves.Tone.WARN) {
            ink = Ui.WARN;
        } else if (blip.tone == Waves.Tone.OWN) {
            ink = Ui.BRAND;
        }
        View badge = ui.badge(Ui.drawableOf(blip.symbol), ink, Ui.tintOf(ink), 48, mark);
        if (blip.finding != null) {
            badge = ui.badge(blip.finding, 48);
        }
        String near = host.getString(R.string.radar_unheard);
        if (blip.rssi != Radar.UNHEARD) {
            near = RadioRules.nearnessShort(blip.rssi, ui.lang);
        }
        String state = near;
        if (!blip.about.isEmpty() && !blip.about.equals(blip.label)) {
            state = blip.about + " · " + near;
        }
        View.OnClickListener open = null;
        if (blip.finding != null) {
            open = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openDetail(blip.finding.key);
                }
            };
        }
        return row(badge, texts(blip.label, state, blip.technical), blip.label,
            blip.label + ", " + state, open, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(blip);
                }
            });
    }
}
