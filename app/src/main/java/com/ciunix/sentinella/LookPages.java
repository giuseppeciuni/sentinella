package com.ciunix.sentinella;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * La sezione Stanza: ciò che si trova solo guardando, perché è spento o registra su una scheda,
 * e il radar di tutto ciò che trasmette abbastanza forte da essere in questa stanza.
 */
class LookPages implements Signals.Listener {

    /** Sopra questa forza un segnale viene probabilmente da questa stanza. */
    private static final int IN_ROOM = -70;

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;

    LookPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        radar = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return inRoom();
            }
        });
    }

    private List<Radar.Blip> inRoom() {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        if (host.signals().networks() != null) {
            for (RadioRules.WifiNet net : host.signals().networks()) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (host.signals().devices() != null) {
            for (RadioRules.BleDevice device : host.signals().devices()) {
                waves.add(Waves.of(device, ui.lang));
            }
        }
        Waves.sort(waves);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (Waves.Wave wave : waves) {
            if (wave.rssi >= IN_ROOM) {
                blips.add(Radar.of(wave, ui.lang));
            }
        }
        return blips;
    }

    void render() {
        host.root().addView(ui.primary(R.drawable.ic_lens, host.getString(R.string.menu_lens),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openLens(false);
                }
            }), ui.below(8));
        host.root().addView(ui.secondary(R.drawable.ic_checklist,
            host.getString(R.string.menu_room), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.open(MainActivity.PAGE_ROOM);
                }
            }), ui.below(8));
        host.addListeningFixes();
        radar.addTo(host.root());
    }

    @Override
    public void onSignals() {
        radar.refresh();
    }

    @Override
    public void onReading(int rssi, long taken) {
    }
}
