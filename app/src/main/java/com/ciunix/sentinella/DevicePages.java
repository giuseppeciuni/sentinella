package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneId;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pagine dei dispositivi di rete: elenco, chi va e chi viene, scheda con storico, e la pagina
 * in cui l'utente dice "lo conosco". L'elenco viene dal censimento: si vede anche prima di un
 * nuovo controllo e comprende chi adesso non è in rete.
 */
class DevicePages implements Signals.Listener {

    private static final long FRESH_MS = 20L * 60L * 1000L;
    private static final int HISTORY_DAYS = 7;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** Un dispositivo con la sua scheda e il suo stato. */
    private static class Item {
        Verdict.Finding finding;
        Census.Entry entry;
        Census.State state;
    }

    private final MainActivity host;
    private final Ui ui;
    private String detailKey = "";
    /** «Adesso non ci sono» e «Aperto verso Internet»: chiusi finché non si toccano. */
    private boolean awayOpen = false;
    private boolean portsOpen = false;
    private Symbol draftSymbol = Symbol.UNKNOWN;
    private final RingPanel ring;
    /** Ciò che il radar «In rete» mostra, descritto una volta per censimento. */
    private static final long RADAR_KEEP_MS = 30000L;
    private Census radarCensus = null;
    private long radarAt = 0;
    private final List<Verdict.Finding> radarItems = new ArrayList<Verdict.Finding>();
    private final List<NetworkScanner.Device> radarOthers =
        new ArrayList<NetworkScanner.Device>();
    /**
     * L'ultima cosa sentita dal vivo che ha avuto una scheda: se tace mentre la scheda è aperta,
     * o mentre un tracker suona collegato a me, resta qui, con l'ora in cui si è sentita.
     */
    private Verdict.Finding kept = null;
    private long keptAt = 0;
    /** Riga del segnale della scheda aperta, null se la cosa non ha un segnale suo. */
    private LinearLayout liveBox = null;
    private Verdict.Finding shown = null;
    private final Pairing pairing;

