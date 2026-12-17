package com.ciunix.sentinella;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Chi suona o mostra video secondo lo standard aperto UPnP AV, quello dietro il marchio DLNA:
 * stereo, altoparlanti di rete, soundbar, Sonos, quasi tutte le TV. Volume e audio passano dal
 * servizio RenderingControl, la riproduzione da AVTransport; si offrono solo i tasti che il
 * servizio dichiara.
 * Fonti, su upnp.org: RenderingControl:1 e AVTransport:1 Service Template, e UPnP Device
 * Architecture 1.1 (1.3.2 per la ricerca, 3.2 per i comandi).
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Renderer extends Dialect {

    private static final int SEARCH_PORT = 1900;
    private static final String SEARCH_GROUP = "239.255.255.250";
    /** Chi è alla versione 2 o 3 deve rispondere anche a chi cerca la 1. */
    private static final String SEARCH_TARGET = "urn:schemas-upnp-org:device:MediaRenderer:1";
    private static final Pattern SERVICE_TYPE = Pattern.compile(
        "urn:schemas-upnp-org:service:(RenderingControl|AVTransport):[1-9]");

    private static final int FIND_MS = 3000;
    /** Si chiede due volte, perché UDP può perdere pacchetti; si risponde entro un secondo. */
    private static final int[] LISTEN_MS = {400, 1600};
    private static final int OPEN_MS = 6000;
    private static final int PRESS_MS = 4000;
    private static final int MAX_PAGES = 5;
    private static final int MAX_URL = 500;
    private static final int MAX_MODEL = 40;

    private static final String INSTANCE = "<InstanceID>0</InstanceID>";
    private static final String CHANNEL = INSTANCE + "<Channel>Master</Channel>";
    /** Trentatré tocchi per tutta la corsa: 3 su 100, 1 su 30. */
    private static final int TOUCHES = 33;
    private static final int UNKNOWN = -1;

    /** Porta e percorso di una pagina. L'indirizzo non c'è apposta: è sempre quello di Target. */
    private static class Page {
        final int port;
        final String path;

        Page(int port, String path) {
            this.port = port;
            this.path = path;
        }
    }

    /** Un servizio della descrizione: dove si comanda e dove elenca ciò che sa fare. */
    private static class Service {
        final String type;
        final Page control;
        final Page abilities;
        Set<String> actions = new HashSet<String>();

        Service(String type, Page control, Page abilities) {
            this.type = type;
            this.control = control;
            this.abilities = abilities;
        }
    }

    private final Line line;
    private final String model;
    /** Null se l'apparecchio non ha quel servizio. */
    private final Service sound;
    private final Service transport;
    private int least = 0;
    private int most = 100;
    private int step = 3;
    private volatile List<RemoteKey> keys;
    private volatile int volume = UNKNOWN;
    private volatile boolean muted = false;
    private volatile String playing = "";

    private Renderer(Target target, String model, Service sound, Service transport) {
        super(target);
        this.line = new Line(target);
        this.model = model;
        this.sound = sound;
        this.transport = transport;
        // Ciò che lo standard chiede a tutti, finché open() non legge l'elenco vero
        if (transport != null) {
            transport.actions.addAll(Arrays.asList("Play", "Stop", "Next", "Previous"));
        }
        this.keys = offered();
    }

    // ---------------------------------------------------------------- ricerca

    static Dialect find(Target target) throws IOException {
        Line line = new Line(target);
        line.within(FIND_MS);
        Set<String> seen = new HashSet<String>();
        try (DatagramSocket socket = line.udp()) {
            InetAddress group = line.resolve(SEARCH_GROUP);
            for (int wait : LISTEN_MS) {
                search(socket, group, SEARCH_GROUP);
                search(socket, target.host, target.host.getHostAddress());
                byte[] packet = line.hear(socket, wait);
                while (packet != null && seen.size() < MAX_PAGES) {
                    String text = new String(packet, StandardCharsets.ISO_8859_1);
                    String location = header(text, "location");
                    Page page = page(target, location, new Page(80, "/"));
                    if (text.startsWith("HTTP/1.") && page != null && seen.add(location)) {
                        Dialect found = read(target, line, page);
                        if (found != null) {
                            return found;
                        }
                    }
                    packet = line.hear(socket, wait);
                }
            }
        }
        return null;
    }

    /** MX serve anche nella domanda diretta: c'è chi scarta quelle che non ce l'hanno. */
    private static void search(DatagramSocket socket, InetAddress to, String host) {
        byte[] data = ("M-SEARCH * HTTP/1.1\r\nHOST: " + host + ":" + SEARCH_PORT + "\r\n"
            + "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: " + SEARCH_TARGET + "\r\n\r\n")
            .getBytes(StandardCharsets.US_ASCII);
        try {
            socket.send(new DatagramPacket(data, data.length, to, SEARCH_PORT));
        } catch (IOException ignored) {
            // Molte reti bloccano il multicast: può bastare la domanda diretta
        }
    }

    /** Valore di un'intestazione, vuoto se manca. */
    private static String header(String text, String name) {
        for (String row : text.split("\n")) {
            int colon = row.indexOf(':');
            if (colon > 0 && row.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return row.substring(colon + 1).trim();
            }
        }
        return "";
    }

    /**
     * La pagina di un indirizzo scritto dall'apparecchio, null se non è http o se sta altrove.
     * base è la pagina in cui l'indirizzo è scritto, per quelli lasciati a metà.
     */
    private static Page page(Target target, String address, Page base) {
        if (address.isEmpty() || address.length() > MAX_URL) {
            return null;
        }
        String host = target.host.getHostAddress();
        URI uri;
        try {
            uri = new URI("http://" + host + ":" + base.port + base.path)
                .resolve(new URI(address));
        } catch (URISyntaxException malformed) {
            return null;
        }
        // Dev'essere scritto uguale: un nome potrebbe portare altrove
        if (!"http".equalsIgnoreCase(uri.getScheme()) || !host.equals(uri.getHost())
                || uri.getPort() == 0 || uri.getPort() > 65535) {
            return null;
        }
        int port = uri.getPort();
        if (port < 0) {
            port = 80;
        }
        String path = uri.getRawPath();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (uri.getRawQuery() != null) {
            path = path + "?" + uri.getRawQuery();
        }
        return new Page(port, path);
    }

    /** Legge la descrizione dell'apparecchio: null se lì non c'è nulla da comandare. */
    private static Dialect read(Target target, Line line, Page page) {
        Xml xml;
        try {
            xml = Xml.parse(line.get(page.port, page.path).text);
        } catch (IOException ignored) {
            return null;
        }
        Page base = page(target, xml.textOf("URLBase"), page);
        if (base == null) {
            base = page;
        }
        Service sound = null;
        Service transport = null;
        // A qualunque profondità: Sonos, per esempio, li tiene in un apparecchio dentro l'altro
        for (Xml item : xml.all("service")) {
            String type = item.childText("serviceType");
            Page control = page(target, item.childText("controlURL"), base);
            Page abilities = page(target, item.childText("SCPDURL"), base);
            if (!SERVICE_TYPE.matcher(type).matches() || control == null || abilities == null) {
                continue;
            }
            Service service = new Service(type, control, abilities);
            if (sound == null && type.contains("RenderingControl")) {
                sound = service;
            } else if (transport == null && type.contains("AVTransport")) {
                transport = service;
            }
        }
        if (sound == null && transport == null) {
            return null;
        }
        return new Renderer(target, NetworkScanner.clean(xml.textOf("modelName"), MAX_MODEL),
            sound, transport);
    }

    // ---------------------------------------------------------------- collegamento

    @Override
    String name(Lang lang) {
        String kind = lang.pick("Lettore di rete", "Network player");
        if (model.isEmpty()) {
            return kind;
        }
        return kind + " (" + model + ")";
    }

    @Override
    List<RemoteKey> keys() {
        return keys;
    }

    /** Legge che cosa sanno fare i due servizi e come stanno le cose adesso. */
    @Override
    Reply open(Prompt prompt) throws IOException {
        line.mend();
        line.within(OPEN_MS);
        if (sound != null) {
            Xml xml = readAbilities(sound);
            readRange(xml);
            if (sound.actions.contains("GetVolume")) {
                volume = askVolume();
            }
            if (sound.actions.contains("GetMute")) {
                muted = "1".equals(askMute());
            }
        }
        if (transport != null) {
            readAbilities(transport);
            playing = askPlaying();
        }
        keys = offered();
        return Reply.DONE;
    }

    /** Le azioni che un servizio dichiara. Se l'elenco non si legge resta ciò che c'era. */
    private Xml readAbilities(Service service) throws IOException {
        Xml xml = Xml.parse(line.get(service.abilities.port, service.abilities.path).text);
        Set<String> actions = new HashSet<String>();
        for (Xml action : xml.all("action")) {
            actions.add(action.childText("name"));
        }
        if (!actions.isEmpty()) {
            service.actions = actions;
        }
        return xml;
    }

    /** Da quanto a quanto va il volume, e di quanto si muove. */
    private void readRange(Xml xml) {
        for (Xml variable : xml.all("stateVariable")) {
            if (!variable.childText("name").equals("Volume")) {
                continue;
            }
            int low = variable.numberOf("minimum");
            int high = variable.numberOf("maximum");
            if (high > low) {
                least = low;
                most = high;
            }
            int unit = Math.max(1, Math.min(most - least, variable.numberOf("step")));
            // Un multiplo del passo dichiarato: gli altri valori potrebbero essere rifiutati
            step = Math.max(1, Math.round((most - least) / (float) TOUCHES / unit)) * unit;
        }
    }

    /** I tasti che corrispondono alle azioni dichiarate. */
    private List<RemoteKey> offered() {
        List<RemoteKey> list = new ArrayList<RemoteKey>();
        if (sound != null && sound.actions.containsAll(Arrays.asList("GetVolume", "SetVolume"))) {
            list.add(RemoteKey.VOLUME_UP);
            list.add(RemoteKey.VOLUME_DOWN);
        }
        if (sound != null && sound.actions.containsAll(Arrays.asList("GetMute", "SetMute"))) {
            list.add(RemoteKey.MUTE);
        }
        if (transport != null) {
            for (RemoteKey key : new RemoteKey[] {RemoteKey.PLAY, RemoteKey.PAUSE,
                RemoteKey.STOP, RemoteKey.PREVIOUS, RemoteKey.NEXT}) {
                if (transport.actions.contains(action(key))) {
                    list.add(key);
                }
            }
        }
        return Collections.unmodifiableList(list);
    }

    /** Il nome che AVTransport dà a un tasto. */
    private static String action(RemoteKey key) {
        switch (key) {
            case PLAY:
                return "Play";
            case PAUSE:
                return "Pause";
            case STOP:
                return "Stop";
            case PREVIOUS:
                return "Previous";
            case NEXT:
                return "Next";
            default:
                return "";
        }
    }

    @Override
    void close() {
        line.cut();
    }

    // ---------------------------------------------------------------- tasti

    @Override
    Reply press(RemoteKey key) throws IOException {
        if (!keys.contains(key)) {
            return Reply.REFUSED;
        }
        line.within(PRESS_MS);
        switch (key) {
            case VOLUME_UP:
                return turn(step);
            case VOLUME_DOWN:
                return turn(-step);
            case MUTE:
                return mute();
            default:
                return move(key);
        }
    }

    /** Legge il volume di adesso e ne manda uno nuovo: qualcuno può averlo cambiato a mano. */
    private Reply turn(int change) throws IOException {
        int now = askVolume();
        if (now == UNKNOWN) {
            return Reply.REFUSED;
        }
        int wanted = Math.max(least, Math.min(most, now + change));
        // Se la risposta si perde non si sa più a quanto è
        volume = UNKNOWN;
        if (call(sound, "SetVolume", CHANNEL + "<DesiredVolume>" + wanted
                + "</DesiredVolume>") == null) {
            volume = now;
            return Reply.REFUSED;
        }
        volume = wanted;
        return Reply.DONE;
    }

    private Reply mute() throws IOException {
        String now = askMute();
        if (now.isEmpty()) {
            return Reply.REFUSED;
        }
        String wanted = "1";
        if (now.equals("1")) {
            wanted = "0";
        }
        if (call(sound, "SetMute", CHANNEL + "<DesiredMute>" + wanted + "</DesiredMute>")
                == null) {
            return Reply.REFUSED;
        }
        muted = wanted.equals("1");
        return Reply.DONE;
    }

    private Reply move(RemoteKey key) throws IOException {
        String arguments = INSTANCE;
        if (key == RemoteKey.PLAY) {
            arguments = INSTANCE + "<Speed>1</Speed>";
        }
        playing = "";
        Reply reply = Reply.DONE;
        if (call(transport, action(key), arguments) == null) {
            reply = Reply.REFUSED;
        }
        try {
            playing = askPlaying();
        } catch (IOException ignored) {
            // Al comando ha risposto: è solo lo stato che non si sa
        }
        return reply;
    }

    // ---------------------------------------------------------------- stato

    private int askVolume() throws IOException {
        Xml xml = call(sound, "GetVolume", CHANNEL);
        if (xml == null || !xml.textOf("CurrentVolume").matches("[0-9]{1,5}")) {
            return UNKNOWN;
        }
        return xml.numberOf("CurrentVolume");
    }

    /** "1" senza audio, "0" con l'audio, vuoto se non lo dice. Lo standard ammette più parole. */
    private String askMute() throws IOException {
        Xml xml = call(sound, "GetMute", CHANNEL);
        if (xml == null) {
            return "";
        }
        String text = xml.textOf("CurrentMute").toLowerCase(Locale.ROOT);
        if (text.matches("1|true|yes")) {
            return "1";
        }
        if (text.matches("0|false|no")) {
            return "0";
        }
        return "";
    }

    private String askPlaying() throws IOException {
        Xml xml = call(transport, "GetTransportInfo", INSTANCE);
        if (xml == null) {
            return "";
        }
        return xml.textOf("CurrentTransportState");
    }

    @Override
    String state(Lang lang) {
        List<String> parts = new ArrayList<String>();
        if (volume != UNKNOWN) {
            parts.add("volume " + volume);
        }
        if (muted) {
            parts.add(lang.pick("senza audio", "muted"));
        }
        String doing = doing(lang);
        if (!doing.isEmpty()) {
            parts.add(doing);
        }
        return sentence(parts);
    }

    /** Le cose che si sanno, una dopo l'altra, con la maiuscola all'inizio. */
    static String sentence(List<String> parts) {
        String text = String.join(", ", parts);
        if (text.isEmpty()) {
            return "";
        }
        return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    private String doing(Lang lang) {
        switch (playing) {
            case "PLAYING":
                return lang.pick("in riproduzione", "playing");
            case "PAUSED_PLAYBACK":
                return lang.pick("in pausa", "paused");
            case "STOPPED":
                return lang.pick("fermo", "stopped");
            case "TRANSITIONING":
                return lang.pick("sta caricando", "loading");
            case "NO_MEDIA_PRESENT":
                return lang.pick("nulla da riprodurre", "nothing to play");
            default:
                return "";
        }
    }

    // ---------------------------------------------------------------- richieste

    /** Fa una domanda o dà un comando, una volta sola. Null se l'apparecchio dice di no. */
    private Xml call(Service service, String action, String arguments) throws IOException {
        String body = "<?xml version=\"1.0\"?>\r\n"
            + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
            + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"
            + action + " xmlns:u=\"" + service.type + "\">" + arguments + "</u:" + action
            + "></s:Body></s:Envelope>\r\n";
        Web.Reply reply = line.ask(service.control.port, "POST", service.control.path,
            "Content-Type: text/xml; charset=\"utf-8\"\r\nSOAPAction: \"" + service.type + "#"
            + action + "\"\r\n", body, line.left());
        Xml xml = Xml.parse(reply.text);
        // Conta il codice nel testo: c'è chi scrive un errore dentro una risposta "200"
        if (!reply.isOk() || xml.first("errorCode") != null) {
            return null;
        }
        return xml;
    }
}
