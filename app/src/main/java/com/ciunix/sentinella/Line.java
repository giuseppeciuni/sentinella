package com.ciunix.sentinella;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * La linea con un solo apparecchio di casa, sopra un Link: ha una scadenza, e un altro thread la
 * può tagliare. Così Dialect.find finisce in tre secondi anche con chi risponde a gocce, e
 * Dialect.close interrompe ciò che è in corso invece di aspettarne la fine. Un'operazione per
 * volta: comincia con within.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Line implements Link {

    private static final int CONNECT_MS = 1500;
    /** Più di così un apparecchio di casa non manda in un pacchetto solo. */
    private static final int MAX_PACKET = 8192;

    final InetAddress host;
    private final Link link;
    /** Socket dell'operazione in corso, da chiudere se la linea viene tagliata. */
    private final List<Closeable> open = new ArrayList<Closeable>();
    private boolean cut = false;
    private long end = 0;
    private Socket ready = null;

    Line(Dialect.Target target) {
        this.link = target.link;
        this.host = target.host;
    }

    /** Comincia un'operazione: da adesso c'è questo tempo per tutto ciò che si chiede. */
    void within(int ms) {
        end = System.nanoTime() + ms * 1000000L;
        synchronized (open) {
            // Quelli dell'operazione di prima sono già chiusi
            open.clear();
        }
    }

    /** Millisecondi rimasti, almeno uno; un errore se il tempo è finito. */
    int left() throws IOException {
        long ms = (end - System.nanoTime()) / 1000000L;
        if (ms <= 0) {
            throw new SocketTimeoutException("Tempo finito");
        }
        return (int) ms;
    }

    /** Da qualunque thread: ciò che è in corso finisce con un errore, e non si comincia altro. */
    void cut() {
        synchronized (open) {
            cut = true;
            for (Closeable socket : open) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // Era già chiuso
                }
            }
        }
    }

    /** La persona è tornata sulla pagina: si ricomincia. */
    void mend() {
        synchronized (open) {
            cut = false;
        }
    }

    /** Ricorda un socket da chiudere se la linea viene tagliata. */
    private void keep(Closeable socket) throws IOException {
        synchronized (open) {
            open.add(socket);
        }
        if (isCut()) {
            socket.close();
            throw new IOException("Linea chiusa");
        }
    }

    private boolean isCut() {
        synchronized (open) {
            return cut;
        }
    }

    // ---------------------------------------------------------------- HTTP

    Web.Reply get(int port, String path) throws IOException {
        return ask(port, "GET", path, "", "", left());
    }

    /**
     * Una richiesta all'apparecchio, spedita una volta sola (Web). headers come in Web.ask;
     * atMost: quanto aspettare la risposta, ma mai oltre la scadenza.
     */
    Web.Reply ask(int port, String method, String path, String headers, String body, int atMost)
            throws IOException {
        // Ci si collega prima di chiamare Web: così il tempo del collegamento è già passato, e
        // per la risposta resta davvero solo quello che manca alla scadenza
        try (Socket socket = link.tcp(host, port, Math.min(CONNECT_MS, left()))) {
            keep(socket);
            ready = socket;
            Web.Reply reply = Web.ask(this, host, port, false, method, path, headers, body,
                Math.min(atMost, left()));
            if (isCut()) {
                // Tagliata a metà, a Web la risposta sembra finita lì: ma è un pezzo, e non vale
                throw new IOException("Linea chiusa");
            }
            return reply;
        }
    }

    /** Quello che ask ha appena collegato: serve solo a Web, che ne chiede uno per richiesta. */
    @Override
    public Socket tcp(InetAddress address, int port, int timeoutMs) {
        return ready;
    }

    // ---------------------------------------------------------------- TCP

    /**
     * Un messaggio su un collegamento nuovo, spedito una volta sola. Poi si chiude il proprio lato
     * e si butta ciò che l'apparecchio risponde, finché chiude anche lui o passano atMost
     * millisecondi: se gli si chiudesse tutto subito e lui scrivesse, il telefono gli
     * risponderebbe con un rifiuto (RST), e lui potrebbe buttare il messaggio prima di averlo
     * letto. Un errore solo se il messaggio non è partito.
     */
    void say(int port, byte[] message, int atMost) throws IOException {
        try (Socket socket = link.tcp(host, port, Math.min(CONNECT_MS, left()))) {
            keep(socket);
            OutputStream output = socket.getOutputStream();
            output.write(message);
            output.flush();
            long until = Math.min(end, System.nanoTime() + atMost * 1000000L);
            try {
                socket.shutdownOutput();
                InputStream input = socket.getInputStream();
                byte[] buffer = new byte[MAX_PACKET];
                int total = 0;
                while (total < MAX_PACKET && until - System.nanoTime() > 1000000L) {
                    socket.setSoTimeout((int) ((until - System.nanoTime()) / 1000000L));
                    int read = input.read(buffer);
                    if (read < 0) {
                        return;
                    }
                    total = total + read;
                }
            } catch (IOException after) {
                // Partito: che poi taccia, risponda a caso o chiuda male non cambia nulla
            }
        }
    }

    // ---------------------------------------------------------------- UDP

    @Override
    public DatagramSocket udp() throws IOException {
        DatagramSocket socket = link.udp();
        keep(socket);
        return socket;
    }

    /**
     * Un socket che ascolta soltanto, su una porta fissa: per chi risponde sempre lì. Un errore se
     * la porta è di un'altra app che non la divide.
     */
    DatagramSocket listener(int port) throws IOException {
        DatagramSocket socket = new DatagramSocket(null);
        try {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
        } catch (IOException busy) {
            socket.close();
            throw busy;
        }
        keep(socket);
        return socket;
    }

    /**
     * Il prossimo pacchetto arrivato proprio dall'apparecchio, null se in questi millisecondi non
     * ne arriva. Al posto suo può rispondere chiunque sia nella rete: gli altri non contano.
     */
    byte[] hear(DatagramSocket socket, int ms) throws IOException {
        byte[] buffer = new byte[MAX_PACKET];
        long until = Math.min(end, System.nanoTime() + ms * 1000000L);
        while (until - System.nanoTime() > 1000000L) {
            socket.setSoTimeout((int) ((until - System.nanoTime()) / 1000000L) + 1);
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException quiet) {
                return null;
            }
            if (host.equals(packet.getAddress())) {
                return Arrays.copyOf(buffer, packet.getLength());
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- il resto di Link

    @Override
    public InetAddress resolve(String name) throws IOException {
        return link.resolve(name);
    }

    @Override
    public boolean isNear(InetAddress address) {
        return link.isNear(address);
    }

    @Override
    public HttpURLConnection http(URL url) throws IOException {
        throw new IOException("Qui si parla solo con Web");
    }
}
