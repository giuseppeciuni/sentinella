package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.widget.LinearLayout;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Lo storico: chi ho sentito negli ultimi sette giorni, diviso per rete Wi-Fi, come ha chiesto
 * il proprietario, perché i posti mescolati confondono. In cima i tracker sentiti in due reti;
 * poi una scheda per rete, e «Senza Wi-Fi» in fondo. Dentro una rete, giorno per giorno come i
 * «Movimenti» del Wi-Fi: Bluetooth e tracker da Timeline, chi entra ed esce dal censimento.
 * Dice quando li ho sentiti, non quando sono arrivati o andati via.
 */
class HistoryPages {

    /** Righe per volta: dove passa tanta gente in una settimana sono migliaia. */
    private static final int ROWS = 120;
    /** Per mezza giornata «5 min fa» si legge meglio dell'ora; dopo, il giorno e l'ora. */
    private static final long AGO_MS = 12L * 60L * 60L * 1000L;
    private static final int ALL = 0;
    private static final int TRACKERS = 1;
    private static final int NETWORK = 2;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private int filter = ALL;
    private int shown = ROWS;
    /** La rete aperta con PAGE_HISTORY_NET. */
    private Timeline.Place chosen = Timeline.Place.NONE;

    /** Una riga dello storico: un apparecchio sentito, oppure un'entrata o un'uscita. */
    private static class Moment {
        final long time;
        final Timeline.Visit visit;
        final Census.Event event;

        Moment(long time, Timeline.Visit visit, Census.Event event) {
            this.time = time;
            this.visit = visit;
            this.event = event;
        }
    }

    /** Una rete dello storico: i Bluetooth sentiti lì e, se l'ho controllata, il censimento. */
    private static class Spot {
        Timeline.Place place;
        final List<Timeline.Visit> visits = new ArrayList<Timeline.Visit>();
        Census.Net net = null;
        long last = 0;
        int trackers = 0;
        int lan = 0;
        boolean warn = false;
    }

