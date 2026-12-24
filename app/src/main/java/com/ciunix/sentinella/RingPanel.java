package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Riquadro «Fallo suonare», uguale nella scheda di un tracker e nella ricerca a piedi. Chiede
 * conferma ogni volta, racconta a che punto è Ringer e dice sempre che cosa conviene fare.
 * Chi lascia la pagina ferma anche il suono: il pulsante «Ferma» sta solo qui.
 * Un Tile suona solo con la sua chiave: chi è il proprietario la scrive qui, una volta.
 */
class RingPanel {

    private static final String PREFIX = "ble:";

    private final MainActivity host;
    private final Ui ui;
    private final boolean night;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Segnale a cui si riferisce il riquadro: "ble:" e l'indirizzo. */
    private String key = "";
    /** Null se quel segnale non è un tracker, o non lo so ancora. */
    private RadioRules.Tracker tracker = null;
    private LinearLayout box = null;
    /** Tentativo in corso, null se non ce n'è. */
    private Ringer ringer = null;
    /** Ultimo stato raccontato da Ringer, null prima di cominciare. */
    private Ringer.Stage stage = null;
    private boolean stoppable = false;
    private String trace = "";

    /** Si accorge da sé quando la pagina cambia, o quando l'app va in secondo piano. */
    private class Box extends LinearLayout {
        Box() {
            super(host);
            setOrientation(VERTICAL);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) {
                // Un ridisegno toglie il riquadro e lo rimette subito: lo saprò fra un attimo
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (box.getWindowVisibility() != VISIBLE) {
                            leave();
                        }
                    }
                });
            }
        }
    }

    RingPanel(MainActivity host, Ui ui, boolean night) {
        this.host = host;
        this.ui = ui;
        this.night = night;
    }

    private String s(int id) {
        return host.getString(id);
    }

    /** Vero mentre si cerca, ci si collega o si suona. */
    boolean isBusy() {
        return ringer != null;
    }

    /** Da vero a falso la radio serve qui: chi ospita il riquadro può smettere di ascoltare. */
    void onBusy(boolean busy) {
    }

    // ---------------------------------------------------------------- pagina

    /** Aggiunge il riquadro in fondo alla pagina; ciò che era in corso continua. */
    void addTo(String newKey) {
        if (!newKey.equals(key)) {
            leave();
            key = newKey;
            tracker = null;
        }
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null) {
            learn(outcome.input.bluetooth);
        }
        learn(host.signals().devices());
        if (stage == Ringer.Stage.UNAVAILABLE) {
            host.addListeningFixes();
        }
        box = new Box();
        host.root().addView(box, ui.below(0));
        draw();
    }

    /** Dati freschi dall'ascolto dal vivo: solo ora posso sapere che tracker è. */
    void hear(List<RadioRules.BleDevice> devices) {
        if (learn(devices) && stage == null) {
            draw();
        }
    }

    /** Cerca il tracker fra i dispositivi sentiti. Vero se ne so qualcosa di nuovo. */
    private boolean learn(List<RadioRules.BleDevice> devices) {
        if (devices == null || isBusy()) {
            return false;
        }
        for (RadioRules.BleDevice device : devices) {
            if (device.tracker != null && key.equals(PREFIX + device.address)) {
                boolean fresh = tracker == null || !tracker.type.equals(device.tracker.type)
                    || tracker.state != device.tracker.state;
                tracker = device.tracker;
                return fresh;
            }
        }
        return false;
    }

    /**
     * La pagina se ne va: se suona gli chiedo di smettere e la radio torna libera. Non basta
     * aspettare che il riquadro sparisca dallo schermo: la sezione dopo resterebbe senza ascolto.
     */
    void stop() {
        leave();
    }

    /** Fine, qualunque cosa stesse succedendo: se suona gli chiedo di smettere. */
    private void leave() {
        stage = null;
        if (ringer != null) {
            ringer.leave();
            ringer = null;
            onBusy(false);
            Attempts.stopped(key, Attempts.Kind.RING);
        }
    }

    // ---------------------------------------------------------------- suono

    boolean isTile() {
        return tracker != null && tracker.type.equals(Chime.TILE_TYPE);
    }

    /** La chiave di questo Tile, null se non è un Tile o la persona non l'ha scritta. */
    private byte[] tileKey() {
        if (!isTile()) {
            return null;
        }
        return TileTalk.key(RemoteStore.tileKey(host, key));
    }

    private void askTileKey() {
        final EditText field = ui.field(s(R.string.tile_key_hint), "");
        field.setContentDescription(s(R.string.tile_key_title));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        content.addView(ui.label(s(R.string.tile_key_text), 16, Ui.TEXT, false));
        content.addView(field, ui.below(12));
        ScrollView scroll = new ScrollView(host);
        scroll.addView(content);
        AlertDialog.Builder builder = new AlertDialog.Builder(host)
            .setTitle(s(R.string.tile_key_title))
            .setView(scroll)
            .setPositiveButton(s(R.string.rem_save), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    saveTileKey(field.getText().toString().trim());
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null);
        if (tileKey() != null) {
            builder.setNeutralButton(s(R.string.tile_key_forget),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        RemoteStore.saveTileKey(host, key, "");
                        stage = null;
                        draw();
                    }
                });
        }
        builder.show();
    }

    private void saveTileKey(String typed) {
        if (TileTalk.key(typed) == null) {
            host.toast(s(R.string.tile_key_bad));
            return;
        }
        // Non basta a segnarlo suo: se la chiave è di un altro Tile, questo può essere quello che
        // qualcuno le ha messo addosso. Lo dice il Tile, suonando
        RemoteStore.saveTileKey(host, key, typed);
        stage = null;
        host.render();
    }

    /** Prima di ogni suono, anche quando si riprova: intorno può essere cambiato chi c'è. */
    private void ask() {
        if (tileKey() != null) {
            // È suo: non c'è nessuno da cui guardarsi
            start();
            return;
        }
        String text = s(R.string.ring_confirm_text);
        if (Chime.offer(tracker) == Chime.Offer.MAYBE) {
            text = text + "\n\n" + s(R.string.ring_confirm_maybe);
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.ring_confirm_title))
            .setMessage(text)
            .setPositiveButton(s(R.string.ring_button), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    start();
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    private void start() {
        if (isBusy() || box.getWindowVisibility() != View.VISIBLE) {
            return;
        }
        ringer = new Ringer(host, key.substring(PREFIX.length()), tracker, tileKey(),
            new Ringer.Watcher() {
                @Override
                public void onStage(Ringer.Stage newStage, boolean canStop, String newTrace) {
                    tell(newStage, canStop, newTrace);
                }
            });
        stage = Ringer.Stage.SEARCHING;
        trace = "";
        Attempts.trying(key, Attempts.Kind.RING);
        onBusy(true);
        draw();
        ringer.start();
    }

    private void tell(Ringer.Stage newStage, boolean canStop, String newTrace) {
        stage = newStage;
        stoppable = canStop;
        trace = newTrace;
        record(key, newStage);
        // Obbedisce solo a chi ha la sua chiave: se suona è suo, e non è più da segnalare
        boolean proven = stage == Ringer.Stage.RINGING && tileKey() != null
            && !Inspector.trustedKeys(host).contains(key);
        if (proven) {
            Inspector.setTrusted(host, key, true);
        }
        if (stage.isOver()) {
            ringer = null;
            onBusy(false);
        }
        if (stage == Ringer.Stage.UNAVAILABLE || (proven && !night)) {
            // Con la pagina intera compaiono i pulsanti per accendere ciò che manca, o che è suo
            host.render();
        } else {
            draw();
        }
    }

    /**
     * Lo dice agli elenchi. Un comando arrivato è un collegamento riuscito, anche se il
     * tracker non dice se suona.
     */
    private static void record(String key, Ringer.Stage stage) {
        Attempts.Kind ring = Attempts.Kind.RING;
        switch (stage) {
            case RINGING:
            case SENT:
            case FINISHED:
            case CUT:
            case UNCONFIRMED:
                Attempts.done(key, ring);
                break;
            case STOPPED:
                Attempts.stopped(key, ring);
                break;
            case REFUSED:
                Attempts.failed(key, ring, Attempts.Why.REFUSED);
                break;
            case WRONG_KEY:
                Attempts.failed(key, ring, Attempts.Why.WRONG_KEY);
                break;
            case CLOSED:
                Attempts.failed(key, ring, Attempts.Why.CLOSED);
                break;
            case NOT_FOUND:
                Attempts.failed(key, ring, Attempts.Why.NOT_HEARD);
                break;
            case SILENT:
                Attempts.failed(key, ring, Attempts.Why.NO_ANSWER);
                break;
            case BUSY:
            case UNAVAILABLE:
                Attempts.failed(key, ring, Attempts.Why.RADIO);
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- disegno

    private void draw() {
        box.removeAllViews();
        // Chi ascolta non tocca lo schermo: se si spegnesse, la pagina si chiuderebbe e il
        // suono con lei
        box.setKeepScreenOn(isBusy());
        if (stage != null) {
            drawStage();
        } else if (tracker != null) {
            drawOffer();
        }
    }

    private void drawOffer() {
        int ink = Ui.BRAND;
        int back = Ui.BRAND_TINT;
        int soft = Ui.SOFT;
        if (night) {
            ink = Ui.NIGHT_TEXT;
            back = Ui.NIGHT_RAISED;
            soft = Ui.NIGHT_SOFT;
        }
        boolean mine = tileKey() != null;
        if (mine || Chime.offer(tracker) != Chime.Offer.NO) {
            box.addView(ui.button(R.drawable.ic_volume, s(R.string.ring_button), back, ink,
                askListener), ui.below(12));
        } else {
            box.addView(ui.label(Chime.whyNot(tracker, ui.lang), 15, soft, false), ui.below(14));
        }
        if (isTile() && !night) {
            int text = R.string.tile_key_add;
            if (mine) {
                text = R.string.tile_key_change;
            }
            box.addView(ui.secondary(R.drawable.ic_key, s(text), keyListener), ui.below(12));
        }
    }

    private void drawStage() {
        LinearLayout card = ui.card();
        int ink = Ui.TEXT;
        int soft = Ui.SOFT;
        if (night) {
            card.setBackground(ui.rounded(Ui.NIGHT_RAISED, 22));
            ink = Ui.NIGHT_TEXT;
            soft = Ui.NIGHT_SOFT;
        }
        int[] words = words();
        LinearLayout line = ui.line();
        line.addView(mark());
        line.addView(ui.label(s(words[0]), 18, ink, true), ui.rest(12));
        card.addView(line);
        card.addView(ui.label(s(words[1]), 16, ink, false), ui.below(10));
        if (stage == Ringer.Stage.FINISHED || stage == Ringer.Stage.UNCONFIRMED) {
            card.addView(ui.label(s(R.string.ring_silence), 15, soft, false), ui.below(8));
        }
        if (host.isTechnical() && !trace.isEmpty()) {
            TextView lines = ui.mono(trace, 12, soft);
            lines.setTextIsSelectable(true);
            card.addView(lines, ui.below(10));
        }
        addButton(card);
        box.addView(card, ui.below(12));
        // Lo stato e il suo pulsante devono vedersi senza andarli a cercare
        box.post(new Runnable() {
            @Override
            public void run() {
                box.requestRectangleOnScreen(new Rect(0, 0, box.getWidth(), box.getHeight()));
            }
        });
    }

    /** Titolo e spiegazione dello stato: che cosa succede, e che cosa fare adesso. */
    private int[] words() {
        switch (stage) {
            case SEARCHING:
                return new int[] {R.string.ring_searching, R.string.ring_searching_text};
            case CONNECTING:
                return new int[] {R.string.ring_connecting, R.string.ring_connecting_text};
            case RINGING:
                return new int[] {R.string.ring_now, R.string.ring_now_text};
            case SENT:
                if (stoppable) {
                    return new int[] {R.string.ring_sent, R.string.ring_sent_text};
                }
                return new int[] {R.string.ring_sent, R.string.ring_sent_unstoppable};
            case STOPPING:
                return new int[] {R.string.ring_stopping, R.string.ring_stopped_text};
            case STOPPED:
                return new int[] {R.string.ring_stopped, R.string.ring_stopped_text};
            case FINISHED:
                return new int[] {R.string.ring_finished, R.string.ring_finished_text};
            case CUT:
                return new int[] {R.string.ring_cut, R.string.ring_cut_text};
            case UNCONFIRMED:
                return new int[] {R.string.ring_unconfirmed, R.string.ring_unconfirmed_text};
            case REFUSED:
                if (tileKey() != null) {
                    return new int[] {R.string.ring_refused, R.string.tile_refused_text};
                }
                return new int[] {R.string.ring_refused, R.string.ring_refused_text};
            case CLOSED:
                return new int[] {R.string.ring_closed, R.string.ring_closed_text};
            case WRONG_KEY:
                return new int[] {R.string.tile_wrong, R.string.tile_wrong_text};
            case NOT_FOUND:
                if (tileKey() != null) {
                    return new int[] {R.string.ring_not_found, R.string.tile_busy_text};
                }
                return new int[] {R.string.ring_not_found, R.string.ring_not_found_text};
            case SILENT:
                if (tileKey() != null) {
                    return new int[] {R.string.ring_silent, R.string.tile_busy_text};
                }
                return new int[] {R.string.ring_silent, R.string.ring_silent_text};
            case BUSY:
                return new int[] {R.string.ring_busy, R.string.ring_busy_text};
            default:
                return new int[] {R.string.ring_unavailable, R.string.ring_unavailable_text};
        }
    }

    /** Vero negli stati in cui il comando è partito: può aver suonato. */
    private boolean mayHaveRung() {
        return stage == Ringer.Stage.FINISHED || stage == Ringer.Stage.STOPPED
            || stage == Ringer.Stage.CUT || stage == Ringer.Stage.UNCONFIRMED;
    }

    /** Una rotella finché c'è da aspettare, poi un'icona. */
    private View mark() {
        boolean waiting = stage == Ringer.Stage.SEARCHING || stage == Ringer.Stage.CONNECTING
            || stage == Ringer.Stage.STOPPING;
        int icon = R.drawable.ic_info;
        int ink = Ui.WARN;
        if (stage == Ringer.Stage.RINGING || stage == Ringer.Stage.SENT || waiting) {
            icon = R.drawable.ic_volume;
            ink = Ui.BRAND;
        } else if (mayHaveRung()) {
            icon = R.drawable.ic_volume_off;
            ink = Ui.NEUTRAL;
        }
        int tint = Ui.tintOf(ink);
        if (night) {
            tint = Ui.NIGHT;
            if (ink == Ui.BRAND) {
                ink = Ui.MINT;
            } else if (ink == Ui.WARN) {
                ink = Ui.WARN_GLOW;
            } else {
                ink = Ui.NIGHT_SOFT;
            }
        }
        if (waiting) {
            ProgressBar wheel = new ProgressBar(host);
            wheel.setIndeterminateTintList(ColorStateList.valueOf(ink));
            return wheel;
        }
        return ui.badge(icon, ink, tint, 46, "");
    }

    /** Il passo successivo. Non c'è solo dove premere qualcosa non servirebbe. */
    private void addButton(LinearLayout card) {
        if (stage == Ringer.Stage.SEARCHING || stage == Ringer.Stage.CONNECTING) {
            card.addView(button(R.drawable.ic_close, R.string.action_cancel, false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        leave();
                        draw();
                    }
                }), ui.below(14));
        } else if (stage == Ringer.Stage.RINGING || stage == Ringer.Stage.SENT) {
            if (stoppable) {
                card.addView(button(R.drawable.ic_volume_off, R.string.ring_stop, true,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            if (isBusy()) {
                                ringer.stop();
                            }
                        }
                    }), ui.below(14));
            }
        } else if (mayHaveRung()) {
            card.addView(button(R.drawable.ic_volume, R.string.ring_again, false, askListener),
                ui.below(14));
        } else if (stage == Ringer.Stage.WRONG_KEY) {
            card.addView(button(R.drawable.ic_key, R.string.tile_key_change, false, keyListener),
                ui.below(14));
        } else if (stage != Ringer.Stage.STOPPING && stage != Ringer.Stage.CLOSED) {
            card.addView(button(R.drawable.ic_refresh, R.string.action_retry, false, askListener),
                ui.below(14));
        }
    }

    private LinearLayout button(int icon, int text, boolean strong, View.OnClickListener listener) {
        int back = Ui.BRAND_TINT;
        int ink = Ui.BRAND;
        if (night && strong) {
            back = Ui.MINT;
            ink = Ui.NIGHT;
        } else if (night) {
            back = Ui.NIGHT;
            ink = Ui.MINT;
        } else if (strong) {
            back = Ui.BRAND;
            ink = Ui.WHITE;
        }
        return ui.button(icon, s(text), back, ink, listener);
    }

    private final View.OnClickListener keyListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            askTileKey();
        }
    };

    private final View.OnClickListener askListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            ask();
        }
    };
}
