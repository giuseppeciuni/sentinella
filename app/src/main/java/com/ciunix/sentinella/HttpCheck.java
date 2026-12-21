package com.ciunix.sentinella;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;

/**
 * «Analizza HTTP»: una sola richiesta GET alla pagina iniziale di un apparecchio della rete, e
 * ciò che risponde: stato, tempi, intestazioni, titolo e, in HTTPS, versione TLS e certificato.
 * Non segue i rinvii: dice dove porterebbero, e se porterebbero fuori dall'apparecchio. Il
 * certificato si legge anche se nessuno lo garantisce: in casa lo sono quasi tutti, e qui si
 * guarda soltanto, non si manda nulla di segreto.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class HttpCheck {

    /** Tempo per tutta la risposta, dopo il collegamento. */
    static final int WAIT_MS = 6000;
    /** Le intestazioni si mostrano tutte, ma non oltre questo numero. */
    private static final int MAX_HEADERS = 60;
    private static final Pattern TITLE = Pattern.compile("<title[^>]*>(.*?)</title>",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private HttpCheck() {
    }

    /** La scheda di una pagina; un errore se non risponde, o non risponde in HTTP. */
    static Facts run(Link link, InetAddress host, int port, boolean secure, Lang lang)
            throws IOException {
        long start = System.nanoTime();
        try (Socket socket = Web.open(link, host, port, secure, WAIT_MS)) {
            long connected = System.nanoTime();
            socket.getOutputStream().write(Web.request(host, port, "GET", "/",
                "Accept: text/html, */*\r\n", ""));
            socket.getOutputStream().flush();
            Web.Reply reply = Web.read(socket, "GET", WAIT_MS);
            long done = System.nanoTime();
            Facts facts = new Facts();
            answer(facts.group(lang.pick("Risposta", "Answer")), reply, host,
                (connected - start) / 1000000L, (done - connected) / 1000000L, lang);
            Facts.Group headers = facts.group(lang.pick("Intestazioni", "Headers"));
            List<String> lines = reply.lines();
            for (int index = 1; index < lines.size() && index <= MAX_HEADERS; index++) {
                String line = lines.get(index);
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.add(line.substring(0, colon).trim(), line.substring(colon + 1));
                }
            }
            Facts.Group tls = facts.group(lang.pick("Cifratura", "Encryption"));
            if (socket instanceof SSLSocket) {
                cipher(tls, (SSLSocket) socket, lang);
            } else {
                tls.add(lang.pick("Cifratura", "Encryption"), lang.pick("nessuna: chi è nella "
                    + "rete può leggere ciò che passa, password comprese",
                    "none: anyone on the network can read what passes, passwords included"));
            }
            return facts;
        }
    }

    private static void answer(Facts.Group group, Web.Reply reply, InetAddress host,
                               long connectMs, long answerMs, Lang lang) {
        group.add(LanFacts.label("Status", lang), reply.lines().get(0));
        group.add(lang.pick("Tempi", "Times"), lang.pick("collegamento ", "connection ")
            + connectMs + " ms, " + lang.pick("risposta ", "answer ") + answerMs + " ms");
        group.add(lang.pick("Caratteri letti", "Characters read"),
            String.valueOf(reply.text.length()));
        group.add(LanFacts.label("Title", lang), title(reply.text));
        String location = reply.header("location");
        if (!location.isEmpty()) {
            String where = lang.pick(" (non seguito)", " (not followed)");
            if (leaves(location, host)) {
                where = lang.pick(" (non seguito: porta fuori da questo apparecchio)",
                    " (not followed: it leads away from this device)");
            }
            group.add(lang.pick("Rimanda a", "Redirects to"), location + where);
        }
    }

    private static void cipher(Facts.Group group, SSLSocket socket, Lang lang) throws IOException {
        SSLSession session = socket.getSession();
        group.add(lang.pick("Versione", "Version"), session.getProtocol());
        group.add(lang.pick("Cifra", "Cipher suite"), session.getCipherSuite());
        group.add(lang.pick("Impronta SHA-256", "SHA-256 fingerprint"), Tls.print(socket));
        Certificate[] chain = session.getPeerCertificates();
        if (chain.length > 0 && chain[0] instanceof X509Certificate) {
            for (String[] row : Ports.describe((X509Certificate) chain[0])) {
                group.add(LanFacts.label(row[0], lang), LanFacts.label(row[1], lang));
            }
        }
        group.add(lang.pick("Certificati nella catena", "Certificates in the chain"),
            String.valueOf(chain.length));
    }

    /** Il titolo della pagina, senza a capo né spazi doppi; vuoto se non c'è. */
    static String title(String page) {
        Matcher found = TITLE.matcher(page);
        if (!found.find()) {
            return "";
        }
        return NetworkScanner.clean(found.group(1).replaceAll("\\s+", " ").trim(), 160);
    }

    /** Vero se il rinvio porta a un altro indirizzo: uno relativo resta sull'apparecchio. */
    static boolean leaves(String location, InetAddress host) {
        try {
            URI uri = new URI(location.trim());
            if (uri.getHost() == null) {
                return false;
            }
            String there = uri.getHost().toLowerCase(Locale.ROOT);
            if (there.startsWith("[") && there.endsWith("]")) {
                there = there.substring(1, there.length() - 1);
            }
            return !there.equals(host.getHostAddress().toLowerCase(Locale.ROOT));
        } catch (URISyntaxException unreadable) {
            return true;
        }
    }
}
