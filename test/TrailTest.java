package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudi delle regole delle posizioni: che cosa si segna e con che peso, quando una lettura
 * si unisce alla riga di prima, l'ordine (il tracker che si è spostato con la persona in cima) e
 * le scadenze, mai oltre un anno.
 */
public class TrailTest {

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

    private static RadioRules.BleDevice ble(String address, String name) {
        RadioRules.BleDevice device = new RadioRules.BleDevice();
        device.address = address;
        device.name = name;
        return device;
    }

    private static Trail.Sighting find(List<Trail.Sighting> list, String key) {
        for (Trail.Sighting sighting : list) {
            if (sighting.key.equals(key)) {
                return sighting;
            }
        }
        return null;
    }

    private static void testFromCheck() {
        Verdict.Input input = new Verdict.Input();
        input.networkName = "Hotel Centrale";
        input.networkKey = "Hotel Centrale|192.168.1.1";
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        RadioRules.BleDevice tag = ble("AA:00:00:00:00:01", "");
        tag.tracker = new RadioRules.Tracker("AirTag", RadioRules.OwnerState.SEPARATED);
        input.bluetooth.add(tag);
        input.bluetooth.add(ble("AA:00:00:00:00:02", "Cuffie Sony"));
        input.networks = new ArrayList<RadioRules.WifiNet>();
        RadioRules.WifiNet near = new RadioRules.WifiNet();
        near.ssid = "Vicino";
        near.bssid = "10:00:00:00:00:01";
        input.networks.add(near);
        Verdict verdict = new Verdict();
        Verdict.Finding risk = new Verdict.Finding();
        risk.key = "risk:arp|" + input.networkKey;
        risk.level = Verdict.Level.WARN;
        verdict.findings.add(risk);
        Verdict.Finding camera = new Verdict.Finding();
        camera.key = "wifi:10:00:00:00:00:01";
        camera.level = Verdict.Level.WARN;
        camera.name = "Rete da telecamera";
        verdict.findings.add(camera);
        List<Trail.Sighting> list = Trail.fromCheck(input, verdict);
        check("La rete del controllo", find(list, "net:" + input.networkKey) != null
            && find(list, "net:" + input.networkKey).kind == Trail.NETWORK);
        check("I rischi della rete non sono cose con un posto",
            find(list, risk.key) == null);
        check("Il tracker pesa come tracker",
            find(list, "ble:AA:00:00:00:00:01").kind == Trail.TRACKER);
        check("Le cuffie sono un apparecchio qualunque, con il nome",
            find(list, "ble:AA:00:00:00:00:02").kind == Trail.DEVICE
                && find(list, "ble:AA:00:00:00:00:02").label.equals("Cuffie Sony"));
        Trail.Sighting wifi = find(list, "wifi:10:00:00:00:00:01");
        check("Una cosa da verificare resta tale anche se compare di nuovo come rete vicina",
            wifi.kind == Trail.FINDING && wifi.label.equals("Rete da telecamera"));
        check("Una chiave sola per cosa", list.size() == 4);
        check("I più importanti prima", list.get(0).kind == Trail.TRACKER);
        check("Senza dati, niente", Trail.fromCheck(null, null).isEmpty());
    }

