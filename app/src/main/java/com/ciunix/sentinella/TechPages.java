package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.IOException;
import java.net.InetAddress;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Le informazioni tecniche di una cosa trovata, tutte e sempre al livello esperto, qualunque sia
 * la grafica scelta: chi apre questa pagina ha chiesto proprio i dati. Per un dispositivo della
 * rete anche il ping, le sue porte e il percorso fino a lui. Ogni domanda la fa partire la
 * persona, e uscendo dalla pagina si ferma.
 */
class TechPages implements Signals.Listener {

    /** Che cosa mostra la pagina. */
    enum Mode {
        FACTS,
        PING,
        PORTS,
        PATH
    }

    private static final int MAX_LOG = 120;
    /** Larghezza dei nomi accanto ai valori; sotto, se lo schermo è stretto. */
    private static final int NAME_DP = 118;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private final PingPanel ping;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Chiave della cosa: "wifi:BSSID", "ble:indirizzo" o la chiave del censimento. */
    private String key = "";
    private Mode mode = Mode.FACTS;
    private Verdict.Finding finding = null;
    /** Gli ultimi annunci sentiti di questa cosa: se tace, la pagina resta piena. */
    private RadioRules.BleDevice lastBle = null;
    private RadioRules.WifiNet lastNet = null;
    /** Dati della rete in cui è il telefono; si leggono una volta sola, null finché non ci sono. */
    private Facts connection = null;
    private boolean connectionAsked = false;
    /** Valori mostrati, per aggiornare solo quelli del segnale. Chiave: vedi rowKey. */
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
    /** Vero se l'ha fermato la persona: l'elenco a metà non è un guasto. */
    private boolean portsStopped = false;
    private int percent = 0;
    /** La barra delle porte e la sua riga, finché sono sullo schermo: null se non ci sono. */
    private ProgressBar portsBar = null;
    private TextView portsLine = null;
    private final List<String> log = new ArrayList<String>();
    private NetworkScanner.Device deeper = null;
    private boolean portsFailed = false;

    // «Analizza HTTP»: una porta alla volta
    private int httpPort = -1;
    private boolean httpRunning = false;
    private Facts httpFacts = null;
    private String httpProblem = "";

