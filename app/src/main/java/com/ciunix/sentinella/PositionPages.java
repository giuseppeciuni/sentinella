package com.ciunix.sentinella;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.LinearLayout;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le posizioni salvate (`TrailDb`): l'elenco delle cose, cinquanta per volta nell'ordine deciso
 * dal proprietario (chi ti segue, i tracker, le cose da verificare, le reti, il resto), e le
 * posizioni di una cosa, con «Copia». Le mappe il proprietario le ha rimandate: un'app di mappe
 * o un sito ricevono la posizione, e va deciso come. Si legge solo ciò che si mostra.
 */
class PositionPages {

    private final MainActivity host;
    private final Ui ui;
    /** Quante cose e quante posizioni si mostrano: crescono di Trail.PAGE a ogni «Mostra». */
    private int things = Trail.PAGE;
    private int points = Trail.PAGE;
    /** La cosa aperta con PAGE_POSITION. */
    private TrailDb.Thing chosen = null;

    PositionPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Il titolo della pagina di una cosa. */
    String title() {
        if (chosen == null) {
            return s(R.string.pos_title);
        }
        return nameOf(chosen);
    }

    /** Si riparte da capo ogni volta che si entra dal Controllo. */
    void reset() {
        things = Trail.PAGE;
        points = Trail.PAGE;
        chosen = null;
    }

    // ---------------------------------------------------------------- tutte le cose

