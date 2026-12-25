package com.ciunix.sentinella;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;

/**
 * Collaudi del telecomando fatto dalla persona: il codice scritto a mano diventa proprio quei byte,
 * i pulsanti salvati si ritrovano, le funzioni e le porte pericolose non si possono scegliere.
 */
public class RemoteTest {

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

    private static boolean reads(String typed, boolean text, int... wanted) {
        byte[] found = RemoteButton.read(typed, text);
        if (found == null || found.length != wanted.length) {
            return false;
        }
        for (int index = 0; index < wanted.length; index++) {
            if ((found[index] & 0xFF) != wanted[index]) {
                return false;
            }
        }
        return true;
    }

    private static void testCode() {
        check("Codice come nei manuali", reads("7E 00 04 f0", false, 0x7E, 0, 4, 0xF0)
            && reads("7e0004F0", false, 0x7E, 0, 4, 0xF0)
            && reads("0x7E, 0x00,0x04", false, 0x7E, 0, 4)
            && reads("\\x7e\\x00", false, 0x7E, 0) && reads(" 7E:00-04 ", false, 0x7E, 0, 4)
            && reads("0x1, 0xa", false, 1, 10));
        check("Un codice a metà non si indovina", RemoteButton.read("7E 000", false) == null
            && RemoteButton.read("7E 00 0", false) == null
            && RemoteButton.read("1 2 a", false) == null
            && RemoteButton.read("accendi", false) == null
            && RemoteButton.read("\\x7", true) == null && RemoteButton.read("\\q", true) == null);
        check("Due numeri attaccati restano due", reads("0x10x2", false, 1, 2)
            && reads("\\x1\\x2", false, 1, 2) && reads("0x7E0x00", false, 0x7E, 0)
            && RemoteButton.read("0x1000x2", false) == null
            && RemoteButton.read("0x10x", false) == null);
        check("Testo con ciò che non si scrive", reads("AT\\r\\n\\x01\\\\", true, 'A', 'T', 13,
            10, 1, '\\') && reads("è", true, 0xC3, 0xA8));
        char[] many = new char[402];
        Arrays.fill(many, '0');
        check("Un codice ha una misura massima",
            RemoteButton.read(new String(many, 0, 400), false).length == 200
            && RemoteButton.read(new String(many), false) == null);
    }

    private static void testMemory() {
        RemoteButton first = new RemoteButton();
        first.name = "Luce \"forte\"\\";
        first.target = "gatt/a/b/0";
        first.code = new byte[] {0, (byte) 0xFF, '\\', 'a'};
        first.text = true;
        RemoteButton empty = new RemoteButton();
        empty.name = "Accendi";
        empty.target = "http/80/GET//relay/0?turn=on";
        List<RemoteButton> found = RemoteButton.load(
            RemoteButton.save(Arrays.asList(first, empty)));
        check("I pulsanti si ritrovano uguali", found.size() == 2
            && found.get(0).name.equals(first.name) && found.get(0).target.equals(first.target)
            && Arrays.equals(found.get(0).code, first.code) && found.get(0).text
            && found.get(1).code.length == 0 && !found.get(1).text
            && Arrays.equals(RemoteButton.read(RemoteButton.write(first.code, true), true),
                first.code));
        check("Una memoria rovinata non fa danni", RemoteButton.load("").isEmpty()
            && RemoteButton.load("{\"buttons\":[{\"name\":\"a\",\"target\":\"b\",\"code\":\"zz\"}"
                + "]}").isEmpty());
    }

    /** Una sequenza manda gli altri pulsanti nell'ordine, e mai un'altra sequenza. */
    private static void testSequence() {
        RemoteButton on = new RemoteButton();
        on.name = "Accendi";
        on.target = "gatt/a/b/0";
        on.code = new byte[] {1};
        RemoteButton hdmi = new RemoteButton();
        hdmi.name = "HDMI 2";
        hdmi.target = "gatt/a/b/0";
        hdmi.code = new byte[] {2};
        check("Una sequenza vuole un nome e almeno due passi",
            RemoteButton.sequence("Cinema", Arrays.asList("Accendi")) == null
            && RemoteButton.sequence(" ", Arrays.asList("Accendi", "HDMI 2")) == null);
        RemoteButton cinema = RemoteButton.sequence("Cinema",
            Arrays.asList("Accendi", "HDMI 2", "Cinema", "Sparito"));
        List<RemoteButton> all = RemoteButton.load(RemoteButton.save(
            Arrays.asList(on, hdmi, cinema)));
        check("La sequenza si ritrova con i suoi passi", all.size() == 3
            && all.get(2).isSequence() && all.get(2).steps.size() == 4);
        List<RemoteButton> steps = RemoteButton.stepsOf(all.get(2), all);
        check("Parte ciò che c'è, in ordine, mai un'altra sequenza", steps.size() == 2
            && steps.get(0).name.equals("Accendi") && steps.get(1).name.equals("HDMI 2"));
        check("Passi solo con il target delle sequenze, e una sequenza senza passi non c'è",
            RemoteButton.load("{\"buttons\":[{\"name\":\"a\",\"target\":\"gatt/x\","
                + "\"code\":\"01\",\"steps\":[\"b\",\"c\"]}]}").get(0).steps.isEmpty()
            && RemoteButton.load("{\"buttons\":[{\"name\":\"a\",\"target\":\"seq\","
                + "\"code\":\"\"}]}").isEmpty());
    }