    // Percorso
    private boolean pathStarted = false;
    private boolean pathRunning = false;
    private Trace path = null;
    private final List<Trace.Hop> hops = new ArrayList<Trace.Hop>();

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
        this.ping = new PingPanel(host, ui);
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
            connection = null;
            connectionAsked = false;
            portsStarted = false;
            pathStarted = false;
            httpPort = -1;
            httpFacts = null;
        }
        if (wantedMode != mode) {
            leave();
            portsStarted = false;
            pathStarted = false;
        }
        mode = wantedMode;
        // Chi riapre il ping vuole sapere com'è adesso, non com'era
        ping.reset();
    }

    String title() {
        if (mode == Mode.PING) {
            return s(R.string.tech_ping);
        }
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

    /** Fine di ciò che era in corso: lettura chiusa, e nessuna domanda parte più. */
    void leave() {
        run = run + 1;
        if (reader != null) {
            reader.leave();
            reader = null;
            host.signals().pause(false);
            Attempts.stopped(key, Attempts.Kind.READ);
        }
        ping.leave();
        // Se la risposta si è persa uscendo, la prossima volta si richiede
        connectionAsked = connection != null;
        if (portsRunning) {
            portsRunning = false;
            portsStopped = true;
            Inspector.stopExamining();
        }
        if (pathRunning) {
            pathRunning = false;
            Inspector.stopTrace();
        }
        // La risposta che arriverà dopo non conta più: si potrà richiedere
        if (httpRunning) {
            httpRunning = false;
            httpPort = -1;
        }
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
        if (mode == Mode.PING) {
            ping.addTo(page, finding.device.ip);
        } else if (mode == Mode.PORTS) {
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
            all.groups.addAll(BleFacts.of(lastBle, ui.lang, SystemClock.elapsedRealtime())
                .groups);
        }
        if (lastNet != null) {
            all.groups.addAll(WifiFacts.of(lastNet, ui.lang).groups);
            if (lastNet.connected) {
                readConnection();
                if (connection != null) {
                    all.groups.addAll(connection.groups);
                }
            }
        }
        if (finding.device != null) {
            all.groups.addAll(LanFacts.of(finding.device, ui.lang).groups);
            addCensus(all);
        }
        // Detto dai dati qui sopra: in breve serve solo se adesso non si sente più nulla
        boolean measured = finding.device != null || lastBle != null || lastNet != null;
        Facts.Group heard = all.group(s(R.string.tech_group_heard));
        long at = devices.heardAt(key);
        if (DevicePages.isSignal(key) && host.signals().rssiOf(key) == Radar.UNHEARD && at > 0) {
            heard.add(s(R.string.tech_last_heard), Times.moment(at, System.currentTimeMillis(),
                ZoneId.systemDefault(), ui.lang));
        }
        Facts.Group check = all.group(s(R.string.tech_group_check));
        if (!measured) {
            check.add(s(R.string.tech_summary), finding.technical);
            for (String detail : finding.details) {
                check.add(s(R.string.tech_seen), detail);
            }
        }
        for (String clue : finding.clues) {
            if (measured) {
                all.group(s(R.string.tech_group_deduced)).add(s(R.string.tech_clue), clue);
            }
        }
        if (askedFacts != null) {
            all.groups.addAll(askedFacts.groups);
        }
        return all;
    }

    /** Fuori dal thread grafico: Android ci mette, e la pagina non deve aspettare. */
    private void readConnection() {
        if (connectionAsked) {
            return;
        }
        connectionAsked = true;
        final int mine = run;
        final Context app = host.getApplicationContext();
        final Lang lang = ui.lang;
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                final Facts found = Inspector.connectionFacts(app, lang);
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (mine == TechPages.this.run) {
                            connection = found;
                            host.render();
                        }
                    }
                });
            }
        }, "sentinella-connection");
        thread.start();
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
        for (Gateway.Opening opening : DevicePages.openingsTo(key, net)) {
            all.group(s(R.string.ports_title)).add(s(R.string.ports_detail),
                opening.describe(ui.lang));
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
                if (key.equals("wifi:" + net.bssid) || key.equals("twin:" + net.bssid)) {
                    lastNet = net;
                }
            }
        }
    }

    /** Gruppo, nome e quante righe prima hanno lo stesso nome: due servizi si chiamano uguale. */
    private static String rowKey(Facts.Group group, int index) {
        String name = group.rows.get(index).name;
        int before = 0;
        for (int other = 0; other < index; other++) {
            if (group.rows.get(other).name.equals(name)) {
                before = before + 1;
            }
        }
        return group.title + "\n" + name + "\n" + before;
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
            values.put(rowKey(group, index), value);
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

    private void copy() {
        StringBuilder text = new StringBuilder();
        text.append(finding.name).append('\n').append(finding.key).append("\n\n");
        text.append(facts().text());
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
            for (int index = 0; index < group.rows.size(); index++) {
                String value = group.rows.get(index).value;
                TextView view = values.get(rowKey(group, index));
                if (view != null && !value.contentEquals(view.getText())) {
                    view.setText(value);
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
        reader = new BleReader(host, host.signals().remote(key.substring("ble:".length())),
            ui.lang, new BleReader.Watcher() {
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
        Attempts.trying(key, Attempts.Kind.READ);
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
        if (outcome == BleReader.Outcome.READ) {
            Attempts.done(key, Attempts.Kind.READ);
        } else if (outcome == BleReader.Outcome.LOCKED) {
            Attempts.failed(key, Attempts.Kind.READ, Attempts.Why.LOCKED);
        } else if (outcome == BleReader.Outcome.UNHEARD) {
            Attempts.failed(key, Attempts.Kind.READ, Attempts.Why.NOT_HEARD);
        } else if (outcome == BleReader.Outcome.SILENT) {
            Attempts.failed(key, Attempts.Kind.READ, Attempts.Why.NO_ANSWER);
        } else {
            Attempts.failed(key, Attempts.Kind.READ, Attempts.Why.RADIO);
        }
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
        // Solo le porte sanno a che punto sono: onProgress cambia questi due, non la pagina
        portsBar = wheel;
        portsLine = label;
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
        portsStopped = false;
        percent = 0;
        log.clear();
        deeper = null;
        Inspector.examine(host, finding.device, all, new Inspector.Examiner() {
            @Override
            public void onProgress(int newPercent, String what) {
                if (mine == run) {
                    TechPages.this.onProgress(newPercent, what);
                }
            }

            @Override
            public void onExamined(NetworkScanner.Device result) {
                if (mine == run) {
                    TechPages.this.onExamined(result);
                }
            }
        });
    }

    /** A che punto è, e che cosa sta guardando. */
    void onProgress(int newPercent, String what) {
        percent = Math.max(0, Math.min(100, newPercent));
        String line = NetworkScanner.clean(what, 160);
        if (!line.isEmpty() && (log.isEmpty() || !log.get(log.size() - 1).equals(line))) {
            if (log.size() == MAX_LOG) {
                log.remove(0);
            }
            log.add(line);
            fillPorts();
            return;
        }
        // Solo il numero è cambiato, e cambia spesso: rifare la pagina a ogni passo
        // toglierebbe «Interrompi» da sotto il dito
        if (portsBar != null && portsLine != null && mode == Mode.PORTS && !log.isEmpty()) {
            portsBar.setProgress(percent, true);
            portsLine.setText(percent + "% · " + log.get(log.size() - 1));
            return;
        }
        fillPorts();
    }

    /** Fine dell'esame: null se non è stato possibile. */
    void onExamined(NetworkScanner.Device result) {
        portsRunning = false;
        deeper = result;
        portsFailed = result == null && !portsStopped;
        fillPorts();
    }

    /** La persona non vuole aspettare: ciò che si è visto fin qui arriva lo stesso. */
    private void stopPorts() {
        portsStopped = true;
        Inspector.stopExamining();
    }

    private void fillPorts() {
        portsBar = null;
        portsLine = null;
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
            moving.addView(ui.secondary(R.drawable.ic_pause, s(R.string.action_stop),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        stopPorts();
                    }
                }), ui.below(12));
        }
        if (deeper != null) {
            if (!portsRunning) {
                addServices(moving);
            }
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
            String why = s(R.string.tech_failed);
            if (Inspector.isRunning()) {
                why = s(R.string.tech_check_running);
            }
            moving.addView(ui.label(why, 15, Ui.TEXT, true), ui.below(10));
        }
        if (!portsRunning) {
            moving.addView(ui.secondary(R.drawable.ic_refresh, s(R.string.action_retry),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startPorts(false);
                    }
                }), ui.below(22));
            moving.addView(ui.secondary(R.drawable.ic_scan, s(R.string.tech_ports_all),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startPorts(true);
                    }
                }), ui.below(10));
            addNote(moving, s(R.string.tech_ports_all_note));
        }
    }

    // ---------------------------------------------------------------- servizi

    /**
     * Un pulsante per ciò che si può aprire su ogni porta trovata (`Services`). Lo schermo VNC
     * solo per un apparecchio della persona, come il Telecomando; il resto per tutti.
     */
    private void addServices(LinearLayout page) {
        boolean own = finding.trusted && finding.device != null && RemotePages.suits(finding);
        boolean first = true;
        for (Ports.Open open : deeper.getServices()) {
            List<Services.Action> actions = Services.of(open, own);
            if (actions.isEmpty()) {
                continue;
            }
            if (first) {
                page.addView(ui.label(s(R.string.svc_title), 16, Ui.SOFT, true), ui.below(22));
                addNote(page, s(R.string.svc_note));
                first = false;
            }
            LinearLayout box = ui.card();
            box.addView(ui.label(open.port + " · " + LanFacts.describe(open, ui.lang), 15,
                Ui.TEXT, true));
            for (Services.Action action : actions) {
                addService(box, action);
            }
            page.addView(box, ui.below(8));
            if (open.port == httpPort) {
                addHttp(page);
            }
        }
    }

    private void addService(LinearLayout box, final Services.Action action) {
        final String ip = finding.device.ip;
        if (action.kind == Services.Kind.WEB) {
            box.addView(ui.secondary(R.drawable.ic_external, s(R.string.svc_web),
                devices.adminListener(finding, Services.page(ip, action.port, action.secure))),
                ui.below(8));
        } else if (action.kind == Services.Kind.HTTP) {
            int text = R.string.svc_http;
            if (action.secure) {
                text = R.string.svc_https;
            }
            box.addView(ui.secondary(R.drawable.ic_search, s(text), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    startHttp(action.port, action.secure);
                }
            }), ui.below(8));
        } else if (action.kind == Services.Kind.VNC && action.locked) {
            box.addView(ui.label(s(R.string.svc_vnc_locked), 14, Ui.SOFT, false), ui.below(8));
        } else if (action.kind == Services.Kind.VNC) {
            box.addView(ui.secondary(R.drawable.ic_computer, s(R.string.svc_vnc),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        VncActivity.open(host, finding.key, finding.name, finding.device,
                            action.port);
                    }
                }), ui.below(8));
        } else if (action.kind == Services.Kind.RDP) {
            box.addView(ui.secondary(R.drawable.ic_external, s(R.string.svc_rdp),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        askRdp(action.port);
                    }
                }), ui.below(8));
        } else {
            box.addView(ui.secondary(R.drawable.ic_share, s(R.string.svc_copy),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        copyText(Services.address(ip, action.port));
                    }
                }), ui.below(8));
        }
    }

    /** Su un computer non segnato come suo la persona deve sapere che entra in casa d'altri. */
    private void askRdp(final int port) {
        if (finding.trusted) {
            openRdp(port);
            return;
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.svc_other_title))
            .setMessage(s(R.string.svc_other_text))
            .setPositiveButton(s(R.string.svc_other_yes), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    openRdp(port);
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    private void openRdp(int port) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse(Services.rdp(finding.device.ip, port))));
        } catch (RuntimeException none) {
            // Nessuna app lo apre: l'indirizzo serve lo stesso a quella che si installerà
            copyText(Services.address(finding.device.ip, port));
            host.toast(s(R.string.svc_rdp_none));
        }
    }

    private void copyText(String text) {
        ClipboardManager clipboard =
            (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(finding.name, text));
        if (Build.VERSION.SDK_INT < 33) {
            host.toast(s(R.string.tech_copied));
        }
    }

    /** Una richiesta sola, dal Wi-Fi, e solo se l'indirizzo è nella rete del telefono. */
    private void startHttp(final int port, final boolean secure) {
        if (httpRunning) {
            return;
        }
        final int mine = run;
        final String ip = finding.device.ip;
        httpPort = port;
        httpRunning = true;
        httpFacts = null;
        httpProblem = "";
        fillPorts();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Facts facts = null;
                String problem = s(R.string.svc_http_failed);
                try {
                    Link link = Inspector.wifiLink(host);
                    if (link == null) {
                        problem = s(R.string.svc_not_here);
                    } else {
                        InetAddress there = link.resolve(ip);
                        if (!link.isNear(there)) {
                            problem = s(R.string.svc_not_here);
                        } else {
                            facts = HttpCheck.run(link, there, port, secure, ui.lang);
                        }
                    }
                } catch (IOException error) {
                    facts = null;
                } catch (RuntimeException error) {
                    // Una risposta scritta per far danni non deve chiudere l'app
                    facts = null;
                }
                final Facts done = facts;
                final String why = problem;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (mine != TechPages.this.run) {
                            return;
                        }
                        httpRunning = false;
                        httpFacts = done;
                        httpProblem = why;
                        fillPorts();
                    }
                });
            }
        }, "sentinella-http").start();
    }

    private void addHttp(LinearLayout page) {
        if (httpRunning) {
            page.addView(working(s(R.string.svc_http_running), -1), ui.below(8));
            return;
        }
        if (httpFacts == null) {
            page.addView(ui.label(httpProblem, 15, Ui.TEXT, true), ui.below(8));
            return;
        }
        for (Facts.Group group : httpFacts.groups) {
            addGroup(page, group);
        }
    }

    // ---------------------------------------------------------------- percorso

    private void renderPath(LinearLayout page) {
        addNote(page, s(R.string.tech_path_note));
        moving = ui.column();
        moving.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(moving, ui.below(8));
        if (!pathStarted) {
            startPath();
        }
        fillPath();
    }

    private void startPath() {
        final int mine = run + 1;
        leave();
        pathStarted = true;
        pathRunning = true;
        path = null;
        hops.clear();
        Inspector.trace(host, finding.device.ip, new Inspector.Tracer() {
            @Override
            public void onHop(Trace.Hop hop) {
                if (mine == run) {
                    TechPages.this.onHop(hop);
                }
            }

            @Override
            public void onTraced(Trace trace) {
                if (mine == run) {
                    TechPages.this.onTraced(trace);
                }
            }
        });
    }

    /** Un passo in più. */
    void onHop(Trace.Hop hop) {
        if (hops.size() < Trace.MAX_HOPS) {
            hops.add(hop);
        }
        fillPath();
    }

    /** Fine del percorso: null se non è stato possibile. */
    void onTraced(Trace trace) {
        pathRunning = false;
        path = trace;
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
                Trace.Hop hop = hops.get(index);
                String text = hop.ttl + "  *";
                if (!hop.ip.isEmpty()) {
                    text = (hop.ttl + "  " + hop.ip + "  " + Ping.time(hop.ms, ui.lang)).trim();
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
            return;
        }
        moving.addView(ui.label(meaning(names), 16, Ui.TEXT, true), ui.below(12));
        moving.addView(ui.secondary(R.drawable.ic_refresh, s(R.string.action_retry),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    startPath();
                    fillPath();
                }
            }), ui.below(22));
    }

    /** In parole, che cosa vuol dire il percorso; se c'è un router in mezzo, quale. */
    private String meaning(Map<String, String> names) {
        if (path == null) {
            return s(R.string.tech_failed);
        }
        if (path.meaning != Trace.Meaning.ROUTER_BETWEEN || hops.size() < 2) {
            return path.explain(ui.lang);
        }
        Trace.Hop between = hops.get(hops.size() - 2);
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
}
