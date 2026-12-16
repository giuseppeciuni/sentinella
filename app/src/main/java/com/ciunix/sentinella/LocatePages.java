package com.ciunix.sentinella;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * «Localizza»: una cosa sola, da trovare camminando e girandosi. Mentre i segnali arrivano la
 * pagina non viene ridisegnata per intero: si aggiornano solo il radar e i testi.
 */
class LocatePages implements Signals.Listener {

    /** Che cosa si cerca. */
    static class Target {
        /** Segnale da seguire ("wifi:..." o "ble:..."), vuoto se il telefono non può sentirlo. */
        String signal = "";
        String name = "";
        Symbol symbol = Symbol.UNKNOWN;
        /** L'apparecchio di rete, per cercarlo per esclusione; null se è solo un segnale. */
        NetworkScanner.Device device = null;
        /** Vero se il segnale è solo probabilmente il suo: vedi SameDevice. */
        boolean guess = false;
    }


    private static final long REBUILD_MS = 4000L;
    private static final long FRAME_MS = 100L;
    /** Tappe per le reti lette con una ricerca: Android ne concede quattro di fila. */
    private static final int SCAN_STOPS = 4;
    /** Tappe quando le letture sono frequenti: più tappe, giro di una quarantina di secondi. */
    private static final int LIVE_STOPS = 6;
    /** Prima di chiedere la ricerca, chi gira deve essere fermo da un po'. */
    private static final long SCAN_DELAY_MS = Finder.SETTLE_MS + 1000L;
    /** Se la ricerca non ha sentito la rete, se ne chiede un'altra. */
    private static final long SCAN_AGAIN_MS = 10000L;
    private static final long COMPASS_WAIT_MS = 3000L;
    private static final long BEAT_IDLE_MS = 250L;
    /** Oltre questo numero di segnali l'elenco da scegliere si divide in gruppi. */
    private static final int LONG_LIST = 6;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity host;
    private final Ui ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Compass compass;
    private final Motion motion;
    private boolean listening = false;
    private Finder finder = new Finder();
    private String target = "";
    private String targetName = "";
    private Symbol targetSymbol = Symbol.UNKNOWN;
    private boolean turning = false;
    /** Vero se il segnale cercato è la rete a cui il telefono è collegato. */
    private boolean targetConnected = false;
    /** Frequenza della rete cercata in MHz, 0 se non si sa. */
    private int targetFrequency = 0;
    private long turnSince = 0;
    private long scanAsked = 0;
    /** Ricerca chiesta per misurare il punto in cui ci si è fermati, e ultimo punto misurato. */
    private long spotAsked = 0;
    private long spotDone = 0;
    private boolean announced = false;
    private Beeper beeper;
    private final RingPanel ring;
    /** Tutto ciò che segue il segnale: si nasconde mentre il tracker suona. */
    private LinearLayout searchBox;
    private FinderView finderView;
    private TextView hint;
    private TextView hintDetail;
    private TextView pace;
    private TextView technicalLine;
    private ImageView hintIcon;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (listening && finderView != null) {
                updateFinder();
                handler.postDelayed(this, FRAME_MS);
            }
        }
    };

    /** Beep come un sensore di parcheggio, solo per i segnali letti più volte al secondo. */
    private final Runnable beat = new Runnable() {
        @Override
        public void run() {
            if (!listening || finderView == null) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            long delay = BEAT_IDLE_MS;
            if (!turning && !isScanned() && finder.isFresh(now)) {
                beep(Finder.strength(finder.level()));
                delay = Finder.beepGap(finder.level());
            }
            handler.postDelayed(this, delay);
        }
    };

    LocatePages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        compass = new Compass(host);
        motion = new Motion(host);
        ring = new RingPanel(host, ui, true) {
            @Override
            void onBusy(boolean busy) {
                searchBox.setVisibility(View.VISIBLE);
                if (busy) {
                    searchBox.setVisibility(View.GONE);
                }
                // Alla ripresa si ricomincia: le letture di prima direbbero che è sparito
                finder = new Finder();
                host().signals().pause(busy);
            }
        };
    }

    private MainActivity host() {
        return host;
    }

    // ---------------------------------------------------------------- ascolto

    /** Bussola, passi e beep: servono solo qui. I segnali li ascolta già Signals. */
    void startListening() {
        if (!listening) {
            listening = true;
            live().follow(target);
            compass.start();
            motion.start();
            beeper = new Beeper(host);
        }
        handler.removeCallbacks(frame);
        handler.post(frame);
        handler.removeCallbacks(beat);
        handler.post(beat);
    }

    void stopListening() {
        if (listening) {
            listening = false;
            live().follow("");
            compass.stop();
            motion.stop();
            beeper.release();
            beeper = null;
        }
        handler.removeCallbacks(frame);
        handler.removeCallbacks(beat);
        finderView = null;
    }

    private LiveSignals live() {
        return host.signals().live();
    }

    @Override
    public void onSignals() {
        followConnection();
        if (finderView != null && host.signals().devices() != null) {
            ring.hear(host.signals().devices());
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
        read(rssi, taken);
    }

    private void read(int rssi, long taken) {
        long now = SystemClock.elapsedRealtime();
        double heading = compass.heading();
        if (turning && finder.stops() > 0) {
            keep(now, rssi);
            if (!Double.isNaN(heading) && finder.addStill(taken, rssi, heading)
                    && finder.stop() == Finder.Stop.TURN) {
                beep(0.5);
            }
        } else if (turning && !Double.isNaN(heading)) {
            finder.add(now, rssi, heading);
        } else {
            keep(now, rssi);
        }
        // Le reti lette con una ricerca: un beep per lettura, più acuto se più forte
        if (!turning && isScanned()) {
            if (isSpot(now, taken)) {
                finder.addSpot(now, rssi);
                spotDone = now;
            }
            beep(Finder.strength(rssi));
        }
    }

    private void keep(long now, int rssi) {
        if (isScanned()) {
            finder.addScan(now, rssi);
        } else {
            finder.add(now, rssi);
        }
    }

    /**
     * Una lettura vale per il punto in cui ci si è fermati se viene dalla ricerca chiesta lì.
     * Senza accelerometro ogni lettura è un punto, come quando si misurava a tempo.
     */
    private boolean isSpot(long now, long taken) {
        if (!motion.steps().works(now)) {
            return true;
        }
        return spotAsked > spotDone && taken >= spotAsked - 1000L;
    }

    /** Se il telefono si collega o si scollega dalla rete cercata, il giro cambia passo. */
    private void followConnection() {
        List<RadioRules.WifiNet> networks = host.signals().networks();
        if (networks == null || !target.startsWith("wifi:")) {
            return;
        }
        boolean connected = false;
        for (RadioRules.WifiNet net : networks) {
            if (target.equals("wifi:" + net.bssid)) {
                connected = net.connected;
                targetFrequency = net.frequency;
            }
        }
        if (connected != targetConnected) {
            targetConnected = connected;
            if (turning && finder.stopsDone() == 0) {
                startTurn(SystemClock.elapsedRealtime());
            }
        }
    }

    /** Vero per una rete Wi-Fi che si legge solo con una ricerca. */
    private boolean isScanned() {
        return target.startsWith("wifi:") && !targetConnected;
    }

    private void startTurn(long now) {
        int stops = 0;
        if (isScanned() && !live().scans().isUnlimited()) {
            stops = SCAN_STOPS;
        } else if (target.startsWith("wifi:")) {
            stops = LIVE_STOPS;
        }
        finder.restartTurn(stops, now);
        turnSince = now;
        scanAsked = 0;
        announced = false;
    }

    private void beep(double strength) {
        if (beeper != null && Beeper.isOn(host) && !ring.isBusy()) {
            beeper.tick(strength);
        }
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    // ---------------------------------------------------------------- ricerca a piedi

    /** Comincia da capo con un'altra cosa. */
    void setTarget(Target wanted) {
        target = wanted.signal;
        targetName = wanted.name;
        targetSymbol = wanted.symbol;
        turning = false;
        targetConnected = false;
        targetFrequency = 0;
        spotAsked = 0;
        spotDone = 0;
        finder = new Finder();
        live().follow(target);
        followConnection();
    }

    void render() {
        finderView = null;
        live().setPeriodic(!turning || !target.startsWith("wifi:"));
        host.addListeningFixes();
        addTargetCard();
        searchBox = ui.column();
        host.root().addView(searchBox, ui.below(0));
        if (compass.isAvailable()) {
            int current = 0;
            if (turning) {
                current = 1;
            }
            searchBox.addView(ui.segments(
                new int[] {R.drawable.ic_waves, R.drawable.ic_scan},
                new String[] {s(R.string.find_tab_closer), s(R.string.find_tab_direction)}, current,
                true, new Ui.Choice() {
                    @Override
                    public void onChosen(int index) {
                        turning = index == 1;
                        startTurn(SystemClock.elapsedRealtime());
                        host.render();
                    }
                }), ui.below(12));
        }
        finderView = new FinderView(host, ui);
        searchBox.addView(finderView, ui.below(16));
        LinearLayout line = ui.line();
        hintIcon = ui.icon(R.drawable.ic_search, Ui.MINT, 30);
        line.addView(hintIcon);
        hint = ui.label("", 22, Ui.NIGHT_TEXT, true);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        line.addView(hint, ui.rest(12));
        line.addView(Beeper.toggle(host, ui, Ui.NIGHT_TEXT));
        searchBox.addView(line, ui.below(14));
        hintDetail = ui.label("", 16, Ui.NIGHT_SOFT, false);
        searchBox.addView(hintDetail, ui.below(6));
        pace = null;
        if (target.startsWith("wifi:")) {
            pace = ui.label("", 16, Ui.MINT, true);
            searchBox.addView(pace, ui.below(10));
        }
        if (isScanned() && !turning) {
            searchBox.addView(ui.button(R.drawable.ic_scan, s(R.string.find_measure_now),
                Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        measureNow();
                    }
                }), ui.below(14));
        }
        technicalLine = ui.mono("", 13, Ui.NIGHT_SOFT);
        if (host.isTechnical()) {
            searchBox.addView(technicalLine, ui.below(12));
        }
        if (turning) {
            searchBox.addView(ui.button(R.drawable.ic_refresh, s(R.string.find_restart_turn),
                Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startTurn(SystemClock.elapsedRealtime());
                        updateFinder();
                        host.toast(s(R.string.find_turn_restarted));
                    }
                }), ui.below(18));
        }
        ring.addTo(target);
        if (ring.isBusy()) {
            searchBox.setVisibility(View.GONE);
        }
        updateFinder();
    }

    private void addTargetCard() {
        LinearLayout card = ui.line();
        card.setBackground(ui.rounded(Ui.NIGHT_RAISED, 20));
        card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        card.addView(ui.badge(Ui.drawableOf(targetSymbol), Ui.MINT, Ui.NIGHT, 46, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(targetName, 17, Ui.NIGHT_TEXT, true), 1));
        texts.addView(ui.label(s(R.string.find_looking), 14, Ui.NIGHT_SOFT, false));
        card.addView(texts, ui.rest(12));
        host.root().addView(card, ui.below(4));
    }

    private void updateFinder() {
        long now = SystemClock.elapsedRealtime();
        double heading = compass.heading();
        if (turning && finder.stops() > 0) {
            leadStops(now, heading);
        }
        boolean spots = isScanned() && !turning;
        if (spots) {
            leadSpots(now);
        }
        finderView.show(finder, heading, turning, spots,
            Finder.nearLevel(0, targetFrequency));
        int icon = R.drawable.ic_search;
        float rotation = 0;
        String text;
        String detail;
        if (turning && Double.isNaN(heading) && now - turnSince > COMPASS_WAIT_MS) {
            text = s(R.string.find_compass_silent);
            detail = s(R.string.find_compass_silent_text);
        } else if (turning && finder.stops() > 0) {
            text = stopTitle();
            detail = stopDetail(now);
        } else if (spots && (isAsking(now) || motion.steps().wantsMeasure(now))) {
            text = s(R.string.find_spot_hold);
            detail = s(R.string.find_spot_hold_text);
            if (!isAsking(now) && live().scans().nextAt(now) > now) {
                detail = s(R.string.find_scan_quota);
            }
        } else if (spots && !finder.spots().isEmpty()) {
            text = spotTitle();
            detail = spotDetail();
        } else if (spots && motion.steps().works(now)) {
            text = s(R.string.find_spot_walk);
            detail = s(R.string.find_spot_walk_text);
        } else if (!finder.hasSignal()) {
            text = s(R.string.find_waiting);
            detail = s(R.string.find_waiting_ble);
            if (target.startsWith("wifi:")) {
                detail = s(R.string.find_waiting_wifi);
            }
        } else if (finder.isLost(now) && target.startsWith("ble:")) {
            text = s(R.string.find_lost);
            detail = s(R.string.find_lost_text);
        } else if (turning) {
            double direction = finder.direction();
            if (!finder.isTurnComplete()) {
                text = s(R.string.find_turn);
                detail = s(R.string.find_turn_text, finder.measuredSectors(),
                    Finder.ENOUGH_SECTORS);
            } else if (Double.isNaN(direction)) {
                text = s(R.string.find_same_everywhere);
                detail = s(R.string.find_same_everywhere_text);
            } else {
                text = s(R.string.find_follow_arrow);
                detail = s(R.string.find_follow_arrow_text);
            }
        } else {
            Finder.Trend trend = finder.trend(now);
            detail = s(R.string.find_now_it_is, nearness());
            if (trend == Finder.Trend.CLOSER) {
                text = s(R.string.find_closer);
                icon = R.drawable.ic_back;
                rotation = 90;
            } else if (trend == Finder.Trend.FARTHER) {
                text = s(R.string.find_farther);
                icon = R.drawable.ic_back;
                rotation = -90;
            } else if (finder.strongest() - finder.level() < 3 && finder.level() > -60) {
                text = s(R.string.find_search_here);
                detail = detail + " " + s(R.string.find_strongest_spot);
            } else {
                text = s(R.string.find_move_slowly);
            }
        }
        if (!text.contentEquals(hint.getText())) {
            hint.setText(text);
            hintIcon.setImageResource(icon);
            hintIcon.setRotation(rotation);
        }
        if (!detail.contentEquals(hintDetail.getText())) {
            hintDetail.setText(detail);
        }
        if (pace != null) {
            pace.setText(paceText(now));
        }
        if (turning && !announced && !Double.isNaN(finder.direction())) {
            announced = true;
            if (beeper != null && Beeper.isOn(host)) {
                beeper.found();
            }
        }
        if (host.isTechnical()) {
            technicalLine.setText(technicalText(heading));
        }
    }

    // ---------------------------------------------------------------- giro a tappe

    /**
     * Fa avanzare il giro: una tappa nuova quando la bussola dice che ci si è girati
     * abbastanza, e per le reti lette con una ricerca la ricerca, chiesta solo da fermi.
     */
    private void leadStops(long now, double heading) {
        finder.turned(now, heading);
        if (!isScanned() || finder.stop() != Finder.Stop.HOLD
                || now < finder.holdSince() + SCAN_DELAY_MS) {
            return;
        }
        boolean asked = scanAsked >= finder.holdSince() && now - scanAsked < SCAN_AGAIN_MS;
        if (!asked && live().scans().nextAt(now) <= now && live().scanNow()) {
            scanAsked = now;
        }
    }

    private String stopTitle() {
        if (finder.stop() == Finder.Stop.HOLD) {
            return s(R.string.find_stop_hold);
        }
        if (finder.stop() == Finder.Stop.TURN) {
            if (finder.stops() == SCAN_STOPS) {
                return s(R.string.find_stop_quarter);
            }
            return s(R.string.find_stop_sixth);
        }
        if (Double.isNaN(finder.direction())) {
            return s(R.string.find_same_everywhere);
        }
        return s(R.string.find_follow_arrow);
    }

    private String stopDetail(long now) {
        if (finder.stop() == Finder.Stop.HOLD) {
            String detail = s(R.string.find_stop_hold_text, finder.stopsDone() + 1,
                finder.stops());
            if (isScanned() && live().scans().nextAt(now) > now) {
                detail = detail + " " + s(R.string.find_scan_quota);
            }
            return detail;
        }
        if (finder.stop() == Finder.Stop.TURN) {
            return s(R.string.find_stop_turn_text, finder.stopsDone(), finder.stops());
        }
        if (Double.isNaN(finder.direction())) {
            return s(R.string.find_same_everywhere_text);
        }
        return s(R.string.find_follow_arrow_text);
    }

    /** Per il Wi-Fi: quando arriva la prossima lettura, perché nessuno aspetti senza saperlo. */
    private String paceText(long now) {
        if (turning && finder.stops() > 0 && finder.stop() == Finder.Stop.TURN) {
            return s(R.string.find_next_stop);
        }
        if (turning && finder.stops() > 0 && finder.stop() == Finder.Stop.DONE) {
            return "";
        }
        long next = now;
        if (turning && finder.stops() > 0) {
            next = finder.holdSince() + Finder.SETTLE_MS + Finder.RSSI_POLL_MS;
            if (isScanned()) {
                next = Math.max(finder.holdSince() + SCAN_DELAY_MS, live().scans().nextAt(now));
                if (scanAsked >= finder.holdSince() && now - scanAsked < SCAN_AGAIN_MS) {
                    next = now;
                }
            }
        } else if (isScanned() && motion.steps().works(now)) {
            if (isAsking(now)) {
                return s(R.string.find_measuring_now);
            }
            if (!motion.steps().wantsMeasure(now)) {
                return s(R.string.find_spot_when_still);
            }
            next = live().scans().nextAt(now);
        } else if (isScanned()) {
            next = live().nextPeriodicScan(now);
        }
        long seconds = (next - now + 999) / 1000;
        if (seconds <= 0) {
            return s(R.string.find_measuring_now);
        }
        return s(R.string.find_next_reading, seconds);
    }

    // ---------------------------------------------------------------- punti

    private String nearness() {
        return RadioRules.nearness(Finder.nearLevel(finder.level(), targetFrequency), ui.lang);
    }

    /** Vero mentre si aspetta il risultato della ricerca chiesta in questo punto. */
    private boolean isAsking(long now) {
        return spotAsked > spotDone && now - spotAsked < SCAN_AGAIN_MS;
    }

    /**
     * Le ricerche si chiedono da fermi, dopo qualche passo: così ognuna misura un punto nuovo.
     * Se l'accelerometro manca o tace si torna alle ricerche a tempo.
     */
    private void leadSpots(long now) {
        Finder.Steps steps = motion.steps();
        live().setPeriodic(!steps.works(now));
        if (steps.wantsMeasure(now) && !isAsking(now) && live().scans().nextAt(now) <= now) {
            askSpot(now);
        }
    }

    private void askSpot(long now) {
        if (live().scanNow()) {
            spotAsked = now;
            motion.steps().mark(now);
        }
    }

    /** Il pulsante, per chi vuole decidere da sé dove misurare. */
    private void measureNow() {
        long now = SystemClock.elapsedRealtime();
        if (isAsking(now)) {
            return;
        }
        if (live().scans().nextAt(now) <= now) {
            askSpot(now);
        }
        long wait = (live().scans().nextAt(now) - now + 999) / 1000;
        if (!isAsking(now) && wait > 0) {
            host.toast(s(R.string.find_measure_wait, wait));
        }
        updateFinder();
    }

    private String spotTitle() {
        int delta = finder.spotDelta();
        switch (finder.change()) {
            case STRONGER:
                return s(R.string.find_spot_stronger, delta);
            case MAYBE_STRONGER:
                return s(R.string.find_spot_maybe_stronger, delta);
            case SAME:
                return s(R.string.find_spot_same);
            case MAYBE_WEAKER:
                return s(R.string.find_spot_maybe_weaker, delta);
            case WEAKER:
                return s(R.string.find_spot_weaker, delta);
            default:
                return s(R.string.find_spot_first);
        }
    }

    private String spotDetail() {
        String detail;
        switch (finder.change()) {
            case STRONGER:
                detail = s(R.string.find_spot_stronger_text);
                break;
            case MAYBE_STRONGER:
            case MAYBE_WEAKER:
                detail = s(R.string.find_spot_maybe_text);
                break;
            case SAME:
                detail = s(R.string.find_spot_same_text);
                break;
            case WEAKER:
                detail = s(R.string.find_spot_weaker_text);
                break;
            default:
                return s(R.string.find_now_it_is, nearness()) + " "
                    + s(R.string.find_spot_first_text);
        }
        List<Finder.Sample> spots = finder.spots();
        int below = (int) Math.round(finder.bestSpot() - spots.get(spots.size() - 1).level);
        if (below <= 0) {
            return detail + " " + s(R.string.find_strongest_spot);
        }
        return detail + " " + s(R.string.find_spot_below_best, below);
    }

    private String technicalText(double heading) {
        String text = target.substring(target.indexOf(':') + 1);
        if (finder.hasSignal()) {
            text = text + "\n" + s(R.string.find_tech_level, Math.round(finder.level()),
                Math.round(finder.strongest()));
        }
        if (turning && !Double.isNaN(heading)) {
            text = text + "\n" + s(R.string.find_tech_compass, Math.round(heading),
                finder.measuredSectors(), Finder.SECTORS);
            double direction = finder.direction();
            if (!Double.isNaN(direction)) {
                text = text + " · " + s(R.string.find_tech_source, Math.round(direction));
            }
        }
        if (isScanned()) {
            int limit = R.string.find_tech_throttle_on;
            if (live().scans().isUnlimited()) {
                limit = R.string.find_tech_throttle_off;
            }
            text = text + "\n" + s(limit);
        }
        return text;
    }
}
