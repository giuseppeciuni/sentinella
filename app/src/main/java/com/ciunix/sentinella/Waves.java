package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Conti per il grafico a onde. Ogni segnale è una parabola con la concavità verso il basso:
 * più il segnale è forte, più il vertice è alto.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Waves {

    /** Segnali agli estremi del grafico, in dBm. */
    public static final int WEAKEST = -100;
    public static final int STRONGEST = -30;

    /** Che peso dare a un'onda: serve a scegliere il colore. */
    public enum Tone { NORMAL, OWN, WARN, ALERT }

    /** Parte del grafico: una banda Wi-Fi oppure il Bluetooth. */
    public enum Band {
        WIFI_2("2,4 GHz"), WIFI_5("5 GHz"), WIFI_6("6 GHz"), BLUETOOTH("Bluetooth");

        public final String label;

        Band(String label) {
            this.label = label;
        }
    }

    /** Un segnale da disegnare. */
    public static class Wave {
        /** Chiave stabile: "wifi:BSSID" oppure "ble:indirizzo". */
        public String key = "";
        public String label = "";
        public String technical = "";
        public Symbol symbol = Symbol.UNKNOWN;
        public Tone tone = Tone.NORMAL;
        public int rssi = WEAKEST;
        public Band band = Band.BLUETOOTH;
        /** Centro e larghezza della banda occupata, in MHz; zero per il Bluetooth. */
        public double center = 0;
        public double width = 0;
    }

    /** Tacca dell'asse: numero del canale e posizione da 0 a 1. */
    public static class Tick {
        public final int channel;
        public final double position;

        Tick(int channel, double position) {
            this.channel = channel;
            this.position = position;
        }
    }

    /** Asse delle frequenze: i tratti usati uno accanto all'altro, senza i vuoti in mezzo. */
    public static class Axis {
        private final List<double[]> parts = new ArrayList<double[]>();
        public final List<Tick> ticks = new ArrayList<Tick>();

        private double length() {
            double total = 0;
            for (double[] part : parts) {
                total = total + part[1] - part[0];
            }
            return total;
        }

        /** Posizione da 0 a 1 di una frequenza in MHz. */
        public double position(double frequency) {
            double before = 0;
            for (double[] part : parts) {
                if (frequency <= part[1]) {
                    return (before + Math.max(0, frequency - part[0])) / length();
                }
                before = before + part[1] - part[0];
            }
            return 1;
        }

        /** Quanto vale sull'asse una larghezza in MHz. */
        public double span(double megahertz) {
            return megahertz / length();
        }
    }

    // Tratti della banda dei 5 GHz usati dal Wi-Fi: in mezzo ci sono buchi senza canali
    private static final double[][] PARTS_5 = {{5160, 5340}, {5480, 5735}, {5735, 5895}};
    private static final int[][] CHANNELS_5 = {
        {36, 44, 52, 60}, {100, 108, 116, 124, 132, 140}, {149, 157, 165, 173}
    };

    /** Altezza dell'onda, da 0 a 1. Mai zero: un segnale debole c'è comunque. */
    public static double height(double rssi) {
        double value = (rssi - WEAKEST) / (STRONGEST - WEAKEST);
        return Math.max(0.05, Math.min(1.0, value));
    }

    /** Altezza della parabola nel punto x, zero fuori dalla sua base. */
    public static double parabola(double x, double center, double halfWidth, double peak) {
        double offset = (x - center) / halfWidth;
        return Math.max(0, peak * (1 - offset * offset));
    }

    public static Band bandOf(RadioRules.WifiNet net) {
        if (net.frequency < 3000) {
            return Band.WIFI_2;
        }
        if (net.frequency < 5955) {
            return Band.WIFI_5;
        }
        return Band.WIFI_6;
    }

    /** Asse per le onde di una banda Wi-Fi: mostra solo i tratti in cui c'è qualcosa. */
    public static Axis axisFor(Band band, List<Wave> waves) {
        Axis axis = new Axis();
        if (band == Band.WIFI_5) {
            for (int index = 0; index < PARTS_5.length; index++) {
                if (anyInside(waves, PARTS_5[index])) {
                    axis.parts.add(PARTS_5[index]);
                }
            }
            if (axis.parts.isEmpty()) {
                axis.parts.add(PARTS_5[0]);
            }
            for (int index = 0; index < PARTS_5.length; index++) {
                if (axis.parts.contains(PARTS_5[index])) {
                    for (int channel : CHANNELS_5[index]) {
                        addTick(axis, channel, 5000 + channel * 5);
                    }
                }
            }
        } else if (band == Band.WIFI_6) {
            double low = 7125;
            double high = 5945;
            for (Wave wave : waves) {
                low = Math.min(low, wave.center - wave.width / 2 - 20);
                high = Math.max(high, wave.center + wave.width / 2 + 20);
            }
            if (high - low < 200) {
                high = low + 200;
            }
            axis.parts.add(new double[] {low, high});
            int step = (int) Math.ceil((high - low) / 5 / 6 / 4) * 4;
            for (int channel = 1; channel <= 233; channel = channel + step) {
                double frequency = 5950 + channel * 5;
                if (frequency >= low && frequency <= high) {
                    addTick(axis, channel, frequency);
                }
            }
        } else {
            axis.parts.add(new double[] {2398, 2486});
            for (int channel = 1; channel <= 13; channel = channel + 2) {
                addTick(axis, channel, 2407 + channel * 5);
            }
        }
        return axis;
    }

    private static boolean anyInside(List<Wave> waves, double[] part) {
        for (Wave wave : waves) {
            if (wave.center >= part[0] && wave.center < part[1]) {
                return true;
            }
        }
        return false;
    }

    private static void addTick(Axis axis, int channel, double frequency) {
        axis.ticks.add(new Tick(channel, axis.position(frequency)));
    }

    // ---------------------------------------------------------------- dai segnali alle onde

    public static Wave of(RadioRules.WifiNet net, Lang lang) {
        Wave wave = new Wave();
        wave.key = "wifi:" + net.bssid;
        wave.label = Verdict.wifiName(net, lang);
        wave.technical = Verdict.wifiLine(net, lang);
        wave.symbol = RadioRules.symbolOf(net);
        wave.rssi = net.rssi;
        wave.band = bandOf(net);
        wave.center = net.middle();
        wave.width = net.width;
        // Un nome o una marca sono un indizio, non una prova: ambra, come nell'esito (Verdict)
        if (net.cameraReason != null || net.twinReason != null) {
            wave.tone = Tone.WARN;
        } else if (net.connected) {
            wave.tone = Tone.OWN;
        }
        return wave;
    }

    public static Wave of(RadioRules.BleDevice device, Lang lang) {
        Wave wave = new Wave();
        wave.key = "ble:" + device.address;
        wave.label = device.title(lang);
        wave.technical = Verdict.bleLine(device, lang);
        wave.symbol = RadioRules.symbolOf(device);
        wave.rssi = device.rssi;
        boolean away = device.tracker != null
            && device.tracker.state == RadioRules.OwnerState.SEPARATED;
        if (device.nameReason != null || away) {
            wave.tone = Tone.WARN;
        }
        return wave;
    }

    /** Prima le onde sospette, poi le più alte: la più importante è sempre la prima. */
    public static void sort(List<Wave> waves) {
        Collections.sort(waves, new Comparator<Wave>() {
            @Override
            public int compare(Wave first, Wave second) {
                int byTone = Boolean.compare(isFlagged(second), isFlagged(first));
                if (byTone != 0) {
                    return byTone;
                }
                return Integer.compare(second.rssi, first.rssi);
            }
        });
    }

    public static boolean isFlagged(Wave wave) {
        return wave.tone == Tone.ALERT || wave.tone == Tone.WARN;
    }

    /**
     * Onda toccata: quella col vertice più vicino al dito. Le coordinate sono tutte in pixel;
     * restituisce -1 se il dito è lontano da tutte.
     */
    public static int pick(double x, double y, double[] peakX, double[] peakY, double reach) {
        int best = -1;
        double bestDistance = 0;
        for (int index = 0; index < peakX.length; index++) {
            double across = Math.abs(x - peakX[index]);
            // In orizzontale conta il doppio: sotto un vertice si tocca comunque la sua onda
            double distance = across * 2 + Math.abs(y - peakY[index]);
            if (across <= reach && (best < 0 || distance < bestDistance)) {
                best = index;
                bestDistance = distance;
            }
        }
        return best;
    }
}
