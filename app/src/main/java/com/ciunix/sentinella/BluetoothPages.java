package com.ciunix.sentinella;

import android.bluetooth.BluetoothDevice;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * La sezione Bluetooth: gli apparecchi nei paraggi che non sono tracker. Prima quelli da
 * guardare, poi quelli accoppiati con il telefono, che si possono comandare e restano in elenco
 * anche se tacciono, poi gli altri. In ogni gruppo prima il più vicino: l'ordine si rifà ogni
 * REORDER_MS, mai mentre il dito tocca lo schermo né subito dopo (HOLD_MS). Fra un riordino e
 * l'altro chi arriva si mette in fondo al suo gruppo; chi tace sbiadisce, scende e poi se ne va.
 */
class BluetoothPages implements Signals.Listener {

    /** Senza letture per tanto tempo la pagina era chiusa: l'ordine riparte da capo. */
    static final long CLOSED_MS = 15000L;
    /** Chi tace da tanto lascia l'elenco; prima resta, sbiadito. */
    static final long GONE_MS = 60000L;
    /** Ogni quanto l'elenco si rimette in ordine di vicinanza: l'ha scelto il proprietario. */
    static final long REORDER_MS = 4000L;
    /** Dopo un tocco l'elenco resta fermo ancora così: la riga non scappa da sotto il dito. */
    static final long HOLD_MS = 3000L;
    /** Trasparenza di una riga che tace. */
    static final float QUIET_ALPHA = 0.55f;

    /** Un apparecchio dell'elenco, con ciò che serve a tenerlo al suo posto. */
    private static class Entry {
        RadioRules.BleDevice device;
        long heardAt = 0;
        boolean quiet = false;
        boolean look = false;
    }

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;
    private final Map<String, Entry> entries = new HashMap<String, Entry>();
    private final List<String> lookOrder = new ArrayList<String>();
    private final List<String> restOrder = new ArrayList<String>();
    /**
     * Ciò che l'ultimo controllo segnala e adesso non si sente: la barra laterale lo conta, e
     * il numero deve ritrovarsi nell'elenco.
     */
    private final List<String> pastOrder = new ArrayList<String>();
    private final Map<String, Verdict.Finding> past = new HashMap<String, Verdict.Finding>();
    private long pastTime = 0;
    private final List<RadioRules.BleDevice> trackers = new ArrayList<RadioRules.BleDevice>();
    private long touched = -CLOSED_MS;
    private long sortedAt = -REORDER_MS;
    /** Vero se manca qualcosa per ascoltare: lo dicono già le schede per rimediare. */
    private boolean blocked = false;
    private LinearLayout trackerBox;
    private String trackerLook = "";
    private TextView note;
    private TextView lookHeading;
    private TextView restHeading;
    private TextView bondHeading;
    private Shelf lookShelf;
    private Shelf restShelf;
    private Shelf bondShelf;
    /** Gli accoppiati con il telefono, per chiave e in ordine di nome. Riletti a ogni render. */
    private final Map<String, Verdict.Finding> bonded =
        new LinkedHashMap<String, Verdict.Finding>();
    private final ClassicSearch classic;
    /** Vero se l'ultima ricerca del classico non è partita: lo dice la scheda. */
    private boolean classicFailed = false;

    BluetoothPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        classic = new ClassicSearch(host);
        radar = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return heard();
            }
        });
        radar.setWaves(new WavePanel(host, ui, true));
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Gli apparecchi sentiti adesso, i sospetti per primi e poi i più vicini. */
    private List<Radar.Blip> heard() {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.BLUETOOTH) {
                    waves.add(Waves.of(device, ui.lang));
                }
            }
        }
        Waves.sort(waves);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (Waves.Wave wave : waves) {
            Radar.Blip blip = Radar.of(wave, ui.lang);
            Verdict.Finding finding = findingOf(wave.key);
            if (finding != null) {
                blip = Radar.of(finding, wave.rssi);
            }
            blips.add(blip);
        }
        return blips;
    }

    /** La voce dell'ultimo controllo con questa chiave: ha una scheda. Oppure null. */
    static Verdict.Finding findingOf(String key) {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null || outcome.verdict == null) {
            return null;
        }
        for (Verdict.Finding finding : outcome.verdict.findings) {
            if (finding.key.equals(key)) {
                return finding;
            }
        }
        return null;
    }

    void render() {
        blocked = !Inspector.hasLocationPermission(host) || !Inspector.isLocationOn(host)
            || !Inspector.isBluetoothOn(host);
        host.addListeningFixes();
        radar.setEmptyText(s(R.string.radio_bt_radar_empty));
        radar.addTo(host.root());
        trackerBox = ui.column();
        trackerLook = "";
        host.root().addView(trackerBox, ui.below(0));
        note = ui.label("", 16, Ui.SOFT, false);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(note, ui.below(16));
        lookHeading = heading(s(R.string.radio_look));
        LinearLayout lookBox = ui.column();
        host.root().addView(lookBox, ui.below(0));
        bonded.clear();
        for (BluetoothDevice device : Bonds.all(host)) {
            String key = Bonds.keyOf(device);
            bonded.put(key, Bonds.describe(host, key, ui.lang));
        }
        bondHeading = heading(s(R.string.radio_paired));
        LinearLayout bondBox = ui.column();
        host.root().addView(bondBox, ui.below(0));
        bondShelf = new Shelf(ui, bondBox);
        restHeading = heading(s(R.string.radio_others));
        LinearLayout restBox = ui.column();
        host.root().addView(restBox, ui.below(0));
        lookShelf = new Shelf(ui, lookBox);
        restShelf = new Shelf(ui, restBox);
        update();
        addHid();
        addClassic();
        if (!bonded.isEmpty()) {
            Linked.refresh(host, new Runnable() {
                @Override
                public void run() {
                    if (MainActivity.PAGE_BLUETOOTH.equals(host.currentPage())) {
                        host.render();
                    }
                }
            });
        }
    }

    /** Il telefono come tastiera e mouse di un computer o di una TV della persona. */
    private void addHid() {
        String name = s(R.string.hid_title);
        String state = s(R.string.hid_row_hint);
        host.root().addView(host.rows().row(
            ui.badge(R.drawable.ic_computer, Ui.BRAND, Ui.BRAND_TINT, 48, ""),
            host.rows().texts(name, state, ""), name, name + ", " + state,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openHid("");
                }
            }, null), ui.below(22));
    }

    // ---------------------------------------------------------------- Bluetooth classico

    /**
     * La ricerca del Bluetooth classico e ciò che ha trovato l'ultima volta. Parte solo da un
     * tocco: rallenta le altre ricerche e Android ne concede poche.
     */
    private void addClassic() {
        heading(s(R.string.radio_classic_title));
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        card.addView(ui.label(s(R.string.radio_classic_text), 15, Ui.SOFT, false));
        if (classic.isRunning()) {
            card.addView(ui.label(s(R.string.radio_classic_running), 16, Ui.TEXT, true),
                ui.below(12));
        } else {
            card.addView(ui.secondary(R.drawable.ic_bluetooth, s(R.string.radio_classic_search),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startClassic();
                    }
                }), ui.below(12));
        }
        if (classicFailed) {
            card.addView(ui.label(s(R.string.radio_classic_failed), 15, Ui.ALERT, false),
                ui.below(10));
        }
        host.root().addView(card, ui.below(8));
        long at = Inspector.classicAt();
        if (at == 0 || classic.isRunning()) {
            return;
        }
        List<RadioRules.BleDevice> found = Inspector.recentClassic();
        String when = Times.moment(at, System.currentTimeMillis(), ZoneId.systemDefault(),
            ui.lang);
        TextView last = ui.label(s(R.string.radio_classic_when, when), 14, Ui.SOFT, false);
        host.root().addView(last, ui.below(10));
        if (found.isEmpty()) {
            host.root().addView(ui.label(s(R.string.radio_classic_none), 15, Ui.SOFT, false),
                ui.below(6));
            return;
        }
        // Prima ciò che si dichiara microfono o videocamera, poi dal più vicino
        Collections.sort(found, new Comparator<RadioRules.BleDevice>() {
            @Override
            public int compare(RadioRules.BleDevice one, RadioRules.BleDevice other) {
                if ((one.nameReason == null) != (other.nameReason == null)) {
                    return Boolean.compare(one.nameReason == null, other.nameReason == null);
                }
                return Integer.compare(other.rssi, one.rssi);
            }
        });
        Set<String> mine = Inspector.trustedKeys(host);
        for (RadioRules.BleDevice device : found) {
            host.root().addView(classicRow(device, mine), ui.below(8));
        }
    }

    private void startClassic() {
        classicFailed = !classic.start(new ClassicSearch.Done() {
            @Override
            public void onDone(List<RadioRules.BleDevice> found) {
                Inspector.heardClassic(host, found);
                if (MainActivity.PAGE_BLUETOOTH.equals(host.currentPage())) {
                    host.render();
                }
            }
        });
        host.render();
    }

    /** Un classico trovato: niente «Localizza», non si annuncia; la scheda solo se segnalato. */
    private View classicRow(RadioRules.BleDevice device, Set<String> mine) {
        String key = "ble:" + device.address;
        Waves.Tone tone = Waves.Tone.NORMAL;
        if (mine.contains(key)) {
            tone = Waves.Tone.OWN;
        } else if (device.nameReason != null) {
            tone = Waves.Tone.WARN;
        }
        String name = device.title(ui.lang);
        String about = device.nameReason(ui.lang);
        if (about == null) {
            about = RadioRules.symbolOf(device).label(ui.lang);
        }
        String state = about + " · " + RadioRules.nearnessShort(device.rssi, ui.lang);
        String technical = "";
        if (host.isTechnical()) {
            technical = Verdict.bleLine(device, ui.lang);
        }
        View.OnClickListener open = null;
        View badge = badgeOf(ui, tone, RadioRules.symbolOf(device), 48);
        Verdict.Finding finding = findingOf(key);
        if (finding != null) {
            open = host.rows().opener(key);
            badge = ui.badge(finding, 48);
        }
        View row = host.rows().row(badge,
            host.rows().texts(name, state, technical, host.rows().attempt(key)), name,
            host.rows().saidOf(name, state, key), open, null);
        host.rows().markAttempt(row, key);
        return row;
    }

    /** La schermata se ne va: una ricerca a metà si ferma, non serve più a nessuno. */
    void stopClassic() {
        classic.cancel();
    }

    private TextView heading(String text) {
        TextView view = ui.label(text, 16, Ui.SOFT, true);
        host.root().addView(view, ui.below(22));
        return view;
    }

    @Override
    public void onSignals() {
        radar.refresh();
        if (note != null) {
            update();
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }

    // ---------------------------------------------------------------- elenco

    /** Rilegge i segnali, tiene fermo l'ordine e aggiorna solo ciò che è cambiato. */
    private void update() {
        long now = SystemClock.elapsedRealtime();
        if (now - touched > CLOSED_MS) {
            entries.clear();
            lookOrder.clear();
            restOrder.clear();
            sortedAt = -REORDER_MS;
        }
        touched = now;
        trackers.clear();
        Set<String> heardNow = new HashSet<String>();
        List<String> fresh = new ArrayList<String>();
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.TRACKERS) {
                    trackers.add(device);
                    continue;
                }
                String key = "ble:" + device.address;
                Entry entry = entries.get(key);
                boolean look = device.nameReason != null;
                if (entry == null) {
                    entry = new Entry();
                    entries.put(key, entry);
                    fresh.add(key);
                } else if (entry.look != look) {
                    // Il nome arriva a volte dopo: chi diventa sospetto sale fra quelli da guardare
                    lookOrder.remove(key);
                    restOrder.remove(key);
                    orderOf(look).add(key);
                }
                entry.device = device;
                entry.look = look;
                entry.heardAt = now;
                heardNow.add(key);
            }
        }
        // I nuovi, fra loro, dal più vicino; in fondo al loro gruppo, sotto quelli già visti
        Collections.sort(fresh, new Comparator<String>() {
            @Override
            public int compare(String first, String second) {
                return Integer.compare(entries.get(second).device.rssi,
                    entries.get(first).device.rssi);
            }
        });
        for (String key : fresh) {
            orderOf(entries.get(key).look).add(key);
        }
        Iterator<Map.Entry<String, Entry>> all = entries.entrySet().iterator();
        while (all.hasNext()) {
            Map.Entry<String, Entry> item = all.next();
            item.getValue().quiet = !heardNow.contains(item.getKey());
            if (now - item.getValue().heardAt > GONE_MS) {
                lookOrder.remove(item.getKey());
                restOrder.remove(item.getKey());
                all.remove();
            }
        }
        if (now - sortedAt >= REORDER_MS && !host.touchedWithin(HOLD_MS)) {
            sortedAt = now;
            byNearness(lookOrder);
            byNearness(restOrder);
        }
        pastOrder.clear();
        past.clear();
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null && outcome.verdict != null) {
            pastTime = outcome.time;
            for (Verdict.Finding finding : outcome.verdict.findings) {
                if (finding.isActive() && Section.of(finding) == Section.BLUETOOTH
                        && !entries.containsKey(finding.key)) {
                    pastOrder.add(finding.key);
                    past.put(finding.key, finding);
                }
            }
        }
        showTrackers();
        showList();
    }

    /** Prima chi si sente, dal più vicino; poi chi tace, dall'ultimo segnale più forte. */
    private void byNearness(List<String> keys) {
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String first, String second) {
                Entry one = entries.get(first);
                Entry other = entries.get(second);
                if (one.quiet != other.quiet) {
                    return Boolean.compare(one.quiet, other.quiet);
                }
                return Integer.compare(other.device.rssi, one.device.rssi);
            }
        });
    }

    private List<String> orderOf(boolean look) {
        if (look) {
            return lookOrder;
        }
        return restOrder;
    }

    private void showList() {
        Shelf.Maker maker = new Shelf.Maker() {
            @Override
            public View row(String key) {
                return rowOf(key);
            }
        };
        List<String> look = new ArrayList<String>(lookOrder);
        look.addAll(pastOrder);
        lookShelf.show(look, looksOf(look), maker);
        List<String> own = new ArrayList<String>(bonded.keySet());
        own.removeAll(look);
        bondShelf.show(own, looksOf(own), maker);
        List<String> rest = new ArrayList<String>(restOrder);
        rest.removeAll(own);
        restShelf.show(rest, looksOf(rest), maker);
        lookHeading.setVisibility(visible(!look.isEmpty()));
        bondHeading.setVisibility(visible(!own.isEmpty()));
        restHeading.setVisibility(visible(!rest.isEmpty()));
        String text = "";
        if (!host.signals().hasHeard()) {
            text = s(R.string.radio_listening);
        } else if (entries.isEmpty() && pastOrder.isEmpty() && trackers.isEmpty() && !blocked
                && bonded.isEmpty()) {
            text = s(R.string.radio_nobody);
        }
        note.setText(text);
        note.setVisibility(visible(!text.isEmpty()));
    }

    static int visible(boolean shown) {
        if (shown) {
            return View.VISIBLE;
        }
        return View.GONE;
    }

    private List<String> looksOf(List<String> keys) {
        List<String> looks = new ArrayList<String>();
        for (String key : keys) {
            Entry entry = entries.get(key);
            String attempt = Rows.attemptLook(key);
            if (entry == null && bonded.containsKey(key)) {
                looks.add("bonded|" + attempt + "|" + Linked.isConnected(key));
                continue;
            }
            if (entry == null) {
                looks.add("past|" + pastState(key) + "|" + attempt);
                continue;
            }
            looks.add(stateOf(entry) + "|" + technicalOf(entry) + "|" + entry.quiet + "|"
                + entry.device.title(ui.lang) + "|" + (findingOf(key) != null) + "|" + attempt);
        }
        return looks;
    }

    private String technicalOf(Entry entry) {
        if (!host.isTechnical()) {
            return "";
        }
        return Verdict.bleLine(entry.device, ui.lang);
    }

    /** Perché guardarlo, o che cos'è, e quanto è vicino. */
    private String stateOf(Entry entry) {
        RadioRules.BleDevice device = entry.device;
        String near = RadioRules.nearnessShort(device.rssi, ui.lang);
        if (entry.quiet) {
            near = s(R.string.radio_quiet);
        }
        String about = "";
        if (entry.look) {
            about = s(R.string.radio_reason_name);
            if (RadioRules.suspiciousName(device.name) == null && !device.maker.isEmpty()) {
                about = s(R.string.radio_reason_maker, device.maker);
            }
        } else if (device.beacon != null) {
            // Un apparecchio senza nome spaventa: dire che cos'è, e che cosa non è
            about = s(R.string.radio_beacon);
        } else {
            about = RadioRules.symbolOf(device).label(ui.lang);
            if (about.equals(device.title(ui.lang))) {
                about = "";
            }
        }
        if (bonded.containsKey("ble:" + device.address)) {
            near = pairedState("ble:" + device.address) + " · " + near;
        }
        if (about.isEmpty()) {
            return near;
        }
        return about + " · " + near;
    }

    /** «accoppiato», e «collegato» se Android dice che lo è adesso. */
    private String pairedState(String key) {
        Boolean connected = Linked.isConnected(key);
        if (connected != null && connected.booleanValue()) {
            return s(R.string.radio_paired_state) + " · " + s(R.string.radio_linked);
        }
        return s(R.string.radio_paired_state);
    }

    /** Un accoppiato che tace. Uno solo classico non si annuncia mai: non si dice che tace. */
    private View bondedRow(final Verdict.Finding finding) {
        String state = s(R.string.radio_paired_quiet);
        Boolean connected = Linked.isConnected(finding.key);
        if (finding.signal.isEmpty() || (connected != null && connected.booleanValue())) {
            // Collegato al telefono non si annuncia: non è sparito
            state = pairedState(finding.key);
        }
        View row = host.rows().row(ui.badge(finding, 48),
            host.rows().texts(finding.name, state, finding.technical,
                host.rows().attempt(finding.key)), finding.name,
            host.rows().saidOf(finding.name, state, finding.key),
            host.rows().opener(finding.key), null);
        host.rows().markAttempt(row, finding.key);
        return row;
    }

    /**
     * Quando l'ha sentito l'ultimo controllo: adesso non si sente, quindi niente «Localizza».
     * Un classico l'ha trovato la ricerca a richiesta, non il controllo: si dice quella.
     */
    private String pastState(String key) {
        long now = System.currentTimeMillis();
        for (RadioRules.BleDevice device : Inspector.recentClassic()) {
            if (key.equals("ble:" + device.address)) {
                return s(R.string.radio_classic_found, Times.moment(Inspector.classicAt(), now,
                    ZoneId.systemDefault(), ui.lang));
            }
        }
        return s(R.string.radio_heard_at, Times.moment(pastTime, now, ZoneId.systemDefault(),
            ui.lang));
    }

    private View pastRow(final Verdict.Finding finding) {
        String state = pastState(finding.key);
        String technical = "";
        if (host.isTechnical()) {
            technical = finding.technical;
        }
        View row = host.rows().row(ui.badge(finding, 48),
            host.rows().texts(finding.name, state, technical, host.rows().attempt(finding.key)),
            finding.name, host.rows().saidOf(finding.name, state, finding.key),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openDetail(finding.key);
                }
            }, null);
        host.rows().markAttempt(row, finding.key);
        row.setAlpha(QUIET_ALPHA);
        return row;
    }

    private View rowOf(String key) {
        Entry entry = entries.get(key);
        if (entry == null && bonded.containsKey(key)) {
            return bondedRow(bonded.get(key));
        }
        if (entry == null) {
            return pastRow(past.get(key));
        }
        final Radar.Blip blip = Radar.of(Waves.of(entry.device, ui.lang), ui.lang);
        blip.finding = findingOf(key);
        String name = entry.device.title(ui.lang);
        String state = stateOf(entry);
        View badge = badgeOf(ui, blip.tone, blip.symbol, 48);
        // Ogni apparecchio ha la sua scheda, anche se nessun controllo l'ha visto
        View.OnClickListener open = host.rows().opener(key);
        if (blip.finding != null) {
            badge = ui.badge(blip.finding, 48);
            open = host.rows().opener(blip.finding.key);
        }
        View row = host.rows().row(badge,
            host.rows().texts(name, state, technicalOf(entry), host.rows().attempt(key)),
            name, host.rows().saidOf(name, state, key), open, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(blip);
                }
            });
        host.rows().markAttempt(row, key);
        if (entry.quiet) {
            row.setAlpha(QUIET_ALPHA);
        }
        return row;
    }

    /** Disegno di ciò che non ha una voce dell'ultimo controllo: il colore secondo il tono. */
    static View badgeOf(Ui ui, Waves.Tone tone, Symbol symbol, int sizeDp) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (tone == Waves.Tone.ALERT) {
            ink = Ui.ALERT;
            mark = "!";
        } else if (tone == Waves.Tone.WARN) {
            ink = Ui.WARN;
        } else if (tone == Waves.Tone.OWN) {
            ink = Ui.BRAND;
            mark = Ui.CHECK;
        }
        return ui.badge(Ui.drawableOf(symbol), ink, Ui.tintOf(ink), sizeDp, mark);
    }

    // ---------------------------------------------------------------- tracker

    /** Una riga sola in cima, se si sentono tracker: porta alla loro sezione. */
    private void showTrackers() {
        StringBuilder names = new StringBuilder();
        boolean away = false;
        List<String> seen = new ArrayList<String>();
        for (RadioRules.BleDevice device : trackers) {
            String type = RadioRules.trackerType(device.tracker.type, ui.lang);
            if (!seen.contains(type)) {
                seen.add(type);
            }
            if (device.tracker.state == RadioRules.OwnerState.SEPARATED) {
                away = true;
            }
        }
        for (int index = 0; index < seen.size() && index < 3; index++) {
            if (index > 0) {
                names.append(", ");
            }
            names.append(seen.get(index));
        }
        String look = trackers.size() + "|" + names + "|" + away;
        if (look.equals(trackerLook)) {
            return;
        }
        trackerLook = look;
        trackerBox.removeAllViews();
        if (trackers.isEmpty()) {
            return;
        }
        String title = s(R.string.radio_trackers_many, trackers.size());
        if (trackers.size() == 1) {
            title = s(R.string.radio_trackers_one);
        }
        Waves.Tone tone = Waves.Tone.NORMAL;
        if (away) {
            tone = Waves.Tone.WARN;
        }
        String state = names.toString();
        trackerBox.addView(host.rows().row(badgeOf(ui, tone, Symbol.TRACKER, 48),
            host.rows().texts(title, state, ""), title, title + ", " + state,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.goTo(Section.TRACKERS);
                }
            }, null), ui.below(12));
    }

    // ---------------------------------------------------------------- righe ferme

    /**
     * Le righe di un gruppo, nell'ordine dato. Rifà soltanto quelle il cui aspetto è cambiato,
     * al loro posto: rifare tutto a ogni lettura farebbe scappare le righe da sotto il dito.
     */
    static class Shelf {

        /** Costruisce la riga di una chiave. */
        interface Maker {
            View row(String key);
        }

        private final Ui ui;
        private final LinearLayout box;
        private final List<String> keys = new ArrayList<String>();
        private final List<String> looks = new ArrayList<String>();

        Shelf(Ui ui, LinearLayout box) {
            this.ui = ui;
            this.box = box;
        }

        /** wanted: le chiavi in ordine; wantedLooks: per ognuna, ciò che si vede della riga. */
        void show(List<String> wanted, List<String> wantedLooks, Maker maker) {
            if (!wanted.equals(keys)) {
                box.removeAllViews();
                for (String key : wanted) {
                    box.addView(maker.row(key), ui.below(10));
                }
                keys.clear();
                keys.addAll(wanted);
                looks.clear();
                looks.addAll(wantedLooks);
                return;
            }
            for (int index = 0; index < keys.size(); index++) {
                if (!wantedLooks.get(index).equals(looks.get(index))) {
                    box.removeViewAt(index);
                    box.addView(maker.row(keys.get(index)), index, ui.below(10));
                    looks.set(index, wantedLooks.get(index));
                }
            }
        }
    }
}
