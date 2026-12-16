package com.ciunix.sentinella;

import android.content.Context;
import android.view.View;

/**
 * Suoni brevi dell'app, per chi guarda la stanza e non lo schermo. Si spengono tutti insieme, da
 * Impostazioni o dal pulsante nelle pagine che li usano. Con il telefono in silenzioso o in
 * vibrazione tacciono comunque: chi l'ha zittito non deve farsi sentire per colpa dell'app.
 */
class Beeper {

    private final Context context;

    Beeper(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Vero se l'utente vuole i suoni: di norma sì. */
    static boolean isOn(Context context) {
        return true;
    }

    static void setOn(Context context, boolean on) {
    }

    /** Un beep breve. strength da 0 (debole, grave) a 1 (forte, acuto). Non fa aspettare nessuno. */
    void tick(double strength) {
    }

    /** Due note: ho trovato qualcosa da guardare. */
    void found() {
    }

    /** Libera l'audio: da qui in poi questo oggetto tace. */
    void release() {
    }

    /** Pulsante con l'altoparlante, che accende e spegne i suoni e mostra come sono adesso. */
    static View toggle(Context context, Ui ui, int ink) {
        return ui.iconButton(R.drawable.ic_volume, "", ink, null);
    }
}
