package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Porte di un solo apparecchio della rete e che cosa parla davvero dietro ciascuna.
 * Riconosce il protocollo solo con domande innocue: aspetta il messaggio di benvenuto, chiede
 * la pagina iniziale (GET /), saluta in TLS, chiede OPTIONS a RTSP e fa le domande di scoperta
 * che lo scanner conosce già. Mai un accesso, neanche vuoto: nessun utente FTP, nessun CONNECT
 * MQTT, nessuna community SNMP, nessuna parola a un database oltre a ciò che dice per primo.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Ports {

    /** Riceve l'avanzamento, da thread diversi. */
    public interface Listener {
        void onProgress(int percent, String what);
    }

    /** Come è stato riconosciuto il protocollo. */
    public enum How { ANSWER, NUMBER }

    /** Una porta aperta. */
    public static class Open {
        public final int port;
        public final boolean udp;
        /** Protocollo, per esempio "HTTP" o "SSH"; vuoto se non si sa. */
        public String protocol = "";
        public How how = How.NUMBER;
        /** Versione o messaggio di benvenuto, ripulito. */
        public String version = "";
        /** Versione TLS e cifratura, vuoto se non parla TLS. */
        public String tls = "";
        /** Voci del certificato: nome e valore. */
        public final List<String[]> certificate = new ArrayList<String[]>();
        /** Risposta HTTP o RTSP grezza, limitata: la legge lo scanner per i suoi indizi. */
        String reply = "";
        boolean secure = false;
        /** Pacchetti UDP ricevuti, limitati. */
        final List<byte[]> packets = new ArrayList<byte[]>();

        Open(int port, boolean udp) {
            this.port = port;
            this.udp = udp;
        }
    }

    /**
     * Porte note, scelte per ciò che si trova in una casa o in un albergo: pagine web e loro
     * varianti, video, condivisione di file, stampanti, controllo a distanza, database, domotica,
     * musica e video in casa, voce. Una porta, il suo nome breve.
     */
    private static final String[] NAMES = {
        "21 FTP", "22 SSH", "23 Telnet", "25 SMTP", "53 DNS", "80 HTTP", "81 HTTP", "82 HTTP",
        "88 HTTP", "110 POP3", "111 RPC", "135 MS-RPC", "139 NetBIOS", "143 IMAP", "443 HTTPS",
        "445 SMB", "515 LPD", "548 AFP", "554 RTSP", "591 HTTP", "631 IPP", "873 rsync",
        "1400 Sonos", "1433 SQL Server", "1521 Oracle", "1720 H.323", "1880 Node-RED",
        "1883 MQTT", "1935 RTMP", "2000 SCCP", "2049 NFS", "2323 Telnet", "3000 HTTP",
        "3260 iSCSI", "3306 MySQL", "3389 RDP", "3689 DAAP", "4443 HTTPS", "5000 HTTP/UPnP",
        "5001 HTTPS", "5060 SIP", "5061 SIP-TLS", "5357 WSD", "5432 PostgreSQL", "5544 RTSP",
        "5555 ADB", "5800 VNC-HTTP", "5900 VNC", "5901 VNC", "5938 TeamViewer", "6053 ESPHome",
        "6379 Redis", "6668 Tuya", "7000 AirPlay", "7070 AnyDesk", "7080 HTTP", "7443 HTTPS",
        "7547 TR-069", "8000 HTTP", "8001 HTTP", "8008 HTTP", "8009 Google Cast", "8060 Roku",
        "8080 HTTP", "8081 HTTP", "8082 HTTP", "8086 InfluxDB", "8088 HTTP", "8089 HTTPS",
        "8090 HTTP", "8096 Jellyfin", "8123 Home Assistant", "8181 HTTP", "8200 DLNA",
        "8291 Winbox", "8443 HTTPS", "8554 RTSP", "8883 MQTT-TLS", "8888 HTTP", "8899 ONVIF",
        "9000 HTTP", "9080 HTTP", "9090 HTTP", "9100 JetDirect", "9200 Elasticsearch",
        "9443 HTTPS", "9527 XMeye", "9999 Kasa", "10000 Webmin", "10443 HTTPS", "10554 RTSP",
        "27017 MongoDB", "32400 Plex", "34567 XMeye", "34599 XMeye", "37777 Dahua",
        "37778 Dahua", "49152 UPnP", "49153 UPnP", "55443 Yeelight", "62078 iPhone"
    };

    /** Servizi UDP che rispondono a una domanda semplice. */
    private static final String[] UDP_NAMES = {
        "53 DNS", "123 NTP", "137 NetBIOS", "1900 SSDP", "3702 WS-Discovery", "5353 mDNS",
        "5683 CoAP", "32108 PPPP"
    };

    /**
     * Porte a cui non si scrive nulla, si aspetta solo il benvenuto: stampanti che stamperebbero
     * la domanda, accessi che la prenderebbero per un nome utente, database e posta.
     */
    private static final Set<Integer> NO_TALK = new HashSet<Integer>(Arrays.asList(
        21, 23, 25, 110, 135, 139, 143, 445, 515, 1433, 1521, 1720, 1883, 2000, 2323, 3260,
        3306, 3389, 5060, 5061, 5432, 5555, 5900, 5901, 5938, 6379, 7070, 8291, 8883, 9100,
        9101, 9102, 9103, 27017, 62078));

    private static final int[] RTSP_PORTS = {554, 5544, 8554, 10554};
    private static final int MAX_OPEN = 200;
    private static final int MAX_REPLY = 16384;
    private static final int MAX_PACKETS = 24;
    private static final int THREADS = 6;
    private static final int TALKERS = 3;
    private static final long KNOWN_MS = 12000L;
    /** Oltre questo tempo le porte aperte restano in elenco col solo nome. */
    private static final long KNOWN_TALK_MS = 15000L;
    // Chi tace a ogni porta richiederebbe più di un'ora: intanto i controlli aspetterebbero
    private static final long ALL_MS = 600000L;
    private static final long ALL_TALK_MS = 660000L;
    /** Porte cifrate che non sono pagine: solo il saluto TLS, nessuna domanda. */
    private static final Set<Integer> TLS_ONLY = new HashSet<Integer>(Arrays.asList(5061, 8883));

    private static final Map<Integer, String> TCP_TABLE = table(NAMES);
    private static final Map<Integer, String> UDP_TABLE = table(UDP_NAMES);

    private final Lang lang;
    private volatile boolean cancelled = false;
    /** Vero se la scansione è finita prima di aver chiesto tutto (tempo o annullamento). */
    public volatile boolean partial = false;
    /** Porte aperte oltre MAX_OPEN: contate e non descritte. */
    public final AtomicInteger moreOpen = new AtomicInteger();

    public Ports(Lang lang) {
        this.lang = lang;
    }

    public void cancel() {
        cancelled = true;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    private static Map<Integer, String> table(String[] rows) {
        Map<Integer, String> map = new HashMap<Integer, String>();
        for (String row : rows) {
            int space = row.indexOf(' ');
            map.put(Integer.valueOf(row.substring(0, space)), row.substring(space + 1));
        }
        return map;
    }

    /** Nome del servizio che di solito sta su quella porta TCP, vuoto se non lo so. */
    public static String name(int port) {
        String name = TCP_TABLE.get(port);
        if (name == null) {
            return "";
        }
        return name;
    }

    /** Come name, per UDP. */
    public static String udpName(int port) {
        String name = UDP_TABLE.get(port);
        if (name == null) {
            return "";
        }
        return name;
    }

    /** Le porte note, in ordine. */
    public static int[] wellKnown() {
        int[] ports = new int[NAMES.length];
        for (int index = 0; index < NAMES.length; index++) {
            String row = NAMES[index];
            ports[index] = Integer.parseInt(row.substring(0, row.indexOf(' ')));
        }
        return ports;
    }

    /** Vero per le porte a cui non si scrive: stampano, registrano un accesso o si bloccano. */
    static boolean isDelicate(int port) {
        return NO_TALK.contains(port);
    }

    // ---------------------------------------------------------------- scansione

    /**
     * Cerca le porte aperte di ip e riconosce che cosa ci parla. all: tutte le 65535 porte TCP,
     * le note per prime, dieci minuti al massimo; altrimenti solo le note, una ventina di secondi.
     */
    public List<Open> scan(final String ip, boolean all, Listener listener) {
        Listener progress = listener;
        if (progress == null) {
            progress = new Listener() {
                @Override
                public void onProgress(int percent, String what) {
                    // Nessuno ascolta
                }
            };
        }
        final long start = System.nanoTime();
        List<Open> found = new ArrayList<Open>();
        progress.onProgress(1, lang.pick("Servizi UDP", "UDP services"));
        found.addAll(udpServices(ip));
        int[] ports = wellKnown();
        int timeout = 600;
        long limit = KNOWN_MS;
        long talkLimit = KNOWN_TALK_MS;
        if (all) {
            ports = everyPort();
            timeout = 400;
            limit = ALL_MS;
            talkLimit = ALL_TALK_MS;
        }
        List<Integer> open = connectAll(ip, ports, timeout, limit, progress);
        final String recognising = lang.pick("Riconosco i protocolli", "Recognising protocols");
        progress.onProgress(80, recognising);
        // Ogni porta riconosciuta porta la barra verso 99: ognuna può chiedere secondi
        final Listener told = progress;
        final AtomicInteger recognised = new AtomicInteger();
        final int asked = Math.max(open.size(), 1);
        final List<Open> tcp = Collections.synchronizedList(new ArrayList<Open>());
        final List<Integer> queue = Collections.synchronizedList(new ArrayList<Integer>(open));
        final long talkEnd = start + talkLimit * 1000000L;
        Thread[] workers = new Thread[TALKERS];
        for (int index = 0; index < workers.length; index++) {
            workers[index] = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!cancelled && System.nanoTime() < talkEnd) {
                        Integer port;
                        synchronized (queue) {
                            if (queue.isEmpty()) {
                                return;
                            }
                            port = queue.remove(0);
                        }
                        try {
                            tcp.add(recognise(ip, port));
                        } catch (RuntimeException ignored) {
                            // Una risposta malformata non ferma le altre porte
                        }
                        told.onProgress(80 + recognised.incrementAndGet() * 19 / asked,
                            recognising);
                    }
                }
            }, "sentinella-porte");
            workers[index].setDaemon(true);
            workers[index].start();
        }
        join(workers);
        found.addAll(tcp);
        // Tempo finito o annullato: le porte aperte si dicono lo stesso, col nome del numero
        for (int port : new ArrayList<Integer>(queue)) {
            Open unasked = new Open(port, false);
            unasked.protocol = name(port);
            found.add(unasked);
            partial = true;
        }
        Collections.sort(found, new Comparator<Open>() {
            @Override
            public int compare(Open first, Open second) {
                if (first.udp != second.udp) {
                    return Boolean.compare(first.udp, second.udp);
                }
                return Integer.compare(first.port, second.port);
            }
        });
        if (cancelled) {
            partial = true;
        }
        progress.onProgress(100, lang.pick("Porte controllate", "Ports checked"));
        return found;
    }

    /** Tutte le porte, con le note davanti: se il tempo finisce mancano le meno probabili. */
    static int[] everyPort() {
        int[] known = wellKnown();
        int[] ports = Arrays.copyOf(known, 65535);
        int at = known.length;
        for (int port = 1; port <= 65535; port++) {
            if (!TCP_TABLE.containsKey(port)) {
                ports[at] = port;
                at = at + 1;
            }
        }
        return ports;
    }

    private static void join(Thread[] workers) {
        for (Thread worker : workers) {
            try {
                worker.join();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** Prova ogni porta, poche alla volta: certi apparecchi economici si piantano. */
    private List<Integer> connectAll(final String ip, final int[] ports, final int timeout,
                                     long limitMs, final Listener progress) {
        final List<Integer> open = Collections.synchronizedList(new ArrayList<Integer>());
        final AtomicInteger next = new AtomicInteger();
        final AtomicInteger shown = new AtomicInteger(-1);
        String first = "";
        if (ports.length > 0) {
            first = lang.pick("Porta ", "Port ") + ports[0];
        }
        final AtomicReference<String> said = new AtomicReference<String>(first);
        final long deadline = System.nanoTime() + limitMs * 1000000L;
        Thread[] workers = new Thread[THREADS];
        for (int index = 0; index < workers.length; index++) {
            workers[index] = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!cancelled) {
                        int at = next.getAndIncrement();
                        if (at >= ports.length) {
                            return;
                        }
                        if (System.nanoTime() > deadline) {
                            partial = true;
                            return;
                        }
                        int port = ports[at];
                        if (at % 64 == 0) {
                            said.set(lang.pick("Porta ", "Port ") + port);
                        }
                        if (isOpen(ip, port, timeout)) {
                            if (open.size() < MAX_OPEN) {
                                open.add(port);
                            } else {
                                moreOpen.incrementAndGet();
                            }
                        }
                        // A ogni passo della barra, ma il nome di una porta solo ogni 64:
                        // chi legge l'elenco non vuole cento righe di numeri
                        int percent = 2 + (int) (at * 78L / ports.length);
                        int before = shown.get();
                        if (percent > before && shown.compareAndSet(before, percent)) {
                            progress.onProgress(percent, said.get());
                        }
                    }
                }
            }, "sentinella-porte");
            workers[index].setDaemon(true);
            workers[index].start();
        }
        join(workers);
        List<Integer> sorted = new ArrayList<Integer>(open);
        Collections.sort(sorted);
        return sorted;
    }

    private static boolean isOpen(String ip, int port, int timeout) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), timeout);
            return true;
        } catch (IOException error) {
            return false;
        } catch (RuntimeException error) {
            return false;
        }
    }

    // ---------------------------------------------------------------- riconoscimento TCP

    /** Che cosa parla sulla porta: prima ascolto, poi, se si può, una domanda innocua. */
    Open recognise(String ip, int port) {
        Open open = new Open(port, false);
        open.protocol = name(port);
        if (TLS_ONLY.contains(port)) {
            greetTls(ip, open, false);
            return open;
        }
        // Le pagine web non salutano per prime: inutile aspettare
        if (open.protocol.equals("HTTPS") && greetTls(ip, open, true)) {
            return open;
        }
        if (open.protocol.equals("HTTP") && answersPage(ip, open)) {
            return open;
        }
        String banner = listen(ip, port);
        if (!banner.isEmpty()) {
            readBanner(open, banner);
            return open;
        }
        if (NO_TALK.contains(port) || cancelled) {
            return open;
        }
        boolean rtsp = false;
        for (int candidate : RTSP_PORTS) {
            rtsp = rtsp || candidate == port;
        }
        if (rtsp && readReply(open, ask(ip, port, "OPTIONS rtsp://" + ip + ":" + port
                + "/ RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: Sentinella\r\n\r\n"))) {
            return open;
        }
        if (!answersPage(ip, open) && !cancelled) {
            greetTls(ip, open, true);
        }
        return open;
    }

    /** Chiede la pagina iniziale in chiaro; chi risponde «qui si parla HTTPS» si richiede così. */
    private boolean answersPage(String ip, Open open) {
        String reply = ask(ip, open.port, httpRequest(ip));
        boolean wantsTls = reply.startsWith("HTTP/1.1 400") || reply.startsWith("HTTP/1.0 400");
        if (wantsTls && greetTls(ip, open, true)) {
            return true;
        }
        return readReply(open, reply);
    }

    static String httpRequest(String ip) {
        return "GET / HTTP/1.1\r\nHost: " + ip + "\r\n"
            + "User-Agent: Sentinella\r\nAccept: */*\r\nConnection: close\r\n\r\n";
    }

    /** Vero se la risposta dice il protocollo. */
    static boolean readReply(Open open, String reply) {
        if (reply.startsWith("HTTP/")) {
            open.protocol = "HTTP";
            if (open.secure) {
                open.protocol = "HTTPS";
            }
            open.how = How.ANSWER;
            open.reply = reply;
            String server = header(reply, "server");
            String status = NetworkScanner.clean(firstLine(reply), 60);
            if (!server.isEmpty()) {
                open.version = NetworkScanner.clean(server, 80) + " · " + status;
            } else {
                open.version = status;
            }
            return true;
        }
        if (reply.startsWith("RTSP/")) {
            open.protocol = "RTSP";
            open.how = How.ANSWER;
            open.reply = reply;
            open.version = NetworkScanner.clean(header(reply, "server"), 80);
            return true;
        }
        return false;
    }

    /** Riconosce un messaggio di benvenuto. La versione detta da lui resta da verificare. */
    static void readBanner(Open open, String banner) {
        String line = banner;
        int end = line.indexOf('\n');
        if (end >= 0) {
            line = line.substring(0, end);
        }
        String lower = line.toLowerCase(Locale.ROOT);
        open.how = How.ANSWER;
        open.version = NetworkScanner.clean(line, 120);
        open.reply = NetworkScanner.clean(line, 200);
        if (line.startsWith("SSH-")) {
            open.protocol = "SSH";
        } else if (line.startsWith("RFB ")) {
            open.protocol = "VNC";
        } else if (line.startsWith("220")) {
            if (lower.contains("smtp")) {
                open.protocol = "SMTP";
            } else if (lower.contains("ftp")) {
                open.protocol = "FTP";
            } else {
                open.protocol = "FTP/SMTP";
            }
        } else if (line.startsWith("+OK")) {
            open.protocol = "POP3";
        } else if (line.startsWith("* OK")) {
            open.protocol = "IMAP";
        } else if (banner.length() > 0 && (banner.charAt(0) & 0xFF) == 0xFF) {
            open.protocol = "Telnet";
            open.version = NetworkScanner.clean(banner.replaceAll("[\\u00F0-\\u00FF]", " "), 120);
        } else if (isMysql(banner)) {
            open.protocol = "MySQL";
            open.version = NetworkScanner.clean(banner.substring(5, mysqlEnd(banner)), 60);
        } else if (lower.contains("login:") || lower.contains("password:")) {
            open.protocol = "Telnet";
        } else if (open.protocol.isEmpty()) {
            open.protocol = "?";
        }
    }

    /** Il saluto di MySQL: lunghezza, numero 0, protocollo 10, versione chiusa da uno zero. */
    private static boolean isMysql(String banner) {
        return banner.length() > 6 && banner.charAt(3) == 0 && banner.charAt(4) == 10
            && Character.isDigit(banner.charAt(5));
    }

    private static int mysqlEnd(String banner) {
        int end = banner.indexOf('\0', 5);
        if (end < 0) {
            end = banner.length();
        }
        return end;
    }

    /** Aspetta il benvenuto senza scrivere nulla. */
    private String listen(String ip, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), 1500);
            return read(socket, null, 1200, 4096);
        } catch (IOException error) {
            return "";
        } catch (RuntimeException error) {
            return "";
        }
    }

    private String ask(String ip, int port, String request) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), 1500);
            return read(socket, request, 2000, MAX_REPLY);
        } catch (IOException error) {
            return "";
        } catch (RuntimeException error) {
            return "";
        }
    }

    /** Legge con limiti di tempo e di misura: chi risponde all'infinito si ferma qui. */
    private static String read(Socket socket, String request, int wait, int max)
            throws IOException {
        socket.setSoTimeout(wait);
        if (request != null) {
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
        }
        InputStream input = socket.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        long deadline = System.nanoTime() + 3000000000L;
        while (out.size() < max && System.nanoTime() < deadline) {
            int count;
            try {
                count = input.read(buffer, 0, Math.min(buffer.length, max - out.size()));
            } catch (SocketTimeoutException timeout) {
                break;
            }
            if (count < 0) {
                break;
            }
            out.write(buffer, 0, count);
            String partial = out.toString("ISO-8859-1");
            if (partial.startsWith("RTSP/") && partial.contains("\r\n\r\n")) {
                break;
            }
            if (request == null && partial.indexOf('\n') >= 0) {
                break;
            }
        }
        return out.toString("ISO-8859-1");
    }

    /**
     * Saluto TLS e, se riesce, la pagina iniziale. Il certificato non si verifica: quelli degli
     * apparecchi di casa sono quasi sempre fatti da sé, e qui lo si vuole solo leggere.
     * askPage falso: solo il saluto. Vero se la porta parla TLS.
     */
    private boolean greetTls(String ip, Open open, boolean askPage) {
        try (SSLSocket socket = (SSLSocket) trustAll().getSocketFactory().createSocket()) {
            socket.connect(new InetSocketAddress(ip, open.port), 1500);
            socket.setSoTimeout(3000);
            // Gli apparecchi vecchi conoscono solo versioni che il telefono tiene spente
            List<String> versions = new ArrayList<String>();
            for (String version : socket.getSupportedProtocols()) {
                if (version.startsWith("TLS")) {
                    versions.add(version);
                }
            }
            socket.setEnabledProtocols(versions.toArray(new String[0]));
            socket.startHandshake();
            SSLSession session = socket.getSession();
            open.tls = session.getProtocol() + " · " + session.getCipherSuite();
            open.how = How.ANSWER;
            if (askPage) {
                open.protocol = "TLS";
            }
            Certificate[] chain = session.getPeerCertificates();
            if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                open.certificate.addAll(describe((X509Certificate) chain[0]));
            }
            open.secure = true;
            if (askPage) {
                readReply(open, read(socket, httpRequest(ip), 2000, MAX_REPLY));
            }
            return true;
        } catch (Exception ignored) {
            // Non parla TLS, o ha chiuso dopo il saluto: in quel caso il certificato resta
            return open.how == How.ANSWER;
        }
    }

    static SSLContext trustAll() throws Exception {
        TrustManager[] acceptAll = {
            new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String type) {
                    // Nessuna verifica: si legge soltanto
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String type) {
                    // Nessuna verifica: si legge soltanto
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, acceptAll, new SecureRandom());
        return context;
    }

    /** Le voci di un certificato: chi è, chi lo firma, validità, chiave, nomi. */
    static List<String[]> describe(X509Certificate certificate) {
        List<String[]> rows = new ArrayList<String[]>();
        String subject = certificate.getSubjectX500Principal().getName();
        String issuer = certificate.getIssuerX500Principal().getName();
        rows.add(new String[] {"subject", NetworkScanner.clean(subject, 160)});
        if (issuer.equals(subject)) {
            rows.add(new String[] {"issuer", "self-signed"});
        } else {
            rows.add(new String[] {"issuer", NetworkScanner.clean(issuer, 160)});
        }
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        day.setTimeZone(TimeZone.getTimeZone("UTC"));
        rows.add(new String[] {"validity", day.format(certificate.getNotBefore()) + " → "
            + day.format(certificate.getNotAfter())});
        String key = certificate.getPublicKey().getAlgorithm();
        if (certificate.getPublicKey() instanceof RSAPublicKey) {
            key = key + " " + ((RSAPublicKey) certificate.getPublicKey()).getModulus().bitLength()
                + " bit";
        } else if (certificate.getPublicKey() instanceof ECPublicKey) {
            key = key + " " + ((ECPublicKey) certificate.getPublicKey()).getParams().getCurve()
                .getField().getFieldSize() + " bit";
        }
        rows.add(new String[] {"key", key + " · " + certificate.getSigAlgName()});
        try {
            Collection<List<?>> names = certificate.getSubjectAlternativeNames();
            if (names != null) {
                StringBuilder joined = new StringBuilder();
                int count = 0;
                for (List<?> name : names) {
                    if (name.size() > 1 && count < 8) {
                        if (joined.length() > 0) {
                            joined.append(", ");
                        }
                        joined.append(String.valueOf(name.get(1)));
                        count = count + 1;
                    }
                }
                rows.add(new String[] {"names", NetworkScanner.clean(joined.toString(), 200)});
            }
        } catch (CertificateParsingException ignored) {
            // Nomi alternativi scritti male: restano le altre voci
        }
        return rows;
    }

    private static String firstLine(String reply) {
        int end = reply.indexOf('\r');
        if (end < 0) {
            end = reply.indexOf('\n');
        }
        if (end < 0) {
            return reply;
        }
        return reply.substring(0, end);
    }

    static String header(String reply, String name) {
        int split = reply.indexOf("\r\n\r\n");
        String headers = reply;
        if (split >= 0) {
            headers = reply.substring(0, split);
        }
        for (String line : headers.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return "";
    }

    // ---------------------------------------------------------------- UDP

    /** I pochi servizi UDP che rispondono a una domanda semplice, chiesti solo a ip. */
    private List<Open> udpServices(String ip) {
        List<Open> found = new ArrayList<Open>();
        Map<Integer, byte[][]> questions = new LinkedHashMap<Integer, byte[][]>();
        questions.put(53, new byte[][] {plainDnsQuery()});
        questions.put(123, new byte[][] {ntpQuery()});
        questions.put(137, new byte[][] {NetworkScanner.buildNetbiosProbe()});
        questions.put(1900, new byte[][] {NetworkScanner.buildSsdpProbe()});
        questions.put(3702, new byte[][] {NetworkScanner.buildOnvifProbe()});
        questions.put(5683, new byte[][] {coapQuery()});
        questions.put(32108, new byte[][] {NetworkScanner.buildPpppProbe()});
        List<byte[]> mdns = new ArrayList<byte[]>();
        mdns.add(NetworkScanner.buildDnsQuery(NetworkScanner.reverseName(ip)));
        for (String service : NetworkScanner.MDNS_SERVICES) {
            mdns.add(NetworkScanner.buildMdnsQuery(service));
        }
        questions.put(5353, mdns.toArray(new byte[0][]));
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(200);
            InetAddress target = InetAddress.getByName(ip);
            for (Map.Entry<Integer, byte[][]> entry : questions.entrySet()) {
                for (byte[] question : entry.getValue()) {
                    send(socket, question, target, entry.getKey());
                }
            }
            Map<Integer, Open> byPort = new HashMap<Integer, Open>();
            Set<String> asked = new LinkedHashSet<String>(Arrays.asList(
                NetworkScanner.MDNS_SERVICES));
            long deadline = System.nanoTime() + 1500000000L;
            boolean secondRound = false;
            byte[] buffer = new byte[9000];
            while (!cancelled && System.nanoTime() < deadline) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException timeout) {
                    continue;
                }
                if (!packet.getAddress().equals(target)) {
                    continue;
                }
                int port = packet.getPort();
                byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());
                Open open = byPort.get(port);
                if (open == null) {
                    if (!questions.containsKey(port) || byPort.size() >= 16) {
                        continue;
                    }
                    open = new Open(port, true);
                    open.protocol = udpName(port);
                    open.how = How.ANSWER;
                    byPort.put(port, open);
                    found.add(open);
                }
                if (open.packets.size() < MAX_PACKETS) {
                    open.packets.add(data);
                }
                readUdp(open, data);
                // mDNS per intero: chiedo anche i servizi che ha elencato e che non conoscevo
                if (port == 5353 && !secondRound) {
                    for (String service : listedServices(data)) {
                        if (asked.size() < NetworkScanner.MDNS_SERVICES.length + 16
                                && asked.add(service)) {
                            send(socket, NetworkScanner.buildMdnsQuery(service), target, 5353);
                            deadline = Math.max(deadline, System.nanoTime() + 700000000L);
                        }
                    }
                    secondRound = asked.size() >= NetworkScanner.MDNS_SERVICES.length + 16;
                }
            }
        } catch (IOException ignored) {
            // Senza UDP restano le porte TCP
        } catch (RuntimeException ignored) {
            // Indirizzo non valido
        }
        return found;
    }

    /** Servizi elencati in risposta a _services._dns-sd._udp, solo nomi ben fatti. */
    static List<String> listedServices(byte[] data) {
        List<String> services = new ArrayList<String>();
        for (String name : NetworkScanner.parseDnsNames(data)) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".local")) {
                lower = lower.substring(0, lower.length() - 6);
            }
            if (lower.matches("_[a-z0-9-]{1,30}\\._(tcp|udp)")) {
                services.add(lower);
            }
        }
        return services;
    }

    private static void send(DatagramSocket socket, byte[] data, InetAddress target, int port) {
        try {
            socket.send(new DatagramPacket(data, data.length, target, port));
        } catch (IOException ignored) {
            // Porta non raggiungibile: proseguo
        }
    }

    /** Versione e dettagli dei servizi UDP che non legge già lo scanner. */
    static void readUdp(Open open, byte[] data) {
        if (open.port == 123 && data.length >= 48 && (data[0] & 7) == 4) {
            int stratum = data[1] & 0xFF;
            String reference = "";
            if (stratum == 1) {
                reference = " · " + NetworkScanner.clean(
                    new String(data, 12, 4, StandardCharsets.US_ASCII), 4);
            }
            open.version = "NTPv" + ((data[0] >> 3) & 7) + " · stratum " + stratum + reference;
        } else if (open.port == 5683 && data.length >= 4 && (data[0] & 0xC0) == 0x40) {
            int code = data[1] & 0xFF;
            open.version = "CoAP " + (code >> 5) + "." + String.format(Locale.ROOT, "%02d",
                code & 31);
            int payload = indexOf(data, (byte) 0xFF);
            if (payload > 0) {
                open.reply = NetworkScanner.clean(new String(data, payload + 1,
                    data.length - payload - 1, StandardCharsets.UTF_8), 400);
            }
        } else if (open.port == 53 && data.length >= 12) {
            open.version = "rcode " + (data[3] & 15);
        }
    }

    private static int indexOf(byte[] data, byte value) {
        for (int index = 4; index < data.length; index++) {
            if (data[index] == value) {
                return index;
            }
        }
        return -1;
    }

    /** Domanda DNS normale (classe IN) per "localhost": basta a sapere se c'è un server. */
    static byte[] plainDnsQuery() {
        return new byte[] {0x53, 0x54, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0,
            9, 'l', 'o', 'c', 'a', 'l', 'h', 'o', 's', 't', 0, 0, 1, 0, 1};
    }

    /** Domanda NTP di un client (versione 3, modo 3): chiede l'ora e basta. */
    static byte[] ntpQuery() {
        byte[] query = new byte[48];
        query[0] = 0x1B;
        return query;
    }

    /** CoAP GET /.well-known/core: l'elenco delle risorse, la scoperta prevista dallo standard. */
    static byte[] coapQuery() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] head = {0x40, 0x01, 0x53, 0x54, (byte) 0xBB};
        out.write(head, 0, head.length);
        byte[] first = ".well-known".getBytes(StandardCharsets.US_ASCII);
        out.write(first, 0, first.length);
        out.write(0x04);
        byte[] second = "core".getBytes(StandardCharsets.US_ASCII);
        out.write(second, 0, second.length);
        return out.toByteArray();
    }
}
