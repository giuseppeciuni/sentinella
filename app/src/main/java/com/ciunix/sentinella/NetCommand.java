package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Dove va il comando di un pulsante fatto dalla persona, per un suo apparecchio della rete di casa:
 * una richiesta web, oppure qualche byte a una porta TCP o UDP. Va solo all'indirizzo
 * dell'apparecchio, una volta sola. Qui sta anche l'accensione dalla rete (Wake-on-LAN).
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class NetCommand {

    enum Way { WEB, TCP, UDP }

    /** Che cosa ne è stato. */
    static class Answer {
        /** Vero se il collegamento è caduto mentre partiva: non si sa se è arrivato. */
        final boolean lost;
        final boolean refused;
        /** Quanto l'apparecchio ha risposto; vuoto se tace, e molti tacciono. */
        final byte[] value;
        /** Codice della risposta web; 0 per TCP e UDP, o se non ha risposto come una pagina. */
        final int status;

        private Answer(boolean lost, boolean refused, byte[] value, int status) {
            this.lost = lost;
            this.refused = refused;
            this.value = value;
            this.status = status;
        }
    }

    private static final int CONNECT_MS = 2000;
    private static final int WEB_MS = 3000;
    private static final int ANSWER_MS = 1500;
    /** Silenzio che chiude una risposta cominciata. */
    private static final int PAUSE_MS = 200;
    private static final int MAX_ANSWER = 512;
    /** Porta dei telecomandi di molti sintoamplificatori: è nell'elenco delle porte delicate. */
    private static final int TELNET = 23;
    private static final int SSH = 22;
    private static final int WAKE_PORT = 9;

    final Way way;
    final int port;
    /** Solo per il web: GET, POST o PUT. */
    final String method;
    /** Solo per il web: comincia con "/". */
    final String path;

    NetCommand(Way way, int port, String method, String path) {
        this.way = way;
        this.port = port;
        this.method = method;
        this.path = path;
    }

    /** Legge ciò che ha scritto target(); null se non è un comando di rete. */
    static NetCommand of(String target) {
        String[] parts = target.split("/", 4);
        if (parts.length < 2 || !parts[1].matches("[0-9]{1,5}")) {
            return null;
        }
        int port = Integer.parseInt(parts[1]);
        if (parts[0].equals("web") && parts.length == 4) {
            return new NetCommand(Way.WEB, port, parts[2], parts[3]);
        }
        if (parts[0].equals("tcp")) {
            return new NetCommand(Way.TCP, port, "", "");
        }
        if (parts[0].equals("udp")) {
            return new NetCommand(Way.UDP, port, "", "");
        }
        return null;
    }

    String target() {
        if (way == Way.WEB) {
            return "web/" + port + "/" + method + "/" + path;
        }
        if (way == Way.TCP) {
            return "tcp/" + port;
        }
        return "udp/" + port;
    }

    /** Che cosa non va, da dire a chi scrive il pulsante; null se va bene. */
    String problem(Lang lang) {
        if (port < 1 || port > 65535) {
            return lang.pick("La porta è un numero da 1 a 65535.",
                "The port is a number from 1 to 65535.");
        }
        if (port == SSH || (port != TELNET && Ports.isDelicate(port))) {
            return lang.pick("Da questa porta si entra nel sistema di un apparecchio, o si stampa "
                + "qualunque cosa arrivi: da qui non si usa.",
                "This port is a way into a device's system, or prints whatever it receives: it is "
                + "not used from here.");
        }
        if (way == Way.WEB && !path.matches("/[\\x21-\\x7E]*")) {
            return lang.pick("L'indirizzo comincia con / e non ha spazi né accenti: per esempio "
                + "/relay/0?turn=on.", "The address starts with / and has no spaces or accents: "
                + "for example /relay/0?turn=on.");
        }
        if (way == Way.WEB && !method.matches("GET|POST|PUT")) {
            return lang.pick("Il metodo è GET, POST o PUT.", "The method is GET, POST or PUT.");
        }
        if (target().length() > RemoteButton.MAX_TARGET) {
            return lang.pick("L'indirizzo è troppo lungo: al massimo circa "
                + RemoteButton.MAX_TARGET + " caratteri.", "The address is too long: about "
                + RemoteButton.MAX_TARGET + " characters at most.");
        }
        return null;
    }

    /**
     * Manda il comando, una volta. code: i byte, o il corpo della richiesta web. Un errore vuol
     * dire che non è partito; da quando parte, com'è andata lo dice la risposta.
     */
    Answer send(Link link, InetAddress host, byte[] code) throws IOException {
        if (problem(Lang.IT) != null) {
            throw new IOException("Comando non valido");
        }
        if (way == Way.UDP) {
            return overUdp(link, host, code);
        }
        if (way == Way.TCP) {
            return talk(link.tcp(host, port, CONNECT_MS), code);
        }
        String body = new String(code, StandardCharsets.UTF_8);
        byte[] request = Web.request(host, port, method, path, typeOf(body), body);
        return talk(Web.open(link, host, port, port == 443 || port == 8443, WEB_MS), request);
    }

    /** Spedisce e ascolta, poi chiude. */
    private Answer talk(Socket socket, byte[] message) {
        try {
            try {
                // Tutto in un colpo: certi apparecchi leggono solo il primo pacchetto
                socket.getOutputStream().write(message);
                socket.getOutputStream().flush();
            } catch (IOException cut) {
                return new Answer(true, false, new byte[0], 0);
            }
            if (way == Way.TCP) {
                return new Answer(false, false, listen(socket), 0);
            }
            return page(socket);
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Già chiusa dall'altra parte
            }
        }
    }

    /**
     * La risposta web. Un relè da pochi euro esegue e chiude senza dire nulla, o dice solo «OK»:
     * il comando è partito, e dire di no farebbe toccare un'altra volta chi apre un cancello.
     */
    private Answer page(Socket socket) {
        try {
            Web.Reply reply = Web.read(socket, method, WEB_MS);
            byte[] text = reply.text.getBytes(StandardCharsets.UTF_8);
            return new Answer(false, !reply.isOk(), cut(text), reply.status);
        } catch (IOException silent) {
            return new Answer(false, false, new byte[0], 0);
        }
    }

    /** Certi apparecchi leggono il corpo solo se si dice che cos'è: si capisce da come comincia. */
    private static String typeOf(String body) {
        String start = body.trim();
        if (start.isEmpty()) {
            return "";
        }
        String type = "application/x-www-form-urlencoded";
        if (start.startsWith("{") || start.startsWith("[")) {
            type = "application/json";
        } else if (start.startsWith("<")) {
            type = "text/xml; charset=utf-8";
        }
        return "Content-Type: " + type + "\r\n";
    }

    private static byte[] cut(byte[] value) {
        if (value.length <= MAX_ANSWER) {
            return value;
        }
        byte[] first = new byte[MAX_ANSWER];
        System.arraycopy(value, 0, first, 0, MAX_ANSWER);
        return first;
    }

    /** Ciò che risponde; chi tace, o chiude di colpo, il comando l'ha ricevuto lo stesso. */
    private static byte[] listen(Socket socket) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try {
            InputStream input = socket.getInputStream();
            byte[] chunk = new byte[MAX_ANSWER];
            socket.setSoTimeout(ANSWER_MS);
            long end = System.nanoTime() + ANSWER_MS * 1000000L;
            while (data.size() < MAX_ANSWER && System.nanoTime() < end) {
                int count = input.read(chunk, 0, MAX_ANSWER - data.size());
                if (count < 0) {
                    break;
                }
                data.write(chunk, 0, count);
                socket.setSoTimeout(PAUSE_MS);
            }
        } catch (IOException quiet) {
            // Vale quello che è arrivato fin qui
        }
        return data.toByteArray();
    }

    private Answer overUdp(Link link, InetAddress host, byte[] code) throws IOException {
        try (DatagramSocket socket = link.udp()) {
            socket.send(new DatagramPacket(code, code.length, host, port));
            return new Answer(false, false, listen(socket, host), 0);
        }
    }

    private static byte[] listen(DatagramSocket socket, InetAddress host) {
        long end = System.nanoTime() + ANSWER_MS * 1000000L;
        DatagramPacket reply = new DatagramPacket(new byte[MAX_ANSWER], MAX_ANSWER);
        try {
            while (System.nanoTime() < end) {
                socket.setSoTimeout((int) Math.max(1, (end - System.nanoTime()) / 1000000L));
                socket.receive(reply);
                // Conta solo la risposta dell'apparecchio: alla stessa porta può scrivere chiunque
                if (host.equals(reply.getAddress())) {
                    byte[] value = new byte[reply.getLength()];
                    System.arraycopy(reply.getData(), 0, value, 0, value.length);
                    return value;
                }
            }
        } catch (IOException quiet) {
            // Molti non rispondono mai: il comando è partito lo stesso
        }
        return new byte[0];
    }

    // ---------------------------------------------------------------- accensione dalla rete

    /**
     * Il segnale che sveglia un apparecchio spento (Wake-on-LAN): sei byte FF e sedici volte il
     * suo MAC. Va a tutta la rete, perché chi è spento non ha un indirizzo, ma lo ascolta solo chi
     * ha quel MAC. Null se il MAC non si capisce.
     */
    static byte[] wakePacket(String mac) {
        String digits = mac.replaceAll("[^0-9A-Fa-f]", "");
        if (digits.length() != 12) {
            return null;
        }
        byte[] packet = new byte[6 + 16 * 6];
        for (int index = 0; index < 6; index++) {
            packet[index] = (byte) 0xFF;
        }
        for (int index = 0; index < 16 * 6; index++) {
            int at = index % 6 * 2;
            packet[6 + index] = (byte) Integer.parseInt(digits.substring(at, at + 2), 16);
        }
        return packet;
    }

    static void wake(Link link, String mac) throws IOException {
        byte[] packet = wakePacket(mac);
        if (packet == null) {
            throw new IOException("MAC non valido");
        }
        try (DatagramSocket socket = link.udp()) {
            socket.setBroadcast(true);
            socket.send(new DatagramPacket(packet, packet.length,
                InetAddress.getByAddress(new byte[] {-1, -1, -1, -1}), WAKE_PORT));
        }
    }
}