    void render() {
        // Senza questa riga chi legge crederebbe che la cosa fosse proprio lì
        host.root().addView(ui.label(s(R.string.pos_note), 14, Ui.SOFT, false), ui.below(12));
        List<TrailDb.Thing> list = new ArrayList<TrailDb.Thing>();
        try {
            list = TrailDb.get(host).top(0, things + 1);
        } catch (RuntimeException e) {
            // Database rovinato o memoria piena: la pagina dice che non c'è nulla
        }
        if (list.isEmpty()) {
            host.root().addView(ui.label(s(R.string.pos_empty), 15, Ui.SOFT, false),
                ui.below(14));
            return;
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        LinearLayout box = ui.card();
        box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        host.root().addView(box, ui.below(4));
        for (int i = 0; i < list.size() && i < things; i++) {
            addThing(box, list.get(i), now, zone);
        }
        if (list.size() > things) {
            host.root().addView(ui.secondary(R.drawable.ic_clock, s(R.string.pos_more),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        things = things + Trail.PAGE;
                        host.render();
                    }
                }), ui.below(12));
        }
    }

    private void addThing(LinearLayout box, final TrailDb.Thing thing, long now, ZoneId zone) {
        String name = nameOf(thing);
        String about = aboutOf(thing, now, zone);
        LinearLayout row = ui.line();
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        row.setBackground(ui.pressable(ui.rounded(Ui.CARD, 16)));
        int ink = Ui.BRAND;
        int back = Ui.BRAND_TINT;
        if (Trail.follows(travelOf(thing))) {
            ink = Ui.ALERT;
            back = Ui.ALERT_TINT;
        } else if (thing.kind >= Trail.FINDING) {
            ink = Ui.WARN;
            back = Ui.WARN_TINT;
        }
        row.addView(ui.badge(iconOf(thing), ink, back, 40, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(name, 16, Ui.TEXT, true), 2));
        texts.addView(ui.label(about, 14, Ui.SOFT, false), ui.below(1));
        if (host.isTechnical()) {
            texts.addView(ui.mono(thing.key, 12, Ui.SOFT), ui.below(1));
        }
        row.addView(texts, ui.rest(12));
        row.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(row, name + ", " + about, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chosen = thing;
                points = Trail.PAGE;
                host.open(MainActivity.PAGE_POSITION);
            }
        });
        box.addView(row, ui.below(4));
    }

    /** «Tracker · ti segue: a 14 km dal primo posto · 3 zone · ultima oggi alle 10:20». */
    private String aboutOf(TrailDb.Thing thing, long now, ZoneId zone) {
        List<String> parts = new ArrayList<String>();
        parts.add(kindOf(thing));
        if (Trail.follows(travelOf(thing))) {
            parts.add(s(R.string.pos_follow, Trail.km(thing.far, ui.lang)));
        }
        String zones = s(R.string.pos_zones, thing.zones);
        if (thing.zones == 1) {
            zones = s(R.string.pos_one_zone);
        }
        String points = s(R.string.pos_points, thing.points);
        if (thing.points == 1) {
            points = s(R.string.pos_one_point);
        }
        parts.add(zones + ", " + points);
        parts.add(s(R.string.pos_last, HistoryPages.when(thing.last, now, zone, ui.lang)));
        StringBuilder text = new StringBuilder();
        for (String part : parts) {
            if (text.length() > 0) {
                text.append(" · ");
            }
            text.append(part);
        }
        return text.toString();
    }

    private static Trail.Travel travelOf(TrailDb.Thing thing) {
        Trail.Travel travel = new Trail.Travel();
        travel.far = thing.far;
        travel.zones = thing.zones;
        travel.first = thing.first;
        travel.last = thing.last;
        return travel;
    }

    private String kindOf(TrailDb.Thing thing) {
        if (thing.kind == Trail.TRACKER) {
            return s(R.string.pos_kind_tracker);
        }
        if (thing.kind == Trail.FINDING) {
            return s(R.string.pos_kind_finding);
        }
        if (thing.kind == Trail.NETWORK) {
            return s(R.string.pos_kind_network);
        }
        return s(R.string.pos_kind_device);
    }

    private static int iconOf(TrailDb.Thing thing) {
        if (thing.kind == Trail.TRACKER) {
            return R.drawable.ic_tag;
        }
        if (thing.kind == Trail.NETWORK || thing.key.startsWith("wifi:")) {
            return R.drawable.ic_wifi;
        }
        if (thing.key.startsWith("ble:")) {
            return R.drawable.ic_bluetooth;
        }
        return R.drawable.ic_devices;
    }

    private String nameOf(TrailDb.Thing thing) {
        if (!thing.label.isEmpty()) {
            return thing.label;
        }
        return s(R.string.pos_unnamed);
    }

    // ---------------------------------------------------------------- una cosa

    void renderThing() {
        if (chosen == null) {
            host.root().addView(ui.label(s(R.string.pos_empty), 15, Ui.SOFT, false),
                ui.below(14));
            return;
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        host.root().addView(ui.label(aboutOf(chosen, now, zone), 15, Ui.SOFT, false),
            ui.below(4));
        host.root().addView(ui.label(s(R.string.pos_note), 14, Ui.SOFT, false), ui.below(10));
        List<TrailDb.Point> list = new ArrayList<TrailDb.Point>();
        try {
            list = TrailDb.get(host).points(chosen.key, points + 1);
        } catch (RuntimeException e) {
            // Come sopra: niente righe, niente danni
        }
        if (list.isEmpty()) {
            host.root().addView(ui.label(s(R.string.pos_empty), 15, Ui.SOFT, false),
                ui.below(14));
            return;
        }
        for (int i = 0; i < list.size() && i < points; i++) {
            addPoint(list.get(i), now, zone);
        }
        if (list.size() > points) {
            host.root().addView(ui.secondary(R.drawable.ic_clock, s(R.string.pos_more_points),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        points = points + Trail.PAGE;
                        host.render();
                    }
                }), ui.below(12));
        }
    }

    private void addPoint(TrailDb.Point point, long now, ZoneId zone) {
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        String when = HistoryPages.when(point.first, now, zone, ui.lang);
        if (point.last - point.first >= 60000L) {
            when = s(R.string.pos_span, when, Times.clock(point.last, zone));
        }
        card.addView(ui.label(when, 16, Ui.TEXT, true));
        String times = s(R.string.pos_once);
        if (point.count > 1) {
            times = s(R.string.pos_times, point.count);
        }
        String from = s(R.string.pos_source_network);
        if (Fix.GPS.equals(point.source)) {
            from = "GPS";
        } else if (Fix.FUSED.equals(point.source)) {
            from = s(R.string.pos_source_fused);
        }
        card.addView(ui.label("± " + Math.round(point.accuracy) + " m, " + from + " · " + times,
            14, Ui.SOFT, false), ui.below(2));
        final String place = coordinates(point);
        card.addView(ui.mono(place, 15, Ui.TEXT), ui.below(6));
        card.addView(ui.secondary(R.drawable.ic_share, s(R.string.pos_copy),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    copy(place);
                }
            }), ui.below(8));
        host.root().addView(card, ui.below(10));
    }

    /** Cinque decimali: circa un metro, più di quanto il telefono sappia davvero. */
    private static String coordinates(TrailDb.Point point) {
        return String.format(Locale.ROOT, "%.5f, %.5f", point.lat, point.lon);
    }

    private void copy(String place) {
        ClipboardManager clipboard =
            (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(s(R.string.pos_title), place));
        // Da Android 13 lo dice il telefono stesso
        if (Build.VERSION.SDK_INT < 33) {
            host.toast(s(R.string.tech_copied));
        }
    }
}
