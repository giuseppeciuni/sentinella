package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Collaudi dei telecomandi per gli apparecchi di casa: lettori UPnP, climatizzatori, marche che si
 * comandano con una richiesta HTTP. Nessuno qui ha gli apparecchi veri: quelli finti stanno su
 * questo PC, e i messaggi attesi vengono dalla libreria o dal documento citati accanto.
 */
public class HomeTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    // ---------------------------------------------------------------- casa finta

    /**
     * La rete di casa. Le porte fisse di un apparecchio vero portano a quelle libere di uno finto
     * su 127.0.0.1, anche per le domande di gruppo: nulla esce da questo PC. Chi viene cercato a
     * un altro indirizzo resta scritto in strangers.
     */
    private static class House implements Link, Dialect.Memory {
        final InetAddress host;
        final Map<Integer, Integer> tcp = new ConcurrentHashMap<Integer, Integer>();
        final Map<Integer, Integer> udp = new ConcurrentHashMap<Integer, Integer>();
        final List<String> strangers = Collections.synchronizedList(new ArrayList<String>());
        final Map<String, String> notes = new HashMap<String, String>();

        House() throws IOException {
            host = InetAddress.getByName("127.0.0.1");
        }

        Dialect.Target target() {
            return new Dialect.Target(this, host, this);
        }

        @Override
        public InetAddress resolve(String name) throws IOException {
            return InetAddress.getByName(name);
        }

        @Override
        public Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException {
            Integer real = tcp.get(port);
            if (!address.equals(host)) {
                strangers.add(address.getHostAddress());
            }
            if (!address.equals(host) || real == null) {
                throw new ConnectException("Porta chiusa");
            }
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(host, real), timeoutMs);
            return socket;
        }

        @Override
        public DatagramSocket udp() throws IOException {
            return new DatagramSocket(new InetSocketAddress(host, 0)) {
                @Override
                public void send(DatagramPacket packet) throws IOException {
                    Integer real = udp.get(packet.getPort());
                    // Come nella rete vera, ciò che nessuno ascolta si perde
                    if (real != null) {
                        super.send(new DatagramPacket(packet.getData(), packet.getOffset(),
                            packet.getLength(), host, real));
                    }
                }
            };
        }

        @Override
        public HttpURLConnection http(URL url) throws IOException {
            throw new IOException("Un comando non passa mai da qui");
        }

        @Override
        public String get(String name) {
            return notes.get(name);
        }

        @Override
        public void put(String name, String value) {
            if (value == null) {
                notes.remove(name);
            } else {
                notes.put(name, value);
            }
        }
    }

    /** Un apparecchio che risponde per HTTP e ricorda ogni richiesta, intera. */
    private abstract static class Box extends Thread {
        final ServerSocket server;
        final List<String> requests = Collections.synchronizedList(new ArrayList<String>());

        Box() throws IOException {
            server = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
            setDaemon(true);
            start();
        }

        int port() {
            return server.getLocalPort();
        }

        /** Il testo di una pagina, null se non c'è. asked: "GET /percorso". */
        abstract String page(String asked, String request) throws IOException;

        /** Quello che parte davvero: di solito una risposta 200 con la pagina. */
        void answer(Socket socket, String request) throws IOException {
            String text = page(request.split(" HTTP/", 2)[0], request);
            String status = "200 OK";
            if (text == null) {
                status = "404 Not Found";
                text = "";
            }
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            socket.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Length: "
                + body.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().write(body);
        }

        @Override
        public void run() {
            while (true) {
                try (Socket socket = server.accept()) {
                    String request = read(socket.getInputStream());
                    requests.add(request);
                    answer(socket, request);
                } catch (IOException ignored) {
                    // Chi chiedeva se n'è andato
                }
            }
        }

        private static String read(InputStream input) throws IOException {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            int wanted = Integer.MAX_VALUE;
            while (data.size() < wanted) {
                int letter = input.read();
                if (letter < 0) {
                    break;
                }
                data.write(letter);
                String text = new String(data.toByteArray(), StandardCharsets.UTF_8);
                if (wanted == Integer.MAX_VALUE && text.endsWith("\r\n\r\n")) {
                    wanted = data.size() + length(text);
                }
            }
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        }

        private static int length(String head) {
            for (String line : head.split("\r\n")) {
                if (line.startsWith("Content-Length: ")) {
                    return Integer.parseInt(line.substring(16));
                }
            }
            return 0;
        }

        /** Le richieste arrivate con quell'inizio. */
        List<String> asked(String start) {
            List<String> found = new ArrayList<String>();
            synchronized (requests) {
                for (String request : requests) {
                    if (request.startsWith(start)) {
                        found.add(request);
                    }
                }
            }
            return found;
        }
    }

    /** Un apparecchio che risponde per UDP e ricorda ogni pacchetto. */
    private abstract static class Radio extends Thread {
        final DatagramSocket socket;
        final List<byte[]> heard = Collections.synchronizedList(new ArrayList<byte[]>());

        Radio() throws IOException {
            socket = new DatagramSocket(new InetSocketAddress("127.0.0.1", 0));
            setDaemon(true);
            start();
        }

        int port() {
            return socket.getLocalPort();
        }

        /** La risposta a un pacchetto, null se tace. */
        abstract byte[] reply(byte[] packet) throws Exception;

        @Override
        public void run() {
            byte[] buffer = new byte[4096];
            while (true) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    byte[] data = Arrays.copyOf(buffer, packet.getLength());
                    heard.add(data);
                    byte[] reply = reply(data);
                    if (reply != null) {
                        socket.send(new DatagramPacket(reply, reply.length,
                            packet.getSocketAddress()));
                    }
                } catch (Exception broken) {
                    System.out.println("Apparecchio finto: " + broken);
                }
            }
        }
    }

    /** Millisecondi passati da un momento di System.nanoTime. */
    private static long since(long start) {
        return (System.nanoTime() - start) / 1000000L;
    }

    // ---------------------------------------------------------------- UPnP

    private static final String UPNP = "urn:schemas-upnp-org:service:";

    /** Uno stereo che parla UPnP AV: descrizione, elenchi delle azioni, comandi. */
    private static class Stereo extends Box {
        private static final String ENVELOPE = "<s:Envelope"
            + " xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
            + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>";
        volatile String volumeControl = "/rc/ctl";
        /** Azioni ricevute: nome e argomenti. */
        final List<String> actions = Collections.synchronizedList(new ArrayList<String>());
        volatile int volume = 23;
        volatile String mute = "0";
        volatile String playing = "STOPPED";

        Stereo() throws IOException {
        }

        @Override
        String page(String asked, String request) {
            switch (asked) {
                case "GET /desc.xml":
                    return "<?xml version=\"1.0\"?><root xmlns=\"urn:schemas-upnp-org:device-1-0\">"
                        + "<device><modelName>Coro 5</modelName><deviceList><device>"
                        + "<modelName>Altro</modelName><serviceList>"
                        + service("AVTransport:2", "avt/ctl", "avt.xml")
                        + service("RenderingControl:3", volumeControl, "/rc.xml")
                        + "</serviceList></device></deviceList></device></root>";
                case "GET /rc.xml":
                    return "<scpd><actionList>" + action("GetMute") + action("SetMute")
                        + action("GetVolume") + action("SetVolume") + "</actionList>"
                        + "<serviceStateTable><stateVariable sendEvents=\"no\">\n <name>Volume"
                        + "</name><dataType>ui2</dataType><allowedValueRange><minimum>0</minimum>"
                        + "<maximum>100</maximum><step>1</step></allowedValueRange>"
                        + "</stateVariable></serviceStateTable></scpd>";
                case "GET /avt.xml":
                    return "<scpd><actionList>" + action("Play") + action("Stop") + action("Next")
                        + action("Previous") + action("GetTransportInfo")
                        + "</actionList></scpd>";
                case "POST /rc/ctl":
                    return command(request, UPNP + "RenderingControl:3");
                case "POST /avt/ctl":
                    return command(request, UPNP + "AVTransport:2");
                default:
                    return null;
            }
        }

        private static String service(String type, String control, String abilities) {
            return "<service><serviceType>" + UPNP + type + "</serviceType><SCPDURL>" + abilities
                + "</SCPDURL><controlURL>" + control + "</controlURL></service>";
        }

        private static String action(String name) {
            return "<action><name>" + name + "</name><argumentList><argument><name>InstanceID"
                + "</name><direction>in</direction></argument></argumentList></action>";
        }

        /** Vuole il tipo del servizio identico nell'intestazione e nel messaggio. */
        private String command(String request, String type) {
            String name = request.replaceAll("(?s).*\r\nSOAPAction: \"[^\"#]*#(\\w+)\"\r\n.*",
                "$1");
            String open = "<u:" + name + " xmlns:u=\"" + type + "\">";
            int from = request.indexOf(open);
            if (!request.contains("\r\nSOAPAction: \"" + type + "#" + name + "\"\r\n")
                    || !request.contains("\r\nContent-Type: text/xml; charset=\"utf-8\"\r\n")
                    || !request.contains(ENVELOPE + open)) {
                return "<errorCode>401</errorCode>";
            }
            String arguments = request.substring(from + open.length(),
                request.indexOf("</u:" + name + "></s:Body></s:Envelope>"));
            actions.add(name + " " + arguments);
            String answer = "";
            if (name.equals("GetVolume")) {
                answer = "<CurrentVolume>" + volume + "</CurrentVolume>";
            } else if (name.equals("SetVolume")) {
                volume = Integer.parseInt(arguments.replaceAll(".*<DesiredVolume>(\\d+)<.*", "$1"));
            } else if (name.equals("GetMute")) {
                answer = "<CurrentMute>" + mute + "</CurrentMute>";
            } else if (name.equals("SetMute")) {
                mute = arguments.replaceAll(".*<DesiredMute>(\\d)<.*", "$1");
            } else if (name.equals("GetTransportInfo")) {
                answer = "<CurrentTransportState>" + playing + "</CurrentTransportState>";
            } else if (name.equals("Play")) {
                playing = "PLAYING";
            } else {
                return ENVELOPE + "<s:Fault><detail><UPnPError><errorCode>701</errorCode>"
                    + "</UPnPError></detail></s:Fault></s:Body></s:Envelope>";
            }
            return ENVELOPE + "<u:" + name + "Response xmlns:u=\"" + type + "\">" + answer
                + "</u:" + name + "Response></s:Body></s:Envelope>";
        }

        /** I comandi arrivati con quel nome; le domande non contano. */
        List<String> orders() {
            List<String> found = new ArrayList<String>();
            synchronized (actions) {
                for (String action : actions) {
                    if (!action.startsWith("Get")) {
                        found.add(action);
                    }
                }
            }
            return found;
        }
    }

    /** Chi risponde alla ricerca, dicendo di stare a quell'indirizzo. */
    private static class Announcer extends Radio {
        final String location;

        Announcer(String location) throws IOException {
            this.location = location;
        }

        @Override
        byte[] reply(byte[] packet) {
            return ("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nEXT:\r\nLocation:" + location
                + "\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        }
    }

    private static Announcer announce(House house, String location) throws IOException {
        Announcer announcer = new Announcer(location);
        house.udp.put(1900, announcer.port());
        return announcer;
    }

    private static void testRenderer() throws Exception {
        House house = new House();
        Stereo stereo = new Stereo();
        house.tcp.put(stereo.port(), stereo.port());
        String desc = "http://127.0.0.1:" + stereo.port() + "/desc.xml";
        Announcer announcer = announce(house, desc);
        Dialect dialect = Renderer.find(house.target());
        check("UPnP: trovato, e la ricerca è quella dello standard", dialect != null
            && new String(announcer.heard.get(0), StandardCharsets.UTF_8).equals(
                "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
                + "MX: 1\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n")
            && dialect.name(Lang.IT).equals("Lettore di rete (Coro 5)"));
        check("UPnP: cercare non comanda nulla", stereo.actions.isEmpty());
        check("UPnP: dopo il collegamento, solo i tasti dichiarati",
            dialect.open(null) == Dialect.Reply.DONE && dialect.keys().equals(Arrays.asList(
                RemoteKey.VOLUME_UP, RemoteKey.VOLUME_DOWN, RemoteKey.MUTE, RemoteKey.PLAY,
                RemoteKey.STOP, RemoteKey.PREVIOUS, RemoteKey.NEXT))
            && dialect.state(Lang.IT).equals("Volume 23, fermo"));
        // Argomenti e loro ordine: RenderingControl 2.4.28 e 2.4.30, AVTransport 2.4.9
        check("UPnP: un tocco, un comando", dialect.press(RemoteKey.VOLUME_UP)
            == Dialect.Reply.DONE && dialect.press(RemoteKey.MUTE) == Dialect.Reply.DONE
            && dialect.press(RemoteKey.PLAY) == Dialect.Reply.DONE
            && stereo.orders().equals(Arrays.asList(
                "SetVolume <InstanceID>0</InstanceID><Channel>Master</Channel>"
                    + "<DesiredVolume>26</DesiredVolume>",
                "SetMute <InstanceID>0</InstanceID><Channel>Master</Channel>"
                    + "<DesiredMute>1</DesiredMute>",
                "Play <InstanceID>0</InstanceID><Speed>1</Speed>"))
            && dialect.state(Lang.EN).equals("Volume 26, muted, playing"));
        stereo.volume = 99;
        check("UPnP: il volume non passa il limite, un no è un no, un tasto non suo non parte",
            dialect.press(RemoteKey.VOLUME_UP) == Dialect.Reply.DONE && stereo.volume == 100
            && dialect.press(RemoteKey.NEXT) == Dialect.Reply.REFUSED
            && dialect.press(RemoteKey.PAUSE) == Dialect.Reply.REFUSED
            && stereo.orders().size() == 5);
        // Il volume sta su un altro apparecchio: quel servizio non vale, l'altro sì
        stereo.volumeControl = "http://127.0.0.2:" + stereo.port() + "/rc/ctl";
        Dialect half = Renderer.find(house.target());
        check("UPnP: un servizio che porta altrove non si usa", half != null
            && !half.keys().contains(RemoteKey.VOLUME_UP)
            && half.keys().contains(RemoteKey.PLAY));
        announce(house, "http://127.0.0.2:" + stereo.port() + "/desc.xml");
        check("UPnP: una descrizione che sta altrove non si legge",
            Renderer.find(house.target()) == null && house.strangers.isEmpty());
    }

    // ---------------------------------------------------------------- chi risponde male

    /** Uno che manda un pezzetto ogni tanto e non finisce mai. */
    private static class Dripper extends Box {
        Dripper() throws IOException {
        }

        @Override
        String page(String asked, String request) {
            return null;
        }

        @Override
        void answer(Socket socket, String request) throws IOException {
            byte[] drop = "HTTP/1.1 200 OK\r\n\r\n<root>".getBytes(StandardCharsets.UTF_8);
            while (true) {
                socket.getOutputStream().write(drop);
                try {
                    Thread.sleep(20);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }
    }

    private static void testLine() throws Exception {
        final House house = new House();
        final Dripper dripper = new Dripper();
        house.tcp.put(dripper.port(), dripper.port());
        announce(house, "http://127.0.0.1:" + dripper.port() + "/desc.xml");
        long start = System.nanoTime();
        boolean nothing = Renderer.find(house.target()) == null;
        check("Chi risponde a gocce non tiene la ricerca più di tre secondi",
            nothing && since(start) < 3300);
        final Line line = new Line(house.target());
        final List<Long> ended = Collections.synchronizedList(new ArrayList<Long>());
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                line.within(10000);
                try {
                    line.get(dripper.port(), "/");
                } catch (IOException expected) {
                    ended.add(System.nanoTime());
                }
            }
        });
        worker.start();
        Thread.sleep(300);
        long cut = System.nanoTime();
        line.cut();
        worker.join(2000);
        check("Chiudere da un altro thread finisce subito ciò che era in corso",
            ended.size() == 1 && ended.get(0) - cut < 500 * 1000000L);
    }

    public static void main(String[] args) throws Exception {
        testLine();
        testRenderer();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
