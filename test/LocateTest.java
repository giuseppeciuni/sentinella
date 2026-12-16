package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudo su PC di «Localizza»: quale segnale è di un apparecchio di rete.
 * Uso: java -cp OUT com.ciunix.sentinella.LocateTest
 */
public class LocateTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testNothing();
        testAddress();
        testName();
        testNeverByChance();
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

    private static void testNothing() {
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.7");
        check("Nessun segnale, nessun apparecchio", null,
            SameDevice.find(device, null, networks, null));
    }

    private static int lastIp = 1;

    private static NetworkScanner.Device device(String mac, String name) {
        lastIp = lastIp + 1;
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1." + lastIp);
        device.mac = mac;
        device.offerName(name, 5);
        return device;
    }

    private static RadioRules.WifiNet net(String bssid, String ssid, int rssi) {
        RadioRules.WifiNet net = new RadioRules.WifiNet();
        net.bssid = bssid;
        net.ssid = ssid;
        net.rssi = rssi;
        return net;
    }

    private static RadioRules.BleDevice ble(String address, String name) {
        RadioRules.BleDevice ble = new RadioRules.BleDevice();
        ble.address = address;
        ble.name = name;
        return ble;
    }

    private static String said(SameDevice.Match match) {
        if (match == null) {
            return "nessuno";
        }
        String how = "probabile";
        if (match.sure) {
            how = "certo";
        }
        return match.signal + " " + how;
    }

    /** Il router e il suo punto di accesso: il caso vero più comune. */
    private static void testAddress() {
        NetworkScanner.Device router = device("A4:91:B1:10:20:30", "");
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        networks.add(net("A4:91:B1:10:20:3F", "Vicini", -40));
        networks.add(net("A4:91:B1:10:20:32", "Casa", -60));
        networks.add(net("A6:91:B1:10:20:34", "Casa ospiti", -50));
        check("Router: l'indirizzo più vicino", "wifi:A4:91:B1:10:20:32 certo",
            said(SameDevice.find(router, null, networks, null)));
        networks.remove(1);
        check("Router: il bit locale non conta", "wifi:A6:91:B1:10:20:34 certo",
            said(SameDevice.find(router, null, networks, null)));
        networks.remove(1);
        check("Ultimo byte lontano 15: non è lui", "nessuno",
            said(SameDevice.find(router, null, networks, null)));
        List<RadioRules.BleDevice> devices = new ArrayList<RadioRules.BleDevice>();
        devices.add(ble("a4:91:b1:10:20:31", ""));
        check("Bluetooth dello stesso chip, in minuscole", "ble:a4:91:b1:10:20:31 certo",
            said(SameDevice.find(router, null, null, devices)));
    }

    private static void testName() {
        NetworkScanner.Device plug = device("C8:2B:96:A1:B2:C3", "");
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        networks.add(net("11:22:33:44:55:66", "ESP_A1B2C3", -70));
        check("Le ultime tre coppie nel nome", "wifi:11:22:33:44:55:66 certo",
            said(SameDevice.find(plug, null, networks, null)));
        List<RadioRules.BleDevice> devices = new ArrayList<RadioRules.BleDevice>();
        devices.add(ble("D0:00:00:00:00:01", "shellyplug-b2c3"));
        check("Le ultime due coppie alla fine: probabile", "ble:D0:00:00:00:00:01 probabile",
            said(SameDevice.find(plug, null, null, devices)));
        devices.add(ble("D0:00:00:00:00:02", "Lampada B2C3"));
        check("Due segnali con le stesse due coppie: nessuno", "nessuno",
            said(SameDevice.find(plug, null, null, devices)));
        NetworkScanner.Device tv = device("C8:2B:96:00:00:07", "Bravia-KD55X");
        List<NetworkScanner.Device> others = new ArrayList<NetworkScanner.Device>();
        others.add(tv);
        devices.clear();
        devices.add(ble("D0:00:00:00:00:03", "BRAVIA KD55X"));
        check("Stesso nome lungo con una cifra: probabile", "ble:D0:00:00:00:00:03 probabile",
            said(SameDevice.find(tv, others, null, devices)));
        check("Senza gli altri apparecchi non abbino per nome", "nessuno",
            said(SameDevice.find(tv, null, null, devices)));
        NetworkScanner.Device twin = device("C8:2B:96:00:00:20", "Bravia-KD55X");
        others.add(twin);
        check("Due apparecchi con lo stesso nome: nessuno", "nessuno",
            said(SameDevice.find(tv, others, null, devices)));
    }

    /** Un abbinamento sbagliato manda una persona spaventata verso l'oggetto sbagliato. */
    private static void testNeverByChance() {
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        networks.add(net("DA:A1:19:00:00:05", "android-a1b2c3", -50));
        check("Indirizzo casuale del telefono in rete: mai", "nessuno",
            said(SameDevice.find(device("DA:A1:19:00:00:01", "android"), null,
                networks, null)));
        NetworkScanner.Device phone = device("3C:28:6D:00:00:01", "Android");
        List<NetworkScanner.Device> others = new ArrayList<NetworkScanner.Device>();
        others.add(phone);
        List<RadioRules.BleDevice> devices = new ArrayList<RadioRules.BleDevice>();
        devices.add(ble("50:00:00:00:00:09", "Android"));
        check("Nome generico uguale: mai", "nessuno",
            said(SameDevice.find(phone, others, null, devices)));
        NetworkScanner.Device cam = device("3C:28:6D:00:20:24", "");
        networks.clear();
        networks.add(net("10:00:00:00:00:01", "Vodafone-2024-Casa", -50));
        check("Quattro cifre in mezzo al nome: mai", "nessuno",
            said(SameDevice.find(cam, null, networks, null)));
    }
}
