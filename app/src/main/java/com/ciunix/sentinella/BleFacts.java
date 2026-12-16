package com.ciunix.sentinella;

/**
 * Scheda tecnica di un apparecchio Bluetooth: il suo annuncio, letto byte per byte.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class BleFacts {

    private BleFacts() {
    }

    public static Facts of(RadioRules.BleDevice device, Lang lang) {
        Facts facts = new Facts();
        facts.group("Bluetooth").add(lang.pick("Indirizzo", "Address"), device.address)
            .add(lang.pick("Segnale", "Signal"), device.rssi + " dBm");
        return facts;
    }
}
