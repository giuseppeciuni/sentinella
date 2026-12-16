package com.ciunix.sentinella;

import java.util.List;

/**
 * Il radar di una sezione: chi c'è e quanto è vicino. Al centro c'è chi tiene il telefono; la
 * distanza dal centro è la forza del segnale. La direzione non si conosce finché non ci si gira,
 * quindi la posizione lungo un cerchio non vuol dire nulla: serve solo a non sovrapporre i punti.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Radar {

    /** Al posto della forza del segnale, per chi il telefono non può sentire. */
    public static final int UNHEARD = -1000;

    /** Una cosa sul radar. */
    public static class Blip {
        /** Chiave stabile: "wifi:BSSID", "ble:indirizzo" oppure la chiave del censimento. */
        public String key = "";
        public String label = "";
        /** Che cos'è, in due parole. */
        public String about = "";
        public String technical = "";
        public Symbol symbol = Symbol.UNKNOWN;
        public Waves.Tone tone = Waves.Tone.NORMAL;
        /** Forza del segnale in dBm, oppure UNHEARD. */
        public int rssi = UNHEARD;
        /** La voce dell'ultimo controllo o del censimento, oppure null: ha una scheda da aprire. */
        public Verdict.Finding finding = null;

        // Li calcola place(): angolo in radianti e distanza dal centro, da 0 a 1 (1 è il bordo)
        public double angle = 0;
        public double distance = 1;
    }

    /** Un segnale sentito dal vivo. */
    public static Blip of(Waves.Wave wave, Lang lang) {
        Blip blip = new Blip();
        blip.key = wave.key;
        blip.label = wave.label;
        if (!wave.symbol.label(lang).equals(wave.label)) {
            blip.about = wave.symbol.label(lang);
        }
        blip.technical = wave.technical;
        blip.symbol = wave.symbol;
        blip.tone = wave.tone;
        blip.rssi = wave.rssi;
        return blip;
    }

    /** Una voce con la sua scheda; rssi è UNHEARD se il telefono non può sentirla. */
    public static Blip of(Verdict.Finding finding, int rssi) {
        Blip blip = new Blip();
        blip.key = finding.key;
        blip.label = finding.name;
        blip.about = finding.type;
        blip.technical = finding.technical;
        blip.symbol = finding.symbol;
        blip.rssi = rssi;
        blip.finding = finding;
        if (finding.isActive() && finding.level == Verdict.Level.ALERT) {
            blip.tone = Waves.Tone.ALERT;
        } else if (finding.isActive()) {
            blip.tone = Waves.Tone.WARN;
        } else if (finding.trusted) {
            blip.tone = Waves.Tone.OWN;
        }
        return blip;
    }

    /** Assegna a ogni punto il suo posto: prima versione, li distribuisce e basta. */
    public void place(List<Blip> blips) {
        for (int index = 0; index < blips.size(); index++) {
            Blip blip = blips.get(index);
            blip.angle = 2 * Math.PI * index / Math.max(1, blips.size());
            blip.distance = 1;
            if (blip.rssi != UNHEARD) {
                blip.distance = 0.9 - 0.65 * Waves.height(blip.rssi);
            }
        }
    }
}
