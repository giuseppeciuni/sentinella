package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Il telefono non sente gli apparecchi collegati al router, ma alcuni trasmettono anche un
 * segnale proprio, Bluetooth o Wi-Fi: se si capisce qual è, si possono localizzare.
 *
 * Un abbinamento sbagliato manda una persona spaventata verso l'oggetto sbagliato: per questo
 * le regole sono poche e strette, gli indirizzi casuali e i nomi generici non abbinano mai, e un
 * abbinamento solo probabile lo si dice.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class SameDevice {

    /** Quanto può distare l'ultimo byte: i punti di accesso e il Bluetooth dello stesso chip. */
    private static final int NEAR_LAST_BYTE = 7;
    /** Un nome uguale vale solo se è abbastanza lungo da non essere un nome di serie. */
    private static final int SAME_NAME_MIN = 8;

    /** Il segnale di un apparecchio di rete. */
    public static class Match {
        /** Segnale da seguire: "wifi:BSSID" oppure "ble:indirizzo". */
        public final String signal;
        /** Falso se è solo probabile: lo si dice a chi cerca. */
        public final boolean sure;

        Match(String signal, boolean sure) {
            this.signal = signal;
            this.sure = sure;
        }
    }

    /** Un segnale sentito, con quello che serve per abbinarlo. */
    private static class Heard {
        final String signal;
        final String address;
        final String name;
        final int rssi;

        Heard(String signal, String address, String name, int rssi) {
            this.signal = signal;
            this.address = address;
            this.name = name;
            this.rssi = rssi;
        }
    }

    private SameDevice() {
    }

    /**
     * Il suo segnale fra quelli sentiti, oppure null. Le liste possono mancare (null). Senza gli
     * altri apparecchi della rete non si abbina per nome uguale: non si saprebbe se è l'unico.
     */
    public static Match find(NetworkScanner.Device device, List<RadioRules.WifiNet> networks,
                             List<RadioRules.BleDevice> devices) {
        return find(device, null, networks, devices);
    }

    /**
     * Come sopra; others sono gli apparecchi della stessa rete, lui compreso, per sapere se il
     * suo nome è solo suo. Le regole, dalla più forte: stesso indirizzo salvo il bit locale e
     * l'ultimo byte; le ultime tre coppie dell'indirizzo nel nome; le ultime due coppie alla fine
     * del nome, oppure lo stesso nome lungo e con una cifra, uno solo da ogni parte (probabili).
     */
    public static Match find(NetworkScanner.Device device,
                             Collection<NetworkScanner.Device> others,
                             List<RadioRules.WifiNet> networks,
                             List<RadioRules.BleDevice> devices) {
        if (device == null || !RadioRules.isMac(device.mac) || RadioRules.isRandomMac(device.mac)) {
            return null;
        }
        List<Heard> heard = heard(networks, devices);
        int[] own = bytes(device.mac);
        Heard best = null;
        int bestGap = NEAR_LAST_BYTE + 1;
        for (Heard one : heard) {
            int gap = addressGap(own, one.address);
            if (gap < bestGap || (gap == bestGap && best != null && one.rssi > best.rssi)) {
                best = one;
                bestGap = gap;
            }
        }
        if (best != null) {
            return new Match(best.signal, true);
        }
        String hex = device.mac.replace(":", "").toUpperCase(Locale.ROOT);
        String three = hex.substring(6);
        for (Heard one : heard) {
            if (letters(one.name).contains(three) && (best == null || one.rssi > best.rssi)) {
                best = one;
            }
        }
        if (best != null) {
            return new Match(best.signal, true);
        }
        Match probable = byTail(hex.substring(8), heard);
        if (probable == null && others != null) {
            probable = bySameName(device, others, heard);
        }
        return probable;
    }

    private static List<Heard> heard(List<RadioRules.WifiNet> networks,
                                     List<RadioRules.BleDevice> devices) {
        List<Heard> heard = new ArrayList<Heard>();
        if (networks != null) {
            for (RadioRules.WifiNet net : networks) {
                heard.add(new Heard("wifi:" + net.bssid, net.bssid, net.ssid, net.rssi));
            }
        }
        if (devices != null) {
            for (RadioRules.BleDevice ble : devices) {
                heard.add(new Heard("ble:" + ble.address, ble.address, ble.name, ble.rssi));
            }
        }
        return heard;
    }

    /**
     * Distanza dell'ultimo byte se i primi cinque sono gli stessi (il bit locale del primo
     * escluso), altrimenti un numero grande.
     */
    private static int addressGap(int[] own, String address) {
        if (!RadioRules.isMac(address)) {
            return Integer.MAX_VALUE;
        }
        int[] other = bytes(address);
        if ((own[0] | 0x02) != (other[0] | 0x02)) {
            return Integer.MAX_VALUE;
        }
        for (int index = 1; index < 5; index++) {
            if (own[index] != other[index]) {
                return Integer.MAX_VALUE;
            }
        }
        return Math.abs(own[5] - other[5]);
    }

    private static int[] bytes(String mac) {
        int[] values = new int[6];
        for (int index = 0; index < 6; index++) {
            values[index] = Integer.parseInt(mac.substring(index * 3, index * 3 + 2), 16);
        }
        return values;
    }

    /** Solo lettere e cifre, in maiuscolo: «ESP_a1:b2» diventa «ESPA1B2». */
    private static String letters(String text) {
        StringBuilder kept = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (Character.isLetterOrDigit(c)) {
                kept.append(Character.toUpperCase(c));
            }
        }
        return kept.toString();
    }

    /**
     * Le ultime due coppie come ultima parola del nome («Shelly-A1B2»): probabile, e solo se un
     * segnale solo le porta. In mezzo a un nome quattro cifre capitano troppo spesso.
     */
    private static Match byTail(String two, List<Heard> heard) {
        Heard found = null;
        for (Heard one : heard) {
            if (lastWord(one.name).equals(two)) {
                if (found != null) {
                    return null;
                }
                found = one;
            }
        }
        if (found == null) {
            return null;
        }
        return new Match(found.signal, false);
    }

    private static String lastWord(String name) {
        int end = name.length();
        while (end > 0 && !Character.isLetterOrDigit(name.charAt(end - 1))) {
            end = end - 1;
        }
        int start = end;
        while (start > 0 && Character.isLetterOrDigit(name.charAt(start - 1))) {
            start = start - 1;
        }
        return name.substring(start, end).toUpperCase(Locale.ROOT);
    }

    /** Stesso nome, lungo e con una cifra, un solo segnale e un solo apparecchio: probabile. */
    private static Match bySameName(NetworkScanner.Device device,
                                    Collection<NetworkScanner.Device> others,
                                    List<Heard> heard) {
        String name = letters(device.getName());
        if (!isDistinctive(name)) {
            return null;
        }
        for (NetworkScanner.Device other : others) {
            if (other != device && !other.ip.equals(device.ip)
                    && letters(other.getName()).equals(name)) {
                return null;
            }
        }
        Heard found = null;
        for (Heard one : heard) {
            if (letters(one.name).equals(name)) {
                if (found != null) {
                    return null;
                }
                found = one;
            }
        }
        if (found == null) {
            return null;
        }
        return new Match(found.signal, false);
    }

    private static boolean isDistinctive(String name) {
        if (name.length() < SAME_NAME_MIN) {
            return false;
        }
        for (int index = 0; index < name.length(); index++) {
            if (Character.isDigit(name.charAt(index))) {
                return true;
            }
        }
        return false;
    }
}
