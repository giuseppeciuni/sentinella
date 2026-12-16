package com.ciunix.sentinella;

import android.widget.LinearLayout;

/**
 * Le informazioni tecniche di una cosa trovata, tutte e sempre al livello esperto, qualunque sia
 * la grafica scelta: chi apre questa pagina ha chiesto proprio i dati.
 */
class TechPages {

    private final MainActivity host;
    private final Ui ui;
    /** Chiave della cosa: "wifi:BSSID", "ble:indirizzo" o la chiave del censimento. */
    private String key = "";

    TechPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    void setKey(String wanted) {
        key = wanted;
    }

    void render() {
        LinearLayout box = ui.card();
        box.addView(ui.mono(key, 13, Ui.TEXT));
        host.root().addView(box, ui.below(8));
    }
}
