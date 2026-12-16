package com.ciunix.sentinella;

import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Dati finti costruiti con il motore vero, per fotografare le schermate. */
class Fake {
    static final long MIN = 60000L, HOUR = 60 * MIN, DAY = 24 * HOUR;

    static RadioRules.WifiNet net(String ssid, String bssid, int rssi, int freq, int center, int width, String caps, boolean connected) {
        RadioRules.WifiNet n = new RadioRules.WifiNet();
        n.ssid = ssid; n.bssid = bssid; n.rssi = rssi; n.frequency = freq; n.center = center; n.width = width;
        n.capabilities = caps; n.connected = connected; n.age = 8;
        return n;
    }

    static List<RadioRules.WifiNet> networks() {
        List<RadioRules.WifiNet> w = new ArrayList<RadioRules.WifiNet>();
        String wpa2 = "[WPA2-PSK-CCMP][ESS]";
        w.add(net("Casa Vacanze Mare", "10:20:30:00:00:01", -47, 2437, 0, 20, wpa2, true));
        w.add(net("Casa Vacanze Mare", "10:20:30:00:00:02", -55, 5180, 5210, 80, wpa2, false));
        w.add(net("ACCQ-046396-NNMPZ", "0C:8C:24:11:22:33", -41, 2412, 0, 20, "[ESS]", false));
        w.add(net("TIM-18273645", "10:20:30:00:00:03", -71, 2462, 0, 20, wpa2, false));
        w.add(net("Vodafone-A4418822", "10:20:30:00:00:04", -78, 2412, 2422, 40, wpa2, false));
        w.add(net("FASTWEB-XK21", "10:20:30:00:00:05", -66, 5500, 5530, 80, wpa2, false));
        w.add(net("", "10:20:30:00:00:06", -83, 2472, 0, 20, wpa2, false));
        w.add(net("Bar Sport Free", "10:20:30:00:00:07", -86, 2452, 0, 20, "[ESS]", false));
        RadioRules.analyzeNetworks(w);
        return w;
    }

    static RadioRules.BleDevice ble(String addr, String name, int rssi, byte[] apple, int service, int company) {
        Map<Integer, byte[]> data = new HashMap<Integer, byte[]>();
        HashSet<Integer> ids = new HashSet<Integer>();
        if (service != 0) ids.add(service);
        RadioRules.BleDevice d = RadioRules.classifyBle(addr, name, rssi, apple, data, ids);
        HashSet<Integer> c = new HashSet<Integer>(); if (company != 0) c.add(company);
        RadioRules.applyMaker(d, c);
        return d;
    }

    static List<RadioRules.BleDevice> bluetooth() {
        List<RadioRules.BleDevice> b = new ArrayList<RadioRules.BleDevice>();
        b.add(ble("C1:00:00:00:00:01", "", -52, apple(0x19, 0x10), 0, 0x4C));
        b.add(ble("C1:00:00:00:00:02", "Galaxy Watch6", -70, null, 0, 0x75));
        b.add(ble("C1:00:00:00:00:03", "", -81, null, 0, 0));
        b.add(ble("C1:00:00:00:00:04", "", -63, null, 0xFD5A, 0));
        b.add(ble("C1:00:00:00:00:05", "", -76, null, 0, 0x06));
        return b;
    }

    static NetworkScanner.Device dev(String ip, String mac, String maker, Symbol symbol, int... ports) {
        NetworkScanner.Device d = new NetworkScanner.Device(ip);
        for (int p : ports) d.addPort(p);
        Vendors.Maker m = maker == null ? null : new Vendors.Maker(maker, symbol);
        NetworkScanner.applyMac(d, mac, m);
        NetworkScanner.applyPortHints(d);
        d.markAnswered();
        return d;
    }

    static NetworkScanner.Device named(NetworkScanner.Device d, String name) {
        d.offerName(name, 3); NetworkScanner.classifyName(d, name); return d;
    }

