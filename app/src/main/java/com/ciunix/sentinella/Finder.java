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

    /** Che cosa chiede il giro a tappe: stare fermi, girarsi, oppure è finito. */
    public enum Stop { HOLD, TURN, DONE }

    /** Una lettura, già smussata. */
    public static class Sample {
        public final long time;
        public final double level;

        Sample(long time, double level) {
            this.time = time;
            this.level = level;
        }
    }

    /**
     * Ricerche Wi-Fi concesse: Android ne permette quattro ogni due minuti a un'app in primo
     * piano, e rifiuta le altre. Tiene il conto delle proprie e, se Android rifiuta lo stesso
     * (altre ricerche dell'app, telefono a riposo), riprova più tardi. Si usa da due thread.
     */
    public static class Scans {
        public static final int ALLOWED = 4;
        public static final long WINDOW_MS = 120000L;
        private static final long RETRY_MS = 15000L;

        private final List<Long> granted = new ArrayList<Long>();
        private boolean unlimited = false;
        private long blockedUntil = 0;

        /** Vero se nelle opzioni sviluppatore il limite è stato tolto. */
        public synchronized void setUnlimited(boolean value) {
            unlimited = value;
        }

        public synchronized boolean isUnlimited() {
            return unlimited;
        }

        public synchronized void granted(long now) {
            granted.add(now);
        }

        public synchronized void refused(long now) {
            blockedUntil = Math.max(now + RETRY_MS, limitFrom(now));
        }

        /** Primo istante in cui si può chiedere una ricerca, oppure now se si può subito. */
        public synchronized long nextAt(long now) {
            return Math.max(now, Math.max(blockedUntil, limitFrom(now)));
        }

        private long limitFrom(long now) {
            while (!granted.isEmpty() && now - granted.get(0) >= WINDOW_MS) {
                granted.remove(0);
            }
            if (unlimited || granted.size() < ALLOWED) {
                return 0;
            }
            return granted.get(granted.size() - ALLOWED) + WINDOW_MS;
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
    /** Spicchi che servono per chiudere il giro continuo. */
    public static final int ENOUGH_SECTORS = 9;
    private static final double CLEAR_DB = 2;
    /** Con poche tappe una differenza piccola può essere solo rumore. */
    private static final double CLEAR_FEW_DB = 4;
    /** Ogni quanto Android rilegge il segnale della rete a cui si è collegati. */
    public static final long RSSI_POLL_MS = 3000L;
    /** Tempo per fermarsi davvero, dopo che la bussola dice che il giro basta. */
    public static final long SETTLE_MS = 1000L;
    /** Margine sull'ampiezza della tappa: nessuno si gira di un quarto esatto. */
    private static final double TURN_SLACK = 20;
    private static final long FRESH_MS = 4000L;
    private static final double SLOWEST_BEEP_MS = 1500;
    private static final double FASTEST_BEEP_MS = 125;

    private final List<Sample> history = new ArrayList<Sample>();
    private final double[] sectorSum = new double[SECTORS];
    private final int[] sectorCount = new int[SECTORS];
    private double level = Waves.WEAKEST;
    private double strongest = Waves.WEAKEST;
    private long lastTime = 0;
    private boolean started = false;
    private int stops = 0;
    private final List<Double> stopHeadings = new ArrayList<Double>();
    private Stop stop = Stop.DONE;
    private long holdSince = 0;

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

    /** Vero se l'ultima lettura è di pochi secondi fa: solo allora si può suonare. */
    public boolean isFresh(long now) {
        return started && now - lastTime <= FRESH_MS;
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
        if (stops > 0) {
            return stop == Stop.DONE;
        }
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
        double clear = CLEAR_DB;
        if (measuredSectors() < ENOUGH_SECTORS) {
            clear = CLEAR_FEW_DB;
        }
        if (strength < clear) {
            return Double.NaN;
        }
        return (Math.toDegrees(Math.atan2(east, north)) + 360) % 360;
    }

    /**
     * Ricomincia il giro, tenendo l'andamento. count: tappe in cui fermarsi, oppure 0 per il
     * giro continuo, che va bene solo se le letture arrivano più volte al secondo.
     */
    public void restartTurn(int count, long now) {
        for (int index = 0; index < SECTORS; index++) {
            sectorSum[index] = 0;
            sectorCount[index] = 0;
        }
        stops = count;
        stopHeadings.clear();
        stop = Stop.DONE;
        if (count > 0) {
            stop = Stop.HOLD;
            holdSince = now;
        }
    }

    // ---------------------------------------------------------------- giro a tappe

    /** Tappe del giro, 0 se il giro è continuo. */
    public int stops() {
        return stops;
    }

    public int stopsDone() {
        return stopHeadings.size();
    }

    public Stop stop() {
        return stop;
    }

    /** Da quando si sta fermi nella tappa in corso. */
    public long holdSince() {
        return holdSince;
    }

    /**
     * Lettura presa all'istante taken guardando verso heading. Conta solo se è stata presa
     * dopo che la persona si è fermata: una lettura vecchia o presa girando direbbe una
     * direzione sbagliata. Vero se chiude la tappa.
     */
    public boolean addStill(long taken, int rssi, double heading) {
        if (stop != Stop.HOLD || taken < holdSince + SETTLE_MS) {
            return false;
        }
        int sector = sectorOf(heading);
        sectorSum[sector] = sectorSum[sector] + rssi;
        sectorCount[sector] = sectorCount[sector] + 1;
        stopHeadings.add(heading);
        stop = Stop.TURN;
        if (stopHeadings.size() >= stops) {
            stop = Stop.DONE;
        }
        return true;
    }

    /**
     * Vero quando, dopo una tappa, la persona si è girata abbastanza lontano da tutte le
     * direzioni già misurate: allora comincia la tappa seguente.
     */
    public boolean turned(long now, double heading) {
        if (stop != Stop.TURN || Double.isNaN(heading)) {
            return false;
        }
        double needed = 360.0 / stops - TURN_SLACK;
        for (double done : stopHeadings) {
            double gap = Math.abs(((heading - done) % 360 + 540) % 360 - 180);
            if (gap < needed) {
                return false;
            }
        }
        stop = Stop.HOLD;
        holdSince = now;
        return true;
    }

    // ---------------------------------------------------------------- suono

    /**
     * Pausa fra due beep come nei sensori di parcheggio: lunga con il segnale debole, sempre
     * più corta avvicinandosi. Non scende mai sotto un ottavo di secondo.
     */
    public static long beepGap(double level) {
        double share = strength(level);
        return Math.round(SLOWEST_BEEP_MS * Math.pow(FASTEST_BEEP_MS / SLOWEST_BEEP_MS, share));
    }

    /** Forza del segnale da 0 (lontano, -90 dBm) a 1 (vicinissimo, -40 dBm). */
    public static double strength(double level) {
        return Math.max(0, Math.min(1, (level + 90) / 50));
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
