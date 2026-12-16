package com.ciunix.sentinella;

/**
 * Scheda tecnica di una rete Wi-Fi vicina: ciò che il suo punto di accesso dichiara.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class WifiFacts {

    private WifiFacts() {
    }

    public static Facts of(RadioRules.WifiNet net, Lang lang) {
        Facts facts = new Facts();
        facts.group("Wi-Fi").add("BSSID", net.bssid)
            .add(lang.pick("Segnale", "Signal"), net.rssi + " dBm");
        return facts;
    }
}
