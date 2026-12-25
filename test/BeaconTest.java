package com.ciunix.sentinella;

/**
 * Collaudi dei beacon: iBeacon, AltBeacon ed Eddystone si riconoscono dai byte dell'annuncio,
 * un annuncio rotto non fa danni, e lo stesso beacon in due posti a distanza di tempo diventa
 * da verificare anche se cambia indirizzo.
 */
public class BeaconTest {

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

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int index = 0; index < values.length; index++) {
            out[index] = (byte) values[index];
        }
        return out;
    }

    /** Flags, poi i dati del produttore Apple con un iBeacon: UUID 0x11..., major 7, minor 9. */
    static byte[] iBeacon() {
        byte[] head = bytes(0x02, 0x01, 0x06, 0x1A, 0xFF, 0x4C, 0x00, 0x02, 0x15);
        byte[] raw = new byte[head.length + 21];
        System.arraycopy(head, 0, raw, 0, head.length);
        for (int index = 0; index < 16; index++) {
            raw[head.length + index] = 0x11;
        }
        raw[head.length + 17] = 7;
        raw[head.length + 19] = 9;
        raw[head.length + 20] = (byte) 0xC5;
        return raw;
    }

    private static void testFormats() {
        RadioRules.Beacon apple = RadioRules.beaconOf(iBeacon());
        check("iBeacon", apple != null && apple.format.equals("iBeacon")
            && apple.id.endsWith("-7-9"));
        byte[] alt = new byte[2 + 26];
        alt[0] = 0x1B;
        alt[1] = (byte) 0xFF;
        alt[2] = 0x18;
        alt[3] = 0x01;
        alt[4] = (byte) 0xBE;
        alt[5] = (byte) 0xAC;
        RadioRules.Beacon altBeacon = RadioRules.beaconOf(alt);
        check("AltBeacon", altBeacon != null && altBeacon.format.equals("AltBeacon"));
        byte[] uid = new byte[2 + 21];
        uid[0] = 0x16;
        uid[1] = 0x16;
        uid[2] = (byte) 0xAA;
        uid[3] = (byte) 0xFE;
        uid[4] = 0x00;
        RadioRules.Beacon eddystone = RadioRules.beaconOf(uid);
        check("Eddystone UID, con identità", eddystone != null && !eddystone.id.isEmpty());
        byte[] tlm = bytes(0x05, 0x16, 0xAA, 0xFE, 0x20, 0x00);
        RadioRules.Beacon telemetry = RadioRules.beaconOf(tlm);
        check("Eddystone TLM: beacon, ma non si segue",
            telemetry != null && telemetry.key().isEmpty());
        check("Un AirTag non è un beacon", RadioRules.beaconOf(bytes(0x1E, 0xFF, 0x4C, 0x00,
            0x12, 0x19, 0x10)) == null);
    }

    private static void testHostile() {
        byte[] cut = iBeacon();
        byte[] half = new byte[12];
        System.arraycopy(cut, 0, half, 0, half.length);
        check("Annuncio tagliato", RadioRules.beaconOf(half) == null);
        check("Lunghezza oltre la fine", RadioRules.beaconOf(bytes(0x40, 0xFF, 0x4C)) == null);
        check("Niente byte", RadioRules.beaconOf(null) == null
            && RadioRules.beaconOf(new byte[0]) == null);
    }

    private static void testTravelling() {
        RadioRules.TrackerLog log = new RadioRules.TrackerLog();
        long now = 1766300000000L;
        RadioRules.BleDevice first = new RadioRules.BleDevice();
        first.address = "C0:00:00:00:00:01";
        first.beacon = RadioRules.beaconOf(iBeacon());
        int home = log.resolvePlace(java.util.Arrays.asList("AA:00:00:00:00:01"));
        log.recordBeacon(first, home, now - 40L * 60000L);
        check("Un posto solo: fermo",
            !RadioRules.TrackerLog.isFollowing(log.get(first.beacon.key())));
        RadioRules.BleDevice later = new RadioRules.BleDevice();
        later.address = "C0:00:00:00:00:99";
        later.beacon = RadioRules.beaconOf(iBeacon());
        int away = log.resolvePlace(java.util.Arrays.asList("BB:00:00:00:00:02"));
        log.recordBeacon(later, away, now);
        check("Due posti, indirizzo cambiato: viaggia",
            RadioRules.TrackerLog.isFollowing(log.get(later.beacon.key())));
        RadioRules.TrackerLog copy = RadioRules.TrackerLog.parse(log.serialize());
        check("Il registro si rilegge",
            RadioRules.TrackerLog.isFollowing(copy.get(later.beacon.key())));
    }

    public static void main(String[] args) {
        testFormats();
        testHostile();
        testTravelling();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
