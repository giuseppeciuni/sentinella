package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/**
 * Collaudo su PC, senza Android: avvia dispositivi finti su 127.0.0.x (server TCP e UDP)
 * e verifica che vengano trovati e classificati; poi controlla le regole Wi-Fi e Bluetooth,
 * i falsi allarmi, l'annullamento, le reti grandi, il censimento e i conti dei grafici.
 * Va avviato dalla cartella del progetto: legge la chiave e l'elenco dei produttori dell'app.
 * Uso: java -cp OUT com.ciunix.sentinella.ScannerTest [percorso del keystore]
 */
public class ScannerTest {

    /** Decide che cosa risponde un servizio finto. */
    private interface Responder {
        byte[] reply(byte[] request);
    }

    private static int failures = 0;
    private static int passed = 0;
    private static final List<ServerSocket> TCP_SERVERS = new ArrayList<ServerSocket>();
    private static final List<DatagramSocket> UDP_SERVERS = new ArrayList<DatagramSocket>();

    public static void main(String[] args) throws Exception {
        String keystore = "app/sentinella.keystore";
        if (args.length > 0) {
            keystore = args[0];
        }
        testMacAndNames();
        testWifiRules();
        testTrackerRules();
        testTrackerLog();
        testChime();
        testParsers();
        testClassification();
        testSymbols();
        testVendors();
        testAdminPages();
        testCensus();
        testNewcomers();
        testKnownDevices();
        testVideoPorts();
        testChartsAndTimes();
        testHostLists();
        testScan(keystore);
        testExamine(keystore);
        testTrace();
        testQuietNetwork();
        testVerdictTexts();
        testChangedNetwork();
        testClassic();
        testOpenPorts();
        testEnglish();
        testCancellation();
        closeServers();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("Tutti i test superati");
        System.exit(0);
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

    // ---------------------------------------------------------------- regole

    private static void testMacAndNames() {
        check("MAC Hikvision", "Hikvision", RadioRules.cameraVendor("44:19:b6:00:00:01"));
        check("Primo prefisso Hikvision", "Hikvision",
            RadioRules.cameraVendor("00:BC:99:01:01:01"));
        check("Ultimo prefisso Hikvision", "Hikvision",
            RadioRules.cameraVendor("FC:9F:FD:01:01:01"));
        check("MAC Dahua", "Dahua", RadioRules.cameraVendor("3C:EF:8C:00:00:01"));
        check("MAC ignoto", null, RadioRules.cameraVendor("12:34:56:00:00:01"));
        check("MAC malformato", null, RadioRules.cameraVendor("44:19"));
        check("MAC nullo", null, RadioRules.cameraVendor(null));
        check("MAC casuale", true, RadioRules.isRandomMac("DA:A1:19:00:00:01"));
        check("MAC di fabbrica", false, RadioRules.isRandomMac("44:19:B6:00:00:01"));
        check("MAC casuale malformato", false, RadioRules.isRandomMac("zz"));
        check("Nome P2P sospetto", true, RadioRules.suspiciousName("ACCQ-046396-NNMPZ") != null);
        check("Nome V380 sospetto", true, RadioRules.suspiciousName("MV12345678") != null);
        check("Nome ESP32-CAM sospetto", true, RadioRules.suspiciousName("ESP32-CAM-1") != null);
        check("Nome vuoto", null, RadioRules.suspiciousName(""));
        check("Cuffie non sospette", null, RadioRules.suspiciousName("WH-1000XM4"));
    }

    private static RadioRules.WifiNet net(String ssid, String bssid, int rssi,
                                          String capabilities) {
        RadioRules.WifiNet net = new RadioRules.WifiNet();
        net.ssid = ssid;
        net.bssid = bssid;
        net.rssi = rssi;
        net.frequency = 2437;
        net.capabilities = capabilities;
        return net;
    }

    private static void testWifiRules() {
        check("Camera d'albergo non sospetta", null,
            RadioRules.suspiciousNetwork("Hotel Camera 101", "12:34:56:00:00:01"));
        check("Rete domestica non sospetta", null,
            RadioRules.suspiciousNetwork("TIM-12345678", "12:34:56:00:00:01"));
        check("Rete con BSSID Hikvision", true,
            RadioRules.suspiciousNetwork("Casa", "44:19:B6:00:00:01") != null);
        check("Rete IPCAM", true,
            RadioRules.suspiciousNetwork("IPCAM-884422", "12:34:56:00:00:01") != null);
        check("Canale 2437", 6, RadioRules.channel(2437));
        check("Canale 5180", 36, RadioRules.channel(5180));
        check("Canale 6 GHz", 1, RadioRules.channel(5955));
        check("Banda 5 GHz", "5 GHz", RadioRules.band(5180));
        check("WPA3", "WPA3", RadioRules.security("[RSN-SAE-CCMP][ESS]", Lang.IT));
        check("WPA2", "WPA2", RadioRules.security("[WPA2-PSK-CCMP][ESS]", Lang.IT));
        check("Aperta", "Aperta, senza password", RadioRules.security("[ESS]", Lang.IT));
        check("Aperta, in inglese", "Open, no password", RadioRules.security("[ESS]", Lang.EN));
        check("Protezione nulla", 0, RadioRules.securityRank(null));

        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        networks.add(net("Hotel Roma", "10:00:00:00:00:01", -50, "[WPA2-PSK-CCMP][ESS]"));
        networks.add(net("Hotel Roma", "10:00:00:00:00:02", -40, "[ESS]"));
        networks.add(net("Bar Sport", "10:00:00:00:00:03", -30, "[ESS]"));
        networks.add(net("Bar Sport", "10:00:00:00:00:04", -35, "[ESS]"));
        networks.add(net("Camera 12", "10:00:00:00:00:05", -20, "[WPA2-PSK-CCMP][ESS]"));
        networks.add(net("HDWiFiCam-1234", "10:00:00:00:00:06", -80, "[ESS]"));
        networks.add(net("", "10:00:00:00:00:07", -45, "[ESS]"));
        networks.add(net("Casa", "10:00:00:00:00:08", -45, "[RSN-SAE-CCMP][ESS]"));
        networks.add(net("Casa", "10:00:00:00:00:09", -46, "[WPA2-PSK-CCMP][ESS]"));
        RadioRules.analyzeNetworks(networks);
        int twins = 0;
        int cameras = 0;
        String twinBssid = "";
        for (RadioRules.WifiNet net : networks) {
            if (net.twinReason != null) {
                twins = twins + 1;
                twinBssid = net.bssid;
            }
            if (net.cameraReason != null) {
                cameras = cameras + 1;
            }
        }
        check("Una sola rete gemella", 1, twins);
        check("La gemella è quella aperta", "10:00:00:00:00:02", twinBssid);
        check("Una sola rete telecamera", 1, cameras);
        check("Sospette in cima, la più forte prima", "10:00:00:00:00:02", networks.get(0).bssid);
        check("Seconda sospetta", "10:00:00:00:00:06", networks.get(1).bssid);
        check("Poi per segnale", "10:00:00:00:00:05", networks.get(2).bssid);
        check("Vicinanza forte", "molto vicino (a pochi passi)", RadioRules.nearness(-40, Lang.IT));
        check("Vicinanza debole", "lontano", RadioRules.nearness(-95, Lang.IT));
        check("Vicinanza debole, in inglese", "far away", RadioRules.nearness(-95, Lang.EN));
    }

    private static byte[] apple(int length, int status) {
        byte[] data = new byte[2 + length];
        data[0] = 0x12;
        data[1] = (byte) length;
        data[2] = (byte) status;
        return data;
    }

    private static String tracker(byte[] appleData, int serviceId, byte[] data) {
        Map<Integer, byte[]> serviceData = new HashMap<Integer, byte[]>();
        Set<Integer> serviceIds = new HashSet<Integer>();
        if (serviceId != 0) {
            if (data != null) {
                serviceData.put(serviceId, data);
            } else {
                serviceIds.add(serviceId);
            }
        }
        RadioRules.Tracker found = RadioRules.classifyTracker(appleData, serviceData, serviceIds);
        if (found == null) {
            return null;
        }
        return found.type + " " + found.state;
    }

    private static void testTrackerRules() {
        check("AirTag separato", "AirTag SEPARATED", tracker(apple(0x19, 0x10), 0, null));
        check("AirTag vicino al proprietario", "AirTag NEAR_OWNER",
            tracker(apple(0x02, 0x10), 0, null));
        check("iPhone ignorato", null, tracker(apple(0x19, 0x00), 0, null));
        check("Accessorio Dov'è", "Accessorio della rete Apple Dov'è SEPARATED",
            tracker(apple(0x19, 0x20), 0, null));
        check("AirPods", "AirPods NEAR_OWNER", tracker(apple(0x02, 0x30), 0, null));
        // Un altro messaggio Apple prima di quello Dov'è
        byte[] mixed = {0x10, 0x02, 0x01, 0x02, 0x12, 0x19, 0x10, 0, 0};
        check("AirTag dopo un altro messaggio", "AirTag SEPARATED", tracker(mixed, 0, null));
        check("Messaggio Apple diverso", null,
            tracker(new byte[] {0x10, 0x02, 0x01, 0x02}, 0, null));
        check("Messaggio Apple troncato", null, tracker(new byte[] {0x12}, 0, null));
        check("Google separato", "Tracker Google Find Hub SEPARATED",
            tracker(null, 0xFEAA, new byte[] {0x41, 1}));
        check("Google normale", "Tracker Google Find Hub UNKNOWN",
            tracker(null, 0xFEAA, new byte[] {0x40, 1}));
        check("Beacon Eddystone ignorato", null, tracker(null, 0xFEAA, new byte[] {0x10, 1}));
        check("DULT Apple separato", "Tracker della rete Apple SEPARATED",
            tracker(null, 0xFCB2, new byte[] {1, 0}));
        check("DULT Google vicino", "Tracker della rete Google NEAR_OWNER",
            tracker(null, 0xFCB2, new byte[] {2, 1}));
        check("SmartTag", "Samsung SmartTag UNKNOWN", tracker(null, 0xFD5A, new byte[] {1}));
        check("Tile FEED", "Tile UNKNOWN", tracker(null, 0xFEED, null));
        check("Tile FEEC", "Tile UNKNOWN", tracker(null, 0xFEEC, null));
        check("Chipolo", "Chipolo UNKNOWN", tracker(null, 0xFE33, null));
        check("Pebblebee", "Pebblebee UNKNOWN", tracker(null, 0xFA25, null));
        check("Servizio qualunque", null, tracker(null, 0x180F, null));
        RadioRules.BleDevice named = RadioRules.classifyBle("AA:BB:CC:00:00:01", "LookCam_77",
            -60, null, new HashMap<Integer, byte[]>(), new HashSet<Integer>());
        check("Nome Bluetooth sospetto", true, named.nameReason != null);
        RadioRules.BleDevice plain = RadioRules.classifyBle("AA:BB:CC:00:00:02", null,
            -60, null, new HashMap<Integer, byte[]>(), new HashSet<Integer>());
        check("Bluetooth senza nome non sospetto", "null/null",
            plain.nameReason + "/" + plain.tracker);
    }

    private static RadioRules.BleDevice airTag(String address, RadioRules.OwnerState state) {
        int length = 0x02;
        if (state == RadioRules.OwnerState.SEPARATED) {
            length = 0x19;
        }
        return RadioRules.classifyBle(address, "", -50, apple(length, 0x10),
            new HashMap<Integer, byte[]>(), new HashSet<Integer>());
    }

    private static void testTrackerLog() {
        long minute = 60000L;
        RadioRules.TrackerLog log = new RadioRules.TrackerLog();
        RadioRules.BleDevice tag = airTag("AA:00:00:00:00:01", RadioRules.OwnerState.SEPARATED);
        int home = log.resolvePlace(Arrays.asList("a1", "a2", "a3"));
        RadioRules.Sighting sighting = log.record(tag, home, 0);
        check("Appena visto: non segue", false, RadioRules.TrackerLog.isFollowing(sighting));
        check("Stesso luogo, rete in comune", home, log.resolvePlace(Arrays.asList("A3", "a9")));
        sighting = log.record(tag, home, 40 * minute);
        check("Stesso luogo a lungo: non segue", false,
            RadioRules.TrackerLog.isFollowing(sighting));
        check("Stesso luogo a lungo: resta vicino", true,
            RadioRules.TrackerLog.isLingering(sighting));
        int office = log.resolvePlace(Arrays.asList("b1", "b2"));
        check("Reti tutte diverse: luogo nuovo", true, office != home);
        sighting = log.record(tag, office, 45 * minute);
        check("Due luoghi a distanza di tempo: segue", true,
            RadioRules.TrackerLog.isFollowing(sighting));
        check("Ritorno al primo luogo", home, log.resolvePlace(Arrays.asList("a2")));

        RadioRules.BleDevice quick = airTag("AA:00:00:00:00:02", RadioRules.OwnerState.SEPARATED);
        log.record(quick, home, 50 * minute);
        sighting = log.record(quick, office, 52 * minute);
        check("Due luoghi in due minuti: non basta", false,
            RadioRules.TrackerLog.isFollowing(sighting));

        int before = log.resolvePlace(new ArrayList<String>());
        check("Senza reti il luogo non cambia", home, before);
        int moved = log.markMoved();
        check("Spostamento dichiarato: luogo nuovo", true, moved != home && moved != office);
        check("Senza reti resta il luogo dichiarato", moved,
            log.resolvePlace(new ArrayList<String>()));
        check("Il luogo dichiarato prende le reti viste", moved,
            log.resolvePlace(Arrays.asList("c1")));
        check("E poi le riconosce", moved, log.resolvePlace(Arrays.asList("c1", "c2")));
        int declared = log.markMoved();
        check("Luogo dichiarato con una rete che viaggia con l'utente: resta nuovo", declared,
            log.resolvePlace(Arrays.asList("c1", "d1")));
        check("E resta quello anche al controllo successivo", declared,
            log.resolvePlace(Arrays.asList("c1", "d1")));

        RadioRules.BleDevice near = airTag("AA:00:00:00:00:03", RadioRules.OwnerState.NEAR_OWNER);
        log.record(near, home, 0);
        sighting = log.record(near, home, 90 * minute);
        check("Tracker col proprietario: non 'resta vicino'", false,
            RadioRules.TrackerLog.isLingering(sighting));

        RadioRules.TrackerLog copy = RadioRules.TrackerLog.parse(log.serialize());
        check("Registro salvato e riletto", log.serialize(), copy.serialize());
        check("Dopo la rilettura segue ancora", true,
            RadioRules.TrackerLog.isFollowing(copy.get("AA:00:00:00:00:01")));
        check("Dopo la rilettura i luoghi restano", office, copy.resolvePlace(Arrays.asList("b2")));
        check("Registro rovinato non blocca", 0,
            RadioRules.TrackerLog.parse("S|x|y\nP|zz|a\nqualcosa\n\nN|a|b").all().size());
        check("Registro nullo", 0, RadioRules.TrackerLog.parse(null).all().size());
        copy.prune(50 * 60 * minute);
        check("Avvistamenti vecchi eliminati", 0, copy.all().size());
        RadioRules.BleDevice notTracker = RadioRules.classifyBle("AA:00:00:00:00:09", "x", -50,
            null, new HashMap<Integer, byte[]>(), new HashSet<Integer>());
        check("Un dispositivo qualunque non entra nel registro", null,
            log.record(notTracker, home, 0));
    }

    private static void testChime() {
        Chime.Function dult = Chime.Function.DULT;
        Chime.Function findMy = Chime.Function.FIND_MY;
        Chime.Function airTag = Chime.Function.AIRTAG;
        List<java.util.UUID> all = Arrays.asList(java.util.UUID.randomUUID(), findMy.service,
            airTag.service, dult.service);
        check("Suono: ordine per un AirTag, solo fra i servizi trovati", "[AIRTAG, DULT, FIND_MY] "
            + "[FIND_MY, AIRTAG]",
            Chime.functions(new RadioRules.Tracker("AirTag", RadioRules.OwnerState.SEPARATED),
                all) + " " + Chime.functions(new RadioRules.Tracker("Tracker",
                RadioRules.OwnerState.SEPARATED), Arrays.asList(airTag.service, findMy.service)));
        check("Suono: sì, già in corso, no, non capito, troncata",
            "RINGING RINGING REFUSED MISUNDERSTOOD UNCLEAR",
            Chime.read(dult, new byte[] {2, 3, 0, 3, 0, 0}) + " "
            + Chime.read(dult, new byte[] {2, 3, 0, 3, 1, 0}) + " "
            + Chime.read(dult, new byte[] {2, 3, 0, 3, (byte) 0xFF, (byte) 0xFF}) + " "
            + Chime.read(dult, new byte[] {2, 3, 0, 3, 4, 0}) + " "
            + Chime.read(dult, new byte[] {2, 3, 0, 3}));
        check("Suono: fine, stop, byte in più di FD44, nessun ascolto per l'AirTag",
            "FINISHED HUSHED RINGING FINISHED UNCLEAR",
            Chime.read(dult, new byte[] {3, 3}) + " "
            + Chime.read(dult, new byte[] {2, 3, 1, 3, 1, 0}) + " "
            + Chime.read(findMy, new byte[] {1, 2, 3, 0, 3, 0, 0}) + " "
            + Chime.read(findMy, new byte[] {3, 3}) + " "
            + Chime.read(airTag, new byte[] {2, 3, 0, 3, 0, 0}));
        String offers = "";
        String[] types = {"AirTag SEPARATED", "AirTag NEAR_OWNER",
            "Tracker Google Find Hub UNKNOWN", "Samsung SmartTag UNKNOWN", "Tile UNKNOWN",
            "Chipolo UNKNOWN", "Pebblebee UNKNOWN"};
        for (String type : types) {
            int cut = type.lastIndexOf(' ');
            offers = offers + Chime.offer(new RadioRules.Tracker(type.substring(0, cut),
                RadioRules.OwnerState.valueOf(type.substring(cut + 1)))) + " ";
        }
        check("Suono: a chi proporlo", "YES NO MAYBE NO NO NO NO", offers.trim());
        check("Suono: SmartTag e Tile, la via del produttore", true,
            Chime.whyNot(new RadioRules.Tracker("Samsung SmartTag", RadioRules.OwnerState.UNKNOWN),
                Lang.IT).contains("SmartThings")
            && Chime.whyNot(new RadioRules.Tracker("Tile", RadioRules.OwnerState.UNKNOWN),
                Lang.EN).contains("Scan and Secure"));
    }

    // ---------------------------------------------------------------- lettori

    private static void writeName(ByteArrayOutputStream out, String name) {
        for (String label : name.split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.UTF_8);
            out.write(bytes.length);
            out.write(bytes, 0, bytes.length);
        }
        out.write(0);
    }

