package com.ciunix.sentinella;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Wake-on-LAN: il «pacchetto magico» che accende un computer spento della rete di casa. Sei
 * byte 0xFF e poi sedici volte il suo MAC, in un messaggio UDP a tutta la rete (porta 9). Solo
 * per un apparecchio segnato «Lo conosco», uno per tocco, mai fuori dalla rete del telefono:
 * regola 3, e la scelta del proprietario (dicembre 2026). Non so se si accende: il computer non
 * risponde, lo dirà il prossimo controllo.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class Wake {

    /** La porta di solito ascoltata dalle schede di rete spente. */
    static final int PORT = 9;
    /** 6 + 16 * 6 byte. */
    static final int SIZE = 102;

    private Wake() {
    }

    /** I sei byte di un MAC scritto "aa:bb:cc:dd:ee:ff" o con i trattini; null se non lo è. */
    static byte[] macBytes(String mac) {
        if (mac == null) {
            return null;
        }
        String[] parts = mac.trim().split("[:-]");
        if (parts.length != 6) {
            return null;
        }
        byte[] bytes = new byte[6];
        for (int index = 0; index < 6; index++) {
            if (parts[index].length() != 2) {
                return null;
            }
            try {
                bytes[index] = (byte) Integer.parseInt(parts[index], 16);
            } catch (NumberFormatException error) {
                return null;
            }
        }
        return bytes;
    }

    /**
     * Vero se a quel MAC può arrivare un'accensione: un MAC vero di un solo apparecchio. Uno
     * inventato dal sistema (bit «locale») cambia, e da spenta la scheda ascolta quello vero.
     */
    static boolean usable(String mac) {
        byte[] bytes = macBytes(mac);
        if (bytes == null) {
            return false;
        }
        boolean zero = true;
        for (byte part : bytes) {
            if (part != 0) {
                zero = false;
            }
        }
        // Bit 0: di gruppo; bit 1: inventato. Né l'uno né l'altro sono una scheda da accendere
        return !zero && (bytes[0] & 0x03) == 0;
    }

    /** Il pacchetto magico; null se il MAC non è utilizzabile. */
    static byte[] packet(String mac) {
        if (!usable(mac)) {
            return null;
        }
        byte[] bytes = macBytes(mac);
        byte[] packet = new byte[SIZE];
        for (int index = 0; index < 6; index++) {
            packet[index] = (byte) 0xFF;
        }
        for (int copy = 0; copy < 16; copy++) {
            System.arraycopy(bytes, 0, packet, 6 + copy * 6, 6);
        }
        return packet;
    }

    /**
     * L'indirizzo di tutta la rete del telefono: il suo IPv4 con i bit dopo il prefisso a uno.
     * Null se non è un IPv4 o il prefisso non ha senso (una rete di un solo indirizzo).
     */
    static InetAddress broadcast(InetAddress own, int prefix) {
        byte[] bytes = own.getAddress();
        if (bytes.length != 4 || prefix < 8 || prefix > 30) {
            return null;
        }
        byte[] all = bytes.clone();
        for (int bit = prefix; bit < 32; bit++) {
            all[bit >> 3] = (byte) (all[bit >> 3] | (0x80 >> (bit & 7)));
        }
        try {
            return InetAddress.getByAddress(all);
        } catch (UnknownHostException error) {
            return null;
        }
    }

    /** Manda il pacchetto una volta sola a tutta la rete. Un errore dice che non è partito. */
    static void send(Link link, InetAddress everyone, String mac) throws IOException {
        byte[] packet = packet(mac);
        if (packet == null || everyone == null) {
            throw new IOException("niente da mandare");
        }
        DatagramSocket socket = link.udp();
        try {
            socket.setBroadcast(true);
            socket.send(new DatagramPacket(packet, packet.length, everyone, PORT));
        } finally {
            socket.close();
        }
    }
}
