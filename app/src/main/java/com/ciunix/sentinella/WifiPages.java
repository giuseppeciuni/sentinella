package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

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
    private final WavePanel waves;
    private int tab = TAB_ONLINE;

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
        waves = new WavePanel(host, ui, false);
    }

    /** Le reti sentite adesso, le sospette per prime. */
    private List<Radar.Blip> networks() {
        List<Waves.Wave> heard = new ArrayList<Waves.Wave>();
        if (host.signals().networks() != null) {
            for (RadioRules.WifiNet net : host.signals().networks()) {
                heard.add(Waves.of(net, ui.lang));
            }
        }
        Waves.sort(heard);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (Waves.Wave wave : heard) {
            blips.add(Radar.of(wave, ui.lang));
        }
        return blips;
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
        if (tab == TAB_ONLINE) {
            online.addTo(host.root());
            devices.renderOnline();
        } else if (tab == TAB_NEARBY) {
            host.addListeningFixes();
            nearby.addTo(host.root());
            waves.addTo(host.root());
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
            waves.refresh();
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }
}