    /** Risposta mDNS con un record PTR; la destinazione usa un puntatore di compressione. */
    private static byte[] mdnsAnswer(String service, String instance, String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = {0, 0, (byte) 0x84, 0, 0, 0, 0, 1, 0, 0, 0, 1};
        out.write(header, 0, header.length);
        writeName(out, service + ".local");
        byte[] instanceBytes = instance.getBytes(StandardCharsets.UTF_8);
        int size = 1 + instanceBytes.length + 2;
        byte[] fixed = {0, 12, 0, 1, 0, 0, 0, 120, 0, (byte) size};
        out.write(fixed, 0, fixed.length);
        out.write(instanceBytes.length);
        out.write(instanceBytes, 0, instanceBytes.length);
        // Puntatore al nome del servizio, che comincia al byte 12
        out.write(0xC0);
        out.write(12);
        // Record TXT aggiuntivo, intestato al servizio tramite puntatore
        byte[] txt = text.getBytes(StandardCharsets.UTF_8);
        out.write(0xC0);
        out.write(12);
        byte[] txtFixed = {0, 16, 0, 1, 0, 0, 0, 120, 0, (byte) (txt.length + 1)};
        out.write(txtFixed, 0, txtFixed.length);
        out.write(txt.length);
        out.write(txt, 0, txt.length);
        return out.toByteArray();
    }

    private static NetworkScanner.Device udpDevice(byte[] reply) {
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.50");
        NetworkScanner.readUdpReply(device, reply);
        return device;
    }

    private static String kindAndLevel(NetworkScanner.Device device) {
        return device.getKind() + " " + device.getLevel();
    }

    private static void testParsers() {
        Map<String, String> macs = new HashMap<String, String>();
        NetworkScanner.parseNeighbour("192.168.1.1 dev wlan0 lladdr aa:bb:cc:dd:ee:ff REACHABLE",
            macs);
        NetworkScanner.parseNeighbour("192.168.1.9 dev wlan0  FAILED", macs);
        NetworkScanner.parseNeighbour("192.168.1.8 dev wlan0 INCOMPLETE", macs);
        NetworkScanner.parseNeighbour("fe80::1 dev wlan0 lladdr aa:bb:cc:dd:ee:01 router STALE",
            macs);
        NetworkScanner.parseNeighbour("192.168.1.7 dev wlan0 lladdr 00:00:00:00:00:00 STALE", macs);
        NetworkScanner.parseNeighbour("192.168.1.6 dev wlan0 lladdr", macs);
        NetworkScanner.parseNeighbour("", macs);
        check("Tabella dei vicini", "{192.168.1.1=AA:BB:CC:DD:EE:FF}", macs);

        Map<String, String> table = new HashMap<String, String>();
        table.put("192.168.1.1", "AA:BB:CC:00:00:01");
        table.put("192.168.1.20", "aa:bb:cc:00:00:01");
        table.put("192.168.1.21", "AA:BB:CC:00:00:02");
        table.put("192.168.1.22", "AA:BB:CC:00:00:02");
        table.put("10.9.9.9", "AA:BB:CC:00:00:01");
        Set<String> hostSet = new HashSet<String>(Arrays.asList("192.168.1.1", "192.168.1.20",
            "192.168.1.21", "192.168.1.22"));
        check("MAC del router condiviso", "[192.168.1.20]",
            NetworkScanner.sharedGatewayMac(table, "192.168.1.1", hostSet));
        check("Router senza MAC noto", "[]",
            NetworkScanner.sharedGatewayMac(table, "192.168.1.254", hostSet));

        check("Risposta PPPP 0x41", "CAMERA ALERT",
            kindAndLevel(udpDevice(new byte[] {(byte) 0xF1, 0x41, 0, 0x14, 1, 2})));
        check("Risposta PPPP 0x42", "CAMERA ALERT",
            kindAndLevel(udpDevice(new byte[] {(byte) 0xF1, 0x42, 0, 0})));
        check("Eco della richiesta PPPP ignorata", "UNKNOWN NONE",
            kindAndLevel(udpDevice(new byte[] {(byte) 0xF1, 0x30, 0, 0})));
        check("Pacchetto PPPP troppo corto", "UNKNOWN NONE",
            kindAndLevel(udpDevice(new byte[] {(byte) 0xF1, 0x41})));

        NetworkScanner.Device cast = udpDevice(
            mdnsAnswer("_googlecast._tcp", "Salotto", "md=Speaker"));
        check("mDNS Google Cast", "MICROPHONE WARN", kindAndLevel(cast));
        check("mDNS nome dell'apparecchio", "Salotto", cast.getName());
        check("mDNS HomePod", "MICROPHONE WARN", kindAndLevel(udpDevice(
            mdnsAnswer("_airplay._tcp", "Cucina", "model=AudioAccessory5,1"))));
        check("mDNS Mac con AirPlay: computer", "ORDINARY NONE", kindAndLevel(udpDevice(
            mdnsAnswer("_airplay._tcp", "Mac di Anna", "model=Mac14,2"))));
        check("mDNS telecamera Axis", "CAMERA ALERT", kindAndLevel(udpDevice(
            mdnsAnswer("_axis-video._tcp", "AXIS M1065", "x=1"))));
        check("mDNS _rtsp da solo: da verificare", "CAMERA WARN", kindAndLevel(udpDevice(
            mdnsAnswer("_rtsp._tcp", "Stream", "x=1"))));
        NetworkScanner.Device room = udpDevice(
            mdnsAnswer("_ipp._tcp", "Stampante Camera 12", "x=1"));
        check("mDNS stampante 'Camera 12' non è una telecamera", "ORDINARY NONE",
            kindAndLevel(room));
        check("mDNS servizio sconosciuto: non identificato", "UNKNOWN NONE", kindAndLevel(udpDevice(
            mdnsAnswer("_strano._tcp", "Coso", "x=1"))));
        check("DNS: nomi letti con compressione",
            "[_googlecast._tcp.local, Salotto._googlecast._tcp.local]",
            NetworkScanner.parseDnsNames(mdnsAnswer("_googlecast._tcp", "Salotto", "a=b")));
        byte[] loop = {0, 0, (byte) 0x84, 0, 0, 0, 0, 1, 0, 0, 0, 0, (byte) 0xC0, 12, 0, 12, 0, 1};
        check("DNS: puntatore circolare non blocca", "[]", NetworkScanner.parseDnsNames(loop));

        // Pacchetti casuali: nessuna eccezione deve uscire dai lettori
        Random random = new Random(42);
        boolean survived = true;
        try {
            for (int round = 0; round < 3000; round++) {
                byte[] noise = new byte[random.nextInt(120)];
                random.nextBytes(noise);
                if (round % 3 == 0 && noise.length > 3) {
                    noise[2] = (byte) 0x84;
                }
                NetworkScanner.Device device = udpDevice(noise);
                NetworkScanner.readMdnsReply(device, noise, "");
                NetworkScanner.parseDnsNames(noise);
            }
        } catch (RuntimeException error) {
            survived = false;
            System.out.println("     eccezione: " + error);
        }
        check("Pacchetti casuali senza eccezioni", true, survived);
        check("Testi ripuliti", "ab c", NetworkScanner.clean("ab\u0000c\r\n", 10));
        check("Testi accorciati", "abc", NetworkScanner.clean("abcdef", 3));
    }