    /**
     * Il file esportato non porta altro che pulsanti; importarlo aggiunge in fondo, senza
     * cancellare, rinomina ciò che c'è già e lascia fuori una sequenza con un passo mancante.
     */
    private static void testImport() {
        RemoteButton on = new RemoteButton();
        on.name = "Accendi";
        on.target = "gatt/a/b/0";
        on.code = new byte[] {1};
        RemoteButton off = new RemoteButton();
        off.name = "Spegni";
        off.target = "gatt/a/b/0";
        off.code = new byte[] {0};
        RemoteButton night = RemoteButton.sequence("Notte", Arrays.asList("Accendi", "Spegni"));
        String file = RemoteButton.exported("Luce \"letto\"", Arrays.asList(on, off, night));
        check("Il file ha versione, nome e pulsanti", file.contains("\"v\":1")
            && Json.parse(file).get("device").text().equals("Luce \"letto\"")
            && RemoteButton.countIn(file) == 3);
        List<RemoteButton> here = new ArrayList<RemoteButton>();
        here.add(RemoteButton.load(RemoteButton.save(Arrays.asList(on))).get(0));
        int added = RemoteButton.merge(here, RemoteButton.load(file));
        check("Si aggiunge in fondo; un nome già usato prende (2), e la sequenza lo segue",
            added == 3 && here.size() == 4 && here.get(0).code[0] == 1
            && here.get(1).name.equals("Accendi (2)") && here.get(3).name.equals("Notte")
            && here.get(3).steps.toString().equals("[Accendi (2), Spegni]"));
        List<RemoteButton> full = new ArrayList<RemoteButton>();
        for (int index = 0; index < RemoteButton.MAX_BUTTONS - 1; index++) {
            RemoteButton one = new RemoteButton();
            one.name = "Pulsante con un nome lungo " + index;
            one.target = "gatt/a/b/0";
            full.add(one);
        }
        int more = RemoteButton.merge(full, RemoteButton.load(file));
        check("Mai oltre il massimo, e la sequenza a metà resta fuori", more == 1
            && full.size() == RemoteButton.MAX_BUTTONS && !full.get(full.size() - 1).isSequence());
    }

    private static BleRules.Function function(String service, String id, int properties) {
        return new BleRules.Function(BleRules.id(service), BleRules.id(id), 0, properties);
    }

    private static void testRules() {
        BleRules.Function lamp = function("ffd5", "ffd9", BleRules.WRITE_SILENT);
        BleRules.Function sensor = function("ffd0", "ffd4", BleRules.NOTIFY | BleRules.READ);
        BleRules.Function update = function("fe59", "8ec90001-f315-4f60-9fb8-838830daea50",
            BleRules.WRITE);
        BleRules.Function keys = function("1812", "2a4d", BleRules.WRITE | BleRules.READ);
        BleRules.Function name = function("1800", "2a00", BleRules.WRITE);
        BleRules.Function alert = function("1802", "2a06", BleRules.WRITE_SILENT);
        BleRules.Function away = function("1803", "2a06", BleRules.WRITE);
        BleRules.Function clock = function("1805", "2a2b", BleRules.WRITE);
        List<BleRules.Function> all = Arrays.asList(lamp, sensor, update, keys, name, alert, away,
            clock);
        check("Si comanda solo ciò che accetta comandi e non è riservato",
            BleRules.usable(all).equals(Arrays.asList(lamp, alert, away, clock)));
        List<String> ready = new ArrayList<String>();
        for (BleRules.Ready command : BleRules.ready(all, Lang.IT)) {
            ready.add(command.function.service.toString().substring(4, 8) + command.name);
        }
        check("Comandi pronti: avviso e orologio, non il servizio della distanza",
            ready.toString().equals("[1802Fallo suonare o vibrare, 1802Avviso leggero, "
                + "1802Ferma l'avviso, 1805Metti l'ora del telefono]"));
        List<UUID> pump = Arrays.asList(BleRules.id("1800"), BleRules.id("fe81"));
        List<UUID> tile = Arrays.asList(BleRules.id("feed"));
        check("Apparecchi medici e tracker non si comandano",
            BleRules.refusal(pump, Lang.IT).contains("medico")
            && BleRules.refusal(tile, Lang.IT).contains("tracker")
            && BleRules.refusal(Arrays.asList(lamp.service), Lang.IT) == null);
        check("Nemmeno chi dice di essere un telefono, un router, una telecamera",
            BleRules.refusal(0x0904, Lang.IT).contains("medico")
            && BleRules.refusal(0x020C, Lang.IT) != null
            && BleRules.refusal(0x0300, Lang.IT) != null
            && BleRules.refusal(0x0430, Lang.IT) != null
            && BleRules.refusal(0x0620, Lang.IT) != null
            && BleRules.refusal(0x0414, Lang.IT) == null
            && BleRules.refusal(0x0680, Lang.IT) == null && BleRules.refusal(0, Lang.IT) == null);
        Calendar sunday = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        sunday.set(2026, Calendar.DECEMBER, 20, 23, 5, 9);
        check("Ora nel formato dello standard", Arrays.equals(BleRules.clock(sunday),
            new byte[] {(byte) 0xEA, 7, 12, 20, 23, 5, 9, 7, 0, 1}));
    }