    private static void testLive() {
        List<RadioRules.BleDevice> heard = new ArrayList<RadioRules.BleDevice>();
        RadioRules.BleDevice odd = ble("BB:00:00:00:00:01", "ipcam-1");
        odd.nameReason = "Nome da telecamera";
        heard.add(odd);
        heard.add(ble("", "senza indirizzo"));
        StringBuilder long1 = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            long1.append('x');
        }
        heard.add(ble(long1.toString(), long1.toString()));
        List<Trail.Sighting> list = Trail.fromLive(heard);
        check("Un nome da telecamera è da verificare",
            find(list, "ble:BB:00:00:00:00:01").kind == Trail.FINDING);
        check("Senza indirizzo non si segna", find(list, "ble:") == null);
        boolean bounded = true;
        for (Trail.Sighting sighting : list) {
            bounded = bounded && sighting.key.length() <= Trail.MAX_KEY
                && sighting.label.length() <= Trail.MAX_LABEL;
        }
        check("Chiavi e nomi hanno una misura", bounded);
        List<RadioRules.BleDevice> crowd = new ArrayList<RadioRules.BleDevice>();
        for (int i = 0; i < 2500; i++) {
            crowd.add(ble("CC:" + i, ""));
        }
        check("Da una volta sola al massimo MAX_PER_ROUND",
            Trail.fromLive(crowd).size() == Trail.MAX_PER_ROUND);
    }

    private static void testRows() {
        check("Stessa zona e stesso giorno: la stessa riga",
            Trail.joins(Trail.DEVICE, false, "10:20", 5, "10:20", 5));
        check("Il giorno dopo una riga nuova",
            !Trail.joins(Trail.DEVICE, true, "10:20", 5, "10:20", 6));
        check("Un tracker torna dove era stato: riga nuova, la strada resta",
            !Trail.joins(Trail.TRACKER, false, "10:20", 5, "10:20", 5));
        check("Un tracker fermo nello stesso posto: la stessa riga",
            Trail.joins(Trail.TRACKER, true, "10:20", 5, "10:20", 5));
        long offset = 3600000L;
        check("Il giorno è quello del telefono: le 23:30 UTC sono già domani a Roma",
            Trail.day(Trail.DAY_MS - 1800000L, offset) == 1
                && Trail.day(Trail.DAY_MS - 1800000L, 0) == 0);
    }

    private static void testOrder() {
        String rome = Fix.of(41.9028, 12.4964, 10f, 1L, Fix.GPS).zone();
        String ostia = Fix.of(41.7330, 12.2870, 10f, 1L, Fix.GPS).zone();
        String next = Fix.of(41.9100, 12.4964, 10f, 1L, Fix.GPS).zone();
        double far = Trail.farther(0, rome, ostia);
        check("Roma-Ostia circa 25 km", Math.abs(far - 25000) < 2500);
        check("Una zona accanto non è un viaggio",
            Trail.rank(Trail.TRACKER, Trail.farther(0, rome, next)) == Trail.TRACKER);
        check("Il tracker che si sposta con me sta sopra tutti",
            Trail.rank(Trail.TRACKER, far) == Trail.FOLLOWING
                && Trail.FOLLOWING > Trail.TRACKER);
        check("Lontano non vale per chi non è un tracker",
            Trail.rank(Trail.DEVICE, far) == Trail.DEVICE);
        check("Poi tracker, cose da verificare, reti, il resto",
            Trail.TRACKER > Trail.FINDING && Trail.FINDING > Trail.NETWORK
                && Trail.NETWORK > Trail.DEVICE);
        check("Una zona rovinata non cambia la distanza", Trail.farther(3, rome, "x") == 3);
    }

    private static void testKeep() {
        check("Una scelta ammessa vale", Trail.keep(30 * Trail.DAY_MS) == 30 * Trail.DAY_MS);
        check("Mai oltre un anno", Trail.keep(10 * 365 * Trail.DAY_MS) == Trail.KEEP_MAX
            && Trail.KEEP_MAX == 365 * Trail.DAY_MS);
        check("Una scelta strana diventa un anno", Trail.keep(-5) == Trail.KEEP_MAX);
    }

    private static Trail.Travel travel(double far, int zones, long minutes) {
        Trail.Travel travel = new Trail.Travel();
        travel.far = far;
        travel.zones = zones;
        travel.first = 1000L;
        travel.last = 1000L + minutes * 60000L;
        return travel;
    }

    private static void testFollows() {
        check("14 km in due ore: ti segue", Trail.follows(travel(14000, 3, 120)));
        check("Una zona accanto no", !Trail.follows(travel(1000, 2, 120)));
        check("Un salto in un minuto no", !Trail.follows(travel(14000, 2, 1)));
        check("Senza posizioni no", !Trail.follows(null));
        check("Chilometri in italiano e in inglese", Trail.km(1500, Lang.IT).equals("1,5 km")
            && Trail.km(1500, Lang.EN).equals("1.5 km") && Trail.km(14300, Lang.IT)
            .equals("14 km"));
        check("Il testo dice zone, distanza e tempo", Trail.travelText(travel(14000, 3, 120),
            Lang.IT).startsWith("Sentito in 3 zone, la più lontana a 14 km dal primo posto"));

        Verdict.Input input = new Verdict.Input();
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        RadioRules.BleDevice tag = ble("AA:00:00:00:00:09", "");
        tag.tracker = new RadioRules.Tracker("AirTag", RadioRules.OwnerState.SEPARATED);
        input.bluetooth.add(tag);
        Verdict.Finding before = Verdict.build(input).findings.get(0);
        check("Senza viaggio è solo lontano dal proprietario",
            before.level == Verdict.Level.WARN && before.travelled == 0);
        input.travels.put("ble:AA:00:00:00:00:09", travel(14000, 3, 120));
        Verdict.Finding after = Verdict.build(input).findings.get(0);
        check("Con 14 km in auto, senza reti Wi-Fi: ti segue",
            after.level == Verdict.Level.ALERT && after.title.equals("Un tracker ti sta seguendo")
                && after.travelled == 14000);
        boolean said = false;
        for (String line : after.clues) {
            said = said || line.contains("14 km");
        }
        check("E dice quanto", said);
    }

    public static void main(String[] args) {
        testFromCheck();
        testFollows();
        testLive();
        testRows();
        testOrder();
        testKeep();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
