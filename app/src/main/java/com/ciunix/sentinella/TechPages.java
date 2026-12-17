package com.ciunix.sentinella;

import android.bluetooth.BluetoothDevice;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Le informazioni tecniche di una cosa trovata, tutte e sempre al livello esperto, qualunque sia
 * la grafica scelta: chi apre questa pagina ha chiesto proprio i dati. Per un dispositivo della
 * rete anche le sue porte e il percorso fino a lui. Ogni domanda la fa partire la persona, e
 * uscendo dalla pagina si ferma.
 */
class TechPages implements Signals.Listener {

    /** Che cosa mostra la pagina. */
    enum Mode {
        FACTS,
        PORTS,
        PATH
    }

    /** Un passo del percorso: ttl, chi ha risposto (vuoto se nessuno) e in quanto tempo. */
    static class Hop {
        int ttl = 0;
        String ip = "";
        /** Millisecondi, o -1 se nessuno ha risposto. */
        long ms = -1;
    }

    private static final int MAX_LOG = 120;
    /** Larghezza dei nomi accanto ai valori; sotto, se lo schermo è stretto. */
    private static final int NAME_DP = 118;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Chiave della cosa: "wifi:BSSID", "ble:indirizzo" o la chiave del censimento. */
    private String key = "";
    private Mode mode = Mode.FACTS;
    private Verdict.Finding finding = null;
    /** Gli ultimi annunci sentiti di questa cosa: se tace, la pagina resta piena. */
    private RadioRules.BleDevice lastBle = null;
    private RadioRules.WifiNet lastNet = null;
    /** Valori mostrati, per aggiornare solo quelli del segnale. Chiave: gruppo e nome. */
    private final Map<String, TextView> values = new HashMap<String, TextView>();
    /** Ogni uscita dalla pagina cambia giro: le risposte arrivate dopo non contano. */
    private int run = 0;

    // «Chiedi all'apparecchio»
    private BleReader reader = null;
    private BleReader.Outcome asked = null;
    private Facts askedFacts = null;
    private LinearLayout askBox = null;

    // Porte
    private boolean portsStarted = false;
    private boolean portsRunning = false;
    private boolean portsAll = false;
    private int percent = 0;
    private final List<String> log = new ArrayList<String>();
    private NetworkScanner.Device deeper = null;
    private boolean portsFailed = false;

    // Percorso
    private boolean pathStarted = false;
    private boolean pathRunning = false;
    private boolean pathAnswered = false;
    private final List<Hop> hops = new ArrayList<Hop>();

    /** Il contenitore che cambia da sé: porte, percorso o lettura. */
    private LinearLayout moving = null;

