package com.ciunix.sentinella;

/**
 * Scheda tecnica di una rete Wi-Fi vicina: ciò che il suo punto di accesso dichiara.
 *
 * Gli elementi dell'annuncio seguono IEEE 802.11-2020 (capitolo 9.4.2, numeri della tabella
 * 9-92) e 802.11be per il Wi-Fi 7; WPS segue la Wi-Fi Simple Configuration 2.0 della Wi-Fi
 * Alliance. I numeri sono riscontrati con i sorgenti di hostapd. Ciò che non ha un formato
 * certo resta in byte.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class WifiFacts {

    /** Byte scritti in una voce sola. */
    private static final int MAX_HEX = 64;
    /** Testi arrivati dal punto di accesso. */
    private static final int MAX_TEXT = 60;
    /** Voci di uno stesso elemento: attributi WPS, vicini, suite. */
    private static final int MAX_ITEMS = 16;

    /** Prefissi dei fornitori che compaiono negli annunci (registro IEEE). */
    private static final String[][] OUIS = {
        {"00:50:F2", "Microsoft (WPA, WMM, WPS)"}, {"50:6F:9A", "Wi-Fi Alliance"},
        {"00:0F:AC", "IEEE 802.11"}, {"00:10:18", "Broadcom"}, {"00:90:4C", "Broadcom (Epigram)"},
        {"00:03:7F", "Qualcomm Atheros"}, {"8C:FD:F0", "Qualcomm"}, {"00:0C:43", "Ralink"},
        {"00:0C:E7", "MediaTek"}, {"00:E0:4C", "Realtek"}, {"00:17:F2", "Apple"},
        {"00:40:96", "Cisco"}, {"00:0B:86", "Aruba"}, {"00:13:92", "Ruckus"},
        {"00:26:86", "Quantenna"}, {"F4:F5:E8", "Google"}
    };

    private WifiFacts() {
    }

    public static Facts of(RadioRules.WifiNet net, Lang lang) {
        Facts facts = new Facts();
        identity(facts.group(lang.pick("Identità", "Identity")), net, lang);
        signal(facts.group(lang.pick("Segnale", "Signal")), net, lang);
        channel(facts.group(lang.pick("Canale", "Channel")), net, lang);
        security(facts.group(lang.pick("Protezione", "Security")), net, lang);
        elements(facts.group(lang.pick("Che cosa dichiara", "What it declares")), net, lang);
        wps(facts.group("WPS"), net, lang);
        neighbours(facts.group(lang.pick("Collegamenti e vicini", "Links and neighbours")),
            net, lang);
        raw(facts.group(lang.pick("Elementi grezzi", "Raw elements")), net, lang);
        return facts;
    }

    // ---------------------------------------------------------------- identità e canale

    private static void identity(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        String name = net.ssid;
        if (name.isEmpty() || hiddenSsid(net)) {
            name = lang.pick("nascosto: la rete non dice il suo nome",
                "hidden: the network does not say its name");
        }
        group.add(lang.pick("Nome", "Name"), name);
        group.add("BSSID", net.bssid);
        if (RadioRules.isMac(net.bssid)) {
            String origin = lang.pick("del produttore", "from the maker");
            if (RadioRules.isRandomMac(net.bssid)) {
                origin = lang.pick("inventato dall'apparecchio (bit locale)",
                    "made up by the device (local bit)");
            }
            group.add(lang.pick("Indirizzo", "Address"), origin);
        }
        if (net.maker != null) {
            group.add(lang.pick("Produttore", "Maker"), net.maker.name);
        }
        group.add(lang.pick("Indirizzo multi-collegamento (MLD)", "Multi-link address (MLD)"),
            net.mld);
        if (net.linkId >= 0 && !net.mld.isEmpty()) {
            group.add(lang.pick("Numero del collegamento", "Link number"),
                String.valueOf(net.linkId));
        }
        if (net.passpoint) {
            group.add("Passpoint", lang.pick("sì (Hotspot 2.0)", "yes (Hotspot 2.0)"));
            group.add(lang.pick("Operatore", "Operator"), net.operator);
            group.add(lang.pick("Luogo", "Venue"), net.venue);
        }
    }

    /** Vero se l'elemento del nome è vuoto o fatto di zeri: rete nascosta. */
    private static boolean hiddenSsid(RadioRules.WifiNet net) {
        for (RadioRules.Element element : net.elements) {
            if (element.id == 0) {
                for (byte value : element.data) {
                    if (value != 0) {
                        return false;
                    }
                }
                return true;
            }
        }
        return false;
    }

    private static void signal(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        group.add(lang.pick("Livello", "Level"), net.rssi + " dBm, "
            + RadioRules.nearness(net.rssi, lang));
        if (net.connected) {
            group.add(lang.pick("Collegata", "Connected"), lang.pick("sì, il telefono usa "
                + "questa", "yes, the phone uses this one"));
        }
        group.add(lang.pick("Lettura", "Reading"), net.age + lang.pick(" s fa", " s ago"));
    }

    private static void channel(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        if (net.frequency > 0) {
            group.add(lang.pick("Banda", "Band"), RadioRules.band(net.frequency));
            group.add(lang.pick("Canale", "Channel"), RadioRules.channel(net.frequency) + " ("
                + net.frequency + " MHz)");
        }
        group.add(lang.pick("Larghezza", "Width"), net.width + " MHz");
        if (net.center > 0) {
            group.add(lang.pick("Centro", "Centre"), net.center + " MHz");
        }
        if (net.center1 > 0) {
            group.add(lang.pick("Centro del secondo segmento", "Second segment centre"),
                net.center1 + " MHz");
        }
        group.add("Standard", standard(net.standard, lang));
        if (net.ranging) {
            group.add(lang.pick("Misura della distanza", "Distance measurement"),
                lang.pick("risponde (802.11mc)", "responds (802.11mc)"));
        }
    }

    /** Generazione del Wi-Fi dal codice di Android (ScanResult.WIFI_STANDARD_*). */
    public static String standard(int code, Lang lang) {
        switch (code) {
            case 1:
                return "802.11a/b/g";
            case 4:
                return "Wi-Fi 4 (802.11n)";
            case 5:
                return "Wi-Fi 5 (802.11ac)";
            case 6:
                return "Wi-Fi 6 (802.11ax)";
            case 7:
                return "WiGig (802.11ad)";
            case 8:
                return "Wi-Fi 7 (802.11be)";
            default:
                return null;
        }
    }

    /** Protezione in uso dal codice di Android (WifiInfo.SECURITY_TYPE_*). */
    public static String securityType(int code, Lang lang) {
        String[] names = {
            lang.pick("aperta", "open"), "WEP", lang.pick("WPA/WPA2 con password (PSK)",
                "WPA/WPA2 with password (PSK)"), lang.pick("con account (EAP)",
                "with account (EAP)"), lang.pick("WPA3 con password (SAE)",
                "WPA3 with password (SAE)"), "WPA3-Enterprise 192 bit",
            lang.pick("aperta ma cifrata (OWE)", "open but encrypted (OWE)"), "WAPI-PSK",
            "WAPI-CERT", "WPA3-Enterprise", "OSEN", "Passpoint R1/R2", "Passpoint R3",
            "Easy Connect (DPP)"
        };
        if (code >= 0 && code < names.length) {
            return names[code];
        }
        return null;
    }

    // ---------------------------------------------------------------- protezione

    private static void security(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        group.add(lang.pick("In breve", "In short"),
            RadioRules.security(net.capabilities, lang));
        int count = 0;
        int index = 0;
        String text = net.capabilities;
        while (count < MAX_ITEMS) {
            int open = text.indexOf('[', index);
            int close = text.indexOf(']', open + 1);
            if (open < 0 || close < 0) {
                break;
            }
            String token = text.substring(open + 1, close);
            index = close + 1;
            count = count + 1;
            group.add("[" + token + "]", suite(token, lang));
        }
        if (!net.capabilities.isEmpty() && count == 0) {
            group.add(lang.pick("Capacità", "Capabilities"), net.capabilities);
        }
    }

    /**
     * Una voce di capabilities come la scrive Android: "WPA2-PSK-CCMP+TKIP", "RSN-SAE-CCMP",
     * "WPS", "MFPR". Ogni pezzo noto si spiega in poche parole; gli altri restano com'erano.
     */
    static String suite(String token, Lang lang) {
        String flat = token.replace("GCMP-256", "GCMP256").replace("GCMP-128", "GCMP128")
            .replace("PSK-SHA256", "PSKSHA256").replace("EAP-SHA256", "EAPSHA256")
            .replace("EAP_SUITE_B_192", "SUITEB192");
        StringBuilder text = new StringBuilder();
        int pieces = 0;
        for (String piece : flat.split("[-+/]")) {
            if (piece.isEmpty() || pieces >= MAX_ITEMS) {
                continue;
            }
            pieces = pieces + 1;
            String meaning = piece(piece, lang);
            if (meaning == null) {
                meaning = piece;
            }
            if (text.indexOf(meaning) >= 0) {
                continue;
            }
            if (text.length() > 0) {
                text.append("; ");
            }
            text.append(meaning);
        }
        return text.toString();
    }

    private static String piece(String piece, Lang lang) {
        switch (piece) {
            case "WPA":
                return lang.pick("WPA (vecchio, debole)", "WPA (old, weak)");
            case "WPA2":
                return "WPA2";
            case "RSN":
                return lang.pick("RSN (WPA2 o WPA3)", "RSN (WPA2 or WPA3)");
            case "WEP":
                return lang.pick("WEP, si viola in pochi minuti", "WEP, broken in minutes");
            case "PSK":
                return lang.pick("chiave condivisa (password)", "shared key (password)");
            case "PSKSHA256":
                return lang.pick("chiave condivisa con SHA-256", "shared key with SHA-256");
            case "SAE":
                return lang.pick("WPA3, password resistente ai tentativi",
                    "WPA3, password resistant to guessing");
            case "SAE_EXT_KEY":
                return lang.pick("WPA3 con chiavi più lunghe", "WPA3 with longer keys");
            case "EAP":
            case "EAPSHA256":
            case "IEEE8021X":
                return lang.pick("account personale (aziendale)", "personal account (enterprise)");
            case "SUITEB192":
                return lang.pick("aziendale a 192 bit", "enterprise 192-bit");
            case "OWE":
                return lang.pick("aperta ma cifrata (OWE)", "open but encrypted (OWE)");
            case "OWE_TRANSITION":
                return lang.pick("passaggio verso OWE", "OWE transition");
            case "FT":
                return lang.pick("passaggio veloce fra antenne (802.11r)",
                    "fast roaming (802.11r)");
            case "DPP":
                return "Easy Connect (DPP)";
            case "CCMP":
                return lang.pick("cifratura AES-CCMP, robusta", "AES-CCMP encryption, strong");
            case "GCMP128":
                return lang.pick("cifratura AES-GCMP 128 bit", "AES-GCMP 128-bit encryption");
            case "GCMP256":
                return lang.pick("cifratura AES-GCMP 256 bit", "AES-GCMP 256-bit encryption");
            case "TKIP":
                return lang.pick("cifratura TKIP, vecchia e debole",
                    "TKIP encryption, old and weak");
            case "ESS":
                return lang.pick("punto di accesso", "access point");
            case "IBSS":
                return lang.pick("rete fra pari, senza punto di accesso", "ad hoc, peer to peer");
            case "WPS":
                return lang.pick("WPS acceso: si entra anche con un PIN o un pulsante",
                    "WPS on: one can also join with a PIN or a button");
            case "MFPC":
                return lang.pick("gestione protetta possibile (PMF)",
                    "protected management possible (PMF)");
            case "MFPR":
                return lang.pick("gestione protetta obbligatoria (PMF)",
                    "protected management required (PMF)");
            case "PASSPOINT":
                return "Passpoint";
            default:
                return null;
        }
    }

    // ---------------------------------------------------------------- elementi

    private static void elements(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        for (RadioRules.Element element : net.elements) {
            byte[] data = element.data;
            if (element.ext >= 0) {
                String name = extName(element.ext, lang);
                if (name != null) {
                    group.add(name, lang.pick("presente, ", "present, ") + data.length
                        + lang.pick(" byte", " bytes"));
                }
                continue;
            }
            switch (element.id) {
                case 1:
                case 50:
                    group.add(lang.pick("Velocità", "Rates"), rates(data, lang));
                    break;
                case 3:
                    if (data.length >= 1) {
                        group.add(lang.pick("Canale dichiarato", "Declared channel"),
                            String.valueOf(data[0] & 0xFF));
                    }
                    break;
                case 7:
                    group.add(lang.pick("Paese", "Country"), country(data, lang));
                    break;
                case 11:
                    bssLoad(group, data, lang);
                    break;
                case 48:
                    group.add("RSN", rsn(data, lang));
                    break;
                case 45:
                    group.add("HT (Wi-Fi 4)", lang.pick("presente", "present"));
                    break;
                case 191:
                    group.add("VHT (Wi-Fi 5)", lang.pick("presente", "present"));
                    break;
                case 221:
                    vendor(group, element, net, lang);
                    break;
                default:
                    break;
            }
        }
    }

    /** Elementi estesi che conta riconoscere: generazioni 6 e 7. */
    private static String extName(int ext, Lang lang) {
        switch (ext) {
            case 35:
                return "HE (Wi-Fi 6)";
            case 36:
                return lang.pick("HE, funzionamento", "HE operation");
            case 59:
                return lang.pick("HE a 6 GHz", "HE 6 GHz");
            case 106:
                return lang.pick("EHT, funzionamento (Wi-Fi 7)", "EHT operation (Wi-Fi 7)");
            case 107:
                return lang.pick("Multi-collegamento (Wi-Fi 7)", "Multi-link (Wi-Fi 7)");
            case 108:
                return "EHT (Wi-Fi 7)";
            default:
                return null;
        }
    }

    /** Velocità in unità di 500 kbit/s; il bit alto segna quelle di base. */
    private static String rates(byte[] data, Lang lang) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < data.length && index < 32; index++) {
            int value = data[index] & 0xFF;
            int rate = value & 0x7F;
            String item;
            if (value == 0xFF) {
                item = lang.pick("richiede HT", "HT required");
            } else if (value == 0xFE) {
                item = lang.pick("richiede VHT", "VHT required");
            } else if (value == 0xFB) {
                item = lang.pick("solo SAE con hash-to-element", "SAE hash-to-element only");
            } else if (value == 0xFA) {
                item = lang.pick("richiede HE", "HE required");
            } else {
                item = rateText(rate);
                if ((value & 0x80) != 0) {
                    item = item + "*";
                }
            }
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(item);
        }
        return text.append(lang.pick(" Mbit/s (* di base)", " Mbit/s (* basic)")).toString();
    }

    private static String rateText(int halfMbits) {
        if (halfMbits % 2 == 0) {
            return String.valueOf(halfMbits / 2);
        }
        return (halfMbits / 2) + ".5";
    }

    /** Paese: due lettere e l'ambiente (' ' tutti, 'O' fuori, 'I' dentro, 'X' nessuno). */
    private static String country(byte[] data, Lang lang) {
        if (data.length < 2) {
            return Facts.hex(data, 0, data.length, MAX_HEX);
        }
        String code = Facts.text(data, 0, 2, 2);
        if (data.length >= 3) {
            int where = data[2] & 0xFF;
            if (where == 'O') {
                code = code + lang.pick(", solo all'aperto", ", outdoor only");
            } else if (where == 'I') {
                code = code + lang.pick(", solo al chiuso", ", indoor only");
            }
        }
        return code;
    }

    /** BSS Load: apparecchi collegati (2 byte), uso del canale su 255, capacità libera. */
    private static void bssLoad(Facts.Group group, byte[] data, Lang lang) {
        if (data.length < 5) {
            group.add("BSS Load", Facts.hex(data, 0, data.length, MAX_HEX));
            return;
        }
        group.add(lang.pick("Apparecchi collegati", "Connected devices"),
            String.valueOf(Facts.le16(data, 0)));
        group.add(lang.pick("Uso del canale", "Channel use"),
            ((data[2] & 0xFF) * 100 / 255) + "%");
        group.add(lang.pick("Capacità libera", "Free capacity"),
            Facts.le16(data, 3) * 32 + lang.pick(" µs al secondo", " µs per second"));
    }

    /** RSN: versione, cifratura di gruppo, cifrature, autenticazioni, capacità. */
    static String rsn(byte[] data, Lang lang) {
        if (data.length < 2) {
            return Facts.hex(data, 0, data.length, MAX_HEX);
        }
        StringBuilder text = new StringBuilder(lang.pick("versione ", "version "))
            .append(Facts.le16(data, 0));
        int at = 2;
        if (at + 4 <= data.length) {
            text.append(lang.pick("; gruppo ", "; group ")).append(cipher(data, at));
            at = at + 4;
        }
        String[] labels = {lang.pick("; cifrature ", "; ciphers "),
            lang.pick("; autenticazione ", "; authentication ")};
        for (int list = 0; list < 2; list++) {
            if (at + 2 > data.length) {
                return text.toString();
            }
            int count = Facts.le16(data, at);
            at = at + 2;
            text.append(labels[list]);
            for (int item = 0; item < count && item < MAX_ITEMS && at + 4 <= data.length;
                    item++) {
                if (item > 0) {
                    text.append('+');
                }
                if (list == 0) {
                    text.append(cipher(data, at));
                } else {
                    text.append(akm(data, at));
                }
                at = at + 4;
            }
            if (count > MAX_ITEMS) {
                return text.toString();
            }
        }
        if (at + 2 <= data.length) {
            int caps = Facts.le16(data, at);
            if ((caps & 0x40) != 0) {
                text.append(lang.pick("; PMF obbligatoria", "; PMF required"));
            } else if ((caps & 0x80) != 0) {
                text.append(lang.pick("; PMF possibile", "; PMF capable"));
            }
        }
        return text.toString();
    }

    private static boolean ieee(byte[] data, int at) {
        return data[at] == 0x00 && data[at + 1] == 0x0F && (data[at + 2] & 0xFF) == 0xAC;
    }

    /** Suite di cifratura (802.11-2020, tabella 9-149). */
    private static String cipher(byte[] data, int at) {
        String[] names = {"", "WEP-40", "TKIP", "", "CCMP-128", "WEP-104", "BIP-CMAC-128",
            "", "GCMP-128", "GCMP-256", "CCMP-256", "BIP-GMAC-128", "BIP-GMAC-256",
            "BIP-CMAC-256"};
        int type = data[at + 3] & 0xFF;
        if (ieee(data, at) && type < names.length && !names[type].isEmpty()) {
            return names[type];
        }
        return Facts.hex(data, at, at + 4, 4);
    }

    /** Suite di autenticazione (802.11-2020 tabella 9-151, 802.11be per 24 e 25). */
    private static String akm(byte[] data, int at) {
        String[] names = {"", "802.1X", "PSK", "FT-802.1X", "FT-PSK", "802.1X-SHA256",
            "PSK-SHA256", "TDLS", "SAE", "FT-SAE", "AP-PeerKey", "802.1X-SuiteB",
            "802.1X-SuiteB-192", "FT-802.1X-SHA384", "FILS-SHA256", "FILS-SHA384",
            "FT-FILS-SHA256", "FT-FILS-SHA384", "OWE", "FT-PSK-SHA384", "PSK-SHA384", "",
            "", "", "SAE-EXT-KEY", "FT-SAE-EXT-KEY"};
        int type = data[at + 3] & 0xFF;
        if (ieee(data, at) && type < names.length && !names[type].isEmpty()) {
            return names[type];
        }
        return Facts.hex(data, at, at + 4, 4);
    }

    /** Elemento del fornitore: prefisso, tipo, e il contenuto in byte. */
    private static void vendor(Facts.Group group, RadioRules.Element element,
                               RadioRules.WifiNet net, Lang lang) {
        byte[] data = element.data;
        if (data.length < 3) {
            return;
        }
        String prefix = Facts.hex(data, 0, 3, 3).replace(' ', ':');
        String maker = net.ouiMakers.get(prefix);
        for (String[] row : OUIS) {
            if (maker == null && row[0].equals(prefix)) {
                maker = row[1];
            }
        }
        String name = prefix;
        if (maker != null) {
            name = prefix + " " + maker;
        }
        String what = "";
        if (data.length >= 4 && prefix.equals("00:50:F2")) {
            int type = data[3] & 0xFF;
            if (type == 1) {
                what = "WPA, ";
            } else if (type == 2) {
                what = "WMM (QoS), ";
            } else if (type == 4) {
                what = "WPS, ";
            }
        } else if (data.length >= 4 && prefix.equals("50:6F:9A")) {
            int type = data[3] & 0xFF;
            if (type == 0x09) {
                what = "Wi-Fi Direct (P2P), ";
            } else if (type == 0x10) {
                what = "Hotspot 2.0, ";
            } else if (type == 0x16) {
                what = "MBO/OCE, ";
            }
        }
        group.add(lang.pick("Fornitore ", "Vendor ") + name, what
            + Facts.hex(data, 3, data.length, MAX_HEX));
    }

    // ---------------------------------------------------------------- WPS

    /**
     * Attributi WPS (Wi-Fi Simple Configuration 2.0, tipo e lunghezza di due byte ciascuno):
     * produttore, modello e nome dell'apparecchio dicono spesso che cos'è davvero.
     */
    private static void wps(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        for (RadioRules.Element element : net.elements) {
            byte[] data = element.data;
            if (element.id == 221 && data.length >= 4 && data[0] == 0x00 && data[1] == 0x50
                    && (data[2] & 0xFF) == 0xF2 && data[3] == 0x04) {
                wpsAttributes(group, data, lang);
                return;
            }
        }
    }

    static void wpsAttributes(Facts.Group group, byte[] data, Lang lang) {
        int at = 4;
        int count = 0;
        while (at + 4 <= data.length && count < 32) {
            int type = Facts.be16(data, at);
            int length = Facts.be16(data, at + 2);
            int start = at + 4;
            int end = start + length;
            count = count + 1;
            if (end > data.length) {
                group.add(lang.pick("Attenzione", "Warning"), lang.pick("attributo WPS più "
                    + "lungo dell'elemento: scartato", "WPS attribute longer than the element: "
                    + "discarded"));
                return;
            }
            wpsAttribute(group, type, data, start, end, lang);
            at = end;
        }
    }

    private static void wpsAttribute(Facts.Group group, int type, byte[] data, int start,
                                     int end, Lang lang) {
        switch (type) {
            case 0x1021:
                group.add(lang.pick("Produttore", "Manufacturer"),
                    Facts.text(data, start, end, MAX_TEXT));
                break;
            case 0x1023:
                group.add(lang.pick("Modello", "Model"), Facts.text(data, start, end, MAX_TEXT));
                break;
            case 0x1024:
                group.add(lang.pick("Numero di modello", "Model number"),
                    Facts.text(data, start, end, MAX_TEXT));
                break;
            case 0x1011:
                group.add(lang.pick("Nome dell'apparecchio", "Device name"),
                    Facts.text(data, start, end, MAX_TEXT));
                break;
            case 0x1042:
                group.add(lang.pick("Numero di serie", "Serial number"),
                    Facts.text(data, start, end, MAX_TEXT));
                break;
            case 0x1044:
                if (end - start == 1) {
                    String state = lang.pick("non configurato", "not configured");
                    if (data[start] == 2) {
                        state = lang.pick("configurato", "configured");
                    }
                    group.add(lang.pick("Stato WPS", "WPS state"), state);
                }
                break;
            case 0x1057:
                if (end - start == 1) {
                    String locked = lang.pick("no", "no");
                    if (data[start] != 0) {
                        locked = lang.pick("sì", "yes");
                    }
                    group.add(lang.pick("Accesso con PIN bloccato", "PIN access locked"),
                        locked);
                }
                break;
            case 0x1041:
                if (end - start == 1 && data[start] != 0) {
                    group.add(lang.pick("Accoppiamento WPS", "WPS pairing"),
                        lang.pick("aperto adesso", "open right now"));
                }
                break;
            case 0x1054:
                if (end - start == 8) {
                    group.add(lang.pick("Tipo di apparecchio", "Device type"),
                        deviceType(Facts.be16(data, start), Facts.be16(data, start + 6), lang));
                }
                break;
            default:
                break;
        }
    }

    /** Categoria principale WPS (WSC 2.0, tabella 41); per fotocamere e microfoni anche il tipo. */
    static String deviceType(int category, int sub, Lang lang) {
        String[][] names = {
            {"", ""}, {"computer", "computer"}, {"tastiera o mouse", "input device"},
            {"stampante o scanner", "printer or scanner"}, {"fotocamera", "camera"},
            {"archivio di rete", "storage"}, {"apparecchio di rete", "network infrastructure"},
            {"schermo", "display"}, {"multimediale", "multimedia device"},
            {"console da gioco", "gaming device"}, {"telefono", "telephone"},
            {"audio", "audio device"}
        };
        String text = lang.pick("categoria ", "category ") + category;
        if (category > 0 && category < names.length) {
            text = lang.pick(names[category][0], names[category][1]);
        }
        if (category == 4) {
            String[][] cameras = {
                {"", ""}, {"fotocamera digitale", "digital still camera"},
                {"videocamera", "video camera"}, {"webcam", "web camera"},
                {"telecamera di sicurezza", "security camera"}
            };
            if (sub > 0 && sub < cameras.length) {
                text = lang.pick(cameras[sub][0], cameras[sub][1]);
            }
        }
        if (category == 11 && sub == 6) {
            text = lang.pick("microfono", "microphone");
        }
        return text + " (" + category + "/" + sub + ")";
    }

    // ---------------------------------------------------------------- vicini e grezzi

    private static void neighbours(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        for (RadioRules.Affiliate link : net.links) {
            group.add(lang.pick("Collegamento ", "Link ") + link.id, link.mac + ", "
                + androidBand(link.band) + lang.pick(", canale ", ", channel ") + link.channel);
        }
        int shown = 0;
        for (RadioRules.Element element : net.elements) {
            if (element.id == 201) {
                shown = shown + reducedNeighbours(group, element.data, MAX_ITEMS - shown, lang);
            }
        }
    }

    private static String androidBand(int band) {
        if (band == 1) {
            return "2,4 GHz";
        }
        if (band == 2) {
            return "5 GHz";
        }
        if (band == 8) {
            return "6 GHz";
        }
        if (band == 16) {
            return "60 GHz";
        }
        return "?";
    }

    /**
     * Reduced Neighbor Report (802.11-2020, 9.4.2.170): per ogni gruppo l'intestazione di due
     * byte, classe e canale, poi le voci; dalla voce lunga almeno 7 byte esce il BSSID di un
     * vicino, spesso una rete nascosta dello stesso apparecchio. Restituisce le voci scritte.
     */
    static int reducedNeighbours(Facts.Group group, byte[] data, int room, Lang lang) {
        int at = 0;
        int written = 0;
        while (at + 4 <= data.length && written < room) {
            int header = Facts.le16(data, at);
            int count = ((header >> 4) & 0x0F) + 1;
            int size = (header >> 8) & 0xFF;
            int channel = data[at + 3] & 0xFF;
            at = at + 4;
            if (size == 0 || (header & 0x03) != 0) {
                // Formato riservato o vuoto: non so dove comincia il gruppo dopo
                break;
            }
            for (int item = 0; item < count && written < room; item++) {
                if (at + size > data.length) {
                    return written;
                }
                String value = lang.pick("canale ", "channel ") + channel;
                if (size >= 7) {
                    value = Facts.hex(data, at + 1, at + 7, 6).replace(' ', ':') + ", " + value;
                }
                group.add(lang.pick("Vicino annunciato", "Announced neighbour"), value);
                written = written + 1;
                at = at + size;
            }
        }
        return written;
    }

    private static void raw(Facts.Group group, RadioRules.WifiNet net, Lang lang) {
        for (RadioRules.Element element : net.elements) {
            String name = "#" + element.id;
            if (element.ext >= 0) {
                name = name + "." + element.ext;
            }
            group.add(name, lang.pick("lunghezza ", "length ") + element.data.length + ": "
                + Facts.hex(element.data, 0, element.data.length, 255));
        }
    }
}
