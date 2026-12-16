package com.ciunix.sentinella;

import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** La sezione Bluetooth: gli apparecchi nei paraggi che non sono tracker. */
class BluetoothPages implements Signals.Listener {

    private static final long REBUILD_MS = 4000L;

    private final MainActivity host;
    private final Ui ui;
    private final RadarPanel radar;
    private LinearLayout listBox;
    private long listTime = 0;

    BluetoothPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        radar = new RadarPanel(host, ui, new RadarPanel.Source() {
            @Override
            public List<Radar.Blip> blips() {
                return heard();
            }
        });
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
            blips.add(Radar.of(wave, ui.lang));
        }
        return blips;
    }

    void render() {
        host.addListeningFixes();
        radar.addTo(host.root());
        listBox = ui.column();
        host.root().addView(listBox, ui.below(0));
        fillList();
    }

    private void fillList() {
        listTime = android.os.SystemClock.elapsedRealtime();
        listBox.removeAllViews();
        for (Radar.Blip blip : heard()) {
            listBox.addView(host.rows().of(blip), ui.below(10));
        }
    }

    @Override
    public void onSignals() {
        radar.refresh();
        // Rifare l'elenco a ogni lettura farebbe scappare le righe da sotto il dito
        if (android.os.SystemClock.elapsedRealtime() - listTime > REBUILD_MS) {
            fillList();
        }
    }

    @Override
    public void onReading(int rssi, long taken) {
    }
}
