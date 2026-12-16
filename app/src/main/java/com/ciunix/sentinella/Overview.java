package com.ciunix.sentinella;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Che cosa c'è da guardare, sezione per sezione. I dispositivi vengono dal censimento, quindi
 * si vedono anche prima di un nuovo controllo; reti, rischi e tracker dall'ultimo controllo.
 * Da qui viene anche il radar piccolo del Controllo: tutto ciò che l'ultimo controllo ha visto.
 */
class Overview {

    /** Punti sul radar piccolo: oltre non si distinguono più, ma chi va guardato c'è sempre. */
    private static final int MOST_BLIPS = 16;

    private final List<Verdict.Finding> watch = new ArrayList<Verdict.Finding>();
    private final List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
    /** Sezione dei punti che non hanno una scheda: toccandoli si apre la sezione. */
    private final Map<String, Section> places = new HashMap<String, Section>();
    /** Dispositivi in rete secondo il censimento, -1 se non c'è una rete da mostrare. */
    private int online = -1;

    static Overview of(Context context, Lang lang) {
        Overview overview = new Overview();
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        List<RadioRules.WifiNet> networks = null;
        List<RadioRules.BleDevice> devices = null;
        if (outcome != null) {
            networks = outcome.input.networks;
            devices = outcome.input.bluetooth;
        }
        List<Radar.Blip> found = new ArrayList<Radar.Blip>();
        Set<String> heard = new HashSet<String>();
        Census.Net net = Inspector.shownNet(context);
        if (net != null) {
            overview.online = 0;
            Census census = Inspector.census(context);
            List<NetworkScanner.Device> others = new ArrayList<NetworkScanner.Device>();
            for (Census.Entry entry : census.entries(net)) {
                others.add(entry.device);
            }
            for (Census.Entry entry : census.entries(net)) {
                if (census.stateOf(net, entry) != Census.State.OFFLINE) {
                    Verdict.Finding finding = Verdict.describe(entry.device, entry.key,
                        census.knownFor(entry.key), lang);
                    overview.add(finding);
                    overview.online = overview.online + 1;
                    found.add(overview.deviceBlip(finding, others, networks, devices,
                        heard));
                }
            }
        }
        if (outcome != null) {
            Map<String, Verdict.Finding> signals = new HashMap<String, Verdict.Finding>();
            for (Verdict.Finding finding : outcome.verdict.findings) {
                if (finding.source != Verdict.Source.DEVICE) {
                    overview.add(finding);
                    if (!finding.signal.isEmpty() && finding.isActive()) {
                        signals.put(finding.signal, finding);
                    }
                }
            }
            if (networks != null) {
                for (RadioRules.WifiNet item : networks) {
                    overview.addWave(found, Waves.of(item, lang), signals, heard, Section.WIFI,
                        lang);
                }
            }
            if (devices != null) {
                for (RadioRules.BleDevice item : devices) {
                    overview.addWave(found, Waves.of(item, lang), signals, heard,
                        Section.of(item), lang);
                }
            }
        }
        Collections.sort(overview.watch, new Comparator<Verdict.Finding>() {
            @Override
            public int compare(Verdict.Finding first, Verdict.Finding second) {
                return Boolean.compare(second.level == Verdict.Level.ALERT,
                    first.level == Verdict.Level.ALERT);
            }
        });
        overview.keepMost(found);
        return overview;
    }

    private void add(Verdict.Finding finding) {
        if (finding.isActive()) {
            watch.add(finding);
        }
    }

