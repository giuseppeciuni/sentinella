package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Scheda tecnica di un apparecchio Bluetooth: il suo annuncio, letto byte per byte.
 *
 * Numeri e nomi vengono dagli "Assigned Numbers" del Bluetooth SIG (tipi di dato, aspetto,
 * servizi, codici delle aziende) e dal Core Specification Supplement, parte A. I formati
 * decodificati hanno la loro fonte accanto; ciò che non ha un formato pubblico e certo resta in
 * byte, senza indovinare.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class BleFacts {

    /** Strutture di un annuncio che si descrivono al massimo: un annuncio esteso ne ha tante. */
    private static final int MAX_PARTS = 64;
    /** Byte scritti in una voce sola. */
    private static final int MAX_HEX = 64;
    /** Byte dell'annuncio intero nella voce dei byte grezzi. */
    private static final int MAX_RAW_HEX = 1650;
    /** Testi arrivati dall'apparecchio: oltre non serve a riconoscerlo. */
    private static final int MAX_TEXT = 60;

    private static final int APPLE = 0x004C;
    private static final int MICROSOFT = 0x0006;

    /** Aziende che si incontrano in casa e in albergo (Assigned Numbers, company identifiers). */
    private static final String[][] COMPANIES = {
        {"0000", "Ericsson"}, {"0001", "Nokia"}, {"0002", "Intel"}, {"0003", "IBM"},
        {"0006", "Microsoft"}, {"0008", "Motorola"}, {"0009", "Infineon"},
        {"000A", "Qualcomm"}, {"000D", "Texas Instruments"}, {"000F", "Broadcom"},
        {"001D", "Qualcomm"}, {"0040", "Seiko Epson"}, {"0046", "MediaTek"},
        {"004C", "Apple"}, {"0057", "Harman (JBL)"}, {"0059", "Nordic Semiconductor"},
        {"005D", "Realtek"}, {"0065", "HP"}, {"006B", "Polar"}, {"0075", "Samsung"},
        {"0087", "Garmin"}, {"0094", "Airoha"}, {"009E", "Bose"}, {"00C4", "LG"},
        {"00CC", "Beats"}, {"00D7", "Qualcomm"}, {"00E0", "Google"},
        {"0103", "Bang & Olufsen"}, {"012D", "Sony"}, {"0131", "Cypress"},
        {"0157", "Huami (Amazfit)"}, {"0171", "Amazon"}, {"018E", "Google"},
        {"01A9", "Canon"}, {"01AB", "Meta"}, {"01DA", "Logitech"}, {"0211", "Telink"},
        {"027D", "Huawei"}, {"02B0", "Bestechnic"}, {"02C5", "Lenovo"},
        {"02E5", "Espressif"}, {"02FF", "Silicon Labs"}, {"038F", "Xiaomi"},
        {"03E0", "Actions"}, {"03FF", "Withings"}, {"0494", "Sennheiser"},
        {"0553", "Nintendo"}, {"058E", "Meta"}, {"05A7", "Sonos"}, {"05D6", "Zhuhai Jieli"},
        {"05F0", "Beken"}, {"060F", "Signify (Philips Hue)"}, {"067C", "Tile"},
        {"072F", "OnePlus"}, {"079A", "Oppo"}, {"07D0", "Tuya"}, {"0837", "vivo"},
        {"0870", "Wyze"}, {"08C3", "Chipolo"}, {"0A38", "Bouffalo Lab"}, {"0BA9", "Shelly"},
        {"0C19", "Arlo"},
        {"0CC2", "Anker"}, {"0E25", "Hikvision"}
    };

    /** Servizi standard (Assigned Numbers, service UUIDs), in inglese come li chiama il SIG. */
    private static final String[][] SERVICES = {
        {"1800", "GAP"}, {"1801", "GATT"}, {"1802", "Immediate Alert"},
        {"1803", "Link Loss"}, {"1804", "Tx Power"}, {"1805", "Current Time"},
        {"1808", "Glucose"}, {"1809", "Health Thermometer"}, {"180A", "Device Information"},
        {"180D", "Heart Rate"}, {"180F", "Battery"}, {"1810", "Blood Pressure"},
        {"1811", "Alert Notification"}, {"1812", "Human Interface Device"},
        {"1814", "Running Speed and Cadence"}, {"1816", "Cycling Speed and Cadence"},
        {"1818", "Cycling Power"}, {"1819", "Location and Navigation"},
        {"181A", "Environmental Sensing"}, {"181B", "Body Composition"},
        {"181C", "User Data"}, {"181D", "Weight Scale"}, {"181F", "Continuous Glucose"},
        {"1820", "Internet Protocol Support"}, {"1821", "Indoor Positioning"},
        {"1822", "Pulse Oximeter"}, {"1823", "HTTP Proxy"}, {"1824", "Transport Discovery"},
        {"1825", "Object Transfer"}, {"1826", "Fitness Machine"},
        {"1827", "Mesh Provisioning"}, {"1828", "Mesh Proxy"}, {"183B", "Binary Sensor"},
        {"1843", "Audio Input Control"}, {"1844", "Volume Control"},
        {"1846", "Coordinated Set Identification"}, {"1848", "Media Control"},
        {"184E", "Audio Stream Control"}, {"184F", "Broadcast Audio Scan"},
        {"1850", "Published Audio Capabilities"}, {"1851", "Basic Audio Announcement"},
        {"1852", "Broadcast Audio Announcement"}, {"1853", "Common Audio"},
        {"1854", "Hearing Access"}, {"1856", "Public Broadcast Announcement"},
        {"1858", "Gaming Audio"}, {"185B", "Ranging"}
    };

    /**
     * Servizi a 16 bit dei soci del SIG che si incontrano spesso (Assigned Numbers, member
     * UUIDs): il SIG dice solo di chi sono, non a che cosa servono.
     */
    private static final String[][] MEMBERS = {
        {"Apple", "FC18 FC94 FCA0 FCB2 FD43 FD44 FD6F FE13 FE25 FE8A FE8B FEC7 FEC8 FEC9 FECA "
            + "FECB FECC FECD FECE FECF FED0 FED1 FED2 FED3 FED4"},
        {"Google", "FC29 FC3E FC56 FC73 FCB1 FCCF FCF1 FD36 FD62 FD63 FD87 FD8C FD96 FDE2 "
            + "FDF0 FE19 FE26 FE27 FE2C FE50 FE55 FE56 FE9F FEA0 FEAA FED8 FEF3 FEF4"},
        {"Microsoft", "FE08 FEB2"},
        {"Samsung", "FC91 FD1D FD4B FD59 FD5A FD69 FD6C FD7E FDDB"},
        {"Tile", "FD84 FEEC FEED"},
        {"Xiaomi", "FC46 FC66 FC75 FCC0 FD2D FDAA FDAB FE95"},
        {"Tuya", "FD50"},
        {"Amazon", "FCDC FD41 FE00 FE03 FE15"},
        {"Huawei", "FD21 FD22 FD9A FD9B FD9C FDD0 FDD1 FDEE FE35 FE36 FE86"},
        {"Huami (Amazfit)", "FEE0 FEE1"},
        {"Chipolo", "FE33 FE65"},
        {"Meta", "FD5F FEB7 FEB8"},
        {"Sony", "FCE1 FD2A FD82"},
        {"Bose", "FC8F FDD2 FE21 FEBE"},
        {"Sonos", "FC6A FC6B FE07"},
        {"Logitech", "FD72 FE61"},
        {"Garmin", "FE1F"},
        {"Signify (Philips Hue)", "FD8A FE0F FE4B"},
        {"Nest", "FEAF FEB0"},
        {"Nordic Semiconductor", "FE58 FE59 FEE4 FEE5"},
        {"GoPro", "FEA5 FEA6"},
        {"Wyze", "FD7B"},
        {"LEGO", "FC96 FD02"}
    };

    /** Categorie di aspetto (Assigned Numbers, appearance values): numero, italiano, inglese. */
    private static final String[][] APPEARANCES = {
        {"0", "Sconosciuto", "Unknown"}, {"1", "Telefono", "Phone"},
        {"2", "Computer", "Computer"}, {"3", "Orologio", "Watch"}, {"4", "Sveglia", "Clock"},
        {"5", "Schermo", "Display"}, {"6", "Telecomando", "Remote control"},
        {"7", "Occhiali", "Eye-glasses"}, {"8", "Etichetta (tag)", "Tag"},
        {"9", "Portachiavi", "Keyring"}, {"10", "Lettore multimediale", "Media player"},
        {"11", "Lettore di codici a barre", "Barcode scanner"},
        {"12", "Termometro", "Thermometer"}, {"13", "Fascia cardio", "Heart rate sensor"},
        {"14", "Misuratore di pressione", "Blood pressure"},
        {"15", "Tastiera, mouse o simili (HID)", "Human interface device"},
        {"16", "Glucometro", "Glucose meter"}, {"17", "Sensore di corsa", "Running sensor"},
        {"18", "Ciclismo", "Cycling"}, {"19", "Comando", "Control device"},
        {"20", "Apparecchio di rete", "Network device"}, {"21", "Sensore", "Sensor"},
        {"22", "Lampada", "Light fixture"}, {"23", "Ventilatore", "Fan"},
        {"24", "Climatizzazione", "HVAC"}, {"25", "Condizionatore", "Air conditioning"},
        {"26", "Umidificatore", "Humidifier"}, {"27", "Riscaldamento", "Heating"},
        {"28", "Controllo accessi", "Access control"},
        {"29", "Apparecchio motorizzato", "Motorized device"},
        {"30", "Alimentazione", "Power device"}, {"31", "Sorgente di luce", "Light source"},
        {"32", "Tapparella o tenda", "Window covering"},
        {"33", "Riproduzione audio (cassa)", "Audio sink"},
        {"34", "Sorgente audio", "Audio source"}, {"35", "Veicolo", "Motorized vehicle"},
        {"36", "Elettrodomestico", "Domestic appliance"},
        {"37", "Audio da indossare (cuffie)", "Wearable audio device"},
        {"38", "Aeromobile", "Aircraft"}, {"39", "Apparecchio audio-video", "AV equipment"},
        {"40", "Schermo o proiettore", "Display equipment"},
        {"41", "Apparecchio acustico", "Hearing aid"}, {"42", "Gioco", "Gaming"},
        {"43", "Insegna", "Signage"}, {"49", "Saturimetro", "Pulse oximeter"},
        {"50", "Bilancia", "Weight scale"}, {"51", "Mobilità personale", "Personal mobility"},
        {"52", "Monitor glicemico continuo", "Continuous glucose monitor"},
        {"53", "Pompa di insulina", "Insulin pump"},
        {"54", "Somministrazione di farmaci", "Medication delivery"},
        {"55", "Spirometro", "Spirometer"}, {"81", "Sport all'aperto", "Outdoor sports"}
    };

    private static final Map<Integer, String> COMPANY = table(COMPANIES);
    private static final Map<Integer, String> SERVICE = table(SERVICES);
    private static final Map<Integer, String> MEMBER = members();

    private BleFacts() {
    }

    private static Map<Integer, String> table(String[][] rows) {
        Map<Integer, String> map = new HashMap<Integer, String>();
        for (String[] row : rows) {
            map.put(Integer.parseInt(row[0], 16), row[1]);
        }
        return map;
    }

    private static Map<Integer, String> members() {
        Map<Integer, String> map = new HashMap<Integer, String>();
        for (String[] row : MEMBERS) {
            for (String id : row[1].split(" ")) {
                map.put(Integer.parseInt(id, 16), row[0]);
            }
        }
        return map;
    }

    /** Nome di un'azienda dal suo codice Bluetooth, oppure il codice. */
    public static String company(int id) {
        String name = COMPANY.get(id);
        if (name == null) {
            return Facts.hexNumber(id, 4);
        }
        return name + " (" + Facts.hexNumber(id, 4) + ")";
    }

    /** Nome di un servizio a 16 bit: standard, di un socio del SIG, oppure solo il numero. */
    public static String service(int id, Lang lang) {
        String number = Facts.hexNumber(id, 4);
        String purpose = purpose(id, lang);
        if (purpose != null) {
            return number + " " + purpose;
        }
        if (SERVICE.containsKey(id)) {
            return number + " " + SERVICE.get(id);
        }
        if (MEMBER.containsKey(id)) {
            return number + lang.pick(" di ", " by ") + MEMBER.get(id);
        }
        return number;
    }

    /** Servizi dei soci di cui l'uso è pubblico e certo. */
    private static String purpose(int id, Lang lang) {
        if (id == 0xFE2C) {
            return "Google Fast Pair";
        }
        if (id == 0xFEAA) {
            return "Google Eddystone";
        }
        if (id == 0xFD6F) {
            return lang.pick("Notifiche di esposizione (Apple e Google)",
                "Exposure Notification (Apple and Google)");
        }
        if (id == 0xFCB2) {
            return lang.pick("avviso contro i tracker indesiderati (DULT)",
                "unwanted tracker alert (DULT)");
        }
        if (id == 0xFD5A) {
            return "Samsung SmartTag";
        }
        if (id == 0xFEED || id == 0xFEEC || id == 0xFD84) {
            return "Tile";
        }
        return null;
    }

    public static Facts of(RadioRules.BleDevice device, Lang lang) {
        return of(device, lang, 0);
    }

    /**
     * La scheda intera. now: adesso, nello stesso orologio di seenAt (millisecondi
     * dall'accensione); 0 se non si sa, e allora non scrivo da quanto tace.
     */
    public static Facts of(RadioRules.BleDevice device, Lang lang, long now) {
        Facts facts = new Facts();
        identity(facts.group(lang.pick("Identità", "Identity")), device, lang);
        Parsed parsed = parse(device.raw);
        signal(facts.group(lang.pick("Segnale", "Signal")), device, parsed, lang);
        timing(facts.group(lang.pick("Tempi", "Timing")), device, now, lang);
        radio(facts.group(lang.pick("Radio", "Radio")), device, lang);
        declared(facts.group(lang.pick("Che cosa dichiara", "What it declares")), parsed,
            lang);
        decoded(facts.group(lang.pick("Formati riconosciuti", "Known formats")), parsed, lang);
        raw(facts.group(lang.pick("Annuncio grezzo", "Raw advertisement")), device, parsed,
            lang);
        return facts;
    }

    // ---------------------------------------------------------------- identità

    private static void identity(Facts.Group group, RadioRules.BleDevice device, Lang lang) {
        String name = device.name;
        if (name.isEmpty()) {
            name = lang.pick("nessuno", "none");
        }
        group.add(lang.pick("Nome", "Name"), name);
        group.add(lang.pick("Indirizzo", "Address"), device.address);
        group.add(lang.pick("Tipo di indirizzo", "Address type"),
            addressType(device.address, device.addressType, lang));
        group.add(lang.pick("Produttore dichiarato", "Declared maker"), device.maker);
        group.add(lang.pick("Produttore dal prefisso", "Maker from prefix"), device.ouiMaker);
        group.add(lang.pick("Tipo per Android", "Type for Android"), kind(device.kind, lang));
        group.add(lang.pick("Accoppiato con il telefono", "Paired with the phone"),
            bond(device.bond, lang));
        if (device.tracker != null) {
            group.add("Tracker", RadioRules.trackerType(device.tracker.type, lang) + ", "
                + RadioRules.ownerText(device.tracker.state, lang));
        }
    }

    /**
     * Che tipo di indirizzo è. Android lo dice solo da Android 15; prima dico che cosa
     * vorrebbero dire i primi due bit se fosse casuale (Core Specification, vol. 6, parte B,
     * 1.3): senza sapere se è casuale, quei bit non provano nulla.
     */
    static String addressType(String address, int type, Lang lang) {
        String bits = randomKind(address, lang);
        if (type == 0) {
            return lang.pick("pubblico: fisso, assegnato dal produttore",
                "public: fixed, assigned by the maker");
        }
        if (type == 1 && bits != null) {
            return lang.pick("casuale, ", "random, ") + bits;
        }
        if (type == 255) {
            return lang.pick("annuncio anonimo, senza indirizzo",
                "anonymous advertisement, no address");
        }
        if (bits == null) {
            return null;
        }
        return lang.pick("Android non lo dice; se è casuale: ",
            "Android does not say; if random: ") + bits;
    }

    private static String randomKind(String address, Lang lang) {
        if (!RadioRules.isMac(address)) {
            return null;
        }
        int top = Integer.parseInt(address.substring(0, 2), 16) >> 6;
        if (top == 3) {
            return lang.pick("statico (resta uguale finché l'apparecchio non si riavvia)",
                "static (stays the same until the device restarts)");
        }
        if (top == 1) {
            return lang.pick("privato risolvibile (cambia spesso; solo chi è accoppiato lo "
                + "riconosce)", "resolvable private (changes often; only paired devices "
                + "recognise it)");
        }
        if (top == 0) {
            return lang.pick("privato non risolvibile (cambia, nessuno lo collega all'apparecchio)",
                "non-resolvable private (changes, nobody can link it to the device)");
        }
        return lang.pick("valore riservato", "reserved value");
    }

    private static String kind(int kind, Lang lang) {
        if (kind == 1) {
            return lang.pick("Bluetooth classico", "Classic Bluetooth");
        }
        if (kind == 2) {
            return "Bluetooth Low Energy";
        }
        if (kind == 3) {
            return lang.pick("classico e Low Energy", "classic and Low Energy");
        }
        if (kind == 0) {
            return lang.pick("sconosciuto", "unknown");
        }
        return null;
    }

    private static String bond(int bond, Lang lang) {
        if (bond == 10) {
            return lang.pick("no", "no");
        }
        if (bond == 11) {
            return lang.pick("accoppiamento in corso", "pairing in progress");
        }
        if (bond == 12) {
            return lang.pick("sì", "yes");
        }
        return null;
    }

    // ---------------------------------------------------------------- segnale e tempi

    private static void signal(Facts.Group group, RadioRules.BleDevice device, Parsed parsed,
                               Lang lang) {
        group.add(lang.pick("Livello", "Level"), device.rssi + " dBm, "
            + RadioRules.nearnessShort(device.rssi, lang));
        if (device.strongest != RadioRules.NONE) {
            group.add(lang.pick("Il più forte", "Strongest"), device.strongest + " dBm");
            group.add(lang.pick("Il più debole", "Weakest"), device.weakest + " dBm");
        }
        int power = RadioRules.NONE;
        String source = "";
        if (parsed.txPower != RadioRules.NONE) {
            power = parsed.txPower;
            source = lang.pick(" (nell'annuncio)", " (in the advertisement)");
        } else if (device.txPower != RadioRules.NONE) {
            power = device.txPower;
            source = lang.pick(" (nell'intestazione)", " (in the header)");
        }
        if (power != RadioRules.NONE) {
            group.add(lang.pick("Potenza dichiarata", "Declared power"), power + " dBm"
                + source);
            // Una differenza in dB, non una distanza: muri e corpi la cambiano troppo
            group.add(lang.pick("Attenuazione", "Attenuation"), (power - device.rssi)
                + lang.pick(" dB: più è piccola, più è vicino", " dB: the smaller, the closer"));
        }
    }

    private static void timing(Facts.Group group, RadioRules.BleDevice device, long now,
                               Lang lang) {
        if (device.count > 0) {
            group.add(lang.pick("Annunci ricevuti", "Advertisements received"),
                String.valueOf(device.count));
        }
        if (device.firstSeen > 0 && device.seenAt >= device.firstSeen) {
            group.add(lang.pick("Sentito per", "Heard for"),
                seconds(device.seenAt - device.firstSeen, lang));
        }
        if (now > 0 && device.seenAt > 0 && now >= device.seenAt) {
            group.add(lang.pick("Ultimo annuncio", "Last advertisement"),
                seconds(now - device.seenAt, lang) + lang.pick(" fa", " ago"));
        }
        int gap = device.typicalGap();
        if (gap >= 0) {
            group.add(lang.pick("Intervallo tipico", "Typical interval"), gap
                + lang.pick(" ms fra due annunci ricevuti (il telefono non li sente tutti)",
                    " ms between two received advertisements (the phone does not hear them "
                    + "all)"));
        }
    }

    private static String seconds(long ms, Lang lang) {
        if (ms < 120000L) {
            return (ms / 1000L) + " s";
        }
        return (ms / 60000L) + lang.pick(" min", " min");
    }

    private static void radio(Facts.Group group, RadioRules.BleDevice device, Lang lang) {
        if (device.legacy == 1) {
            group.add(lang.pick("Annuncio", "Advertisement"),
                lang.pick("tradizionale (Bluetooth 4)", "legacy (Bluetooth 4)"));
        } else if (device.legacy == 0) {
            group.add(lang.pick("Annuncio", "Advertisement"),
                lang.pick("esteso (Bluetooth 5)", "extended (Bluetooth 5)"));
        }
        if (device.connectable == 1) {
            group.add(lang.pick("Accetta collegamenti", "Accepts connections"),
                lang.pick("sì", "yes"));
        } else if (device.connectable == 0) {
            group.add(lang.pick("Accetta collegamenti", "Accepts connections"),
                lang.pick("no, solo annunci", "no, advertising only"));
        }
        group.add(lang.pick("Canale fisico principale", "Primary PHY"),
            phy(device.primaryPhy, lang));
        group.add(lang.pick("Canale fisico secondario", "Secondary PHY"),
            phy(device.secondaryPhy, lang));
        if (device.sid != RadioRules.NONE) {
            group.add(lang.pick("Gruppo di annunci (SID)", "Advertising set (SID)"),
                String.valueOf(device.sid));
        }
        if (device.periodic > 0) {
            group.add(lang.pick("Annuncio periodico ogni", "Periodic advertising every"),
                String.format(Locale.ROOT, "%.2f ms", device.periodic * 1.25));
        }
        if (device.truncated) {
            group.add(lang.pick("Dati", "Data"), lang.pick("incompleti: il telefono ha perso "
                + "dei pezzi", "incomplete: the phone lost some pieces"));
        }
    }

    private static String phy(int phy, Lang lang) {
        if (phy == 1) {
            return "LE 1M";
        }
        if (phy == 2) {
            return "LE 2M";
        }
        if (phy == 3) {
            return lang.pick("LE Coded (lungo raggio)", "LE Coded (long range)");
        }
        if (phy == 0) {
            return lang.pick("non usato", "not used");
        }
        if (phy == RadioRules.NONE) {
            return null;
        }
        return String.valueOf(phy);
    }

    // ---------------------------------------------------------------- annuncio

    /** Una struttura dell'annuncio: tipo e valore (Core Specification, vol. 3, parte C, 11). */
    private static class Part {
        int type;
        byte[] value;
    }

    /** L'annuncio già tagliato in strutture, e ciò che serve in più punti. */
    private static class Parsed {
        final List<Part> parts = new ArrayList<Part>();
        int txPower = RadioRules.NONE;
        /** Vero se una struttura dichiarava più byte di quelli arrivati. */
        boolean broken = false;
        /** Strutture che non ho descritto perché troppe. */
        int skipped = 0;
    }

    private static Parsed parse(byte[] raw) {
        Parsed parsed = new Parsed();
        if (raw == null) {
            return parsed;
        }
        int index = 0;
        while (index < raw.length) {
            int length = raw[index] & 0xFF;
            if (length == 0) {
                break;
            }
            if (index + 1 + length > raw.length) {
                parsed.broken = true;
                break;
            }
            if (parsed.parts.size() >= MAX_PARTS) {
                parsed.skipped = parsed.skipped + 1;
            } else {
                Part part = new Part();
                part.type = raw[index + 1] & 0xFF;
                part.value = new byte[length - 1];
                System.arraycopy(raw, index + 2, part.value, 0, length - 1);
                parsed.parts.add(part);
                if (part.type == 0x0A && part.value.length == 1) {
                    parsed.txPower = part.value[0];
                }
            }
            index = index + 1 + length;
        }
        return parsed;
    }

    /** Nome di un tipo di struttura (Assigned Numbers, common data types). */
    private static String typeName(int type, Lang lang) {
        switch (type) {
            case 0x01:
                return lang.pick("Indicatori", "Flags");
            case 0x02:
            case 0x03:
                return lang.pick("Servizi a 16 bit", "16-bit services");
            case 0x04:
            case 0x05:
                return lang.pick("Servizi a 32 bit", "32-bit services");
            case 0x06:
            case 0x07:
                return lang.pick("Servizi a 128 bit", "128-bit services");
            case 0x08:
                return lang.pick("Nome abbreviato", "Shortened name");
            case 0x09:
                return lang.pick("Nome completo", "Complete name");
            case 0x0A:
                return lang.pick("Potenza di trasmissione", "Tx power level");
            case 0x0D:
                return lang.pick("Classe del dispositivo", "Class of device");
            case 0x10:
                return "Device ID";
            case 0x12:
                return lang.pick("Intervallo di collegamento", "Connection interval range");
            case 0x14:
            case 0x15:
            case 0x1F:
                return lang.pick("Servizi cercati", "Solicited services");
            case 0x16:
                return lang.pick("Dati di servizio a 16 bit", "16-bit service data");
            case 0x17:
            case 0x18:
                return lang.pick("Indirizzo di destinazione", "Target address");
            case 0x19:
                return lang.pick("Aspetto", "Appearance");
            case 0x1A:
                return lang.pick("Intervallo di annuncio", "Advertising interval");
            case 0x1B:
                return lang.pick("Indirizzo LE", "LE device address");
            case 0x1C:
                return lang.pick("Ruolo LE", "LE role");
            case 0x20:
                return lang.pick("Dati di servizio a 32 bit", "32-bit service data");
            case 0x21:
                return lang.pick("Dati di servizio a 128 bit", "128-bit service data");
            case 0x24:
                return "URI";
            case 0x29:
                return "Mesh PB-ADV";
            case 0x2A:
                return lang.pick("Messaggio Mesh", "Mesh message");
            case 0x2B:
                return "Mesh beacon";
            case 0x2C:
                return "BIGInfo";
            case 0x2E:
                return lang.pick("Identificatore di gruppo (RSI)", "Resolvable set identifier");
            case 0x30:
                return lang.pick("Nome della trasmissione", "Broadcast name");
            case 0x31:
                return lang.pick("Dati cifrati", "Encrypted data");
            case 0xFF:
                return lang.pick("Dati del produttore", "Manufacturer data");
            default:
                return lang.pick("Tipo ", "Type ") + Facts.hexNumber(type, 2);
        }
    }

    private static void declared(Facts.Group group, Parsed parsed, Lang lang) {
        for (Part part : parsed.parts) {
            String name = typeName(part.type, lang);
            String value = describe(part, lang);
            if (value == null) {
                value = Facts.hex(part.value, 0, part.value.length, MAX_HEX);
            }
            group.add(name, value);
        }
        if (parsed.skipped > 0) {
            group.add(lang.pick("Altre strutture", "Other structures"),
                parsed.skipped + lang.pick(" non descritte", " not described"));
        }
        if (parsed.broken) {
            group.add(lang.pick("Attenzione", "Warning"), lang.pick("l'ultima struttura dichiara "
                + "più byte di quelli arrivati: scartata", "the last structure declares more "
                + "bytes than arrived: discarded"));
        }
    }

    /** Il valore di una struttura in parole, oppure null per scriverlo in byte. */
    private static String describe(Part part, Lang lang) {
        byte[] value = part.value;
        switch (part.type) {
            case 0x01:
                return flags(value, lang);
            case 0x02:
            case 0x03:
            case 0x14:
                return uuids16(value, part.type == 0x02, lang);
            case 0x04:
            case 0x05:
            case 0x1F:
                return uuids(value, 4, part.type == 0x04, lang);
            case 0x06:
            case 0x07:
            case 0x15:
                return uuids(value, 16, part.type == 0x06, lang);
            case 0x08:
            case 0x09:
            case 0x30:
                return "«" + Facts.text(value, 0, value.length, MAX_TEXT) + "»";
            case 0x0A:
                if (value.length == 1) {
                    return value[0] + " dBm";
                }
                return null;
            case 0x16:
                if (value.length >= 2) {
                    return service(Facts.le16(value, 0), lang) + ": "
                        + Facts.hex(value, 2, value.length, MAX_HEX);
                }
                return null;
            case 0x19:
                if (value.length == 2) {
                    return appearance(Facts.le16(value, 0), lang);
                }
                return null;
            case 0x1A:
                if (value.length == 2) {
                    return String.format(Locale.ROOT, "%.3f ms", Facts.le16(value, 0) * 0.625);
                }
                return null;
            case 0x24:
                return uri(value);
            case 0xFF:
                if (value.length >= 2) {
                    return company(Facts.le16(value, 0)) + ": "
                        + Facts.hex(value, 2, value.length, MAX_HEX);
                }
                return null;
            default:
                return null;
        }
    }

    /** Indirizzo: il primo byte è lo schema (Assigned Numbers, URI scheme name strings). */
    private static String uri(byte[] value) {
        if (value.length < 1) {
            return null;
        }
        String scheme = "[" + Facts.hexNumber(value[0] & 0xFF, 2) + "]";
        if (value[0] == 0x16) {
            scheme = "http:";
        } else if (value[0] == 0x17) {
            scheme = "https:";
        }
        return scheme + Facts.text(value, 1, value.length, MAX_TEXT);
    }

    /** Indicatori (Core Specification Supplement, parte A, 1.3). */
    private static String flags(byte[] value, Lang lang) {
        if (value.length < 1) {
            return null;
        }
        int bits = value[0] & 0xFF;
        StringBuilder text = new StringBuilder(Facts.hexNumber(bits, 2));
        String[][] names = {
            {"rilevabile per poco", "limited discoverable"},
            {"rilevabile", "general discoverable"},
            {"niente Bluetooth classico", "no classic Bluetooth"},
            {"classico e LE insieme (controllore)", "classic and LE together (controller)"},
            {"classico e LE insieme (host)", "classic and LE together (host)"}
        };
        for (int bit = 0; bit < names.length; bit++) {
            if ((bits & (1 << bit)) != 0) {
                text.append(", ").append(lang.pick(names[bit][0], names[bit][1]));
            }
        }
        return text.toString();
    }

    private static String uuids16(byte[] value, boolean partial, Lang lang) {
        StringBuilder text = new StringBuilder();
        for (int at = 0; at + 1 < value.length && at < 2 * MAX_PARTS; at = at + 2) {
            if (text.length() > 0) {
                text.append("; ");
            }
            text.append(service(Facts.le16(value, at), lang));
        }
        return listEnd(text, partial, value.length % 2 != 0, lang);
    }

    /** Servizi a 32 o 128 bit: arrivano dal byte meno significativo, si scrivono al dritto. */
    private static String uuids(byte[] value, int size, boolean partial, Lang lang) {
        StringBuilder text = new StringBuilder();
        for (int at = 0; at + size <= value.length && at < size * 8; at = at + size) {
            if (text.length() > 0) {
                text.append("; ");
            }
            byte[] reversed = new byte[size];
            for (int index = 0; index < size; index++) {
                reversed[index] = value[at + size - 1 - index];
            }
            text.append(uuid(reversed, 0, size));
        }
        return listEnd(text, partial, value.length % size != 0, lang);
    }

    private static String listEnd(StringBuilder text, boolean partial, boolean odd,
                                  Lang lang) {
        if (partial) {
            text.append(lang.pick(" (elenco parziale)", " (partial list)"));
        }
        if (odd) {
            text.append(lang.pick(" (byte in più scartati)", " (extra bytes discarded)"));
        }
        return text.toString();
    }

    /** Un UUID nella forma con i trattini, se ha 16 byte; altrimenti in esadecimale. */
    private static String uuid(byte[] data, int from, int size) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < size && from + index < data.length; index++) {
            if (size == 16 && (index == 4 || index == 6 || index == 8 || index == 10)) {
                text.append('-');
            }
            text.append(String.format(Locale.ROOT, "%02X", data[from + index] & 0xFF));
        }
        return text.toString();
    }

    /** Aspetto: i 10 bit alti sono la categoria, i 6 bassi la sottocategoria. */
    private static String appearance(int value, Lang lang) {
        int category = value >> 6;
        String name = null;
        for (String[] row : APPEARANCES) {
            if (Integer.parseInt(row[0]) == category) {
                name = lang.pick(row[1], row[2]);
            }
        }
        if (name == null) {
            name = lang.pick("categoria ", "category ") + category;
        }
        return name + lang.pick(", sottocategoria ", ", subcategory ") + (value & 0x3F) + " ("
            + Facts.hexNumber(value, 4) + ")";
    }

    // ---------------------------------------------------------------- formati noti

    private static void decoded(Facts.Group group, Parsed parsed, Lang lang) {
        for (Part part : parsed.parts) {
            byte[] value = part.value;
            if (part.type == 0xFF && value.length >= 2) {
                int company = Facts.le16(value, 0);
                if (company == APPLE) {
                    apple(group, value, lang);
                } else if (company == MICROSOFT) {
                    swiftPair(group, value, lang);
                }
            } else if (part.type == 0x16 && value.length >= 2) {
                int id = Facts.le16(value, 0);
                if (id == 0xFEAA) {
                    eddystone(group, value, lang);
                } else if (id == 0xFE2C) {
                    fastPair(group, value, lang);
                } else if (id == 0xFCB2) {
                    dult(group, value, lang);
                } else if (purpose(id, lang) != null && id != 0xFD6F) {
                    group.add(purpose(id, lang), lang.pick("formato non pubblico: ",
                        "format not public: ") + Facts.hex(value, 2, value.length, MAX_HEX));
                }
            }
        }
    }

    /**
     * Messaggi Apple: una fila di tipo, lunghezza, contenuto. iBeacon segue la "Proximity
     * Beacon Specification" di Apple. Gli altri tipi non hanno un documento pubblico: i nomi
     * vengono da Martin et al., "Handoff All Your Privacy" (PETS 2019), da Celosia e Cunche,
     * "Discontinued Privacy" (PETS 2020) e, per Dov'è, da Heinrich et al. (PETS 2021). Del
     * contenuto scrivo solo i byte, salvo lo stato di Dov'è già usato per i tracker.
     */
    private static void apple(Facts.Group group, byte[] value, Lang lang) {
        int index = 2;
        int count = 0;
        while (index + 1 < value.length && count < 16) {
            int type = value[index] & 0xFF;
            int length = value[index + 1] & 0xFF;
            int start = index + 2;
            int end = Math.min(value.length, start + length);
            count = count + 1;
            if (type == 0x02 && length == 0x15 && end - start == 21) {
                iBeacon(group, value, start, lang);
            } else if (type == 0x12) {
                findMy(group, value, start, end, length, lang);
            } else {
                group.add("Apple " + appleType(type, lang), Facts.hex(value, start, end,
                    MAX_HEX));
            }
            if (start + length > value.length) {
                group.add("Apple", lang.pick("messaggio più corto di quanto dichiara",
                    "message shorter than declared"));
                break;
            }
            index = start + length;
        }
    }

    private static String appleType(int type, Lang lang) {
        switch (type) {
            case 0x03:
                return "AirPrint";
            case 0x05:
                return "AirDrop";
            case 0x06:
                return "HomeKit";
            case 0x07:
                return lang.pick("abbinamento AirPods o Beats", "AirPods or Beats pairing");
            case 0x08:
                return "«Hey Siri»";
            case 0x09:
                return lang.pick("AirPlay, ricevitore", "AirPlay target");
            case 0x0A:
                return lang.pick("AirPlay, sorgente", "AirPlay source");
            case 0x0B:
                return lang.pick("Apple Watch (Magic Switch)", "Apple Watch (Magic Switch)");
            case 0x0C:
                return "Handoff";
            case 0x0D:
                return lang.pick("hotspot cercato", "tethering target");
            case 0x0E:
                return lang.pick("hotspot istantaneo", "instant hotspot");
            case 0x0F:
                return lang.pick("azione vicina (Nearby Action)", "Nearby Action");
            case 0x10:
                return lang.pick("presenza (Nearby Info)", "Nearby Info");
            default:
                return lang.pick("tipo ", "type ") + Facts.hexNumber(type, 2);
        }
    }

    /** iBeacon: UUID, major, minor in big-endian, potenza a un metro con segno. */
    private static void iBeacon(Facts.Group group, byte[] value, int start, Lang lang) {
        group.add("iBeacon UUID", uuid(value, start, 16));
        group.add("iBeacon major", String.valueOf(Facts.be16(value, start + 16)));
        group.add("iBeacon minor", String.valueOf(Facts.be16(value, start + 18)));
        group.add(lang.pick("iBeacon potenza a 1 m", "iBeacon power at 1 m"),
            value[start + 20] + " dBm");
    }

    private static void findMy(Facts.Group group, byte[] value, int start, int end,
                               int length, Lang lang) {
        String state = lang.pick("con il proprietario vicino", "with its owner nearby");
        if (length == 0x19) {
            state = lang.pick("lontano dal proprietario (chiave intera)",
                "away from its owner (full key)");
        }
        String kind = "";
        if (end > start) {
            int bits = (value[start] >> 4) & 0x03;
            String[] kinds = {
                lang.pick("iPhone, iPad o Mac", "iPhone, iPad or Mac"), "AirTag",
                lang.pick("accessorio Dov'è", "Find My accessory"), "AirPods"
            };
            kind = kinds[bits] + ", ";
        }
        group.add(lang.pick("Apple Dov'è", "Apple Find My"), kind + state + "; "
            + Facts.hex(value, start, end, MAX_HEX));
    }

    /**
     * Swift Pair di Microsoft: 0x03, scenario, un byte riservato, poi il nome per gli
     * apparecchi solo LE (learn.microsoft.com, "Swift Pair"). Gli altri scenari restano in byte.
     */
    private static void swiftPair(Facts.Group group, byte[] value, Lang lang) {
        if (value.length < 5 || value[2] != 0x03) {
            return;
        }
        int scenario = value[3] & 0xFF;
        String text = lang.pick("in modalità di accoppiamento", "in pairing mode");
        if (scenario == 0x00) {
            text = text + lang.pick(", solo LE", ", LE only");
            if (value.length > 5) {
                text = text + ", «" + Facts.text(value, 5, value.length, MAX_TEXT) + "»";
            }
        } else if (scenario == 0x01) {
            text = text + lang.pick(", Bluetooth classico: ", ", classic Bluetooth: ")
                + Facts.hex(value, 5, value.length, MAX_HEX);
        } else if (scenario == 0x02) {
            text = text + lang.pick(", LE e classico: ", ", LE and classic: ")
                + Facts.hex(value, 5, value.length, MAX_HEX);
        } else {
            text = text + ", " + Facts.hex(value, 3, value.length, MAX_HEX);
        }
        group.add("Microsoft Swift Pair", text);
    }

    /**
     * Fast Pair: tre byte sono il modello, in modalità di accoppiamento; altrimenti dati
     * dell'account, che non dicono nulla a chi non è il proprietario
     * (developers.google.com/nearby/fast-pair, "Advertising").
     */
    private static void fastPair(Facts.Group group, byte[] value, Lang lang) {
        if (value.length == 5) {
            int model = ((value[2] & 0xFF) << 16) | ((value[3] & 0xFF) << 8) | (value[4] & 0xFF);
            group.add("Google Fast Pair", lang.pick("in modalità di accoppiamento, modello ",
                "in pairing mode, model ") + String.format(Locale.ROOT, "%06X", model));
        } else {
            group.add("Google Fast Pair", lang.pick("non in accoppiamento, dati dell'account: ",
                "not pairing, account data: ") + Facts.hex(value, 2, value.length, MAX_HEX));
        }
    }

    /**
     * Eddystone (github.com/google/eddystone, protocol-specification): UID, URL, TLM, EID.
     * 0x40 e 0x41 non sono Eddystone ma la rete Find Hub di Google, come in RadioRules.
     */
    private static void eddystone(Facts.Group group, byte[] value, Lang lang) {
        if (value.length < 3) {
            return;
        }
        int frame = value[2] & 0xFF;
        if (frame == 0x00 && value.length >= 20) {
            group.add(lang.pick("Eddystone UID potenza a 0 m", "Eddystone UID power at 0 m"),
                value[3] + " dBm");
            group.add("Eddystone namespace", Facts.hex(value, 4, 14, MAX_HEX));
            group.add("Eddystone instance", Facts.hex(value, 14, 20, MAX_HEX));
        } else if (frame == 0x10 && value.length >= 5) {
            group.add(lang.pick("Eddystone URL potenza a 0 m", "Eddystone URL power at 0 m"),
                value[3] + " dBm");
            group.add("Eddystone URL", eddystoneUrl(value, 4, lang));
        } else if (frame == 0x20 && value.length >= 4) {
            tlm(group, value, lang);
        } else if (frame == 0x30 && value.length >= 12) {
            group.add("Eddystone EID", Facts.hex(value, 4, 12, MAX_HEX) + lang.pick(
                " (cambia nel tempo)", " (changes over time)"));
        } else if (frame == 0x40 || frame == 0x41) {
            group.add("Google Find Hub", Facts.hex(value, 3, value.length, MAX_HEX));
        } else {
            group.add("Eddystone", Facts.hex(value, 2, value.length, MAX_HEX));
        }
    }

    private static String eddystoneUrl(byte[] value, int start, Lang lang) {
        String[] schemes = {"http://www.", "https://www.", "http://", "https://"};
        String[] endings = {".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/",
            ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov"};
        int scheme = value[start] & 0xFF;
        StringBuilder text = new StringBuilder();
        if (scheme < schemes.length) {
            text.append(schemes[scheme]);
        } else {
            text.append('[').append(Facts.hexNumber(scheme, 2)).append(']');
        }
        for (int index = start + 1; index < value.length && text.length() < 100; index++) {
            int code = value[index] & 0xFF;
            if (code < endings.length) {
                text.append(endings[code]);
            } else if (code > 0x20 && code < 0x7F) {
                text.append((char) code);
            } else {
                text.append('[').append(Facts.hexNumber(code, 2)).append(']');
            }
        }
        // Un indirizzo scritto da chiunque: si legge, non si apre
        return text.toString() + lang.pick(" (non aperto)", " (not opened)");
    }

    /** TLM: versione, batteria in mV, temperatura 8.8 con segno, annunci e decimi di secondo. */
    private static void tlm(Facts.Group group, byte[] value, Lang lang) {
        int version = value[3] & 0xFF;
        if (version != 0x00 || value.length < 16) {
            group.add("Eddystone TLM", lang.pick("cifrato o di versione ", "encrypted or version ")
                + version + ": " + Facts.hex(value, 4, value.length, MAX_HEX));
            return;
        }
        int battery = Facts.be16(value, 4);
        String volts = lang.pick("non indicata", "not given");
        if (battery > 0) {
            volts = battery + " mV";
        }
        group.add(lang.pick("Eddystone batteria", "Eddystone battery"), volts);
        int raw = Facts.be16(value, 6);
        if (raw != 0x8000) {
            group.add(lang.pick("Eddystone temperatura", "Eddystone temperature"),
                String.format(Locale.ROOT, "%.1f °C", ((short) raw) / 256.0));
        }
        long count = ((long) Facts.be16(value, 8) << 16) | Facts.be16(value, 10);
        long tenths = ((long) Facts.be16(value, 12) << 16) | Facts.be16(value, 14);
        group.add(lang.pick("Eddystone annunci", "Eddystone advertisements"),
            String.valueOf(count));
        group.add(lang.pick("Eddystone acceso da", "Eddystone on for"),
            seconds(tenths * 100L, lang));
    }

    /**
     * Formato comune contro i tracker indesiderati (IETF, draft-ietf-dult-accessory-protocol),
     * letto come in RadioRules: rete, poi il bit del proprietario vicino.
     */
    private static void dult(Facts.Group group, byte[] value, Lang lang) {
        if (value.length < 4) {
            group.add("DULT", Facts.hex(value, 2, value.length, MAX_HEX));
            return;
        }
        String network = lang.pick("rete ", "network ") + (value[2] & 0xFF);
        if (value[2] == 1) {
            network = lang.pick("rete Apple", "Apple network");
        } else if (value[2] == 2) {
            network = lang.pick("rete Google", "Google network");
        }
        String owner = lang.pick("lontano dal proprietario", "away from its owner");
        if ((value[3] & 0x01) != 0) {
            owner = lang.pick("proprietario vicino", "owner nearby");
        }
        group.add("DULT", network + ", " + owner + "; " + Facts.hex(value, 4, value.length,
            MAX_HEX));
    }

    // ---------------------------------------------------------------- byte grezzi

    private static void raw(Facts.Group group, RadioRules.BleDevice device, Parsed parsed,
                            Lang lang) {
        if (device.raw == null) {
            return;
        }
        String all = Facts.hex(device.raw, 0, device.raw.length, MAX_RAW_HEX);
        if (device.rawCut) {
            all = all + lang.pick(" (tagliato)", " (cut)");
        }
        group.add(lang.pick("Byte (" + device.raw.length + ")",
            "Bytes (" + device.raw.length + ")"), all);
        int number = 0;
        for (Part part : parsed.parts) {
            number = number + 1;
            group.add("#" + number + " " + Facts.hexNumber(part.type, 2),
                lang.pick("lunghezza ", "length ") + (part.value.length + 1) + ": "
                + Facts.hex(part.value, 0, part.value.length, MAX_HEX));
        }
    }
}
