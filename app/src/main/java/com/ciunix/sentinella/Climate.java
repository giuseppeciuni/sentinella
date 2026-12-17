package com.ciunix.sentinella;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Un climatizzatore, qualunque lingua parli: i tasti, i gradi con i loro limiti, i gradini d'aria
 * e la frase che dice come sta. Chi la estende sa solo leggere lo stato e mandarne uno nuovo.
 * Ogni tocco rilegge prima lo stato, perché il telecomando vero può averlo cambiato, e chiede una
 * cosa sola: tutto il resto resta com'era. Scegliere un modo accende anche: chi tocca «Freddo»
 * vuole il freddo.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class Climate extends Dialect {

    static final int FIND_MS = 3000;
    private static final int OPEN_MS = 8000;
    private static final int PRESS_MS = 8000;
    private static final int LEAST = 16;
    private static final int MOST = 30;
    /** Gradino d'aria che l'apparecchio non dice. */
    static final int UNKNOWN = -1;

    /** Come sta, o come lo si vuole. */
    static class Status {
        boolean on = false;
        /** AUTO, COOL, HEAT, DRY o FAN; null se è un altro modo. */
        RemoteKey mode = null;
        /** Gradi chiesti: NaN se non li dice, o se in quel modo non si scelgono. */
        double wanted = Double.NaN;
        /** Gradi in casa, NaN se non li dice. */
        double room = Double.NaN;
        /** Gradino d'aria, da uno in su; zero se è automatica, UNKNOWN se non lo dice. */
        int air = UNKNOWN;

        private Status copy() {
            Status copy = new Status();
            copy.on = on;
            copy.mode = mode;
            copy.wanted = wanted;
            copy.room = room;
            copy.air = air;
            return copy;
        }
    }

    final Line line;
    /** Quanti gradini d'aria ha. */
    private final int levels;
    /** Null finché non si legge, e quando non si sa se un comando è arrivato. */
    private volatile Status status = null;

    Climate(Target target, int levels) {
        super(target);
        this.line = new Line(target);
        this.levels = levels;
    }

    /**
     * Legge come sta. all: anche i gradi in casa, se per averli serve una domanda in più. Un
     * errore se non si capisce: allora non si manda nulla.
     */
    abstract Status read(boolean all) throws IOException;

    /**
     * Manda, una volta sola, ciò che il tasto ha cambiato rispetto all'ultima lettura. Può
     * correggere next: passando a un modo, certi apparecchi riprendono i gradi di quel modo.
     */
    abstract Reply send(RemoteKey key, Status next) throws IOException;

    @Override
    Reply open(Prompt prompt) throws IOException {
        line.mend();
        line.within(OPEN_MS);
        status = read(true);
        return Reply.DONE;
    }

    @Override
    Reply press(RemoteKey key) throws IOException {
        if (!keys().contains(key)) {
            return Reply.REFUSED;
        }
        line.within(PRESS_MS);
        Status before = status;
        Status now = read(false);
        if (Double.isNaN(now.room) && before != null) {
            now.room = before.room;
        }
        status = now;
        Status next = now.copy();
        if (!change(next, key)) {
            return Reply.REFUSED;
        }
        // Se la risposta si perde non si sa più come sta
        status = null;
        Reply reply = send(key, next);
        if (reply == Reply.REFUSED) {
            status = now;
        } else {
            status = next;
        }
        return reply;
    }

    /** Applica un tasto. Falso se adesso non ha senso, come un grado in più mentre deumidifica. */
    private boolean change(Status next, RemoteKey key) {
        switch (key) {
            case ON:
                next.on = true;
                return true;
            case OFF:
                next.on = false;
                return true;
            case WARMER:
                // Chi è già oltre il limite non va riportato indietro: sarebbe il verso sbagliato
                next.wanted = Math.min(next.wanted + 1, Math.max(MOST, next.wanted));
                return !Double.isNaN(next.wanted);
            case COOLER:
                next.wanted = Math.max(next.wanted - 1, Math.min(LEAST, next.wanted));
                return !Double.isNaN(next.wanted);
            case FAN_UP:
                next.air = air(next.air, 1);
                return next.air != UNKNOWN;
            case FAN_DOWN:
                next.air = air(next.air, -1);
                return next.air != UNKNOWN;
            default:
                next.mode = key;
                next.on = true;
                return true;
        }
    }

    /**
     * Il gradino d'aria accanto a quello di adesso. L'automatica sta a metà scala, al posto del
     * gradino di mezzo: così gli stessi due tasti bastano anche per tornarci.
     */
    private int air(int now, int change) {
        double middle = (levels + 1) / 2.0;
        if (now == UNKNOWN) {
            return UNKNOWN;
        }
        if (now == 0 && change > 0) {
            return (int) Math.floor(middle + 1);
        }
        if (now == 0) {
            return (int) Math.ceil(middle - 1);
        }
        int next = Math.max(1, Math.min(levels, now + change));
        if (now != middle && (now - middle) * (next - middle) <= 0) {
            return 0;
        }
        return next;
    }

    @Override
    String state(Lang lang) {
        Status now = status;
        if (now == null) {
            return "";
        }
        StringBuilder text = new StringBuilder(lang.pick("Spento", "Off"));
        if (now.on) {
            text = new StringBuilder(lang.pick("Acceso", "On"));
            if (now.mode != null) {
                text.append(", ").append(now.mode.label(lang).toLowerCase(Locale.ROOT));
            }
            if (!Double.isNaN(now.wanted)) {
                text.append(", ").append(degrees(now.wanted, lang));
            }
        }
        if (!Double.isNaN(now.room)) {
            text.append(lang.pick(", in casa ", ", room ")).append(degrees(now.room, lang));
        }
        if (now.on && now.air > 0) {
            text.append(lang.pick(", aria ", ", air ")).append(now.air)
                .append(lang.pick(" di ", " of ")).append(levels);
        }
        return text.toString();
    }

    private static String degrees(double value, Lang lang) {
        if (value == Math.rint(value)) {
            return (int) value + "°";
        }
        String text = String.format(Locale.ROOT, "%.1f", value);
        return lang.pick(text.replace('.', ','), text) + "°";
    }

    @Override
    void close() {
        line.cut();
    }

    /** I tasti di chi sa fare tutto. */
    static List<RemoteKey> allKeys() {
        return Collections.unmodifiableList(Arrays.asList(RemoteKey.ON, RemoteKey.OFF,
            RemoteKey.WARMER, RemoteKey.COOLER, RemoteKey.AUTO, RemoteKey.COOL, RemoteKey.HEAT,
            RemoteKey.DRY, RemoteKey.FAN, RemoteKey.FAN_UP, RemoteKey.FAN_DOWN));
    }
}
