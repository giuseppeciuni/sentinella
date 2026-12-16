package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * La guida: tutte le spiegazioni e i passi dell'app, in un posto solo e in due lingue.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Guide {

    /** Un capitolo. */
    public enum Topic {
        START, RADAR, WIFI, BLUETOOTH, TRACKERS, LOOK, FOUND, LIMITS, WATCH, DATA
    }

    private Guide() {
    }

    public static String title(Topic topic, Lang lang) {
        switch (topic) {
            case START:
                return lang.pick("Per cominciare", "Getting started");
            case RADAR:
                return lang.pick("Leggere il radar", "Reading the radar");
            case WIFI:
                return "Wi-Fi";
            case BLUETOOTH:
                return "Bluetooth";
            case TRACKERS:
                return lang.pick("Tracker", "Trackers");
            case LOOK:
                return lang.pick("Cercare a vista", "Looking around");
            case FOUND:
                return lang.pick("Se trovi qualcosa", "If you find something");
            case LIMITS:
                return lang.pick("Che cosa non vedo", "What I cannot see");
            case WATCH:
                return lang.pick("Controllo continuo e avvisi", "Continuous check and alerts");
            default:
                return lang.pick("I tuoi dati", "Your data");
        }
    }

    /** I passi di un capitolo. */
    public static List<Advice.Step> steps(Topic topic, Lang lang) {
        if (topic == Topic.LOOK) {
            return Advice.lookAround(lang);
        }
        if (topic == Topic.LIMITS) {
            return Advice.blindSpots(lang);
        }
        return new ArrayList<Advice.Step>();
    }

    /** Il capitolo di una sezione: lo apre il punto interrogativo in alto. */
    public static Topic of(Section section) {
        switch (section) {
            case WIFI:
                return Topic.WIFI;
            case BLUETOOTH:
                return Topic.BLUETOOTH;
            case TRACKERS:
                return Topic.TRACKERS;
            case ROOM:
                return Topic.LOOK;
            default:
                return Topic.START;
        }
    }
}