    DevicePages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        ring = new RingPanel(host, ui, false) {
            @Override
            void onBusy(boolean busy) {
                // Come in «Localizza»: dopo un elenco l'ascolto resta acceso ancora un po', e
                // cercare mentre ci si collega al tracker disturba l'unica radio del telefono
                host().signals().pause(busy);
            }
        };
        pairing = new Pairing(host, ui) {
            @Override
            void onBusy(boolean busy) {
                // Cercare mentre Android accoppia disturba l'unica radio; dopo l'ascolto riparte
                host().signals().pause(busy);
            }
        };
    }

    private MainActivity host() {
        return host;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Un giorno dentro una frase: in italiano va in minuscolo, in inglese resta com'è. */
    private String inSentence(String day) {
        if (ui.lang.isEnglish() && day.matches(".*[0-9]")) {
            return day;
        }
        return day.toLowerCase();
    }

    void setDetail(String key) {
        detailKey = key;
    }

    /** Vero se la scheda aperta segue un segnale: intanto l'ascolto resta acceso. */
    boolean followsSignal() {
        return isSignal(detailKey);
    }

    static boolean isSignal(String key) {
        return key.startsWith("ble:") || key.startsWith("wifi:");
    }

    /**
     * La cosa di una chiave, cercata in quest'ordine: il censimento, l'ultimo controllo, ciò che
     * si sente adesso, quella che si sentiva quando la scheda era aperta, e per ultimo un
     * apparecchio accoppiato con il telefono che adesso tace.
     */
    Verdict.Finding findingFor(String key) {
        Census census = Inspector.census(host);
        Census.Net net = Inspector.shownNet(host);
        Census.Entry entry = null;
        if (net != null) {
            entry = census.entry(net, key);
        }
        Verdict.Finding finding = null;
        if (entry != null) {
            finding = Verdict.describe(entry.device, entry.key, census.knownFor(entry.key),
                ui.lang);
        } else {
            finding = lastFinding(key);
        }
        if (finding == null) {
            finding = heardNow(key);
        }
        if (finding == null && kept != null && kept.key.equals(key)) {
            finding = kept;
        }
        if (finding == null && key.startsWith("ble:")) {
            finding = Bonds.describe(host, key, ui.lang);
            kept = finding;
        }
        if (finding != null && finding.source == Verdict.Source.BLUETOOTH) {
            // Ciò che si sente dal vivo non passa dal controllo, che è chi lo sa
            finding.trusted = Inspector.trustedKeys(host).contains(key);
        }
        if (finding != null && !finding.signal.isEmpty()
                && host.signals().rssiOf(finding.signal) != Radar.UNHEARD) {
            kept = finding;
            keptAt = System.currentTimeMillis();
        }
        return finding;
    }

    /** Quando si è sentita l'ultima volta la cosa di questa chiave, 0 se mai mentre ero qui. */
    long heardAt(String key) {
        if (kept != null && kept.key.equals(key)) {
            return keptAt;
        }
        return 0;
    }

    private Verdict.Finding heardNow(String key) {
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (key.equals("ble:" + device.address)) {
                    return Verdict.describe(device, ui.lang);
                }
            }
        }
        List<RadioRules.WifiNet> networks = host.signals().networks();
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (key.equals("wifi:" + net.bssid)) {
                    return Verdict.describe(net, ui.lang);
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- segnali

    @Override
    public void onSignals() {
        ring.hear(host.signals().devices());
        if (shown != null && liveBox != null) {
            if (host.signals().rssiOf(shown.signal) != Radar.UNHEARD) {
                keptAt = System.currentTimeMillis();
            }
            fillLive();
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }

    // ---------------------------------------------------------------- dati

    private List<Item> items(Census.Net net) {
        Census census = Inspector.census(host);
        List<Item> items = new ArrayList<Item>();
        for (Census.Entry entry : census.entries(net)) {
            Item item = new Item();
            item.entry = entry;
            item.finding = Verdict.describe(entry.device, entry.key, census.knownFor(entry.key),
                ui.lang);
            item.state = census.stateOf(net, entry);
            items.add(item);
        }
        Collections.sort(items, new Comparator<Item>() {
            @Override
            public int compare(Item first, Item second) {
                int byRank = Integer.compare(rank(first.finding), rank(second.finding));
                if (byRank != 0) {
                    return byRank;
                }
                return Long.compare(second.entry.lastSeen, first.entry.lastSeen);
            }
        });
        return items;
    }

    /** Ordine di interesse: sospetti, da verificare, ignoti, riconosciuti, già noti. */
    private static int rank(Verdict.Finding finding) {
        if (finding.isActive() && finding.level == Verdict.Level.ALERT) {
            return 0;
        }
        if (finding.isActive()) {
            return 1;
        }
        if (finding.trusted) {
            return 4;
        }
        if (!finding.identified) {
            return 2;
        }
        return 3;
    }

    int countOnline(Census.Net net) {
        int count = 0;
        Census census = Inspector.census(host);
        for (Census.Entry entry : census.entries(net)) {
            if (census.stateOf(net, entry) == Census.State.ONLINE) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Frasi senza genere: vanno bene per un telefono e per una telecamera. */
    private String statusText(Census.Net net, Census.Entry entry, Census.State state) {
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        if (state == Census.State.OFFLINE) {
            return s(R.string.dev_status_last_seen, Times.moment(entry.lastSeen, now, zone,
                ui.lang));
        }
        if (state == Census.State.QUIET) {
            return s(R.string.dev_status_quiet, Times.clock(entry.lastSeen, zone));
        }
        if (now - net.lastCheck > FRESH_MS) {
            return s(R.string.dev_status_was_there, Times.moment(net.lastCheck, now, zone,
                ui.lang));
        }
        return s(R.string.dev_status_online, Times.since(entry.presentSince(), now, zone, ui.lang));
    }

    // ---------------------------------------------------------------- radar

    /**
     * I dispositivi in rete per il radar. Il telefono non li sente: stanno sul bordo, a meno che
     * lo stesso apparecchio trasmetta anche un segnale suo.
     */
    List<Radar.Blip> blips() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        Census census = Inspector.census(host);
        long now = SystemClock.elapsedRealtime();
        // Si chiede a ogni segnale, cioè ogni secondo: descrivere di nuovo ogni dispositivo
        // costa, e cambia solo con il censimento
        if (census != radarCensus || now - radarAt > RADAR_KEEP_MS) {
            radarCensus = census;
            radarAt = now;
            radarItems.clear();
            radarOthers.clear();
            Census.Net net = Inspector.shownNet(host);
            if (net != null) {
                for (Item item : items(net)) {
                    radarOthers.add(item.entry.device);
                    if (item.state != Census.State.OFFLINE) {
                        radarItems.add(item.finding);
                    }
                }
            }
        }
        for (Verdict.Finding finding : radarItems) {
            blips.add(Radar.of(finding, rssiOf(finding, radarOthers)));
        }
        return blips;
    }

    private int rssiOf(Verdict.Finding finding, List<NetworkScanner.Device> others) {
        SameDevice.Match match = SameDevice.find(finding.device, others,
            host.signals().networks(), host.signals().devices());
        if (match == null) {
            return Radar.UNHEARD;
        }
        return host.signals().rssiOf(match.signal);
    }

    private View.OnClickListener detailListener(final String key) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openDetail(key);
            }
        };
    }

    // ---------------------------------------------------------------- elenco

    /** Chi è in rete, a gruppi: prima ciò che va guardato. */
    void renderOnline() {
        Census.Net net = Inspector.shownNet(host);
        addNetworkCard(net);
        if (net == null) {
            return;
        }
        addGroups(net);
        addExposures(net);
    }

    /** La rete in poche parole e l'unica azione della pagina: «Aggiorna». */
    private void addNetworkCard(Census.Net net) {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_wifi, Ui.BRAND, Ui.BRAND_TINT, 44, ""));
        LinearLayout texts = ui.column();
        if (net == null) {
            texts.addView(ui.label(s(R.string.dev_not_checked_yet), 16, Ui.TEXT, true));
        } else {
            texts.addView(ui.lines(ui.label(net.name, 17, Ui.TEXT, true), 2));
            texts.addView(ui.label(s(R.string.wifi_network_state, countOnline(net),
                Times.moment(net.lastCheck, System.currentTimeMillis(), ZoneId.systemDefault(),
                ui.lang)), 14, Ui.SOFT, false), ui.below(1));
        }
        line.addView(texts, ui.rest(12));
        box.addView(line);
        if (net != null && !net.recognisable) {
            box.addView(ui.label(s(R.string.dev_not_recognisable), 14, Ui.SOFT, false),
                ui.below(10));
        }
        if (Inspector.isRunning()) {
            host.addProgressBar(box, Ui.SOFT, 0);
            box.addView(ui.button(R.drawable.ic_close, s(R.string.action_stop), Ui.ALERT_TINT,
                Ui.ALERT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Inspector.cancel();
                    }
                }), ui.below(12));
        } else {
            String text = s(R.string.dev_refresh_quick);
            int mode = Inspector.MODE_QUICK;
            if (net == null) {
                text = s(R.string.dev_check_this_network);
                mode = Inspector.MODE_FULL;
            }
            final int chosen = mode;
            box.addView(ui.primary(R.drawable.ic_refresh, text, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.startCheck(chosen);
                }
            }), ui.below(12));
        }
        host.root().addView(box, ui.below(12));
    }

    /** Chi va e chi viene. */
    void renderMovements() {
        Census.Net net = Inspector.shownNet(host);
        if (net == null) {
            addNote(s(R.string.dev_not_checked_yet));
            return;
        }
        addMovements(net);
    }

    private void addNote(String text) {
        host.root().addView(ui.label(text, 15, Ui.SOFT, false), ui.below(14));
    }

    private void addGroups(Census.Net net) {
        List<Item> strangers = new ArrayList<Item>();
        List<Item> known = new ArrayList<Item>();
        List<Item> away = new ArrayList<Item>();
        Map<String, Item> online = new HashMap<String, Item>();
        for (Item item : items(net)) {
            if (item.state == Census.State.OFFLINE) {
                away.add(item);
            } else if (item.finding.isActive()) {
                online.put(item.finding.key, item);
            } else if (item.finding.trusted) {
                known.add(item);
            } else {
                strangers.add(item);
            }
        }
        // Da guardare: tutto ciò che la barra conta per il Wi-Fi, dispositivi, rischi e reti
        List<Verdict.Finding> watch = host.overview().watch(Section.WIFI);
        if (!watch.isEmpty()) {
            host.addHeading(s(R.string.dev_heading_count, s(R.string.dev_group_watch),
                watch.size()));
            for (Verdict.Finding finding : watch) {
                Item item = online.get(finding.key);
                if (item != null) {
                    addRow(item.finding, net, item.entry);
                } else {
                    addRow(finding, null, null);
                }
            }
        }
        addGroup(net, s(R.string.dev_group_strangers), strangers);
        addGroup(net, s(R.string.wifi_group_yours), known);
        addAway(net, away);
    }

    private void addGroup(Census.Net net, String title, List<Item> items) {
        if (items.isEmpty()) {
            return;
        }
        host.addHeading(s(R.string.dev_heading_count, title, items.size()));
        for (Item item : items) {
            addRow(item.finding, net, item.entry);
        }
    }

    /** Chi adesso non c'è: piegato, si apre con un tocco. */
    private void addAway(Census.Net net, List<Item> items) {
        if (items.isEmpty()) {
            return;
        }
        String title = s(R.string.dev_heading_count, s(R.string.wifi_group_away), items.size());
        host.root().addView(fold(title, awayOpen, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                awayOpen = !awayOpen;
                host.render();
            }
        }), ui.below(18));
        if (awayOpen) {
            for (Item item : items) {
                addRow(item.finding, net, item.entry);
            }
        }
    }

    /** Intestazione che apre e chiude ciò che sta sotto. */
    private LinearLayout fold(String title, boolean open, View.OnClickListener listener) {
        LinearLayout line = ui.line();
        line.setMinimumHeight(ui.dp(48));
        line.setBackground(ui.pressable(ui.rounded(Ui.PAGE, 14)));
        line.addView(ui.label(title, 16, Ui.SOFT, true), ui.rest(0));
        ImageView chevron = ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22);
        chevron.setRotation(90);
        if (open) {
            chevron.setRotation(270);
        }
        line.addView(chevron);
        String said = title + ", " + s(R.string.wifi_fold_open);
        if (open) {
            said = title + ", " + s(R.string.wifi_fold_close);
        }
        ui.makeButton(line, said, listener);
        return line;
    }

    /** Riga di un dispositivo o di un'altra voce; net ed entry null se non è nel censimento. */
    void addRow(final Verdict.Finding finding, Census.Net net, Census.Entry entry) {
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(finding.name, 17, Ui.TEXT, true), 2));
        if (!finding.name.startsWith(finding.type)) {
            texts.addView(ui.lines(ui.label(finding.type, 14, Ui.SOFT, false), 2));
        }
        String status = "";
        boolean fresh = false;
        if (entry != null) {
            Census.State state = Inspector.census(host).stateOf(net, entry);
            status = statusText(net, entry, state);
            texts.addView(ui.status(status, state == Census.State.ONLINE, 14), ui.below(2));
            fresh = isNew(finding, net, entry);
            if (fresh) {
                status = status + ", " + s(R.string.dev_new_said);
            }
        }
        if (host.isTechnical()) {
            String technical = finding.technical;
            if (entry != null) {
                technical = technical + "\n" + s(R.string.dev_arrivals_departures, entry.arrivals,
                    entry.departures);
            }
            texts.addView(ui.mono(technical, 12, Ui.SOFT), ui.below(4));
        }
        LinearLayout marks = rowMarks(finding, fresh);
        if (marks.getChildCount() > 0) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, WRAP);
            params.topMargin = ui.dp(6);
            texts.addView(marks, params);
        }
        View.OnClickListener locate = null;
        if (finding.device != null || !finding.signal.isEmpty()) {
            locate = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(finding);
                }
            };
        }
        View.OnClickListener open = null;
        if (!finding.key.isEmpty()) {
            open = detailListener(finding.key);
        }
        String said = finding.name + ", " + finding.type;
        if (!status.isEmpty()) {
            said = said + ", " + status;
        }
        host.root().addView(host.rows().row(ui.badge(finding, 48), texts, finding.name, said,
            open, locate), ui.below(10));
    }

    /** Sotto il nome: «Nuovo», e «Lo conosco» a un tocco; nella grafica tecnica l'ingranaggio. */
    private LinearLayout rowMarks(Verdict.Finding finding, boolean fresh) {
        LinearLayout marks = ui.line();
        if (fresh) {
            marks.addView(newMark());
        }
        if (finding.device == null) {
            return marks;
        }
        if (!finding.trusted) {
            LinearLayout chip = smallChip(0, s(R.string.dev_i_know_it), nameListener(finding));
            chip.setContentDescription(s(R.string.dev_i_know_name, finding.name));
            addMark(marks, chip);
        }
        if (host.isTechnical() && !finding.device.getAdminUrl().isEmpty()) {
            LinearLayout gear = smallChip(R.drawable.ic_gear, "",
                adminListener(finding, finding.device.getAdminUrl()));
            gear.setContentDescription(s(R.string.dev_admin_page_of, finding.name));
            addMark(marks, gear);
        }
        return marks;
    }

    private void addMark(LinearLayout marks, View mark) {
        int gap = 0;
        if (marks.getChildCount() > 0) {
            gap = 8;
        }
        marks.addView(mark, ui.beside(gap));
    }

    private LinearLayout smallChip(int drawable, String text, View.OnClickListener listener) {
        return ui.chipButton(drawable, text, Ui.BRAND_TINT, Ui.BRAND, listener);
    }

    // ---------------------------------------------------------------- chi va e chi viene

    private void addMovements(final Census.Net net) {
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        Census census = Inspector.census(host);
        List<Census.Event> events = census.events(net, Times.midnight(now, HISTORY_DAYS, zone));
        if (events.isEmpty()) {
            addNote(s(R.string.history_nobody, Times.moment(net.firstCheck, now, zone, ui.lang)));
        }
        String day = "";
        LinearLayout box = null;
        for (Census.Event event : events) {
            String eventDay = Times.day(event.time, now, zone, ui.lang);
            if (!eventDay.equals(day)) {
                day = eventDay;
                host.addHeading(day);
                box = ui.card();
                box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
                host.root().addView(box, ui.below(8));
            }
            addMovement(box, event, Verdict.describe(event.entry.device, event.entry.key,
                census.knownFor(event.entry.key), ui.lang), zone);
        }
        addGuardHint();
        host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.history_clear), Ui.ALERT_TINT,
            Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmClear(net);
                }
            }), ui.below(22));
    }

    /**
     * Ora, chi è, e se entra o esce: la freccia e il verbo hanno lo stesso colore. La usa anche
     * lo storico (HistoryPages), che mette queste righe fra i Bluetooth sentiti.
     */
    void addMovement(LinearLayout box, Census.Event event, Verdict.Finding finding,
                             ZoneId zone) {
        LinearLayout line = ui.line();
        line.setMinimumHeight(ui.dp(56));
        line.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        line.setBackground(ui.pressable(ui.rounded(Ui.CARD, 14)));
        line.addView(ui.mono(Times.clock(event.time, zone), 14, Ui.SOFT));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        size.leftMargin = ui.dp(10);
        line.addView(ui.badge(finding, 36), size);
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(finding.name, 16, Ui.TEXT, true), 1));
        // La stessa freccia, girata: a destra entra, a sinistra esce
        int ink = Ui.SOFT;
        String verb = s(R.string.history_leaves);
        if (event.arrival) {
            ink = Ui.ONLINE;
            verb = s(R.string.history_joins);
        }
        LinearLayout how = ui.line();
        ImageView arrow = ui.icon(R.drawable.ic_back, ink, 16);
        if (event.arrival) {
            arrow.setRotation(180);
        }
        how.addView(arrow);
        how.addView(ui.label(verb, 14, ink, event.arrival), ui.beside(4));
        texts.addView(how);
        line.addView(texts, ui.rest(10));
        ui.makeButton(line, Times.clock(event.time, zone) + ", " + finding.name + " " + verb,
            detailListener(finding.key));
        box.addView(line, ui.below(2));
    }

    private void confirmClear(final Census.Net net) {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.history_clear_title))
            .setMessage(s(R.string.history_clear_text, net.name))
            .setPositiveButton(s(R.string.action_clear), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Inspector.clearHistory(host, net);
                    host.render();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    /** Senza controllo continuo lo storico è fatto di pochi istanti: offro di accenderlo. */
    private void addGuardHint() {
        if (GuardService.isEnabled(host)) {
            return;
        }
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_guard, Ui.BRAND, Ui.BRAND_TINT, 46, ""));
        line.addView(ui.label(s(R.string.history_guard_hint), 16, Ui.TEXT, false), ui.rest(12));
        box.addView(line);
        box.addView(ui.secondary(R.drawable.ic_power, s(R.string.history_guard_activate),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.setGuard(true);
                }
            }), ui.below(12));
        host.root().addView(box, ui.below(14));
    }

    // ---------------------------------------------------------------- aperto verso Internet

    /** Ultimo esito, se è di questa rete e il router è stato interrogato; altrimenti null. */
    private static Inspector.Outcome answered(Census.Net net) {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null && outcome.input.gateway != null
                && outcome.networkKey.equals(net.name + "|" + net.gateway)) {
            return outcome;
        }
        return null;
    }

    /**
     * Le porte che il router dice aperte, e che cosa la sua risposta non dimostra: una riga con
     * l'esito, che si apre sul posto.
     */
    private void addExposures(Census.Net net) {
        Inspector.Outcome outcome = answered(net);
        if (outcome == null) {
            return;
        }
        Gateway.Report report = outcome.input.gateway;
        String title = s(R.string.ports_silent);
        String text = s(R.string.ports_silent_text);
        if (report.outcome == Gateway.Outcome.OPEN && Gateway.ports(report.openings, ui.lang)
                .isEmpty()) {
            // Voci dichiarate, ma tutte spente: dire che il router lascia passare sarebbe falso
            title = s(R.string.ports_all_off);
            text = s(R.string.ports_none_text);
        } else if (report.outcome == Gateway.Outcome.OPEN) {
            title = s(R.string.ports_open);
            text = s(R.string.ports_open_text) + " " + Gateway.caveat(report.reach, ui.lang);
        } else if (report.outcome == Gateway.Outcome.EMPTY) {
            title = s(R.string.ports_none);
            text = s(R.string.ports_none_text) + " " + s(R.string.ports_limits);
        } else if (report.outcome == Gateway.Outcome.PARTIAL) {
            title = s(R.string.ports_partial);
            text = s(R.string.ports_partial_text) + " " + s(R.string.ports_limits);
        } else if (report.outcome == Gateway.Outcome.REFUSED) {
            title = s(R.string.ports_refused);
            text = s(R.string.ports_refused_text);
        }
        host.addHeading(s(R.string.wifi_tools));
        LinearLayout box = ui.card();
        box.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout line = ui.line();
        line.setMinimumHeight(ui.dp(48));
        line.addView(ui.badge(R.drawable.ic_globe, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 44, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(s(R.string.ports_title), 17, Ui.TEXT, true));
        texts.addView(ui.label(title, 14, Ui.SOFT, false), ui.below(1));
        line.addView(texts, ui.rest(12));
        ImageView chevron = ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22);
        chevron.setRotation(90);
        String said = s(R.string.ports_title) + ", " + title + ", " + s(R.string.wifi_fold_open);
        if (portsOpen) {
            chevron.setRotation(270);
            said = s(R.string.ports_title) + ", " + title + ", " + s(R.string.wifi_fold_close);
        }
        line.addView(chevron, ui.beside(8));
        ui.makeButton(line, said, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                portsOpen = !portsOpen;
                host.render();
            }
        });
        line.setBackground(ui.pressable(ui.rounded(Ui.CARD, 14)));
        box.addView(line);
        host.root().addView(box, ui.below(8));
        if (!portsOpen) {
            return;
        }
        addSoft(box, text);
        for (Verdict.Exposure exposure : outcome.verdict.exposures) {
            box.addView(exposureRow(exposure), ui.below(10));
        }
        if (report.outcome == Gateway.Outcome.OPEN) {
            if (report.partial) {
                addSoft(box, s(R.string.ports_partial_text));
            }
            addSoft(box, s(R.string.ports_limits));
        }
        if (report.firewall == Gateway.Firewall.OFF) {
            addSoft(box, s(R.string.ports_ipv6_off));
        }
        addSoft(box, s(R.string.ports_asked, Times.moment(report.time, System.currentTimeMillis(),
            ZoneId.systemDefault(), ui.lang)));
    }

    private void addSoft(LinearLayout box, String text) {
        box.addView(ui.label(text.trim(), 15, Ui.SOFT, false), ui.below(10));
    }

    /** Un apparecchio raggiungibile; si tocca per sapere che cosa fare, se c'è una scheda. */
    private View exposureRow(Verdict.Exposure exposure) {
        Verdict.Finding shown = exposure.owner;
        if (exposure.risk != null) {
            shown = exposure.risk;
        }
        String reach = s(R.string.ports_off);
        String ports = Gateway.ports(exposure.openings, ui.lang);
        if (!ports.isEmpty()) {
            reach = s(R.string.ports_reach, ports);
        }
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(exposure.owner.name, 16, Ui.TEXT, true), 3));
        if (host.isTechnical()) {
            texts.addView(ui.mono(exposure.address, 12, Ui.SOFT), ui.below(4));
            for (Gateway.Opening opening : exposure.openings) {
                texts.addView(ui.mono(opening.describe(ui.lang), 12, Ui.SOFT), ui.below(4));
            }
        } else {
            texts.addView(ui.label(reach, 15, Ui.SOFT, false));
        }
        LinearLayout box = ui.actionRow(ui.badge(shown, 44), texts, null, Ui.PAGE);
        if (!shown.key.isEmpty()) {
            ui.makeButton(box, exposure.owner.name + ", " + reach, detailListener(shown.key));
        }
        return box;
    }

    /** Nella scheda di un dispositivo: una frase. Le voci del router, nelle informazioni. */
    private void addExposure(Verdict.Finding finding, Census.Net net) {
        String ports = Gateway.ports(openingsTo(finding.key, net), ui.lang);
        if (!ports.isEmpty()) {
            addNote((s(R.string.ports_device, ports) + " "
                + Gateway.caveat(answered(net).input.gateway.reach, ui.lang)).trim());
        }
    }

    /** Le porte che il router, all'ultimo controllo, dichiarava aperte verso un dispositivo. */
    static List<Gateway.Opening> openingsTo(String key, Census.Net net) {
        List<Gateway.Opening> openings = new ArrayList<Gateway.Opening>();
        Inspector.Outcome outcome = answered(net);
        if (outcome != null) {
            for (Verdict.Exposure exposure : outcome.verdict.exposures) {
                if (exposure.owner.key.equals(key)) {
                    openings.addAll(exposure.openings);
                }
            }
        }
        return openings;
    }

    // ---------------------------------------------------------------- scheda

    /**
     * La scheda di una cosa trovata, dispositivo, rete o tracker: chi è e il suo stato in alto,
     * piccoli, perché le azioni si vedano senza scorrere; storia e dettagli sotto.
     */
    void renderDetail() {
        Census census = Inspector.census(host);
        Census.Net net = Inspector.shownNet(host);
        Census.Entry entry = null;
        if (net != null) {
            entry = census.entry(net, detailKey);
        }
        liveBox = null;
        // Collegato a me un tracker tace, e un controllo finito ora non l'ha sentito: resta kept
        Verdict.Finding finding = findingFor(detailKey);
        shown = finding;
        if (finding == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17,
                Ui.TEXT, false), ui.below(16));
            return;
        }
        addPortrait(finding, net, entry);
        addLive(finding);
        addLocate(finding);
        if (isTracker(finding)) {
            // Il suono è il modo più rapido per trovarlo: subito sotto «Localizza», se c'è
            ring.addTo(finding.key);
        }
        addWhatToDo(finding);
        if (finding.device != null) {
            addDeviceActions(finding);
        } else {
            addSignalActions(finding);
        }
        addComeback(finding);
        addAbout(finding);
        if (entry != null) {
            addExposure(finding, net);
            addNetworkActions(finding, net, entry);
        }
        addTechnical(finding);
        // I dettagli di ciò che ha visto il controllo stanno in «Informazioni tecniche»
        if (entry != null) {
            addHistory(net, entry);
        }
    }

    /** Quanto è vicino adesso, aggiornato a ogni elenco; se tace, da quando. */
    private void addLive(Verdict.Finding finding) {
        if (finding.signal.isEmpty() || !isSignal(finding.signal)) {
            return;
        }
        liveBox = ui.column();
        liveBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(liveBox, ui.below(10));
        fillLive();
    }

    private void fillLive() {
        liveBox.removeAllViews();
        int rssi = host.signals().rssiOf(shown.signal);
        String text;
        boolean heard = rssi != Radar.UNHEARD;
        if (heard) {
            text = RadioRules.nearness(rssi, ui.lang);
            if (host.isTechnical()) {
                text = text + " · " + rssi + " dBm";
            }
        } else if (heardAt(shown.key) > 0) {
            text = s(R.string.card_heard_last, Times.clock(heardAt(shown.key),
                ZoneId.systemDefault()));
        } else {
            text = s(R.string.card_not_heard);
        }
        liveBox.addView(ui.status(text, heard, 15));
    }

    /**
     * Le azioni per chi vuole i dati, insieme e in righe compatte, sotto ciò che serve prima a
     * una persona spaventata.
     */
    private void addTechnical(final Verdict.Finding finding) {
        host.addHeading(s(R.string.card_technical));
        addAction(R.drawable.ic_technical, s(R.string.tech_title), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openTech(finding.key, TechPages.Mode.FACTS);
            }
        });
        if (finding.device == null) {
            return;
        }
        addAction(R.drawable.ic_waves, s(R.string.tech_ping), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openTech(finding.key, TechPages.Mode.PING);
            }
        });
        addAction(R.drawable.ic_plug, s(R.string.tech_ports), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openTech(finding.key, TechPages.Mode.PORTS);
            }
        });
        addAction(R.drawable.ic_router, s(R.string.tech_path), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openTech(finding.key, TechPages.Mode.PATH);
            }
        });
    }

    private static Verdict.Finding lastFinding(String key) {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null) {
            for (Verdict.Finding finding : outcome.verdict.findings) {
                if (finding.key.equals(key)) {
                    return finding;
                }
            }
        }
        return null;
    }

    /** Chi è, in una riga: disegno, nome, tipo, giudizio e stato. */
    private void addPortrait(Verdict.Finding finding, Census.Net net, Census.Entry entry) {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.badge(finding, 64));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(finding.name, 22, Ui.TEXT, true));
        String type = finding.type;
        if (finding.name.startsWith(type)) {
            type = "";
        }
        if (finding.device != null && !finding.device.vendor.isEmpty()
                && !finding.name.contains(finding.device.vendor)) {
            if (type.isEmpty()) {
                type = s(R.string.dev_network_card, finding.device.vendor);
            } else {
                type = type + " · " + finding.device.vendor;
            }
        }
        if (!type.isEmpty()) {
            texts.addView(ui.label(type, 15, Ui.SOFT, false), ui.below(2));
        }
        LinearLayout marks = ui.line();
        marks.addView(ui.chip(chipText(finding), Ui.inkOf(finding)));
        if (entry != null && isNew(finding, net, entry)) {
            TextView mark = newMark();
            mark.setContentDescription(s(R.string.dev_new) + ", " + s(R.string.dev_new_said));
            marks.addView(mark, ui.beside(8));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, WRAP);
        params.topMargin = ui.dp(8);
        texts.addView(marks, params);
        if (entry != null) {
            Census.State state = Inspector.census(host).stateOf(net, entry);
            texts.addView(ui.status(statusText(net, entry, state), state == Census.State.ONLINE,
                14), ui.below(8));
        }
        line.addView(texts, ui.rest(14));
        box.addView(line);
        host.root().addView(box, ui.below(4));
    }

    /** Comparso nelle ultime 24 ore e non ancora riconosciuto dall'utente. */
    private boolean isNew(Verdict.Finding finding, Census.Net net, Census.Entry entry) {
        return !finding.trusted
            && Inspector.census(host).isNew(net, entry, System.currentTimeMillis());
    }

    private TextView newMark() {
        TextView mark = ui.chip(s(R.string.dev_new), Ui.BRAND);
        mark.setTextSize(13);
        mark.setPadding(ui.dp(10), ui.dp(2), ui.dp(10), ui.dp(2));
        return mark;
    }

    private String chipText(Verdict.Finding finding) {
        if (finding.trusted) {
            if (finding.device != null) {
                return s(R.string.dev_chip_known);
            }
            return s(R.string.dev_chip_mine);
        }
        if (finding.level == Verdict.Level.ALERT) {
            return s(R.string.dev_chip_suspicious);
        }
        if (finding.level == Verdict.Level.WARN) {
            return s(R.string.dev_chip_to_check);
        }
        if (!finding.identified) {
            return s(R.string.dev_chip_unidentified);
        }
        return s(R.string.dev_chip_recognised);
    }

    /**
     * Prima azione: «Localizza». Un dispositivo di rete si cerca sempre, per esclusione se non
     * ha un segnale suo; il resto solo se ha un segnale da seguire.
     */
    private void addLocate(final Verdict.Finding finding) {
        if (finding.device == null && finding.signal.isEmpty()) {
            return;
        }
        host.root().addView(ui.primary(R.drawable.ic_locate, s(R.string.locate_action),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(finding);
                }
            }), ui.below(12));
    }

    /** Per ciò che è sospetto: che cosa fare, nella guida; davanti a una telecamera, una riga. */
    private void addWhatToDo(final Verdict.Finding finding) {
        if (finding.trusted || finding.steps.isEmpty()) {
            return;
        }
        if (finding.isActive() && isCamera(finding)) {
            LinearLayout line = ui.line();
            line.setBackground(ui.rounded(Ui.ALERT_TINT, 18));
            line.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            line.addView(ui.icon(R.drawable.ic_alert, Ui.ALERT, 24));
            line.addView(ui.label(s(R.string.wifi_card_dont_touch), 16, Ui.ALERT, true),
                ui.rest(12));
            host.root().addView(line, ui.below(12));
        }
        int ink = Ui.inkOf(finding);
        if (!finding.isActive()) {
            ink = Ui.BRAND;
        }
        host.root().addView(ui.button(R.drawable.ic_checklist, s(R.string.dev_what_to_do),
            Ui.tintOf(ink), ink, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openSteps(finding);
                }
            }), ui.below(10));
    }

    /** Un tracker sentito con il Bluetooth: l'unico a cui si può chiedere un suono. */
    private static boolean isTracker(Verdict.Finding finding) {
        return finding.device == null && finding.source == Verdict.Source.BLUETOOTH
            && finding.tracker;
    }

    static boolean isCamera(Verdict.Finding finding) {
        return finding.symbol.isCamera() || finding.symbol == Symbol.WIFI_CAMERA;
    }

    /** Azione secondaria, in una riga compatta. */
    private void addAction(int drawable, String text, View.OnClickListener listener) {
        View chevron = null;
        if (!ui.isCramped()) {
            chevron = ui.icon(R.drawable.ic_chevron, Ui.SOFT, 20);
        }
        LinearLayout row = ui.actionRow(ui.badge(drawable, Ui.BRAND, Ui.BRAND_TINT, 40, ""),
            ui.label(text, 16, Ui.TEXT, true), chevron, Ui.CARD);
        row.setMinimumHeight(ui.dp(56));
        ui.makeButton(row, text, listener);
        host.root().addView(row, ui.below(8));
    }

    /** Una riga che dice qualcosa di questa cosa, senza azione. */
    private void addFact(int drawable, String text) {
        LinearLayout line = ui.line();
        line.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        line.setBackground(ui.rounded(Ui.CARD, 18));
        line.addView(ui.badge(drawable, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 40, ""));
        line.addView(ui.label(text, 15, Ui.SOFT, false), ui.rest(12));
        host.root().addView(line, ui.below(8));
    }

    private void addDeviceActions(final Verdict.Finding finding) {
        // Il flusso video solo per una telecamera che l'utente ha dichiarato propria:
        // l'indirizzo e le credenziali li mette lui, Sentinella non prova mai password
        if (isOwnCamera(finding)) {
            addAction(R.drawable.ic_camera, s(R.string.dev_show_video),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        CameraActivity.open(host, finding.key, finding.name, finding.device);
                    }
                });
        }
        int icon = R.drawable.ic_pen_label;
        String text = s(R.string.dev_i_know_it);
        if (finding.trusted) {
            icon = R.drawable.ic_edit;
            text = s(R.string.dev_change_name);
        }
        addAction(icon, text, nameListener(finding));
        if (RemotePages.suits(finding)) {
            addAction(R.drawable.ic_remote, s(R.string.rem_title), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.askRemote(finding);
                }
            });
        }
        addWake(finding);
        List<NetworkScanner.WebPage> pages = finding.device.getPages();
        if (!pages.isEmpty()) {
            addAction(R.drawable.ic_gear, s(R.string.dev_admin_page),
                adminListener(finding, pages.get(0).url));
        } else if (finding.isActive()) {
            addFact(R.drawable.ic_gear, s(R.string.dev_no_admin_page));
        }
        if (host.isTechnical()) {
            for (int index = 1; index < pages.size(); index++) {
                addAction(R.drawable.ic_external, pages.get(index).url,
                    adminListener(finding, pages.get(index).url));
            }
        }
        if (finding.isActive() && isCamera(finding)) {
            addAction(R.drawable.ic_lens, s(R.string.dev_find_lens), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLens(false);
                }
            });
        }
    }

    /**
     * Il suo posto nella rete: sospendere Internet e bloccare si fanno dal router, e li fa chi ne
     * ha la password; togliere dall'elenco riguarda solo l'app. Il router stesso non si blocca da
     * sé, e finché c'è resta in elenco.
     */
    private void addNetworkActions(final Verdict.Finding finding, final Census.Net net,
                                   final Census.Entry entry) {
        if (net == null || entry == null) {
            return;
        }
        final boolean online =
            Inspector.census(host).stateOf(net, entry) == Census.State.ONLINE;
        if (finding.device.gateway && online) {
            return;
        }
        host.addHeading(s(R.string.card_network));
        if (!finding.device.gateway) {
            addAction(R.drawable.ic_globe, s(R.string.net_pause), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openBlock(finding.key, RouterSteps.Aim.PAUSE);
                }
            });
            addAction(R.drawable.ic_block, s(R.string.dev_block), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openBlock(finding.key, RouterSteps.Aim.BLOCK);
                }
            });
        }
        addAction(R.drawable.ic_trash, s(R.string.net_remove), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (online) {
                    explainOnline(finding);
                } else {
                    confirmRemove(finding, net);
                }
            }
        });
    }

    /**
     * Toglierlo dall'elenco mentre è in rete non servirebbe: al prossimo controllo è di nuovo
     * qui. E un sospetto ancora collegato non deve sparire per un tocco.
     */
    private void explainOnline(final Verdict.Finding finding) {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.net_online_title))
            .setMessage(s(R.string.net_online_text))
            .setPositiveButton(s(R.string.dev_block), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    host.openBlock(finding.key, RouterSteps.Aim.BLOCK);
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    private void confirmRemove(final Verdict.Finding finding, final Census.Net net) {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.net_remove_title, finding.name))
            .setMessage(s(R.string.net_remove_text))
            .setPositiveButton(s(R.string.net_remove_do), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Inspector.remove(host, net, finding.key);
                    host.onBackPressed();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    /** Il router di una rete, come l'ha visto l'ultimo controllo; null se non si sa. */
    static NetworkScanner.Device routerOf(Census census, Census.Net net) {
        for (Census.Entry entry : census.entries(net)) {
            if (entry.device.gateway) {
                return entry.device;
            }
        }
        return null;
    }

    /**
     * «Accendi (Wake-on-LAN)»: solo per ciò che la persona ha segnato «Lo conosco» e che il
     * Telecomando accetta. Che il telefono sia nella sua rete lo guardo al tocco: la scheda può
     * restare aperta mentre il Wi-Fi cambia. Un tocco, un pacchetto.
     */
    private void addWake(final Verdict.Finding finding) {
        if (!finding.trusted || !RemotePages.suits(finding)) {
            return;
        }
        final String mac = finding.device.mac;
        if (!Wake.usable(mac)) {
            if (RadioRules.isRandomMac(mac)) {
                addFact(R.drawable.ic_power, s(R.string.dev_wake_random));
            }
            return;
        }
        final String name = finding.name;
        final String key = finding.key;
        addAction(R.drawable.ic_power, s(R.string.dev_wake), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                wake(key, name, mac);
            }
        });
    }

    private void wake(String key, final String name, final String mac) {
        // Solo nella rete in cui il censimento l'ha visto: altrove andrebbe ad altri
        Census.Net net = null;
        if (Inspector.currentNetworkKey(host) != null) {
            net = Inspector.shownNet(host);
        }
        final Link link = Inspector.wifiLink(host);
        if (link == null || net == null || Inspector.census(host).entry(net, key) == null) {
            host.toast(s(R.string.dev_wake_failed));
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                String said = s(R.string.dev_wake_sent, name);
                try {
                    Wake.send(link, link.everyone(), mac);
                } catch (IOException error) {
                    said = s(R.string.dev_wake_failed);
                } catch (RuntimeException error) {
                    // Wi-Fi caduto o permesso tolto proprio adesso
                    said = s(R.string.dev_wake_failed);
                }
                final String text = said;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        host.toast(text);
                    }
                });
            }
        }, "wake").start();
    }

    /**
     * Se un accoppiato è collegato al telefono adesso, e la strada per collegarlo o scollegarlo:
     * le impostazioni di Android, perché alle app quel comando non è concesso.
     */
    private void addLinked(final Verdict.Finding finding) {
        if (Bonds.get(host, finding.key) == null) {
            return;
        }
        final String key = finding.key;
        Linked.refresh(host, new Runnable() {
            @Override
            public void run() {
                if (MainActivity.PAGE_DETAIL.equals(host.currentPage()) && key.equals(detailKey)) {
                    host.render();
                }
            }
        });
        Boolean connected = Linked.isConnected(key);
        if (connected != null) {
            int text = R.string.dev_linked_no;
            if (connected.booleanValue()) {
                text = R.string.dev_linked_yes;
            }
            addFact(R.drawable.ic_bluetooth, s(text));
        }
        addAction(R.drawable.ic_gear, s(R.string.dev_linked_settings), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                try {
                    host.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (RuntimeException error) {
                    // Un telefono senza quella pagina: lo dico invece di chiudermi
                    host.toast(s(R.string.dev_linked_no_settings));
                }
            }
        });
    }

    /**
     * «Avvisami se ricompare»: per ciò che la persona non ha segnato come suo. Le voci sui
     * rischi e le reti del controllo non sono cose che vanno e vengono.
     */
    private void addComeback(final Verdict.Finding finding) {
        final String key = finding.key;
        if (finding.trusted || key.isEmpty() || key.startsWith("risk:") || key.startsWith("net:")) {
            return;
        }
        final boolean on = Inspector.comeback(host).isWatched(key);
        String text = s(R.string.dev_back_on);
        if (on) {
            text = s(R.string.dev_back_off);
        }
        final boolean here = isHereNow(finding);
        addAction(R.drawable.ic_eye, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Inspector.watchComeback(host, key, !on, here);
                host.render();
            }
        });
        if (on) {
            addNote(s(R.string.dev_back_note));
        }
    }

    /**
     * Se adesso c'è: si sente dal vivo, o l'ultimo controllo, recente, l'ha visto in rete. Chi
     * non c'è quando viene scelto, alla prima volta che torna è già «ricomparso».
     */
    private boolean isHereNow(Verdict.Finding finding) {
        if (!finding.signal.isEmpty() && host.signals().rssiOf(finding.signal) != Radar.UNHEARD) {
            return true;
        }
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null || outcome.input == null
                || System.currentTimeMillis() - outcome.time > Comeback.AWAY_MS) {
            return false;
        }
        if (outcome.input.scan != null) {
            for (NetworkScanner.Device device : outcome.input.scan.devices) {
                if (finding.key.equals(device.key)) {
                    return true;
                }
            }
        }
        if (outcome.input.bluetooth != null) {
            for (RadioRules.BleDevice device : outcome.input.bluetooth) {
                if (finding.key.equals("ble:" + device.address)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * «Avvisami se resta indietro»: solo per un Bluetooth accoppiato e segnato «È mio», perché
     * solo ciò che si collega al telefono fa sapere quando si scollega.
     */
    private void addLeftBehind(final Verdict.Finding finding) {
        if (finding.source != Verdict.Source.BLUETOOTH || finding.tracker || !finding.trusted
                || Bonds.get(host, finding.key) == null) {
            return;
        }
        final boolean on = LeftBehind.watched(host).contains(finding.key);
        String text = s(R.string.dev_left_on);
        if (on) {
            text = s(R.string.dev_left_off);
        }
        addAction(R.drawable.ic_alert, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                LeftBehind.setWatched(host, finding.key, !on);
                host.render();
            }
        });
        if (on) {
            addNote(s(R.string.dev_left_note));
        }
    }

    /**
     * «Avvisami se mi allontano»: per un Bluetooth «È mio» che non è accoppiato, come un Tile. Chi
     * è accoppiato ha già «resta indietro», che non costa nulla.
     */
    private void addAway(final Verdict.Finding finding) {
        if (finding.source != Verdict.Source.BLUETOOTH || !finding.trusted
                || !finding.key.startsWith("ble:") || Bonds.get(host, finding.key) != null) {
            return;
        }
        final boolean on = Tethers.isWatched(host, finding.key);
        String text = s(R.string.dev_away_on);
        if (on) {
            text = s(R.string.dev_away_off);
        }
        addAction(R.drawable.ic_alert, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Tethers.setWatched(host, finding.key, finding.name, !on);
                host.render();
            }
        });
        if (!on) {
            return;
        }
        String way = s(R.string.dev_away_batch);
        if (Tethers.chipTellsLoss(host)) {
            way = s(R.string.dev_away_chip);
        }
        addNote(way + " " + s(R.string.dev_away_wakes, Tethers.wakesToday(host)));
        if (!Inspector.hasBackgroundPermission(host)) {
            addNote(s(R.string.dev_away_background));
            addAction(R.drawable.ic_locate, s(R.string.dev_away_allow),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.askBackground();
                    }
                });
        }
    }

    /**
     * «Trova il telefono» dal tasto di un Bluetooth a basso consumo «È mio»: l'ha chiesto il
     * proprietario (dicembre 2026). Mai per un tracker: non si collega a chi non è suo. La
     * funzione del tasto, se non è lo standard, la sceglie la persona fra quelle viste.
     */
    private void addFindMe(final Verdict.Finding finding) {
        if (!findMeFits(finding)) {
            return;
        }
        final boolean on = FindPhone.isOn(host, finding.key);
        String text = s(R.string.findme_on);
        if (on) {
            text = s(R.string.findme_off);
        }
        addAction(R.drawable.ic_volume, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                FindPhone.setOn(host, finding.key, finding.name, !on);
                host.render();
            }
        });
        if (!on) {
            addNote(s(R.string.findme_note));
            return;
        }
        FindMe saved = FindPhone.load(host);
        String state = s(R.string.findme_waiting);
        if (FindPhone.isLinked(finding.key)) {
            state = s(R.string.findme_linked);
        }
        String button = saved.buttonOf(finding.key);
        String way = s(R.string.findme_button_none);
        if (!button.isEmpty()) {
            way = s(R.string.findme_button, FindMe.nameOfTarget(button, Locales.lang(host)));
        }
        addNote(state + " " + way);
        final List<String> offered = saved.offered(finding.key);
        if (offered.isEmpty()) {
            addNote(s(R.string.findme_choose_empty));
            return;
        }
        addAction(R.drawable.ic_bluetooth, s(R.string.findme_choose), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String[] names = new String[offered.size() + 1];
                names[0] = s(R.string.findme_choose_standard);
                for (int index = 0; index < offered.size(); index++) {
                    names[index + 1] = FindMe.nameOfTarget(offered.get(index),
                        Locales.lang(host));
                }
                new AlertDialog.Builder(host)
                    .setTitle(s(R.string.findme_choose_title))
                    .setItems(names, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            String target = "";
                            if (which > 0) {
                                target = offered.get(which - 1);
                            }
                            FindPhone.setButton(host, finding.key, target);
                            host.render();
                        }
                    })
                    .setNegativeButton(s(R.string.action_cancel), null)
                    .show();
            }
        });
    }

    // ---------------------------------------------------------------- riquadri di ciò che è suo

    /**
     * Un Bluetooth segnato «È mio» che non è un tracker: le sue funzioni stanno in riquadri, uno
     * per scopo, ognuno con lo stato di adesso. L'ha scelto il proprietario (dicembre 2026, il
     * layout «B»): una lista unica di azioni mescolava avvisi, comandi e impostazioni.
     */
    private static boolean isHub(Verdict.Finding finding) {
        return finding.source == Verdict.Source.BLUETOOTH && finding.trusted && !finding.tracker
            && finding.key.startsWith("ble:");
    }

    private void addHub(final Verdict.Finding finding) {
        final String key = finding.key;
        BluetoothDevice bonded = Bonds.get(host, key);
        List<View> tiles = new ArrayList<View>();
        if (RemotePages.suits(finding)) {
            tiles.add(hubTile(R.drawable.ic_remote, s(R.string.rem_title), remoteSummary(key),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.askRemote(finding);
                    }
                }));
        }
        tiles.add(hubTile(R.drawable.ic_alert, s(R.string.hub_alerts), alertSummary(key, bonded),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openHub(MainActivity.PAGE_ALERTS, key);
                }
            }));
        if (findMeFits(finding)) {
            tiles.add(hubTile(R.drawable.ic_volume, s(R.string.hub_findme), findMeSummary(key),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openHub(MainActivity.PAGE_FINDME, key);
                    }
                }));
        }
        if (bonded != null && HidKeys.isHost(Bonds.classOf(bonded))) {
            tiles.add(hubTile(R.drawable.ic_computer, s(R.string.hid_title),
                s(R.string.hub_hid_sub), new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openHid(key);
                    }
                }));
        }
        host.root().addView(ui.label(s(R.string.hub_label), 16, Ui.SOFT, true), ui.below(16));
        for (int index = 0; index < tiles.size(); index = index + 2) {
            LinearLayout line = ui.line();
            for (int at = index; at < index + 2; at++) {
                // Un posto vuoto alto quanto la riga: con un'altezza sua schiaccerebbe l'altro
                View tile = ui.column();
                if (at < tiles.size()) {
                    tile = tiles.get(at);
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
                if (at > index) {
                    params.leftMargin = ui.dp(10);
                }
                line.addView(tile, params);
            }
            host.root().addView(line, ui.below(10));
        }
    }

    /** Un riquadro: simbolo, nome, e lo stato di adesso in una riga. */
    private View hubTile(int drawable, String name, String state,
                         View.OnClickListener listener) {
        LinearLayout tile = ui.column();
        tile.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        tile.setMinimumHeight(ui.dp(112));
        tile.setBackground(ui.pressable(ui.rounded(Ui.CARD, 20)));
        tile.addView(ui.badge(drawable, Ui.BRAND, Ui.BRAND_TINT, 40, ""));
        tile.addView(ui.lines(ui.label(name, 16, Ui.TEXT, true), 2), ui.below(10));
        tile.addView(ui.lines(ui.label(state, 14, Ui.SOFT, false), 2), ui.below(2));
        ui.makeButton(tile, name + ", " + state, listener);
        return tile;
    }

    private String remoteSummary(String key) {
        int buttons = RemoteStore.buttons(host, key).size();
        int timers = Timers.of(host, key, null).size();
        if (buttons == 0) {
            return s(R.string.hub_remote_none);
        }
        if (timers == 0) {
            return s(R.string.hub_remote_buttons, buttons);
        }
        return s(R.string.hub_remote_timers, buttons, timers);
    }

    private String alertSummary(String key, BluetoothDevice bonded) {
        boolean on = Tethers.isWatched(host, key);
        if (bonded != null) {
            on = LeftBehind.watched(host).contains(key);
        }
        if (on) {
            return s(R.string.hub_on);
        }
        return s(R.string.hub_off);
    }

    private String findMeSummary(String key) {
        if (!FindPhone.isOn(host, key)) {
            return s(R.string.hub_off);
        }
        if (FindPhone.isLinked(key)) {
            return s(R.string.hub_findme_linked);
        }
        return s(R.string.hub_findme_waiting);
    }

    /** Solo per ciò che ha funzioni a basso consumo: un accoppiato solo classico non le ha. */
    private boolean findMeFits(Verdict.Finding finding) {
        if (finding.source != Verdict.Source.BLUETOOTH || finding.tracker || !finding.trusted
                || !finding.key.startsWith("ble:")) {
            return false;
        }
        BluetoothDevice bonded = Bonds.get(host, finding.key);
        return bonded == null || bonded.getType() != BluetoothDevice.DEVICE_TYPE_CLASSIC;
    }

    /** «Avvisi» di un apparecchio suo: che cosa fa il telefono, che cosa fa l'apparecchio. */
    void renderAlerts() {
        final Verdict.Finding finding = findingFor(detailKey);
        if (finding == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17, Ui.TEXT, false),
                ui.below(16));
            return;
        }
        host.root().addView(ui.label(finding.name, 19, Ui.TEXT, true), ui.below(4));
        host.root().addView(ui.label(s(R.string.hub_alerts_phone), 16, Ui.SOFT, true),
            ui.below(16));
        addLeftBehind(finding);
        addAway(finding);
        if (RemotePages.suits(finding) && findMeFits(finding)) {
            host.root().addView(ui.label(s(R.string.hub_alerts_device), 16, Ui.SOFT, true),
                ui.below(20));
            addNote(s(R.string.hub_far_note));
            addAction(R.drawable.ic_remote, s(R.string.rem_title), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.askRemote(finding);
                }
            });
        }
    }

    /** «Trova il telefono» di un apparecchio suo, con la scelta del tasto. */
    void renderFindMe() {
        Verdict.Finding finding = findingFor(detailKey);
        if (finding == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17, Ui.TEXT, false),
                ui.below(16));
            return;
        }
        host.root().addView(ui.label(finding.name, 19, Ui.TEXT, true), ui.below(4));
        addFindMe(finding);
    }

    /** Vero per una telecamera che l'utente ha detto essere sua (con «Lo conosco»). */
    private static boolean isOwnCamera(Verdict.Finding finding) {
        return finding.device != null && finding.trusted && finding.symbol.isCamera();
    }

    View.OnClickListener adminListener(final Verdict.Finding finding, final String url) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (Inspector.currentNetworkKey(host) == null) {
                    host.toast(s(R.string.dev_same_wifi_needed));
                } else {
                    AdminActivity.open(host, finding.name, finding.device.ip, url);
                }
            }
        };
    }

    /** Reti, tracker e rischi: si possono far suonare (i tracker) oppure accettare. */
    private void addSignalActions(final Verdict.Finding finding) {
        // Accoppiare solo ciò che non è un tracker; il suono dei tracker sta più in alto
        if (finding.source == Verdict.Source.BLUETOOTH && !finding.tracker) {
            pairing.addTo(finding);
            addLinked(finding);
        }
        boolean ownable = finding.source == Verdict.Source.BLUETOOTH
            || finding.key.startsWith("wifi:");
        String text = s(R.string.dev_trust_normal);
        if (ownable) {
            text = s(R.string.dev_trust_mine);
        }
        if (finding.trusted) {
            text = s(R.string.dev_untrust);
        }
        final boolean newValue = !finding.trusted;
        addAction(R.drawable.ic_check, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Inspector.setTrusted(host, finding.key, newValue);
                if (!newValue) {
                    // Non più suo: niente più avvisi su di lui
                    LeftBehind.setWatched(host, finding.key, false);
                }
                host.render();
            }
        });
        if (isHub(finding)) {
            addHub(finding);
        } else {
            // Un tracker della persona, come il suo Tile: resta la riga di «mi allontano»
            addLeftBehind(finding);
            addAway(finding);
        }
        // Un Tile di solito tiene lo stesso indirizzo
        if (finding.tracker && !finding.trusted && !ring.isTile()) {
            addNote(s(R.string.dev_tracker_address_note));
        }
    }

    /** Che cosa dice di sé, se non è ancora a posto: una frase su questa cosa. */
    private void addAbout(Verdict.Finding finding) {
        if (finding.what.isEmpty() || finding.trusted) {
            return;
        }
        if (finding.isActive() || !finding.identified) {
            addNote(finding.what);
        }
    }

    // ---------------------------------------------------------------- storico

    private void addHistory(Census.Net net, Census.Entry entry) {
        host.addHeading(s(R.string.history_title));
        LinearLayout box = ui.card();
        boolean here = Inspector.census(host).stateOf(net, entry) == Census.State.ONLINE;
        if (here && entry.arrivals + entry.departures == 0) {
            box.addView(ui.label(s(R.string.history_always), 17, Ui.TEXT, true));
        } else {
            LinearLayout numbers = ui.line();
            numbers.addView(number(entry.arrivals, s(R.string.history_arrival_one),
                s(R.string.history_arrival_many)), ui.rest(0));
            numbers.addView(number(entry.departures, s(R.string.history_departure_one),
                s(R.string.history_departure_many)), ui.rest(10));
            box.addView(numbers);
        }
        long now = System.currentTimeMillis();
        box.addView(ui.label(s(R.string.history_since, inSentence(Times.day(net.firstCheck, now,
            ZoneId.systemDefault(), ui.lang)), net.checks),
            14, Ui.SOFT, false), ui.below(8));
        addDays(box, net, entry);
        addSessions(box, net, entry);
        host.root().addView(box, ui.below(8));
        addGuardHint();
    }

    private LinearLayout number(int value, String one, String many) {
        LinearLayout box = ui.column();
        box.setBackground(ui.rounded(Ui.PAGE, 16));
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        box.addView(ui.label(String.valueOf(value), 30, Ui.TEXT, true));
        String name = many;
        if (value == 1) {
            name = one;
        }
        box.addView(ui.label(name, 15, Ui.SOFT, false));
        return box;
    }

    /** Una striscia per ogni giorno in cui ho controllato la rete. */
    private void addDays(LinearLayout box, Census.Net net, Census.Entry entry) {
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        Census census = Inspector.census(host);
        int nameWidth = ui.dp(86);
        for (int day = HISTORY_DAYS - 1; day >= 0; day--) {
            long from = Times.midnight(now, day, zone);
            long to = Times.midnight(now, day - 1, zone);
            List<Census.Stretch> line = census.timeline(net, entry, from, Math.min(to, now));
            boolean watched = false;
            for (Census.Stretch stretch : line) {
                watched = watched || stretch.presence != Census.Presence.UNWATCHED;
            }
            if (watched) {
                LinearLayout row = ui.line();
                row.addView(ui.lines(ui.label(Times.day(from, now, zone, ui.lang), 14, Ui.SOFT,
                    false),
                    1), new LinearLayout.LayoutParams(nameWidth, WRAP));
                StripView strip = new StripView(host, ui, line, from, to);
                row.addView(strip, new LinearLayout.LayoutParams(0, ui.dp(20), 1.0f));
                box.addView(row, ui.below(8));
            }
        }
        LinearLayout hours = ui.line();
        hours.addView(new View(host), new LinearLayout.LayoutParams(nameWidth, 1));
        String[] marks = {"0", "6", "12", "18", "24"};
        for (int index = 0; index < marks.length; index++) {
            TextView mark = ui.label(marks[index], 12, Ui.SOFT, false);
            hours.addView(mark);
            if (index < marks.length - 1) {
                hours.addView(new View(host), new LinearLayout.LayoutParams(0, 1, 1.0f));
            }
        }
        box.addView(hours, ui.below(4));
        LinearLayout legend = ui.line();
        addLegend(legend, Ui.BRAND, 12, s(R.string.history_legend_online), 0);
        addLegend(legend, Ui.NEUTRAL_TINT, 12, s(R.string.history_legend_absent), 14);
        addLegend(legend, Ui.LINE, 2, s(R.string.history_legend_unwatched), 14);
        box.addView(legend, ui.below(8));
    }

    private void addLegend(LinearLayout box, int color, int heightDp, String text, int leftDp) {
        View sample = new View(host);
        sample.setBackground(ui.rounded(color, 3));
        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(ui.dp(16), ui.dp(heightDp));
        params.leftMargin = ui.dp(leftDp);
        box.addView(sample, params);
        box.addView(ui.label(text, 13, Ui.SOFT, false), ui.beside(6));
    }

    /** Gli ultimi periodi in rete, a parole. */
    private void addSessions(LinearLayout box, Census.Net net, Census.Entry entry) {
        int max = 3;
        if (host.isTechnical()) {
            max = 20;
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        boolean online = Inspector.census(host).stateOf(net, entry) == Census.State.ONLINE;
        int last = entry.sessions.size() - 1;
        for (int index = last; index >= 0 && index > last - max; index--) {
            Census.Session session = entry.sessions.get(index);
            String day = Times.day(session.start, now, zone, ui.lang);
            String end = Times.clock(session.end, zone);
            if (!Times.day(session.end, now, zone, ui.lang).equals(day)) {
                end = inSentence(Times.day(session.end, now, zone, ui.lang)) + " " + end;
            }
            if (index == last && online && now - session.end < FRESH_MS) {
                end = s(R.string.history_now);
            }
            String text = day + ", " + Times.clock(session.start, zone) + " – " + end;
            LinearLayout line = ui.line();
            line.addView(ui.label(text, 15, Ui.TEXT, false), ui.rest(0));
            if (session.end > session.start) {
                line.addView(ui.label(Times.duration(session.end - session.start, ui.lang), 14,
                    Ui.SOFT,
                    false), ui.beside(8));
            }
            box.addView(line, ui.below(8));
        }
    }

    // ---------------------------------------------------------------- "lo conosco"

    private View.OnClickListener nameListener(final Verdict.Finding finding) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                detailKey = finding.key;
                draftSymbol = finding.symbol;
                host.open(MainActivity.PAGE_NAME);
            }
        };
    }

    void renderName() {
        final Census census = Inspector.census(host);
        final Census.Known known = census.knownFor(detailKey);
        String name = "";
        if (known != null) {
            name = known.name;
        } else {
            Census.Net net = Inspector.shownNet(host);
            if (net != null && census.entry(net, detailKey) != null) {
                name = census.entry(net, detailKey).device.getName();
            }
        }
        host.addTitle(s(R.string.name_title), s(R.string.name_text));
        LinearLayout box = ui.card();
        TextView label = ui.label(s(R.string.name_label), 16, Ui.TEXT, true);
        box.addView(label);
        final EditText field = ui.field(s(R.string.name_hint), name);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        label.setLabelFor(field.getId());
        box.addView(field, ui.below(4));
        box.addView(ui.label(s(R.string.name_type), 16, Ui.TEXT, true), ui.below(16));
        LinearLayout grid = ui.column();
        fillChoices(grid);
        box.addView(grid, ui.below(6));
        host.root().addView(box, ui.below(14));
        host.root().addView(ui.primary(R.drawable.ic_check, s(R.string.name_save),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.setKnown(host, detailKey, field.getText().toString(), draftSymbol);
                    close(field);
                }
            }), ui.below(14));
        if (known != null) {
            host.root().addView(ui.button(R.drawable.ic_close, s(R.string.name_forget),
                Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Inspector.forget(host, detailKey);
                        close(field);
                    }
                }), ui.below(10));
        }
    }

    private void close(EditText field) {
        ui.hideKeyboard(field);
        host.onBackPressed();
    }

    /** Ridisegna solo la griglia: il testo che l'utente sta scrivendo non va toccato. */
    private void fillChoices(final LinearLayout grid) {
        grid.removeAllViews();
        Symbol[] choices = Symbol.choices();
        int perRow = host.columns(3, 5);
        LinearLayout line = null;
        for (int index = 0; index < choices.length; index++) {
            if (index % perRow == 0) {
                line = ui.line();
                grid.addView(line, ui.below(8));
            }
            final Symbol symbol = choices[index];
            int ink = Ui.TEXT;
            int back = Ui.PAGE;
            if (symbol == draftSymbol) {
                ink = Ui.WHITE;
                back = Ui.BRAND;
            }
            LinearLayout item = ui.column();
            item.setGravity(Gravity.CENTER);
            item.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10));
            item.setBackground(ui.pressable(ui.rounded(back, 16)));
            item.addView(ui.icon(Ui.drawableOf(symbol), ink, 30));
            String name = symbol.choice(ui.lang);
            TextView text = ui.lines(ui.label(name, 13, ink, false), 2);
            text.setGravity(Gravity.CENTER);
            item.addView(text, ui.below(4));
            item.setSelected(symbol == draftSymbol);
            ui.makeButton(item, name, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    draftSymbol = symbol;
                    fillChoices(grid);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MATCH, 1.0f);
            if (index % perRow > 0) {
                params.leftMargin = ui.dp(8);
            }
            line.addView(item, params);
        }
        // Le caselle vuote tengono allineata l'ultima riga
        for (int index = choices.length; index % perRow != 0; index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 1, 1.0f);
            params.leftMargin = ui.dp(8);
            line.addView(new View(host), params);
        }
    }
}