    private static NetworkScanner.Device withPorts(int... ports) {
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.60");
        for (int port : ports) {
            device.addPort(port);
        }
        NetworkScanner.applyPortHints(device);
        return device;
    }

    private static NetworkScanner.Device http(String reply) {
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.61");
        NetworkScanner.readHttpReply(device, reply);
        return device;
    }

    private static void testClassification() {
        check("Nessuna porta: non identificato", "UNKNOWN NONE", kindAndLevel(withPorts()));
        check("Solo web: non identificato", "UNKNOWN NONE", kindAndLevel(withPorts(80, 443)));
        check("Solo 8000: non è una telecamera", "UNKNOWN NONE", kindAndLevel(withPorts(8000)));
        check("Tre porte deboli non fanno un avviso", "UNKNOWN NONE",
            kindAndLevel(withPorts(8000, 9000, 8899, 8554)));
        check("Punteggio delle porte deboli limitato", 20,
            withPorts(8000, 9000, 8899, 8554).getCameraScore());
        check("Solo 554: da verificare, non confermata", "CAMERA WARN",
            kindAndLevel(withPorts(554)));
        check("Titolo con una sola porta", "Possibile telecamera, da verificare",
            withPorts(554).getTitle());
        check("Solo 37777: da verificare", "CAMERA WARN", kindAndLevel(withPorts(37777)));
        check("554 e 37777 insieme: probabile", "CAMERA ALERT",
            kindAndLevel(withPorts(554, 37777)));
        check("Google Cast", "MICROPHONE WARN", kindAndLevel(withPorts(8009)));
        check("Sonos", "MICROPHONE WARN", kindAndLevel(withPorts(1400)));
        check("Tuya", "SMART WARN", kindAndLevel(withPorts(6668)));
        check("Telnet", "REMOTE WARN", kindAndLevel(withPorts(23)));
        check("Desktop remoto", "REMOTE WARN", kindAndLevel(withPorts(3389)));
        check("Solo SSH: non identificato", "UNKNOWN NONE", kindAndLevel(withPorts(22)));
        NetworkScanner.Device router = withPorts(80, 22);
        router.gateway = true;
        check("Router", "ROUTER NONE", kindAndLevel(router));
        NetworkScanner.Device cameraRouter = withPorts(80, 554, 34567);
        cameraRouter.gateway = true;
        check("Rete creata da una telecamera: il 'router' è la telecamera", "CAMERA ALERT",
            kindAndLevel(cameraRouter));

        check("Server Hikvision", "CAMERA ALERT", kindAndLevel(http(
            "HTTP/1.1 200 OK\r\nServer: App-webs/\r\n\r\n<html><title>index</title></html>")));
        check("Titolo d'albergo con 'Camera'", "UNKNOWN NONE", kindAndLevel(http(
            "HTTP/1.1 200 OK\r\nServer: nginx\r\n\r\n<title>Hotel Miramare - Camera 101</title>")));
        check("Pagina che cita 'camera' e 'telecamera' in italiano", "UNKNOWN NONE",
            kindAndLevel(http("HTTP/1.1 200 OK\r\n\r\n<title>Benvenuti</title>"
                + "La tua camera non ha telecamere.")));
        check("Parola solo nel testo della pagina: da verificare", "CAMERA WARN", kindAndLevel(http(
            "HTTP/1.1 200 OK\r\n\r\n<title>Router</title>"
            + "<p>Add an IP camera to your network</p>")));
        check("Risposta non HTTP ignorata", "UNKNOWN NONE", kindAndLevel(http("hikvision")));
        check("Titolo usato come nome", "Hotel Miramare - Camera 101", http(
            "HTTP/1.1 200 OK\r\n\r\n<TITLE>Hotel Miramare - Camera 101</TITLE>").getName());

        NetworkScanner.Device telnet = new NetworkScanner.Device("192.168.1.62");
        NetworkScanner.readBanner(telnet, 23, "Welcome to Dahua DVR\r\nlogin: ");
        check("Messaggio Telnet di un registratore", "CAMERA ALERT", kindAndLevel(telnet));
        NetworkScanner.Device vnc = new NetworkScanner.Device("192.168.1.63");
        NetworkScanner.readBanner(vnc, 5900, "RFB 003.008\n");
        check("Messaggio VNC", "REMOTE WARN", kindAndLevel(vnc));

        NetworkScanner.Device tv = new NetworkScanner.Device("192.168.1.64");
        NetworkScanner.readUpnpDescription(tv, "HTTP/1.1 200 OK\r\n\r\n<root><device>"
            + "<deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>"
            + "<friendlyName>TV Camera da letto</friendlyName>"
            + "<manufacturer>ACME</manufacturer><modelName>X1</modelName></device></root>");
        check("TV UPnP chiamata 'Camera da letto'", "MICROPHONE WARN", kindAndLevel(tv));
        check("Nome dalla scheda UPnP", "TV Camera da letto", tv.getName());
    }

    // ---------------------------------------------------------------- simboli e produttori

    private static Symbol symbolOfName(String name) {
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.65");
        NetworkScanner.classifyName(device, name);
        return device.getSymbol();
    }

    /** Risposta NetBIOS con due nomi: quello del gruppo di lavoro e quello del computer. */
    private static byte[] netbiosAnswer(String group, String computer) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = {0x53, 0x4E, (byte) 0x84, 0, 0, 0, 0, 1, 0, 0, 0, 0};
        out.write(header, 0, header.length);
        byte[] question = ascii(" CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        out.write(question, 0, question.length);
        // Fine del nome, tipo 0x21, classe, durata, lunghezza, quanti nomi seguono
        byte[] fixed = {0, 0, 0x21, 0, 1, 0, 0, 0, 0, 0, 37, 2};
        out.write(fixed, 0, fixed.length);
        byte[] first = ascii(String.format("%-15s", group));
        out.write(first, 0, first.length);
        byte[] groupFlags = {0, (byte) 0x84, 0};
        out.write(groupFlags, 0, groupFlags.length);
        byte[] second = ascii(String.format("%-15s", computer));
        out.write(second, 0, second.length);
        byte[] computerFlags = {0, 0x04, 0};
        out.write(computerFlags, 0, computerFlags.length);
        return out.toByteArray();
    }

    private static void testSymbols() {
        check("Simbolo di una telecamera P2P", Symbol.MINI_CAMERA,
            udpDevice(new byte[] {(byte) 0xF1, 0x41, 0, 0}).getSymbol());
        check("Simbolo di «iPhone di Anna»", Symbol.PHONE, symbolOfName("iPhone di Anna"));
        check("«Galaxy Watch» è un orologio, non un telefono", Symbol.WATCH,
            symbolOfName("Galaxy Watch"));
        NetworkScanner.Device homeKit = udpDevice(mdnsAnswer("_hap._tcp", "Ingresso", "ci=17"));
        check("Categoria HomeKit 17: telecamera", "CAMERA ALERT CAMERA",
            kindAndLevel(homeKit) + " " + homeKit.getSymbol());
        NetworkScanner.Device computer = udpDevice(netbiosAnswer("WORKGROUP", "PC-ANNA"));
        check("Nome letto via NetBIOS, non quello del gruppo", "PC-ANNA COMPUTER",
            computer.getName() + " " + computer.getSymbol());
    }

    private static void testVendors() throws Exception {
        // Prefisso che sta solo nell'elenco dell'app: la tabella di RadioRules non lo conosce
        String camera = "24:B1:05:00:00:01";
        String random = "DA:A1:19:00:00:01";
        Map<String, Vendors.Maker> makers;
        try (Reader reader = Files.newBufferedReader(
                Paths.get("app/src/main/assets/vendors.txt"), StandardCharsets.UTF_8)) {
            makers = Vendors.find(Arrays.asList(camera, random), reader);
        }
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.66");
        NetworkScanner.applyMac(device, camera, makers.get(camera));
        check("Elenco dei produttori: un MAC Hikvision è una telecamera", "Hikvision CAMERA ALERT",
            device.vendor + " " + kindAndLevel(device));
        check("Elenco dei produttori: un MAC casuale non è di nessuno", null, makers.get(random));
    }

    private static void testAdminPages() {
        check("Pagina utilizzabile con 200 e 401, non con 404", "true true false",
            NetworkScanner.isUsablePage("HTTP/1.1 200 OK\r\n\r\n") + " "
            + NetworkScanner.isUsablePage("HTTP/1.0 401 Unauthorized\r\n\r\n") + " "
            + NetworkScanner.isUsablePage("HTTP/1.1 404 Not Found\r\n\r\n"));
        check("Pagina dichiarata dall'apparecchio", "http://192.168.1.9:8080/admin/",
            NetworkScanner.presentationUrl("192.168.1.9", 8080,
                "<presentationURL>/admin/</presentationURL>"));
        check("Pagina dichiarata su un altro sito: rifiutata", "",
            NetworkScanner.presentationUrl("192.168.1.9", 80,
                "<presentationURL>http://192.168.1.9.example.com/</presentationURL>"));
    }

    // ---------------------------------------------------------------- censimento

    private static final long START = 1765800000000L;
    private static final long MINUTE = 60000L;
    private static final String TV = "10:00:00:00:00:20";
    private static final String PHONE = "10:00:00:00:00:30";

    private static NetworkScanner.Device device(String ip, String mac) {
        NetworkScanner.Device device = new NetworkScanner.Device(ip);
        device.mac = mac;
        return device;
    }

    private static NetworkScanner.Device tv() {
        return device("192.168.1.20", TV);
    }

    private static NetworkScanner.Device phone() {
        return device("192.168.1.30", PHONE);
    }

    /** Esito finto di un controllo: il router più i dispositivi indicati. */
    private static NetworkScanner.Result present(NetworkScanner.Device... devices) {
        NetworkScanner.Result scan = fakeScan(true);
        scan.devices.addAll(Arrays.asList(devices));
        for (int last = 1; last < 255; last++) {
            scan.covered.add("192.168.1." + last);
        }
        return scan;
    }

    private static Census.Net visit(Census census, long minute, NetworkScanner.Result scan) {
        return census.record("Casa | mare", "192.168.1.1", scan, true, START + minute * MINUTE);
    }

    /** Come si è mosso un dispositivo: "entrate 1, uscite 0, ONLINE". */
    private static String moves(Census census, Census.Net net, String mac) {
        Census.Entry entry = census.entry(net, "mac:" + mac);
        return "entrate " + entry.arrivals + ", uscite " + entry.departures + ", "
            + census.stateOf(net, entry);
    }

    private static void testCensus() {
        System.out.println();
        Census census = new Census();
        Census.Net net = visit(census, 0, present(tv(), phone()));
        check("Censimento: chi c'è al primo controllo non è entrato",
            "entrate 0, uscite 0, ONLINE", moves(census, net, PHONE));
        visit(census, 10, present(tv()));
        check("Censimento: un controllo a vuoto non è un'uscita",
            "entrate 0, uscite 0, QUIET", moves(census, net, PHONE));
        visit(census, 20, present(tv()));
        check("Censimento: due controlli a vuoto sono un'uscita",
            "entrate 0, uscite 1, OFFLINE", moves(census, net, PHONE));
        visit(census, 30, present(tv(), phone()));
        check("Censimento: rientro contato",
            "entrate 1, uscite 1, ONLINE", moves(census, net, PHONE));

        // Due volte ciascuno: se contassero, il telefono risulterebbe uscito
        for (int minute = 35; minute <= 40; minute = minute + 5) {
            NetworkScanner.Result stopped = present(tv());
            stopped.cancelled = true;
            visit(census, minute, stopped);
        }
        check("Censimento: un controllo annullato non conta",
            "entrate 1, uscite 1, ONLINE", moves(census, net, PHONE));
        visit(census, 45, present());
        visit(census, 50, present());
        check("Censimento: se non risponde più nessuno il controllo non conta",
            "entrate 1, uscite 1, ONLINE", moves(census, net, PHONE));

        // Cinque ore senza controlli; poi il telefono salta una risposta e torna a rispondere
        visit(census, 330, present(tv()));
        String silent = moves(census, net, PHONE);
        visit(census, 340, present(tv(), phone()));
        check("Censimento: in un buco non si inventano entrate né uscite",
            "entrate 1, uscite 1, OFFLINE; entrate 1, uscite 1, ONLINE; "
            + "entrate 0, uscite 0, ONLINE",
            silent + "; " + moves(census, net, PHONE) + "; " + moves(census, net, TV));
        StringBuilder strip = new StringBuilder();
        for (Census.Stretch stretch : census.timeline(net, census.entry(net, "mac:" + TV), START,
                START + 340 * MINUTE)) {
            strip.append(stretch.presence).append(' ')
                .append((stretch.to - stretch.from) / MINUTE).append(' ');
        }
        check("Censimento: il buco si vede nella striscia", "PRESENT 30 UNWATCHED 300 PRESENT 10 ",
            strip);

        // Altro buco, e questa volta il telefono non c'è più: quando è uscito non si sa
        visit(census, 640, present(tv()));
        visit(census, 650, present(tv()));
        check("Censimento: sparito in un buco, assente ma senza un'uscita inventata",
            "entrate 1, uscite 1, OFFLINE", moves(census, net, PHONE));
        StringBuilder moves = new StringBuilder();
        for (Census.Event event : census.events(net, START)) {
            moves.append(event.arrival).append(' ').append((event.time - START) / MINUTE)
                .append(' ');
        }
        check("Censimento: solo i movimenti visti, il più recente per primo", "true 30 false 0 ",
            moves);

        census.setKnown("mac:" + PHONE, "Tablet | sala\ndi Anna", Symbol.PHONE);
        Census copy = Census.parse(census.serialize());
        check("Censimento: nomi difficili salvati e riletti", "Tablet | sala di Anna PHONE",
            knownAs(copy, "mac:" + PHONE));
        check("Censimento: salvato e riletto senza perdite", census.serialize(), copy.serialize());
    }

