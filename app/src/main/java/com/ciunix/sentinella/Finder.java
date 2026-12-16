package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Aiuta a raggiungere a piedi la sorgente di un segnale radio, in due modi:
 * - avvicinandosi: il segnale cresce quando si va dalla parte giusta;
 * - girando su sé stessi con il telefono sul petto: il corpo scherma ciò che arriva da
 *   dietro, quindi il segnale è più forte quando si guarda verso la sorgente.
 * Le letture ballano molto: conta la media, mai il singolo valore.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Finder {

    public enum Trend { CLOSER, FARTHER, STEADY }

    /** Una lettura, già smussata. */
    public static class Sample {
        public final long time;
        public final double level;

        Sample(long time, double level) {
            this.time = time;
            this.level = level;
        }
    }

    /** Spicchi in cui è diviso il giro: trenta gradi l'uno. */
    public static final int SECTORS = 12;
    /** Durata dell'andamento mostrato nel grafico. */
    public static final long HISTORY_MS = 30000L;
    private static final double SMOOTH_MS = 1500;
    private static final long LOST_MS = 10000L;
    private static final long RECENT_MS = 3000L;
    private static final long BEFORE_MS = 9000L;
    private static final double TREND_DB = 3;
    private static final int ENOUGH_SECTORS = 9;
    private static final double CLEAR_DB = 2;

    private final List<Sample> history = new ArrayList<Sample>();
    private final double[] sectorSum = new double[SECTORS];
    private final int[] sectorCount = new int[SECTORS];
    private double level = Waves.WEAKEST;
    private double strongest = Waves.WEAKEST;
    private long lastTime = 0;
    private boolean started = false;

    /** Aggiunge una lettura del segnale, in dBm. */
    public void add(long now, int rssi) {
        if (started) {
            double weight = 1 - Math.exp(-Math.max(1, now - lastTime) / SMOOTH_MS);
            level = level + (rssi - level) * weight;
        } else {
            level = rssi;
            started = true;
        }
        lastTime = now;
        strongest = Math.max(strongest, level);
        history.add(new Sample(now, level));
        while (now - history.get(0).time > HISTORY_MS) {
            history.remove(0);
        }
    }

    /** Come add, ma ricorda anche verso dove si guardava, in gradi da nord. */
    public void add(long now, int rssi, double heading) {
        add(now, rssi);
        int sector = sectorOf(heading);
        sectorSum[sector] = sectorSum[sector] + rssi;
        sectorCount[sector] = sectorCount[sector] + 1;
    }

    private static int sectorOf(double heading) {
        double turn = ((heading % 360) + 360) % 360;
        return (int) (turn / (360.0 / SECTORS)) % SECTORS;
    }

    public boolean hasSignal() {
        return started;
    }

    /** Vero se il segnale non si sente più da un po': lontano, spento o in silenzio. */
    public boolean isLost(long now) {
        return started && now - lastTime > LOST_MS;
    }

    public double level() {
        return level;
    }

    /** Il valore più alto da quando è cominciata la ricerca. */
    public double strongest() {
        return strongest;
    }

    public List<Sample> history() {
        return new ArrayList<Sample>(history);
    }

    /** Confronta gli ultimi secondi con quelli prima. */
    public Trend trend(long now) {
        double recent = average(now - RECENT_MS, now);
        double before = average(now - BEFORE_MS, now - RECENT_MS);
        if (Double.isNaN(recent) || Double.isNaN(before)) {
            return Trend.STEADY;
        }
        if (recent - before > TREND_DB) {
            return Trend.CLOSER;
        }
        if (before - recent > TREND_DB) {
            return Trend.FARTHER;
        }
        return Trend.STEADY;
    }

    private double average(long from, long to) {
        double sum = 0;
        int count = 0;
        for (Sample sample : history) {
            if (sample.time > from && sample.time <= to) {
                sum = sum + sample.level;
                count = count + 1;
            }
        }
        if (count == 0) {
            return Double.NaN;
        }
        return sum / count;
    }

    // ---------------------------------------------------------------- direzione

    /** Media di uno spicchio, oppure NaN se non è ancora stato misurato. */
    public double sector(int index) {
        if (sectorCount[index] == 0) {
            return Double.NaN;
        }
        return sectorSum[index] / sectorCount[index];
    }

    /** Spicchi già misurati: il giro è completo quando lo sono quasi tutti. */
    public int measuredSectors() {
        int count = 0;
        for (int value : sectorCount) {
            if (value > 0) {
                count = count + 1;
            }
        }
        return count;
    }

    public boolean isTurnComplete() {
        return measuredSectors() >= ENOUGH_SECTORS;
    }

    /**
     * Direzione della sorgente in gradi da nord, oppure NaN se il giro non è completo o il
     * segnale è uguale da tutte le parti. Usa tutti gli spicchi insieme (prima armonica):
     * un singolo picco dovuto a un riflesso non basta a spostarla.
     */
    public double direction() {
        if (!isTurnComplete()) {
            return Double.NaN;
        }
        double mean = 0;
        for (int index = 0; index < SECTORS; index++) {
            if (sectorCount[index] > 0) {
                mean = mean + sector(index) / measuredSectors();
            }
        }
        double east = 0;
        double north = 0;
        for (int index = 0; index < SECTORS; index++) {
            if (sectorCount[index] > 0) {
                double angle = Math.toRadians((index + 0.5) * 360.0 / SECTORS);
                east = east + (sector(index) - mean) * Math.sin(angle);
                north = north + (sector(index) - mean) * Math.cos(angle);
            }
        }
        double strength = 2 * Math.hypot(east, north) / measuredSectors();
        if (strength < CLEAR_DB) {
            return Double.NaN;
        }
        return (Math.toDegrees(Math.atan2(east, north)) + 360) % 360;
    }

    /** Ricomincia il giro, tenendo l'andamento. */
    public void restartTurn() {
        for (int index = 0; index < SECTORS; index++) {
            sectorSum[index] = 0;
            sectorCount[index] = 0;
        }
    }

    /**
     * Verso dove guarda chi tiene il telefono, in gradi da nord, dalla matrice di rotazione di
     * Android (3x3, per righe: est, nord, alto). Somma il bordo superiore e il retro del
     * telefono: così funziona sia con il telefono in piano sia tenuto dritto sul petto.
     */
    public static double heading(float[] matrix) {
        double east = matrix[1] - matrix[2];
        double north = matrix[4] - matrix[5];
        return (Math.toDegrees(Math.atan2(east, north)) + 360) % 360;
    }
}
