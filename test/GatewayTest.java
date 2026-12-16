package com.ciunix.sentinella;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * Collaudo su PC delle domande al router, senza Android: router finti su 127.0.0.x, ognuno con un
 * difetto di quelli veri. Segnano ogni azione che ricevono: nessuna deve poter cambiare qualcosa.
 * Uso: java -cp OUT com.ciunix.sentinella.GatewayTest
 */
public class GatewayTest {

    private static final String CAMERA = "| TCP 8080>80 192.168.1.64 web cam ";
    private static final String CONSOLE = "| UDP 3074>3074 192.168.1.30 Xbox scade ";
    /** Codice che nessun router usa: fa rispondere una pagina HTML al posto di un errore. */
    private static final int HTML = 0;

    private static int failures = 0;
    private static int passed = 0;
    private static final List<Router> ROUTERS = new ArrayList<Router>();

    public static void main(String[] args) throws Exception {
        testList();
        testEndings();
        testForeignAddresses();
        testEndless();
        testExternalAddress();
        testSilence();
        testCancellation();
        testOnlyReading();
        for (Router router : ROUTERS) {
            router.close();
        }
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("Tutti i test superati");
        System.exit(0);
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    /** Risposta in una riga. */
    private static String ask(Router router) {
        Gateway.Report report = new Gateway(new PcLink(), router.ip, router.searchPort()).ask();
        StringBuilder text = new StringBuilder(report.outcome + " ");
        if (report.partial) {
            text.append("in parte ");
        }
        for (Gateway.Opening opening : report.openings) {
            text.append("| ").append(opening.protocol).append(' ').append(opening.outside)
                .append('>').append(opening.inside).append(' ').append(opening.address)
                .append(' ').append(opening.description).append(' ');
            if (!opening.enabled) {
                text.append("spenta ");
            }
            if (opening.limited) {
                text.append("limitata ");
            }
            if (opening.expiry > 0) {
                text.append("scade ");
            }
        }
        return text.toString();
    }

    // ---------------------------------------------------------------- casi

    private static void testList() throws Exception {
        Router router = new Router("127.0.0.41");
        router.camera();
        router.console();
        router.entry("198.51.100.7", 0, "TCP", 554, "192.168.1.77", 0, "DMZ\u0007", 0);
        check("Tre aperture, poi 713: elenco intero", "OPEN " + CAMERA + CONSOLE
            + "| TCP 0>0 192.168.1.77 DMZ spenta limitata ", ask(router));
    }

    private static void testEndings() throws Exception {
        Router other = new Router("127.0.0.42");
        other.camera();
        other.console();
        other.end = 402;
        check("Elenco finito con 402", "OPEN " + CAMERA + CONSOLE, ask(other));
        other.end = HTML;
        check("Elenco finito con una pagina HTML", "OPEN " + CAMERA + CONSOLE, ask(other));

        Router shy = new Router("127.0.0.43");
        shy.camera();
        shy.console();
        shy.hidden = 0;
        check("Il 606 nasconde una voce sola: la successiva si legge",
            "OPEN in parte " + CONSOLE, ask(shy));
        shy.entries.remove(1);
        check("Solo voci nascoste: elenco parziale, non vuoto", "PARTIAL in parte ", ask(shy));

        Router closed = new Router("127.0.0.44");
        check("Elenco vuoto", "EMPTY ", ask(closed));
        check("Senza aperture non si chiede l'indirizzo esterno", "[GetGenericPortMappingEntry, "
            + "GetFirewallStatus]", closed.actions);
        closed.end = 501;
        check("Un errore alla prima voce è un rifiuto, non un elenco vuoto", "REFUSED ",
            ask(closed));
    }

    /** Chi risponde può indicare pagine altrove: non vanno nemmeno toccate. */
    private static void testForeignAddresses() throws Exception {
        Router stranger = new Router("127.0.0.45");
        stranger.camera();
        Router router = new Router("127.0.0.46");
        router.camera();
        router.location = stranger.page("/desc.xml");
        check("Scheda su un altro apparecchio: ignorata", "SILENT ", ask(router));
        router.location = router.page("/desc.xml");
        router.control = stranger.page("/ctl");
        check("Servizio su un altro apparecchio: ignorato", "SILENT ", ask(router));
        router.control = "ctl";
        router.urlBase = stranger.page("/");
        check("URLBase altrove: vale l'indirizzo della scheda", "OPEN " + CAMERA, ask(router));
        // Anche se indica la pagina giusta: a dire dove sta il router dev'essere il router
        router.voice = new DatagramSocket(new InetSocketAddress(stranger.ip, 0));
        check("Risposta di chi non è il router: ignorata", "SILENT ", ask(router));
        check("All'estraneo non è arrivata nessuna richiesta", 0, stranger.requests);
    }

    private static void testEndless() throws Exception {
        Router deaf = new Router("127.0.0.47");
        deaf.camera();
        deaf.repeats = true;
        check("Router che ripete sempre la stessa voce: fermato", "OPEN in parte " + CAMERA,
            ask(deaf));
        Router endless = new Router("127.0.0.48");
        endless.endless = true;
        Gateway.Report report = new Gateway(new PcLink(), endless.ip, endless.searchPort()).ask();
        check("Elenco senza fine: fermato e dichiarato parziale", "true true",
            (report.openings.size() <= 128) + " " + report.partial);
    }

    private static void testExternalAddress() throws Exception {
        Router router = new Router("127.0.0.49");
        router.camera();
        String found = "";
        // L'ultimo è vuoto con la linea giù: non si può dire che il router sta dietro un'altra rete
        for (String address : new String[] {"93.184.216.34", "100.72.3.4", "", "giù"}) {
            router.external = address.replace("giù", "");
            router.up = !address.equals("giù");
            found = found + new Gateway(new PcLink(), router.ip, router.searchPort()).ask().reach
                + " ";
        }
        check("Indirizzo esterno: pubblico, dell'operatore, taciuto, linea giù",
            "PUBLIC BEHIND BEHIND UNKNOWN ", found);
        router.firewall = "0";
        check("Filtro IPv6 dichiarato spento", Gateway.Firewall.OFF,
            new Gateway(new PcLink(), router.ip, router.searchPort()).ask().firewall);
    }

    private static void testSilence() throws Exception {
        Router router = new Router("127.0.0.50");
        router.camera();
        router.silent = true;
        check("Router che non risponde", "SILENT ", ask(router));
    }

    private static void testCancellation() throws Exception {
        Router router = new Router("127.0.0.51");
        router.camera();
        router.console();
        router.stopper = new Gateway(new PcLink(), router.ip, router.searchPort());
        router.stopper.ask();
        check("Fermato alla prima voce: solo la scheda e quella, poi più nulla", 2,
            router.requests);
    }

    /** Vale per tutto ciò che i router finti hanno ricevuto in questo collaudo. */
    private static void testOnlyReading() {
        TreeSet<String> all = new TreeSet<String>();
        for (Router router : ROUTERS) {
            all.addAll(router.actions);
        }
        check("Solo azioni di lettura", "[GetExternalIPAddress, GetFirewallStatus, "
            + "GetGenericPortMappingEntry, GetStatusInfo]", all);
    }

    // ---------------------------------------------------------------- rete del PC

    /** La rete del PC, senza vincoli. */
    private static class PcLink implements Link {
        @Override
        public InetAddress resolve(String host) throws IOException {
            return InetAddress.getByName(host);
        }

        @Override
        public Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(address, port), timeoutMs);
            return socket;
        }

