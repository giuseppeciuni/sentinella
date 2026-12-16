package com.ciunix.sentinella;

import java.util.ArrayList;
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

    /**
     * width, height: misure delle immagini, sempre le stesse.
     * degrees: ampiezza in gradi di ciò che la fotocamera inquadra nel senso della larghezza.
     * blinking: falso se la torcia deve restare accesa fissa. Manca allora il confronto con il
     * buio, e vengono segnate anche lampade e spie.
     */
    public Glints(int width, int height, double degrees, boolean blinking) {
    }

    /**
     * Esamina un fotogramma. luma: i grigi, riga per riga, senza spazi fra una riga e l'altra; si
     * può riusare subito dopo. timeNs: quando è stato preso, sempre crescente. Qualche fotogramma
     * può mancare.
     */
    public synchronized void add(byte[] luma, long timeNs) {
    }

    /** Vero se da adesso la torcia deve essere accesa. Mai più di due accensioni al secondo. */
    public synchronized boolean torch() {
        return true;
    }

    /** Vero durante un confronto: esposizione e fuoco vanno tenuti fermi. */
    public synchronized boolean checking() {
        return false;
    }

    /** Vero se l'ultima immagine è illuminata per intero: sullo schermo vanno solo queste. */
    public synchronized boolean visible() {
        return true;
    }

    /** Riflessi da controllare, nella posizione che hanno nell'ultima immagine illuminata. */
    public synchronized List<Mark> marks() {
        return new ArrayList<Mark>();
    }

    public synchronized Hint hint() {
        return Hint.STARTING;
    }

    /** A che punto è il confronto in corso, da 0 a 1. */
    public synchronized double progress() {
        return 0;
    }

    /** Ripete il confronto nel punto in cui ci si trova. */
    public synchronized void again() {
    }

    /** Luminosità media (0-255) delle ultime immagini con la luce della torcia. */
    public synchronized double lit() {
        return 0;
    }

    /** Luminosità media (0-255) delle ultime immagini senza la luce della torcia. */
    public synchronized double dark() {
        return 0;
    }

    /** Quanto si muove l'inquadratura, in larghezze dell'immagine al secondo. */
    public synchronized double speed() {
        return 0;
    }
}
