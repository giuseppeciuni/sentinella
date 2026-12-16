package com.ciunix.sentinella;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * «Localizza»: una cosa sola, su un radar grande. Se il telefono sente il suo segnale la si trova
 * camminando («Avvicinati») e girandosi («Da che parte?»); se è un apparecchio di rete che il
 * telefono non sente, la si trova per esclusione: chiedo di continuo se risponde, mentre chi
 * cerca stacca una cosa alla volta. Mentre i segnali arrivano la pagina non viene ridisegnata
 * per intero: si aggiornano solo il radar e i testi.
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
    /** Dopo quanto silenzio si propone la ricerca per esclusione; le ricerche Wi-Fi sono rade. */
    private static final long SILENT_MS = 20000L;
    private static final long SILENT_SCANNED_MS = 75000L;
    /** Pausa fra una domanda "ci sei?" e la successiva, e fra due sguardi alla rete. */
    private static final long ASK_GAP_MS = 2000L;
    private static final long WHERE_MS = 5000L;
    /** Prima di dire che non risponde più lo si sente due volte. */
    private static final int GONE_TIMES = 2;

    /** Dove si trova il telefono rispetto alla rete dell'apparecchio. */
    enum Where { SAME, OTHER, NO_WIFI }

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
    /** L'apparecchio di rete, oppure null. */
    private NetworkScanner.Device device = null;
    /** Vero se il segnale seguito è solo probabilmente il suo. */
    private boolean guess = false;
    /** Vero se lo si cerca per esclusione invece di seguirne il segnale. */
    private boolean exclusion = false;
    /** Segnale trovato da SameDevice mentre si cerca per esclusione, oppure null. */
    private SameDevice.Match matched = null;
    private long matchAt = 0;
    private long openedAt = 0;
    private long heardAt = 0;
    // Per esclusione: una domanda alla volta; quelle arrivate dopo l'uscita si buttano
    private boolean presenceRunning = false;
    private int presenceGen = 0;
    private long nextAsk = 0;
    private long whereAt = 0;
    private Where where = Where.SAME;
    private boolean waitingCheck = false;
    private final List<FinderView.Answer> answers = new ArrayList<FinderView.Answer>();
    private long answeredAt = 0;
    private long hereAt = 0;
    private boolean wasHere = false;
    private int goneStreak = 0;
    private boolean gone = false;
    private boolean back = false;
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
    private View toExclusion;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (listening && finderView != null) {
                if (exclusion) {
                    updatePresence();
                } else {
                    updateFinder();
                }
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
        // Chiamata dopo che la pagina nuova ha acceso l'ascolto: il suono finito lo rimette in moto
        ring.stop();
        finderView = null;
        // Una domanda in volo finisce da sé: la sua risposta non vale più
        presenceGen = presenceGen + 1;
        nextAsk = 0;
        whereAt = 0;
    }

    private LiveSignals live() {
        return host.signals().live();
    }

    @Override
    public void onSignals() {
        long now = SystemClock.elapsedRealtime();
        if (exclusion && target.isEmpty() && matched == null && device != null
                && now >= matchAt) {
            // Il censimento si copia a ogni lettura: basta guardarlo ogni tanto
            matchAt = now + WHERE_MS;
            matched = SameDevice.find(device, neighbours(), host.signals().networks(),
                host.signals().devices());
            if (matched != null && finderView != null) {
                host.render();
                return;
            }
        }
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
        heardAt = now;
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
        if (beeper != null && Beeper.isOn(host) && !ring.isBusy() && !exclusion) {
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
        device = wanted.device;
        guess = wanted.guess;
        matched = null;
        matchAt = 0;
        if (device != null && target.isEmpty()) {
            // Qui conosco anche gli altri apparecchi della rete: si può abbinare per nome
            SameDevice.Match match = SameDevice.find(device, neighbours(),
                host.signals().networks(), host.signals().devices());
            if (match != null) {
                target = match.signal;
                guess = !match.sure;
            }
        }
        exclusion = device != null && target.isEmpty();
        openedAt = SystemClock.elapsedRealtime();
        heardAt = 0;
        resetPresence();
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
        toExclusion = null;
        addTargetCard();
        if (exclusion) {
            renderExclusion();
            return;
        }
        live().setPeriodic(!turning || !target.startsWith("wifi:"));
        host.addListeningFixes();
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
        addHint(searchBox);
        pace = null;
        if (target.startsWith("wifi:")) {
            pace = ui.label("", 15, Ui.MINT, true);
            searchBox.addView(pace, ui.below(8));
        }
        finderView = new FinderView(host, ui);
        searchBox.addView(finderView, ui.below(14));
        if (isScanned() && !turning) {
            searchBox.addView(ui.button(R.drawable.ic_scan, s(R.string.find_measure_now),
                Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        measureNow();
                    }
                }), ui.below(14));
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
                }), ui.below(14));
        }
        if (device != null) {
            toExclusion = ui.button(R.drawable.ic_unplug, s(R.string.localizza_to_exclusion),
                Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        setExclusion(true);
                    }
                });
            toExclusion.setVisibility(View.GONE);
            searchBox.addView(toExclusion, ui.below(14));
        }
        technicalLine = ui.mono("", 13, Ui.NIGHT_SOFT);
        if (host.isTechnical()) {
            searchBox.addView(technicalLine, ui.below(12));
        }
        ring.addTo(target);
        if (ring.isBusy()) {
            searchBox.setVisibility(View.GONE);
        }
        updateFinder();
    }

    /** L'istruzione grande, il suono, e una riga di dettaglio. */
    private void addHint(LinearLayout box) {
        LinearLayout line = ui.line();
        hintIcon = ui.icon(R.drawable.ic_search, Ui.MINT, 30);
        line.addView(hintIcon);
        hint = ui.label("", 22, Ui.NIGHT_TEXT, true);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        line.addView(hint, ui.rest(12));
        line.addView(Beeper.toggle(host, ui, Ui.NIGHT_TEXT));
        box.addView(line, ui.below(16));
        hintDetail = ui.label("", 15, Ui.NIGHT_SOFT, false);
        box.addView(hintDetail, ui.below(4));
    }

    /** Chi è, e come lo cerco: è la sola riga che dice se il segnale è solo forse il suo. */
    private void addTargetCard() {
        LinearLayout card = ui.line();
        card.setBackground(ui.rounded(Ui.NIGHT_RAISED, 20));
        card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        card.addView(ui.badge(Ui.drawableOf(targetSymbol), Ui.MINT, Ui.NIGHT, 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(targetName, 17, Ui.NIGHT_TEXT, true), 1));
        String how = s(R.string.find_looking);
        int ink = Ui.NIGHT_SOFT;
        if (exclusion) {
            how = s(R.string.localizza_how_exclusion);
        } else if (guess) {
            how = s(R.string.localizza_guess, signalName());
            ink = Ui.WARN_GLOW;
        }
        texts.addView(ui.lines(ui.label(how, 14, ink, false), 2));
        card.addView(texts, ui.rest(12));
        host.root().addView(card, ui.below(4));
    }

    /** Come si chiama il segnale seguito: il nome della rete o del Bluetooth, o l'indirizzo. */
    private String signalName() {
        String address = target.substring(target.indexOf(':') + 1);
        List<RadioRules.WifiNet> networks = host.signals().networks();
        if (networks != null && target.startsWith("wifi:")) {
            for (RadioRules.WifiNet net : networks) {
                if (net.bssid.equals(address) && !net.ssid.isEmpty()) {
                    return net.ssid;
                }
            }
        }
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null && target.startsWith("ble:")) {
            for (RadioRules.BleDevice ble : devices) {
                if (ble.address.equals(address) && !ble.name.isEmpty()) {
                    return ble.name;
                }
            }
        }
        return address;
    }

    /** Gli apparecchi della rete mostrata, per sapere se un nome è solo suo. */
    private List<NetworkScanner.Device> neighbours() {
        List<NetworkScanner.Device> devices = new ArrayList<NetworkScanner.Device>();
        Census.Net net = Inspector.shownNet(host);
        if (net != null) {
            for (Census.Entry entry : Inspector.census(host).entries(net)) {
                devices.add(entry.device);
            }
        }
        return devices;
    }

    /** Passa dalla ricerca del segnale a quella per esclusione, o il contrario. */
    private void setExclusion(boolean wanted) {
        if (!wanted && target.isEmpty() && matched != null) {
            target = matched.signal;
            guess = !matched.sure;
            finder = new Finder();
            live().follow(target);
            followConnection();
        }
        exclusion = wanted && device != null;
        turning = false;
        resetPresence();
        heardAt = 0;
        openedAt = SystemClock.elapsedRealtime();
        host.render();
    }

    // ---------------------------------------------------------------- per esclusione

    private void resetPresence() {
        presenceGen = presenceGen + 1;
        nextAsk = 0;
        whereAt = 0;
        where = Where.SAME;
        waitingCheck = false;
        answers.clear();
        answeredAt = 0;
        hereAt = 0;
        wasHere = false;
        goneStreak = 0;
        gone = false;
        back = false;
    }

    private void renderExclusion() {
        searchBox = ui.column();
        host.root().addView(searchBox, ui.below(0));
        addHint(searchBox);
        pace = ui.label("", 15, Ui.MINT, true);
        searchBox.addView(pace, ui.below(8));
        finderView = new FinderView(host, ui);
        searchBox.addView(finderView, ui.below(14));
        if (!target.isEmpty() || matched != null) {
            int text = R.string.localizza_follow_signal;
            if (target.isEmpty()) {
                text = R.string.localizza_signal_found;
            }
            searchBox.addView(ui.button(R.drawable.ic_waves, s(text), Ui.NIGHT_RAISED,
                Ui.NIGHT_TEXT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        setExclusion(false);
                    }
                }), ui.below(14));
        }
        technicalLine = ui.mono("", 13, Ui.NIGHT_SOFT);
        if (host.isTechnical()) {
            technicalLine.setText(device.ip + " · " + device.mac);
            searchBox.addView(technicalLine, ui.below(12));
        }
        updatePresence();
    }

    /** Domanda dopo domanda, finché la pagina si vede: una alla volta, mai durante un controllo. */
    private void leadPresence(long now) {
        if (now >= whereAt) {
            where = whereIsPhone(device);
            whereAt = now + WHERE_MS;
        }
        if (presenceRunning || now < nextAsk) {
            return;
        }
        waitingCheck = where == Where.SAME && Inspector.isRunning();
        if (where != Where.SAME || waitingCheck) {
            nextAsk = now + ASK_GAP_MS;
            return;
        }
        presenceRunning = true;
        final int asked = presenceGen;
        askPresence(device, new Inspector.PresenceWatcher() {
            @Override
            public void onPresence(NetworkScanner.Presence presence) {
                presenceRunning = false;
                if (asked == presenceGen && listening) {
                    heard(presence);
                }
            }
        });
    }

    /** Chiede se l'apparecchio risponde ancora; le prove mettono al suo posto una finta. */
    void askPresence(NetworkScanner.Device which, Inspector.PresenceWatcher watcher) {
        Inspector.checkPresence(host, which, watcher);
    }

    /** Il telefono è nella rete dell'apparecchio? Le prove lo sostituiscono. */
    Where whereIsPhone(NetworkScanner.Device which) {
        if (Inspector.currentNetworkKey(host) == null) {
            return Where.NO_WIFI;
        }
        Census.Net net = Inspector.shownNet(host);
        if (net == null) {
            return Where.OTHER;
        }
        if (which.key.isEmpty() || Inspector.census(host).entry(net, which.key) != null) {
            return Where.SAME;
        }
        return Where.OTHER;
    }

    private void heard(NetworkScanner.Presence presence) {
        long now = SystemClock.elapsedRealtime();
        answeredAt = now;
        nextAsk = now + ASK_GAP_MS;
        FinderView.Answer answer = FinderView.Answer.UNSURE;
        if (presence == NetworkScanner.Presence.HERE) {
            answer = FinderView.Answer.HERE;
            hereAt = now;
            back = gone;
            gone = false;
            wasHere = true;
            goneStreak = 0;
        } else if (presence == NetworkScanner.Presence.GONE) {
            answer = FinderView.Answer.GONE;
            goneStreak = goneStreak + 1;
            // Solo se prima rispondeva: allora è sparito mentre si staccava qualcosa
            if (goneStreak >= GONE_TIMES && wasHere && !gone) {
                gone = true;
                back = false;
                if (beeper != null && Beeper.isOn(host)) {
                    beeper.found();
                }
            }
        } else {
            // «Non so» non conta mai come staccato
            goneStreak = 0;
        }
        answers.add(answer);
        while (answers.size() > FinderView.ANSWERS) {
            answers.remove(0);
        }
        updatePresence();
    }

    private void updatePresence() {
        if (finderView == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        leadPresence(now);
        finderView.showPresence(targetSymbol, new ArrayList<FinderView.Answer>(answers),
            answeredAt, presenceRunning, gone);
        FinderView.Answer last = null;
        if (!answers.isEmpty()) {
            last = answers.get(answers.size() - 1);
        }
        int icon = R.drawable.ic_unplug;
        int title;
        int detail;
        if (where == Where.NO_WIFI) {
            icon = R.drawable.ic_wifi;
            title = R.string.localizza_no_wifi;
            detail = R.string.localizza_no_wifi_text;
        } else if (where == Where.OTHER) {
            icon = R.drawable.ic_wifi;
            title = R.string.localizza_other_net;
            detail = R.string.localizza_other_net_text;
        } else if (waitingCheck) {
            icon = R.drawable.ic_clock;
            title = R.string.localizza_wait_check;
            detail = R.string.localizza_wait_check_text;
        } else if (last == null) {
            icon = R.drawable.ic_search;
            title = R.string.localizza_asking;
            detail = R.string.localizza_asking_text;
        } else if (gone) {
            icon = R.drawable.ic_check;
            title = R.string.localizza_gone;
            detail = R.string.localizza_gone_text;
        } else if (back && last == FinderView.Answer.HERE) {
            icon = R.drawable.ic_plug;
            title = R.string.localizza_back;
            detail = R.string.localizza_back_text;
        } else if (last == FinderView.Answer.GONE && wasHere) {
            icon = R.drawable.ic_search;
            title = R.string.localizza_gone_once;
            detail = R.string.localizza_gone_once_text;
        } else if (last == FinderView.Answer.GONE) {
            icon = R.drawable.ic_search;
            title = R.string.localizza_silent;
            detail = R.string.localizza_silent_text;
        } else if (last == FinderView.Answer.UNSURE) {
            icon = R.drawable.ic_info;
            title = R.string.localizza_unsure;
            detail = R.string.localizza_unsure_text;
        } else {
            title = R.string.localizza_here;
            detail = R.string.localizza_here_text;
        }
        String text = s(title);
        if (!text.contentEquals(hint.getText())) {
            hint.setText(text);
            hintIcon.setImageResource(icon);
            hintIcon.setRotation(0);
            hintDetail.setText(s(detail));
        }
        String when = "";
        if (where == Where.SAME && hereAt > 0) {
            when = s(R.string.localizza_last_answer, ago(now - hereAt));
        }
        if (!when.contentEquals(pace.getText())) {
            pace.setText(when);
        }
    }

    /** «12 s» o «3 min»: la stessa scrittura nelle due lingue. */
    private static String ago(long millis) {
        long seconds = Math.max(0, millis / 1000);
        if (seconds < 60) {
            return seconds + " s";
        }
        return (seconds / 60) + " min";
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
        if (toExclusion != null) {
            int shown = View.GONE;
            if (isSilent(now)) {
                shown = View.VISIBLE;
            }
            toExclusion.setVisibility(shown);
        }
    }

    /** Vero se il segnale tace da un pezzo: allora conviene cercarlo per esclusione. */
    private boolean isSilent(long now) {
        long limit = SILENT_MS;
        if (isScanned()) {
            limit = SILENT_SCANNED_MS;
        }
        return now - Math.max(openedAt, heardAt) > limit;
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
