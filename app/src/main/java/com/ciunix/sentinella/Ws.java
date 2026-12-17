package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/**
 * Un WebSocket dalla parte di chi chiama (RFC 6455), quanto basta per i telecomandi delle TV:
 * testi corti, nessuna estensione.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class Ws extends TvLine {

    private static final int MAX_HEAD = 8 * 1024;

    private static final int PART = 0;
    private static final int TEXT = 1;
    private static final int BINARY = 2;
    private static final int CLOSE = 8;
    private static final int PING = 9;
    private static final int PONG = 10;

    private final SecureRandom random = new SecureRandom();
    /** Il messaggio che sta arrivando a pezzi. */
    private final ByteArrayOutputStream parts = new ByteArrayOutputStream();
    /** Di che tipo è, zero se non ne sta arrivando nessuno. */
    private int kind = 0;

    Ws(Dialect.Target target, int port, boolean secure) {
        super(target, port, secure, null);
    }

    /**
     * Percorso da chiedere, già pronto per un indirizzo. Si chiama a cifratura fatta: qui print()
     * dice già con chi si parla, e si può decidere se mandargli un gettone.
     */
    abstract String path();

    /** Un testo intero. Dal thread che ascolta. */
    abstract void onText(String text);

    /** Manda un testo, una volta sola. */
    final void send(String text) throws IOException {
        frame(TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- saluto

    @Override
    final void greet() throws IOException {
        String path = path();
        // Un a capo nel percorso aggiungerebbe righe alla richiesta
        if (!path.matches("/[!-~]{0,2000}")) {
            throw new IOException("Percorso non valido");
        }
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        write(("GET " + path + " HTTP/1.1\r\nHost: " + target.host.getHostAddress() + ":" + port
            + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + key
            + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        String head = head();
        if (!head.startsWith("HTTP/1.1 101")) {
            throw new IOException("La TV non apre il canale");
        }
        String proof = "";
        for (String line : head.split("\r\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith("sec-websocket-accept:")) {
                proof = line.substring(line.indexOf(':') + 1).trim();
            }
        }
        if (!proof.equals(proof(key))) {
            throw new IOException("Chi risponde non parla WebSocket");
        }
    }

    /** Ciò che deve rispondere chi ha capito la richiesta con quella chiave. */
    static String proof(String key) throws IOException {
        try {
            byte[] mix = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
                .getBytes(StandardCharsets.UTF_8);
            return Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1").digest(mix));
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }

    private String head() throws IOException {
        StringBuilder head = new StringBuilder();
        while (head.length() < 4 || !head.substring(head.length() - 4).equals("\r\n\r\n")) {
            if (head.length() > MAX_HEAD) {
                throw new IOException("Risposta troppo lunga");
            }
            head.append((char) read());
        }
        return head.toString();
    }

    // ---------------------------------------------------------------- messaggi

    @Override
    final void beat() throws IOException {
        frame(PING, new byte[0]);
    }

    @Override
    final void next() throws IOException {
        int first = read();
        int second = read();
        boolean last = (first & 0x80) != 0;
        int code = first & 0x0F;
        long length = second & 0x7F;
        if (length == 126) {
            length = number(2);
        } else if (length == 127) {
            length = number(8);
        }
        if ((first & 0x70) != 0 || code >= CLOSE && (length > 125 || !last)) {
            throw new IOException("Messaggio non valido");
        }
        byte[] mask = new byte[4];
        if ((second & 0x80) != 0) {
            // Solo chi chiama dovrebbe mascherare, ma certe TV lo fanno con le loro risposte
            mask = read(4);
        }
        byte[] data = read(length);
        blend(data, mask);
        if (code == PING) {
            frame(PONG, data);
        } else if (code == CLOSE) {
            frame(CLOSE, new byte[0]);
            throw new EOFException("La TV ha chiuso il canale");
        } else if (code != PONG) {
            collect(code, last, data);
        }
    }

    private long number(int bytes) throws IOException {
        long value = 0;
        for (int index = 0; index < bytes; index++) {
            value = value << 8 | read();
        }
        return value;
    }

    private void collect(int code, boolean last, byte[] data) throws IOException {
        // Un pezzo continua un messaggio cominciato; uno nuovo comincia solo se l'altro è finito
        if (code > BINARY || (code == PART) == (kind == 0)
                || parts.size() + data.length > MAX_MESSAGE) {
            throw new IOException("Messaggio non valido");
        }
        if (code != PART) {
            kind = code;
        }
        parts.write(data, 0, data.length);
        if (last) {
            boolean text = kind == TEXT;
            byte[] whole = parts.toByteArray();
            parts.reset();
            kind = 0;
            if (text) {
                onText(new String(whole, StandardCharsets.UTF_8));
            }
        }
    }

    private void frame(int code, byte[] data) throws IOException {
        if (data.length > 0xFFFF) {
            throw new IOException("Messaggio troppo lungo");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x80 | code);
        if (data.length < 126) {
            out.write(0x80 | data.length);
        } else {
            out.write(0x80 | 126);
            out.write(data.length >> 8);
            out.write(data.length);
        }
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        out.write(mask, 0, mask.length);
        byte[] masked = data.clone();
        blend(masked, mask);
        out.write(masked, 0, masked.length);
        write(out.toByteArray());
    }

    private static void blend(byte[] data, byte[] mask) {
        for (int index = 0; index < data.length; index++) {
            data[index] = (byte) (data[index] ^ mask[index % 4]);
        }
    }
}
