package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Una richiesta HTTP a un apparecchio della rete di casa, spedita una volta sola. Non usa
 * HttpURLConnection, che se la connessione cade può ripeterla da sé: un tasto premuto due volte
 * spegne ciò che aveva acceso. Non segue rinvii e non va oltre l'indirizzo dato.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Web {

    private static final int MAX_BYTES = 256 * 1024;
    private static final int CONNECT_MS = 1500;

    /** Risposta letta. */
    static class Reply {
        final int status;
        private final String head;
        /** Corpo della risposta, al massimo MAX_BYTES. */
        final String text;

        private Reply(int status, String head, String text) {
            this.status = status;
            this.head = head;
            this.text = text;
        }

        boolean isOk() {
            return status >= 200 && status < 300;
        }

        /** Le righe dell'intestazione, la prima è quella dello stato. */
        List<String> lines() {
            return Arrays.asList(head.split("\r\n"));
        }

        /** Valore di un'intestazione, vuoto se manca. */
        String header(String name) {
            String wanted = name.toLowerCase(Locale.ROOT) + ":";
            for (String line : head.split("\r\n")) {
                if (line.toLowerCase(Locale.ROOT).startsWith(wanted)) {
                    return line.substring(wanted.length()).trim();
                }
            }
            return "";
        }
    }

    private Web() {
    }

    static Reply get(Link link, InetAddress host, int port, String path) throws IOException {
        return ask(link, host, port, false, "GET", path, "", "", 3000);
    }

    /**
     * secure: con TLS. headers: righe in più, ognuna chiusa da "\r\n", vuoto se non servono.
     * body: corpo, vuoto se non c'è. timeoutMs: per tutta la risposta, dopo il collegamento.
     */
    static Reply ask(Link link, InetAddress host, int port, boolean secure, String method,
                     String path, String headers, String body, int timeoutMs)
            throws IOException {
        byte[] request = request(host, port, method, path, headers, body);
        try (Socket socket = open(link, host, port, secure, timeoutMs)) {
            // Tutto in un colpo: certi apparecchi leggono solo il primo pacchetto
            socket.getOutputStream().write(request);
            socket.getOutputStream().flush();
            return read(socket, method, timeoutMs);
        }
    }

    /** I byte di una richiesta. headers e body come in ask(). */
    static byte[] request(InetAddress host, int port, String method, String path, String headers,
                          String body) throws IOException {
        // Un a capo nell'indirizzo aggiungerebbe righe, e con loro un'altra richiesta
        if (!path.startsWith("/") || path.matches("(?s).*[\\s\\x00-\\x1F].*")) {
            throw new IOException("Percorso non valido");
        }
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        String request = method + " " + path + " HTTP/1.1\r\nHost: " + host.getHostAddress()
            + ":" + port + "\r\nUser-Agent: Sentinella\r\nConnection: close\r\n" + headers;
        if (content.length > 0 || !method.equals("GET")) {
            request = request + "Content-Length: " + content.length + "\r\n";
        }
        byte[] head = (request + "\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[head.length + content.length];
        System.arraycopy(head, 0, all, 0, head.length);
        System.arraycopy(content, 0, all, head.length, content.length);
        return all;
    }

    /** Il collegamento, ancora senza aver detto nulla. */
    static Socket open(Link link, InetAddress host, int port, boolean secure, int timeoutMs)
            throws IOException {
        Socket plain = link.tcp(host, port, CONNECT_MS);
        if (secure) {
            return Tls.over(plain, host, port, null, timeoutMs);
        }
        return plain;
    }

    /** La risposta a una richiesta appena spedita. */
    static Reply read(Socket socket, String method, int timeoutMs) throws IOException {
        long end = System.nanoTime() + timeoutMs * 1000000L;
        InputStream input = socket.getInputStream();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        while (data.size() < MAX_BYTES && !isWhole(data, method)) {
            long left = (end - System.nanoTime()) / 1000000L;
            if (left <= 0) {
                throw new SocketTimeoutException("Tempo finito");
            }
            socket.setSoTimeout((int) left);
            int count;
            try {
                count = input.read(chunk);
            } catch (SocketTimeoutException late) {
                throw late;
            } catch (IOException reset) {
                // C'è chi chiude di colpo appena ha finito di scrivere
                if (data.size() == 0) {
                    throw reset;
                }
                count = -1;
            }
            if (count < 0) {
                break;
            }
            data.write(chunk, 0, count);
        }
        return parse(data);
    }

    /** Vero se la risposta è arrivata tutta; se non dice quanto è lunga, lo dice chiudendo. */
    private static boolean isWhole(ByteArrayOutputStream data, String method) {
        String raw = new String(data.toByteArray(), StandardCharsets.ISO_8859_1);
        int split = raw.indexOf("\r\n\r\n");
        if (split < 0) {
            return false;
        }
        Reply reply = new Reply(0, raw.substring(0, split), "");
        if (method.equals("HEAD") || raw.startsWith("HTTP/1.1 204")) {
            return true;
        }
        String length = reply.header("content-length");
        if (length.matches("[0-9]{1,7}")) {
            return raw.length() - split - 4 >= Integer.parseInt(length);
        }
        return reply.header("transfer-encoding").equalsIgnoreCase("chunked")
            && raw.endsWith("\r\n0\r\n\r\n");
    }

    private static Reply parse(ByteArrayOutputStream data) throws IOException {
        String raw = new String(data.toByteArray(), StandardCharsets.ISO_8859_1);
        int split = raw.indexOf("\r\n\r\n");
        String[] words = raw.split("\\s+", 3);
        if (split < 0 || words.length < 2 || !words[0].startsWith("HTTP/")
                || !words[1].matches("[0-9]{3}")) {
            throw new IOException("Risposta non HTTP");
        }
        String head = raw.substring(0, split);
        String body = raw.substring(split + 4);
        Reply reply = new Reply(Integer.parseInt(words[1]), head, "");
        if (reply.header("transfer-encoding").equalsIgnoreCase("chunked")) {
            body = join(body);
        }
        return new Reply(reply.status, head, new String(
            body.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
    }

    /** Toglie le misure dei pezzi; ciò che è scritto male finisce lì. */
    private static String join(String body) {
        StringBuilder out = new StringBuilder();
        int at = 0;
        while (at < body.length()) {
            int line = body.indexOf("\r\n", at);
            if (line < 0) {
                break;
            }
            String size = body.substring(at, line).split(";", 2)[0].trim();
            if (!size.matches("[0-9a-fA-F]{1,6}")) {
                break;
            }
            int length = Integer.parseInt(size, 16);
            if (length == 0) {
                break;
            }
            int from = line + 2;
            out.append(body, from, Math.min(from + length, body.length()));
            at = from + length + 2;
        }
        return out.toString();
    }
}
