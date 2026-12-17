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

        /** A che porta va la risposta: di solito quella di chi ha chiesto. */
        int back(DatagramPacket packet) {
            return packet.getPort();
        }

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
                            packet.getAddress(), back(packet)));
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

    // ---------------------------------------------------------------- climatizzatori Daikin

    /** Una scheda Daikin, con il firmware vecchio o con quello nuovo. */
    private static class DaikinUnit extends Box {
        private static final String UNIT = "/dsiot/edge/adr_0100.dgc_status";
        final boolean modern;
        volatile String state = "ret=OK,pow=1,mode=3,adv=,stemp=24.0,shum=0,dt1=25.0,dt2=M,"
            + "dt3=24.0,dt4=21.5,dt5=25.0,dt7=25.0,dh1=AUTO,dh2=50,dh3=0,dh4=0,dh5=0,dh7=AUTO,"
            + "dhh=50,b_mode=3,b_stemp=24.0,b_shum=0,alert=255,f_rate=A,f_dir=2,b_f_rate=A,"
            + "b_f_dir=2,dfr1=5,dfr2=5,dfr3=A,dfr4=B,dfr5=5,dfr6=3,dfr7=5,dfrh=5,dfd1=0,dfd2=0";
        volatile String verdict = "ret=OK,adv=";

        DaikinUnit(boolean modern) throws IOException {
            this.modern = modern;
        }

        @Override
        String page(String asked, String request) {
            if (modern && asked.equals("POST /dsiot/multireq") && request.contains("\"op\": 2")) {
                return "{\"responses\":[{\"fr\":\"" + UNIT + "\",\"pc\":{\"pn\":\"dgc_status\","
                    + "\"pch\":[{\"pch\":[]},{\"pn\":\"e_1002\",\"pch\":["
                    + node("e_A002", "p_01", "01") + ",{\"pn\":\"e_3001\",\"pch\":["
                    + "{\"pn\":\"p_01\",\"pv\":\"0200\"},{\"pn\":\"p_02\",\"pv\":\"32\"},"
                    + "{\"pn\":\"p_03\",\"pv\":\"2b\"},{\"pn\":\"p_09\",\"pv\":\"0A00\"},"
                    + "{\"pn\":\"p_0A\",\"pv\":\"0600\"}]}," + node("e_A00B", "p_01", "18")
                    + "]}]},\"rsc\":2000}]}";
            }
            if (modern && asked.equals("POST /dsiot/multireq")) {
                return "{\"responses\":[{\"fr\":\"" + UNIT + "\",\"rsc\":2004}]}";
            }
            if (!modern && asked.equals("GET /aircon/get_control_info")) {
                return state;
            }
            if (!modern && asked.equals("GET /aircon/get_sensor_info")) {
                return "ret=OK,htemp=27.0,hhum=-,otemp=21.0,err=0,cmpfreq=40";
            }
            if (!modern && asked.startsWith("GET /aircon/set_control_info?")) {
                return verdict;
            }
            return null;
        }

        private static String node(String group, String name, String value) {
            return "{\"pn\":\"" + group + "\",\"pch\":[{\"pn\":\"" + name + "\",\"pv\":\""
                + value + "\"}]}";
        }
    }

    /** Preme un tasto e rende ciò che l'apparecchio ha ricevuto con quell'inizio, unito. */
    private static String pressed(Dialect dialect, RemoteKey key, Box box, String start)
            throws IOException {
        box.requests.clear();
        Dialect.Reply reply = dialect.press(key);
        return reply + " " + String.join("+", box.asked(start));
    }

    private static void testDaikin() throws Exception {
        House house = new House();
        DaikinUnit unit = new DaikinUnit(false);
        house.tcp.put(80, unit.port());
        Dialect dialect = Daikin.find(house.target());
        check("Daikin: trovato senza chiedere la pagina che contiene la password dell'account",
            dialect != null && dialect.name(Lang.IT).equals("Climatizzatore Daikin")
            && unit.requests.size() == 1 && unit.asked("GET /aircon/get_").size() == 1);
        check("Daikin: stato", dialect.open(null) == Dialect.Reply.DONE
            && dialect.state(Lang.IT).equals("Acceso, freddo, 24°, in casa 27°")
            && dialect.state(Lang.EN).equals("On, cool, 24°, room 27°"));
        // Righe prodotte da pydaikin (DaikinBRP069.set) con lo stesso stato di partenza
        String[][] expected = {
            {"WARMER", "mode=3&pow=1&shum=0&stemp=25.0&f_rate=A&f_dir=2"},
            {"OFF", "mode=3&pow=0&shum=0&stemp=24.0&f_rate=A&f_dir=2"},
            {"ON", "mode=3&pow=1&shum=0&stemp=24.0&f_rate=A&f_dir=2"},
            {"HEAT", "mode=4&pow=1&shum=0&stemp=21.5&f_rate=B&f_dir=2"},
            {"DRY", "mode=2&pow=1&shum=50&stemp=M&f_rate=5&f_dir=2"},
            {"FAN", "mode=6&pow=1&shum=0&stemp=24.0&f_rate=3&f_dir=2"},
            {"AUTO", "mode=0&pow=1&shum=0&stemp=24.0&f_rate=A&f_dir=2"},
            {"FAN_UP", "mode=3&pow=1&shum=0&stemp=24.0&f_rate=6&f_dir=2"}};
        boolean same = true;
        for (String[] row : expected) {
            String sent = pressed(dialect, RemoteKey.valueOf(row[0]), unit,
                "GET /aircon/set_control_info?");
            same = same && sent.startsWith("DONE GET /aircon/set_control_info?" + row[1] + " HTTP/")
                && unit.asked("GET /aircon/set_").size() == 1;
        }
        check("Daikin: ogni tasto manda una volta sola la riga di pydaikin", same);
        check("Daikin: lo stato dopo un tasto",
            dialect.state(Lang.IT).equals("Acceso, freddo, 24°, in casa 27°, aria 4 di 5"));
        unit.state = unit.state.replace("stemp=24.0", "stemp=31.5");
        check("Daikin: oltre il limite, un grado in più non riporta indietro",
            pressed(dialect, RemoteKey.WARMER, unit, "GET /aircon/set_").contains("stemp=31.5&"));
        unit.verdict = "ret=PARAM NG,adv=";
        check("Daikin: un no resta un no, e lo stato resta quello letto",
            dialect.press(RemoteKey.COOLER) == Dialect.Reply.REFUSED
            && dialect.state(Lang.IT).startsWith("Acceso, freddo, 31,5°"));
        unit.state = "ret=OK,pow=1,mode=3,stemp=24.0&pow=0";
        String broken = "";
        unit.requests.clear();
        try {
            dialect.press(RemoteKey.OFF);
        } catch (IOException expectedError) {
            broken = "errore";
        }
        check("Daikin: con uno stato a metà non si manda nulla",
            broken.equals("errore") && unit.asked("GET /aircon/set_").isEmpty());
    }

    private static void testDaikinJson() throws Exception {
        House house = new House();
        DaikinUnit unit = new DaikinUnit(true);
        house.tcp.put(80, unit.port());
        Dialect dialect = Daikin.find(house.target());
        check("Daikin nuovo: trovato e letto", dialect != null
            && dialect.open(null) == Dialect.Reply.DONE
            && dialect.state(Lang.IT).equals("Acceso, freddo, 25°, in casa 24°"));
        // Messaggi prodotti da pydaikin (DaikinBRP084.set) con gli stessi dati
        String start = "{\"requests\": [{\"op\": 3, \"pc\": {\"pn\": \"dgc_status\", \"pch\": ["
            + "{\"pn\": \"e_1002\", \"pch\": [";
        String end = "]}]}, \"to\": \"/dsiot/edge/adr_0100.dgc_status\"}]}";
        String on = "{\"pn\": \"e_A002\", \"pch\": [{\"pn\": \"p_01\", \"pv\": \"01\"}]}";
        String[][] expected = {
            {"WARMER", "{\"pn\": \"e_3001\", \"pch\": [{\"pn\": \"p_02\", \"pv\": \"34\"}]}"},
            {"OFF", "{\"pn\": \"e_A002\", \"pch\": [{\"pn\": \"p_01\", \"pv\": \"00\"}]}"},
            {"ON", on},
            {"HEAT", on + ", {\"pn\": \"e_3001\", \"pch\": [{\"pn\": \"p_01\", \"pv\": "
                + "\"0100\"}]}"},
            {"FAN_UP", "{\"pn\": \"e_3001\", \"pch\": [{\"pn\": \"p_09\", \"pv\": \"0600\"}]}"}};
        boolean same = true;
        for (String[] row : expected) {
            unit.requests.clear();
            same = same && dialect.press(RemoteKey.valueOf(row[0])) == Dialect.Reply.DONE
                && unit.requests.size() == 2
                && unit.requests.get(1).startsWith("POST /dsiot/multireq HTTP/")
                && unit.requests.get(1).contains("\r\nContent-Type: application/json\r\n")
                && unit.requests.get(1).endsWith("\r\n\r\n" + start + row[1] + end);
        }
        check("Daikin nuovo: ogni tasto manda una volta sola il messaggio di pydaikin", same);
        dialect.press(RemoteKey.HEAT);
        check("Daikin nuovo: il modo scelto porta i suoi gradi e la sua aria",
            dialect.state(Lang.IT).equals("Acceso, caldo, 21,5°, in casa 24°, aria 4 di 5"));
    }

    // ---------------------------------------------------------------- climatizzatori Gree

    /**
     * I messaggi di greeclimate per un apparecchio e una chiave inventati: nome, contenuto
     * cifrato, e la firma che accompagna quelli in GCM.
     */
    private static final String[][] GREE_ECB = {
            {"bind",
                "UH1xnvFY7toQqZpWdQqnj8rkqghZ3vfjT25ylSJfsgUcpLmMFMPxzwiJBIQKuGzv", ""},
            {"status",
                "qpKeaR+gGoJGr3WMOHFIQbQXHzoU1BxM6R0IEGTBbdcUOYZKH4hw5WRVNylvSqDQd+dY4EpvKb+O0D"
                + "Zg3G0UiP7Z4tMZFwIrsTR2mpYI1RV/+JKIN9i3DxV4CrRJ7wIDi6ZYCUC18CH+R2heEgXFwbSlnHCA"
                + "of2JoEIL/XByy1o=", ""},
            {"WARMER",
                "7hBl3XdDqAHlpP2m93278mUTc/8gymXu/DsWpnsQ8hYHK4gEKVjJ65LztFFEAoNQ1t3idSE7Fp0gRQ"
                + "yGiB7IwujAUM06qytb6X3YNx7Uuu86q5xfMR/SAueB9tI1THis", ""},
            {"OFF",
                "7hBl3XdDqAHlpP2m93278mUTc/8gymXu/DsWpnsQ8hZ+0DTcXiI38osEiIrPqY04RwSAqjvf7zpAOo"
                + "e4ICO4QQ==", ""},
            {"HEAT",
                "7hBl3XdDqAHlpP2m93278mUTc/8gymXu/DsWpnsQ8hZ+0DTcXiI38osEiIrPqY04zSXCTpwjnz79fE"
                + "GG6SF1W/Q+BQcXHSl3wXIYXyXDvFg=", ""},
            {"FAN_UP",
                "7hBl3XdDqAHlpP2m93278mUTc/8gymXu/DsWpnsQ8hZu6A9qW09/jm+yd9cDYg/2Zdj0MX8rCYXNg6"
                + "WIoV2zwA==", ""}};
    private static final String[][] GREE_GCM = {
            {"bind",
                "JtoKliwv65K66JiVdmlXWs4iqtkCwEHyOVVlWO2Kkv6TJy9DzUMrI4y37ayUFw==",
                "6+oWx6KrNb71b2EMDZS4LA=="},
            {"status",
                "h9EugH9ejAV6ifmbBdNqF4SAY2PQY0/puCNpRS12UlbMF6290GcmCY4UR+ujRBUFtyI9e1Hza/4NXB"
                + "RgKzoqlKs040ZWf/HausRJx5+0vEP0WMi9wktSUQjN2HNP0QFeS69nmxNIfJU6h71b9zEJ9ppa3fjd"
                + "T6QR0M/jGfxs", "6uSSbz6hdqK8EHzKFGraNg=="},
            {"WARMER",
                "h9EugH9ejBVjjK/CVtMrVsXPOCDQP1vy7yY1Q30nU1XJA+Os0CR2X89BC8OjLVAqwRc/Ll//aYglXi"
                + "InZDgk5+wU0k5uM/+ntLAO2ujgvjTmT7D4nzUXAnec", "mT9qE40VIsVAMMfJ1SWI7A=="}};

    /** Un apparecchio con il modulo Gree: risponde solo a quei messaggi, byte per byte. */
    private static class GreeUnit extends Radio {
        private static final String ID = "f4911e7a46b1";
        private static final String KEY = "St8Vw1Yz4Bc7Ef0H";
        private final boolean gcm;
        private final String[][] known;
        /** Pow, Mod, SetTem, TemUn, TemRec, TemSen, WdSpd, Quiet, Tur. */
        volatile String state = "[1, 1, 24, 0, 0, 67, 0, 0, 0]";
        /** Lo stato dopo un comando a cui non risponde; null se risponde. */
        volatile String silent = null;
        final List<String> orders = Collections.synchronizedList(new ArrayList<String>());

        GreeUnit(boolean gcm, String[][] known) throws IOException {
            this.gcm = gcm;
            this.known = known;
        }

        @Override
        byte[] reply(byte[] packet) throws IOException {
            String text = new String(packet, StandardCharsets.UTF_8);
            if (text.equals("{\"t\": \"scan\"}")) {
                return sealed(new Gree.Key(false, "a3K8Bx%2r8Y7#xDh"),
                    "{\"t\":\"dev\",\"mac\":\"F4:91:1E:7A:46:B1\",\"name\":\"\"}");
            }
            for (String[] row : known) {
                if (text.equals(message(row))) {
                    return answer(row[0]);
                }
            }
            return null;
        }

        private static String message(String[] row) {
            String tag = "";
            if (!row[2].isEmpty()) {
                tag = ", \"tag\": \"" + row[2] + "\"";
            }
            String slot = "0";
            if (row[0].equals("bind")) {
                slot = "1";
            }
            return "{\"cid\": \"app\", \"i\": " + slot + ", \"t\": \"pack\", \"uid\": 0, "
                + "\"tcid\": \"" + ID + "\", \"pack\": \"" + row[1] + "\"" + tag + "}";
        }

        private byte[] answer(String name) throws IOException {
            if (name.equals("bind") && gcm) {
                return sealed(new Gree.Key(true, "{yxAHAY_Lm6pbC/<"),
                    "{\"t\":\"bindOk\",\"key\":\"" + KEY + "\",\"r\":200}");
            }
            if (name.equals("bind")) {
                return sealed(new Gree.Key(false, "a3K8Bx%2r8Y7#xDh"),
                    "{\"t\":\"bindok\",\"key\":\"" + KEY + "\",\"r\":200}");
            }
            if (name.equals("status")) {
                return sealed(new Gree.Key(gcm, KEY), "{\"t\":\"dat\",\"cols\":[\"Pow\",\"Mod\","
                    + "\"SetTem\",\"TemUn\",\"TemRec\",\"TemSen\",\"WdSpd\",\"Quiet\",\"Tur\"],"
                    + "\"dat\":" + state + ",\"r\":200}");
            }
            orders.add(name);
            if (silent != null) {
                state = silent;
                return null;
            }
            return sealed(new Gree.Key(gcm, KEY), "{\"t\":\"res\",\"r\":200}");
        }

        private static byte[] sealed(Gree.Key key, String pack) throws IOException {
            return ("{\"t\":\"pack\",\"i\":1,\"uid\":0,\"cid\":\"" + ID + "\",\"tcid\":\"app\","
                + key.seal(pack) + "}").getBytes(StandardCharsets.UTF_8);
        }
    }

    private static void testGree() throws Exception {
        House house = new House();
        GreeUnit unit = new GreeUnit(false, GREE_ECB);
        house.udp.put(Gree.PORT, unit.port());
        Dialect dialect = Gree.find(house.target());
        check("Gree: trovato, chiave e stato chiesti con i byte di greeclimate", dialect != null
            && dialect.open(null) == Dialect.Reply.DONE && unit.orders.isEmpty()
            && dialect.state(Lang.IT).equals("Acceso, freddo, 24°, in casa 27°"));
        boolean done = true;
        for (String key : new String[] {"WARMER", "OFF", "HEAT", "FAN_UP"}) {
            done = done && dialect.press(RemoteKey.valueOf(key)) == Dialect.Reply.DONE;
        }
        check("Gree: ogni tasto manda una volta sola i byte di greeclimate", done
            && unit.orders.equals(Arrays.asList("WARMER", "OFF", "HEAT", "FAN_UP"))
            && dialect.state(Lang.IT).equals("Acceso, freddo, 24°, in casa 27°, aria 4 di 5"));
        unit.silent = "[1, 1, 25, 0, 0, 67, 0, 0, 0]";
        check("Gree: se la conferma si perde guarda se ha obbedito, e non ripete il comando",
            dialect.press(RemoteKey.WARMER) == Dialect.Reply.DONE && unit.orders.size() == 5);
        unit.heard.clear();
        unit.state = "[0, 0, 0, 0, 0, 0, 0, 0, 0]";
        check("Gree: un forno con lo stesso modulo non è un climatizzatore, e la chiave che "
            + "ricorda non la richiede",
            Gree.find(house.target()) == null && unit.orders.size() == 5
            && !new String(unit.heard.get(1), StandardCharsets.UTF_8).contains("\"i\": 1"));
        House modern = new House();
        GreeUnit sealed = new GreeUnit(true, GREE_GCM);
        modern.udp.put(Gree.PORT, sealed.port());
        Dialect other = Gree.find(modern.target());
        check("Gree: firmware nuovo, gli stessi messaggi in GCM", other != null
            && other.press(RemoteKey.WARMER) == Dialect.Reply.DONE
            && sealed.orders.equals(Arrays.asList("WARMER"))
            && other.state(Lang.EN).equals("On, cool, 25°, room 27°"));
    }

    // ---------------------------------------------------------------- ECHONET Lite

    /** Un nodo ECHONET Lite con un oggetto solo. I messaggi si scrivono in esadecimale. */
    private static class Node extends Radio {
        private final String object;
        /** Vero se risponde alla porta 3610, come vuole lo standard, e non a chi ha chiesto. */
        private final boolean standard;
        final Map<String, String> values = new ConcurrentHashMap<String, String>();
        /** Le coppie proprietà e valore che non accetta. */
        final List<String> refused = Collections.synchronizedList(new ArrayList<String>());
        /** Comandi ricevuti, senza il numero del messaggio. */
        final List<String> orders = Collections.synchronizedList(new ArrayList<String>());

        Node(String object, boolean standard) throws IOException {
            this.object = object;
            this.standard = standard;
        }

        @Override
        int back(DatagramPacket packet) {
            if (standard) {
                return Echonet.PORT;
            }
            return packet.getPort();
        }

        @Override
        byte[] reply(byte[] packet) {
            String text = hex(packet);
            String ask = text.substring(8);
            if (ask.equals("05ff010ef0016201d600")) {
                return bytes("1081" + text.substring(4, 8) + "0ef00105ff017201d60401" + object);
            }
            String head = "1081" + text.substring(4, 8) + object + "05ff01";
            boolean good = true;
            StringBuilder list = new StringBuilder(ask.substring(14, 16));
            if (ask.startsWith("05ff01" + object + "62")) {
                for (int at = 16; at < ask.length(); at = at + 4) {
                    String value = values.get(ask.substring(at, at + 2));
                    good = good && value != null;
                    if (value == null) {
                        value = "";
                    }
                    list.append(ask, at, at + 2)
                        .append(String.format("%02x", value.length() / 2)).append(value);
                }
                return bytes(head + answer(good, "72", "52") + list);
            }
            if (!ask.startsWith("05ff01" + object + "61")) {
                return null;
            }
            orders.add(ask);
            for (int at = 16; at < ask.length(); at = at + 6) {
                String property = ask.substring(at, at + 2);
                String value = ask.substring(at + 4, at + 6);
                if (refused.contains(property + value)) {
                    good = false;
                    list.append(ask, at, at + 6);
                } else {
                    values.put(property, value);
                    list.append(property).append("00");
                }
            }
            return bytes(head + answer(good, "71", "51") + list);
        }

        private static String answer(boolean good, String yes, String no) {
            if (good) {
                return yes;
            }
            return no;
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte one : bytes) {
            text.append(String.format("%02x", one & 0xFF));
        }
        return text.toString();
    }

    private static byte[] bytes(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int at = 0; at < bytes.length; at++) {
            bytes[at] = (byte) Integer.parseInt(hex.substring(2 * at, 2 * at + 2), 16);
        }
        return bytes;
    }

    /** Falso se su questo PC un altro programma tiene per sé la porta di ECHONET Lite. */
    private static boolean isEchonetPortFree() {
        try (DatagramSocket socket = new DatagramSocket(null)) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(Echonet.PORT));
            return true;
        } catch (IOException busy) {
            System.out.println("SALTATO controllo della porta 3610: è occupata su questo PC");
            return false;
        }
    }

    private static void testEchonet() throws Exception {
        House house = new House();
        Node node = new Node("013001", isEchonetPortFree());
        house.udp.put(Echonet.PORT, node.port());
        node.values.put("80", "30");
        node.values.put("b0", "42");
        node.values.put("b3", "18");
        node.values.put("a0", "41");
        node.values.put("bb", "1b");
        node.values.put("9e", "0480b0b3a0");
        Dialect dialect = Echonet.find(house.target());
        check("ECHONET Lite: climatizzatore trovato fra gli oggetti del nodo, e letto",
            dialect != null && dialect.open(null) == Dialect.Reply.DONE
            && dialect.state(Lang.IT).equals("Acceso, freddo, 24°, in casa 27°")
            && dialect.keys().size() == 11 && node.orders.isEmpty());
        boolean done = true;
        for (String key : new String[] {"WARMER", "OFF", "HEAT", "FAN_UP"}) {
            done = done && dialect.press(RemoteKey.valueOf(key)) == Dialect.Reply.DONE;
        }
        // Pacchetti prodotti da pychonet (buildEchonetMsg), tolto il numero del messaggio
        check("ECHONET Lite: ogni tasto manda una volta sola il pacchetto di pychonet", done
            && node.orders.equals(Arrays.asList("05ff010130016101b30119",
                "05ff010130016101800131", "05ff010130016102800130b00143",
                "05ff010130016101a00135"))
            && dialect.state(Lang.IT).equals("Acceso, caldo, 25°, in casa 27°, aria 5 di 8"));
        node.refused.add("b044");
        node.refused.add("a036");
        check("ECHONET Lite: un no è un no, e un gradino d'aria che non ha si salta al tocco dopo",
            dialect.press(RemoteKey.DRY) == Dialect.Reply.REFUSED
            && dialect.state(Lang.EN).equals("On, heat, 25°, room 27°, air 5 of 8")
            && dialect.press(RemoteKey.FAN_UP) == Dialect.Reply.REFUSED
            && dialect.press(RemoteKey.FAN_UP) == Dialect.Reply.DONE
            && node.values.get("a0").equals("37") && node.orders.size() == 7);
        // La mappa d'esempio dello standard (Release R, allegato 1): 80, B0 e B3 ma non A0
        node.values.put("9e", "160b01010900000001010103030303030303");
        node.values.remove("bb");
        dialect.open(null);
        check("ECHONET Lite: solo i tasti che l'apparecchio dichiara di accettare",
            dialect.keys().contains(RemoteKey.HEAT) && dialect.keys().contains(RemoteKey.WARMER)
            && !dialect.keys().contains(RemoteKey.FAN_UP));
        House other = new House();
        Node lamp = new Node("029001", false);
        other.udp.put(Echonet.PORT, lamp.port());
        lamp.values.put("80", "31");
        Dialect light = Echonet.find(other.target());
        check("ECHONET Lite: una luce si accende", light != null
            && light.open(null) == Dialect.Reply.DONE && light.state(Lang.IT).equals("Spenta")
            && light.press(RemoteKey.ON) == Dialect.Reply.DONE
            && light.state(Lang.IT).equals("Accesa")
            && lamp.orders.equals(Arrays.asList("05ff010290016101800130")));
    }

    // ---------------------------------------------------------------- una richiesta per tasto

    /** Un apparecchio fatto di pagine da leggere: ogni altra cosa che riceve è un comando. */
    private static class Shelf extends Box {
        final Map<String, String> pages = new ConcurrentHashMap<String, String>();
        final List<String> orders = Collections.synchronizedList(new ArrayList<String>());
        /** Ciò che risponde a un comando, null se la risposta si perde. */
        volatile String verdict = "";

        /** pages: ogni domanda seguita dalla sua risposta. */
        Shelf(House house, int port, String... pages) throws IOException {
            for (int index = 0; index < pages.length; index = index + 2) {
                this.pages.put(pages[index], pages[index + 1]);
            }
            house.tcp.put(port, port());
        }

        @Override
        String page(String asked, String request) throws IOException {
            String page = pages.get(asked);
            if (page != null) {
                return page;
            }
            orders.add((asked + " " + request.split("\r\n\r\n", 2)[1]).trim());
            if (verdict == null) {
                throw new IOException("Risposta persa");
            }
            return verdict;
        }

        /** Per ogni riga, tasto e comando atteso: vero se arriva quello, una volta sola. */
        boolean obeys(Dialect dialect, String[][] rows) throws IOException {
            boolean same = true;
            for (String[] row : rows) {
                orders.clear();
                Dialect.Reply reply = dialect.press(RemoteKey.valueOf(row[0]));
                if (reply != Dialect.Reply.DONE || !String.join(" + ", orders).equals(row[1])) {
                    System.out.println("     " + row[0] + ": " + reply + " " + orders);
                    same = false;
                }
            }
            return same;
        }
    }

    /** Il comando atteso è quello di rokuecp, tranne POWERON, che è di openHAB. */
    private static void testRoku() throws Exception {
        House house = new House();
        Shelf tv = new Shelf(house, 8060, "GET /query/device-info", "<?xml version=\"1.0\" ?>\n"
            + "<device-info>\n <is-tv>true</is-tv>\n <friendly-model-name>Onn Roku TV"
            + "</friendly-model-name>\n <power-mode>PowerOn</power-mode>\n</device-info>");
        Dialect dialect = WebRemote.find(house.target());
        check("Roku: TV riconosciuta e letta", dialect != null && tv.orders.isEmpty()
            && dialect.open(null) == Dialect.Reply.DONE
            && dialect.name(Lang.IT).equals("Roku (Onn Roku TV)")
            && dialect.state(Lang.IT).equals("Acceso") && dialect.keys().size() == 18);
        check("Roku: un tasto, un comando", tv.obeys(dialect, new String[][] {
            {"OK", "POST /keypress/Select"}, {"MENU", "POST /keypress/Info"},
            {"PLAY_PAUSE", "POST /keypress/Play"}, {"REWIND", "POST /keypress/Rev"},
            {"MUTE", "POST /keypress/VolumeMute"}, {"OFF", "POST /keypress/PowerOff"}})
            && dialect.state(Lang.EN).equals("Off")
            && tv.obeys(dialect, new String[][] {{"ON", "POST /keypress/POWERON"}}));
        tv.pages.put("GET /query/device-info", "<device-info><is-tv>false</is-tv></device-info>");
        Dialect box = WebRemote.find(house.target());
        check("Roku: un lettore senza schermo non offre volume e spegnimento",
            box != null && !box.keys().contains(RemoteKey.VOLUME_UP)
            && !box.keys().contains(RemoteKey.OFF) && box.keys().contains(RemoteKey.HOME));
    }

    private static void testPhilips() throws Exception {
        House house = new House();
        // Risposte di haphilipsjs per una TV con la versione 6 e senza codice
        Shelf tv = new Shelf(house, 1925,
            "GET /6/system", "{\"menulanguage\": \"Dutch\", \"name\": \"50PUS6804/12\",}",
            "GET /6/audio/volume",
            "{\"muted\": false, \"current\": 18, \"min\": 0, \"max\": 60}");
        Dialect dialect = WebRemote.find(house.target());
        tv.orders.clear();
        check("Philips: ogni tasto è il messaggio di haphilipsjs", dialect != null
            && dialect.open(null) == Dialect.Reply.DONE
            && dialect.state(Lang.IT).equals("Volume 18")
            && tv.obeys(dialect, new String[][] {
                {"POWER", "POST /6/input/key {\"key\":\"Standby\"}"},
                {"OK", "POST /6/input/key {\"key\":\"Confirm\"}"},
                {"CHANNEL_UP", "POST /6/input/key {\"key\":\"ChannelStepUp\"}"},
                {"DIGIT_7", "POST /6/input/key {\"key\":\"Digit7\"}"},
                {"MUTE", "POST /6/input/key {\"key\":\"Mute\"}"}})
            && tv.requests.get(tv.requests.size() - 2).contains(
                "\r\nContent-Type: application/json\r\n"));
        tv.pages.remove("GET /6/audio/volume");
        check("Philips: se il volume non si legge, quella TV vuole un codice",
            WebRemote.find(house.target()) == null);
    }

    private static void testMusicCast() throws Exception {
        House house = new House();
        String base = "GET /YamahaExtendedControl/v1/";
        String status = "{\"response_code\":0,\"power\":\"on\",\"volume\":30,\"mute\":false,"
            + "\"max_volume\":161}";
        Shelf stereo = new Shelf(house, 80, base + "system/getDeviceInfo",
            "{\"response_code\":0,\"model_name\":\"RX-V679\"}", base + "main/getStatus", status);
        stereo.verdict = "{\"response_code\":0}";
        Dialect dialect = WebRemote.find(house.target());
        // Le stesse richieste che prepara aiomusiccast
        check("MusicCast: volume e audio partono da come sono adesso", dialect != null
            && dialect.name(Lang.IT).equals("Yamaha MusicCast (RX-V679)")
            && stereo.obeys(dialect, new String[][] {
                {"ON", base + "main/setPower?power=on"},
                {"VOLUME_UP", base + "main/setVolume?volume=33"},
                {"VOLUME_DOWN", base + "main/setVolume?volume=27"},
                {"MUTE", base + "main/setMute?enable=true"},
                {"NEXT", base + "netusb/setPlayback?playback=next"},
                {"OFF", base + "main/setPower?power=standby"}})
            && dialect.state(Lang.IT).equals("Spento"));
        stereo.pages.put(base + "main/getStatus", status.replace("30", "160")
            .replace("false", "true"));
        check("MusicCast: il volume si ferma al massimo, e l'audio torna", stereo.obeys(dialect,
            new String[][] {{"VOLUME_UP", base + "main/setVolume?volume=161"},
                {"MUTE", base + "main/setMute?enable=false"}})
            && dialect.state(Lang.EN).equals("On, volume 160"));
        stereo.verdict = "{\"response_code\":3}";
        check("MusicCast: il no è scritto nel testo, non nel numero della risposta",
            dialect.press(RemoteKey.PLAY) == Dialect.Reply.REFUSED);
    }

    private static void testSoundTouch() throws Exception {
        House house = new House();
        Shelf speaker = new Shelf(house, 8090, "GET /info",
            "<info deviceID=\"0011\"><name>Casa</name><type>SoundTouch 20</type></info>",
            "GET /volume", "<volume deviceID=\"0011\"><targetvolume>25</targetvolume>"
                + "<actualvolume>25</actualvolume><muteenabled>false</muteenabled></volume>",
            "GET /now_playing", "<nowPlaying deviceID=\"0011\" source=\"STANDBY\"/>");
        Dialect dialect = WebRemote.find(house.target());
        String down = "POST /key <key state=\"press\" sender=\"Gabbo\">";
        String up = "</key> + POST /key <key state=\"release\" sender=\"Gabbo\">";
        // Gli stessi messaggi di libsoundtouch
        check("SoundTouch: un tasto va giù e su, il volume va per numero", dialect != null
            && dialect.open(null) == Dialect.Reply.DONE && dialect.state(Lang.IT).equals("Spento")
            && speaker.obeys(dialect, new String[][] {
                {"POWER", down + "POWER" + up + "POWER</key>"},
                {"NEXT", down + "NEXT_TRACK" + up + "NEXT_TRACK</key>"},
                {"VOLUME_UP", "POST /volume <volume>27</volume>"}}));
        speaker.verdict = null;
        speaker.orders.clear();
        boolean lost = false;
        try {
            dialect.press(RemoteKey.PLAY);
        } catch (IOException expected) {
            lost = true;
        }
        check("SoundTouch: se la risposta si perde, il tasto torna su lo stesso", lost
            && String.join(" + ", speaker.orders).equals(down + "PLAY" + up + "PLAY</key>"));
    }

    private static void testDenon() throws Exception {
        House house = new House();
        String base = "GET /goform/";
        // Dalle risposte vere di un AVR-3311CI conservate da denonavr
        Shelf old = new Shelf(house, 80, base + "Deviceinfo.xml",
            "<html><body><p>Form Deviceinfo.xml is not defined</p></body></html>",
            base + "formMainZone_MainZoneXmlStatus.xml", "<item><Power><value>ON</value></Power>"
                + "<MasterVolume><value>-46.5</value></MasterVolume>"
                + "<Mute><value>off</value></Mute></item>");
        Dialect dialect = WebRemote.find(house.target());
        check("Denon: un ricevitore vecchio, con le richieste di denonavr", dialect != null
            && dialect.name(Lang.IT).equals("Denon o Marantz") && old.obeys(dialect,
                new String[][] {
                    {"ON", base + "formiPhoneAppPower.xml?1+PowerOn"},
                    {"OFF", base + "formiPhoneAppPower.xml?1+PowerStandby"},
                    {"VOLUME_UP", base + "formiPhoneAppDirect.xml?MVUP"},
                    {"OK", base + "formiPhoneAppDirect.xml?MNENT"},
                    {"PLAY", base + "formiPhoneAppDirect.xml?NS9A"},
                    {"MUTE", base + "formiPhoneAppMute.xml?1+MuteOn"}})
            && dialect.state(Lang.IT).equals("Acceso, senza audio"));
        House modern = new House();
        Shelf marantz = new Shelf(modern, 8080, base + "Deviceinfo.xml", "<Device_Info>"
            + "<CommApiVers>0301</CommApiVers><BrandCode>1</BrandCode>"
            + "<ModelName>*NR1710</ModelName></Device_Info>", "POST /goform/AppCommand.xml",
            "<rx><cmd><zone1>ON</zone1><zone2>OFF</zone2></cmd>"
                + "<cmd><zone1>on</zone1><zone2>off</zone2></cmd></rx>");
        Dialect other = WebRemote.find(modern.target());
        check("Denon: dal 2016 sulla porta 8080, e lo stato si chiede in un altro modo",
            other != null && other.name(Lang.IT).equals("Marantz (NR1710)")
            && other.open(null) == Dialect.Reply.DONE
            && other.state(Lang.IT).equals("Acceso, senza audio")
            && marantz.asked("POST /goform/AppCommand.xml").get(0).endsWith(
                "<?xml version='1.0' encoding='utf-8'?>\n<tx><cmd id=\"1\">GetAllZonePowerStatus"
                + "</cmd><cmd id=\"1\">GetAllZoneMuteStatus</cmd></tx>"));
    }

    /** Domande, risposte e comandi vengono dai documenti di Shelly, Tasmota e WLED. */
    private static void testPlugs() throws Exception {
        String[][] table = {
            {"Interruttore Shelly", "/shelly",
                "{\"type\":\"SHSW-1\",\"mac\":\"5E\",\"auth\":false}",
                "/relay/0", "{\"ison\":false}", "GET /relay/0?turn=on"},
            {"Luce Shelly", "/shelly", "{\"type\":\"SHDM-2\",\"mac\":\"5E\",\"auth\":false}",
                "/light/0", "{\"ison\":false}", "GET /light/0?turn=on"},
            {"Interruttore Shelly", "/shelly", "{\"mac\":\"A8\",\"gen\":2,\"auth_en\":false}",
                "/rpc/Switch.GetStatus?id=0", "{\"id\":0,\"output\":false}",
                "GET /rpc/Switch.Set?id=0&on=true"},
            {"Interruttore Tasmota", "/", "", "/cm?cmnd=Power", "{\"POWER1\":\"OFF\"}",
                "GET /cm?cmnd=Power%20On"},
            {"Luce WLED", "/json/info", "{\"ver\":\"0.14.0\",\"brand\":\"WLED\"}",
                "/json/state", "{\"on\":false,\"bri\":127}", "POST /json/state {\"on\":true}"}};
        boolean same = true;
        for (String[] row : table) {
            House house = new House();
            Shelf plug = new Shelf(house, 80, "GET " + row[1], row[2], "GET " + row[3], row[4]);
            Dialect dialect = WebRemote.find(house.target());
            same = same && dialect != null && dialect.name(Lang.IT).equals(row[0])
                && dialect.open(null) == Dialect.Reply.DONE
                && dialect.state(Lang.IT).equals("Spento")
                && plug.obeys(dialect, new String[][] {{"ON", row[5]}})
                && dialect.state(Lang.IT).equals("Acceso");
        }
        check("Shelly, Tasmota, WLED: una richiesta per accendere, quella del documento", same);
        House house = new House();
        Shelf locked = new Shelf(house, 80, "GET /relay/0", "{\"ison\":true}",
            "GET /shelly", "{\"type\":\"SHSW-1\",\"mac\":\"5E\",\"auth\":true}");
        check("Uno Shelly con la password non si riconosce, e il relè non viene toccato",
            WebRemote.find(house.target()) == null && locked.asked("GET /relay").isEmpty());
    }

    /** Uno che a ogni domanda risponde di volere una password. */
    private static class Locked extends Box {
        Locked() throws IOException {
        }

        @Override
        String page(String asked, String request) {
            return null;
        }

        @Override
        void answer(Socket socket, String request) throws IOException {
            socket.getOutputStream().write(("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: "
                + "Basic realm=\"x\"\r\nContent-Length: 0\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        }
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
        house.tcp.put(80, dripper.port());
        start = System.nanoTime();
        nothing = WebRemote.find(house.target()) == null;
        check("Nemmeno quella delle marche, che bussa a più porte insieme",
            nothing && since(start) < 3300);
        Locked locked = new Locked();
        house.tcp.put(80, locked.port());
        check("Chi vuole una password si lascia stare dopo la prima domanda",
            WebRemote.find(house.target()) == null && locked.requests.size() == 1);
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
        testDaikin();
        testDaikinJson();
        testGree();
        testEchonet();
        testRoku();
        testPhilips();
        testMusicCast();
        testSoundTouch();
        testDenon();
        testPlugs();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
