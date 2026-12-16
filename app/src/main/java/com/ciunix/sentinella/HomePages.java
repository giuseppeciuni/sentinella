package com.ciunix.sentinella;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * La sezione Controllo: un tocco, l'esito, e una scheda per ogni sezione con ciò che c'è da
 * guardare. È la prima pagina che si vede.
 */
class HomePages {

    private final MainActivity host;
    private final Ui ui;

    HomePages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    void render() {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        addHero(outcome);
        if (outcome != null) {
            host.addFixes(outcome);
        }
        addSection(Section.WIFI, R.drawable.ic_wifi);
        addSection(Section.BLUETOOTH, R.drawable.ic_bluetooth);
        addSection(Section.TRACKERS, R.drawable.ic_tag);
        addSection(Section.ROOM, R.drawable.ic_lens);
        if (outcome != null) {
            addGaps(outcome.verdict);
        }
        host.root().addView(ui.label(s(R.string.home_stays_local), 14, Ui.SOFT, false),
            ui.below(20));
    }

    /** La scheda di una sezione: quante cose ci sono da guardare, e i primi nomi. */
    private void addSection(final Section section, int icon) {
        List<Verdict.Finding> watch = host.overview().watch(section);
        int ink = Ui.BRAND;
        StringBuilder names = new StringBuilder();
        for (Verdict.Finding finding : watch) {
            ink = host.overview().ink(section);
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(finding.name);
        }
        LinearLayout texts = host.rows().texts(host.nameOf(section), names.toString(), "");
        host.root().addView(host.rows().row(ui.badge(icon, ink, Ui.tintOf(ink), 48, ""), texts, "",
            host.nameOf(section) + ", " + names, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.goTo(section);
                }
            }, null), ui.below(10));
    }

    /** Pannello scuro in cima: l'esito, le onde di ciò che c'è intorno, il pulsante. */
    private void addHero(Inspector.Outcome outcome) {
        LinearLayout hero = ui.night();
        hero.setPadding(0, ui.dp(20), 0, ui.dp(18));
        if (Inspector.isRunning()) {
            fillRunning(hero);
        } else if (outcome == null) {
            fillInvitation(hero);
        } else {
            fillOutcome(hero, outcome);
        }
        host.root().addView(hero, ui.below(4));
    }

    private void fillRunning(LinearLayout hero) {
        host.addHeroTitle(hero, R.drawable.ic_scan, Ui.MINT, Ui.NIGHT_RAISED,
            s(R.string.home_checking),
            s(R.string.home_checking_text));
        WaveView waves = new WaveView(host, ui);
        waves.setBusy(true);
        hero.addView(waves, host.sized(130, 12));
        host.addProgressBar(hero, Ui.NIGHT_TEXT, 20);
        hero.addView(ui.button(R.drawable.ic_close, s(R.string.action_stop),
            Ui.NIGHT_RAISED, Ui.NIGHT_TEXT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.cancel();
                }
            }), host.heroButton(14));
    }

    /** Prima del primo controllo: un solo grande pulsante tondo. */
    private void fillInvitation(LinearLayout hero) {
        TextView title = ui.label(s(R.string.home_invite_title), 25, Ui.NIGHT_TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(ui.dp(20), ui.dp(6), ui.dp(20), 0);
        hero.addView(title, ui.below(0));
        TextView text = ui.label(s(R.string.home_invite_text), 16, Ui.NIGHT_SOFT, false);
        text.setGravity(Gravity.CENTER);
        text.setPadding(ui.dp(24), 0, ui.dp(24), 0);
        hero.addView(text, ui.below(8));
        LinearLayout disc = ui.column();
        disc.setGravity(Gravity.CENTER);
        disc.setBackground(ui.pressable(ui.circle(Ui.MINT)));
        disc.addView(ui.icon(R.drawable.ic_scan, Ui.NIGHT, 72));
        TextView label = ui.label(s(R.string.home_check), 19, Ui.NIGHT, true);
        label.setGravity(Gravity.CENTER);
        disc.addView(label, ui.below(4));
        ui.makeButton(disc, s(R.string.home_check_room), checkListener());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(172), ui.dp(172));
        params.topMargin = ui.dp(22);
        params.bottomMargin = ui.dp(14);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(disc, params);
    }

    private View.OnClickListener checkListener() {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.startCheck(Inspector.MODE_FULL);
            }
        };
    }

    private void fillOutcome(LinearLayout hero, Inspector.Outcome outcome) {
        Verdict verdict = outcome.verdict;
        int icon = R.drawable.ic_shield;
        int ink = Ui.MINT;
        int back = Ui.NIGHT_RAISED;
        if (verdict.level == Verdict.Level.ALERT) {
            icon = R.drawable.ic_alert;
            ink = Ui.ALERT_GLOW;
            back = 0xFF4A1A17;
        } else if (verdict.level == Verdict.Level.WARN) {
            icon = R.drawable.ic_search;
            ink = Ui.WARN_GLOW;
            back = 0xFF46310F;
        } else if (verdict.level == Verdict.Level.INCOMPLETE) {
            icon = R.drawable.ic_eye_off;
        }
        String text = verdict.brief;
        if (host.isTechnical()) {
            text = verdict.summary;
        }
        long now = System.currentTimeMillis();
        text = text + "\n" + s(R.string.home_checked_at,
            Times.moment(outcome.time, now, ZoneId.systemDefault(), ui.lang));
        host.addHeroTitle(hero, icon, ink, back, verdict.headline, text);
        List<Waves.Wave> waves = skyline(outcome);
        if (!waves.isEmpty()) {
            WaveView view = new WaveView(host, ui);
            view.showSide(waves, true);
            view.setBackground(ui.pressable(ui.rounded(0x00FFFFFF, 0)));
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View clicked) {
                    host.goTo(Section.WIFI);
                }
            });
            hero.addView(view, host.sized(170, 8));
            LinearLayout caption = ui.line();
            caption.setPadding(ui.dp(20), 0, ui.dp(20), 0);
            caption.addView(ui.icon(R.drawable.ic_waves, Ui.NIGHT_SOFT, 20));
            caption.addView(ui.label(s(R.string.home_wave_caption), 14, Ui.NIGHT_SOFT,
                false), ui.rest(8));
            hero.addView(caption, ui.below(10));
        }
        hero.addView(ui.button(R.drawable.ic_scan, s(R.string.home_check_again), Ui.MINT,
            Ui.NIGHT,
            checkListener()), host.heroButton(14));
    }

    /** Le onde più importanti dell'ultimo controllo: prima le sospette, poi le più vicine. */
    private List<Waves.Wave> skyline(Inspector.Outcome outcome) {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        if (outcome.input.networks != null) {
            for (RadioRules.WifiNet net : outcome.input.networks) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (outcome.input.bluetooth != null) {
            for (RadioRules.BleDevice device : outcome.input.bluetooth) {
                waves.add(Waves.of(device, ui.lang));
            }
        }
        Waves.sort(waves);
        return new ArrayList<Waves.Wave>(waves.subList(0, Math.min(6, waves.size())));
    }

    private void addGaps(Verdict verdict) {
        if (verdict.gaps.isEmpty()) {
            return;
        }
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_eye_off, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 44, ""));
        line.addView(ui.label(s(R.string.home_gaps), 16, Ui.TEXT, true),
            ui.rest(12));
        box.addView(line);
        for (String gap : verdict.gaps) {
            box.addView(ui.label(gap, 15, Ui.SOFT, false), ui.below(10));
        }
        host.root().addView(box, ui.below(16));
    }
}
