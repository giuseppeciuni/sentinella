package com.ciunix.sentinella;

/**
 * Le sezioni dell'app. Ogni cosa trovata sta in una sezione e una soltanto: così i numeri nella
 * barra laterale non contano due volte la stessa cosa.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public enum Section {
    CHECK, WIFI, BLUETOOTH, TRACKERS, ROOM, GUIDE;

    /** Sezione di una cosa trovata da un controllo. */
    public static Section of(Verdict.Finding finding) {
        if (finding.source != Verdict.Source.BLUETOOTH) {
            return WIFI;
        }
        // Fra i Bluetooth si segnalano solo i tracker e chi ha un nome da telecamera
        if (finding.symbol == Symbol.MINI_CAMERA) {
            return BLUETOOTH;
        }
        return TRACKERS;
    }

    /** Sezione di un apparecchio Bluetooth sentito dal vivo. */
    public static Section of(RadioRules.BleDevice device) {
        if (device.tracker != null) {
            return TRACKERS;
        }
        return BLUETOOTH;
    }
}
