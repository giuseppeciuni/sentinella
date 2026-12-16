package com.ciunix.sentinella;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pagine dei segnali radio: onde dal vivo, ricerca a piedi di una sorgente, tracker.
 * Mentre i segnali arrivano la pagina non viene ridisegnata per intero: si aggiornano solo il
 * grafico e i testi, altrimenti non si riuscirebbe a toccare nulla.
 */
class SignalPages {

    private static final long REBUILD_MS = 4000L;
    private static final long FRAME_MS = 100L;
    /**
     * Distanza minima fra due riprese dell'ascolto: Android concede cinque ricerche Bluetooth in
     * mezzo minuto, e su molte versioni la sesta resta muta senza dirlo.
     */
    private static final long RESUME_GAP_MS = 8000L;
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
    private final LiveSignals live;
    private final Compass compass;
    private final Motion motion;
    private boolean listening = false;
    /** Da quando dura l'ascolto del Bluetooth, in millisecondi dall'accensione. */
    private long liveSince = 0;

    // Onde
    private List<RadioRules.WifiNet> networks = null;
    private List<RadioRules.BleDevice> devices = null;
    private boolean heard = false;
    private Waves.Band band = Waves.Band.WIFI_2;
    private String selected = "";
    private WaveView chart;
    private LinearLayout tabsBox;
    private LinearLayout chosenBox;
    private LinearLayout listBox;
    private TextView freshness;
    private final Map<String, TextView> listNotes = new HashMap<String, TextView>();
    private String listSignature = "";
    private long listTime = 0;
    /** Ordine in cui le onde stanno nel grafico semplice. */
    private List<String> order = new ArrayList<String>();

    // Ricerca a piedi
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

    private final Runnable resume = new Runnable() {
        @Override
        public void run() {
            if (listening) {
                // Si ricomincia da capo: le letture di prima direbbero che il segnale è perso
                finder = new Finder();
                startLive();
            }
        }
    };

    SignalPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        compass = new Compass(host);
        motion = new Motion(host);
        live = new LiveSignals(host, new LiveSignals.Listener() {
            @Override
            public void onSignals(List<RadioRules.WifiNet> newNetworks,
                                  List<RadioRules.BleDevice> newDevices) {
                receive(newNetworks, newDevices);
            }

            @Override
            public void onReading(int rssi, long taken) {
                read(rssi, taken);
            }
        });
        ring = new RingPanel(host, ui, true) {
            @Override
            void onBusy(boolean busy) {
                pauseListening(busy);
            }
        };
    }

    // ---------------------------------------------------------------- ascolto

    void startListening() {
        if (!listening) {
            listening = true;
            live.follow(target);
            startLive();
            compass.start();
            motion.start();
            beeper = new Beeper(host);
        }
        handler.removeCallbacks(frame);
        handler.post(frame);
        handler.removeCallbacks(beat);
        handler.post(beat);
    }

    private void startLive() {
        liveSince = SystemClock.elapsedRealtime();
        live.start();
    }

    /**
     * Mentre un tracker suona non ascolto: il telefono ha una radio sola, e cercare disturba il
     * collegamento. Da collegato, poi, il tracker di solito non si annuncia più.
     */
    private void pauseListening(boolean pause) {
        handler.removeCallbacks(resume);
        if (pause) {
            live.stop();
            searchBox.setVisibility(View.GONE);
        } else {
            searchBox.setVisibility(View.VISIBLE);
            long gone = SystemClock.elapsedRealtime() - liveSince;
            handler.postDelayed(resume, Math.max(0, RESUME_GAP_MS - gone));
        }
    }

    void stopListening() {
        if (listening) {
            listening = false;
            live.stop();
            compass.stop();
            motion.stop();
            heard = false;
            beeper.release();
            beeper = null;
        }
        handler.removeCallbacks(frame);
        handler.removeCallbacks(beat);
        handler.removeCallbacks(resume);
        chart = null;
        finderView = null;
    }

    private void receive(List<RadioRules.WifiNet> newNetworks,
                         List<RadioRules.BleDevice> newDevices) {
        networks = newNetworks;
        devices = newDevices;
        followConnection();
        boolean first = !heard;
        heard = true;
        if (chart != null) {
            updateWaves(first);
        } else if (MainActivity.PAGE_FIND.equals(host.currentPage()) && target.isEmpty()) {
            updateChoices(first);
        } else if (finderView != null) {
            ring.hear(devices);
        }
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
        if (isScanned() && !live.scans().isUnlimited()) {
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

    /** Tutti i segnali sentiti adesso, i sospetti per primi. */
    private List<Waves.Wave> allWaves() {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                waves.add(Waves.of(device, ui.lang));
            }
        }
        Waves.sort(waves);
        return waves;
    }

    // ---------------------------------------------------------------- onde

    void renderWaves() {
        live.setPeriodic(true);
        host.addTitle(s(R.string.wave_title), "");
        host.addListeningFixes();
        tabsBox = ui.column();
        host.root().addView(tabsBox, ui.below(10));
        LinearLayout panel = ui.night();
        panel.setPadding(ui.dp(10), ui.dp(14), ui.dp(10), ui.dp(10));
        chart = new WaveView(host, ui);
        chart.setPicker(new WaveView.Picker() {
            @Override
            public void onPick(Waves.Wave wave) {
                selected = wave.key;
                updateWaves(true);
            }
        });
        int height = 270;
        if (isOnAxis()) {
            panel.addView(chart, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        } else {
            HorizontalScrollView slider = new HorizontalScrollView(host);
            slider.setFillViewport(true);
            slider.setHorizontalScrollBarEnabled(false);
            slider.addView(chart, new ViewGroup.LayoutParams(WRAP, MATCH));
            panel.addView(slider, new LinearLayout.LayoutParams(MATCH, ui.dp(height)));
        }
        host.root().addView(panel, ui.below(12));
        chosenBox = ui.column();
        host.root().addView(chosenBox, ui.below(0));
        freshness = ui.label("", 14, Ui.SOFT, false);
        host.root().addView(freshness, ui.below(12));
        listBox = ui.column();
        host.root().addView(listBox, ui.below(0));
        listSignature = "";
        updateWaves(true);
    }

    /** Nella grafica tecnica ogni rete sta sul suo canale; il Bluetooth lo cambia di continuo. */
    private boolean isOnAxis() {
        return host.isTechnical() && band != Waves.Band.BLUETOOTH;
    }

    private void renderBands() {
        tabsBox.removeAllViews();
        final List<Waves.Band> bands = new ArrayList<Waves.Band>();
        List<String> names = new ArrayList<String>();
        if (host.isTechnical()) {
            bands.add(Waves.Band.WIFI_2);
            bands.add(Waves.Band.WIFI_5);
            if (hasSixGigahertz()) {
                bands.add(Waves.Band.WIFI_6);
            }
            for (Waves.Band item : bands) {
                names.add(item.label);
            }
        } else {
            bands.add(Waves.Band.WIFI_2);
            names.add("Wi-Fi");
        }
        bands.add(Waves.Band.BLUETOOTH);
        names.add("Bluetooth");
        int current = Math.max(0, bands.indexOf(band));
        if (!host.isTechnical() && band != Waves.Band.BLUETOOTH) {
            current = 0;
        }
        int[] icons = null;
        if (bands.size() == 2) {
            icons = new int[] {R.drawable.ic_wifi, R.drawable.ic_bluetooth};
        }
        tabsBox.addView(ui.segments(icons, names.toArray(new String[0]), current, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    band = bands.get(index);
                    selected = "";
                    host.render();
                }
            }));
    }

    private boolean hasSixGigahertz() {
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (Waves.bandOf(net) == Waves.Band.WIFI_6) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isShown(Waves.Wave wave) {
        if (band == Waves.Band.BLUETOOTH || wave.band == Waves.Band.BLUETOOTH) {
            return wave.band == band;
        }
        return !host.isTechnical() || wave.band == band;
    }

    /** full: vero se è cambiata la scelta dell'utente, e non solo il segnale. */
    private void updateWaves(boolean full) {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        for (Waves.Wave wave : allWaves()) {
            if (isShown(wave)) {
                waves.add(wave);
            }
        }
        if (full) {
            renderBands();
        }
        Waves.Wave chosen = null;
        for (Waves.Wave wave : waves) {
            if (wave.key.equals(selected)) {
                chosen = wave;
            }
        }
        if (chosen == null && !waves.isEmpty()) {
            chosen = waves.get(0);
            selected = chosen.key;
        }
        if (isOnAxis()) {
            chart.showOnAxis(waves, Waves.axisFor(band, waves));
        } else {
            chart.showSide(stable(waves), false);
        }
        chart.select(selected);
        renderChosen(chosen);
        renderFreshness(waves);
        updateList(waves, full);
    }

    /** Nel grafico semplice le onde tengono il posto: se si scambiassero non si toccherebbero. */
    private List<Waves.Wave> stable(List<Waves.Wave> waves) {
        Map<String, Waves.Wave> byKey = new HashMap<String, Waves.Wave>();
        for (Waves.Wave wave : waves) {
            byKey.put(wave.key, wave);
        }
        List<Waves.Wave> ordered = new ArrayList<Waves.Wave>();
        List<String> kept = new ArrayList<String>();
        for (String key : order) {
            if (byKey.containsKey(key)) {
                ordered.add(byKey.remove(key));
                kept.add(key);
            }
        }
        for (Waves.Wave wave : waves) {
            if (byKey.containsKey(wave.key)) {
                // I sospetti nuovi vanno davanti a tutti, gli altri in coda
                if (Waves.isFlagged(wave)) {
                    ordered.add(0, wave);
                    kept.add(0, wave.key);
                } else {
                    ordered.add(wave);
                    kept.add(wave.key);
                }
            }
        }
        order = kept;
        return ordered;
    }

    private void renderChosen(final Waves.Wave wave) {
        chosenBox.removeAllViews();
        if (wave == null) {
            return;
        }
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(waveBadge(wave, 50));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(wave.label, 18, Ui.TEXT, true), 2));
        String about = RadioRules.nearness(wave.rssi, ui.lang);
        if (wave.tone == Waves.Tone.OWN) {
            about = s(R.string.wave_connected_network) + " · " + about;
        } else if (!wave.symbol.label(ui.lang).equals(wave.label)) {
            about = wave.symbol.label(ui.lang) + " · " + about;
        }
        texts.addView(ui.label(about, 15, Ui.SOFT, false));
        if (host.isTechnical()) {
            texts.addView(ui.mono(wave.technical, 12, Ui.SOFT), ui.below(4));
        }
        line.addView(texts, ui.rest(12));
        box.addView(line);
        box.addView(ui.primary(R.drawable.ic_search, s(R.string.dev_find_it),
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openFinder(wave.key, wave.label, wave.symbol);
            }
        }), ui.below(12));
        chosenBox.addView(box, ui.below(12));
    }

    private FrameLayout waveBadge(Waves.Wave wave, int sizeDp) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (wave.tone == Waves.Tone.ALERT) {
            ink = Ui.ALERT;
            mark = "!";
        } else if (wave.tone == Waves.Tone.WARN) {
            ink = Ui.WARN;
        } else if (wave.tone == Waves.Tone.OWN) {
            ink = Ui.BRAND;
        }
        return ui.badge(Ui.drawableOf(wave.symbol), ink, Ui.tintOf(ink), sizeDp, mark);
    }

    private void renderFreshness(List<Waves.Wave> waves) {
        String text;
        if (!heard) {
            text = s(R.string.wave_listening);
        } else if (band == Waves.Band.BLUETOOTH && devices == null) {
            text = s(R.string.wave_no_bluetooth);
        } else if (band != Waves.Band.BLUETOOTH && networks == null) {
            text = s(R.string.wave_no_wifi);
        } else if (waves.isEmpty()) {
            text = s(R.string.wave_no_signal);
        } else if (band == Waves.Band.BLUETOOTH) {
            text = s(R.string.wave_live);
        } else {
            int age = Integer.MAX_VALUE;
            for (RadioRules.WifiNet net : networks) {
                if (!net.connected) {
                    age = Math.min(age, net.age);
                }
            }
            text = s(R.string.wave_tap);
            if (age != Integer.MAX_VALUE) {
                text = text + " " + s(R.string.wave_wifi_age, age);
            }
        }
        freshness.setText(text);
    }

    private void updateList(List<Waves.Wave> waves, boolean full) {
        long now = SystemClock.elapsedRealtime();
        StringBuilder signature = new StringBuilder(selected);
        for (Waves.Wave wave : waves) {
            signature.append(wave.key);
        }
        boolean changed = !signature.toString().equals(listSignature);
        if (!full && (!changed || now - listTime < REBUILD_MS)) {
            for (Waves.Wave wave : waves) {
                TextView note = listNotes.get(wave.key);
                if (note != null) {
                    note.setText(noteOf(wave));
                }
            }
            return;
        }
        listSignature = signature.toString();
        listTime = now;
        listBox.removeAllViews();
        listNotes.clear();
        for (final Waves.Wave wave : waves) {
            LinearLayout row = signalRow(wave, Ui.CARD, Ui.TEXT, Ui.SOFT);
            ui.makeButton(row, wave.label, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    selected = wave.key;
                    updateWaves(true);
                }
            });
            listBox.addView(row, ui.below(8));
        }
    }

    private String noteOf(Waves.Wave wave) {
        if (host.isTechnical()) {
            return wave.technical;
        }
        String note = RadioRules.nearnessShort(wave.rssi, ui.lang);
        if (Waves.isFlagged(wave)) {
            note = s(R.string.find_to_check) + " · " + note;
        }
        return note;
    }

    private LinearLayout signalRow(Waves.Wave wave, int back, int ink, int soft) {
        LinearLayout row = ui.line();
        row.setBackground(ui.pressable(ui.rounded(back, 18)));
        row.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        row.addView(waveBadge(wave, 44));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(wave.label, 16, ink, true), 1));
        TextView note = ui.label(noteOf(wave), 14, soft, false);
        if (host.isTechnical()) {
            note = ui.mono(noteOf(wave), 12, soft);
        }
        texts.addView(note);
        listNotes.put(wave.key, note);
        row.addView(texts, ui.rest(12));
        return row;
    }

    // ---------------------------------------------------------------- ricerca a piedi

    /** Torna alla scelta del segnale da cercare. */
    void chooseTarget() {
        target = "";
    }

    void setTarget(String signal, String name, Symbol symbol) {
        target = signal;
        targetName = name;
        targetSymbol = symbol;
        turning = false;
        targetConnected = false;
        targetFrequency = 0;
        spotAsked = 0;
        spotDone = 0;
        finder = new Finder();
        live.follow(signal);
        followConnection();
    }

    void renderFinder() {
        // Arrivando dalle onde l'ascolto non si interrompe: i dati nuovi ora servono qui
        chart = null;
        finderView = null;
        live.setPeriodic(!turning || !target.startsWith("wifi:"));
        if (target.isEmpty()) {
            TextView title = ui.label(s(R.string.find_choose_title), 27, Ui.NIGHT_TEXT, true);
            host.root().addView(title, ui.below(4));
            host.root().addView(ui.label(s(R.string.find_choose_text), 16,
                Ui.NIGHT_SOFT, false), ui.below(4));
            host.addListeningFixes();
            listBox = ui.column();
            host.root().addView(listBox, ui.below(8));
            updateChoices(true);
            return;
        }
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

    private void updateChoices(boolean full) {
        List<Waves.Wave> waves = allWaves();
        long now = SystemClock.elapsedRealtime();
        if (!full && now - listTime < REBUILD_MS) {
            return;
        }
        listTime = now;
        listBox.removeAllViews();
        listNotes.clear();
        if (waves.isEmpty()) {
            String text = s(R.string.wave_listening);
            if (heard) {
                text = s(R.string.find_nothing_heard);
            }
            listBox.addView(ui.label(text, 17, Ui.NIGHT_TEXT, false), ui.below(16));
        }
        boolean grouped = waves.size() > LONG_LIST;
        if (grouped) {
            waves = grouped(waves);
        }
        String group = "";
        for (final Waves.Wave wave : waves) {
            String name = groupOf(wave);
            if (grouped && !name.equals(group)) {
                group = name;
                listBox.addView(ui.label(name, 15, Ui.NIGHT_SOFT, true), ui.below(14));
            }
            LinearLayout row = signalRow(wave, Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, Ui.NIGHT_SOFT);
            ui.makeButton(row, wave.label, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setTarget(wave.key, wave.label, wave.symbol);
                    host.render();
                }
            });
            listBox.addView(row, ui.below(8));
        }
    }

    private String groupOf(Waves.Wave wave) {
        if (Waves.isFlagged(wave)) {
            return s(R.string.find_group_check);
        }
        if (wave.band == Waves.Band.BLUETOOTH) {
            return "Bluetooth";
        }
        return "Wi-Fi";
    }

    /** Prima i sospetti, poi le reti Wi-Fi, poi il Bluetooth: ogni gruppo dal più forte. */
    private List<Waves.Wave> grouped(List<Waves.Wave> waves) {
        List<Waves.Wave> ordered = new ArrayList<Waves.Wave>();
        String[] names = {s(R.string.find_group_check), "Wi-Fi", "Bluetooth"};
        for (String name : names) {
            for (Waves.Wave wave : waves) {
                if (groupOf(wave).equals(name)) {
                    ordered.add(wave);
                }
            }
        }
        return ordered;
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
        card.addView(ui.chipButton(0, s(R.string.find_change), Ui.NIGHT, Ui.MINT,
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chooseTarget();
                host.render();
            }
        }), ui.beside(8));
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
            if (!isAsking(now) && live.scans().nextAt(now) > now) {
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
        if (!asked && live.scans().nextAt(now) <= now && live.scanNow()) {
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
            if (isScanned() && live.scans().nextAt(now) > now) {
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
                next = Math.max(finder.holdSince() + SCAN_DELAY_MS, live.scans().nextAt(now));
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
            next = live.scans().nextAt(now);
        } else if (isScanned()) {
            next = live.nextPeriodicScan(now);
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
        live.setPeriodic(!steps.works(now));
        if (steps.wantsMeasure(now) && !isAsking(now) && live.scans().nextAt(now) <= now) {
            askSpot(now);
        }
    }

    private void askSpot(long now) {
        if (live.scanNow()) {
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
        if (live.scans().nextAt(now) <= now) {
            askSpot(now);
        }
        long wait = (live.scans().nextAt(now) - now + 999) / 1000;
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
            if (live.scans().isUnlimited()) {
                limit = R.string.find_tech_throttle_off;
            }
            text = text + "\n" + s(limit);
        }
        return text;
    }

    // ---------------------------------------------------------------- tracker

    void renderTrackers() {
        host.addTitle(s(R.string.menu_trackers), s(R.string.tracker_intro));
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
            if (finding.source != Verdict.Source.BLUETOOTH) {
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
            LinearLayout find = ui.chipButton(0, s(R.string.dev_find_it), Ui.BRAND_TINT, Ui.BRAND,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openFinder(finding.signal, finding.name, finding.symbol);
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