    /**
     * Un dispositivo di rete: il telefono non lo sente, sta sul bordo, a meno che lo stesso
     * apparecchio abbia trasmesso un segnale suo nell'ultimo controllo. Quel segnale allora non
     * compare una seconda volta.
     */
    private Radar.Blip deviceBlip(Verdict.Finding finding, List<NetworkScanner.Device> others,
                                  List<RadioRules.WifiNet> networks,
                                  List<RadioRules.BleDevice> devices, Set<String> heard) {
        int rssi = Radar.UNHEARD;
        SameDevice.Match match = SameDevice.find(finding.device, others, networks, devices);
        if (match != null) {
            rssi = rssiOf(match.signal, networks, devices);
            if (rssi != Radar.UNHEARD) {
                heard.add(match.signal);
            }
        }
        return Radar.of(finding, rssi);
    }

    private static int rssiOf(String signal, List<RadioRules.WifiNet> networks,
                              List<RadioRules.BleDevice> devices) {
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                if (signal.equals("wifi:" + net.bssid)) {
                    return net.rssi;
                }
            }
        }
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (signal.equals("ble:" + device.address)) {
                    return device.rssi;
                }
            }
        }
        return Radar.UNHEARD;
    }

    private void addWave(List<Radar.Blip> found, Waves.Wave wave,
                         Map<String, Verdict.Finding> signals, Set<String> heard,
                         Section section, Lang lang) {
        if (heard.contains(wave.key)) {
            return;
        }
        Radar.Blip blip = Radar.of(wave, lang);
        Verdict.Finding finding = signals.get(wave.key);
        if (finding != null) {
            // Il colore deve dire la stessa cosa della scheda che si apre toccandolo
            blip = Radar.of(finding, wave.rssi);
            blip.key = wave.key;
        }
        places.put(blip.key, section);
        found.add(blip);
    }

    /** Prima chi va guardato, poi i più vicini; i lontani in più restano nelle sezioni. */
    private void keepMost(List<Radar.Blip> found) {
        List<Radar.Blip> sorted = new ArrayList<Radar.Blip>(found);
        Collections.sort(sorted, new Comparator<Radar.Blip>() {
            @Override
            public int compare(Radar.Blip first, Radar.Blip second) {
                int gravity = Integer.compare(rank(first), rank(second));
                if (gravity != 0) {
                    return gravity;
                }
                return Integer.compare(second.rssi, first.rssi);
            }
        });
        Set<Radar.Blip> kept = new HashSet<Radar.Blip>(
            sorted.subList(0, Math.min(MOST_BLIPS, sorted.size())));
        // Nell'ordine di arrivo: il posto di ognuno sul cerchio non salta da un controllo all'altro
        for (Radar.Blip blip : found) {
            if (kept.contains(blip)) {
                blips.add(blip);
            }
        }
    }

    private static int rank(Radar.Blip blip) {
        if (blip.tone == Waves.Tone.ALERT) {
            return 0;
        }
        if (blip.tone == Waves.Tone.WARN) {
            return 1;
        }
        return 2;
    }

    /** Le cose da guardare in una sezione, le più gravi per prime. */
    List<Verdict.Finding> watch(Section section) {
        List<Verdict.Finding> found = new ArrayList<Verdict.Finding>();
        for (Verdict.Finding finding : watch) {
            if (Section.of(finding) == section) {
                found.add(finding);
            }
        }
        return found;
    }

    /** Colore del numero di una sezione: rosso se c'è almeno un sospetto, ambra altrimenti. */
    int ink(Section section) {
        for (Verdict.Finding finding : watch(section)) {
            if (finding.level == Verdict.Level.ALERT) {
                return Ui.ALERT;
            }
        }
        return Ui.WARN;
    }

    /** Ciò che l'ultimo controllo e il censimento hanno visto, per il radar del Controllo. */
    List<Radar.Blip> blips() {
        return blips;
    }

    /** La sezione di un punto del radar senza scheda. */
    Section sectionOf(Radar.Blip blip) {
        Section section = places.get(blip.key);
        if (section == null) {
            return Section.WIFI;
        }
        return section;
    }

    /** Dispositivi in rete adesso secondo il censimento, -1 se non c'è una rete da mostrare. */
    int online() {
        return online;
    }
}