    /** who: elenco di sigle dei dispositivi presenti a quel controllo. */
    static NetworkScanner.Result scan(String who) {
        NetworkScanner.Result r = new NetworkScanner.Result();
        r.gatewayIp = "192.168.1.1"; r.gatewayMac = "10:20:30:00:00:01"; r.localIp = "192.168.1.23";
        r.macAvailable = true; r.scannedHosts = 253;
        for (int i = 1; i < 255; i++) r.covered.add("192.168.1." + i);
        if (who.contains("r")) { NetworkScanner.Device d = named(dev("192.168.1.1", "10:20:30:00:00:01", "Sercomm", null, 80, 443), "Modem TIM"); d.gateway = true; d.addPage("http://192.168.1.1/", false); r.devices.add(d); }
        if (who.contains("c")) { NetworkScanner.Device d = named(dev("192.168.1.64", "44:19:B6:12:34:56", null, null, 80, 554, 8000), "IPC Salotto"); d.confirmRtsp(554); d.addCamera("Trasmette video in rete (servizio RTSP attivo)", 65); d.addPage("http://192.168.1.64/", false); d.addPage("http://192.168.1.64:8000/", false); r.devices.add(d); }
        if (who.contains("m")) { NetworkScanner.Device d = dev("192.168.1.77", "0C:8C:24:5A:10:9E", "AltoBeam", Symbol.SMART); NetworkScanner.readUdpReply(d, new byte[] {(byte) 0xF1, 0x41, 0, 0x14}); r.devices.add(d); }
        if (who.contains("e")) r.devices.add(named(dev("192.168.1.31", "AC:63:BE:20:11:07", "Amazon", Symbol.SPEAKER, 8009), "Echo Salotto"));
        if (who.contains("t")) r.devices.add(dev("192.168.1.42", "D8:1F:12:60:3B:20", "Tuya", Symbol.SMART, 6668));
        if (who.contains("p")) r.devices.add(dev("192.168.1.103", "DA:A1:19:7C:00:07", null, null));
        if (who.contains("i")) r.devices.add(dev("192.168.1.110", "B0:BE:76:01:9A:09", "Intel", Symbol.COMPUTER));
        if (who.contains("a")) r.devices.add(named(dev("192.168.1.24", "9E:22:71:40:5D:11", null, null), "iPhone-di-Anna"));
        if (who.contains("v")) r.devices.add(named(dev("192.168.1.55", "8C:79:F5:33:20:AB", "Samsung", null, 8080), "[TV] Samsung 7 Series"));
        if (who.contains("h")) { NetworkScanner.Device d = named(dev("192.168.1.90", "30:05:5C:18:44:30", "Brother", Symbol.PRINTER, 80), "Brother HL-L2350DW"); d.addPage("http://192.168.1.90/", false); r.devices.add(d); }
        return r;
    }

    static byte[] apple(int length, int status) {
        byte[] d = new byte[2 + length]; d[0] = 0x12; d[1] = (byte) length; d[2] = (byte) status; return d;
    }

    static Object get(Class<?> type, String field, Object target) throws Exception {
        Field f = type.getDeclaredField(field); f.setAccessible(true); return f.get(target);
    }

    static void set(Class<?> type, String field, Object target, Object value) throws Exception {
        Field f = type.getDeclaredField(field); f.setAccessible(true); f.set(target, value);
    }

    /** Due giorni di controlli ogni 10 minuti, con un buco: riempie il censimento vero. */
    static Inspector.Outcome install(Context context) throws Exception {
        long now = System.currentTimeMillis();
        Census c = new Census();
        NetworkScanner.Result last = null;
        for (long t = now - 2 * DAY; t <= now; t += 10 * MIN) {
            long back = now - t;
            boolean gap = back > 20 * HOUR && back < 26 * HOUR;
            if (gap) continue;
            StringBuilder who = new StringBuilder("rcet");
            if ((back / HOUR) % 9 < 5) who.append('a');
            if ((back / HOUR) % 14 < 8) who.append('v');
            if (back < 3 * HOUR || (back > 30 * HOUR && back < 34 * HOUR)) who.append('m');
            if (back < 90 * MIN) who.append('p');
            if (back < 7 * HOUR || back > 30 * HOUR) who.append('i');
            if (back > 29 * HOUR && back < 40 * HOUR) who.append('h');
            last = scan(who.toString());
            c.record("Casa Vacanze Mare", "192.168.1.1", last, true, t);
        }
        c.setKnown("mac:9E:22:71:40:5D:11", "iPhone di Anna", Symbol.PHONE);
        c.setKnown("mac:8C:79:F5:33:20:AB", "TV della camera", Symbol.TV);
        c.setKnown("mac:10:20:30:00:00:01", "Modem TIM", Symbol.ROUTER);
        set(Inspector.class, "census", null, c);
        set(Inspector.class, "shownCensus", null, c.copy());
        Verdict.Input in = new Verdict.Input();
        in.networkName = "Casa Vacanze Mare"; in.networkKey = "Casa Vacanze Mare|192.168.1.1|10:20:30:00:00:01";
        in.connectedCapabilities = "[WPA2-PSK-CCMP][ESS]";
        in.scan = last; in.networks = networks(); in.bluetooth = bluetooth();
        in.trackerLog = new RadioRules.TrackerLog(); in.census = c; in.trusted = c.knownKeys();
        Inspector.Outcome o = new Inspector.Outcome();
        o.input = in; o.verdict = Verdict.build(in); o.time = now - MIN; o.wifiConnected = true; o.networkKey = "Casa Vacanze Mare|192.168.1.1";
        set(Inspector.class, "lastOutcome", null, o);
        return o;
    }

    static void call(Object target, String method, Class<?>[] types, Object... args) throws Exception {
        Method m = target.getClass().getDeclaredMethod(method, types); m.setAccessible(true); m.invoke(target, args);
    }
}