    /** Si accorge da sé quando la pagina cambia, o quando l'app va in secondo piano. */
    private class Watch extends LinearLayout {
        Watch() {
            super(host);
            setOrientation(VERTICAL);
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) {
                final Watch gone = this;
                // Un ridisegno toglie la pagina e la rimette subito: lo saprò fra un attimo
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gone.getWindowVisibility() != VISIBLE && !isShownIn(host.root())) {
                            leave();
                        }
                    }
                });
            }
        }
    }

    TechPages(MainActivity host, Ui ui, DevicePages devices) {
        this.host = host;
        this.ui = ui;
        this.devices = devices;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Vero se nella pagina c'è ancora una Watch visibile: un ridisegno, non un'uscita. */
    private static boolean isShownIn(LinearLayout root) {
        for (int index = 0; index < root.getChildCount(); index++) {
            View child = root.getChildAt(index);
            if (child instanceof Watch && child.getWindowVisibility() == View.VISIBLE) {
                return true;
            }
        }
        return false;
    }

    void setKey(String wanted, Mode wantedMode) {
        if (!wanted.equals(key)) {
            leave();
            key = wanted;
            lastBle = null;
            lastNet = null;
            asked = null;
            askedFacts = null;
            portsStarted = false;
            pathStarted = false;
        }
        if (wantedMode != mode) {
            leave();
            portsStarted = false;
            pathStarted = false;
        }
        mode = wantedMode;
    }

    String title() {
        if (mode == Mode.PORTS) {
            return s(R.string.tech_ports);
        }
        if (mode == Mode.PATH) {
            return s(R.string.tech_path);
        }
        return s(R.string.tech_title);
    }

    /** Vero se la pagina mostra un segnale che cambia: intanto si ascolta. */
    boolean followsSignal() {
        return mode == Mode.FACTS && DevicePages.isSignal(key);
    }

    /** Fine di ciò che era in corso: lettura chiusa, porte e percorso dimenticati. */
    void leave() {
        run = run + 1;
        if (reader != null) {
            reader.leave();
            reader = null;
            host.signals().pause(false);
        }
        portsRunning = false;
        pathRunning = false;
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        values.clear();
        finding = devices.findingFor(key);
        if (finding == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17, Ui.TEXT, false),
                ui.below(16));
            return;
        }
        Watch page = new Watch();
        host.root().addView(page, ui.below(4));
        addHeader(page);
        if (mode == Mode.PORTS) {
            renderPorts(page);
        } else if (mode == Mode.PATH) {
            renderPath(page);
        } else {
            renderFacts(page);
        }
    }

    /** Chi è: lo stesso disegno della scheda, e la sua chiave. */
    private void addHeader(LinearLayout page) {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(finding, 48));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(finding.name, 18, Ui.TEXT, true), 2));
        if (!finding.type.isEmpty() && !finding.name.startsWith(finding.type)) {
            texts.addView(ui.label(finding.type, 14, Ui.SOFT, false), ui.below(2));
        }
        TextView id = ui.mono(finding.key, 12, Ui.SOFT);
        id.setTextIsSelectable(true);
        texts.addView(id, ui.below(4));
        line.addView(texts, ui.rest(12));
        box.addView(line);
        page.addView(box, ui.below(0));
    }

    /** Una riga che dice che cosa fa il pulsante sopra. */
    private void addNote(LinearLayout page, String text) {
        page.addView(ui.label(text, 14, Ui.SOFT, false), ui.below(6));
    }

    // ---------------------------------------------------------------- scheda tecnica

    private void renderFacts(final LinearLayout page) {
        page.addView(ui.secondary(R.drawable.ic_save, s(R.string.tech_copy),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    copy();
                }
            }), ui.below(12));
        for (Facts.Group group : facts().groups) {
            addGroup(page, group);
        }
        addFindings(page);
        if (key.startsWith("ble:")) {
            page.addView(ui.secondary(R.drawable.ic_bluetooth, s(R.string.tech_ask),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        ask();
                    }
                }), ui.below(22));
            addNote(page, s(R.string.tech_ask_note));
            askBox = ui.column();
            askBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            page.addView(askBox, ui.below(4));
            fillAsk();
        }
    }

    /** Tutto ciò che si sa, dal segnale, dalla rete, dal censimento e dall'ultimo controllo. */
    private Facts facts() {
        Facts all = new Facts();
        hear();
        if (lastBle != null) {
            all.groups.addAll(BleFacts.of(lastBle, ui.lang).groups);
        }
        if (lastNet != null) {
            all.groups.addAll(WifiFacts.of(lastNet, ui.lang).groups);
            if (lastNet.connected) {
                Facts connection = connectionFacts();
                if (connection != null) {
                    all.groups.addAll(connection.groups);
                }
            }
        }
        if (finding.device != null) {
            all.groups.addAll(LanFacts.of(finding.device, ui.lang).groups);
            addCensus(all);
        }
        Facts.Group heard = all.group(s(R.string.tech_group_heard));
        long at = devices.heardAt(key);
        if (DevicePages.isSignal(key) && host.signals().rssiOf(key) == Radar.UNHEARD && at > 0) {
            heard.add(s(R.string.tech_last_heard), Times.moment(at, System.currentTimeMillis(),
                ZoneId.systemDefault(), ui.lang));
        }
        all.group(s(R.string.tech_group_check)).add(s(R.string.tech_summary), finding.technical);
        if (askedFacts != null) {
            all.groups.addAll(askedFacts.groups);
        }
        return all;
    }

    /** Prima e ultima volta in rete, quante volte è arrivato e se n'è andato. */
    private void addCensus(Facts all) {
        Census census = Inspector.census(host);
        Census.Net net = Inspector.shownNet(host);
        if (net == null) {
            return;
        }
        Census.Entry entry = census.entry(net, key);
        if (entry == null) {
            return;
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        all.group(s(R.string.tech_group_census))
            .add(s(R.string.tech_first_seen), Times.moment(entry.firstSeen, now, zone, ui.lang))
            .add(s(R.string.tech_last_seen), Times.moment(entry.lastSeen, now, zone, ui.lang))
            .add(s(R.string.tech_arrivals), String.valueOf(entry.arrivals))
            .add(s(R.string.tech_departures), String.valueOf(entry.departures));
    }

    /** Ricorda l'ultimo annuncio di questa cosa, se adesso si sente. */
    private void hear() {
        List<RadioRules.BleDevice> heardDevices = host.signals().devices();
        if (heardDevices != null) {
            for (RadioRules.BleDevice device : heardDevices) {
                if (key.equals("ble:" + device.address)) {
                    lastBle = device;
                }
            }
        }
        List<RadioRules.WifiNet> networks = host.signals().networks();
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (key.equals("wifi:" + net.bssid)) {
                    lastNet = net;
                }
            }
        }
    }

    /** Un gruppo: titolo, poi nomi e valori allineati; i valori lunghi vanno a capo. */
    private void addGroup(LinearLayout page, Facts.Group group) {
        if (group.rows.isEmpty()) {
            return;
        }
        page.addView(ui.label(group.title, 16, Ui.SOFT, true), ui.below(22));
        LinearLayout box = ui.card();
        for (int index = 0; index < group.rows.size(); index++) {
            Facts.Row row = group.rows.get(index);
            TextView name = ui.label(row.name, 13, Ui.SOFT, false);
            TextView value = ui.mono(row.value, 13, Ui.TEXT);
            value.setTextIsSelectable(true);
            values.put(group.title + "\n" + row.name, value);
            int gap = 10;
            if (index == 0) {
                gap = 0;
            }
            if (ui.isCramped()) {
                box.addView(name, ui.below(gap));
                box.addView(value, ui.below(2));
            } else {
                LinearLayout line = ui.line();
                line.setGravity(Gravity.TOP);
                line.addView(name, new LinearLayout.LayoutParams(ui.dp(NAME_DP),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
                line.addView(value, ui.rest(8));
                box.addView(line, ui.below(gap));
            }
        }
        page.addView(box, ui.below(8));
    }

    /** Ciò che il controllo ha visto, in frasi: per intero, senza la colonna dei nomi. */
    private void addFindings(LinearLayout page) {
        if (finding.details.isEmpty()) {
            return;
        }
        LinearLayout box = ui.card();
        for (int index = 0; index < finding.details.size(); index++) {
            TextView line = ui.label(finding.details.get(index), 14, Ui.TEXT, false);
            line.setTextIsSelectable(true);
            int gap = 8;
            if (index == 0) {
                gap = 0;
            }
            box.addView(line, ui.below(gap));
        }
        page.addView(box, ui.below(8));
    }

    private void copy() {
        StringBuilder text = new StringBuilder();
        text.append(finding.name).append('\n').append(finding.key).append("\n\n");
        text.append(facts().text());
        for (String line : finding.details) {
            text.append("- ").append(line).append('\n');
        }
        ClipboardManager clipboard =
            (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText(finding.name, text.toString());
        if (Build.VERSION.SDK_INT >= 33) {
            // Indirizzi e numeri di serie non devono comparire nell'anteprima degli appunti
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        // Da Android 13 lo dice il telefono stesso
        if (Build.VERSION.SDK_INT < 33) {
            host.toast(s(R.string.tech_copied));
        }
    }

    // ---------------------------------------------------------------- segnali

    @Override
    public void onSignals() {
        if (mode != Mode.FACTS || finding == null || values.isEmpty()) {
            return;
        }
        // Si aggiornano solo i valori cambiati: rifare la pagina toglierebbe la selezione
        for (Facts.Group group : facts().groups) {
            for (Facts.Row row : group.rows) {
                TextView view = values.get(group.title + "\n" + row.name);
                if (view != null && !row.value.contentEquals(view.getText())) {
                    view.setText(row.value);
                }
            }
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }

    // ---------------------------------------------------------------- chiedi all'apparecchio

    private void ask() {
        if (reader != null) {
            return;
        }
        if (Ringer.isBusy() || Pairing.isBusy() || BleReader.isBusy()) {
            host.toast(s(R.string.tech_ask_busy));
            return;
        }
        final int mine = run;
        reader = new BleReader(host, remote(key.substring("ble:".length())), ui.lang,
            new BleReader.Watcher() {
                @Override
                public void onRead(BleReader.Outcome outcome, Facts facts) {
                    if (mine == run) {
                        onAsked(outcome, facts);
                    }
                }
            });
        // La ricerca disturba il collegamento: l'ascolto riprende appena finito
        host.signals().pause(true);
        asked = null;
        fillAsk();
        reader.start();
    }

    /** Per il laboratorio e per BleReader: com'è andata la lettura. */
    void onAsked(BleReader.Outcome outcome, Facts facts) {
        if (reader != null) {
            reader = null;
            host.signals().pause(false);
        }
        asked = outcome;
        askedFacts = facts;
        host.render();
    }

    private void fillAsk() {
        if (askBox == null) {
            return;
        }
        askBox.removeAllViews();
        if (reader != null) {
            askBox.addView(working(s(R.string.tech_asking), -1), ui.below(8));
            return;
        }
        if (asked == null) {
            return;
        }
        int text = R.string.tech_ask_unavailable;
        if (asked == BleReader.Outcome.READ) {
            text = R.string.tech_ask_read;
        } else if (asked == BleReader.Outcome.LOCKED) {
            text = R.string.tech_ask_locked;
        } else if (asked == BleReader.Outcome.UNHEARD) {
            text = R.string.tech_ask_unheard;
        } else if (asked == BleReader.Outcome.SILENT) {
            text = R.string.tech_ask_silent;
        }
        askBox.addView(ui.label(s(text), 15, Ui.TEXT, true), ui.below(8));
    }

    /** Una rotella, o una barra se so a che punto sono, con una riga di testo. */
    private LinearLayout working(String text, int done) {
        LinearLayout line = ui.line();
        ProgressBar wheel;
        if (done < 0) {
            wheel = new ProgressBar(host);
            line.addView(wheel, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
            line.addView(ui.label(text, 15, Ui.TEXT, false), ui.rest(12));
            return line;
        }
        LinearLayout column = ui.column();
        wheel = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        wheel.setMax(100);
        wheel.setProgress(done);
        column.addView(wheel, ui.below(0));
        TextView label = ui.mono(done + "% · " + text, 13, Ui.SOFT);
        column.addView(label, ui.below(4));
        line.addView(column, ui.rest(0));
        return line;
    }

    // ---------------------------------------------------------------- porte

    private void renderPorts(LinearLayout page) {
        addNote(page, s(R.string.tech_ports_note));
        moving = ui.column();
        moving.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(moving, ui.below(8));
        if (!portsStarted) {
            startPorts(false);
        }
        fillPorts();
    }

    private void startPorts(boolean all) {
        final int mine = run + 1;
        leave();
        portsStarted = true;
        portsRunning = true;
        portsAll = all;
        portsFailed = false;
        percent = 0;
        log.clear();
        deeper = null;
        examine(finding.device, all, mine);
    }

    /** Per Inspector.examine e per il laboratorio: a che punto è, e che cosa ha trovato. */
    void onProgress(int newPercent, String what) {
        percent = Math.max(0, Math.min(100, newPercent));
        String line = NetworkScanner.clean(what, 160);
        if (!line.isEmpty() && (log.isEmpty() || !log.get(log.size() - 1).equals(line))) {
            if (log.size() == MAX_LOG) {
                log.remove(0);
            }
            log.add(line);
        }
        fillPorts();
    }

    /** Fine dell'esame: null se non è stato possibile. */
    void onExamined(NetworkScanner.Device result) {
        portsRunning = false;
        deeper = result;
        portsFailed = result == null;
        fillPorts();
    }

    private void fillPorts() {
        if (moving == null || mode != Mode.PORTS || finding == null) {
            return;
        }
        moving.removeAllViews();
        if (portsRunning) {
            String now = "";
            if (!log.isEmpty()) {
                now = log.get(log.size() - 1);
            }
            moving.addView(working(now, percent), ui.below(4));
        }
        if (deeper != null) {
            for (Facts.Group group : LanFacts.of(deeper, ui.lang).groups) {
                addGroup(moving, group);
            }
        } else if (!log.isEmpty()) {
            LinearLayout box = ui.card();
            TextView lines = ui.mono(String.join("\n", log), 13, Ui.TEXT);
            lines.setTextIsSelectable(true);
            box.addView(lines);
            moving.addView(box, ui.below(10));
        }
        if (portsFailed) {
            moving.addView(ui.label(s(R.string.tech_failed), 15, Ui.TEXT, true), ui.below(10));
        }
        if (!portsRunning && !portsAll) {
            moving.addView(ui.secondary(R.drawable.ic_scan, s(R.string.tech_ports_all),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startPorts(true);
                    }
                }), ui.below(22));
            addNote(moving, s(R.string.tech_ports_all_note));
        }
    }

    // ---------------------------------------------------------------- percorso

    private void renderPath(LinearLayout page) {
        addNote(page, s(R.string.tech_path_note));
        moving = ui.column();
        moving.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(moving, ui.below(8));
        if (!pathStarted) {
            final int mine = run + 1;
            leave();
            pathStarted = true;
            pathRunning = true;
            pathAnswered = false;
            hops.clear();
            trace(finding.device.ip, mine);
        }
        fillPath();
    }

    /** Per Inspector.trace e per il laboratorio: un passo in più. */
    void onHop(Hop hop) {
        if (hops.size() < 64) {
            hops.add(hop);
        }
        fillPath();
    }

    /** Fine: answered falso se non è stato possibile. */
    void onTraced(boolean answered) {
        pathRunning = false;
        pathAnswered = answered;
        fillPath();
    }

    private void fillPath() {
        if (moving == null || mode != Mode.PATH || finding == null) {
            return;
        }
        moving.removeAllViews();
        Map<String, String> names = namesByIp();
        if (!hops.isEmpty()) {
            LinearLayout box = ui.card();
            for (int index = 0; index < hops.size(); index++) {
                Hop hop = hops.get(index);
                String text = hop.ttl + "  *";
                if (!hop.ip.isEmpty()) {
                    text = hop.ttl + "  " + hop.ip + "  " + hop.ms + " ms";
                    String name = names.get(hop.ip);
                    if (name != null) {
                        text = text + "\n   " + name;
                    }
                }
                TextView line = ui.mono(text, 13, Ui.TEXT);
                line.setTextIsSelectable(true);
                int gap = 8;
                if (index == 0) {
                    gap = 0;
                }
                box.addView(line, ui.below(gap));
            }
            moving.addView(box, ui.below(4));
        }
        if (pathRunning) {
            moving.addView(working(s(R.string.tech_tracing), -1), ui.below(10));
        } else {
            moving.addView(ui.label(meaning(names), 16, Ui.TEXT, true), ui.below(12));
        }
    }

    /** In parole, che cosa vuol dire il percorso. */
    private String meaning(Map<String, String> names) {
        if (!pathAnswered || hops.isEmpty()
                || !hops.get(hops.size() - 1).ip.equals(finding.device.ip)) {
            return s(R.string.tech_path_unknown);
        }
        if (hops.size() == 1) {
            return s(R.string.tech_path_same);
        }
        Hop between = hops.get(hops.size() - 2);
        String who = between.ip;
        if (who.isEmpty()) {
            who = "?";
        } else if (names.containsKey(who)) {
            who = names.get(who) + " (" + who + ")";
        }
        return s(R.string.tech_path_router, who);
    }

    /** Il nome che il censimento dà a ogni indirizzo della rete. */
    private Map<String, String> namesByIp() {
        Map<String, String> names = new HashMap<String, String>();
        Census census = Inspector.census(host);
        Census.Net net = Inspector.shownNet(host);
        if (net == null) {
            return names;
        }
        for (Census.Entry entry : census.entries(net)) {
            names.put(entry.device.ip, Verdict.describe(entry.device, entry.key,
                census.knownFor(entry.key), ui.lang).name);
        }
        return names;
    }

    // ---------------------------------------------------------------- da unire

    /**
     * UNIRE con rete2: Inspector.examine(host, device, all, new Inspector.Examiner() {...})
     * che passa a onProgress e onExamined solo se mine == run.
     */
    private void examine(NetworkScanner.Device device, boolean all, final int mine) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (mine == run) {
                    onExamined(null);
                }
            }
        });
    }

    /**
     * UNIRE con rete2: Inspector.trace(host, ip, new Inspector.Tracer() {...}); ogni Trace.Hop
     * diventa un Hop, e onTraced(trace != null). Solo verso indirizzi della rete locale.
     */
    private void trace(String ip, final int mine) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (mine == run) {
                    onTraced(false);
                }
            }
        });
    }

    /** UNIRE con aria: Inspector.connectionFacts(host, ui.lang). */
    private Facts connectionFacts() {
        return null;
    }

    /** UNIRE con aria: host.signals().remote(address). */
    private BluetoothDevice remote(String address) {
        return null;
    }
}
