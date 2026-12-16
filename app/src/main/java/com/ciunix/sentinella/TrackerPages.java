package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** La sezione Tracker: AirTag, SmartTag e simili, e se uno ti sta seguendo. */
class TrackerPages implements Signals.Listener {

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;

    TrackerPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        radar = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return heard();
            }
        });
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** I tracker sentiti adesso. */
    private List<Radar.Blip> heard() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.TRACKERS) {
                    blips.add(Radar.of(Waves.of(device, ui.lang), ui.lang));
                }
            }
        }
        return blips;
    }

    @Override
    public void onSignals() {
        radar.refresh();
    }

    @Override
    public void onReading(int rssi, long taken) {
    }

    void render() {
        host.addListeningFixes();
        radar.addTo(host.root());
        if (Inspector.isRunning()) {
            host.addProgress();
        } else {
            host.root().addView(ui.primary(R.drawable.ic_scan, s(R.string.tracker_search_now),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.startCheck(Inspector.MODE_TRACKERS);
                    }
                }), ui.below(12));
        }
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null && outcome.input.bluetooth != null) {
            addTrackerList(outcome);
        } else if (outcome != null) {
            host.root().addView(ui.label(s(R.string.tracker_no_bluetooth), 16, Ui.TEXT, false),
                ui.below(14));
        }
        addFollowHelp();
    }

    private void addTrackerList(Inspector.Outcome outcome) {
        int shown = 0;
        for (final Verdict.Finding finding : outcome.verdict.findings) {
            if (Section.of(finding) != Section.TRACKERS) {
                continue;
            }
            if (shown == 0) {
                host.addHeading(s(R.string.tracker_found));
            }
            shown = shown + 1;
            LinearLayout texts = ui.column();
            texts.addView(ui.lines(ui.label(finding.name, 17, Ui.TEXT, true), 1));
            texts.addView(ui.label(finding.title, 14, Ui.SOFT, false));
            if (host.isTechnical()) {
                texts.addView(ui.mono(finding.technical, 12, Ui.SOFT), ui.below(4));
            }
            LinearLayout find = ui.chipButton(0, s(R.string.locate_action), Ui.BRAND_TINT, Ui.BRAND,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openLocate(finding);
                    }
                });
            LinearLayout row = ui.actionRow(ui.badge(finding, 50), texts, find, Ui.CARD);
            ui.makeButton(row, finding.name + ", " + finding.title, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openDetail(finding.key);
                }
            });
            host.root().addView(row, ui.below(10));
        }
        int others = 0;
        for (RadioRules.BleDevice device : outcome.input.bluetooth) {
            if (device.tracker == null && device.nameReason == null) {
                others = others + 1;
            }
        }
        if (shown == 0) {
            host.root().addView(ui.label(s(R.string.tracker_none), 16, Ui.TEXT, false),
                ui.below(14));
        }
        host.root().addView(ui.label(s(R.string.tracker_others, others), 15, Ui.SOFT, false),
            ui.below(12));
    }

    private void addFollowHelp() {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(ui.badge(R.drawable.ic_move, Ui.BRAND, Ui.BRAND_TINT, 46, ""));
        line.addView(ui.label(s(R.string.tracker_following_title), 18, Ui.TEXT, true), ui.rest(12));
        box.addView(line);
        box.addView(ui.label(s(R.string.tracker_following_text), 16, Ui.TEXT, false), ui.below(10));
        box.addView(ui.label(s(R.string.tracker_places), 15, Ui.SOFT, false), ui.below(8));
        box.addView(ui.secondary(R.drawable.ic_move, s(R.string.tracker_moved),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.markMoved(host);
                    host.toast(s(R.string.tracker_moved_done));
                }
            }), ui.below(12));
        box.addView(ui.label(s(R.string.tracker_limit), 14, Ui.SOFT, false), ui.below(12));
        host.root().addView(box, ui.below(18));
    }
}