    /** Misure, «Quando lo lascio lontano», nome e stato: ciò che la pagina legge da sola. */
    private static void testDevice() {
        BleRules.Function battery = function("180f", "2a19", BleRules.READ | BleRules.NOTIFY);
        BleRules.Function heat = function("181a", "2a6e", BleRules.READ);
        BleRules.Function wet = function("181a", "2a6f", BleRules.NOTIFY);
        BleRules.Function air = function("181a", "2a6d", BleRules.READ);
        BleRules.Function stray = function("ffd0", "2a19", BleRules.READ);
        BleRules.Function lamp = function("ffd5", "ffd9", BleRules.WRITE | BleRules.READ);
        BleRules.Function away = function("1803", "2a06", BleRules.WRITE | BleRules.READ);
        BleRules.Function name = function("1800", "2a00", BleRules.WRITE | BleRules.READ);
        List<BleRules.Function> all = Arrays.asList(battery, heat, wet, air, stray, lamp, away,
            name);
        check("Misure dello standard, solo nel loro servizio",
            BleRules.senses(all).equals(Arrays.asList(battery, heat, wet, air)));
        check("Misure scritte per chi legge",
            "Batteria 87 %".equals(BleRules.describe(BleRules.Sense.BATTERY, new byte[] {87},
                Lang.IT))
            && "Temperatura -5,3 °C".equals(BleRules.describe(BleRules.Sense.TEMPERATURE,
                new byte[] {(byte) 0xEE, (byte) 0xFD}, Lang.IT))
            && "Humidity 45.5 %".equals(BleRules.describe(BleRules.Sense.HUMIDITY,
                new byte[] {(byte) 0xC6, 0x11}, Lang.EN))
            && "Pressione 1013 hPa".equals(BleRules.describe(BleRules.Sense.PRESSURE,
                new byte[] {(byte) 0xC4, (byte) 0x74, (byte) 0x0F, 0}, Lang.IT)));
        check("Un valore fuori dallo standard non si mostra",
            BleRules.describe(BleRules.Sense.BATTERY, new byte[] {(byte) 101}, Lang.IT) == null
            && BleRules.describe(BleRules.Sense.TEMPERATURE, new byte[] {0, (byte) 0x80},
                Lang.IT) == null
            && BleRules.describe(BleRules.Sense.HUMIDITY, new byte[] {(byte) 0xFF, (byte) 0xFF},
                Lang.IT) == null
            && BleRules.describe(BleRules.Sense.PRESSURE, new byte[] {1, 2}, Lang.IT) == null);
        check("«Quando lo lascio lontano» è il servizio 0x1803, con tre livelli",
            BleRules.far(all) == away && BleRules.levelOf(new byte[] {2}) == 2
            && BleRules.levelOf(new byte[] {3}) == -1 && BleRules.levelOf(new byte[0]) == -1);
        check("Il nome si cambia, ma resta fuori dai pulsanti",
            BleRules.nameOf(all) == name && !BleRules.usable(all).contains(name)
            && BleRules.writable(all).contains(name)
            && BleRules.nameOf(Arrays.asList(function("1800", "2a00", BleRules.READ))) == null);
        check("Il nome nuovo: una riga, al più 20 byte, senza tagliare una lettera",
            Arrays.equals(BleRules.nameCode("  Chiavi\n di casa "), bytes("Chiavi di casa"))
            && Arrays.equals(BleRules.nameCode("Portachiavi è più lungo"),
                bytes("Portachiavi è più"))
            && BleRules.nameCode(" \t ") == null);
        check("Si leggono le misure e lo stato di ciò che si comanda",
            BleRules.watched(all).equals(Arrays.asList(battery, heat, wet, air, lamp, away)));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static void testNetwork() throws Exception {
        Link link = new WebTest.PcLink();
        InetAddress here = InetAddress.getByName("127.0.0.1");
        WebTest.Device relay = new WebTest.Device("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok");
        NetCommand web = NetCommand.of("web/" + relay.port() + "/POST//relay/0?turn=on");
        NetCommand.Answer answer = web.send(link, here, bytes("{\"on\":true}"));
        check("Pulsante web: una richiesta sola, con il suo corpo", !answer.refused
            && answer.status == 200 && relay.requests.size() == 1
            && relay.requests.get(0).startsWith("POST /relay/0?turn=on HTTP/1.1\r\n")
            && relay.requests.get(0).contains("Content-Type: application/json\r\n")
            && relay.requests.get(0).endsWith("\r\n\r\n{\"on\":true}"));
        WebTest.Device amplifier = new WebTest.Device("PWON\r");
        NetCommand tcp = NetCommand.of("tcp/" + amplifier.port());
        check("Pulsante TCP: i byte, e la risposta", new String(
            tcp.send(link, here, bytes("PWON\r")).value, StandardCharsets.UTF_8).equals("PWON\r")
            && amplifier.requests.equals(Arrays.asList("PWON\r")));
        testOutcome(here);
        char[] many = new char[RemoteButton.MAX_TARGET];
        Arrays.fill(many, 'a');
        check("Un indirizzo che poi non si rileggerebbe si rifiuta subito",
            NetCommand.of("web/80/GET//" + new String(many)).problem(Lang.IT) != null);
        check("Le porte che stampano o fanno entrare non si usano",
            NetCommand.of("tcp/9100").problem(Lang.IT) != null
            && NetCommand.of("tcp/22").problem(Lang.IT) != null
            && NetCommand.of("tcp/23").problem(Lang.IT) == null
            && NetCommand.of("web/80/GET//a b").problem(Lang.IT) != null
            && NetCommand.of("web/80/DELETE//a").problem(Lang.IT) != null
            && NetCommand.of("gatt/a/b/0") == null);
        byte[] wake = NetCommand.wakePacket("AA:bb:0C:00:01:ff");
        check("Segnale per accendere dalla rete", wake.length == 102 && wake[5] == -1
            && wake[6] == (byte) 0xAA && wake[101] == -1 && wake[96] == (byte) 0xAA
            && NetCommand.wakePacket("AA:BB") == null);
    }

    /** Non partito, partito, o non si sa: chi apre un cancello deve saperlo prima di ritoccare. */
    private static void testOutcome(InetAddress here) throws Exception {
        Link link = new WebTest.PcLink();
        boolean all = true;
        for (String said : new String[] {"", "OK\r\n", "HTTP/1.1 200 OK\r\n"}) {
            WebTest.Device relay = new WebTest.Device(said);
            NetCommand.Answer answer = NetCommand.of("web/" + relay.port() + "/GET//apri")
                .send(link, here, new byte[0]);
            all = all && !answer.lost && !answer.refused && answer.status == 0
                && relay.requests.size() == 1;
        }
        check("Chi esegue e non risponde come una pagina ha ricevuto il comando", all);
        NetCommand.Answer cut = NetCommand.of("tcp/8899").send(new WebTest.PcLink() {
            @Override
            public Socket tcp(InetAddress address, int port, int timeoutMs) {
                return new Socket() {
                    @Override
                    public OutputStream getOutputStream() throws IOException {
                        throw new IOException("Caduto mentre partiva");
                    }
                };
            }
        }, here, bytes("APRI"));
        int closed;
        try (ServerSocket taken = new ServerSocket(0, 1, here)) {
            closed = taken.getLocalPort();
        }
        boolean refused = false;
        try {
            NetCommand.of("tcp/" + closed).send(link, here, bytes("APRI"));
        } catch (IOException expected) {
            refused = true;
        }
        check("Caduto mentre partiva non si sa; se nessuno apre, non è partito",
            cut.lost && refused);
    }

    public static void main(String[] args) throws Exception {
        testCode();
        testMemory();
        testSequence();
        testImport();
        testRules();
        testDevice();
        testNetwork();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
