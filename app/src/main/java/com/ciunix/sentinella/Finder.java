package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Aiuta a raggiungere a piedi la sorgente di un segnale radio, in due modi:
 * - avvicinandosi: il segnale cresce quando si va dalla parte giusta;
 * - girando su sé stessi con il telefono sul petto: il corpo scherma ciò che arriva da
 *   dietro, quindi il segnale è più forte quando si guarda verso la sorgente.
 * Le letture ballano molto: conta la mediana di alcune, mai il singolo valore.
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

    /**
     * Da fermi o camminando, dall'accelerometro: basta la grandezza dell'accelerazione, che
     * non dipende da come si tiene il telefono. Camminando oscilla di qualche m/s² a ogni
     * passo; da fermi, con il telefono in mano, di pochi decimi.
     */
    public static class Steps {
        private static final long WINDOW_MS = 800L;
        private static final double WALKING = 0.8;
        private static final double STILL = 0.35;
        /** Qualche passo: un secondo e mezzo di cammino. */
        private static final long FEW_STEPS_MS = 1500L;
        /**
         * Fermi da un secondo, a finestra calma: circa un secondo e mezzo dopo l'ultimo passo.
         * Poi la misura vale per quel punto.
         */
        public static final long STILL_MS = 1000L;
        /** Chi resta fermo a lungo merita comunque una misura nuova, ogni tanto. */
        public static final long AGAIN_MS = 60000L;
        private static final long SILENT_MS = 1000L;

        private final List<double[]> window = new ArrayList<double[]>();
        private long last = 0;
        private long stillSince = 0;
        private long walked = 0;
        private long marked = -1;

        /** Una lettura dell'accelerometro, in m/s² sui tre assi. */
        public void add(long now, double x, double y, double z) {
            if (last > 0 && now - last > SILENT_MS) {
                window.clear();
            }
            window.add(new double[] {now, Math.sqrt(x * x + y * y + z * z)});
            while (now - window.get(0)[0] > WINDOW_MS) {
                window.remove(0);
            }
            double spread = spread();
            if (spread > WALKING && last > 0) {
                walked = walked + (now - last);
            }
            if (spread >= STILL || now - window.get(0)[0] < WINDOW_MS * 0.8) {
                stillSince = 0;
            } else if (stillSince == 0) {
                stillSince = now;
            }
            last = now;
        }

        private double spread() {
            double sum = 0;
            for (double[] item : window) {
                sum = sum + item[1];
            }
            double mean = sum / window.size();
            double squares = 0;
            for (double[] item : window) {
                squares = squares + (item[1] - mean) * (item[1] - mean);
            }
            return Math.sqrt(squares / window.size());
        }

        /** Falso se il telefono non ha l'accelerometro o se tace: allora si misura a tempo. */
        public boolean works(long now) {
            return last > 0 && now - last <= SILENT_MS;
        }

        public boolean isStill(long now) {
            return works(now) && stillSince > 0 && now - stillSince >= STILL_MS;
        }

        /** Vero dopo qualche passo dall'ultima misura. */
        public boolean moved() {
            return walked >= FEW_STEPS_MS;
        }

        /** Vero se adesso, da fermi, serve una misura: dopo qualche passo o dopo tanto tempo. */
        public boolean wantsMeasure(long now) {
            return isStill(now) && (marked < 0 || moved() || now - marked >= AGAIN_MS);
        }

        /** Misura chiesta: per la prossima bisogna spostarsi. */
        public void mark(long now) {
            marked = now;
            walked = 0;
        }
    }

    /** Confronto di un punto con quello di prima. */
    public enum Change { FIRST, STRONGER, MAYBE_STRONGER, SAME, MAYBE_WEAKER, WEAKER }

    /** Spicchi in cui è diviso il giro: trenta gradi l'uno. */
    public static final int SECTORS = 12;
    /** Durata dell'andamento mostrato nel grafico. */
    public static final long HISTORY_MS = 30000L;
    /**
     * Il livello è la mediana delle letture degli ultimi tre secondi, e almeno delle ultime tre:
     * i buchi dei riflessi e dei tre canali Bluetooth non la tirano giù. L'andamento è la
     * pendenza mediana (Theil-Sen) sulla stessa finestra, allungata a quattro letture.
     * Scelti su una simulazione di cammino al chiuso: vedi README.
     */
    private static final long SPAN_MS = 3000L;
    private static final long MAX_SPAN_MS = 10000L;
    private static final int LEVEL_READINGS = 3;
    private static final int TREND_READINGS = 4;
    private static final double TREND_DB = 4;
    private static final long LOST_MS = 10000L;
    /** Una sola ricerca per punto: sotto i 4 dB è rumore, sotto gli 8 solo un indizio. */
    private static final double SAME_DB = 4;
    private static final double SURE_DB = 8;
    /** Punti ricordati e mostrati come barre. */
    public static final int SPOTS = 6;
    /** Il 5 GHz perde circa 6,6 dB in più del 2,4 GHz alla stessa distanza (20·log10 5200/2437). */
    private static final int HIGH_BAND_DB = 6;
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
    private final List<Sample> readings = new ArrayList<Sample>();
    private final List<Sample> spots = new ArrayList<Sample>();
    private final double[] sectorSum = new double[SECTORS];
    private final int[] sectorCount = new int[SECTORS];
    private double level = Waves.WEAKEST;
    private double strongest = Waves.WEAKEST;
    private double bestSpot = Waves.WEAKEST;
    private long lastTime = 0;
    private boolean started = false;
    private int stops = 0;
    private final List<Double> stopHeadings = new ArrayList<Double>();
    private Stop stop = Stop.DONE;
    private long holdSince = 0;

    /** Aggiunge una lettura del segnale, in dBm. */
    public void add(long now, int rssi) {
        started = true;
        lastTime = now;
        readings.add(new Sample(now, rssi));
        while (now - readings.get(0).time > HISTORY_MS) {
            readings.remove(0);
        }
        level = middle(recent(now, SPAN_MS, LEVEL_READINGS));
        strongest = Math.max(strongest, level);
        history.add(new Sample(now, level));
        while (now - history.get(0).time > HISTORY_MS) {
            history.remove(0);
        }
    }

    /**
     * Una lettura da una ricerca Wi-Fi: vale da sola, perché fra una ricerca e l'altra si può
     * essere in un altro punto.
     */
    public void addScan(long now, int rssi) {
        readings.clear();
        add(now, rssi);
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

    /**
     * Letture degli ultimi span millisecondi, o di più se servono per averne almeno count;
     * mai più vecchie di dieci secondi.
     */
    private List<Sample> recent(long now, long span, int count) {
        List<Sample> found = new ArrayList<Sample>();
        for (int index = readings.size() - 1; index >= 0; index--) {
            long age = now - readings.get(index).time;
            if (age > MAX_SPAN_MS || (age > span && found.size() >= count)) {
                break;
            }
            found.add(0, readings.get(index));
        }
        return found;
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        int half = sorted.size() / 2;
        if (sorted.size() % 2 == 1) {
            return sorted.get(half);
        }
        return (sorted.get(half - 1) + sorted.get(half)) / 2;
    }

    private static double middle(List<Sample> samples) {
        List<Double> values = new ArrayList<Double>();
        for (Sample sample : samples) {
            values.add(sample.level);
        }
        if (values.isEmpty()) {
            return Waves.WEAKEST;
        }
        return median(values);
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

    /** Il valore che dicono le parole, l'onda e i beep. */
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

    /**
     * Pendenza mediana fra tutte le coppie di letture recenti, riportata all'ampiezza della
     * finestra: un riflesso isolato non la sposta. Con meno di quattro letture non dice nulla.
     */
    public Trend trend(long now) {
        List<Sample> window = recent(now, SPAN_MS, TREND_READINGS);
        if (window.size() < TREND_READINGS) {
            return Trend.STEADY;
        }
        long span = Math.max(SPAN_MS, now - window.get(0).time);
        if (window.get(window.size() - 1).time - window.get(0).time < span / 2) {
            return Trend.STEADY;
        }
        List<Double> slopes = new ArrayList<Double>();
        for (int first = 0; first < window.size(); first++) {
            for (int second = first + 1; second < window.size(); second++) {
                long gap = window.get(second).time - window.get(first).time;
                if (gap > 0) {
                    slopes.add((window.get(second).level - window.get(first).level) / gap);
                }
            }
        }
        if (slopes.isEmpty()) {
            return Trend.STEADY;
        }
        double change = median(slopes) * span;
        if (change > TREND_DB) {
            return Trend.CLOSER;
        }
        if (change < -TREND_DB) {
            return Trend.FARTHER;
        }
        return Trend.STEADY;
    }

    /**
     * Livello da usare per le parole sulla distanza: alla stessa distanza il 5 GHz (e il 6)
     * arriva più debole del 2,4 GHz, e senza correzione sembrerebbe più lontano.
     */
    public static int nearLevel(double level, int frequency) {
        int value = (int) Math.round(level);
        if (frequency >= 4900) {
            value = value + HIGH_BAND_DB;
        }
        return value;
    }

    // ---------------------------------------------------------------- punti

    /** Una misura presa da fermi in un punto: per le reti lette con una ricerca. */
    public void addSpot(long time, int rssi) {
        spots.add(new Sample(time, rssi));
        bestSpot = Math.max(bestSpot, rssi);
        while (spots.size() > SPOTS) {
            spots.remove(0);
        }
    }

    /** Gli ultimi punti misurati, il più recente per ultimo. */
    public List<Sample> spots() {
        return new ArrayList<Sample>(spots);
    }

    /** Il punto più forte da quando è cominciata la ricerca, in dBm. */
    public double bestSpot() {
        return bestSpot;
    }

    /** Differenza fra l'ultimo punto e quello di prima, in dB. */
    public int spotDelta() {
        if (spots.size() < 2) {
            return 0;
        }
        return (int) Math.round(spots.get(spots.size() - 1).level
            - spots.get(spots.size() - 2).level);
    }

    /**
     * Com'è l'ultimo punto rispetto a quello di prima. Con una sola ricerca per punto i riflessi
     * spostano il valore di qualche dB anche senza muoversi: sotto i 4 dB non si dice nulla,
     * fra 4 e 8 dB solo «forse».
     */
    public Change change() {
        if (spots.size() < 2) {
            return Change.FIRST;
        }
        int delta = spotDelta();
        if (delta >= SURE_DB) {
            return Change.STRONGER;
        }
        if (delta >= SAME_DB) {
            return Change.MAYBE_STRONGER;
        }
        if (delta <= -SURE_DB) {
            return Change.WEAKER;
        }
        if (delta <= -SAME_DB) {
            return Change.MAYBE_WEAKER;
        }
        return Change.SAME;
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
