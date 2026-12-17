package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * Collaudo su PC delle schede tecniche: ciò che un apparecchio dichiara si legge giusto, e un
 * annuncio rovinato o costruito apposta non fa danni.
 * Uso: java -cp OUT com.ciunix.sentinella.FactsTest
 */
public class FactsTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testText();
        testBeacons();
        testDevice();
        testWifi();
        testSecurity();
        testHostile();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    private static void testText() {
        Facts facts = new Facts();
        facts.group("Vuoto");
        facts.group("Segnale").add("Potenza", "-50 dBm").add("Niente", "");
        check("Solo le voci con un valore", "Segnale\nPotenza: -50 dBm\n", facts.text());
    }

    // ---------------------------------------------------------------- attrezzi

    private static byte[] bytes(String hex) {
        String clean = hex.replace(" ", "");
        byte[] data = new byte[clean.length() / 2];
        for (int index = 0; index < data.length; index++) {
            data[index] = (byte) Integer.parseInt(clean.substring(index * 2, index * 2 + 2), 16);
        }
        return data;
    }

    private static String hex(String text) {
        return Facts.hex(text.getBytes(StandardCharsets.UTF_8), 0, 999, 999);
    }

    private static String value(Facts facts, String name) {
        for (Facts.Group group : facts.groups) {
            for (Facts.Row row : group.rows) {
                if (row.name.equals(name)) {
                    return row.value;
                }
            }
        }
        return null;
    }

    private static Facts ble(byte[] raw) {
        RadioRules.BleDevice device = new RadioRules.BleDevice();
        device.address = "C1:22:33:44:55:66";
        device.rssi = -60;
        device.raw = raw;
        return BleFacts.of(device, Lang.IT);
    }

    private static Facts wifi(int id, byte[] data, String capabilities) {
        RadioRules.WifiNet net = new RadioRules.WifiNet();
        net.bssid = "02:11:22:33:44:55";
        net.frequency = 2437;
        net.capabilities = capabilities;
        net.elements.add(new RadioRules.Element(id, -1, data));
        return WifiFacts.of(net, Lang.IT);
    }

    // ---------------------------------------------------------------- Bluetooth

    private static void testBeacons() {
        Facts facts = ble(bytes("02 01 06 1A FF 4C 00 02 15 E2C56DB5DFFB48D2B060D0F5A71096E0 "
            + "00 01 00 02 C5"));
        check("iBeacon UUID", "E2C56DB5-DFFB-48D2-B060-D0F5A71096E0",
            value(facts, "iBeacon UUID"));
        check("iBeacon major", "1", value(facts, "iBeacon major"));
        check("iBeacon minor", "2", value(facts, "iBeacon minor"));
        check("iBeacon potenza", "-59 dBm", value(facts, "iBeacon potenza a 1 m"));
        check("Indicatori", "0x06, rilevabile, niente Bluetooth classico",
            value(facts, "Indicatori"));
        facts = ble(bytes("03 03 AA FE 0D 16 AA FE 10 EB 02 67 6F 6F 67 6C 65 07"));
        check("Eddystone URL", "http://google.com (non aperto)", value(facts, "Eddystone URL"));
        check("Servizio con nome", "0xFEAA Google Eddystone", value(facts, "Servizi a 16 bit"));
        facts = ble(bytes("11 16 AA FE 20 00 0B B8 17 80 00 00 00 10 00 00 02 58"));
        check("TLM batteria", "3000 mV", value(facts, "Eddystone batteria"));
        check("TLM temperatura", "23.5 °C", value(facts, "Eddystone temperatura"));
        check("TLM annunci", "16", value(facts, "Eddystone annunci"));
        check("TLM acceso da", "60 s", value(facts, "Eddystone acceso da"));
    }

    private static void testDevice() {
        RadioRules.BleDevice first = new RadioRules.BleDevice();
        first.heard(-70, 1000, null);
        first.seenAt = 1000;
        RadioRules.BleDevice second = new RadioRules.BleDevice();
        second.heard(-50, 1100, first);
        second.seenAt = 1100;
        RadioRules.BleDevice third = new RadioRules.BleDevice();
        third.heard(-60, 1200, second);
        third.seenAt = 1200;
        check("Annunci, forza e intervallo", "3 -50 -70 100", third.count + " "
            + third.strongest + " " + third.weakest + " " + third.typicalGap());
        third.rssi = -60;
        third.address = "4A:22:33:44:55:66";
        third.addressType = 1;
        third.raw = bytes("02 0A 04");
        Facts facts = BleFacts.of(third, Lang.EN, 4200);
        check("Ultimo annuncio", "3 s ago", value(facts, "Last advertisement"));
        check("Attenuazione in dB, mai metri", "64 dB: the smaller, the closer",
            value(facts, "Attenuation"));
        check("Indirizzo privato risolvibile", true,
            value(facts, "Address type").startsWith("random, resolvable private"));
    }

    // ---------------------------------------------------------------- Wi-Fi

    private static void testWifi() {
        Facts facts = wifi(221, bytes("00 50 F2 04 10 4A 00 01 10 10 44 00 01 02 10 21 00 09 "
            + hex("Hikvision") + "10 23 00 05 " + hex("DS-2C")
            + "10 54 00 08 00 04 00 50 F2 04 00 04"), "");
        check("WPS produttore", "Hikvision", value(facts, "Produttore"));
        check("WPS modello", "DS-2C", value(facts, "Modello"));
        check("WPS telecamera", "telecamera di sicurezza (4/4)",
            value(facts, "Tipo di apparecchio"));
        facts = wifi(11, bytes("03 00 80 00 00"), "");
        check("Apparecchi collegati", "3", value(facts, "Apparecchi collegati"));
        check("Uso del canale", "50%", value(facts, "Uso del canale"));
    }

    private static void testSecurity() {
        Facts facts = wifi(48, bytes("01 00 00 0F AC 04 01 00 00 0F AC 04 02 00 00 0F AC 02 "
            + "00 0F AC 08 80 00"), "[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS][WPS]");
        check("RSN dall'elemento", "versione 1; gruppo CCMP-128; cifrature CCMP-128; "
            + "autenticazione PSK+SAE; PMF possibile", value(facts, "RSN"));
        check("Suite WPA2/WPA3", "RSN (WPA2 o WPA3); chiave condivisa (password); "
            + "WPA3, password resistente ai tentativi; cifratura AES-CCMP, robusta",
            value(facts, "[RSN-PSK+SAE-CCMP]"));
        check("WPS acceso", "WPS acceso: si entra anche con un PIN o un pulsante",
            value(facts, "[WPS]"));
    }

    // ---------------------------------------------------------------- ingressi ostili

    private static void testHostile() {
        Random random = new Random(7);
        byte[] noise = new byte[2000];
        random.nextBytes(noise);
        byte[][] inputs = {
            {}, bytes("00"), bytes("FF 01"), bytes("1F FF 4C 00 02 15 01"),
            bytes("03 16 AA FE"), bytes("04 16 AA FE 10"), bytes("02 FF 4C"), noise,
            bytes("08 09 41 00 07 1B 0A 42 43")
        };
        int[] ids = {0, 1, 7, 11, 48, 201, 221, 255};
        String trouble = "";
        for (byte[] input : inputs) {
            try {
                String text = ble(input).text();
                for (int id : ids) {
                    text = text + wifi(id, input, "[" + new String(input,
                        StandardCharsets.ISO_8859_1) + "]").text();
                }
                for (int index = 0; index < text.length(); index++) {
                    char letter = text.charAt(index);
                    if (letter < ' ' && letter != '\n') {
                        trouble = "carattere di controllo";
                    }
                }
                if (text.length() > 200000) {
                    trouble = "testo lungo " + text.length();
                }
            } catch (RuntimeException error) {
                trouble = error.toString();
            }
        }
        check("Annunci ostili: niente errori, niente controlli, testo limitato", "", trouble);
    }
}