        @Override
        public DatagramSocket udp() throws IOException {
            // Legato a 127.0.0.1: la domanda di gruppo non deve uscire nella rete vera
            return new DatagramSocket(new InetSocketAddress("127.0.0.1", 0));
        }

        @Override
        public HttpURLConnection http(URL url) throws IOException {
            throw new IOException("Qui non serve");
        }
    }

    // ---------------------------------------------------------------- router finto

    private static class Router implements HttpHandler {
        private static final String TYPE = "urn:schemas-upnp-org:service:WANPPPConnection:2";
        private static final String FILTER =
            "urn:schemas-upnp-org:service:WANIPv6FirewallControl:1";
        final String ip;
        final List<String> entries = Collections.synchronizedList(new ArrayList<String>());
        /** Azioni ricevute, senza le ripetizioni di seguito. */
        final List<String> actions = Collections.synchronizedList(new ArrayList<String>());
        volatile int requests = 0;
        volatile String location;
        volatile String urlBase = "";
        volatile String control = "ctl";
        /** Da dove parte la risposta alla ricerca: di solito dal router stesso. */
        volatile DatagramSocket voice;
        /** Codice con cui dice che l'elenco è finito. */
        volatile int end = 713;
        /** Numero della voce che non lascia vedere. */
        volatile int hidden = -1;
        volatile boolean repeats = false;
        volatile boolean endless = false;
        volatile boolean silent = false;
        volatile String external = "93.184.216.34";
        volatile boolean up = true;
        volatile String firewall = "1";
        /** Domanda da fermare appena arriva la richiesta di una voce. */
        volatile Gateway stopper = null;
        private final HttpServer server;
        private final DatagramSocket radio;

        Router(String ip) throws IOException {
            this.ip = ip;
            server = HttpServer.create(new InetSocketAddress(ip, 0), 0);
            server.createContext("/", this);
            server.start();
            location = page("/desc.xml");
            radio = new DatagramSocket(new InetSocketAddress(ip, 0));
            voice = radio;
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    announce();
                }
            });
            thread.setDaemon(true);
            thread.start();
            ROUTERS.add(this);
        }

        String page(String path) {
            return "http://" + ip + ":" + server.getAddress().getPort() + path;
        }

        int searchPort() {
            return radio.getLocalPort();
        }

        void close() {
            server.stop(0);
            radio.close();
            voice.close();
        }

        void camera() {
            entry("", 8080, "TCP", 80, "192.168.1.64", 1, "web cam", 0);
        }

        void console() {
            entry("", 3074, "UDP", 3074, "192.168.1.30", 1, "Xbox", 3600);
        }

        void entry(String from, int outside, String protocol, int inside, String client,
                   int enabled, String description, int lease) {
            entries.add("<NewRemoteHost>" + from + "</NewRemoteHost><NewExternalPort>" + outside
                + "</NewExternalPort><NewProtocol>" + protocol + "</NewProtocol><NewInternalPort>"
                + inside + "</NewInternalPort><NewInternalClient>" + client
                + "</NewInternalClient><NewEnabled>" + enabled + "</NewEnabled>"
                + "<NewPortMappingDescription>" + description + "</NewPortMappingDescription>"
                + "<NewLeaseDuration>" + lease + "</NewLeaseDuration>");
        }

        /** Come i router più rigidi, scarta le domande senza MX. */
        private void announce() {
            byte[] buffer = new byte[2048];
            while (!radio.isClosed()) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    radio.receive(packet);
                    String text = new String(buffer, 0, packet.getLength(), StandardCharsets.UTF_8);
                    boolean mine = text.startsWith("M-SEARCH * HTTP/1.1\r\n")
                        && text.contains("\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n")
                        && text.contains("InternetGatewayDevice:1");
                    if (mine && !silent) {
                        byte[] reply = ("HTTP/1.1 200 OK\r\nEXT:\r\nLocation:" + location
                            + "\r\nST: urn:schemas-upnp-org:device:InternetGatewayDevice:2\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8);
                        voice.send(new DatagramPacket(reply, reply.length,
                            packet.getSocketAddress()));
                    }
                } catch (IOException closed) {
                    // Chiuso a fine collaudo
                }
            }
        }

        @Override
        public synchronized void handle(HttpExchange exchange) throws IOException {
            requests = requests + 1;
            String body = new String(exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8);
            String host = exchange.getRequestHeaders().getFirst("Host");
            if (!page("").equals("http://" + host)) {
                send(exchange, 404, "<html>DNS rebinding attack suspected</html>", false);
            } else if (exchange.getRequestURI().getPath().equals("/desc.xml")) {
                send(exchange, 200, description(), true);
            } else {
                String header = exchange.getRequestHeaders().getFirst("SOAPAction");
                answer(exchange, header, body);
            }
        }

        private String description() {
            return "<?xml version=\"1.0\"?><root><URLBase>" + urlBase + "</URLBase><device>"
                + "<serviceList><service><serviceType>urn:schemas-upnp-org:service:"
                + "Layer3Forwarding:1</serviceType><controlURL>/l3</controlURL></service>"
                + "</serviceList><deviceList><device><deviceList><device><serviceList><service>"
                + "<serviceType>" + TYPE + "</serviceType><controlURL>" + control
                + "</controlURL></service><service><serviceType>" + FILTER + "</serviceType>"
                + "<controlURL>" + control + "</controlURL></service></serviceList></device>"
                + "</deviceList></device></deviceList></device></root>";
        }

        /** Il tipo del servizio deve tornare identico, nell'intestazione e nel messaggio. */
        private void answer(HttpExchange exchange, String header, String body)
                throws IOException {
            String action = header.substring(header.indexOf('#') + 1, header.length() - 1);
            if (actions.isEmpty() || !actions.get(actions.size() - 1).equals(action)) {
                actions.add(action);
            }
            String type = TYPE;
            if (action.equals("GetFirewallStatus")) {
                type = FILTER;
            }
            if (!header.equals("\"" + type + "#" + action + "\"")
                    || !body.contains("<u:" + action + " xmlns:u=\"" + type + "\">")) {
                error(exchange, 401);
            } else if (action.equals("GetGenericPortMappingEntry")) {
                if (stopper != null) {
                    stopper.cancel();
                }
                sendEntry(exchange, Integer.parseInt(body.replaceAll("(?s).*Index>(\\d+)<.*",
                    "$1")));
            } else if (action.equals("GetExternalIPAddress")) {
                good(exchange, action, "<NewExternalIPAddress>" + external
                    + "</NewExternalIPAddress>");
            } else if (action.equals("GetStatusInfo") && up) {
                good(exchange, action, "<NewConnectionStatus>Connected</NewConnectionStatus>");
            } else if (action.equals("GetStatusInfo")) {
                good(exchange, action, "<NewConnectionStatus>Disconnected</NewConnectionStatus>");
            } else {
                good(exchange, action, "<FirewallEnabled>" + firewall + "</FirewallEnabled>");
            }
        }

        private void sendEntry(HttpExchange exchange, int index) throws IOException {
            String action = "GetGenericPortMappingEntry";
            if (repeats) {
                good(exchange, action, entries.get(0));
            } else if (endless) {
                good(exchange, action, "<NewExternalPort>" + (index + 1) + "</NewExternalPort>"
                    + "<NewInternalPort>80</NewInternalPort><NewInternalClient>192.168.1.9"
                    + "</NewInternalClient><NewProtocol>TCP</NewProtocol>");
            } else if (index == hidden) {
                error(exchange, 606);
            } else if (index < entries.size()) {
                good(exchange, action, entries.get(index));
            } else if (end == HTML) {
                send(exchange, 200, "<html><body>Not Found</body></html>", false);
            } else {
                error(exchange, end);
            }
        }

        private static void good(HttpExchange exchange, String action, String text)
                throws IOException {
            send(exchange, 200, "<?xml version=\"1.0\"?>\r\n<SOAP-ENV:Envelope><SOAP-ENV:Body>"
                + "<m:" + action + "Response xmlns:m=\"x\">" + text + "</m:" + action
                + "Response></SOAP-ENV:Body></SOAP-ENV:Envelope>\r\n", true);
        }

        private static void error(HttpExchange exchange, int code) throws IOException {
            send(exchange, 500, "<s:Envelope><s:Body><s:Fault><faultstring>UPnPError"
                + "</faultstring><detail><UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">"
                + "<errorCode>" + code + "</errorCode></UPnPError></detail></s:Fault></s:Body>"
                + "</s:Envelope>", false);
        }

        /** chunked: senza dire prima la lunghezza, come fanno certi router. */
        private static void send(HttpExchange exchange, int code, String text, boolean chunked)
                throws IOException {
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            int length = body.length;
            if (chunked) {
                length = 0;
            }
            exchange.sendResponseHeaders(code, length);
            exchange.getResponseBody().write(body);
            exchange.close();
        }
    }
}
