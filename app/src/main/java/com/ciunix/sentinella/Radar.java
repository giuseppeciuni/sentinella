package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Il radar di una sezione: chi c'è e quanto è vicino. Al centro c'è chi tiene il telefono; la
 * distanza dal centro è la forza del segnale, sulle stesse quattro fasce di
 * RadioRules.nearnessShort. La direzione non si conosce finché non ci si gira, quindi la
 * posizione lungo un cerchio non vuol dire nulla: serve solo a non sovrapporre i punti e a
 * lasciarli dove sono, perché una persona deve poterci mettere il dito.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Radar {

    /** Al posto della forza del segnale, per chi il telefono non può sentire. */
    public static final int UNHEARD = -1000;

    /** Fascia del bordo: chi non si sente. Le altre vanno da 0 (a pochi passi) a 3 (lontano). */
    public static final int RIM = 4;

    // Soglie di RadioRules.nearnessShort: la fascia deve dire la stessa cosa delle parole
    private static final int[] TOP = {-30, -55, -70, -85};
    private static final int[] BOTTOM = {-55, -70, -85, -100};

    // Dove stanno i punti di ogni fascia, come frazione del raggio; i cerchi le separano
    private static final double[] INNER = {0.24, 0.47, 0.70, 0.89, 1.0};
    private static final double[] OUTER = {0.33, 0.57, 0.78, 0.92, 1.0};
    private static final double[] RINGS = {0.40, 0.635, 0.845, 1.0};

    // Sotto questi dB lo stesso segnale non si sposta: le misure ballano di 2-3 dB da sole
    private static final int STILL_DB = 3;
    // Chi era un simbolo vale qualche dB in più: altrimenti al limite cambierebbe a ogni lettura
    private static final int KEEP_DB = 4;
    private static final double STEP = Math.PI / 90;
    private static final double GAP = 1.1;
    private static final int MEMORY = 400;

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
        /** Fascia, da 0 a RIM; la calcola place(). */
        public int band = RIM;
        /** Vero se non c'era posto: un puntino piccolo, che non si sceglie. */
        public boolean dot = false;
    }

    /** Ciò che si ricorda di un punto fra una lettura e l'altra. */
    private static class Spot {
        double angle;
        int rssi;
        boolean badge;
    }

    private final Map<String, Spot> spots = new LinkedHashMap<String, Spot>();
    private final List<double[]> keepOut = new ArrayList<double[]>();
    private double badge = 0.28;
    private double dotSize = 0.07;
    private boolean onlyFlagged = false;
    private int dots = 0;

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

    /** Vero per ciò che va guardato: rosso o ambra. */
    public static boolean isFlagged(Blip blip) {
        return blip.tone == Waves.Tone.ALERT || blip.tone == Waves.Tone.WARN;
    }

    /** Fascia di un segnale: 0 a pochi passi, 1 nella stanza, 2 nei paraggi, 3 lontano, RIM. */
    public static int band(int rssi) {
        if (rssi == UNHEARD) {
            return RIM;
        }
        for (int band = 0; band < 3; band++) {
            if (rssi >= BOTTOM[band]) {
                return band;
            }
        }
        return 3;
    }

    /** Il cerchio esterno di una fascia, come frazione del raggio: lì si disegna la linea. */
    public static double ring(int band) {
        return RINGS[Math.min(band, RINGS.length - 1)];
    }

    /** Distanza dal centro, da 0 a 1: la fascia, e dentro la fascia più lontano se più debole. */
    public static double distanceOf(int rssi) {
        int band = band(rssi);
        if (band == RIM) {
            return 1;
        }
        double share = (double) (TOP[band] - rssi) / (TOP[band] - BOTTOM[band]);
        share = Math.max(0, Math.min(1, share));
        return INNER[band] + share * (OUTER[band] - INNER[band]);
    }

    /** Quanto è grande un simbolo: il suo diametro diviso il raggio del radar. */
    public void setBadge(double diameter) {
        badge = diameter;
    }

    /** Quanto è grande un puntino, come setBadge. */
    public void setDot(double diameter) {
        dotSize = diameter;
    }

    /** Vero dove il radar è piccolo: un simbolo solo a ciò che va guardato, il resto puntini. */
    public void setOnlyFlagged(boolean only) {
        onlyFlagged = only;
    }

    /** Un rettangolo dove i simboli non vanno (le scritte dei cerchi), in frazioni del raggio. */
    public void keepOut(double left, double top, double right, double bottom) {
        keepOut.add(new double[] {left, top, right, bottom});
    }

    public void clearKeepOut() {
        keepOut.clear();
    }

    /** Quanti sono diventati puntini nell'ultimo place(). */
    public int dots() {
        return dots;
    }

    /**
     * Assegna a ogni punto fascia, distanza e angolo. Chi c'era già resta dov'era, se non lo
     * occupa qualcuno di più importante; i nuovi vanno nel vuoto più largo della loro fascia.
     * I sospetti si mettono per primi e non diventano mai puntini.
     */
    public void place(List<Blip> blips) {
        dots = 0;
        final Map<Blip, Integer> steady = new HashMap<Blip, Integer>();
        for (Blip blip : blips) {
            int rssi = blip.rssi;
            Spot spot = spots.get(blip.key);
            if (spot != null && rssi != UNHEARD && spot.rssi != UNHEARD
                && band(spot.rssi) == band(rssi) && Math.abs(spot.rssi - rssi) < STILL_DB) {
                rssi = spot.rssi;
            }
            steady.put(blip, rssi);
            blip.band = band(rssi);
            blip.distance = distanceOf(rssi);
            blip.dot = false;
        }
        List<Blip> order = new ArrayList<Blip>(blips);
        Collections.sort(order, new Comparator<Blip>() {
            @Override
            public int compare(Blip first, Blip second) {
                int byTone = Boolean.compare(isFlagged(second), isFlagged(first));
                if (byTone != 0) {
                    return byTone;
                }
                int byStrength = Integer.compare(weight(second, steady.get(second)),
                    weight(first, steady.get(first)));
                if (byStrength != 0) {
                    return byStrength;
                }
                return first.key.compareTo(second.key);
            }
        });
        Map<Blip, Double> wanted = preferred(order);
        // Chi c'era già tiene il suo posto anche contro un nuovo più importante, se c'è spazio
        List<Blip> waiting = new ArrayList<Blip>();
        for (Blip blip : order) {
            if (spots.containsKey(blip.key) && spots.get(blip.key).badge) {
                blip.angle = wanted.get(blip);
                waiting.add(blip);
            }
        }
        List<Blip> placed = new ArrayList<Blip>();
        Set<String> seen = new HashSet<String>();
        boolean[] crowded = new boolean[RIM + 1];
        for (Blip blip : order) {
            double angle = wanted.get(blip);
            waiting.remove(blip);
            Double free = null;
            // In una fascia piena sono puntini tutti i più deboli: lì un simbolo dice più forte
            boolean full = (onlyFlagged || crowded[blip.band]) && !isFlagged(blip);
            if (full) {
                free = null;
            } else if (!spots.containsKey(blip.key)) {
                free = nearestFree(angle, blip.distance, badge, placed, waiting);
            }
            if (free == null && !full) {
                free = nearestFree(angle, blip.distance, badge, placed, null);
            }
            if (free != null) {
                blip.angle = free;
                placed.add(blip);
            } else if (isFlagged(blip)) {
                // Solo con decine di sospetti: meglio un simbolo sopra l'altro che uno perso
                blip.angle = angle;
                placed.add(blip);
            } else {
                blip.dot = true;
                crowded[blip.band] = true;
                dots = dots + 1;
                Double spare = nearestFree(angle, blip.distance, dotSize, placed, null);
                blip.angle = angle;
                if (spare != null) {
                    blip.angle = spare;
                }
            }
            remember(blip, steady.get(blip));
            seen.add(blip.key);
        }
        forget(seen);
    }

    /** Forza usata per scegliere chi resta simbolo; chi lo era già ha un piccolo vantaggio. */
    private int weight(Blip blip, int rssi) {
        if (rssi == UNHEARD) {
            return UNHEARD;
        }
        Spot spot = spots.get(blip.key);
        if (spot != null && spot.badge) {
            return rssi + KEEP_DB;
        }
        return rssi;
    }

    /** L'angolo che ognuno vorrebbe: il suo di prima, oppure il centro del vuoto più largo. */
    private Map<Blip, Double> preferred(List<Blip> order) {
        Map<Blip, Double> wanted = new HashMap<Blip, Double>();
        for (int band = 0; band <= RIM; band++) {
            List<Blip> fresh = new ArrayList<Blip>();
            List<Double> taken = new ArrayList<Double>();
            for (Blip blip : order) {
                if (blip.band != band) {
                    continue;
                }
                Spot spot = spots.get(blip.key);
                if (spot == null) {
                    fresh.add(blip);
                } else {
                    wanted.put(blip, spot.angle);
                    taken.add(spot.angle);
                }
            }
            if (taken.isEmpty()) {
                // Una fascia nuova: tutti alla stessa distanza l'uno dall'altro
                double step = 2 * Math.PI / Math.max(1, fresh.size());
                double start = step / 2 + band * 0.4;
                for (int index = 0; index < fresh.size(); index++) {
                    wanted.put(fresh.get(index), normal(start + index * step));
                }
            } else {
                for (Blip blip : fresh) {
                    double angle = widestGap(taken);
                    wanted.put(blip, angle);
                    taken.add(angle);
                }
            }
        }
        return wanted;
    }

    private static double widestGap(List<Double> taken) {
        List<Double> sorted = new ArrayList<Double>(taken);
        Collections.sort(sorted);
        double best = -1;
        double middle = 0;
        for (int index = 0; index < sorted.size(); index++) {
            double from = sorted.get(index);
            double to = sorted.get(0) + 2 * Math.PI;
            if (index + 1 < sorted.size()) {
                to = sorted.get(index + 1);
            }
            if (to - from > best) {
                best = to - from;
                middle = from + (to - from) / 2;
            }
        }
        return normal(middle);
    }

    /** L'angolo libero più vicino a quello voluto, oppure null se il cerchio è pieno. */
    private Double nearestFree(double angle, double distance, double size, List<Blip> placed,
                               List<Blip> waiting) {
        for (int step = 0; step <= 90; step++) {
            double after = normal(angle + step * STEP);
            if (isFree(after, distance, size, placed, waiting)) {
                return after;
            }
            double before = normal(angle - step * STEP);
            if (isFree(before, distance, size, placed, waiting)) {
                return before;
            }
        }
        return null;
    }

    private boolean isFree(double angle, double distance, double size, List<Blip> placed,
                           List<Blip> waiting) {
        double x = Math.sin(angle) * distance;
        double y = -Math.cos(angle) * distance;
        double reach = (size + badge) / 2 * GAP;
        List<Blip> others = new ArrayList<Blip>(placed);
        if (waiting != null) {
            others.addAll(waiting);
        }
        for (Blip other : others) {
            double otherX = Math.sin(other.angle) * other.distance;
            double otherY = -Math.cos(other.angle) * other.distance;
            if (Math.hypot(x - otherX, y - otherY) < reach) {
                return false;
            }
        }
        double half = size / 2;
        for (double[] box : keepOut) {
            double nearX = Math.max(box[0], Math.min(box[2], x));
            double nearY = Math.max(box[1], Math.min(box[3], y));
            if (Math.hypot(x - nearX, y - nearY) < half) {
                return false;
            }
        }
        return true;
    }

    private void remember(Blip blip, int rssi) {
        Spot spot = spots.remove(blip.key);
        if (spot == null) {
            spot = new Spot();
        }
        spot.angle = blip.angle;
        spot.rssi = rssi;
        spot.badge = !blip.dot;
        // In fondo all'elenco: i più vecchi si dimenticano per primi
        spots.put(blip.key, spot);
    }

    /** Chi è sparito si ricorda ancora per un po': se torna, torna al suo posto. */
    private void forget(Set<String> seen) {
        Iterator<String> keys = spots.keySet().iterator();
        while (spots.size() > MEMORY && keys.hasNext()) {
            if (!seen.contains(keys.next())) {
                keys.remove();
            }
        }
    }

    private static double normal(double angle) {
        double value = angle % (2 * Math.PI);
        if (value < 0) {
            value = value + 2 * Math.PI;
        }
        return value;
    }
}