    /** Chiavi dei dispositivi nuovi dell'ultimo controllo, se è avvenuto da from in poi. */
    private static String newcomers(Census census, Census.Net net, long from) {
        StringBuilder keys = new StringBuilder();
        for (Census.Entry entry : census.newcomers(net, from)) {
            keys.append(entry.key).append(' ');
        }
        return keys.toString().trim();
    }

    private static void testNewcomers() {
        System.out.println();
        Census census = new Census();
        Census.Net net = visit(census, 0, present(tv()));
        check("Nuovi: al primo controllo nessuno", "", newcomers(census, net, START));
        visit(census, 10, present(tv(), phone()));
        check("Nuovi: al secondo solo chi è appena entrato", "mac:" + PHONE,
            newcomers(census, net, START + 10 * MINUTE));

        // Un giro annullato, e poi uno sordo, non registrano nessuno: niente nomi ripetuti
        NetworkScanner.Device camera = device("192.168.1.64", "10:00:00:00:00:64");
        NetworkScanner.Result stopped = present(tv(), phone(), camera);
        stopped.cancelled = true;
        visit(census, 20, stopped);
        String cancelled = newcomers(census, net, START + 20 * MINUTE);
        visit(census, 25, present());
        check("Nuovi: nulla da un giro annullato o sordo", "; ",
            cancelled + "; " + newcomers(census, net, START + 25 * MINUTE));

        census.setKnown("mac:10:00:00:00:00:77", "Portatile", Symbol.COMPUTER);
        visit(census, 30, present(tv(), phone(), camera, device("192.168.1.77",
            "10:00:00:00:00:77")));
        check("Nuovi: chi conosco resta fuori", "mac:10:00:00:00:00:64",
            newcomers(census, net, START + 30 * MINUTE));
    }

    private static void testVideoPorts() {
        NetworkScanner.Device camera = device("192.168.1.64", "");
        String none = String.valueOf(camera.getVideoPort());
        camera.addPort(80);
        camera.addPort(8554);
        String other = String.valueOf(camera.getVideoPort());
        camera.addPort(554);
        check("Porta del video: quella normale, oppure quella che ho trovato aperta",
            "554 8554 554", none + " " + other + " " + camera.getVideoPort());
    }

    private static String knownAs(Census census, String key) {
        Census.Known known = census.knownFor(key);
        if (known == null) {
            return "sconosciuto";
        }
        return known.name + " " + known.symbol;
    }

    /** Senza MAC resta solo l'indirizzo, che il router può dare a un altro apparecchio. */
    private static void testKnownDevices() {
        Census census = new Census();
        NetworkScanner.Device guest = device("192.168.1.40", "");
        visit(census, 0, present(guest));
        census.setKnown(guest.key, "Telefono di Anna", Symbol.PHONE);
        NetworkScanner.Device same = device("192.168.1.40", "");
        visit(census, 10, present(same));
        check("Senza MAC: allo stesso indirizzo resta noto", "Telefono di Anna PHONE",
            knownAs(census, same.key));

        NetworkScanner.Device camera = device("192.168.1.40", "");
        camera.addCamera("Trasmette video", 90);
        Census.Net net = visit(census, 20, present(camera));
        check("Senza MAC: una telecamera non eredita il «lo conosco»", "sconosciuto",
            knownAs(census, camera.key));
        NetworkScanner.Device silent = device("192.168.1.40", "");
        visit(census, 30, present(silent));
        check("Un indizio di telecamera resta al controllo dopo", "CAMERA ALERT sconosciuto",
            kindAndLevel(silent) + " " + knownAs(census, silent.key));

        census.clearHistory(net);
        NetworkScanner.Device later = device("192.168.1.40", "");
        later.addCamera("Trasmette video", 90);
        visit(census, 40, present(later));
        check("Nemmeno dopo aver cancellato lo storico", "sconosciuto",
            knownAs(census, later.key));

        // Dietro un ripetitore tutti mostrano lo stesso MAC: due schede, due giudizi
        String repeater = "50:C7:BF:00:00:01";
        Census shared = new Census();
        NetworkScanner.Device phone = device("192.168.1.50", repeater);
        visit(shared, 0, present(phone));
        shared.setKnown(phone.key, "Telefono di Anna", Symbol.PHONE);
        phone = device("192.168.1.50", repeater);
        NetworkScanner.Device spy = device("192.168.1.51", repeater);
        spy.addCamera("Trasmette video", 90);
        visit(shared, 10, present(phone, spy));
        check("Stesso MAC dietro un ripetitore: la telecamera non eredita il «lo conosco»",
            "Telefono di Anna PHONE / sconosciuto",
            knownAs(shared, phone.key) + " / " + knownAs(shared, spy.key));
        check("Stesso MAC: chi tiene dati sotto la vecchia chiave lo viene a sapere, una volta",
            "{mac:" + repeater + "=mac:" + repeater + "@192.168.1.50} {}",
            shared.takeRenamed() + " " + shared.takeRenamed());
        Census reread = Census.parse(shared.serialize());
        NetworkScanner.Device alone = device("192.168.1.51", repeater);
        visit(reread, 20, present(alone));
        check("Stesso MAC: anche da sola e dopo la rilettura resta una telecamera ignota",
            "CAMERA ALERT sconosciuto", kindAndLevel(alone) + " " + knownAs(reread, alone.key));
    }

    // ---------------------------------------------------------------- grafici e date

    private static void testChartsAndTimes() {
        check("Onda: più forte è più alta", true, Waves.height(-45) > Waves.height(-75));
        check("Onda: vertice al centro, zero ai bordi", "0.8 0.0 0.0",
            Waves.parabola(40, 40, 10, 0.8) + " " + Waves.parabola(30, 40, 10, 0.8) + " "
            + Waves.parabola(50, 40, 10, 0.8));

        // Un giro completo, una lettura ogni dieci gradi
        Finder east = new Finder();
        Finder flat = new Finder();
        for (int heading = 0; heading < 360; heading = heading + 10) {
            double toward = Math.cos(Math.toRadians(heading - 90));
            east.add(heading * 20L, (int) Math.round(-60 + 8 * toward), heading);
            flat.add(heading * 20L, -60, heading);
        }
        check("Ricerca: segnale più forte a est", true, Math.abs(east.direction() - 90) <= 20);
        check("Ricerca: segnale uguale ovunque, nessuna direzione", Double.NaN, flat.direction());

        // Giro a tappe del Wi-Fi: quattro letture, una per quarto di giro
        Finder stops = new Finder();
        Finder even = new Finder();
        stops.restartTurn(4, 0);
        even.restartTurn(4, 0);
        boolean early = stops.addStill(500, -40, 0);
        long time = 0;
        for (int heading = 0; heading < 360; heading = heading + 90) {
            stops.turned(time, heading);
            even.turned(time, heading);
            double toward = Math.cos(Math.toRadians(heading - 90));
            stops.addStill(time + 2000, (int) Math.round(-65 + 8 * toward), heading);
            even.addStill(time + 2000, -65 + heading % 180 / 90, heading);
            time = time + 6000;
        }
        check("Tappe: una lettura presa girando non conta", "false 4",
            early + " " + stops.stopsDone());
        check("Tappe: quattro letture bastano per l'est, non per un segnale quasi uguale",
            "true NaN",
            (Math.abs(stops.direction() - 90) <= 20) + " " + even.direction());
        check("Beep sempre più fitti avvicinandosi", true, Finder.beepGap(-90) >= 1400
            && Finder.beepGap(-75) > Finder.beepGap(-60) && Finder.beepGap(-40) <= 130);
        stops.restartTurn(4, time);
        check("Ricomincia il giro: tutto vuoto, si riparte dalla prima tappa", "0 0 HOLD",
            stops.measuredSectors() + " " + stops.stopsDone() + " " + stops.stop());

        // Bluetooth a -60 dBm con un buco di 12 dB ogni tre annunci, poi ci si avvicina
        Finder holes = new Finder();
        long clock = 0;
        Finder.Trend still = Finder.Trend.STEADY;
        for (int index = 0; index < 30; index++) {
            int hole = 0;
            if (index % 3 == 2) {
                hole = 12;
            }
            holes.add(clock, -60 - hole);
            if (holes.trend(clock) != Finder.Trend.STEADY) {
                still = holes.trend(clock);
            }
            clock = clock + 300;
        }
        double steady = holes.level();
        long start = clock;
        while (holes.trend(clock) != Finder.Trend.CLOSER && clock - start < 5000) {
            holes.add(clock, (int) Math.round(-60 + 3 * (clock - start) / 1000.0));
            clock = clock + 300;
        }
        check("Mediana: i buchi non abbassano il livello né inventano un andamento",
            "-60 STEADY", Math.round(steady) + " " + still);
        check("Pendenza: a 3 dB al secondo «ti stai avvicinando» entro due secondi", true,
            clock - start <= 2000);

        // Accelerometro: due secondi di passi, poi fermi
        Finder.Steps steps = new Finder.Steps();
        long tick = 0;
        for (; tick < 2000; tick = tick + 20) {
            steps.add(tick, 0, 9.8 + 2.5 * Math.sin(tick / 1000.0 * 2 * Math.PI * 1.8), 1);
        }
        boolean walking = steps.isStill(tick);
        for (; tick < 4000; tick = tick + 20) {
            steps.add(tick, 0, 9.8 + 0.05 * Math.sin(tick / 37.0), 1);
        }
        boolean wants = steps.wantsMeasure(tick);
        steps.mark(tick);
        for (; tick < 9000; tick = tick + 20) {
            steps.add(tick, 0, 9.8 + 0.05 * Math.sin(tick / 37.0), 1);
        }
        check("Passi e soste: misura da fermi dopo qualche passo, non due volte nello stesso punto",
            "false true true false", walking + " " + wants + " " + steps.isStill(tick) + " "
            + steps.wantsMeasure(tick));

        Finder spots = new Finder();
        spots.addSpot(0, -72);
        Finder.Change first = spots.change();
        spots.addSpot(1000, -66);
        Finder.Change maybe = spots.change();
        spots.addSpot(2000, -68);
        Finder.Change same = spots.change();
        spots.addSpot(3000, -77);
        check("Punti: confronto con il punto di prima e con il migliore",
            "FIRST MAYBE_STRONGER SAME WEAKER -66", first + " " + maybe + " " + same + " "
            + spots.change() + " " + Math.round(spots.bestSpot()));
        check("5 GHz: alla stessa distanza 6 dB in meno, le parole lo correggono", "-64 -58",
            Finder.nearLevel(-64, 2437) + " " + Finder.nearLevel(-64, 5200));

        ZoneId rome = ZoneId.of("Europe/Rome");
        long seen = ZonedDateTime.of(2026, 12, 14, 18, 22, 0, 0, rome).toInstant().toEpochMilli();
        long now = ZonedDateTime.of(2026, 12, 15, 9, 5, 0, 0, rome).toInstant().toEpochMilli();
        check("Data detta come la direbbe una persona", "ieri alle 18:22",
            Times.moment(seen, now, rome, Lang.IT));
        long eighth = 1796727600000L;
        check("Data in italiano davanti a vocale", "l'8 dicembre alle 12:00",
            Times.moment(eighth, eighth + 20 * 86400000L, rome, Lang.IT));
        check("Data in inglese", "yesterday at 18:22", Times.moment(seen, now, rome, Lang.EN));
        check("Giorno in inglese", "Monday 7",
            Times.day(seen - 7 * 86400000L, now, rome, Lang.EN));
        check("Giorno in italiano", "Lunedì 7",
            Times.day(seen - 7 * 86400000L, now, rome, Lang.IT));
        check("Durata in inglese", "2 days", Times.duration(2 * 86400000L, Lang.EN));
        System.out.println();
    }

    // ---------------------------------------------------------------- reti

