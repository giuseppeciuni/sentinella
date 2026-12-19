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
 * Lo storico: chi ho sentito negli ultimi sette giorni, giorno per giorno come i «Movimenti»
 * del Wi-Fi. Bluetooth e tracker vengono da Timeline, chi entra ed esce dalla rete dal
 * censimento. Dice quando li ho sentiti, non quando sono arrivati o andati via.
 */
class HistoryPages {

    /** Righe per volta: dove passa tanta gente in una settimana sono migliaia. */
    private static final int ROWS = 120;
    /** Per mezza giornata «5 min fa» si legge meglio dell'ora; dopo, il giorno e l'ora. */
    private static final long AGO_MS = 12L * 60L * 60L * 1000L;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private boolean trackersOnly = false;
    private int shown = ROWS;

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

    void render() {
        int selected = 0;
        if (trackersOnly) {
            selected = 1;
        }
        host.root().addView(ui.segments(null, new String[] {s(R.string.hist_all),
            s(R.string.hist_trackers_only)}, selected, false, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    trackersOnly = index == 1;
                    shown = ROWS;
                    host.render();
                }
            }), ui.below(4));
        // Senza questa riga un giorno vuoto sembrerebbe un giorno senza nessuno intorno
        host.root().addView(ui.label(s(R.string.hist_note), 14, Ui.SOFT, false), ui.below(12));

        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        Census census = Inspector.census(host);
        List<Moment> moments = moments(census, now);
        if (moments.isEmpty()) {
            host.root().addView(ui.label(s(R.string.hist_empty), 15, Ui.SOFT, false),
                ui.below(14));
        }
        Set<String> mine = Inspector.trustedKeys(host);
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
        host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.history_clear),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmClear();
                }
            }), ui.below(22));
    }

    /** Bluetooth e tracker sentiti, e chi è entrato o uscito dalla rete: dal più recente. */
    private List<Moment> moments(Census census, long now) {
        long from = now - Timeline.KEEP_MS;
        List<Moment> moments = new ArrayList<Moment>();
        for (Timeline.Visit visit : Inspector.timeline(host).since(from)) {
            if (!trackersOnly || visit.isTracker()) {
                moments.add(new Moment(visit.last, visit, null));
            }
        }
        Census.Net net = Inspector.shownNet(host);
        if (!trackersOnly && net != null) {
            for (Census.Event event : census.events(net, from)) {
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
}
