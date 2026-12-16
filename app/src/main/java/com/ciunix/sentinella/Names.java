package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Capisce che tipo di apparecchio è dal nome con cui si presenta ("iPhone di Anna",
 * "HP LaserJet"). Il nome lo sceglie l'apparecchio: aiuta a capire che cos'è, ma non prova
 * nulla e non deve mai cancellare un sospetto.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Names {

    // Cercate solo a inizio parola; lo spazio finale chiede la parola intera. L'ordine conta:
    // "Galaxy Watch" è un orologio, "Galaxy Buds" sono auricolari, "Galaxy S24" un telefono
    private static final Map<Symbol, String[]> WORDS = new LinkedHashMap<Symbol, String[]>();

    static {
        WORDS.put(Symbol.WATCH, new String[] {
            "watch", "band", "fitbit", "garmin", "forerunner", "fenix", "versa", "amazfit",
            "whoop", "orologio", "braccialetto"
        });
        WORDS.put(Symbol.HEADPHONES, new String[] {
            "airpods", "buds", "earbuds", "headphone", "headset", "earphone", "cuffie",
            "auricolari", "wh 1000", "wf 1000", "wh ch", "wf c", "bose qc", "jabra", "jbl tune",
            "soundcore", "freebuds", "beats", "sennheiser", "momentum"
        });
        WORDS.put(Symbol.TV, new String[] {
            "tv ", "bravia", "webos", "lgwebostv", "androidtv", "appletv", "roku", "smarttv",
            "firetv", "chromecast"
        });
        WORDS.put(Symbol.VACUUM, new String[] {
            "roomba", "irobot", "roborock", "deebot", "ecovacs", "dreame", "vacuum",
            "aspirapolvere"
        });
        WORDS.put(Symbol.SPEAKER, new String[] {
            "soundbar", "speaker", "altoparlante", "homepod", "sonos", "jbl", "soundlink",
            "boom ", "marshall", "echo ", "nest mini", "nest audio", "nest hub", "google home"
        });
        WORDS.put(Symbol.PRINTER, new String[] {
            "laserjet", "officejet", "deskjet", "epson", "ecotank", "workforce", "pixma",
            "canon", "brother", "kyocera", "lexmark", "xerox", "ricoh", "printer", "stampante"
        });
        WORDS.put(Symbol.CONSOLE, new String[] {
            "playstation", "ps3 ", "ps4", "ps5", "xbox", "nintendo"
        });
        WORDS.put(Symbol.STORAGE, new String[] {
            "synology", "diskstation", "qnap", "nas ", "truenas", "readynas", "mycloud"
        });
        WORDS.put(Symbol.PHONE, new String[] {
            "iphone", "ipad", "android", "galaxy", "redmi", "oneplus", "oppo", "realme", "pixel",
            "xperia", "moto g", "moto e", "smartphone", "telefono", "cellulare", "tablet",
            "phone "
        });
        WORDS.put(Symbol.COMPUTER, new String[] {
            "macbook", "imac", "mac mini", "macmini", "mac studio", "mac pro", "mac di",
            "desktop", "laptop", "notebook", "thinkpad", "ideapad", "pc ", "computer", "windows",
            "ubuntu", "workstation", "chromebook"
        });
        WORDS.put(Symbol.SMART, new String[] {
            "sonoff", "meross", "smartplug", "smart plug", "wled", "raspberry", "switchbot",
            "govee", "shelly", "tuya", "smartlife", "hue "
        });
    }

    /** Tipi a cui il nome fa pensare, dal più probabile; vuoto se non dice nulla. */
    public static List<Symbol> guess(String name) {
        List<Symbol> found = new ArrayList<Symbol>();
        if (name == null) {
            return found;
        }
        // Solo lettere e cifre, con uno spazio ai lati: così si riconosce l'inizio di parola
        String plain = " " + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim()
            + " ";
        for (Map.Entry<Symbol, String[]> entry : WORDS.entrySet()) {
            for (String word : entry.getValue()) {
                if (plain.contains(" " + word)) {
                    found.add(entry.getKey());
                    break;
                }
            }
        }
        return found;
    }
}
