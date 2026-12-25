package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Collaudi di «Leggi con l'NFC»: indirizzi, testi, reti Wi-Fi senza la chiave, poster annidati,
 * e le etichette rotte o gonfiate che non devono far chiudere l'app.
 */
public class NfcTagTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name + ": atteso «" + expected + "», ottenuto «"
                + actual + "»");
        }
    }

    /** Un record corto: intestazione, tipo e contenuto. */
    private static byte[] record(int header, String type, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        out.write(header | 0x10);
        out.write(name.length);
        out.write(payload.length);
        out.write(name, 0, name.length);
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    private static byte[] uri(int code, String rest) {
        return join(new byte[] {(byte) code}, rest.getBytes(StandardCharsets.UTF_8));
    }

    public static void main(String[] args) {
        byte[] link = record(0xC1, "U", uri(4, "found.apple.com/airtag?pid=5&b=00&pt=x"));
        NfcTag apple = NfcTag.read(link);
        check("Indirizzo con il prefisso abbreviato", "https://found.apple.com/airtag?pid=5&b=00"
            + "&pt=x", apple.items.get(0).value);
        check("I parametri si mostrano tutti, così come sono", "[pid = 5, b = 00, pt = x]",
            apple.items.get(0).parts);
        check("Un indirizzo di Apple si riconosce, uno che lo imita no", "true false",
            apple.hasApple() + " " + NfcTag.read(record(0xD1, "U",
                uri(4, "apple.com.evil.example/x"))).hasApple());

        byte[] text = record(0x91, "T", join(new byte[] {2}, "itCiao\u0007!".getBytes(
            StandardCharsets.UTF_8)));
        byte[] pkg = record(0x54, "android.com:pkg", "com.example.app".getBytes(
            StandardCharsets.US_ASCII));
        NfcTag mixed = NfcTag.read(join(text, pkg));
        check("Testo senza la lingua e senza caratteri di controllo, poi un'app da aprire",
            "TEXT Ciao ! APP com.example.app", mixed.items.get(0).kind + " "
            + mixed.items.get(0).value + " " + mixed.items.get(1).kind + " "
            + mixed.items.get(1).value);

        byte[] ssid = "Casa".getBytes(StandardCharsets.UTF_8);
        byte[] key = "segreta".getBytes(StandardCharsets.UTF_8);
        byte[] inner = join(new byte[] {0x10, 0x45, 0, (byte) ssid.length}, ssid,
            new byte[] {0x10, 0x27, 0, (byte) key.length}, key);
        byte[] cred = join(new byte[] {0x10, 0x0E, 0, (byte) inner.length}, inner);
        NfcTag wifi = NfcTag.read(record(0xD2, "application/vnd.wfa.wsc", cred));
        check("Wi-Fi: il nome sì, la chiave mai", "WIFI Casa", wifi.items.get(0).kind + " "
            + wifi.items.get(0).value);

        byte[] poster = record(0xD1, "Sp", join(record(0x91, "U", uri(3, "esempio.it")),
            record(0x51, "T", join(new byte[] {2}, "enTitolo".getBytes(
            StandardCharsets.UTF_8)))));
        NfcTag smart = NfcTag.read(poster);
        check("Il poster mostra ciò che ha dentro", "2 http://esempio.it Titolo",
            smart.items.size() + " " + smart.items.get(0).value + " " + smart.items.get(1).value);

        byte[] cut = java.util.Arrays.copyOf(link, link.length - 5);
        NfcTag broken = NfcTag.read(cut);
        check("Un'etichetta tagliata non fa danni e lo dice", "0 true",
            broken.items.size() + " " + broken.broken);
        byte[] huge = {(byte) 0xC1, 1, (byte) 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 'U'};
        check("Una lunghezza gonfiata si ferma", "true", NfcTag.read(huge).broken);
        check("Niente contenuto, niente pezzi", "0 false", NfcTag.read(null).items.size() + " "
            + NfcTag.read(new byte[0]).broken);
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
