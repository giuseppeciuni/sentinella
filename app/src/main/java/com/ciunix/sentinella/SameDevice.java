package com.ciunix.sentinella;

import java.util.List;

/**
 * Il telefono non sente gli apparecchi collegati al router, ma alcuni trasmettono anche un
 * segnale proprio, Bluetooth o Wi-Fi: se si capisce qual è, si possono localizzare.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class SameDevice {

    /** Il segnale di un apparecchio di rete. */
    public static class Match {
        /** Segnale da seguire: "wifi:BSSID" oppure "ble:indirizzo". */
        public final String signal;
        /** Falso se è solo probabile: lo si dice a chi cerca. */
        public final boolean sure;

        Match(String signal, boolean sure) {
            this.signal = signal;
            this.sure = sure;
        }
    }

    private SameDevice() {
    }

    /** Il suo segnale fra quelli sentiti, oppure null. Le liste possono mancare (null). */
    public static Match find(NetworkScanner.Device device, List<RadioRules.WifiNet> networks,
                             List<RadioRules.BleDevice> devices) {
        return null;
    }
}
