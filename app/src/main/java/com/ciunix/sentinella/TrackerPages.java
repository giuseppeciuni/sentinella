package com.ciunix.sentinella;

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
 * La sezione Tracker: qualcuno mi segue? Un elenco solo, che unisce i tracker sentiti adesso e
 * quelli dell'ultima ricerca; per primi quelli che potrebbero seguire. Un tracker cambia
 * indirizzo ogni tanto: due righe possono essere lo stesso, e la pagina non lo nasconde.
 */
class TrackerPages implements Signals.Listener {

    /**
     * Quando è stato toccato «Sono in un altro posto», in millisecondi dal 1970: vale finché
     * non finisce una ricerca. Il registro dei tracker lo ricorda comunque.
     */
    private static long markedAt = 0;

    /** Una riga dell'elenco. */
    private static class Item {
        String key = "";
        /** La voce dell'ultima ricerca, oppure null se è stato solo sentito dal vivo. */
        Verdict.Finding finding = null;
        /** L'ultimo annuncio sentito dal vivo, oppure null. */
        RadioRules.BleDevice device = null;
        boolean heardNow = false;
        RadioRules.Sighting sighting = null;
        boolean following = false;
        boolean lingering = false;
        boolean look = false;
    }

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;
    /** Ultimo annuncio e quando, per chi è stato sentito dal vivo mentre la pagina è aperta. */
    private final Map<String, RadioRules.BleDevice> lastDevice =
        new HashMap<String, RadioRules.BleDevice>();
    private final Map<String, Long> heardAt = new HashMap<String, Long>();
    private final List<String> lookOrder = new ArrayList<String>();
    private final List<String> restOrder = new ArrayList<String>();
    private Map<String, Item> items = new LinkedHashMap<String, Item>();
    private long touched = -BluetoothPages.CLOSED_MS;
    private long sortedAt = -BluetoothPages.REORDER_MS;
    private long outcomeTime = -1;
    private RadioRules.TrackerLog log = new RadioRules.TrackerLog();
    private Set<String> trusted = new HashSet<String>();
    /** Vero se manca qualcosa per ascoltare: lo dicono già le schede per rimediare. */
    private boolean blocked = false;
    private TextView note;
    private TextView lookHeading;
    private TextView restHeading;
    private TextView sameNote;
    private BluetoothPages.Shelf lookShelf;
    private BluetoothPages.Shelf restShelf;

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
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.TRACKERS) {
                    waves.add(Waves.of(device, ui.lang));
                }
            }
        }
        Waves.sort(waves);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        int alerts = 0;
        for (Waves.Wave wave : waves) {
            Verdict.Finding finding = BluetoothPages.findingOf(wave.key);
            Radar.Blip blip = Radar.of(wave, ui.lang);
            if (finding != null) {
                // La ricerca sa se segue: il colore sul radar deve dire lo stesso della riga
                blip = Radar.of(finding, wave.rssi);
            } else if (isFollowing(log.get(wave.key.substring(4)))) {
                blip.tone = Waves.Tone.ALERT;
            }
            if (blip.tone == Waves.Tone.ALERT) {
                // Chi segue va per primo: è quello che il radar sceglie da sé
                blips.add(alerts, blip);
                alerts = alerts + 1;
            } else {
                blips.add(blip);
            }
        }
        return blips;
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

    void render() {
        blocked = !Inspector.hasLocationPermission(host) || !Inspector.isLocationOn(host)
            || !Inspector.isBluetoothOn(host);
        host.addListeningFixes();
        radar.setEmptyText(s(R.string.radio_tracker_radar_empty));
        radar.addTo(host.root());
        radar.setBusy(Inspector.isRunning());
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
        long time = 0;
        trusted = new HashSet<String>();
        if (outcome != null) {
            time = outcome.time;
            if (outcome.input != null && outcome.input.trusted != null) {
                trusted = outcome.input.trusted;
            }
        }
        if (time != outcomeTime) {
            // Una ricerca nuova rimette in ordine tutto: chi segue torna in cima
            outcomeTime = time;
            touched = -BluetoothPages.CLOSED_MS;
        }
        if (outcome != null && outcome.input != null && outcome.input.bluetooth == null) {
            host.root().addView(ui.label(s(R.string.radio_search_failed), 15, Ui.SOFT, false),
                ui.below(12));
        }
        log = Inspector.loadTrackerLog(host);
        note = ui.label("", 16, Ui.SOFT, false);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(note, ui.below(16));
        lookHeading = heading(s(R.string.radio_look));
        LinearLayout lookBox = ui.column();
        host.root().addView(lookBox, ui.below(0));
        restHeading = heading(s(R.string.radio_tracker_others));
        LinearLayout restBox = ui.column();
        host.root().addView(restBox, ui.below(0));
        lookShelf = new BluetoothPages.Shelf(ui, lookBox);
        restShelf = new BluetoothPages.Shelf(ui, restBox);
        sameNote = ui.label(s(R.string.radio_same_maybe), 14, Ui.SOFT, false);
        host.root().addView(sameNote, ui.below(10));
        addMoved(time);
        addNfc();
        update();
    }

    /** Un tracker trovato, appoggiato al telefono, dice il suo numero di serie. */
    private void addNfc() {
        String name = s(R.string.nfc_title);
        String state = s(R.string.nfc_tracker_hint);
        host.root().addView(host.rows().row(
            ui.badge(R.drawable.ic_tag, Ui.BRAND, Ui.BRAND_TINT, 48, ""),
            host.rows().texts(name, state, ""), name, name + ", " + state,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openNfc();
                }
            }, null), ui.below(10));
    }

    private TextView heading(String text) {
        TextView view = ui.label(text, 16, Ui.SOFT, true);
        host.root().addView(view, ui.below(22));
        return view;
    }

    /** «Sono in un altro posto», con ciò che fa adesso. */
    private void addMoved(long lastSearch) {
        String state = s(R.string.radio_moved_hint);
        if (markedAt > lastSearch) {
            state = s(R.string.radio_moved_marked);
        }
        String name = s(R.string.tracker_moved);
        host.root().addView(host.rows().row(
            ui.badge(R.drawable.ic_move, Ui.BRAND, Ui.BRAND_TINT, 48, ""),
            host.rows().texts(name, state, ""), name, name + ", " + state,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.markMoved(host);
                    markedAt = System.currentTimeMillis();
                    host.render();
                }
            }, null), ui.below(22));
    }

    // ---------------------------------------------------------------- elenco

    private static boolean isFollowing(RadioRules.Sighting sighting) {
        return RadioRules.TrackerLog.isFollowing(sighting);
    }

    /** Unisce l'ultima ricerca e ciò che si sente adesso, e tiene fermo l'ordine. */
    private void update() {
        long now = SystemClock.elapsedRealtime();
        if (now - touched > BluetoothPages.CLOSED_MS) {
            lookOrder.clear();
            restOrder.clear();
            lastDevice.clear();
            heardAt.clear();
            sortedAt = -BluetoothPages.REORDER_MS;
        }
        touched = now;
        Map<String, Item> fresh = new LinkedHashMap<String, Item>();
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null && outcome.input != null && outcome.input.bluetooth != null) {
            for (Verdict.Finding finding : outcome.verdict.findings) {
                if (Section.of(finding) == Section.TRACKERS) {
                    Item item = new Item();
                    item.key = finding.key;
                    item.finding = finding;
                    fresh.put(item.key, item);
                }
            }
        }
        List<RadioRules.BleDevice> devices = host.signals().devices();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (Section.of(device) == Section.TRACKERS) {
                    lastDevice.put("ble:" + device.address, device);
                    heardAt.put("ble:" + device.address, now);
                }
            }
        }
        Iterator<Map.Entry<String, Long>> times = heardAt.entrySet().iterator();
        while (times.hasNext()) {
            Map.Entry<String, Long> entry = times.next();
            if (now - entry.getValue() > BluetoothPages.GONE_MS) {
                lastDevice.remove(entry.getKey());
                times.remove();
            }
        }
        for (Map.Entry<String, RadioRules.BleDevice> entry : lastDevice.entrySet()) {
            Item item = fresh.get(entry.getKey());
            if (item == null) {
                item = new Item();
                item.key = entry.getKey();
                fresh.put(item.key, item);
            }
            item.device = entry.getValue();
            item.heardNow = heardAt.get(entry.getKey()) == now;
        }
        for (Item item : fresh.values()) {
            judge(item);
        }
        items = fresh;
        arrange();
        if (now - sortedAt >= BluetoothPages.REORDER_MS
                && !host.touchedWithin(BluetoothPages.HOLD_MS)) {
            sortedAt = now;
            byNearness(lookOrder);
            byNearness(restOrder);
        }
        show();
    }

    /** Se potrebbe seguire, e se va guardato. */
    private void judge(Item item) {
        item.sighting = log.get(item.key.substring(4));
        if (item.sighting == null && outcomeLog() != null) {
            item.sighting = outcomeLog().get(item.key.substring(4));
        }
        item.following = isFollowing(item.sighting);
        // L'esito sa anche quanto si è spostato con il telefono, per il GPS
        if (item.finding != null && item.finding.travelled > 0) {
            item.following = true;
        }
        item.lingering = RadioRules.TrackerLog.isLingering(item.sighting);
        if (item.finding != null) {
            item.look = item.finding.isActive();
        } else {
            item.look = !trusted.contains(item.key) && (item.following || item.lingering
                || ownerOf(item) == RadioRules.OwnerState.SEPARATED);
        }
    }

    private static RadioRules.TrackerLog outcomeLog() {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null || outcome.input == null) {
            return null;
        }
        return outcome.input.trackerLog;
    }

    private static RadioRules.OwnerState ownerOf(Item item) {
        if (item.device != null && item.device.tracker != null) {
            return item.device.tracker.state;
        }
        if (item.sighting != null) {
            return item.sighting.state;
        }
        return RadioRules.OwnerState.UNKNOWN;
    }

    private static String typeOf(Item item) {
        if (item.device != null && item.device.tracker != null) {
            return item.device.tracker.type;
        }
        if (item.sighting != null) {
            return item.sighting.type;
        }
        return item.finding.name;
    }

    /**
     * Fra un riordino e l'altro chi c'era resta al suo posto; i nuovi vanno in fondo al loro
     * gruppo, i più gravi prima.
     */
    private void arrange() {
        lookOrder.retainAll(items.keySet());
        restOrder.retainAll(items.keySet());
        List<Item> newcomers = new ArrayList<Item>();
        for (Item item : items.values()) {
            if (item.look && restOrder.remove(item.key)) {
                lookOrder.add(item.key);
            } else if (!item.look && lookOrder.remove(item.key)) {
                restOrder.add(item.key);
            } else if (!lookOrder.contains(item.key) && !restOrder.contains(item.key)) {
                newcomers.add(item);
            }
        }
        Collections.sort(newcomers, new Comparator<Item>() {
            @Override
            public int compare(Item first, Item second) {
                int byFollowing = Boolean.compare(second.following, first.following);
                if (byFollowing != 0) {
                    return byFollowing;
                }
                int byHeard = Boolean.compare(second.heardNow, first.heardNow);
                if (byHeard != 0) {
                    return byHeard;
                }
                return Integer.compare(rssiOf(second), rssiOf(first));
            }
        });
        for (Item item : newcomers) {
            if (item.look) {
                lookOrder.add(item.key);
            } else {
                restOrder.add(item.key);
            }
        }
    }

    /** Prima chi si sente, dal più vicino; poi chi tace, dall'ultimo segnale più forte. */
    private void byNearness(List<String> keys) {
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String first, String second) {
                Item one = items.get(first);
                Item other = items.get(second);
                if (one.heardNow != other.heardNow) {
                    return Boolean.compare(other.heardNow, one.heardNow);
                }
                return Integer.compare(rssiOf(other), rssiOf(one));
            }
        });
    }

    private static int rssiOf(Item item) {
        if (item.device != null) {
            return item.device.rssi;
        }
        return Radar.UNHEARD;
    }

    private void show() {
        BluetoothPages.Shelf.Maker maker = new BluetoothPages.Shelf.Maker() {
            @Override
            public View row(String key) {
                return rowOf(items.get(key));
            }
        };
        lookShelf.show(lookOrder, looksOf(lookOrder), maker);
        restShelf.show(restOrder, looksOf(restOrder), maker);
        lookHeading.setVisibility(BluetoothPages.visible(!lookOrder.isEmpty()));
        restHeading.setText(s(R.string.radio_tracker_others));
        if (lookOrder.isEmpty()) {
            restHeading.setText(s(R.string.radio_tracker_heard));
        }
        restHeading.setVisibility(BluetoothPages.visible(!restOrder.isEmpty()));
        sameNote.setVisibility(BluetoothPages.visible(maybeSame()));
        String text = "";
        if (items.isEmpty()) {
            text = s(R.string.radio_none_now);
            Inspector.Outcome outcome = Inspector.getLastOutcome();
            if (outcome != null && outcome.input != null && outcome.input.bluetooth != null) {
                text = s(R.string.radio_none_search, moment(outcome.time));
            }
            if (blocked && text.equals(s(R.string.radio_none_now))) {
                // Senza ascolto il silenzio non vuol dire nulla: lo dicono le schede sopra
                text = "";
            }
        }
        note.setText(text);
        note.setVisibility(BluetoothPages.visible(!text.isEmpty()));
    }

    /**
     * Vero se uno dell'ultima ricerca tace e uno dello stesso tipo si sente con un altro
     * indirizzo: può essere lo stesso tracker, e non lo so.
     */
    private boolean maybeSame() {
        for (Item old : items.values()) {
            if (old.finding == null || old.heardNow) {
                continue;
            }
            for (Item live : items.values()) {
                if (live.finding == null && live.heardNow && typeOf(live).equals(typeOf(old))) {
                    return true;
                }
            }
        }
        return false;
    }

    private String moment(long time) {
        return Times.moment(time, System.currentTimeMillis(), ZoneId.systemDefault(), ui.lang);
    }

    private List<String> looksOf(List<String> keys) {
        List<String> looks = new ArrayList<String>();
        for (String key : keys) {
            Item item = items.get(key);
            looks.add(nameOf(item) + "|" + stateOf(item) + "|" + technicalOf(item) + "|"
                + item.heardNow + "|" + item.look + "|" + (item.finding != null) + "|"
                + Rows.attemptLook(key));
        }
        return looks;
    }

    private String nameOf(Item item) {
        if (item.finding != null) {
            return item.finding.name;
        }
        return item.device.title(ui.lang);
    }

    private String technicalOf(Item item) {
        if (!host.isTechnical()) {
            return "";
        }
        if (item.device != null && item.heardNow) {
            return Verdict.bleLine(item.device, ui.lang);
        }
        if (item.finding != null) {
            return item.finding.technical;
        }
        return Verdict.bleLine(item.device, ui.lang);
    }

    /** Se potrebbe seguire, che cos'è per il suo proprietario, quanto è vicino o quando. */
    private String stateOf(Item item) {
        List<String> parts = new ArrayList<String>();
        if (item.following && item.finding != null && item.finding.travelled > 0) {
            parts.add(s(R.string.radio_far, Trail.km(item.finding.travelled, ui.lang)));
        } else if (item.following && item.sighting != null) {
            parts.add(s(R.string.radio_places, item.sighting.places.size()));
        } else if (item.lingering) {
            parts.add(s(R.string.radio_staying, Times.duration(
                item.sighting.lastSeen - item.sighting.firstSeen, ui.lang)));
        }
        RadioRules.OwnerState owner = ownerOf(item);
        String where = "";
        if (item.heardNow) {
            where = RadioRules.nearnessShort(item.device.rssi, ui.lang);
        } else if (item.device != null) {
            where = s(R.string.radio_quiet);
        } else if (item.sighting != null) {
            where = s(R.string.radio_heard_at, moment(item.sighting.lastSeen));
        } else {
            where = s(R.string.radio_heard_at, moment(outcomeTime));
        }
        String relation = s(R.string.radio_owner_unknown);
        if (owner == RadioRules.OwnerState.SEPARATED) {
            relation = s(R.string.radio_owner_away);
        } else if (owner == RadioRules.OwnerState.NEAR_OWNER) {
            relation = s(R.string.radio_owner_near);
        }
        if (!relation.equals(where)) {
            parts.add(relation);
        }
        parts.add(where);
        StringBuilder text = new StringBuilder();
        for (String part : parts) {
            if (text.length() > 0) {
                text.append(" · ");
            }
            text.append(part);
        }
        return text.toString();
    }

    private View rowOf(final Item item) {
        String name = nameOf(item);
        String state = stateOf(item);
        View badge = null;
        if (item.finding != null) {
            badge = ui.badge(item.finding, 48);
        } else {
            Waves.Tone tone = Waves.Tone.NORMAL;
            if (trusted.contains(item.key)) {
                tone = Waves.Tone.OWN;
            } else if (item.following) {
                tone = Waves.Tone.ALERT;
            } else if (item.look) {
                tone = Waves.Tone.WARN;
            }
            badge = BluetoothPages.badgeOf(ui, tone, RadioRules.symbolOf(item.device), 48);
        }
        View.OnClickListener locate = null;
        if (item.heardNow) {
            locate = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    locate(item);
                }
            };
        }
        View.OnClickListener open = host.rows().opener(item.key);
        if (item.finding != null) {
            open = host.rows().opener(item.finding.key);
        }
        View row = host.rows().row(badge,
            host.rows().texts(name, state, technicalOf(item), host.rows().attempt(item.key)),
            name, host.rows().saidOf(name, state, item.key), open, locate);
        host.rows().markAttempt(row, item.key);
        if (item.device != null && !item.heardNow) {
            row.setAlpha(BluetoothPages.QUIET_ALPHA);
        }
        return row;
    }

    private void locate(Item item) {
        if (item.finding != null) {
            host.openLocate(item.finding);
            return;
        }
        host.openLocate(Radar.of(Waves.of(item.device, ui.lang), ui.lang));
    }
}
