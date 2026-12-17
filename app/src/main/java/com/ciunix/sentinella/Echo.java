package com.ciunix.sentinella;

import android.net.Network;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;

import java.io.FileDescriptor;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

/**
 * Un ping fatto da dentro l'app, con un socket legato alla rete Wi-Fi. Il comando ping è un altro
 * processo e non eredita quel legame: se il telefono preferisce i dati mobili, cercherebbe lì un
 * apparecchio che sta in casa. Resta come riserva, per i telefoni che rifiutano questo socket.
 */
class Echo implements Ping.Asker {

    private static final int HEADER = 8;
    private static final int PAYLOAD = 32;
    private static final byte REQUEST = 8;
    private static final byte REPLY = 0;
    private static final int TTL = 64;

    private final Network network;
    private final Trace.Pinger spare;
    private int sequence = 0;
    /** Vero se il telefono non concede il socket: da lì in poi si usa la riserva. */
    private boolean refused = false;

    Echo(Network network, Trace.Pinger spare) {
        this.network = network;
        this.spare = spare;
    }

    @Override
    public double ask(String ip, int timeoutMs) {
        if (!refused) {
            FileDescriptor socket = open();
            if (socket != null) {
                try {
                    return exchange(socket, InetAddress.getByName(ip), timeoutMs);
                } catch (ErrnoException error) {
                    // La rete è caduta, o nessuno ha quell'indirizzo: è una domanda senza risposta
                    return -1;
                } catch (IOException error) {
                    return -1;
                } finally {
                    close(socket);
                }
            }
        }
        return Trace.replyTime(spare.ping(ip, TTL));
    }

    /** Socket ICMP senza privilegi, quello che Android concede a ogni app; null se è rifiutato. */
    private FileDescriptor open() {
        FileDescriptor socket = null;
        try {
            socket = Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM,
                OsConstants.IPPROTO_ICMP);
            network.bindSocket(socket);
            return socket;
        } catch (ErrnoException error) {
            refused = true;
            return null;
        } catch (IOException error) {
            // La rete se n'è andata fra una domanda e l'altra: chi chiama se ne accorge da sé
            close(socket);
            return null;
        }
    }

    private double exchange(FileDescriptor socket, InetAddress address, int timeoutMs)
            throws ErrnoException, IOException {
        sequence = sequence + 1;
        byte[] question = new byte[HEADER + PAYLOAD];
        // Identificativo e somma di controllo li mette il sistema
        question[0] = REQUEST;
        question[6] = (byte) (sequence >> 8);
        question[7] = (byte) sequence;
        long start = System.nanoTime();
        Os.sendto(socket, question, 0, question.length, 0, address, 0);
        byte[] answer = new byte[256];
        while (true) {
            double passed = (System.nanoTime() - start) / 1000000.0;
            int left = timeoutMs - (int) passed;
            if (left <= 0) {
                return -1;
            }
            StructPollfd ready = new StructPollfd();
            ready.fd = socket;
            ready.events = (short) OsConstants.POLLIN;
            if (Os.poll(new StructPollfd[] {ready}, left) <= 0) {
                return -1;
            }
            InetSocketAddress from = new InetSocketAddress(0);
            int count = Os.recvfrom(socket, answer, 0, answer.length, 0, from);
            double ms = (System.nanoTime() - start) / 1000000.0;
            // Solo la risposta a questa domanda: una in ritardo falserebbe il tempo
            if (count >= HEADER && answer[0] == REPLY && answer[6] == question[6]
                    && answer[7] == question[7]) {
                return ms;
            }
        }
    }

    private static void close(FileDescriptor socket) {
        if (socket == null) {
            return;
        }
        try {
            Os.close(socket);
        } catch (ErrnoException ignored) {
            // Già chiuso
        }
    }
}
