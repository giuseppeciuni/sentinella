package com.ciunix.sentinella;

import java.net.InetAddress;

/**
 * Collaudi del Wake-on-LAN: il pacchetto è quello dello standard, un MAC inventato o di gruppo
 * non si usa, l'indirizzo di tutta la rete viene dal prefisso.
 */
public class WakeTest {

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

    private static void testPacket() {
        byte[] packet = Wake.packet("00:11:32:AB:cd:EF");
        check("102 byte", packet != null && packet.length == Wake.SIZE);
        boolean good = true;
        for (int index = 0; index < 6; index++) {
            good = good && packet[index] == (byte) 0xFF;
        }
        byte[] mac = {0x00, 0x11, 0x32, (byte) 0xAB, (byte) 0xCD, (byte) 0xEF};
        for (int copy = 0; copy < 16; copy++) {
            for (int index = 0; index < 6; index++) {
                good = good && packet[6 + copy * 6 + index] == mac[index];
            }
        }
        check("Sei 0xFF e sedici volte il MAC", good);
        check("Con i trattini", Wake.packet("00-11-32-AB-CD-EF") != null);
    }

    private static void testUsable() {
        check("MAC inventato dal sistema", !Wake.usable("DA:A1:19:00:00:01"));
        check("MAC di gruppo", !Wake.usable("01:00:5E:00:00:FB"));
        check("Tutto zero", !Wake.usable("00:00:00:00:00:00"));
        check("Scritto male", !Wake.usable("00:11:32:AB:CD") && !Wake.usable("zz:11:32:AB:CD:EF")
            && !Wake.usable("") && !Wake.usable(null));
    }

    private static void testBroadcast() throws Exception {
        InetAddress own = InetAddress.getByName("192.168.1.37");
        check("/24", "192.168.1.255".equals(Wake.broadcast(own, 24).getHostAddress()));
        check("/22", "192.168.3.255".equals(
            Wake.broadcast(InetAddress.getByName("192.168.1.37"), 22).getHostAddress()));
        check("Un prefisso senza senso", Wake.broadcast(own, 32) == null
            && Wake.broadcast(own, 0) == null);
        check("IPv6 no", Wake.broadcast(InetAddress.getByName("fe80::1"), 64) == null);
    }

    public static void main(String[] args) throws Exception {
        testPacket();
        testUsable();
        testBroadcast();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