    HistoryPages(MainActivity host, Ui ui, DevicePages devices) {
        this.host = host;
        this.ui = ui;
        this.devices = devices;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Quando l'ho sentito: «5 min fa» nelle ultime ore, poi «ieri alle 18:22». */
    static String when(long time, long now, ZoneId zone, Lang lang) {
        if (now - time < AGO_MS) {
            return Times.ago(time, now, lang);
        }
        return Times.moment(time, now, zone, lang);
    }

    /** Il titolo della pagina di una rete. */
    String title() {
        return nameOf(chosen);
    }

    private String nameOf(Timeline.Place place) {
        if (!place.isWifi()) {
            return s(R.string.hist_no_wifi);
        }
        return place.name;
    }

    // ---------------------------------------------------------------- tutte le reti

    void render() {
        // Senza questa riga un giorno vuoto sembrerebbe un giorno senza nessuno intorno
        host.root().addView(ui.label(s(R.string.hist_note), 14, Ui.SOFT, false), ui.below(12));
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        Set<String> mine = Inspector.trustedKeys(host);
        List<Timeline.Visit> visits = Inspector.timeline(host).since(now - Timeline.KEEP_MS);
        for (Timeline.Follower follower : Timeline.followers(visits, mine)) {
            addFollower(follower, now, zone);
        }
        List<Spot> spots = spots(visits, mine, now);
        if (spots.isEmpty()) {
            host.root().addView(ui.label(s(R.string.hist_empty), 15, Ui.SOFT, false),
                ui.below(14));
        }
        for (Spot spot : spots) {
            addSpot(spot, now, zone);
        }
        host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.history_clear),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmClear();
                }
            }), ui.below(22));
    }

    /**
     * Le reti degli ultimi sette giorni: quelle dove ho sentito qualcuno e quelle controllate,
     * dalla più recente; «Senza Wi-Fi» in fondo, perché non è un posto.
     */
    private List<Spot> spots(List<Timeline.Visit> visits, Set<String> mine, long now) {
        List<Spot> spots = new ArrayList<Spot>();
        for (Timeline.Group group : Timeline.byPlace(visits, mine)) {
            Spot spot = new Spot();
            spot.place = group.place;
            spot.visits.addAll(group.visits);
            spot.last = group.last;
            spot.trackers = group.trackers;
            spot.warn = group.warn;
            spots.add(spot);
        }
        long from = now - Timeline.KEEP_MS;
        Census census = Inspector.census(host);
        for (Census.Net net : census.nets()) {
            if (net.lastCheck < from) {
                continue;
            }
            Timeline.Place place = new Timeline.Place(net.name, net.gateway, net.gatewayMac);
            Spot spot = spotOf(spots, place);
            if (spot == null) {
                spot = new Spot();
                spot.place = place;
                spots.add(spot);
            }
            spot.net = net;
            spot.last = Math.max(spot.last, net.lastCheck);
            for (Census.Entry entry : census.entries(net)) {
                if (entry.lastSeen >= from) {
                    spot.lan = spot.lan + 1;
                }
            }
        }
        Collections.sort(spots, new Comparator<Spot>() {
            @Override
            public int compare(Spot one, Spot other) {
                if (one.place.isWifi() != other.place.isWifi()) {
                    return Boolean.compare(other.place.isWifi(), one.place.isWifi());
                }
                return Long.compare(other.last, one.last);
            }
        });
        return spots;
    }

    private static Spot spotOf(List<Spot> spots, Timeline.Place place) {
        for (Spot spot : spots) {
            if (spot.place.same(place)) {
                return spot;
            }
        }
        return null;
    }

    /**
     * Un tracker sentito in più reti: è l'indizio più forte di chi segue una persona, perciò
     * sta in cima. Resta «da verificare»: può essere di chi viaggia con lei.
     */
    private void addFollower(Timeline.Follower follower, long now, ZoneId zone) {
        Timeline.Visit visit = follower.latest;
        String key = visit.key();
        Verdict.Finding finding = BluetoothPages.findingOf(key);
        String name = visit.title(ui.lang);
        if (finding != null) {
            name = finding.name;
        }
        List<String> names = new ArrayList<String>();
        for (Timeline.Place place : follower.places) {
            names.add(ui.lang.pick("«", "“") + place.name + ui.lang.pick("»", "”"));
        }
        String text = s(R.string.hist_follow_text, join(names),
            when(visit.last, now, zone, ui.lang));
        LinearLayout line = ui.line();
        line.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        line.setBackground(ui.rounded(Ui.ALERT_TINT, 22));
        line.addView(ui.badge(R.drawable.ic_alert, Ui.ALERT, Ui.CARD, 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(s(R.string.hist_follow_title, name), 16, Ui.TEXT, true));
        texts.addView(ui.label(text, 14, Ui.TEXT, false), ui.below(2));
        line.addView(texts, ui.rest(12));
        String said = s(R.string.hist_follow_title, name) + ", " + text;
        if (finding != null) {
            line.setBackground(ui.pressable(ui.rounded(Ui.ALERT_TINT, 22)));
            line.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
            ui.makeButton(line, said, host.rows().opener(key));
        } else {
            line.setContentDescription(said);
        }
        host.root().addView(line, ui.below(10));
    }

    /** «A», «A e B», «A, B e C». */
    private String join(List<String> names) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < names.size(); index++) {
            if (index > 0 && index == names.size() - 1) {
                text.append(s(R.string.hist_and));
            } else if (index > 0) {
                text.append(", ");
            }
            text.append(names.get(index));
        }
        return text.toString();
    }

    /** La scheda di una rete: quando ci sono stato, che cosa ho sentito; si apre toccandola. */
    private void addSpot(final Spot spot, long now, ZoneId zone) {
        String name = nameOf(spot.place);
        String when = s(R.string.hist_last, when(spot.last, now, zone, ui.lang));
        int others = spot.visits.size() - spot.trackers;
        String counts = s(R.string.hist_counts_ble, spot.trackers, others);
        if (spot.place.isWifi()) {
            counts = s(R.string.hist_counts, spot.trackers, others, spot.lan);
        }
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        int icon = R.drawable.ic_bluetooth;
        if (spot.place.isWifi()) {
            icon = R.drawable.ic_wifi;
        }
        if (spot.warn) {
            head.addView(ui.badge(icon, Ui.ALERT, Ui.ALERT_TINT, 44, ""));
        } else {
            head.addView(ui.badge(icon, Ui.BRAND, Ui.BRAND_TINT, 44, ""));
        }
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(name, 17, Ui.TEXT, true), 1));
        texts.addView(ui.label(when, 14, Ui.SOFT, false), ui.below(1));
        texts.addView(ui.label(counts, 14, Ui.SOFT, false), ui.below(1));
        head.addView(texts, ui.rest(12));
        head.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(head, name + ", " + when + ", " + counts, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chosen = spot.place;
                filter = ALL;
                shown = ROWS;
                host.open(MainActivity.PAGE_HISTORY_NET);
            }
        });
        host.root().addView(head, ui.below(10));
    }

    // ---------------------------------------------------------------- una rete

    void renderPlace() {
        String[] names = new String[] {s(R.string.hist_all), s(R.string.hist_trackers_only)};
        if (chosen.isWifi()) {
            names = new String[] {s(R.string.hist_all), s(R.string.hist_trackers_only),
                s(R.string.hist_net_only)};
        }
        host.root().addView(ui.segments(null, names, filter, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                filter = index;
                shown = ROWS;
                host.render();
            }
        }), ui.below(4));
        if (!chosen.isWifi()) {
            host.root().addView(ui.label(s(R.string.hist_no_wifi_text), 14, Ui.SOFT, false),
                ui.below(12));
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        Set<String> mine = Inspector.trustedKeys(host);
        List<Timeline.Visit> visits = Inspector.timeline(host).since(now - Timeline.KEEP_MS);
        for (Timeline.Follower follower : Timeline.followers(visits, mine)) {
            boolean here = false;
            for (Timeline.Place place : follower.places) {
                if (place.same(chosen)) {
                    here = true;
                }
            }
            if (here && filter != NETWORK) {
                addFollower(follower, now, zone);
            }
        }
        final Spot spot = spotOf(spots(visits, mine, now), chosen);
        Census census = Inspector.census(host);
        List<Moment> moments = moments(spot, census, now);
        if (moments.isEmpty()) {
            host.root().addView(ui.label(s(R.string.hist_empty), 15, Ui.SOFT, false),
                ui.below(14));
        }
        String day = "";
        LinearLayout box = null;
        int count = 0;
        for (Moment moment : moments) {
            if (count == shown) {
                addMore();
                break;
            }
            String momentDay = Times.day(moment.time, now, zone, ui.lang);
            if (!momentDay.equals(day)) {
                day = momentDay;
                host.addHeading(day);
                box = ui.card();
                box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
                host.root().addView(box, ui.below(8));
            }
            if (moment.visit != null) {
                addVisit(box, moment.visit, mine, now, zone);
            } else {
                Census.Entry entry = moment.event.entry;
                devices.addMovement(box, moment.event, Verdict.describe(entry.device, entry.key,
                    census.knownFor(entry.key), ui.lang), zone);
            }
            count = count + 1;
        }
        if (spot == null) {
            return;
        }
        host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.hist_clear_net),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmClearPlace(spot);
                }
            }), ui.below(22));
    }

    /** Bluetooth e tracker sentiti in questa rete, e chi è entrato o uscito: dal più recente. */
    private List<Moment> moments(Spot spot, Census census, long now) {
        List<Moment> moments = new ArrayList<Moment>();
        if (spot == null) {
            return moments;
        }
        for (Timeline.Visit visit : spot.visits) {
            if (filter == ALL || (filter == TRACKERS && visit.isTracker())) {
                moments.add(new Moment(visit.last, visit, null));
            }
        }
        if (filter != TRACKERS && spot.net != null) {
            for (Census.Event event : census.events(spot.net, now - Timeline.KEEP_MS)) {
                moments.add(new Moment(event.time, null, event));
            }
        }
        Collections.sort(moments, new Comparator<Moment>() {
            @Override
            public int compare(Moment one, Moment other) {
                return Long.compare(other.time, one.time);
            }
        });
        return moments;
    }

    /**
     * L'ora dell'ultima volta che l'ho sentito, che cos'è, quanto è durato. Si apre la scheda
     * solo di ciò che c'è nell'ultimo controllo: di un indirizzo di giorni fa non so più nulla.
     */
    private void addVisit(LinearLayout box, Timeline.Visit visit, Set<String> mine, long now,
                          ZoneId zone) {
        String key = visit.key();
        Verdict.Finding finding = BluetoothPages.findingOf(key);
        String name = visit.title(ui.lang);
        View badge = null;
        if (finding != null) {
            name = finding.name;
            badge = ui.badge(finding, 36);
        } else {
            Waves.Tone tone = visit.tone;
            if (mine.contains(key)) {
                tone = Waves.Tone.OWN;
            }
            badge = BluetoothPages.badgeOf(ui, tone, visit.symbol, 36);
        }
        LinearLayout line = ui.line();
        line.setMinimumHeight(ui.dp(56));
        line.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        String clock = Times.clock(visit.last, zone);
        line.addView(ui.mono(clock, 14, Ui.SOFT));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        size.leftMargin = ui.dp(10);
        line.addView(badge, size);
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(name, 16, Ui.TEXT, true), 1));
        String about = aboutOf(visit, now);
        texts.addView(ui.label(about, 14, Ui.SOFT, false));
        if (host.isTechnical()) {
            // Lo spazio che non si spezza tiene il numero accanto all'unità se la riga va a capo
            String technical = visit.address + " · " + visit.strongest + "\u00A0dBm";
            if (!visit.maker.isEmpty()) {
                technical = technical + " · " + visit.maker;
            }
            texts.addView(ui.mono(technical, 12, Ui.SOFT), ui.below(2));
        }
        line.addView(texts, ui.rest(10));
        String said = clock + ", " + name + ", " + about;
        if (finding != null) {
            line.setBackground(ui.pressable(ui.rounded(Ui.CARD, 14)));
            ui.makeButton(line, said, host.rows().opener(key));
        } else {
            line.setContentDescription(said);
        }
        box.addView(line, ui.below(2));
    }

    /**
     * «Tracker · per 12 min · 5 min fa»; un sospetto prende il posto del tipo. Sotto il minuto
     * la durata non dice nulla e allungherebbe ogni riga.
     */
    private String aboutOf(Timeline.Visit visit, long now) {
        String kind = visit.symbol.label(ui.lang);
        String reason = visit.device().nameReason(ui.lang);
        if (visit.state == RadioRules.OwnerState.SEPARATED) {
            kind = kind + ", " + RadioRules.ownerText(visit.state, ui.lang);
        } else if (reason != null) {
            kind = reason;
        }
        String text = kind;
        if (visit.last - visit.first >= 60000L) {
            text = text + " · " + s(R.string.hist_for,
                Times.duration(visit.last - visit.first, ui.lang));
        }
        if (now - visit.last < AGO_MS) {
            text = text + " · " + Times.ago(visit.last, now, ui.lang);
        }
        return text;
    }

    private void addMore() {
        host.root().addView(ui.secondary(R.drawable.ic_clock, s(R.string.hist_more),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    shown = shown + ROWS;
                    host.render();
                }
            }), ui.below(12));
    }

    private void confirmClear() {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.history_clear_title))
            .setMessage(s(R.string.hist_clear_text))
            .setPositiveButton(s(R.string.action_clear), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Inspector.clearTimeline(host);
                    host.render();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    /** Solo questa rete: i Bluetooth sentiti qui e, se l'ho controllata, i suoi movimenti. */
    private void confirmClearPlace(final Spot spot) {
        String text = s(R.string.hist_clear_none_text);
        if (spot.place.isWifi()) {
            text = s(R.string.hist_clear_net_text, spot.place.name);
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.history_clear_title))
            .setMessage(text)
            .setPositiveButton(s(R.string.action_clear), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Inspector.clearPlace(host, spot.place, spot.net);
                    host.render();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }
}