    private static void testHostLists() throws Exception {
        NetworkScanner.Result info = new NetworkScanner.Result();
        List<String> hosts = NetworkScanner.listHosts(InetAddress.getByName("192.168.1.10"), 24,
            "192.168.1.1", info);
        check("Rete /24: 253 indirizzi", 253, hosts.size());
        check("Rete /24: non parziale", false, info.partial);
        check("Il telefono è escluso", false, hosts.contains("192.168.1.10"));

        info = new NetworkScanner.Result();
        hosts = NetworkScanner.listHosts(InetAddress.getByName("10.20.30.40"), 16, "10.20.0.1",
            info);
        check("Rete /16: ridotta al blocco del telefono più il router", 254, hosts.size());
        check("Rete /16: dichiarata parziale", true, info.partial);
        check("Rete /16: router compreso", true, hosts.contains("10.20.0.1"));
        check("Rete /16: blocco giusto", true, hosts.contains("10.20.30.254"));

        info = new NetworkScanner.Result();
        hosts = NetworkScanner.listHosts(InetAddress.getByName("172.16.5.9"), 22, "172.16.4.1",
            info);
        check("Rete /22: controllata per intero", 1021, hosts.size());
        check("Rete /22: non parziale", false, info.partial);

        info = new NetworkScanner.Result();
        check("Rete /8: resta limitata", 253, NetworkScanner.listHosts(
            InetAddress.getByName("10.0.0.5"), 8, null, info).size());
        check("Rete /30", 1, NetworkScanner.listHosts(
            InetAddress.getByName("192.168.1.1"), 30, "192.168.1.2", info).size());
        check("Rete /32: nessun vicino", 0, NetworkScanner.listHosts(
            InetAddress.getByName("192.168.1.1"), 32, "", info).size());
        check("Indirizzo IPv6: nessun elenco", 0, NetworkScanner.listHosts(
            InetAddress.getByName("fe80::1"), 64, "", info).size());
        check("Router con indirizzo non valido ignorato", 253, NetworkScanner.listHosts(
            InetAddress.getByName("192.168.1.10"), 24, "fe80::1", info).size());
    }

