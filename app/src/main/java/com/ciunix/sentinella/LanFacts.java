package com.ciunix.sentinella;

/**
 * Scheda tecnica di un dispositivo della rete: ciò che ha risposto a ogni domanda.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class LanFacts {

    private LanFacts() {
    }

    public static Facts of(NetworkScanner.Device device, Lang lang) {
        Facts facts = new Facts();
        facts.group(lang.pick("Rete", "Network")).add("IP", device.ip).add("MAC", device.mac);
        return facts;
    }
}
