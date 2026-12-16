package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Trova, nelle immagini della fotocamera, i puntini che brillano solo quando la torcia è accesa:
 * l'obiettivo di una telecamera rimanda la luce verso chi la manda, anche da spento.
 *
 * Il ritmo lo decide questa classe. Finché il telefono si muove la torcia resta accesa fissa;
 * quando si ferma la fa lampeggiare poche volte e confronta le immagini con e senza luce, poi
 * invita a spostarsi di lato. Chi la usa, dopo ogni fotogramma, accende o spegne la torcia come
 * dice torch(): il ritardo con cui la luce cambia davvero, diverso su ogni telefono, si misura
 * dalle immagini.
 *
 * Un puntino segnato è "un riflesso da controllare", mai "una telecamera": anche viti, vetri e
 * spie riflettono. Nessun puntino non vuol dire nessun obiettivo.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Glints {

    /** Che cosa serve dire a chi tiene il telefono. */
    public enum Hint {
        /** Prendo le misure: le prime immagini. */
        STARTING,
        /** Il telefono si muove: per confrontare deve stare fermo un momento. */
        HOLD,
        /** Sto confrontando, con la torcia che lampeggia: ancora fermo. */
        CHECKING,
        /** Qui ho guardato e non c'è nulla da segnare: spostarsi di lato, o cambiare oggetto. */
        MOVE,
        /** C'è almeno un riflesso da controllare. */
        CHECK,
        /** Troppi riflessi insieme: avvicinarsi a un oggetto alla volta. */
        CROWDED,
        /** C'è troppa luce: quella della torcia non si distingue. */
        TOO_BRIGHT,
        /** La luce della torcia non arriva: troppo lontano, oppure coperta da un dito. */
        TOO_DARK,
        /** La superficie abbaglia: troppo vicino. */
        TOO_CLOSE
    }

    /** Un riflesso da controllare. Le coordinate sono quelle dell'immagine del sensore. */
    public static class Mark {
        /** Lo stesso numero finché è lo stesso puntino. */
        public final int id;
        /** Centro, da 0 a 1: frazione della larghezza e dell'altezza dell'immagine. */
        public final double x;
        public final double y;
        /** Diametro, in frazione della larghezza dell'immagine. */
        public final double size;
        /** In quanti confronti, fatti da punti di vista diversi, è stato confermato. */
        public final int views;
        /**
         * Vero se scivola sulla superficie mentre il telefono si sposta: così fanno vetri e
         * metalli lucidi. Il riflesso di un obiettivo resta fermo sull'oggetto.
         */
        public final boolean sliding;

        Mark(int id, double x, double y, double size, int views, boolean sliding) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.size = size;
            this.views = views;
            this.sliding = sliding;
        }
    }

    private static final long MS = 1000000L;

    // ---------------------------------------------------------------- tempi

    /** Per quanto l'inquadratura deve restare ferma prima di un confronto. */
    private static final long STILL_NS = 300 * MS;
    /** Attesa iniziale a torcia accesa: esposizione e fuoco ci mettono un po' a fermarsi. */
    private static final long LOCK_NS = 250 * MS;
    /** Fra due richieste di accendere: mai più di due lampi al secondo. */
    private static final long SWITCH_NS = 505 * MS;
    /** Quanto dura almeno la parte buona di ogni buio e di ogni luce. */
    private static final long CLEAN_NS = 95 * MS;
    /** Una luce e un buio più lunghi degli altri: una spia che lampeggia da sé non li segue. */
    private static final long EXTRA_NS = 165 * MS;
    /** Se la luce non cambia entro questo tempo, quella della torcia non si distingue. */
    private static final long ANSWER_NS = 1000 * MS;
    /** Osservazione a luce fissa. */
    private static final long STEADY_NS = 1600 * MS;
    private static final long RETRY_NS = 7000 * MS;
    /** Dopo un confronto senza nulla, a telefono fermo, si riguarda da soli. */
    private static final long REPEAT_NS = 4500 * MS;
    private static final long HINT_NS = 1000 * MS;
    private static final long GONE_NS = 500 * MS;
    private static final long START_NS = 400 * MS;

    // ---------------------------------------------------------------- misure

    /** Spostamento, in gradi, entro cui l'inquadratura è "ferma" e oltre cui è un altro posto. */
    private static final double STILL_DEGREES = 1.3;
    private static final double MOVED_DEGREES = 4;
    /** Oltre questa velocità, in gradi al secondo, la mano si sposta davvero e non trema. */
    private static final double MOVING_SPEED = 4;
    /** Strada fatta muovendosi davvero dopo la quale si guarda di nuovo. */
    private static final double TRAVEL_DEGREES = 1.5;
    /** Durante un confronto, oltre questa velocità (gradi al secondo) si ricomincia. */
    private static final double SHAKY_SPEED = 8;
    /** Scarto ammesso fra dove un puntino dovrebbe essere e dove si ritrova. */
    private static final double SAME_DEGREES = 0.3;
    /** Quanto può spostarsi un puntino durante un buio, con la mano che cerca di stare ferma. */
    private static final double GAP_DEGREES = 1.5;
    private static final int CYCLES = 4;
    private static final int MAX_CYCLES = 6;
    private static final int POSITIVES = 3;
    private static final int MAX_MARKS = 4;
    private static final int MAX_TRACKS = 64;
    /** La torcia deve aggiungere almeno un decimo alla luce che c'è già (4% in grigi). */
    private static final double LEAST_DROP = 0.044;
    private static final double DARK_LEVEL = 9;
    private static final double DAZZLED = 0.12;
    private static final int BANDS = 6;
    private static final int HISTORY = 64;

    private enum Stage {
        /** Torcia fissa, si segue il movimento. */
        WATCH,
        /** Esposizione e fuoco si fermano, la torcia resta accesa. */
        LOCK,
        /** La torcia lampeggia. */
        BLINK,
        /** Come BLINK, per chi vuole la luce fissa. */
        STEADY,
        /** Confronto interrotto: si aspetta che torni la luce. */
        RETURN
    }

    private enum Light { LIT, DARK, MIXED }

    private final int width;
    private final int height;
    private final double pixelsPerDegree;
    private final boolean blinking;
    private final GlintsMotion motion;
    private final GlintsSpots spots;
    private final GlintsSpots.Spot spot = new GlintsSpots.Spot();
    private final List<GlintsTrack> tracks = new ArrayList<GlintsTrack>();
    private int nextId = 1;

    private Stage stage = Stage.WATCH;
    private long firstTime = 0;
    private long lastTime = 0;
    private boolean started = false;
    private long since = 0;

    // Movimento: dove si trova l'inquadratura, in pixel dall'inizio, negli ultimi fotogrammi
    private double placeX = 0;
    private double placeY = 0;
    private final double[] pastX = new double[HISTORY];
    private final double[] pastY = new double[HISTORY];
    private final long[] pastTime = new long[HISTORY];
    private int past = 0;
    private long movingUntil = 0;
    private long litTime = 0;
    private double speed = 0;
    /** Dove è stato fatto l'ultimo confronto, e se vale ancora. */
    private double checkedX = 0;
    private double checkedY = 0;
    private boolean checked = false;
    /** Strada fatta con movimenti veri dall'ultimo confronto, e se da allora la vista è nuova. */
    private double travel = 0;
    private boolean newView = true;

    // Luce
    private Light light = Light.LIT;
    private final double[] bands = new double[BANDS];
    private final double[] lastBands = new double[BANDS];
    private boolean darkKnown = false;
    private double lit = 0;
    private double dark = 0;

    // Torcia
    private boolean torch = true;
    private long askedAt = 0;
    private long switchedOn = -10000 * MS;
    private long nextAsk = 0;
    private boolean timed = false;
    private long effect = 0;
    private long effectOff = 0;
    private long settleOff = 0;
    private long litSpan = 0;
    private long darkSpan = 0;

    // Confronto
    private int asked = 0;
    private int useful = 0;
    private int wasted = 0;
    private int wanted = CYCLES;
    private boolean inDark = false;
    private long phaseStart = 0;
    private int passes = 0;
    /** Puntini forti che ci sono solo con la torcia, sommati sulle passate dopo un buio. */
    private int crowd = 0;
    private int crowdPasses = 0;
    private final byte[][] shots = new byte[2][];
    private final long[] shotTime = new long[2];
    private int shotCount = 0;

    // Suggerimento
    private boolean shaken = false;
    private boolean crowded = false;
    private boolean more = false;
    private boolean tooDark = false;
    private boolean tooClose = false;
    private boolean tooBright = false;
    private long tooBrightSince = 0;
    private double tooBrightLevel = 0;
    private boolean again = false;
    private Hint hint = Hint.STARTING;
    private long hintSince = 0;
    private double progress = 0;

    /**
     * width, height: misure delle immagini, sempre le stesse.
     * degrees: ampiezza in gradi di ciò che la fotocamera inquadra nel senso della larghezza.
     * blinking: falso se la torcia deve restare accesa fissa. Manca allora il confronto con il
     * buio, e vengono segnate anche lampade e spie.
     */
    public Glints(int width, int height, double degrees, boolean blinking) {
        this.width = width;
        this.height = height;
        this.blinking = blinking;
        double half = Math.toRadians(Math.max(10, Math.min(140, degrees)) / 2);
        pixelsPerDegree = width / 2.0 / Math.tan(half) * Math.PI / 180;
        motion = new GlintsMotion(width, height, pixelsPerDegree);
        spots = new GlintsSpots(width, height, pixelsPerDegree);
        for (int index = 0; index < shots.length; index++) {
            shots[index] = new byte[0];
        }
    }

    // ---------------------------------------------------------------- un fotogramma

    /**
     * Esamina un fotogramma. luma: i grigi, riga per riga, senza spazi fra una riga e l'altra; si
     * può riusare subito dopo. timeNs: quando è stato preso, sempre crescente. Qualche fotogramma
     * può mancare.
     */
    public synchronized void add(byte[] luma, long timeNs) {
        if (luma.length < width * height || (started && timeNs <= lastTime)) {
            return;
        }
        if (!started) {
            started = true;
            firstTime = timeNs;
            lastTime = timeNs;
            litTime = timeNs;
            hintSince = timeNs;
            movingUntil = timeNs;
        }
        motion.load(luma);
        readLight();
        if (light == Light.LIT) {
            track(luma, timeNs);
        }
        if (stage == Stage.WATCH) {
            watch(timeNs);
        } else if (stage == Stage.LOCK) {
            lock(luma, timeNs);
        } else if (stage == Stage.BLINK) {
            blink(luma, timeNs);
        } else if (stage == Stage.STEADY) {
            steady(luma, timeNs);
        } else {
            comeBack(timeNs);
        }
        lastTime = timeNs;
        suggest(timeNs);
    }

    // ---------------------------------------------------------------- luce

    /**
     * Capisce se l'immagine è tutta illuminata, tutta al buio o a metà strada. L'otturatore legge
     * le righe una dopo l'altra: mentre la luce cambia, qualche fascia orizzontale cambia molto da
     * un fotogramma all'altro. Con la luce ferma cambiano poco, anche se la scena si sposta, e
     * allora basta la luminosità di tutta l'immagine fra il buio e la luce già visti.
     */
    private void readLight() {
        motion.bands(bands);
        double change = 0;
        double total = 0;
        for (int band = 0; band < BANDS; band++) {
            change = Math.max(change, Math.abs(bands[band] - lastBands[band]));
            total = total + bands[band] / BANDS;
            lastBands[band] = bands[band];
        }
        if (stage != Stage.BLINK && stage != Stage.RETURN) {
            light = Light.LIT;
        } else if (!darkKnown) {
            light = Light.MIXED;
            if (total > lit * (1 - LEAST_DROP / 2)) {
                light = Light.LIT;
            } else if (total < lit * (1 - LEAST_DROP)
                    && change <= Math.max(0.7, 0.1 * (lit - total))) {
                light = Light.DARK;
            }
        } else {
            double span = Math.max(0.5, lit - dark);
            double share = (total - dark) / span;
            boolean stable = change <= 0.12 * span + 0.7;
            light = Light.MIXED;
            if (stable && share > 0.75) {
                light = Light.LIT;
            } else if (stable && share < 0.25) {
                light = Light.DARK;
            }
        }
        if (light == Light.LIT && torch) {
            lit = total;
        } else if (light == Light.DARK) {
            dark = total;
            darkKnown = true;
        }
    }

    // ---------------------------------------------------------------- movimento

    /** Segue la scena e i puntini su un fotogramma illuminato. */
    private void track(byte[] luma, long now) {
        double elapsed = Math.max(1, now - litTime);
        boolean gap = elapsed > 3.5 * Math.max(1, now - lastTime) || inDark;
        motion.match(0, 0);
        // Dopo un buio lo spostamento misurato può sbagliare di un passo di una trama che si
        // ripete: serve solo a ritrovare i puntini, non dice se la mano si muove
        if (!gap) {
            placeX = placeX + motion.moveX;
            placeY = placeY + motion.moveY;
            if (motion.lost) {
                movingUntil = now;
            }
        }
        if (!gap) {
            double pace = Math.hypot(motion.moveX, motion.moveY) / elapsed * 1000 * MS / width;
            double weight = 1 - Math.exp(-elapsed / (150.0 * MS));
            speed = speed + (pace - speed) * weight;
        }
        past = (past + 1) % HISTORY;
        pastX[past] = placeX;
        pastY[past] = placeY;
        pastTime[past] = now;
        // Lo spostamento netto in 150 ms: il tremore va avanti e indietro e quasi si annulla
        if (!gap && recentSpeed(now) > MOVING_SPEED) {
            travel = travel + Math.hypot(motion.moveX, motion.moveY);
        }
        for (int index = tracks.size() - 1; index >= 0; index--) {
            GlintsTrack track = tracks.get(index);
            follow(track, luma, now, gap);
            if (isGone(track)) {
                tracks.remove(index);
            }
        }
        merge();
        motion.keep();
        litTime = now;
    }

    private boolean isGone(GlintsTrack track) {
        return track.x < 2 || track.y < 2 || track.x > width - 2 || track.y > height - 2
            || (track.id > 0 && track.absent >= GONE_NS);
    }

    /** Ritrova un puntino dopo lo spostamento della scena. */
    private void follow(GlintsTrack track, byte[] luma, long now, boolean gap) {
        double travel = Math.hypot(motion.moveX, motion.moveY);
        double radius = (0.12 * pixelsPerDegree + 0.25 * travel);
        if (gap) {
            radius = SAME_DEGREES * pixelsPerDegree;
        }
        if (!motion.sure) {
            radius = Math.max(radius, 2 * SAME_DEGREES * pixelsPerDegree);
        }
        double oldX = track.x;
        double oldY = track.y;
        double guessX = oldX + motion.moveX;
        double guessY = oldY + motion.moveY;
        if (!gap) {
            guessX = guessX + track.ownX;
            guessY = guessY + track.ownY;
        }
        double least = Math.max(18, track.contrast * 0.4);
        track.present = spots.near(luma, guessX, guessY, radius, track.size, least, spot);
        if (gap && !track.present) {
            // La mano tremante, durante il buio, si sposta di poco: il puntino stesso dice dove
            guessX = oldX;
            guessY = oldY;
            track.present = spots.near(luma, guessX, guessY, GAP_DEGREES * pixelsPerDegree,
                track.size, least, spot);
        }
        track.gapX = 0;
        track.gapY = 0;
        if (track.present) {
            track.x = spot.x;
            track.y = spot.y;
            if (gap) {
                track.gapX = track.x - oldX;
                track.gapY = track.y - oldY;
            }
            if (!gap) {
                track.ownX = track.ownX * 0.6 + (track.x - oldX - motion.moveX) * 0.4;
                track.ownY = track.ownY * 0.6 + (track.y - oldY - motion.moveY) * 0.4;
            }
            track.size = track.size * 0.8 + spot.size * 0.2;
            track.contrast = track.contrast * 0.9 + (spot.peak - spot.ground) * 0.1;
            track.flux = track.flux * 0.8 + spot.flux * 0.2;
            track.absent = Math.max(0, track.absent - (now - litTime) / 2);
            track.seen = track.seen + 1;
        } else {
            track.x = guessX;
            track.y = guessY;
            track.ownX = track.ownX * 0.6;
            track.ownY = track.ownY * 0.6;
            track.absent = track.absent + Math.min(now - litTime, 100 * MS);
            track.missed = track.missed + 1;
        }
        if (track.id > 0) {
            track.slide(motion, pixelsPerDegree, oldX, oldY);
        }
    }

    /** Due tracce finite sullo stesso puntino: resta quella più vecchia. */
    private void merge() {
        for (int index = tracks.size() - 1; index > 0; index--) {
            GlintsTrack track = tracks.get(index);
            for (int other = 0; other < index; other++) {
                GlintsTrack older = tracks.get(other);
                if (Math.hypot(track.x - older.x, track.y - older.y)
                        < Math.max(2, Math.max(track.size, older.size) / 2)) {
                    tracks.remove(index);
                    break;
                }
            }
        }
    }

    /** Vero se negli ultimi 300 ms l'inquadratura è rimasta dov'è. */
    private boolean isStill(long now) {
        if (now - movingUntil < STILL_NS || now - firstTime < START_NS) {
            return false;
        }
        for (int back = 0; back < HISTORY - 1; back++) {
            int index = (past - back + HISTORY) % HISTORY;
            if (pastTime[index] == 0 || now - pastTime[index] > STILL_NS) {
                break;
            }
            if (Math.hypot(pastX[index] - placeX, pastY[index] - placeY)
                    > STILL_DEGREES * pixelsPerDegree) {
                return false;
            }
        }
        return true;
    }

    /** Velocità media degli ultimi 150 ms circa, in gradi al secondo. */
    private double recentSpeed(long now) {
        for (int back = 1; back < HISTORY - 1; back++) {
            int index = (past - back + HISTORY) % HISTORY;
            if (pastTime[index] == 0) {
                return 0;
            }
            long elapsed = now - pastTime[index];
            if (elapsed >= 150 * MS) {
                return Math.hypot(pastX[index] - placeX, pastY[index] - placeY) / pixelsPerDegree
                    / elapsed * 1000 * MS;
            }
        }
        return 0;
    }

    // ---------------------------------------------------------------- torcia fissa

    private void watch(long now) {
        double bright = motion.brighter(250);
        tooClose = bright > DAZZLED || (tooClose && bright > DAZZLED * 0.7);
        tooDark = lit < DARK_LEVEL || (tooDark && lit < DARK_LEVEL * 1.3);
        if (tooBright && (now - tooBrightSince > RETRY_NS
                || Math.abs(lit - tooBrightLevel) > 0.2 * tooBrightLevel)) {
            tooBright = false;
        }
        // Chi fa un passo di lato e torna a mirare lo stesso oggetto si ritrova quasi dove era:
        // conta anche la strada fatta muovendosi davvero, non il tremore
        if (checked && (Math.hypot(placeX - checkedX, placeY - checkedY)
                > MOVED_DEGREES * pixelsPerDegree
                || travel > TRAVEL_DEGREES * pixelsPerDegree)) {
            checked = false;
            newView = true;
        }
        // Su un muro liscio il passo di lato può non vedersi: se qui non c'era nulla e il
        // telefono è fermo da un po', riguardo da solo, con pause più lunghe dei lampi
        if (checked && !hasMarks() && !crowded && now - since > REPEAT_NS) {
            checked = false;
        }
        if (again) {
            checked = false;
            tooBright = false;
        }
        if (!checked && !tooClose && !tooDark && !tooBright && isStill(now)) {
            begin(now);
        }
    }

    private void begin(long now) {
        stage = Stage.LOCK;
        since = now;
        again = false;
        shaken = false;
        crowded = false;
        darkKnown = false;
        timed = false;
        asked = 0;
        useful = 0;
        wasted = 0;
        wanted = CYCLES;
        passes = 0;
        crowd = 0;
        crowdPasses = 0;
        inDark = false;
        progress = 0;
        for (int index = tracks.size() - 1; index >= 0; index--) {
            tracks.get(index).restart();
        }
    }

    private void lock(byte[] luma, long now) {
        if (recentSpeed(now) > SHAKY_SPEED) {
            interrupt(now);
            return;
        }
        if (passes == 0 && now - since >= LOCK_NS / 2) {
            pass(luma);
        }
        if (now - since < LOCK_NS) {
            return;
        }
        pass(luma);
        progress = 0.1;
        phaseStart = now;
        if (blinking) {
            stage = Stage.BLINK;
            ask(false, now);
        } else {
            stage = Stage.STEADY;
        }
    }

    /** Cerca i puntini in tutta l'immagine e apre una traccia per ognuno che spicca. */
    private void pass(byte[] luma) {
        passes = passes + 1;
        byte[] dark = null;
        if (stage == Stage.BLINK && darkKnown && shotCount > 0) {
            dark = shots[Math.min(shotCount, 2) - 1];
        }
        spots.find(luma, motion.ground(), motion.groundWidth(), motion.groundHeight(),
            motion.cell * 2, dark);
        if (dark != null) {
            crowd = crowd + spots.bright;
            crowdPasses = crowdPasses + 1;
        }
        for (GlintsTrack track : tracks) {
            track.passes = track.passes + 1;
        }
        for (int index = 0; index < spots.count; index++) {
            GlintsSpots.Spot found = spots.spots[index];
            GlintsTrack owner = null;
            for (GlintsTrack track : tracks) {
                if (Math.hypot(track.x - found.x, track.y - found.y)
                        < Math.max(3, (track.size + found.size) / 3)) {
                    owner = track;
                }
            }
            // Prima del primo buio non so ancora che cosa brilla da sé: seguo ogni puntino ben
            // fatto, e il buio toglierà lampade e spie
            boolean fresh = found.good || (found.shaped && dark == null);
            if (owner == null && fresh && tracks.size() < MAX_TRACKS) {
                owner = new GlintsTrack();
                owner.x = found.x;
                owner.y = found.y;
                owner.size = found.size;
                owner.contrast = found.peak - found.ground;
                owner.flux = found.flux;
                owner.seen = 1;
                owner.passes = 1;
                tracks.add(owner);
            }
            if (owner != null && found.good) {
                owner.good = owner.good + 1;
            }
        }
    }

    // ---------------------------------------------------------------- torcia che lampeggia

    private void ask(boolean on, long now) {
        torch = on;
        askedAt = now;
        effect = 0;
        if (on) {
            switchedOn = now;
        } else {
            asked = asked + 1;
        }
    }

    private void blink(byte[] luma, long now) {
        if (light == Light.LIT && inDark) {
            closeCycle();
            inDark = false;
            phaseStart = now;
            pass(luma);
        } else if (light == Light.DARK) {
            if (!inDark) {
                inDark = true;
                phaseStart = now;
                shotCount = 0;
            }
            shoot(luma, now);
        }
        if (light == Light.LIT && recentSpeed(now) > SHAKY_SPEED || wasted >= 2) {
            finish(now);
            return;
        }
        schedule(now);
        progress = Math.max(progress, Math.min(1, 0.1 + 0.9 * useful / wanted));
    }

    /** Tiene il primo e l'ultimo fotogramma buono di ogni buio. */
    private void shoot(byte[] luma, long now) {
        int place = Math.min(shotCount, 1);
        if (shots[place].length != luma.length) {
            shots[place] = new byte[luma.length];
        }
        System.arraycopy(luma, 0, shots[place], 0, luma.length);
        shotTime[place] = now;
        shotCount = shotCount + 1;
    }

    /**
     * Decide quando chiedere la prossima luce o il prossimo buio. Il primo giro aspetta di vedere
     * ogni cambiamento nelle immagini e misura i ritardi; i successivi chiedono in anticipo, così
     * un telefono lento non allunga il confronto.
     */
    private void schedule(long now) {
        boolean arrived = light != Light.MIXED && inDark != torch;
        if (effect == 0 && (light == Light.MIXED || arrived)) {
            effect = Math.max(1, now - askedAt);
        }
        long clean = now - phaseStart;
        if (!timed) {
            if (!arrived) {
                if (now - askedAt > ANSWER_NS) {
                    silent(now);
                }
                return;
            }
            if (clean < CLEAN_NS / 2) {
                return;
            }
            if (!torch) {
                effectOff = effect;
                settleOff = phaseStart - askedAt;
                if (clean >= CLEAN_NS * 2 / 3 && now - switchedOn >= SWITCH_NS) {
                    ask(true, now);
                }
                return;
            }
            long settleOn = phaseStart - askedAt;
            darkSpan = Math.max(0, settleOff + CLEAN_NS - effect);
            litSpan = Math.max(0, settleOn + CLEAN_NS - effectOff);
            long spare = SWITCH_NS - darkSpan - litSpan;
            if (spare > 0) {
                darkSpan = darkSpan + spare / 2;
                litSpan = litSpan + spare / 2;
            }
            timed = true;
            nextAsk = now;
        }
        if (torch && asked >= wanted) {
            if (arrived && useful + wasted >= asked && clean >= CLEAN_NS / 2) {
                if (useful < wanted && wanted < MAX_CYCLES && wasted > 0) {
                    wanted = wanted + 1;
                    nextAsk = now;
                } else {
                    finish(now);
                }
            } else if (now - askedAt > ANSWER_NS) {
                finish(now);
            }
        }
        if (stage == Stage.BLINK && now >= nextAsk && (asked < wanted || !torch)) {
            if (torch) {
                long extra = 0;
                if (asked == 2) {
                    extra = EXTRA_NS;
                }
                ask(false, now);
                nextAsk = Math.max(now + darkSpan + extra, switchedOn + SWITCH_NS);
            } else if (now - switchedOn >= SWITCH_NS) {
                long extra = 0;
                if (asked == 2) {
                    extra = EXTRA_NS;
                }
                ask(true, now);
                nextAsk = now + litSpan + extra;
            }
        }
    }

    /** La luce non cambia: o la stanza è troppo chiara, o la torcia non risponde. */
    private void silent(long now) {
        if (!torch) {
            tooBright = true;
            tooBrightSince = now;
            tooBrightLevel = lit;
        }
        interrupt(now);
        shaken = false;
    }

    /** La luce è tornata: per ogni puntino, c'era prima, c'è ancora, e nel buio mancava? */
    private void closeCycle() {
        boolean good = shotCount > 0;
        if (good) {
            useful = useful + 1;
            wasted = 0;
        } else {
            wasted = wasted + 1;
        }
        int count = Math.min(shotCount, 2);
        long after = pastTime[past];
        long before = pastTime[(past - 1 + HISTORY) % HISTORY];
        for (GlintsTrack track : tracks) {
            // L'ultima osservazione è quella di adesso: seen o missed la contano già
            int seenBefore = track.seen;
            int missedBefore = track.missed;
            if (track.present) {
                seenBefore = seenBefore - 1;
            } else {
                missedBefore = missedBefore - 1;
            }
            boolean steady = seenBefore > 0 && seenBefore >= 2 * missedBefore;
            if (good) {
                boolean glowing = false;
                for (int shot = 0; shot < count; shot++) {
                    double part = (after - shotTime[shot]) / (double) Math.max(1, after - before);
                    double x = track.x - track.gapX * part;
                    double y = track.y - track.gapY * part;
                    double radius = SAME_DEGREES * pixelsPerDegree * 0.8;
                    // Anche nello stesso punto del sensore: i pixel caldi non seguono la scena
                    double least = Math.max(GlintsSpots.GLOW, 0.35 * track.contrast);
                    if (spots.glow(shots[shot], x, y, radius, track.size) > least
                            || spots.glow(shots[shot], track.x, track.y, radius, track.size)
                            > least) {
                        glowing = true;
                    }
                }
                if (glowing) {
                    track.glows = track.glows + 1;
                } else if (steady && track.present) {
                    track.positives = track.positives + 1;
                }
            }
            track.seen = 0;
            track.missed = 0;
            if (track.present) {
                track.seen = 1;
            }
        }
        // Un candidato che brilla al buio è una luce: lascia il posto agli altri
        for (int index = tracks.size() - 1; index >= 0; index--) {
            if (tracks.get(index).id == 0 && tracks.get(index).glows >= 2) {
                tracks.remove(index);
            }
        }
    }

    // ---------------------------------------------------------------- luce fissa

    private void steady(byte[] luma, long now) {
        if (recentSpeed(now) > SHAKY_SPEED) {
            interrupt(now);
            return;
        }
        long elapsed = now - since - LOCK_NS;
        if (now - phaseStart >= 250 * MS) {
            phaseStart = now;
            pass(luma);
        }
        progress = Math.min(1, 0.1 + 0.9 * elapsed / STEADY_NS);
        if (elapsed >= STEADY_NS) {
            useful = CYCLES;
            for (GlintsTrack track : tracks) {
                if (track.seen >= 9 * track.missed && track.passes * 4 >= passes * 3) {
                    track.positives = CYCLES;
                }
            }
            finish(now);
        }
    }

    // ---------------------------------------------------------------- fine del confronto

    private void interrupt(long now) {
        stage = Stage.RETURN;
        shaken = true;
        since = now;
        movingUntil = now;
        forget();
    }

    /** Toglie i candidati mai diventati segni. */
    private void forget() {
        for (int index = tracks.size() - 1; index >= 0; index--) {
            if (tracks.get(index).id == 0) {
                tracks.remove(index);
            }
        }
    }

    private void comeBack(long now) {
        if (!torch && now - switchedOn >= SWITCH_NS) {
            ask(true, now);
        }
        if (torch && (light == Light.LIT || now - askedAt > ANSWER_NS)) {
            stage = Stage.WATCH;
            movingUntil = now;
        }
    }

    private void finish(long now) {
        if (useful < POSITIVES) {
            interrupt(now);
            return;
        }
        int confirmed = 0;
        for (int index = tracks.size() - 1; index >= 0; index--) {
            GlintsTrack track = tracks.get(index);
            boolean certain = track.positives >= POSITIVES && track.glows <= 1
                && track.good * 2 >= track.passes;
            if (track.glows >= 2) {
                // Brilla anche a torcia spenta: è una luce, non un riflesso
                tracks.remove(index);
            } else if (certain) {
                confirmed = confirmed + 1;
                if (newView || track.id == 0) {
                    track.views = track.views + 1;
                }
                if (track.id == 0) {
                    track.id = nextId;
                    nextId = nextId + 1;
                    track.absent = 0;
                    track.takePatch(motion);
                }
            }
        }
        forget();
        sortTracks();
        more = tracks.size() > MAX_MARKS;
        while (tracks.size() > MAX_MARKS) {
            tracks.remove(tracks.size() - 1);
        }
        crowded = confirmed > GlintsSpots.MANY || crowd > GlintsSpots.MANY * crowdPasses;
        checked = true;
        newView = false;
        travel = 0;
        checkedX = placeX;
        checkedY = placeY;
        progress = 1;
        since = now;
        stage = Stage.RETURN;
        comeBack(now);
    }

    /**
     * Prima i più forti, poi i più confermati. Le viste da sole premiano viti e superfici
     * bombate, che brillano da ogni posto: un obiettivo si vede solo dentro il suo cono, e il suo
     * riflesso, che torna tutto verso la torcia, è di solito il più forte.
     */
    private void sortTracks() {
        Collections.sort(tracks, new Comparator<GlintsTrack>() {
            @Override
            public int compare(GlintsTrack first, GlintsTrack second) {
                if (first.flux != second.flux) {
                    return Double.compare(second.flux, first.flux);
                }
                return Integer.compare(second.views, first.views);
            }
        });
    }

    // ---------------------------------------------------------------- suggerimento

    /**
     * Che cosa dire adesso. Precedenza: il confronto in corso; poi ciò che impedisce di guardare;
     * poi ciò che l'ultimo confronto ha trovato; infine fermarsi o spostarsi.
     */
    private Hint wish(long now) {
        if (stage != Stage.WATCH && stage != Stage.RETURN) {
            return Hint.CHECKING;
        }
        if (now - firstTime < START_NS) {
            return Hint.STARTING;
        }
        if (tooDark) {
            return Hint.TOO_DARK;
        }
        if (tooClose) {
            return Hint.TOO_CLOSE;
        }
        if (tooBright) {
            return Hint.TOO_BRIGHT;
        }
        if (shaken) {
            return Hint.HOLD;
        }
        if (checked && crowded) {
            return Hint.CROWDED;
        }
        if (hasMarks()) {
            return Hint.CHECK;
        }
        if (checked) {
            return Hint.MOVE;
        }
        return Hint.HOLD;
    }

    /** Un suggerimento resta almeno un secondo, altrimenti non si fa in tempo a leggerlo. */
    private void suggest(long now) {
        Hint wish = wish(now);
        if (wish != hint && (wish == Hint.CHECKING || hint == Hint.CHECKING
                || now - hintSince >= HINT_NS)) {
            hint = wish;
            hintSince = now;
        }
    }

    private boolean hasMarks() {
        for (GlintsTrack track : tracks) {
            if (track.id > 0) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- risultati

    /** Vero se da adesso la torcia deve essere accesa. Mai più di due accensioni al secondo. */
    public synchronized boolean torch() {
        return torch;
    }

    /** Vero durante un confronto: esposizione e fuoco vanno tenuti fermi. */
    public synchronized boolean checking() {
        return stage != Stage.WATCH;
    }

    /** Vero se l'ultima immagine è illuminata per intero: sullo schermo vanno solo queste. */
    public synchronized boolean visible() {
        return light == Light.LIT;
    }

    /** Riflessi da controllare, nella posizione che hanno nell'ultima immagine illuminata. */
    public synchronized List<Mark> marks() {
        List<Mark> marks = new ArrayList<Mark>();
        for (GlintsTrack track : tracks) {
            if (track.id > 0) {
                marks.add(new Mark(track.id, track.x / width, track.y / height, track.size / width,
                    track.views, track.sliding));
            }
        }
        return marks;
    }

    /** Vero se l'ultimo confronto ha confermato più riflessi di quelli segnati: va detto. */
    public synchronized boolean hasMore() {
        return more;
    }

    public synchronized Hint hint() {
        return hint;
    }

    /** A che punto è il confronto in corso, da 0 a 1. */
    public synchronized double progress() {
        return progress;
    }

    /** Ripete il confronto nel punto in cui ci si trova. */
    public synchronized void again() {
        again = true;
    }

    /** Luminosità media (0-255) delle ultime immagini con la luce della torcia. */
    public synchronized double lit() {
        return lit;
    }

    /** Luminosità media (0-255) delle ultime immagini senza la luce della torcia. */
    public synchronized double dark() {
        return dark;
    }

    /** Quanto si muove l'inquadratura, in larghezze dell'immagine al secondo. */
    public synchronized double speed() {
        return speed;
    }
}
