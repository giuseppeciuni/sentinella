package com.ciunix.sentinella;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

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
        String locateName = host.getString(R.string.locate_name, name);
        LinearLayout content = ui.line();
        content.addView(badge);
        LinearLayout box = ui.line();
        if (locate != null && ui.isCramped()) {
            // Accanto al testo il pulsante lascerebbe al nome poche lettere per riga
            LinearLayout column = ui.column();
            column.addView(texts);
            column.addView(locateChip(locateName, locate), ui.beside(0));
            content.addView(column, ui.rest(12));
            box.addView(content, ui.rest(0));
        } else {
            content.addView(texts, ui.rest(12));
            box.addView(content, ui.rest(0));
            if (locate != null) {
                box.addView(locateButton(locateName, locate), ui.beside(4));
            }
        }
        box.setBackground(ui.pressable(ui.rounded(Ui.CARD, 20)));
        box.setPadding(ui.dp(12), ui.dp(12), ui.dp(6), ui.dp(12));
        if (locate == null) {
            box.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        }
        if (open != null) {
            ui.makeButton(box, said, open);
        }
        return box;
    }

    /** Apre la scheda di una cosa dalla sua chiave: tutto ciò che si trova ne ha una. */
    View.OnClickListener opener(final String key) {
        if (key.isEmpty()) {
            return null;
        }
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openDetail(key);
            }
        };
    }

    /** Il pulsante tondo che localizza: disegnato da 44 dp, si tocca su 48. */
    FrameLayout locateButton(String said, View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(host);
        box.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        View disc = new View(host);
        disc.setBackground(ui.circle(Ui.BRAND_TINT));
        box.addView(disc, new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.CENTER));
        box.setBackground(ui.pressable(ui.circle(0x00FFFFFF)));
        box.addView(ui.icon(R.drawable.ic_locate, Ui.BRAND, 1), new FrameLayout.LayoutParams(
            ui.dp(24), ui.dp(24), Gravity.CENTER));
        ui.makeButton(box, said, listener);
        return box;
    }

    /** Lo stesso comando con il nome scritto, sotto i testi dove il posto è poco. */
    private LinearLayout locateChip(String said, View.OnClickListener listener) {
        LinearLayout chip = ui.chipButton(R.drawable.ic_locate,
            host.getString(R.string.locate_action), Ui.BRAND_TINT, Ui.BRAND, listener);
        chip.setContentDescription(said);
        LinearLayout.LayoutParams params = ui.beside(0);
        params.topMargin = ui.dp(8);
        chip.setLayoutParams(params);
        return chip;
    }

    /** Nome e stato, e nella grafica tecnica i dati. */
    LinearLayout texts(String name, String state, String technical) {
        return texts(name, state, technical, null);
    }

    /**
     * Nome e stato con una riga in più sotto lo stato, per esempio un'etichetta come «Nuovo»
     * (vedi tag); extra null se non serve.
     */
    LinearLayout texts(String name, String state, String technical, View extra) {
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(name, 17, Ui.TEXT, true), 2));
        if (!state.isEmpty()) {
            texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        }
        if (extra != null) {
            LinearLayout.LayoutParams params = ui.beside(0);
            params.topMargin = ui.dp(6);
            texts.addView(extra, params);
        }
        if (host.isTechnical() && !technical.isEmpty()) {
            texts.addView(ui.mono(technical, 12, Ui.SOFT), ui.below(4));
        }
        return texts;
    }

    /** Etichetta piccola per la riga in più: rosso, ambra, verde o grigio come i badge. */
    TextView tag(String text, int ink) {
        TextView view = ui.label(text, 13, ink, true);
        view.setBackground(ui.rounded(Ui.tintOf(ink), 10));
        view.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
        view.setIncludeFontPadding(false);
        view.setSingleLine(true);
        return view;
    }

    // ---------------------------------------------------------------- tentativi

    /**
     * L'ultimo tentativo di collegarsi a questa cosa, come etichetta: verde se è riuscito, rossa
     * con il motivo se non è riuscito, grigia se è in corso. Null se non ce n'è.
     */
    TextView attempt(String key) {
        Attempts.Attempt last = Attempts.of(key);
        if (last == null) {
            return null;
        }
        TextView view = tag(Attempts.label(last, ui.lang), attemptInk(last));
        // Il motivo può essere lungo: va a capo invece di sparire
        view.setSingleLine(false);
        view.setMaxLines(3);
        return view;
    }

    /** Il bordo della riga nel colore dell'esito, perché si veda anche scorrendo in fretta. */
    void markAttempt(View row, String key) {
        Attempts.Attempt last = Attempts.of(key);
        if (last == null || last.result == Attempts.Result.TRYING) {
            return;
        }
        GradientDrawable shape = ui.rounded(Ui.CARD, 20);
        shape.setStroke(ui.dp(2), attemptInk(last));
        row.setBackground(ui.pressable(shape));
    }

    /** Ciò che ne dice chi legge lo schermo a voce, con l'ultimo tentativo se c'è. */
    String saidOf(String name, String state, String key) {
        String said = name + ", " + state;
        Attempts.Attempt last = Attempts.of(key);
        if (last != null) {
            said = said + ", " + Attempts.label(last, ui.lang);
        }
        return said;
    }

    /** Ciò che dell'etichetta si vede, per sapere quando rifare la riga. */
    static String attemptLook(String key) {
        Attempts.Attempt last = Attempts.of(key);
        if (last == null) {
            return "";
        }
        return last.look();
    }

    private static int attemptInk(Attempts.Attempt last) {
        if (last.result == Attempts.Result.DONE) {
            return Ui.ONLINE;
        }
        if (last.result == Attempts.Result.FAILED) {
            return Ui.ALERT;
        }
        return Ui.NEUTRAL;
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
        String key = blip.key;
        if (blip.finding != null) {
            key = blip.finding.key;
        }
        return row(badge, texts(blip.label, state, blip.technical), blip.label,
            blip.label + ", " + state, opener(key), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(blip);
                }
            });
    }
}
