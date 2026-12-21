package com.ciunix.sentinella;

import java.util.List;

/**
 * Scheda tecnica di un dispositivo della rete: ciò che ha risposto a ogni domanda, con la
 * domanda da cui viene. Prima e ultima volta che è stato visto le aggiunge la pagina.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class LanFacts {

    // Nomi tecnici tradotti; quelli che non stanno qui (campi TXT, intestazioni) restano come sono
    private static final String[][] LABELS = {
        {"Status", "Stato", "Status"},
        {"Title", "Titolo", "Title"},
        {"subject", "Soggetto", "Subject"},
        {"issuer", "Emesso da", "Issuer"},
        {"validity", "Validità", "Validity"},
        {"key", "Chiave", "Key"},
        {"names", "Nomi", "Names"},
        {"Protocol", "Protocollo", "Protocol"},
        {"Scope", "Ambito", "Scope"},
        {"Types", "Tipi", "Types"},
        {"NetBIOS group", "Gruppo NetBIOS", "NetBIOS group"}
    };

    private LanFacts() {
    }

    public static Facts of(NetworkScanner.Device device, Lang lang) {
        Facts facts = new Facts();
        List<NetworkScanner.Datum> data = device.getData();
        identity(facts.group(lang.pick("Identità", "Identity")), device, data, lang);
        address(facts.group(lang.pick("Indirizzo e produttore", "Address and maker")), device,
            lang);
        answers(facts.group(lang.pick("Come risponde", "How it answers")), device, data, lang);
        ports(facts.group(lang.pick("Porte aperte", "Open ports")), device, data, lang);
        Facts.Group web = facts.group(lang.pick("Web e certificati", "Web and certificates"));
        for (NetworkScanner.WebPage page : device.getPages()) {
            String what = lang.pick("Pagina", "Page");
            if (page.declared) {
                what = lang.pick("Pagina dichiarata", "Declared page");
            }
            web.add(what, page.url);
        }
        copy(web, data, NetworkScanner.WEB, lang);
        copy(web, data, NetworkScanner.CERT, lang);
        copy(facts.group(lang.pick("Nomi dichiarati", "Declared names")), data,
            NetworkScanner.NAME, lang);
        copy(facts.group(lang.pick("Video", "Video")), data, NetworkScanner.VIDEO, lang);
        copy(facts.group(lang.pick("Servizi annunciati", "Announced services")), data,
            NetworkScanner.SERVICE, lang);
        deduced(facts.group(lang.pick("Che cosa ne deduco", "What I deduce")), device, lang);
        return facts;
    }

    private static void identity(Facts.Group group, NetworkScanner.Device device,
                                 List<NetworkScanner.Datum> data, Lang lang) {
        group.add(lang.pick("Nome", "Name"), device.getName());
        group.add(lang.pick("Che cosa sembra", "What it looks like"), device.getTitle(lang));
        group.add(lang.pick("Simbolo", "Symbol"), device.getSymbol().label(lang));
        copy(group, data, NetworkScanner.IDENTITY, lang);
    }

    private static void address(Facts.Group group, NetworkScanner.Device device, Lang lang) {
        group.add("IPv4", device.ip);
        if (device.gateway) {
            group.add(lang.pick("Ruolo", "Role"), lang.pick("router della rete",
                "network router"));
        }
        String mac = device.mac;
        if (mac.isEmpty()) {
            group.add("MAC", lang.pick("non letto (Android non lo lascia leggere su questo "
                + "telefono, oppure non è nella tabella dei vicini)",
                "not read (Android does not allow it on this phone, or it is not in the "
                + "neighbour table)"));
            return;
        }
        group.add("MAC", mac);
        group.add("OUI", mac.substring(0, Math.min(8, mac.length())));
        if (RadioRules.isRandomMac(mac)) {
            group.add(lang.pick("Tipo di indirizzo", "Address type"), lang.pick(
                "inventato dall'apparecchio (bit locale acceso): non dice il produttore",
                "made up by the device (local bit set): it does not tell the maker"));
        } else {
            group.add(lang.pick("Tipo di indirizzo", "Address type"), lang.pick(
                "di fabbrica: i primi tre byte dicono chi ha fatto la scheda di rete",
                "factory address: the first three bytes tell who made the network card"));
        }
        group.add(lang.pick("Produttore", "Maker"), device.vendor);
        if (device.vendorSymbol != null) {
            group.add(lang.pick("Di solito produce", "Usually makes"),
                device.vendorSymbol.label(lang));
        }
    }

    private static void answers(Facts.Group group, NetworkScanner.Device device,
                                List<NetworkScanner.Datum> data, Lang lang) {
        if (device.hasAnswered()) {
            group.add(lang.pick("Presenza", "Presence"), lang.pick("ha risposto di persona",
                "answered in person"));
        } else if (device.isTalkative() || !device.getOpenPorts().isEmpty()) {
            // Dall'elenco salvato: chi ha risposto in un altro controllo non è muto
            group.add(lang.pick("Presenza", "Presence"), lang.pick("di solito risponde",
                "it usually answers"));
        } else if (!device.mac.isEmpty()) {
            group.add(lang.pick("Presenza", "Presence"), lang.pick(
                "solo nella tabella dei vicini (ARP): non risponde a ping né a connessioni",
                "only in the neighbour table (ARP): it ignores ping and connections"));
        }
        for (NetworkScanner.Datum datum : data) {
            if (!datum.topic.equals(NetworkScanner.ANSWER)) {
                continue;
            }
            String value = datum.value;
            if (datum.name.equals("TTL") && value.matches("[0-9]{1,3}")) {
                value = value + " (" + Trace.systemOf(Integer.parseInt(value), lang) + ")";
            } else if (value.equals("RST")) {
                value = lang.pick("RST, porta chiusa ma apparecchio presente",
                    "RST, port closed but device present");
            } else if (value.equals("SYN-ACK")) {
                value = lang.pick("SYN-ACK, porta aperta", "SYN-ACK, port open");
            }
            group.add(name(datum, lang), value);
        }
    }

    private static void ports(Facts.Group group, NetworkScanner.Device device,
                              List<NetworkScanner.Datum> data, Lang lang) {
        List<Ports.Open> services = device.getServices();
        if (device.examined) {
            for (Ports.Open open : services) {
                group.add(open.port + portSuffix(open.udp), describe(open, lang));
            }
            if (services.isEmpty()) {
                group.add(lang.pick("Esito", "Result"), lang.pick("nessuna porta aperta tra "
                    + "quelle chieste", "no open port among those asked"));
            }
            if (device.moreOpen > 0) {
                group.add(lang.pick("Altre", "More"), lang.pick("ancora " + device.moreOpen
                    + " porte aperte, non descritte", device.moreOpen
                    + " more open ports, not described"));
            }
            if (device.examinedPartly) {
                group.add(lang.pick("Nota", "Note"), lang.pick("controllo interrotto: "
                    + "l'elenco può essere incompleto", "check interrupted: the list may be "
                    + "incomplete"));
            }
            return;
        }
        for (int port : device.getOpenPorts()) {
            StringBuilder value = new StringBuilder();
            String known = Ports.name(port);
            if (known.isEmpty()) {
                value.append(lang.pick("servizio sconosciuto", "unknown service"));
            } else {
                value.append(known).append(" (");
                value.append(lang.pick("dal numero", "from the number")).append(')');
            }
            for (NetworkScanner.Datum datum : data) {
                if (datum.topic.equals(NetworkScanner.PORT)
                        && datum.name.equals(String.valueOf(port))) {
                    value.append(" · ").append(datum.value);
                }
            }
            group.add(port + "/tcp", value.toString());
        }
    }

    private static String portSuffix(boolean udp) {
        if (udp) {
            return "/udp";
        }
        return "/tcp";
    }

    /** Una porta in una riga: protocollo, come è stato riconosciuto, versione, TLS. */
    static String describe(Ports.Open open, Lang lang) {
        StringBuilder value = new StringBuilder();
        String protocol = open.protocol;
        if (protocol.isEmpty() || protocol.equals("?")) {
            protocol = lang.pick("servizio sconosciuto", "unknown service");
        }
        value.append(protocol).append(" (");
        if (open.how == Ports.How.ANSWER) {
            value.append(lang.pick("dalla risposta", "from the answer"));
        } else {
            value.append(lang.pick("dal numero", "from the number"));
        }
        value.append(')');
        if (!open.version.isEmpty()) {
            value.append(" · ").append(open.version);
        }
        if (!open.tls.isEmpty()) {
            value.append(" · ").append(open.tls);
        }
        return value.toString();
    }

    private static void deduced(Facts.Group group, NetworkScanner.Device device, Lang lang) {
        group.add(lang.pick("Giudizio", "Judgement"), device.getTitle(lang));
        String level = lang.pick("nessun avviso", "no warning");
        if (device.getLevel() == NetworkScanner.Level.ALERT) {
            level = lang.pick("allarme", "alert");
        } else if (device.getLevel() == NetworkScanner.Level.WARN) {
            level = lang.pick("da verificare", "to be checked");
        }
        group.add(lang.pick("Livello", "Level"), level);
        group.add(lang.pick("Punteggio telecamera", "Camera score"), device.getCameraScore()
            + lang.pick("/100 (possibile da ", "/100 (possible from ")
            + NetworkScanner.CAMERA_POSSIBLE + lang.pick(", probabile da ", ", probable from ")
            + NetworkScanner.CAMERA_LIKELY + ")");
        if (device.isGuess()) {
            group.add(lang.pick("Simbolo", "Symbol"), lang.pick("solo un'ipotesi",
                "only a guess"));
        }
        int index = 1;
        for (String evidence : device.getEvidence()) {
            group.add(lang.pick("Indizio ", "Clue ") + index, evidence);
            index = index + 1;
        }
    }

    /** Copia i dati di un argomento, ognuno con la sua fonte. */
    private static void copy(Facts.Group group, List<NetworkScanner.Datum> data, String topic,
                             Lang lang) {
        for (NetworkScanner.Datum datum : data) {
            if (datum.topic.equals(topic)) {
                String value = datum.value;
                if (value.equals("self-signed")) {
                    value = lang.pick("lui stesso (certificato autofirmato)",
                        "itself (self-signed certificate)");
                }
                group.add(name(datum, lang), value);
            }
        }
    }

    /** Il nome tecnico tradotto, se è fra quelli che si traducono. */
    static String label(String raw, Lang lang) {
        String label = raw;
        for (String[] row : LABELS) {
            if (row[0].equals(raw)) {
                label = lang.pick(row[1], row[2]);
            }
        }
        if (raw.equals("self-signed")) {
            label = lang.pick("lui stesso (certificato autofirmato)",
                "itself (self-signed certificate)");
        }
        return label;
    }

    private static String name(NetworkScanner.Datum datum, Lang lang) {
        String label = label(datum.name, lang);
        if (datum.source.isEmpty() || datum.source.equals(label)) {
            return label;
        }
        if (datum.topic.equals(NetworkScanner.NAME)) {
            return datum.source;
        }
        return datum.source + " · " + label;
    }
}
