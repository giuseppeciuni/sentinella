package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * La sezione Stanza: ciò che si trova solo guardando, perché è spento o registra su una scheda,
 * e il radar di tutto ciò che trasmette abbastanza forte da essere in questa stanza. È il ponte
 * fra guardare e ascoltare: una cosa forte qui vicino si localizza, e poi si guarda.
 */
class LookPages implements Signals.Listener {

    /** Sopra questa forza un segnale viene probabilmente da questa stanza. */
    private static final int IN_ROOM = -70;

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;
    private final RoomStore store;
    /** Le righe sotto il radar, rifatte solo quando cambia ciò che dicono. */
    private LinearLayout list = null;
    private String shown = "";

    LookPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        store = new RoomStore(host);
        radar = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return inRoom();
            }
        });
        radar.setEmptyText(host.getString(R.string.stanza_radar_empty));
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    private List<Radar.Blip> inRoom() {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        if (host.signals().networks() != null) {
            for (RadioRules.WifiNet net : host.signals().networks()) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (host.signals().devices() != null) {
            for (RadioRules.BleDevice device : host.signals().devices()) {
                waves.add(Waves.of(device, ui.lang));
            }
        }
        Waves.sort(waves);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (Waves.Wave wave : waves) {
            if (wave.rssi >= IN_ROOM) {
                blips.add(Radar.of(wave, ui.lang));
            }
        }
        return blips;
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        List<RoomCheck> checks = store.all();
        RoomCheck open = null;
        List<RoomCheck> past = new ArrayList<RoomCheck>();
        for (RoomCheck check : checks) {
            if (check.finished == 0) {
                if (open == null) {
                    open = check;
                }
            } else {
                past.add(check);
            }
        }
        addLens();
        addRoom(open, past);
        addCloseUp();

        host.addHeading(s(R.string.stanza_radar));
        host.root().addView(ui.label(s(R.string.stanza_radar_line), 14, Ui.SOFT, false),
            ui.below(4));
        host.addListeningFixes();
        radar.addTo(host.root());
        list = ui.column();
        shown = "";
        host.root().addView(list, ui.below(0));
        fillList();

        addPast(past);
    }

    /** L'azione principale: la torcia e la fotocamera, che vedono anche ciò che è spento. */
    private void addLens() {
        LinearLayout card = ui.line();
        card.setBackground(ui.pressable(ui.rounded(Ui.BRAND, 22)));
        card.setPadding(ui.dp(16), ui.dp(18), ui.dp(12), ui.dp(18));
        card.setMinimumHeight(ui.dp(96));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(ui.badge(R.drawable.ic_lens, Ui.BRAND, Ui.MINT, 56, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(s(R.string.menu_lens), 20, Ui.WHITE, true));
        texts.addView(ui.label(s(R.string.stanza_lens_text), 15, Ui.BRAND_TINT, false),
            ui.below(2));
        card.addView(texts, ui.rest(14));
        if (!ui.isCramped()) {
            card.addView(ui.icon(R.drawable.ic_chevron, Ui.WHITE, 24), ui.beside(6));
        }
        ui.makeButton(card, s(R.string.menu_lens) + ". " + s(R.string.stanza_lens_text),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLens(false);
                }
            });
        host.root().addView(card, ui.below(4));
    }

    /** Il controllo guidato con il suo stato: mai fatto, a metà, o quando è stato l'ultimo. */
    private void addRoom(RoomCheck open, List<RoomCheck> past) {
        LinearLayout card = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_checklist, Ui.BRAND, Ui.BRAND_TINT, 56, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(s(R.string.menu_room), 20, Ui.TEXT, true));
        texts.addView(ui.label(s(R.string.stanza_room_text), 15, Ui.SOFT, false), ui.below(2));
        line.addView(texts, ui.rest(14));
        card.addView(line);

        String state = "";
        String action = s(R.string.room_start);
        if (open != null) {
            action = s(R.string.stanza_resume);
            if (open.at == null) {
                state = s(R.string.stanza_room_doing_end);
            } else {
                state = s(R.string.stanza_room_doing, open.at.ordinal() + 1,
                    RoomCheck.Stop.values().length, open.at.title(ui.lang));
            }
        } else if (!past.isEmpty()) {
            RoomCheck last = past.get(0);
            String day = Times.day(last.started, System.currentTimeMillis(),
                ZoneId.systemDefault(), ui.lang);
            state = s(R.string.stanza_room_last, day, marked(last));
            action = s(R.string.stanza_room_again);
        }
        if (!state.isEmpty()) {
            card.addView(ui.label(state, 15, Ui.TEXT, false), ui.below(12));
        }
        View.OnClickListener go = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.open(MainActivity.PAGE_ROOM);
            }
        };
        if (open != null) {
            card.addView(ui.primary(R.drawable.ic_play, action, go), ui.below(12));
        } else {
            card.addView(ui.secondary(0, action, go), ui.below(12));
        }
        host.root().addView(card, ui.below(12));
    }

    private String marked(RoomCheck check) {
        int count = check.with(RoomCheck.Answer.SOMETHING).size();
        if (count == 0) {
            return s(R.string.stanza_marked_none);
        }
        if (count == 1) {
            return s(R.string.stanza_marked_one);
        }
        return s(R.string.stanza_marked_many, count);
    }

    private void addCloseUp() {
        View badge = ui.badge(R.drawable.ic_photo, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 44, "");
        String name = s(R.string.stanza_close);
        String text = s(R.string.stanza_close_text);
        LinearLayout texts = ui.column();
        texts.addView(ui.label(name, 17, Ui.TEXT, true));
        texts.addView(ui.label(text, 14, Ui.SOFT, false), ui.below(1));
        // Sullo schermo stretto la freccia andrebbe a capo da sola: meglio senza
        View arrow = null;
        if (!ui.isCramped()) {
            arrow = ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22);
        }
        LinearLayout row = ui.actionRow(badge, texts, arrow, Ui.CARD);
        ui.makeButton(row, name + ", " + text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openLens(true);
            }
        });
        host.root().addView(row, ui.below(12));
    }

    /** Ogni cosa forte qui vicino, con il suo «Localizza». */
    private void fillList() {
        if (list == null) {
            return;
        }
        List<Radar.Blip> blips = inRoom();
        StringBuilder now = new StringBuilder();
        for (Radar.Blip blip : blips) {
            now.append(blip.key).append('|').append(nearness(blip)).append('|')
                .append(blip.label).append('\n');
        }
        if (now.toString().equals(shown)) {
            return;
        }
        shown = now.toString();
        list.removeAllViews();
        for (Radar.Blip blip : blips) {
            list.addView(host.rows().of(blip), ui.below(8));
        }
    }

    private static String nearness(Radar.Blip blip) {
        if (blip.rssi == Radar.UNHEARD) {
            return "";
        }
        return RadioRules.nearnessShort(blip.rssi, Lang.IT);
    }

    /** I controlli chiusi: un tocco apre il resoconto. */
    private void addPast(List<RoomCheck> past) {
        if (past.isEmpty()) {
            return;
        }
        host.addHeading(s(R.string.room_past));
        for (final RoomCheck check : past) {
            String name = placeOf(check);
            String about = check.date(ui.lang) + "\n" + check.summary(ui.lang);
            LinearLayout texts = ui.column();
            texts.addView(ui.lines(ui.label(name, 17, Ui.TEXT, true), 2));
            texts.addView(ui.label(about, 14, Ui.SOFT, false), ui.below(1));
            // Nessuna spunta: un controllo senza segni non dice che la stanza va bene
            int ink = Ui.NEUTRAL;
            String mark = "";
            if (!check.with(RoomCheck.Answer.SOMETHING).isEmpty()) {
                ink = Ui.WARN;
                mark = "!";
            }
            LinearLayout row = ui.actionRow(ui.badge(R.drawable.ic_checklist, ink,
                Ui.tintOf(ink), 48, mark), texts, null, Ui.CARD);
            ui.makeButton(row, name + ", " + about, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    RoomPages.showReport(check.started);
                    host.open(MainActivity.PAGE_ROOM);
                }
            });
            host.root().addView(row, ui.below(8));
        }
    }

    private String placeOf(RoomCheck check) {
        if (check.place.isEmpty()) {
            return s(R.string.room_no_place);
        }
        return check.place;
    }

    // ---------------------------------------------------------------- segnali

    @Override
    public void onSignals() {
        radar.refresh();
        fillList();
    }

    @Override
    public void onReading(int rssi, long taken) {
    }
}
