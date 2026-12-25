package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Le regole del telecomando Bluetooth: quali funzioni di un apparecchio accettano un comando, quali
 * non si toccano mai, quali apparecchi non si comandano da qui, e i comandi uguali per tutti che lo
 * standard prevede. I codici di tutti gli altri comandi li conosce solo chi ha fatto l'apparecchio.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class BleRules {

    // Proprietà di una funzione, come le numera lo standard (e Android con lui)
    static final int READ = 0x02;
    static final int WRITE_SILENT = 0x04;
    static final int WRITE = 0x08;
    static final int NOTIFY = 0x10;
    static final int INDICATE = 0x20;

    /** Perché una funzione che accetta comandi non si comanda da qui. */
    enum Limit {
        NONE,
        /** Android la tiene per sé: a un'app risponde sempre di no. */
        ANDROID,
        /** Cambia il programma dell'apparecchio: un errore lo rompe per sempre. */
        UPDATE,
        /** Regola il collegamento o gli accoppiamenti, non l'apparecchio. */
        LINK
    }

    /** Una funzione dell'apparecchio: per lo standard, una caratteristica. */
    static class Function {
        final UUID service;
        final UUID id;
        /** Quale, fra quelle uguali nello stesso servizio: quasi sempre 0. */
        final int number;
        final int properties;
        /** Come un pulsante salvato la ritrova al prossimo collegamento. */
        final String target;
        /** Come la chiama l'apparecchio, vuoto se non lo dice. */
        String label = "";

        Function(UUID service, UUID id, int number, int properties) {
            this.service = service;
            this.id = id;
            this.number = number;
            this.properties = properties;
            this.target = "gatt/" + service + "/" + id + "/" + number;
        }

        /** Una porta seriale del Bluetooth classico: si scrive, e non conferma. */
        Function(UUID port) {
            this.service = port;
            this.id = port;
            this.number = 0;
            this.properties = WRITE_SILENT;
            this.target = "serial/" + port;
        }

        boolean can(int property) {
            return (properties & property) != 0;
        }

        boolean accepts() {
            return can(WRITE | WRITE_SILENT);
        }
    }

    /** Un comando dello standard, uguale per ogni marca. */
    static class Ready {
        final String name;
        final Function function;
        /** Null per l'ora: si calcola quando si manda. */
        final byte[] code;

        Ready(String name, Function function, byte[] code) {
            this.name = name;
            this.function = function;
            this.code = code;
        }
    }

    private static final String BASE = "-0000-1000-8000-00805f9b34fb";

    /**
     * Servizi che Android non lascia usare alle app, letti in GattService di AOSP: tastiere e mouse
     * (tutte le versioni), chiavi di sicurezza, telecomandi Android TV e, dalla 14, LE Audio.
     */
    private static final Set<UUID> ANDROID = ids("1812", "fffd", "1843", "1844", "1845", "1846",
        "184e", "184f", "1850", "1854", "ab5e0001-5a21-4f05-bc7d-af01f617b664");
    /** Dati del collegamento, chiavi degli accoppiamenti, ingresso in una rete mesh. */
    private static final Set<UUID> LINK = ids("1800", "1801", "181e", "1827");
    /**
     * Servizi e funzioni che cambiano il programma dell'apparecchio. Letti alla fonte: Nordic (le
     * prime tre righe, con il 0xFE59 che il Bluetooth SIG le assegna), Zephyr, Espressif, Dialog,
     * Texas Instruments, Microchip. I rimanenti (Silicon Labs, ST, Telink, Infineon, Realtek) sono
     * noti ma non riletti in un documento del produttore: una riga di troppo toglie una funzione
     * che nessuno usa, una di meno può rompere un apparecchio.
     */
    private static final Set<UUID> UPDATE = ids("fe59", "00001530-1212-efde-1523-785feabcd123",
        "8e400001-f315-4f60-9fb8-838830daea50",
        "8d53dc1d-1db7-4cd3-868b-8a527460aa84", "8018", "8020", "8021", "8022", "8023", "fef5",
        "f000ffc0-0451-4000-b000-000000000000", "f000ffd0-0451-4000-b000-000000000000",
        "4d434850-253d-46b3-9923-e61b8e8215d7",
        "1d14d6ee-fd63-4fa1-bfa4-8f47b42119f0", "0000fe20-cc7a-482a-984a-7f2ed5b3e58f",
        "00010203-0405-0607-0809-0a0b0c0d1912", "00060000-f8ce-11e4-abf4-0002a5d5c51b",
        "0000d0ff-3c17-d293-8e48-14fe2e4da212");
    /**
     * Apparecchi medici: microinfusori, glicemia, pressione, apparecchi acustici, defibrillatori,
     * stimolatori. Servizi dello standard e codici che il Bluetooth SIG assegna ai loro produttori.
     */
    private static final Set<UUID> MEDICAL = ids("1808", "1809", "1810", "181f", "1822", "183a",
        "183c", "183d", "1840", "1854", "febc", "fe81", "fe82", "fca8", "fca9", "fe72", "fe73",
        "fde3", "fd86", "fd75", "fd76", "fdfa", "fdfb", "fe22", "fe23", "fe3d", "fe3e", "fd26",
        "fdc6", "fdc7", "fdcf", "fda5", "fd56", "fefe", "fd71", "fd20", "fcfe", "fe52", "fc38",
        "fc36", "fcce", "fcd3", "fdf0");
    /** Tracker: di loro si occupano Chime e TileTalk, e fanno soltanto suonare. */
    private static final Set<UUID> TRACKER = ids("fd5a", "feed", "feec", "fd84", "fcb2", "fd44",
        "15190001-12f4-c226-88ed-2ac5579f2a85", "7dfc9000-7d1c-4951-86aa-8d9728f8d66c");

    // Tipi dell'elenco Class of Device: le prime cifre dicono il genere, le altre quale
    private static final int MAJOR = 0x1F00;
    private static final int PHONE = 0x0200;
    private static final int NETWORK = 0x0300;
    private static final int IMAGING = 0x0600;
    private static final int HEALTH = 0x0900;
    private static final int VIDEO_CAMERA = 0x0430;
    private static final int CAMCORDER = 0x0434;
    /** Fra stampanti, scanner e schermi, chi fa foto. */
    private static final int TAKES_PHOTOS = 0x0020;

    private static final UUID ALERT = id("2a06");
    private static final UUID CLOCK = id("2a2b");
    private static final UUID DEVICE_NAME = id("2a00");
    /** Il nome che si scrive nell'apparecchio: lo standard ne accetta di più, i chip no. */
    static final int MAX_DEVICE_NAME = 20;
    /** Valori dal vivo letti in una volta: di più rallentano i comandi. */
    static final int MAX_SENSES = 6;
    /** Funzioni lette per mostrare lo stato dei pulsanti. */
    static final int MAX_STATES = 12;
    /** Porta seriale del Bluetooth classico (Serial Port Profile). */
    static final UUID PORT = id("1101");
    /** Le porte seriali: quella dello standard e le due più copiate a basso consumo. */
    private static final List<UUID> SERIAL = Arrays.asList(PORT, id("ffe1"),
        id("6e400002-b5a3-f393-e0a9-e50e24dcca9e"));

    private BleRules() {
    }

    private static Set<UUID> ids(String... texts) {
        Set<UUID> found = new HashSet<UUID>();
        for (String text : texts) {
            found.add(id(text));
        }
        return found;
    }

    /** Un identificatore scritto per intero, o le quattro cifre di uno dello standard. */
    static UUID id(String text) {
        if (text.length() == 4) {
            return UUID.fromString("0000" + text + BASE);
        }
        return UUID.fromString(text);
    }

    /** Le quattro cifre di un identificatore dello standard, -1 se è del produttore. */
    static int codeOf(UUID id) {
        String text = id.toString();
        if (text.startsWith("0000") && text.endsWith(BASE)) {
            return Integer.parseInt(text.substring(4, 8), 16);
        }
        return -1;
    }

    /** Come lo si scrive: "0x2A06" se è dello standard, altrimenti per intero. */
    static String shortOf(UUID id) {
        if (codeOf(id) >= 0) {
            return Facts.hexNumber(codeOf(id), 4);
        }
        return id.toString().toUpperCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- limiti

    /**
     * Perché non si comanda da qui, da ciò che l'apparecchio dice di essere: la «classe» del
     * Bluetooth classico (Class of Device, Bluetooth SIG), che Android ricorda da quando lo si è
     * accoppiato. Null se si può, o se non la dice (0): allora decidono le sue funzioni.
     */
    static String refusal(int declared, Lang lang) {
        int major = declared & MAJOR;
        if (major == HEALTH) {
            return medical(lang);
        }
        boolean camera = declared == VIDEO_CAMERA || declared == CAMCORDER
            || (major == IMAGING && (declared & TAKES_PHOTOS) != 0);
        if (major == PHONE || major == NETWORK || camera) {
            return lang.pick("Dice di essere un telefono, un router o una telecamera: da qui non "
                + "si comanda.",
                "It says it is a phone, a router or a camera: it cannot be controlled from here.");
        }
        return null;
    }

    private static String medical(Lang lang) {
        return lang.pick("Ha le funzioni di un apparecchio medico o acustico: un codice "
            + "sbagliato può fare del male a chi lo porta. Da qui non si comanda.",
            "It has the functions of a medical or hearing device: a wrong code could hurt "
            + "whoever wears it. It cannot be controlled from here.");
    }

    /** Lo stesso, dalle funzioni che offre. */
    static String refusal(Collection<UUID> services, Lang lang) {
        for (UUID service : services) {
            if (MEDICAL.contains(service)) {
                return medical(lang);
            }
        }
        for (UUID service : services) {
            if (TRACKER.contains(service)) {
                return lang.pick("È un tracker: da qui si può solo farlo suonare, dalla sua "
                    + "scheda.",
                    "It is a tracker: from here it can only be made to ring, on its own page.");
            }
        }
        return null;
    }

    static Limit limit(Function function) {
        if (UPDATE.contains(function.service) || UPDATE.contains(function.id)) {
            return Limit.UPDATE;
        }
        if (ANDROID.contains(function.service)) {
            return Limit.ANDROID;
        }
        if (LINK.contains(function.service)) {
            return Limit.LINK;
        }
        return Limit.NONE;
    }

    /** Le funzioni a cui un pulsante può parlare. */
    static List<Function> usable(Collection<Function> all) {
        List<Function> found = new ArrayList<Function>();
        for (Function function : all) {
            if (function.accepts() && limit(function) == Limit.NONE) {
                found.add(function);
            }
        }
        return found;
    }

    /**
     * Le funzioni a cui si può scrivere: quelle dei pulsanti, più il nome dell'apparecchio, che
     * sta fra i dati del collegamento ma è suo.
     */
    static List<Function> writable(Collection<Function> all) {
        List<Function> found = usable(all);
        Function name = nameOf(all);
        if (name != null) {
            found.add(name);
        }
        return found;
    }

    /** Perché non si usa, per la scheda tecnica; vuoto se si usa. */
    static String why(Limit limit, Lang lang) {
        switch (limit) {
            case ANDROID:
                return lang.pick("la tiene per sé Android", "reserved to Android");
            case UPDATE:
                return lang.pick("cambia il programma dell'apparecchio: mai da qui",
                    "changes the device's software: never from here");
            case LINK:
                return lang.pick("regola il collegamento, non l'apparecchio",
                    "manages the connection, not the device");
            default:
                return "";
        }
    }

    /**
     * Le porte di un apparecchio classico a cui si può scrivere, fra i servizi che dichiara: la
     * seriale dello standard per prima, poi quelle del produttore. Le altre dello standard (audio,
     * telefonate, rubrica) le usa Android.
     */
    static List<Function> ports(Collection<UUID> declared) {
        List<Function> found = new ArrayList<Function>();
        for (UUID port : declared) {
            if (port.equals(PORT)) {
                found.add(0, new Function(port));
            } else if (codeOf(port) < 0) {
                found.add(new Function(port));
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- nomi

    /** Un nome per chi legge: quello che dà l'apparecchio, o ciò che se ne sa. */
    static String name(Function function, Lang lang) {
        if (!function.label.isEmpty()) {
            return function.label;
        }
        if (function.id.equals(ALERT)) {
            return lang.pick("Avviso", "Alert");
        }
        if (function.id.equals(CLOCK)) {
            return lang.pick("Orologio", "Clock");
        }
        if (SERIAL.contains(function.id)) {
            return lang.pick("Porta seriale", "Serial port");
        }
        if (codeOf(function.id) >= 0) {
            return lang.pick("Funzione ", "Function ") + shortOf(function.id);
        }
        return lang.pick("Funzione ", "Function ")
            + function.id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /** Che cosa vuol dire un no dell'apparecchio: i codici sono quelli dello standard (ATT). */
    static String failure(int status, Lang lang) {
        String code = " (" + Facts.hexNumber(status, 2) + ")";
        switch (status) {
            case 0x03:
                return lang.pick("questa funzione adesso non accetta comandi",
                    "this function does not accept commands right now") + code;
            case 0x05:
            case 0x08:
            case 0x0F:
                return lang.pick("chiede un'autorizzazione che il telefono non ha",
                    "it asks for an authorisation the phone does not have") + code;
            case 0x0D:
                return lang.pick("il codice è troppo corto o troppo lungo per questa funzione",
                    "the code is too short or too long for this function") + code;
            case 0x13:
                return lang.pick("la funzione non accetta questo valore",
                    "the function does not accept this value") + code;
            default:
                return lang.pick("l'apparecchio ha risposto di no", "the device said no") + code;
        }
    }

    // ---------------------------------------------------------------- comandi già pronti

    /** I comandi dello standard che l'apparecchio dichiara di accettare. */
    static List<Ready> ready(Collection<Function> all, Lang lang) {
        List<Ready> found = new ArrayList<Ready>();
        for (Function function : usable(all)) {
            int service = codeOf(function.service);
            // Avviso immediato (0x1802): "fatti trovare". Lo stesso codice nel servizio 0x1803
            // regola invece che cosa fare quando il telefono si allontana: vedi far()
            if (service == 0x1802 && function.id.equals(ALERT)) {
                found.add(new Ready(lang.pick("Fallo suonare o vibrare", "Make it ring or buzz"),
                    function, new byte[] {2}));
                found.add(new Ready(lang.pick("Avviso leggero", "Light alert"), function,
                    new byte[] {1}));
                found.add(new Ready(lang.pick("Ferma l'avviso", "Stop the alert"), function,
                    new byte[] {0}));
            } else if (service == 0x1805 && function.id.equals(CLOCK)) {
                found.add(new Ready(lang.pick("Metti l'ora del telefono", "Set the phone's time"),
                    function, null));
            }
        }
        return found;
    }

    /**
     * L'ora come la vuole lo standard (Current Time, 0x2A2B): anno, mese, giorno, ore, minuti,
     * secondi, giorno della settimana da lunedì, frazioni di secondo, e il motivo: messa a mano.
     */
    static byte[] clock(Calendar now) {
        int year = now.get(Calendar.YEAR);
        // Per Java la settimana comincia di domenica, con 1
        int day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
        return new byte[] {(byte) year, (byte) (year >> 8), (byte) (now.get(Calendar.MONTH) + 1),
            (byte) now.get(Calendar.DAY_OF_MONTH), (byte) now.get(Calendar.HOUR_OF_DAY),
            (byte) now.get(Calendar.MINUTE), (byte) now.get(Calendar.SECOND), (byte) day, 0, 1};
    }

    // ---------------------------------------------------------------- stato dell'apparecchio

    /** Che cosa misura una funzione che si legge, per lo standard. */
    enum Sense { BATTERY, TEMPERATURE, HUMIDITY, PRESSURE }

    /**
     * Che cosa misura, null se non è una misura dello standard: la batteria (servizio 0x180F,
     * 0x2A19) e temperatura, umidità, pressione del servizio dell'ambiente (0x181A).
     */
    static Sense senseOf(Function function) {
        if (!function.can(READ) && !function.can(NOTIFY)) {
            return null;
        }
        int service = codeOf(function.service);
        int code = codeOf(function.id);
        if (service == 0x180F && code == 0x2A19) {
            return Sense.BATTERY;
        }
        if (service == 0x181A && code == 0x2A6E) {
            return Sense.TEMPERATURE;
        }
        if (service == 0x181A && code == 0x2A6F) {
            return Sense.HUMIDITY;
        }
        if (service == 0x181A && code == 0x2A6D) {
            return Sense.PRESSURE;
        }
        return null;
    }

    /** Le misure dello standard che l'apparecchio offre, una per tipo. */
    static List<Function> senses(Collection<Function> all) {
        List<Function> found = new ArrayList<Function>();
        Set<Sense> seen = new HashSet<Sense>();
        for (Function function : all) {
            Sense sense = senseOf(function);
            if (sense != null && seen.add(sense) && found.size() < MAX_SENSES) {
                found.add(function);
            }
        }
        return found;
    }

    /**
     * Una misura per chi legge: "Batteria 87 %", "Temperatura 21,5 °C". Null se il valore non è
     * come lo vuole lo standard (GATT Specification Supplement) o l'apparecchio dice che non lo sa.
     */
    static String describe(Sense sense, byte[] value, Lang lang) {
        if (sense == Sense.BATTERY && value.length == 1 && (value[0] & 0xFF) <= 100) {
            return lang.pick("Batteria ", "Battery ") + (value[0] & 0xFF) + " %";
        }
        if (sense == Sense.TEMPERATURE && value.length == 2) {
            // Centesimi di grado, con segno; 0x8000 vuol dire che non lo sa
            int raw = (short) ((value[0] & 0xFF) | (value[1] << 8));
            if (raw == Short.MIN_VALUE) {
                return null;
            }
            return lang.pick("Temperatura ", "Temperature ") + decimal(raw, 100, lang) + " °C";
        }
        if (sense == Sense.HUMIDITY && value.length == 2) {
            // Centesimi di punto, senza segno; 0xFFFF vuol dire che non lo sa
            int raw = (value[0] & 0xFF) | ((value[1] & 0xFF) << 8);
            if (raw == 0xFFFF || raw > 10000) {
                return null;
            }
            return lang.pick("Umidità ", "Humidity ") + decimal(raw, 100, lang) + " %";
        }
        if (sense == Sense.PRESSURE && value.length == 4) {
            // Decimi di pascal: mille fanno un ettopascal
            long raw = (value[0] & 0xFFL) | ((value[1] & 0xFFL) << 8) | ((value[2] & 0xFFL) << 16)
                | ((value[3] & 0xFFL) << 24);
            return lang.pick("Pressione ", "Pressure ") + (raw + 500) / 1000 + " hPa";
        }
        return null;
    }

    /** Un numero con un decimale, come si scrive nella lingua di chi legge. */
    private static String decimal(int raw, int scale, Lang lang) {
        long tenths = Math.round(raw * 10.0 / scale);
        String sign = "";
        if (tenths < 0) {
            sign = "-";
            tenths = -tenths;
        }
        return sign + tenths / 10 + lang.pick(",", ".") + tenths % 10;
    }

    /**
     * «Quando lo lascio lontano»: il servizio Link Loss (0x1803). L'apparecchio stesso suona
     * quando il collegamento con il telefono cade, al livello scritto qui (0 niente, 1 piano,
     * 2 forte). Null se non lo offre.
     */
    static Function far(Collection<Function> all) {
        for (Function function : usable(all)) {
            if (codeOf(function.service) == 0x1803 && function.id.equals(ALERT)) {
                return function;
            }
        }
        return null;
    }

    /** Il livello letto in Alert Level, -1 se non è uno dei tre. */
    static int levelOf(byte[] value) {
        if (value == null || value.length != 1 || (value[0] & 0xFF) > 2) {
            return -1;
        }
        return value[0];
    }

    /** Il nome dell'apparecchio (0x2A00), se accetta che lo si cambi; null se no. */
    static Function nameOf(Collection<Function> all) {
        for (Function function : all) {
            if (codeOf(function.service) == 0x1800 && function.id.equals(DEVICE_NAME)
                    && function.accepts()) {
                return function;
            }
        }
        return null;
    }

    /**
     * Il nuovo nome come lo si scrive: UTF-8, su una riga, al più MAX_DEVICE_NAME byte senza
     * tagliare una lettera a metà. Null se resta vuoto.
     */
    static byte[] nameCode(String typed) {
        String tidy = typed.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        while (tidy.getBytes(StandardCharsets.UTF_8).length > MAX_DEVICE_NAME) {
            tidy = tidy.substring(0, tidy.offsetByCodePoints(tidy.length(), -1)).trim();
        }
        if (tidy.isEmpty()) {
            return null;
        }
        return tidy.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Le funzioni da leggere appena pronti: le misure, poi quelle a cui si scrive e che si
     * lasciano leggere, perché un pulsante possa dire com'è adesso.
     */
    static List<Function> watched(Collection<Function> all) {
        List<Function> found = senses(all);
        int states = 0;
        for (Function function : usable(all)) {
            if (function.can(READ) && states < MAX_STATES && !found.contains(function)) {
                states = states + 1;
                found.add(function);
            }
        }
        return found;
    }
}
