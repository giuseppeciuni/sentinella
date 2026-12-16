package com.ciunix.sentinella;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * La sezione Wi-Fi: chi è in rete, le reti vicine, chi va e chi viene. L'elenco dei dispositivi,
 * le loro schede e lo storico li disegna DevicePages.
 */
class WifiPages implements Signals.Listener {

    /** Le tre parti della sezione, nell'ordine in cui compaiono. */
    static final int TAB_ONLINE = 0;
    static final int TAB_NEARBY = 1;
    static final int TAB_MOVEMENTS = 2;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private final RadarPanel online;
    private final RadarPanel nearby;
    private int tab = TAB_ONLINE;

    /** Elenco delle reti vicine: le righe tengono il posto mentre arrivano i segnali. */
    private LinearLayout netList;
    private TextView netAge;
    private TextView netHeading;
    private final List<String> netOrder = new ArrayList<String>();
    private final Map<String, View> netRows = new HashMap<String, View>();
    private final Map<String, String> netShown = new HashMap<String, String>();
    private final Map<String, Radar.Blip> netLast = new HashMap<String, Radar.Blip>();
    /** Reti segnate come proprie o normali: si leggono a ogni render, non a ogni segnale. */
    private Set<String> trusted = new HashSet<String>();

    WifiPages(MainActivity host, Ui ui, DevicePages devices) {
        this.host = host;
        this.ui = ui;
        this.devices = devices;
        online = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return WifiPages.this.devices.blips();
            }
        });
        nearby = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return networks();
            }
        });
        nearby.setWaves(new WavePanel(host, ui, false));
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Chi arriva da una notifica di un dispositivo nuovo deve vedere chi è in rete. */
    void showOnline() {
        tab = TAB_ONLINE;
    }

    /** «Chi va e viene» non ha radar: lì l'ascolto consumerebbe batteria per nessuno. */
    boolean hearsSignals() {
        return tab != TAB_MOVEMENTS;
    }

    void render() {
        String[] names = {host.getString(R.string.wifi_tab_online),
            host.getString(R.string.wifi_tab_nearby), host.getString(R.string.wifi_tab_movements)};
        host.root().addView(ui.segments(null, names, tab, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                tab = index;
                host.render();
            }
        }), ui.below(4));
        netList = null;
        if (tab == TAB_ONLINE) {
            online.addTo(host.root());
            online.setBusy(Inspector.isRunning());
            devices.renderOnline();
        } else if (tab == TAB_NEARBY) {
            host.addListeningFixes();
            nearby.addTo(host.root());
            renderNetworks();
        } else {
            devices.renderMovements();
        }
    }

    @Override
    public void onSignals() {
        if (tab == TAB_ONLINE) {
            online.refresh();
        } else if (tab == TAB_NEARBY) {
            nearby.refresh();
            refreshNetworks(false);
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }

    // ---------------------------------------------------------------- reti vicine

    /** Le reti sentite adesso: prima le sospette, poi le tue, poi le più forti. */
    private List<Radar.Blip> networks() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        List<RadioRules.WifiNet> heard = host.signals().networks();
        if (heard == null) {
            return blips;
        }
        for (RadioRules.WifiNet net : heard) {
            blips.add(blipOf(net));
        }
        Collections.sort(blips, new Comparator<Radar.Blip>() {
            @Override
            public int compare(Radar.Blip first, Radar.Blip second) {
                int byRank = Integer.compare(rank(first), rank(second));
                if (byRank != 0) {
                    return byRank;
                }
                return Integer.compare(second.rssi, first.rssi);
            }
        });
        return blips;
    }

    private static int rank(Radar.Blip blip) {
        if (blip.tone == Waves.Tone.ALERT || blip.tone == Waves.Tone.WARN) {
            return 0;
        }
        if (blip.tone == Waves.Tone.OWN) {
            return 1;
        }
        return 2;
    }

    private Radar.Blip blipOf(RadioRules.WifiNet net) {
        Radar.Blip blip = Radar.of(Waves.of(net, ui.lang), ui.lang);
        blip.finding = findingOf(net);
        boolean accepted = trusted.contains("wifi:" + net.bssid)
            || trusted.contains("twin:" + net.bssid);
        if (accepted) {
            // «È mia» toglie il sospetto: resta il disegno, non il colore
            blip.tone = Waves.Tone.OWN;
            blip.about = s(R.string.wifi_net_yours);
        } else if (net.connected) {
            blip.about = s(R.string.wifi_net_connected);
        }
        return blip;
    }

    /** La voce dell'ultimo controllo per questa rete, se c'è: ha una scheda da aprire. */
    private static Verdict.Finding findingOf(RadioRules.WifiNet net) {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null) {
            return null;
        }
        for (Verdict.Finding finding : outcome.verdict.findings) {
            if (finding.key.equals("wifi:" + net.bssid)
                    || finding.key.equals("twin:" + net.bssid)) {
                return finding;
            }
        }
        return null;
    }

    private void renderNetworks() {
        trusted = Inspector.trustedKeys(host);
        netHeading = ui.label("", 16, Ui.SOFT, true);
        host.root().addView(netHeading, ui.below(22));
        netAge = ui.label("", 14, Ui.SOFT, false);
        netAge.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(netAge, ui.below(2));
        netList = ui.column();
        host.root().addView(netList, ui.below(0));
        refreshNetworks(true);
    }

    /**
     * Aggiorna l'elenco senza farlo scappare da sotto il dito: le reti nuove vanno in fondo,
     * quelle che tacciono restano al loro posto, e si ridisegna solo la riga che è cambiata.
     * L'ordine giusto torna al prossimo render della pagina.
     */
    private void refreshNetworks(boolean fresh) {
        if (netList == null) {
            return;
        }
        if (fresh) {
            netOrder.clear();
            netRows.clear();
            netShown.clear();
            netLast.clear();
            netList.removeAllViews();
        }
        List<Radar.Blip> blips = networks();
        Map<String, Radar.Blip> byKey = new HashMap<String, Radar.Blip>();
        for (Radar.Blip blip : blips) {
            byKey.put(blip.key, blip);
            if (!netOrder.contains(blip.key)) {
                netOrder.add(blip.key);
            }
        }
        for (int index = 0; index < netOrder.size(); index++) {
            String key = netOrder.get(index);
            Radar.Blip blip = byKey.get(key);
            String state = s(R.string.wifi_net_gone);
            if (blip == null) {
                // Tace adesso: la riga resta al suo posto, con lo stato aggiornato
                blip = netLast.get(key);
            } else {
                netLast.put(key, blip);
                state = stateOf(blip);
            }
            String shown = state + "|" + blip.tone + "|" + blip.technical;
            if (shown.equals(netShown.get(key))) {
                continue;
            }
            View row = netRow(blip, state);
            View old = netRows.get(key);
            if (old == null) {
                netList.addView(row, ui.below(10));
            } else {
                int at = netList.indexOfChild(old);
                netList.removeView(old);
                netList.addView(row, at, ui.below(10));
            }
            netRows.put(key, row);
            netShown.put(key, shown);
        }
        netHeading.setText(s(R.string.dev_heading_count, s(R.string.wifi_nearby_heading),
            blips.size()));
        netAge.setText(ageText(blips));
    }

    private String stateOf(Radar.Blip blip) {
        String near = RadioRules.nearnessShort(blip.rssi, ui.lang);
        if (blip.about.isEmpty() || blip.about.equals(blip.label)) {
            return near;
        }
        return blip.about + " · " + near;
    }

    private View netRow(final Radar.Blip blip, String state) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (blip.tone == Waves.Tone.ALERT) {
            ink = Ui.ALERT;
            mark = "!";
        } else if (blip.tone == Waves.Tone.WARN) {
            ink = Ui.WARN;
        } else if (blip.tone == Waves.Tone.OWN) {
            ink = Ui.BRAND;
            mark = Ui.CHECK;
        }
        View badge = ui.badge(Ui.drawableOf(blip.symbol), ink, Ui.tintOf(ink), 48, mark);
        LinearLayout texts = host.rows().texts(blip.label, state, blip.technical);
        View.OnClickListener open = null;
        if (blip.finding != null) {
            open = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openDetail(blip.finding.key);
                }
            };
        }
        return host.rows().row(badge, texts, blip.label, blip.label + ", " + state,
            open, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLocate(blip);
                }
            });
    }

    /** Quanto sono vecchie le letture, in poche parole. */
    private String ageText(List<Radar.Blip> blips) {
        List<RadioRules.WifiNet> heard = host.signals().networks();
        if (!host.signals().hasHeard()) {
            return s(R.string.wave_listening);
        }
        if (heard == null) {
            return s(R.string.wave_no_wifi);
        }
        if (blips.isEmpty()) {
            return s(R.string.wave_no_signal);
        }
        int age = Integer.MAX_VALUE;
        for (RadioRules.WifiNet net : heard) {
            if (!net.connected) {
                age = Math.min(age, net.age);
            }
        }
        if (age == Integer.MAX_VALUE) {
            return "";
        }
        return s(R.string.wifi_nearby_age, age);
    }
}