    // ---------------------------------------------------------------- dispositivi finti

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static Responder fixed(final String reply) {
        return new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                return ascii(reply);
            }
        };
    }

    private static String page(String headers, String body) {
        return "HTTP/1.1 200 OK\r\n" + headers + "Content-Type: text/html\r\nConnection: close\r\n"
            + "\r\n" + body;
    }

    /** Servizio TCP finto. Con greet invia subito il messaggio, senza attendere richieste. */
    private static boolean tcp(String ip, int port, final boolean greet, final Responder responder,
                               SSLContext tls) {
        final ServerSocket server;
        try {
            if (tls != null) {
                server = tls.getServerSocketFactory().createServerSocket();
            } else {
                server = new ServerSocket();
            }
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(ip, port));
        } catch (IOException error) {
            System.out.println("     (porta " + port + " non disponibile: " + error.getMessage()
                + ")");
            return false;
        }
        TCP_SERVERS.add(server);
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!server.isClosed()) {
                    try {
                        final Socket client = server.accept();
                        Thread worker = new Thread(new Runnable() {
                            @Override
                            public void run() {
                                serve(client, greet, responder);
                            }
                        });
                        worker.setDaemon(true);
                        worker.start();
                    } catch (IOException closed) {
                        // Server chiuso a fine collaudo
                    }
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    private static void serve(Socket client, boolean greet, Responder responder) {
        try {
            client.setSoTimeout(1500);
            byte[] request = new byte[0];
            if (!greet) {
                InputStream input = client.getInputStream();
                byte[] buffer = new byte[4096];
                int count = input.read(buffer);
                if (count <= 0) {
                    client.close();
                    return;
                }
                request = Arrays.copyOf(buffer, count);
            }
            byte[] reply = responder.reply(request);
            if (reply != null) {
                client.getOutputStream().write(reply);
                client.getOutputStream().flush();
            }
            if (greet) {
                // Come un vero servizio di accesso, resta in attesa senza chiudere
                Thread.sleep(300);
            }
            client.close();
        } catch (Exception ignored) {
            // Il cliente ha chiuso prima: normale durante il controllo delle porte
        }
    }

    /** Servizio UDP finto: risponde alla porta di origine di chi ha chiesto. */
    private static void udp(String ip, int port, final Responder responder) throws IOException {
        final DatagramSocket socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(ip, port));
        UDP_SERVERS.add(socket);
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buffer = new byte[4096];
                while (!socket.isClosed()) {
                    try {
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        socket.receive(packet);
                        byte[] request = Arrays.copyOf(packet.getData(), packet.getLength());
                        byte[] reply = responder.reply(request);
                        if (reply != null) {
                            socket.send(new DatagramPacket(reply, reply.length,
                                packet.getSocketAddress()));
                        }
                    } catch (IOException closed) {
                        // Socket chiuso a fine collaudo
                    }
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private static Responder mdnsResponder(final String service, final String instance) {
        return new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                String text = new String(request, StandardCharsets.ISO_8859_1);
                String label = service.substring(0, service.indexOf('.'));
                if (text.contains(label)) {
                    return mdnsAnswer(service, instance, "x=1");
                }
                return null;
            }
        };
    }

    private static void closeServers() {
        for (ServerSocket server : TCP_SERVERS) {
            try {
                server.close();
            } catch (IOException ignored) {
                // Già chiuso
            }
        }
        for (DatagramSocket socket : UDP_SERVERS) {
            socket.close();
        }
    }

    private static SSLContext serverTls(String keystorePath) {
        try {
            char[] password = "android".toCharArray();
            KeyStore store = KeyStore.getInstance(new File(keystorePath), password);
            KeyManagerFactory keys = KeyManagerFactory.getInstance(
                KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, password);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            return context;
        } catch (Exception error) {
            System.out.println("     (keystore non utilizzabile: " + error + ")");
            return null;
        }
    }

    private static NetworkScanner.Device find(NetworkScanner.Result result, String ip) {
        for (NetworkScanner.Device device : result.devices) {
            if (device.ip.equals(ip)) {
                return device;
            }
        }
        return new NetworkScanner.Device("assente");
    }

    private static String describe(NetworkScanner.Result result, String ip) {
        NetworkScanner.Device device = find(result, ip);
        if (device.ip.equals("assente")) {
            return "assente";
        }
        return kindAndLevel(device);
    }

    private static Verdict.Finding finding(Verdict verdict, String keyOrSubtitlePart) {
        for (Verdict.Finding finding : verdict.findings) {
            if (finding.key.contains(keyOrSubtitlePart)
                    || finding.subtitle.contains(keyOrSubtitlePart)) {
                return finding;
            }
        }
        return new Verdict.Finding();
    }

    // ---------------------------------------------------------------- scansione vera

    private static void testScan(String keystore) throws Exception {
        System.out.println();
        System.out.println("Scansione di 127.0.0.0/24 con dispositivi finti...");
        // .10 mini telecamera P2P: risponde solo se interpellata direttamente
        udp("127.0.0.10", 32108, new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                boolean hello = request.length == 4 && (request[0] & 0xFF) == 0xF1
                    && request[1] == 0x30;
                if (hello) {
                    return new byte[] {(byte) 0xF1, 0x41, 0x00, 0x14, 'A', 'C', 'C', 'Q'};
                }
                return null;
            }
        });
        // .11 telecamera ONVIF
        udp("127.0.0.11", 3702, new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                String text = new String(request, StandardCharsets.UTF_8);
                if (!text.contains("NetworkVideoTransmitter")) {
                    return null;
                }
                return ascii("<?xml version=\"1.0\"?><s:Envelope><s:Body><d:ProbeMatches>"
                    + "<d:ProbeMatch><d:Types>dn:NetworkVideoTransmitter</d:Types><d:Scopes>"
                    + "onvif://www.onvif.org/type/video_encoder "
                    + "onvif://www.onvif.org/name/IPC%20Demo onvif://www.onvif.org/hardware/X"
                    + "</d:Scopes></d:ProbeMatch></d:ProbeMatches></s:Body></s:Envelope>");
            }
        });
        // .12 telecamera con pagina web che si dichiara dal server
        tcp("127.0.0.12", 8080, false, fixed(page("Server: App-webs/\r\n",
            "<html><head><title>Login</title></head></html>")), null);
        tcp("127.0.0.12", 8000, true, fixed(""), null);
        // .13 una sola porta tipica dei registratori
        tcp("127.0.0.13", 37777, true, fixed(""), null);
        // .14 altoparlante Google Cast
        tcp("127.0.0.14", 8009, true, fixed(""), null);
        udp("127.0.0.14", 5353, mdnsResponder("_googlecast._tcp", "Salotto"));
        // .15 altoparlante con scheda UPnP, chiamato "Camera da letto"
        tcp("127.0.0.15", 1400, false, fixed(page("", "<root><device>"
            + "<deviceType>urn:schemas-upnp-org:device:ZonePlayer:1</deviceType>"
            + "<friendlyName>Camera da letto</friendlyName><manufacturer>Sonos, Inc.</manufacturer>"
            + "<modelName>Sonos One</modelName></device></root>")), null);
        udp("127.0.0.15", 1900, new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                return ascii("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\n"
                    + "LOCATION: http://127.0.0.15:1400/xml/device_description.xml\r\n"
                    + "ST: upnp:rootdevice\r\nUSN: uuid:RINCON_1::upnp:rootdevice\r\n\r\n");
            }
        });
        // .16 apparecchio Tuya
        tcp("127.0.0.16", 6668, true, fixed(""), null);
        // .17 computer con controllo remoto dello schermo
        tcp("127.0.0.17", 5900, true, fixed("RFB 003.008\n"), null);
        // .18 pagina di un albergo: falso allarme da evitare
        tcp("127.0.0.18", 8080, false, fixed(page("Server: nginx\r\n",
            "<html><title>Hotel Bella Vista - Camera 101</title>La tua camera e' pronta.</html>")),
            null);
        // .19 una sola porta generica
        tcp("127.0.0.19", 8000, true, fixed(""), null);
        // .20 registratore con pagina HTTPS e certificato autofirmato
        SSLContext tls = serverTls(keystore);
        boolean httpsReady = false;
        if (tls != null) {
            httpsReady = tcp("127.0.0.20", 8443, false, fixed(page("",
                "<html><title>NETSurveillance WEB</title></html>")), tls);
        }
        // .21 stampante
        udp("127.0.0.21", 5353, mdnsResponder("_ipp._tcp", "Stampante ufficio"));
        // .22 flusso video confermato
        tcp("127.0.0.22", 8554, false, new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                String text = new String(request, StandardCharsets.ISO_8859_1);
                if (text.startsWith("OPTIONS rtsp://")) {
                    return ascii("RTSP/1.0 200 OK\r\nCSeq: 1\r\n"
                        + "Public: OPTIONS, DESCRIBE, SETUP, PLAY\r\n\r\n");
                }
                return null;
            }
        }, null);
        // .23 pagina che cita le telecamere solo nel testo
        tcp("127.0.0.23", 8080, false, fixed(page("", "<html><title>Modem</title>"
            + "<p>Collega una IP Camera alla porta LAN</p></html>")), null);
        // .24 porta 8554 aperta ma muta
        tcp("127.0.0.24", 8554, false, new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                return null;
            }
        }, null);
        // .25 e .26 porte riservate: disponibili solo con i privilegi di amministratore
        boolean telnetReady = tcp("127.0.0.25", 23, true, fixed("Hikvision DVR login: "), null);
        boolean rtspReady = tcp("127.0.0.26", 554, false, fixed(
            "RTSP/1.0 200 OK\r\nCSeq: 1\r\nServer: Dahua Rtsp Server\r\n\r\n"), null);
        // .60 una pagina su una porta che il controllo normale non chiede
        tcp("127.0.0.60", 8123, false, fixed(page("Server: Python/3.12 aiohttp\r\n",
            "<html><title>Home Assistant</title></html>")), null);

        final Map<String, String> neighbours = new HashMap<String, String>();
        neighbours.put("127.0.0.254", "AA:BB:CC:00:00:01");
        neighbours.put("127.0.0.30", "AA:BB:CC:00:00:01");
        neighbours.put("127.0.0.31", "44:19:B6:12:34:56");
        neighbours.put("127.0.0.51", "DA:A1:19:00:00:07");
        neighbours.put("10.1.1.1", "44:19:B6:00:00:01");

        NetworkScanner scanner = new NetworkScanner();
        scanner.setNeighbourSource(new NetworkScanner.NeighbourSource() {
            @Override
            public Map<String, String> read() {
                return new HashMap<String, String>(neighbours);
            }
        });
        final int[] lastPercent = {0};
        final boolean[] ordered = {true};
        final boolean[] forward = {true};
        final int[] naming = {0};
        long start = System.currentTimeMillis();
        NetworkScanner.Result result = scanner.scan(InetAddress.getByName("127.0.0.1"), 24,
            "127.0.0.254", new NetworkScanner.Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    synchronized (lastPercent) {
                        if (percent < 0 || percent > 100 || message.isEmpty()) {
                            ordered[0] = false;
                        }
                        if (percent < lastPercent[0]) {
                            forward[0] = false;
                        }
                        if (percent > 80 && percent < 100) {
                            naming[0] = naming[0] + 1;
                        }
                        lastPercent[0] = Math.max(lastPercent[0], percent);
                    }
                }
            }, Lang.IT);
        long elapsed = System.currentTimeMillis() - start;
        System.out.println("     durata " + elapsed + " ms, dispositivi " + result.devices.size());

        check("Avanzamento valido fino a 100", "true 100", ordered[0] + " " + lastPercent[0]);
        check("Avanzamento solo in avanti", true, forward[0]);
        check("La barra si muove anche mentre riconosco gli apparecchi", true, naming[0] > 1);
        check("Scansione non annullata", false, result.cancelled);
        check("Indirizzi controllati", 253, result.scannedHosts);
        check("Il telefono non è in elenco", "assente", describe(result, "127.0.0.1"));
        check("Mini telecamera P2P", "CAMERA ALERT", describe(result, "127.0.0.10"));
        check("Mini telecamera P2P: nessuna pagina da aprire", "",
            find(result, "127.0.0.10").getAdminUrl());
        check("Telecamera ONVIF", "CAMERA ALERT", describe(result, "127.0.0.11"));
        check("Nome dichiarato via ONVIF", "IPC Demo", find(result, "127.0.0.11").getName());
        check("Telecamera riconosciuta dal server web", "CAMERA ALERT",
            describe(result, "127.0.0.12"));
        check("La sua pagina di amministrazione", "http://127.0.0.12:8080/",
            find(result, "127.0.0.12").getAdminUrl());
        check("Solo porta 37777: da verificare", "CAMERA WARN", describe(result, "127.0.0.13"));
        check("Altoparlante Google Cast", "MICROPHONE WARN", describe(result, "127.0.0.14"));
        check("Nome annunciato dall'altoparlante", "Salotto", find(result, "127.0.0.14").getName());
        check("Altoparlante 'Camera da letto': microfono, non telecamera", "MICROPHONE WARN",
            describe(result, "127.0.0.15"));
        check("Nome dalla scheda UPnP", "Camera da letto", find(result, "127.0.0.15").getName());
        check("Apparecchio Tuya", "SMART WARN", describe(result, "127.0.0.16"));
        check("Controllo remoto dello schermo", "REMOTE WARN", describe(result, "127.0.0.17"));
        check("Pagina d'albergo 'Camera 101': nessun allarme", "UNKNOWN NONE",
            describe(result, "127.0.0.18"));
        check("Solo porta 8000: non identificato", "UNKNOWN NONE", describe(result, "127.0.0.19"));
        if (httpsReady) {
            check("Registratore con pagina HTTPS", "CAMERA ALERT", describe(result, "127.0.0.20"));
        } else {
            System.out.println("SALTATO controllo HTTPS: keystore non disponibile");
        }
        check("Stampante", "ORDINARY NONE", describe(result, "127.0.0.21"));
        check("Titolo della stampante", "Stampante", find(result, "127.0.0.21").getTitle());
        check("Flusso video confermato", "CAMERA ALERT", describe(result, "127.0.0.22"));
        check("Telecamere citate solo nel testo: da verificare", "CAMERA WARN",
            describe(result, "127.0.0.23"));
        check("Porta 8554 muta: non identificato", "UNKNOWN NONE", describe(result, "127.0.0.24"));
        if (telnetReady) {
            check("Registratore con Telnet", "CAMERA ALERT", describe(result, "127.0.0.25"));
        } else {
            System.out.println("SALTATO controllo Telnet: porta 23 riservata");
        }
        if (rtspReady) {
            check("Flusso video sulla porta 554", "CAMERA ALERT", describe(result, "127.0.0.26"));
        } else {
            System.out.println("SALTATO controllo porta 554: porta riservata");
        }
        check("Scheda di rete Hikvision", "CAMERA ALERT", describe(result, "127.0.0.31"));
        check("Produttore riconosciuto", "Hikvision", find(result, "127.0.0.31").vendor);
        check("Dispositivo qualunque: non identificato", "UNKNOWN NONE",
            describe(result, "127.0.0.40"));
        check("MAC casuale: resta non identificato", "UNKNOWN NONE",
            describe(result, "127.0.0.51"));
        check("MAC casuale: nota esplicativa", true,
            find(result, "127.0.0.51").getEvidence().toString().contains("Indirizzo casuale"));
        check("Router riconosciuto", "ROUTER NONE", describe(result, "127.0.0.254"));
        check("MAC disponibili", true, result.macAvailable);
        check("MAC del router", "AA:BB:CC:00:00:01", result.gatewayMac);
        check("Stesso MAC del router", "[127.0.0.30]", result.gatewayMacSharedBy);
        check("Vicini fuori dalla rete ignorati", "assente", describe(result, "10.1.1.1"));
        check("I sospetti stanno in cima", NetworkScanner.Level.ALERT,
            result.devices.get(0).getLevel());
        check("Rete non isolata", false, result.isIsolationLikely());

        // Dati tecnici raccolti durante il controllo, ognuno con la sua fonte
        check("Dato: server web con la porta", "HTTP :8080|App-webs/",
            datum(find(result, "127.0.0.12"), NetworkScanner.WEB, "Server"));
        check("Dato: ambito ONVIF", "ONVIF|type/video_encoder",
            datum(find(result, "127.0.0.11"), NetworkScanner.VIDEO, "Scope"));
        check("Dato: produttore UPnP", "UPnP|Sonos, Inc.",
            datum(find(result, "127.0.0.15"), NetworkScanner.IDENTITY, "manufacturer"));
        check("Dato: nome e fonte mDNS", "mDNS|Salotto",
            datum(find(result, "127.0.0.14"), NetworkScanner.NAME, "mDNS"));
        check("Dato: benvenuto VNC", "banner|RFB 003.008",
            datum(find(result, "127.0.0.17"), NetworkScanner.PORT, "5900"));
        if (httpsReady) {
            check("Dato: certificato letto", true, datum(find(result, "127.0.0.20"),
                NetworkScanner.CERT, "subject").startsWith("TLS :8443|"));
        }
        check("Il controllo normale non chiede la porta 8123", false,
            find(result, "127.0.0.60").getOpenPorts().contains(8123));
        check("Scheda tecnica bilingue", true, LanFacts.of(find(result, "127.0.0.12"), Lang.EN)
            .text().contains("HTTP :8080 · Server: App-webs/"));

        // Esito complessivo
        Verdict.Input input = new Verdict.Input();
        input.networkName = "Casa Vacanze";
        input.networkKey = "Casa Vacanze|127.0.0.254";
        input.connectedCapabilities = "[WPA2-PSK-CCMP][ESS]";
        input.scan = result;
        input.networks = new ArrayList<RadioRules.WifiNet>();
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        Verdict verdict = Verdict.build(input);
        check("Esito: allarme", Verdict.Level.ALERT, verdict.level);
        check("Esito: titolo", "Attenzione: trovato qualcosa di sospetto", verdict.headline);
        check("Esito: prima voce da guardare", Verdict.Level.ALERT, verdict.findings.get(0).level);
        check("Esito: tutti i dispositivi in elenco", result.devices.size(), verdict.deviceCount);
        check("Esito: avviso intercettazione", "Possibile intercettazione del traffico",
            finding(verdict, "risk:arp").title);
        check("Esito: consiglio 112 per la telecamera", true,
            finding(verdict, "127.0.0.10").advice.contains("chiama il 112"));
        check("Esito: non smontare", true,
            finding(verdict, "127.0.0.10").advice.contains("Non smontarlo"));
        check("Esito: indizi spiegati", true,
            finding(verdict, "127.0.0.10").details.toString().contains("mini telecamere P2P"));
        check("Esito: non identificato dichiarato", false,
            finding(verdict, "127.0.0.40").identified);
        check("Esito: chiave con MAC stabile", "mac:44:19:B6:12:34:56",
            finding(verdict, "127.0.0.31").key);

        // L'utente segna come propri tutti i dispositivi segnalati
        for (Verdict.Finding item : verdict.findings) {
            if (item.isActive()) {
                input.trusted.add(item.key);
            }
        }
        Verdict trusted = Verdict.build(input);
        check("Tutto segnato come mio: nessun sospetto", Verdict.Level.CLEAR, trusted.level);
        check("Tutto segnato come mio: nessuna voce attiva", 0, trusted.activeCount());
        check("Tutto segnato come mio: titolo onesto", "Nessun sospetto trovato", trusted.headline);
        check("I non identificati restano dichiarati", true,
            trusted.summary.contains("non sono stati identificati"));
        input.trusted.remove("mac:44:19:B6:12:34:56");
        check("Annullo 'è mio': torna l'allarme", Verdict.Level.ALERT, Verdict.build(input).level);
        check("Impronta degli avvisi", "ALERT:mac:44:19:B6:12:34:56",
            Verdict.build(input).signature());
    }

    /** Primo dato con argomento e nome dati, come "fonte|valore"; vuoto se manca. */
    private static String datum(NetworkScanner.Device device, String topic, String name) {
        for (NetworkScanner.Datum datum : device.getData()) {
            if (datum.topic.equals(topic) && datum.name.equals(name)) {
                return datum.source + "|" + datum.value;
            }
        }
        return "";
    }

    /** Servizio che manda testo senza fine, senza mai andare a capo. */
    private static void endless(String ip, int port) throws IOException {
        final ServerSocket server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(ip, port));
        TCP_SERVERS.add(server);
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] chunk = new byte[4096];
                Arrays.fill(chunk, (byte) 'A');
                while (!server.isClosed()) {
                    try (Socket client = server.accept()) {
                        long stop = System.currentTimeMillis() + 10000;
                        while (System.currentTimeMillis() < stop) {
                            client.getOutputStream().write(chunk);
                        }
                    } catch (IOException closed) {
                        // Il cliente ha smesso di leggere
                    }
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private static void testExamine(String keystore) throws Exception {
        System.out.println();
        System.out.println("Sguardo da vicino a 127.0.0.60...");
        // Due vicini con la stessa porta: non devono ricevere nulla
        final int[] asked = {0};
        Responder counter = new Responder() {
            @Override
            public byte[] reply(byte[] request) {
                synchronized (asked) {
                    asked[0] = asked[0] + 1;
                }
                return null;
            }
        };
        tcp("127.0.0.62", 8123, false, counter, null);
        udp("127.0.0.62", 5353, counter);
        NetworkScanner scanner = new NetworkScanner();
        scanner.setNeighbourSource(new NetworkScanner.NeighbourSource() {
            @Override
            public Map<String, String> read() {
                return new HashMap<String, String>();
            }
        });
        final List<Integer> steps = new ArrayList<Integer>();
        long start = System.currentTimeMillis();
        NetworkScanner.Device deeper = scanner.examine("127.0.0.60", "127.0.0.254", false,
            new NetworkScanner.Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    synchronized (steps) {
                        steps.add(percent);
                    }
                }
            }, Lang.IT);
        long elapsed = System.currentTimeMillis() - start;
        System.out.println("     esame durata " + elapsed + " ms, passi " + steps.size());
        // Prima diceva a che punto era solo ogni 64 porte: due volte in tutto, e la barra stava
        // ferma per secondi
        check("Sguardo da vicino: la barra avanza a piccoli passi", true, steps.size() >= 20);
        check("Sguardo da vicino: entro venti secondi", true, elapsed < 20000);
        check("Sguardo da vicino: trova la porta 8123", true,
            deeper.getOpenPorts().contains(8123));
        Ports.Open open = null;
        for (Ports.Open service : deeper.getServices()) {
            if (service.port == 8123) {
                open = service;
            }
        }
        check("Porta 8123: HTTP riconosciuto dalla risposta", "HTTP ANSWER",
            open.protocol + " " + open.how);
        check("Porta 8123: pagina e server", "HTTP :8123|Python/3.12 aiohttp",
            datum(deeper, NetworkScanner.WEB, "Server"));
        check("Sguardo da vicino: nessuna domanda ai vicini", 0, asked[0]);

        if (serverTls(keystore) != null) {
            deeper = new NetworkScanner().examine("127.0.0.20", "", false, null, Lang.IT);
            String secure = "";
            for (Ports.Open service : deeper.getServices()) {
                if (service.port == 8443) {
                    secure = service.protocol + " " + service.tls.startsWith("TLS") + " "
                        + service.certificate.isEmpty();
                }
            }
            check("Pagina cifrata: TLS e certificato letti", "HTTPS true false", secure);
        }

        System.out.println("Apparecchio ostile 127.0.0.61...");
        endless("127.0.0.61", 2323);
        deeper = new NetworkScanner().examine("127.0.0.61", "127.0.0.254", false, null, Lang.IT);
        String hostile = "assente";
        for (Ports.Open service : deeper.getServices()) {
            if (service.port == 2323) {
                hostile = service.protocol + " " + service.how + " " + service.version.length();
            }
        }
        check("Benvenuto senza fine: letto e accorciato", "Telnet ANSWER 120", hostile);
        // Diecimila campi TXT in un solo annuncio
        ByteArrayOutputStream txt = new ByteArrayOutputStream();
        for (int index = 0; index < 10000; index++) {
            txt.write(4);
            txt.write(ascii("k=" + (index % 10) + "x"), 0, 4);
        }
        byte[] flood = mdnsAnswer("_hap._tcp", "Ostile", "x=1");
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(flood, 0, flood.length);
        // Un secondo TXT, enorme, al posto di quello piccolo
        byte[] big = txt.toByteArray();
        packet.write(0xC0);
        packet.write(12);
        byte[] fixed = {0, 16, 0, 1, 0, 0, 0, 120, (byte) (big.length >> 8), (byte) big.length};
        packet.write(fixed, 0, fixed.length);
        packet.write(big, 0, big.length);
        byte[] data = packet.toByteArray();
        data[11] = 2;
        NetworkScanner.readUdpReply(deeper, data);
        int chars = 0;
        for (NetworkScanner.Datum datum : deeper.getData()) {
            chars = chars + datum.name.length() + datum.value.length() + datum.source.length();
        }
        check("Diecimila TXT: la scheda resta piccola", true,
            deeper.getData().size() <= 160 && chars <= 16000);
        check("Diecimila TXT: al massimo 24 righe dalla stessa fonte", true,
            LanFacts.of(deeper, Lang.IT).text().split("mDNS · TXT").length <= 25);
    }

    /** Percorso con uscite di ping registrate: una per passaggio. */
    private static String route(final String... outputs) {
        Trace trace = new Trace("192.168.1.20");
        trace.walk(new Trace.Pinger() {
            @Override
            public String ping(String ip, int ttl) {
                if (ttl > outputs.length) {
                    return null;
                }
                return outputs[ttl - 1];
            }
        }, null);
        StringBuilder text = new StringBuilder(trace.meaning.name());
        for (Trace.Hop hop : trace.hops) {
            text.append(' ').append(hop.ip).append('/').append(hop.ms);
        }
        return text.toString();
    }

    private static void testTrace() {
        String arrived = "PING 192.168.1.20 (192.168.1.20) 56(84) bytes of data.\n"
            + "64 bytes from 192.168.1.20: icmp_seq=1 ttl=64 time=3.12 ms\n";
        check("Percorso diretto", "DIRECT 192.168.1.20/3.12", route(arrived));
        check("Percorso con un router in mezzo", "ROUTER_BETWEEN 10.0.0.1/-1.0 192.168.1.20/3.12",
            route("From 10.0.0.1: icmp_seq=1 Time to live exceeded\n", arrived));
        check("Percorso muto: tre tentativi e basta", "SILENT /-1.0 /-1.0 /-1.0",
            route("1 packets transmitted, 0 received, 100% packet loss\n"));
        StringBuilder junk = new StringBuilder("From 999.1.1.1 Time to live exceeded\n"
            + "64 bytes from <b>casa</b>: ttl=99999 time=....\n");
        for (int index = 0; index < 20000; index++) {
            junk.append("From ");
        }
        check("Percorso ostile: niente indirizzi inventati", "SILENT /-1.0 /-1.0 /-1.0",
            route(junk.toString(), junk.toString(), junk.toString()));
        check("TTL fuori misura: scartato", 0, Trace.replyTtl(junk.toString()));
    }

    private static void testQuietNetwork() throws Exception {
        System.out.println();
        System.out.println("Scansione di 127.0.2.0/24 senza dispositivi particolari...");
        NetworkScanner scanner = new NetworkScanner();
        scanner.setNeighbourSource(new NetworkScanner.NeighbourSource() {
            @Override
            public Map<String, String> read() {
                return new HashMap<String, String>();
            }
        });
        NetworkScanner.Result result = scanner.scan(InetAddress.getByName("127.0.2.1"), 24,
            "127.0.2.254", null, Lang.IT);
        int flagged = 0;
        for (NetworkScanner.Device device : result.devices) {
            if (device.getLevel() != NetworkScanner.Level.NONE) {
                flagged = flagged + 1;
            }
        }
        check("Rete tranquilla: nessun falso allarme", 0, flagged);
        check("Rete tranquilla: MAC non disponibili", false, result.macAvailable);
        Verdict.Input input = new Verdict.Input();
        input.networkName = "Casa";
        input.networkKey = "Casa|127.0.2.254";
        input.scan = result;
        input.networks = new ArrayList<RadioRules.WifiNet>();
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        Verdict verdict = Verdict.build(input);
        check("Rete tranquilla: nessun sospetto trovato", Verdict.Level.CLEAR, verdict.level);
        check("Rete tranquilla: i non identificati sono contati", result.devices.size() - 1,
            verdict.unknownCount);
        check("Rete tranquilla: limite sui MAC dichiarato", true,
            verdict.gaps.toString().contains("indirizzi fisici"));
    }

    // ---------------------------------------------------------------- esito

    private static NetworkScanner.Result fakeScan(boolean onlyRouter) {
        NetworkScanner.Result scan = new NetworkScanner.Result();
        scan.gatewayIp = "192.168.1.1";
        scan.macAvailable = true;
        NetworkScanner.Device router = new NetworkScanner.Device("192.168.1.1");
        router.gateway = true;
        scan.devices.add(router);
        if (!onlyRouter) {
            scan.devices.add(new NetworkScanner.Device("192.168.1.20"));
        }
        return scan;
    }

    private static Verdict.Input baseInput() {
        Verdict.Input input = new Verdict.Input();
        input.networkName = "Hotel Roma";
        input.networkKey = "Hotel Roma|192.168.1.1";
        input.connectedCapabilities = "[WPA2-PSK-CCMP][ESS]";
        input.scan = fakeScan(false);
        input.networks = new ArrayList<RadioRules.WifiNet>();
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        input.trackerLog = new RadioRules.TrackerLog();
        return input;
    }

    /** Lo stesso nome e lo stesso indirizzo di rete, con il router o i DNS cambiati. */
    private static void testChangedNetwork() {
        System.out.println();
        Census census = new Census();
        NetworkScanner.Result before = fakeScan(false);
        before.gatewayMac = "10:20:30:00:00:01";
        Census.Net home = census.record("Hotel Roma", "192.168.1.1", before, true, START);
        census.noteDns(home, "192.168.1.1");
        census.noteDns(home, "8.8.8.8");
        check("Rete cambiata: i DNS restano quelli della prima volta", "192.168.1.1", home.dns);
        check("Rete cambiata: i DNS si salvano e si rileggono", "192.168.1.1",
            Census.parse(census.serialize()).latest().dns);

        Verdict.Input same = baseInput();
        same.census = census;
        same.scan.gatewayMac = "10:20:30:00:00:01";
        same.dns = "192.168.1.1";
        check("Rete come sempre: nessun avviso", 0, changes(Verdict.build(same)));

        Verdict.Input router = baseInput();
        NetworkScanner.Result after = fakeScan(false);
        after.gatewayMac = "66:77:88:00:00:02";
        census.record("Hotel Roma", "192.168.1.1", after, true, START + 10 * MINUTE);
        router.census = census;
        router.scan = after;
        Verdict changed = Verdict.build(router);
        Verdict.Finding moved = change(changed, "risk:router|");
        check("Router diverso con lo stesso nome: da verificare", "1 WARN", changes(changed)
            + " " + moved.level);
        router.trusted.add(moved.key);
        check("«È normale» lo tace", false,
            change(Verdict.build(router), "risk:router|").isActive());
        Verdict.Input unnamed = baseInput();
        unnamed.census = census;
        unnamed.scan = after;
        unnamed.named = false;
        check("Senza il nome della rete non confronto", 0, changes(Verdict.build(unnamed)));

        Census once = new Census();
        census.noteDns(once.record("Hotel Roma", "192.168.1.1", before, true, START), "1.1.1.1");
        Verdict.Input dns = baseInput();
        dns.census = once;
        dns.scan.gatewayMac = "10:20:30:00:00:01";
        dns.dns = "203.0.113.9";
        Verdict poisoned = Verdict.build(dns);
        check("DNS diversi dalle altre volte: da verificare", "1 WARN", changes(poisoned) + " "
            + change(poisoned, "risk:dns|").level);
        checkHonest("Rete cambiata", poisoned);
    }

    private static Verdict.Finding change(Verdict verdict, String prefix) {
        for (Verdict.Finding finding : verdict.findings) {
            if (finding.key.startsWith(prefix)) {
                return finding;
            }
        }
        return null;
    }

    private static int changes(Verdict verdict) {
        int count = 0;
        for (Verdict.Finding finding : verdict.findings) {
            if (finding.key.startsWith("risk:router|") || finding.key.startsWith("risk:dns|")) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Il Bluetooth classico: la classe dichiarata, il disegno, la voce dell'esito. */
    private static void testClassic() {
        System.out.println();
        RadioRules.BleDevice mic = RadioRules.classifyClassic("aa:bb:cc:00:00:01", "BT\u0007-01",
            0x5A0410, -60);
        check("Classico: indirizzo in maiuscolo, nome pulito, classe senza i servizi",
            "AA:BB:CC:00:00:01|BT -01|1040", mic.address + "|" + mic.name + "|"
            + mic.deviceClass);
        check("Classico: un microfono dichiarato è da verificare, ma non è una telecamera",
            "Si dichiara microfono BLUETOOTH", mic.nameReason + " " + RadioRules.symbolOf(mic));
        check("Classico: in inglese", "Declares itself a microphone", mic.nameReason(Lang.EN));
        RadioRules.BleDevice cam = RadioRules.classifyClassic("AA:BB:CC:00:00:02", "", 0x0430,
            -70);
        check("Classico: videocamera dichiarata", "MINI_CAMERA", RadioRules.symbolOf(cam));
        RadioRules.BleDevice headset = RadioRules.classifyClassic("AA:BB:CC:00:00:03",
            "Cuffie", 0x0404, -50);
        check("Classico: le cuffie restano cuffie, senza sospetto", "HEADPHONES null",
            RadioRules.symbolOf(headset) + " " + headset.nameReason);
        RadioRules.BleDevice music = RadioRules.classifyClassic("AA:BB:CC:00:00:04",
            "Microsoft Speaker", 0x0414, -50);
        check("Stanza: dichiara un microfono chi è microfono o cuffie con microfono, non una cassa",
            "true true false", RadioRules.hasMicrophone(mic) + " "
            + RadioRules.hasMicrophone(headset) + " " + RadioRules.hasMicrophone(music));

        Verdict.Input input = baseInput();
        input.bluetooth.add(mic);
        input.bluetooth.add(headset);
        Verdict verdict = Verdict.build(input);
        Verdict.Finding found = null;
        for (Verdict.Finding finding : verdict.findings) {
            if (finding.key.equals("ble:AA:BB:CC:00:00:01")) {
                found = finding;
            }
        }
        check("Classico: il microfono entra nell'esito, senza «Localizza»", "WARN|",
            found.level + "|" + found.signal);
        boolean headsetFound = false;
        for (Verdict.Finding finding : verdict.findings) {
            headsetFound = headsetFound || finding.key.equals("ble:AA:BB:CC:00:00:03");
        }
        check("Classico: contati fra i Bluetooth, le cuffie senza voce", "2 false",
            verdict.bluetoothCount + " " + headsetFound);
        check("Classico: la scheda dal vivo non promette di seguirlo", "",
            Verdict.describe(headset, Lang.IT).signal);
    }

    private static void checkHonest(String name, Verdict verdict) {
        String text = (verdict.headline + " " + verdict.summary).toLowerCase();
        boolean promises = text.contains("sei al sicuro") || text.contains("tutto ok")
            || text.contains("nessun pericolo") || text.contains("rete sicura")
            || text.contains("posto sicuro") || text.contains("nessuna telecamera");
        check(name + ": nessuna promessa di sicurezza", false, promises);
    }

    /** Gli stessi esiti, chiesti in inglese: nessun testo deve restare in italiano. */
    private static void testEnglish() {
        System.out.println();
        Verdict.Input input = baseInput();
        input.lang = Lang.EN;
        Verdict clear = Verdict.build(input);
        check("Inglese: titolo", "Nothing suspicious found", clear.headline);
        check("Inglese: dichiara che non è una garanzia", true,
            clear.summary.contains("This does not mean the place is safe"));
        check("Inglese: un non identificato dichiarato", true,
            clear.summary.contains("One device was not identified"));
        String all = clear.headline + clear.summary + clear.brief;
        for (Verdict.Finding finding : clear.findings) {
            all = all + finding.title + finding.type + finding.what + finding.advice;
            for (Advice.Step step : finding.steps) {
                all = all + step.title + step.text;
            }
        }
        check("Inglese: nessuna parola italiana nell'esito", false,
            all.contains("telecamera") || all.contains("Dispositivo") || all.contains(" è ")
                || all.contains("rete"));
        Verdict.Input nothing = new Verdict.Input();
        nothing.lang = Lang.EN;
        Verdict empty = Verdict.build(nothing);
        check("Inglese: controllo incompleto", "Incomplete check", empty.headline);
        check("Inglese: limiti dichiarati", true,
            empty.gaps.toString().contains("Bluetooth was not checked"));
        check("Inglese: simbolo", "Camera", Symbol.CAMERA.label(Lang.EN));
        check("Inglese: ipotesi", "Maybe a phone", Symbol.PHONE.maybe(Lang.EN));
        check("Italiano: simbolo", "Telecamera", Symbol.CAMERA.label(Lang.IT));
        check("Inglese: voce «Altro» del selettore", "Other", Symbol.UNKNOWN.choice(Lang.EN));
        check("Inglese: guida e limiti", true, Advice.lookAround(Lang.EN).size()
            == Advice.lookAround(Lang.IT).size() && Advice.blindSpots(Lang.EN).get(0).title
            .startsWith("Cameras"));
        check("Inglese: nome sospetto", "The name contains \"ipcam\"",
            RadioRules.suspiciousName("IPCAM-1234", Lang.EN));
        check("Inglese: tipo di tracker", "Apple network tracker",
            RadioRules.trackerType("Tracker della rete Apple", Lang.EN));
        check("Lingua da codice", "EN IT IT", Lang.of("en-US") + " " + Lang.of("it") + " "
            + Lang.of(null));
        NetworkScanner.Device camera = withPorts(554);
        check("Inglese: titolo del dispositivo", true,
            camera.getTitle(Lang.EN).contains("camera"));
    }

    private static void testVerdictTexts() {
        System.out.println();
        Verdict clear = Verdict.build(baseInput());
        check("Pulito: livello", Verdict.Level.CLEAR, clear.level);
        check("Pulito: titolo", "Nessun sospetto trovato", clear.headline);
        check("Pulito: dichiara che non è una garanzia", true,
            clear.summary.contains("Non significa che il posto sia sicuro"));
        check("Pulito: un non identificato dichiarato", true,
            clear.summary.contains("Un dispositivo non è stato identificato"));
        check("Pulito: nessun avviso da notificare", null, clear.alertTitle());
        check("Limiti sempre presenti", true, Advice.blindSpots(Lang.IT).size() >= 5);
        check("Guida al controllo a vista presente", true, Advice.lookAround(Lang.IT).size() >= 6);

        Verdict.Input isolated = baseInput();
        isolated.scan = fakeScan(true);
        Verdict hidden = Verdict.build(isolated);
        check("Rete che isola: controllo incompleto", Verdict.Level.INCOMPLETE, hidden.level);
        check("Rete che isola: spiegato", true, hidden.gaps.toString().contains("nasconde"));

        Verdict.Input noWifi = baseInput();
        noWifi.scan = null;
        noWifi.networks = null;
        noWifi.bluetooth = null;
        Verdict nothing = Verdict.build(noWifi);
        check("Senza Wi-Fi: controllo incompleto", Verdict.Level.INCOMPLETE, nothing.level);
        check("Senza controlli: tre mancanze dichiarate", 3, nothing.gaps.size());

        Verdict.Input partial = baseInput();
        partial.scan.partial = true;
        partial.scan.scannedHosts = 254;
        check("Rete grande: dichiarato il controllo parziale", true,
            Verdict.build(partial).gaps.toString().contains("molto grande"));

        Verdict.Input open = baseInput();
        open.connectedCapabilities = "[ESS]";
        Verdict openVerdict = Verdict.build(open);
        check("Rete aperta: da verificare", Verdict.Level.WARN, openVerdict.level);
        check("Rete aperta: voce", "Rete Wi-Fi senza protezione",
            openVerdict.findings.get(0).title);
        check("Una voce: titolo al singolare", "C'è una cosa da verificare", openVerdict.headline);
        open.trusted.add("risk:open|Hotel Roma|192.168.1.1");
        check("Rete aperta accettata: nessun sospetto", Verdict.Level.CLEAR,
            Verdict.build(open).level);

        Verdict.Input twin = baseInput();
        twin.networks.add(net("Hotel Roma", "10:00:00:00:00:01", -50, "[WPA2-PSK-CCMP][ESS]"));
        twin.networks.add(net("Hotel Roma", "10:00:00:00:00:02", -40, "[ESS]"));
        twin.networks.add(net("Altra", "10:00:00:00:00:03", -40, "[WPA2-PSK-CCMP][ESS]"));
        twin.networks.add(net("Altra", "10:00:00:00:00:04", -40, "[ESS]"));
        twin.networks.add(net("ACCQ-046396-NNMPZ", "10:00:00:00:00:05", -45, "[ESS]"));
        RadioRules.analyzeNetworks(twin.networks);
        Verdict twinVerdict = Verdict.build(twin);
        check("Rete gemella della propria: segnalata", "Possibile rete trappola",
            finding(twinVerdict, "twin:10:00:00:00:00:02").title);
        check("Rete gemella di un'altra: solo nell'elenco Wi-Fi", "",
            finding(twinVerdict, "twin:10:00:00:00:00:04").title);
        check("Rete di telecamera nei paraggi", Verdict.Level.WARN,
            finding(twinVerdict, "wifi:10:00:00:00:00:05").level);
        check("Due voci: titolo al plurale", "Ci sono 2 cose da verificare", twinVerdict.headline);

        long minute = 60000L;
        Verdict.Input trackers = baseInput();
        RadioRules.BleDevice near = airTag("AA:00:00:00:00:01", RadioRules.OwnerState.NEAR_OWNER);
        RadioRules.BleDevice lost = airTag("AA:00:00:00:00:02", RadioRules.OwnerState.SEPARATED);
        RadioRules.BleDevice spy = RadioRules.classifyBle("AA:00:00:00:00:03", "HDWiFiCam", -48,
            null, new HashMap<Integer, byte[]>(), new HashSet<Integer>());
        RadioRules.BleDevice phone = RadioRules.classifyBle("AA:00:00:00:00:04", "Galaxy S24", -48,
            null, new HashMap<Integer, byte[]>(), new HashSet<Integer>());
        trackers.bluetooth.add(near);
        trackers.bluetooth.add(phone);
        Verdict calm = Verdict.build(trackers);
        check("Tracker col proprietario vicino: nessun avviso", Verdict.Level.CLEAR, calm.level);
        check("Tracker col proprietario vicino: comunque in elenco", "Tracker nei paraggi",
            finding(calm, "ble:AA:00:00:00:00:01").title);
        trackers.bluetooth.add(lost);
        trackers.bluetooth.add(spy);
        Verdict warned = Verdict.build(trackers);
        check("Tracker separato: da verificare", "Tracker lontano dal suo proprietario",
            finding(warned, "ble:AA:00:00:00:00:02").title);
        check("Bluetooth con nome da telecamera", Verdict.Level.WARN,
            finding(warned, "ble:AA:00:00:00:00:03").level);
        check("Tracker separato: livello complessivo", Verdict.Level.WARN, warned.level);
        check("Tracker separato appena visto: in elenco ma senza notifica", false,
            finding(warned, "ble:AA:00:00:00:00:02").isNotifiable());
        check("Nome Bluetooth da telecamera: notifica",
            "Dispositivo Bluetooth con nome da telecamera",
            warned.alertTitle());
        RadioRules.TrackerLog lingerLog = new RadioRules.TrackerLog();
        int here = lingerLog.resolvePlace(Arrays.asList("z1"));
        lingerLog.record(lost, here, 0);
        lingerLog.record(lost, here, 45 * minute);
        trackers.trackerLog = lingerLog;
        check("Tracker separato che resta vicino: notifica", true,
            finding(Verdict.build(trackers), "ble:AA:00:00:00:00:02").isNotifiable());
        trackers.trackerLog = new RadioRules.TrackerLog();

        int first = trackers.trackerLog.resolvePlace(Arrays.asList("a1"));
        trackers.trackerLog.record(lost, first, 0);
        int second = trackers.trackerLog.resolvePlace(Arrays.asList("b1"));
        trackers.trackerLog.record(lost, second, 30 * minute);
        Verdict followed = Verdict.build(trackers);
        check("Tracker che segue: allarme", Verdict.Level.ALERT, followed.level);
        check("Tracker che segue: titolo", "Un tracker ti sta seguendo",
            finding(followed, "ble:AA:00:00:00:00:02").title);
        check("Tracker che segue: 112 prima di toglierlo", true,
            finding(followed, "ble:AA:00:00:00:00:02").advice.contains("chiama il 112 prima"));
        check("Tracker che segue: titolo per la notifica", "Un tracker ti sta seguendo",
            followed.alertTitle());

        trackers.trackerLog.record(near, first, 0);
        trackers.trackerLog.record(near, second, 30 * minute);
        Verdict companion = Verdict.build(trackers);
        check("Tracker col proprietario che si sposta con te: avviso più cauto",
            "Un tracker si sposta insieme a te", finding(companion, "ble:AA:00:00:00:00:01").title);
        check("Tracker col proprietario che si sposta con te: da verificare", Verdict.Level.WARN,
            finding(companion, "ble:AA:00:00:00:00:01").level);

        checkHonest("Pulito", clear);
        checkHonest("Isolato", hidden);
        checkHonest("Senza Wi-Fi", nothing);
        checkHonest("Rete aperta", openVerdict);
        checkHonest("Tracker", followed);
    }

    private static void openPort(Verdict.Input input, NetworkScanner.Device device, int port,
                                 String protocol) {
        Gateway.Opening opening = new Gateway.Opening();
        opening.address = device.ip;
        opening.outside = port;
        opening.inside = port;
        opening.protocol = protocol;
        input.gateway.openings.add(opening);
    }

    /** Segnalazioni attive per le porte aperte verso Internet. */
    private static String exposed(Verdict verdict) {
        StringBuilder names = new StringBuilder();
        for (Verdict.Finding finding : verdict.findings) {
            if (finding.isActive() && finding.key.startsWith("risk:exposed")) {
                names.append(finding.name).append('.');
            }
        }
        return names.toString();
    }

    private static void testOpenPorts() {
        NetworkScanner.Device camera = device("192.168.1.64", "44:19:B6:12:34:56");
        NetworkScanner.Device console = device("192.168.1.30", PHONE);
        console.addOrdinary("Console di gioco", Symbol.CONSOLE);
        Verdict.Input input = baseInput();
        input.scan = present(camera, console);
        input.census = new Census();
        input.census.setKnown("mac:" + camera.mac, "Telecamera salotto", Symbol.CAMERA);
        input.trusted = input.census.knownKeys();
        input.gateway = new Gateway.Report();
        input.gateway.reach = Gateway.Reach.PUBLIC;
        openPort(input, camera, 19409, "TCP");
        openPort(input, console, 88, "UDP");
        Verdict first = Verdict.build(input);
        check("Porte aperte: avviso per la propria telecamera, console solo in elenco",
            "Telecamera salotto: raggiungibile da Internet. 2",
            exposed(first) + " " + first.exposures.size());
        input.trusted.add(first.findings.get(0).key);
        String accepted = exposed(Verdict.build(input));
        openPort(input, camera, 554, "TCP");
        check("Porte aperte: «È normale» vale finché non se ne apre un'altra",
            " / Telecamera salotto: raggiungibile da Internet.",
            accepted + " / " + exposed(Verdict.build(input)));
        input.gateway.reach = Gateway.Reach.BEHIND;
        check("Porte aperte di un router dietro un altro: in elenco, senza avviso", " 2",
            exposed(Verdict.build(input)) + " " + Verdict.build(input).exposures.size());
    }

    // ---------------------------------------------------------------- annullamento

    private static void testCancellation() throws Exception {
        System.out.println();
        final NetworkScanner early = new NetworkScanner();
        long start = System.currentTimeMillis();
        NetworkScanner.Result result = early.scan(InetAddress.getByName("127.0.3.1"), 24,
            "127.0.3.254", new NetworkScanner.Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    early.cancel();
                }
            }, Lang.IT);
        long elapsed = System.currentTimeMillis() - start;
        check("Annullamento immediato: dichiarato", true, result.cancelled);
        check("Annullamento immediato: rapido (" + elapsed + " ms)", true, elapsed < 3000);

        final NetworkScanner late = new NetworkScanner();
        final NetworkScanner.Result[] holder = new NetworkScanner.Result[1];
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    holder[0] = late.scan(InetAddress.getByName("127.0.4.1"), 22,
                        "127.0.4.254", null, Lang.IT);
                } catch (IOException error) {
                    holder[0] = null;
                }
            }
        });
        worker.start();
        Thread.sleep(400);
        start = System.currentTimeMillis();
        late.cancel();
        worker.join(6000);
        elapsed = System.currentTimeMillis() - start;
        check("Annullamento a metà: il controllo si ferma", false, worker.isAlive());
        check("Annullamento a metà: dichiarato", true, holder[0] != null && holder[0].cancelled);
        check("Annullamento a metà: rapido (" + elapsed + " ms)", true, elapsed < 5000);
        Verdict.Input input = baseInput();
        input.scan = holder[0];
        if (holder[0] != null) {
            Verdict verdict = Verdict.build(input);
            check("Controllo interrotto: dichiarato nell'esito", true,
                verdict.gaps.toString().contains("interrotto"));
            check("Controllo interrotto: mai 'nessun sospetto' pieno", true,
                verdict.level != Verdict.Level.CLEAR);
        }
    }
}
