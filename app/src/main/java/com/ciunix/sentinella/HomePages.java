package com.ciunix.sentinella;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * La sezione Controllo, la prima pagina. In due secondi deve dire: ho guardato? c'è qualcosa?
 * dove? che cosa faccio? Sopra l'esito con il radar, sotto una scheda per sezione.
 */
class HomePages {

    /** Nomi mostrati in una scheda: gli altri si vedono nella sezione. */
    private static final int NAMES = 3;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity host;
    private final Ui ui;
    /** Dove sta ogni cosa sul radar: resta fra un disegno e l'altro, così nulla salta. */
    private final Radar places = new Radar();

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
        addSection(Section.WIFI, wifiState(outcome), wifiNumbers(outcome));
        addSection(Section.BLUETOOTH, radioState(outcome, Section.BLUETOOTH),
            strongest(outcome, Section.BLUETOOTH));
        addSection(Section.TRACKERS, radioState(outcome, Section.TRACKERS),
            strongest(outcome, Section.TRACKERS));
        addSection(Section.ROOM, roomState(), "");
        addHistory();
        addPositions();
        if (outcome != null) {
            addGaps(outcome);
        }
        addGuard();
        addNfc();
        TextView local = ui.label(s(R.string.home_stays_local), 13, Ui.SOFT, false);
        local.setGravity(Gravity.CENTER);
        host.root().addView(local, ui.below(22));
    }

    // ---------------------------------------------------------------- pannello scuro

    /** In cima: l'invito, il controllo in corso oppure l'esito con il radar. */
    private void addHero(Inspector.Outcome outcome) {
        LinearLayout hero = ui.night();
        hero.setPadding(0, ui.dp(16), 0, ui.dp(14));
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
        addTitle(hero, R.drawable.ic_scan, Ui.MINT, Ui.NIGHT_RAISED,
            s(R.string.home_checking), s(R.string.home_checking_text));
        // Mentre si controlla il radar pulsa; i punti sono quelli dell'ultimo controllo
        RadarView radar = addRadar(hero);
        radar.setBusy(true);
        host.addProgressBar(hero, Ui.NIGHT_TEXT, 20);
        hero.addView(ui.button(R.drawable.ic_close, s(R.string.action_stop),
            Ui.NIGHT_RAISED, Ui.NIGHT_TEXT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.cancel();
                }
            }), host.heroButton(12));
    }

    /** Prima del primo controllo: un solo grande pulsante tondo. */
    private void fillInvitation(LinearLayout hero) {
        TextView title = ui.label(s(R.string.home_invite_title), 24, Ui.NIGHT_TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), 0);
        hero.addView(title, ui.below(0));
        TextView text = ui.label(s(R.string.home_invite_text), 15, Ui.NIGHT_SOFT, false);
        text.setGravity(Gravity.CENTER);
        text.setPadding(ui.dp(22), 0, ui.dp(22), 0);
        hero.addView(text, ui.below(8));
        LinearLayout disc = ui.column();
        disc.setGravity(Gravity.CENTER);
        disc.setBackground(ui.pressable(ui.circle(Ui.MINT)));
        disc.addView(ui.icon(R.drawable.ic_scan, Ui.NIGHT, 64));
        TextView label = ui.label(s(R.string.home_check), 19, Ui.NIGHT, true);
        label.setGravity(Gravity.CENTER);
        disc.addView(label, ui.below(4));
        ui.makeButton(disc, s(R.string.home_check_room), checkListener());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(160), ui.dp(160));
        params.topMargin = ui.dp(18);
        params.bottomMargin = ui.dp(6);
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
        // L'esito è quello del motore, parola per parola: qui non si addolcisce e non si aggrava
        String text = verdict.brief;
        if (host.isTechnical()) {
            text = verdict.summary;
        }
        long now = System.currentTimeMillis();
        text = text + "\n" + s(R.string.home_checked_at,
            Times.moment(outcome.time, now, ZoneId.systemDefault(), ui.lang));
        if (host.isTechnical()) {
            // Solo precisione e fonte: le coordinate le mostrerà la pagina delle posizioni
            String where = s(R.string.home_position_none);
            if (outcome.fix != null) {
                where = outcome.fix.describe(now, ui.lang);
            }
            text = text + "\n" + s(R.string.home_position, where);
        }
        addTitle(hero, icon, ink, back, verdict.headline, text);
        if (!host.overview().blips().isEmpty()) {
            addRadar(hero);
        }
        hero.addView(ui.button(R.drawable.ic_scan, s(R.string.home_check_again), Ui.MINT,
            Ui.NIGHT, checkListener()), host.heroButton(12));
    }

    /** Segno e titolo dell'esito, e sotto il testo: più stretti che altrove, per le schede. */
    private void addTitle(LinearLayout hero, int icon, int ink, int back, String title,
                          String text) {
        LinearLayout line = ui.line();
        line.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        line.addView(ui.badge(icon, ink, back, 46, ""));
        line.addView(ui.label(title, 20, Ui.NIGHT_TEXT, true), ui.rest(12));
        hero.addView(line);
        TextView detail = ui.label(text, 15, Ui.NIGHT_SOFT, false);
        detail.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        hero.addView(detail, ui.below(8));
    }

    /** Il radar piccolo con ciò che ha visto l'ultimo controllo, e la sua didascalia. */
    private RadarView addRadar(LinearLayout hero) {
        RadarView radar = new RadarView(host, ui);
        radar.setRadar(places);
        radar.setCompact(true);
        radar.show(host.overview().blips());
        radar.setPicker(new RadarView.Picker() {
            @Override
            public void onPick(Radar.Blip blip) {
                if (blip.finding != null) {
                    host.openDetail(blip.finding.key);
                } else {
                    host.goTo(host.overview().sectionOf(blip));
                }
            }
        });
        int height = 160;
        if (ui.isCramped()) {
            height = 140;
        }
        hero.addView(radar, host.sized(height, 8));
        TextView caption = ui.label(s(R.string.radar_caption), 13, Ui.NIGHT_SOFT, false);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(ui.dp(20), 0, ui.dp(20), 0);
        hero.addView(caption, ui.below(4));
        return radar;
    }

    // ---------------------------------------------------------------- schede delle sezioni

    /** La scheda di una sezione: il numero, i primi nomi da guardare, oppure il suo stato. */
    private void addSection(final Section section, String state, String numbers) {
        List<Verdict.Finding> watch = host.overview().watch(section);
        int ink = Ui.BRAND;
        if (!watch.isEmpty()) {
            ink = host.overview().ink(section);
        }
        LinearLayout card = column();
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        head.addView(ui.badge(SideBar.iconOf(section), ink, Ui.tintOf(ink), 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(host.nameOf(section), 17, Ui.TEXT, true), 1));
        String said = host.nameOf(section);
        if (watch.isEmpty()) {
            texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
            said = said + ", " + state;
        } else {
            said = s(R.string.side_to_look_at, host.nameOf(section), watch.size());
        }
        head.addView(texts, ui.rest(12));
        if (!watch.isEmpty()) {
            head.addView(number(watch.size(), ink), ui.beside(8));
        }
        head.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(head, said, open(section));
        card.addView(head, ui.below(0));
        if (host.isTechnical() && !numbers.isEmpty()) {
            TextView mono = ui.mono(numbers, 12, Ui.SOFT);
            mono.setPadding(indent(), 0, ui.dp(12), ui.dp(10));
            card.addView(mono, ui.below(0));
        }
        for (int index = 0; index < watch.size() && index < NAMES; index++) {
            card.addView(nameRow(watch.get(index)), ui.below(0));
        }
        if (watch.size() > NAMES) {
            String others = s(R.string.controllo_more, watch.size() - NAMES);
            if (watch.size() - NAMES == 1) {
                others = s(R.string.controllo_more_one);
            }
            TextView more = ui.label(others, 15, Ui.BRAND, true);
            more.setGravity(Gravity.CENTER_VERTICAL);
            more.setMinHeight(ui.dp(48));
            more.setPadding(indent(), 0, ui.dp(12), 0);
            more.setBackground(ui.pressable(ui.rounded(Ui.CARD, 18)));
            ui.makeButton(more, others + ", " + host.nameOf(section), open(section));
            card.addView(more, ui.below(0));
        }
        if (!watch.isEmpty()) {
            card.setPadding(0, 0, 0, ui.dp(8));
        }
        host.root().addView(card, ui.below(10));
    }

    /**
     * Lo storico: l'ultimo tracker sentito che non è della persona, altrimenti l'ultimo
     * apparecchio. Non colora nulla: chi va guardato lo dicono già le schede di sopra.
     */
    private void addHistory() {
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        List<Timeline.Visit> visits = Inspector.timeline(host).since(now - Timeline.KEEP_MS);
        Set<String> mine = Inspector.trustedKeys(host);
        Timeline.Visit tracker = null;
        for (Timeline.Visit visit : visits) {
            if (tracker == null && visit.isTracker() && !mine.contains(visit.key())) {
                tracker = visit;
            }
        }
        String state = s(R.string.hist_card_text);
        boolean follows = !Timeline.followers(visits, mine).isEmpty();
        if (follows) {
            state = s(R.string.hist_card_follow);
        } else if (tracker != null) {
            state = s(R.string.hist_card_tracker,
                HistoryPages.when(tracker.last, now, zone, ui.lang));
        } else if (!visits.isEmpty()) {
            state = s(R.string.hist_card_device,
                HistoryPages.when(visits.get(0).last, now, zone, ui.lang));
        }
        String title = s(R.string.hist_title);
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        // Un tracker che forse segue la persona si vede già da qui, nel colore dell'allarme
        if (follows) {
            head.addView(ui.badge(R.drawable.ic_clock, Ui.ALERT, Ui.ALERT_TINT, 44, ""));
        } else {
            head.addView(ui.badge(R.drawable.ic_clock, Ui.BRAND, Ui.BRAND_TINT, 44, ""));
        }
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(title, 17, Ui.TEXT, true), 1));
        texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        head.addView(texts, ui.rest(12));
        head.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(head, title + ", " + state, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.open(MainActivity.PAGE_HISTORY);
            }
        });
        host.root().addView(head, ui.below(10));
    }

    /**
     * Le posizioni salvate: quante cose e quando l'ultima. Non colora nulla, come lo storico;
     * chi ti segue lo dicono già l'esito e la scheda dei tracker.
     */
    /** Solo sui telefoni con l'NFC: se è acceso, e la pagina per leggere un tracker trovato. */
    private void addNfc() {
        Boolean on = NfcPages.isOn(host);
        if (on == null) {
            return;
        }
        String state = s(R.string.nfc_card_off);
        if (on.booleanValue()) {
            state = s(R.string.nfc_card_on);
        }
        String title = s(R.string.nfc_title);
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        head.addView(ui.badge(R.drawable.ic_tag, Ui.BRAND, Ui.BRAND_TINT, 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(title, 17, Ui.TEXT, true), 1));
        texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        head.addView(texts, ui.rest(12));
        head.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(head, title + ", " + state, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openNfc();
            }
        });
        host.root().addView(head, ui.below(12));
    }

    private void addPositions() {
        int count = 0;
        long latest = 0;
        try {
            TrailDb db = TrailDb.get(host);
            count = db.things();
            latest = db.latest();
        } catch (RuntimeException e) {
            // Database rovinato: la scheda dice solo che cos'è
        }
        String state = s(R.string.pos_card_text);
        if (count > 0) {
            state = s(R.string.pos_card_count, count, HistoryPages.when(latest,
                System.currentTimeMillis(), ZoneId.systemDefault(), ui.lang));
        }
        String title = s(R.string.pos_title);
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        head.addView(ui.badge(R.drawable.ic_locate, Ui.BRAND, Ui.BRAND_TINT, 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(title, 17, Ui.TEXT, true), 1));
        texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        head.addView(texts, ui.rest(12));
        head.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(4));
        ui.makeButton(head, title + ", " + state, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openPositions();
            }
        });
        host.root().addView(head, ui.below(10));
    }

    private LinearLayout column() {
        LinearLayout card = ui.column();
        card.setBackground(ui.rounded(Ui.CARD, 22));
        return card;
    }

    /** Dove cominciano i nomi: sotto il nome della sezione, o al bordo se il posto è poco. */
    private int indent() {
        if (ui.isCramped()) {
            return ui.dp(12);
        }
        return ui.dp(68);
    }

    /** Una cosa da guardare: il suo segno e il nome. Toccandola si apre la sua scheda. */
    private LinearLayout nameRow(final Verdict.Finding finding) {
        LinearLayout row = ui.line();
        row.setMinimumHeight(ui.dp(48));
        row.setPadding(indent(), ui.dp(4), ui.dp(12), ui.dp(4));
        row.setBackground(ui.pressable(ui.rounded(Ui.CARD, 18)));
        row.addView(ui.badge(finding, 34));
        row.addView(ui.lines(ui.label(finding.name, 15, Ui.TEXT, true), 1), ui.rest(10));
        ui.makeButton(row, finding.name + ", " + finding.type, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openDetail(finding.key);
            }
        });
        return row;
    }

    /** Il numero di cose da guardare, con lo stesso colore della barra laterale. */
    private TextView number(int count, int ink) {
        TextView number = ui.label(String.valueOf(count), 14, Ui.WHITE, true);
        number.setGravity(Gravity.CENTER);
        number.setBackground(ui.rounded(ink, 13));
        number.setMinWidth(ui.dp(28));
        number.setMinHeight(ui.dp(26));
        number.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        return number;
    }

    private View.OnClickListener open(final Section section) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.goTo(section);
            }
        };
    }

    // ---------------------------------------------------------------- stati delle sezioni

    /** La rete e quanti ci sono; prima di ogni controllo, a che cosa serve la sezione. */
    private String wifiState(Inspector.Outcome outcome) {
        StringBuilder state = new StringBuilder();
        if (host.overview().online() >= 0) {
            state.append(s(R.string.controllo_in_network, host.overview().online()));
        } else if (outcome != null && !outcome.wifiConnected) {
            state.append(s(R.string.controllo_no_wifi));
        }
        if (outcome != null && outcome.input.networks != null
                && !outcome.input.networks.isEmpty()) {
            if (state.length() > 0) {
                state.append(" · ");
            }
            state.append(s(R.string.controllo_networks, outcome.input.networks.size()));
        }
        if (state.length() > 0) {
            return state.toString();
        }
        if (outcome == null) {
            return s(R.string.controllo_wifi_purpose);
        }
        return s(R.string.controllo_not_checked);
    }

    /** Quanti apparecchi Bluetooth o tracker ha sentito l'ultimo controllo. */
    private String radioState(Inspector.Outcome outcome, Section section) {
        if (outcome == null) {
            if (section == Section.TRACKERS) {
                return s(R.string.controllo_trackers_purpose);
            }
            return s(R.string.controllo_bluetooth_purpose);
        }
        if (outcome.input.bluetooth == null) {
            return s(R.string.controllo_not_checked);
        }
        int count = 0;
        for (RadioRules.BleDevice device : outcome.input.bluetooth) {
            if (Section.of(device) == section) {
                count = count + 1;
            }
        }
        if (count == 0) {
            return s(R.string.controllo_none_heard);
        }
        return s(R.string.controllo_nearby, count);
    }

    /** Nella grafica tecnica: router, questo telefono, indirizzi controllati. */
    private String wifiNumbers(Inspector.Outcome outcome) {
        if (outcome == null || outcome.input.scan == null) {
            return "";
        }
        NetworkScanner.Result scan = outcome.input.scan;
        return "Router " + scan.gatewayIp + "  " + scan.gatewayMac + "\n"
            + s(R.string.home_fact_this_phone) + " " + scan.localIp + "\n"
            + s(R.string.home_fact_checked) + ": " + scan.scannedHosts;
    }

    /** Nella grafica tecnica: il segnale più forte sentito nella sezione. */
    private String strongest(Inspector.Outcome outcome, Section section) {
        if (outcome == null || outcome.input.bluetooth == null) {
            return "";
        }
        int best = Radar.UNHEARD;
        for (RadioRules.BleDevice device : outcome.input.bluetooth) {
            if (Section.of(device) == section && device.rssi > best) {
                best = device.rssi;
            }
        }
        if (best == Radar.UNHEARD) {
            return "";
        }
        return s(R.string.controllo_strongest, best);
    }

    /** Lo stato del controllo guidato, letto e mai cambiato da qui. */
    private String roomState() {
        RoomStore store = new RoomStore(host);
        RoomCheck current = store.current();
        if (current != null) {
            return s(R.string.controllo_room_at, current.at.ordinal() + 1,
                RoomCheck.Stop.values().length);
        }
        List<RoomCheck> all = store.all();
        if (all.isEmpty()) {
            return s(R.string.controllo_room_never);
        }
        RoomCheck last = all.get(0);
        long time = last.finished;
        if (time == 0) {
            time = last.started;
        }
        return s(R.string.controllo_room_last, Times.moment(time, System.currentTimeMillis(),
            ZoneId.systemDefault(), ui.lang));
    }

    // ---------------------------------------------------------------- controllo continuo

    private void addGuard() {
        final boolean enabled = GuardService.isEnabled(host);
        String state = s(R.string.guard_off);
        int ink = Ui.NEUTRAL;
        if (enabled) {
            ink = Ui.BRAND;
            state = s(R.string.controllo_guard_on);
            if (!notificationsOn()) {
                ink = Ui.WARN;
                state = s(R.string.controllo_guard_mute);
            }
        }
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(12), ui.dp(12), ui.dp(8), ui.dp(12));
        head.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        head.addView(ui.badge(R.drawable.ic_guard, ink, Ui.tintOf(ink), 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(s(R.string.menu_guard), 17, Ui.TEXT, true), 2));
        texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        head.addView(texts, ui.rest(12));
        head.addView(toggle(enabled), ui.beside(6));
        ui.makeButton(head, s(R.string.menu_guard) + ", " + state,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.open(MainActivity.PAGE_GUARD);
                }
            });
        host.root().addView(head, ui.below(22));
    }

    /** Interruttore disegnato: acceso a destra e verde, spento a sinistra e grigio. */
    private FrameLayout toggle(final boolean enabled) {
        FrameLayout box = new FrameLayout(host);
        box.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(48)));
        FrameLayout track = new FrameLayout(host);
        int color = 0xFFB4C2BE;
        int side = Gravity.START;
        String said = s(R.string.controllo_guard_turn_on);
        if (enabled) {
            color = Ui.BRAND;
            side = Gravity.END;
            said = s(R.string.controllo_guard_turn_off);
        }
        track.setBackground(ui.rounded(color, 15));
        View knob = new View(host);
        knob.setBackground(ui.circle(Ui.WHITE));
        FrameLayout.LayoutParams knobParams = new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24),
            side | Gravity.CENTER_VERTICAL);
        knobParams.leftMargin = ui.dp(3);
        knobParams.rightMargin = ui.dp(3);
        track.addView(knob, knobParams);
        box.addView(track, new FrameLayout.LayoutParams(ui.dp(52), ui.dp(30), Gravity.CENTER));
        ui.makeButton(box, said, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.setGuard(!enabled);
            }
        });
        return box;
    }

    private boolean notificationsOn() {
        NotificationManager manager =
            (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        return manager.areNotificationsEnabled();
    }

    // ---------------------------------------------------------------- ciò che manca

    /** Che cosa non ho potuto controllare, e sotto come rimediare: in una scheda sola. */
    private void addGaps(Inspector.Outcome outcome) {
        Verdict verdict = outcome.verdict;
        LinearLayout box = ui.card();
        box.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_eye_off, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 36, ""));
        line.addView(ui.label(s(R.string.home_gaps), 16, Ui.TEXT, true), ui.rest(12));
        box.addView(line);
        for (String gap : verdict.gaps) {
            box.addView(ui.label("· " + gap, 15, Ui.SOFT, false), ui.below(8));
        }
        LinearLayout fixes = ui.column();
        if (outcome.permissionMissing && !Inspector.hasLocationPermission(host)) {
            addFix(fixes, s(R.string.fix_no_permission),
                s(R.string.fix_open_app_settings),
                host.appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        }
        if (outcome.locationOff && !Inspector.isLocationOn(host)) {
            addFix(fixes, s(R.string.fix_location_off),
                s(R.string.fix_turn_on_location),
                new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
        if (outcome.bluetoothOff && !Inspector.isBluetoothOn(host)) {
            addFix(fixes, "", s(R.string.fix_turn_on_bluetooth),
                new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
        if (!outcome.wifiConnected) {
            addFix(fixes, "", s(R.string.fix_choose_wifi),
                new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
        if (verdict.gaps.isEmpty() && fixes.getChildCount() == 0) {
            return;
        }
        box.addView(fixes, ui.below(0));
        host.root().addView(box, ui.below(10));
    }

    /**
     * Un rimedio: il perché, se le righe sopra non lo dicono già, e il pulsante che porta dove si
     * sistema. Bluetooth e Wi-Fi spenti li dicono già le righe sopra: basta il pulsante.
     */
    private void addFix(LinearLayout box, String text, String action, final Intent intent) {
        LinearLayout fix = ui.column();
        if (!text.isEmpty()) {
            fix.setBackground(ui.rounded(Ui.WARN_TINT, 18));
            fix.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            fix.addView(ui.label(text, 15, Ui.TEXT, false), ui.below(0));
        }
        LinearLayout button = ui.chipButton(R.drawable.ic_external, action, Ui.WARN_TINT, Ui.WARN,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.launch(intent);
                }
            });
        if (!text.isEmpty()) {
            button.setBackground(ui.pressable(ui.rounded(Ui.CARD, 16)));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, WRAP);
        if (!text.isEmpty()) {
            params.topMargin = ui.dp(8);
        }
        fix.addView(button, params);
        box.addView(fix, ui.below(10));
    }
}
