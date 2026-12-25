package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    /** I microfoni dichiarati, rifatti solo quando cambia ciò che dicono. */
    private LinearLayout mics = null;
    private String micsShown = "";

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
        addMics();

        addPast(past);
    }

    // ---------------------------------------------------------------- microfoni

    /**
     * Chi dichiara un microfono, dal più vicino: dal vivo e dall'ultima ricerca del Bluetooth
     * classico, che trova anche chi non si annuncia. Chiesto dal proprietario (dicembre 2026).
     */
    private void addMics() {
        host.addHeading(s(R.string.stanza_mics));
        host.root().addView(ui.label(s(R.string.stanza_mics_line), 14, Ui.SOFT, false),
            ui.below(4));
        mics = ui.column();
        micsShown = "";
        host.root().addView(mics, ui.below(0));
        fillMics();
        host.root().addView(ui.secondary(R.drawable.ic_bluetooth, s(R.string.stanza_mics_classic),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.goTo(Section.BLUETOOTH);
                }
            }), ui.below(10));
    }

    private void fillMics() {
        if (mics == null) {
            return;
        }
        Map<String, RadioRules.BleDevice> found = new LinkedHashMap<String, RadioRules.BleDevice>();
        final Set<String> live = new HashSet<String>();
        if (host.signals().devices() != null) {
            for (RadioRules.BleDevice device : host.signals().devices()) {
                if (RadioRules.hasMicrophone(device)) {
                    found.put(device.address, device);
                    live.add(device.address);
                }
            }
        }
        for (RadioRules.BleDevice device : Inspector.recentClassic()) {
            if (RadioRules.hasMicrophone(device) && !found.containsKey(device.address)) {
                found.put(device.address, device);
            }
        }
        List<RadioRules.BleDevice> sorted = new ArrayList<RadioRules.BleDevice>(found.values());
        Collections.sort(sorted, new Comparator<RadioRules.BleDevice>() {
            @Override
            public int compare(RadioRules.BleDevice one, RadioRules.BleDevice other) {
                return Integer.compare(other.rssi, one.rssi);
            }
        });
        StringBuilder now = new StringBuilder();
        for (RadioRules.BleDevice device : sorted) {
            now.append(device.address).append('|').append(device.title(ui.lang)).append('|')
                .append(RadioRules.nearnessShort(device.rssi, Lang.IT)).append('|')
                .append(live.contains(device.address)).append('\n');
        }
        if (now.toString().equals(micsShown)) {
            return;
        }
        micsShown = now.toString();
        mics.removeAllViews();
        if (sorted.isEmpty()) {
            mics.addView(ui.label(s(R.string.stanza_mics_none), 15, Ui.SOFT, false),
                ui.below(8));
            return;
        }
        for (RadioRules.BleDevice device : sorted) {
            mics.addView(micRow(device, live.contains(device.address)), ui.below(8));
        }
    }

    /** Una riga: «Localizza» solo se si sente dal vivo; un classico si cerca di nuovo. */
    private View micRow(RadioRules.BleDevice device, boolean heard) {
        final Radar.Blip blip = Radar.of(Waves.of(device, ui.lang), ui.lang);
        String name = device.title(ui.lang);
        String state = s(R.string.stanza_mic_declared) + " · "
            + RadioRules.nearnessShort(device.rssi, ui.lang);
        if (!heard) {
            state = s(R.string.stanza_mic_declared) + " · " + s(R.string.stanza_mic_classic);
        }
        View.OnClickListener locate = null;
        if (heard) {
            locate = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(blip);
                }
            };
        }
        String key = "ble:" + device.address;
        return host.rows().row(BluetoothPages.badgeOf(ui, Waves.Tone.WARN,
            RadioRules.symbolOf(device), 48), host.rows().texts(name, state, ""), name,
            name + ", " + state, host.rows().opener(key), locate);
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
                    host.openReport(check.started);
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
        fillMics();
    }

    @Override
    public void onReading(int rssi, long taken) {
    }
}
