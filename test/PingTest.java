package com.ciunix.sentinella;

/**
 * Collaudi del ping e della rimozione dall'elenco: che cosa si dice di chi risponde, di chi
 * smette e di chi non ha mai risposto, e che cosa resta di un dispositivo tolto.
 */
public class PingTest {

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

    private static Ping after(double... times) {
        Ping ping = new Ping();
        for (double ms : times) {
            ping.add(ms);
        }
        return ping;
    }

    private static void testMeaning() {
        check("All'inizio non si dice nulla", after(-1, -1).meaning() == Ping.Meaning.WAITING);
        Ping never = after(-1, -1, -1);
        check("Chi non ha mai risposto", never.meaning() == Ping.Meaning.NEVER);
        check("Il silenzio non vuol dire spento",
            never.explain(Lang.IT).contains("Non vuol dire che sia spento")
                && never.explain(Lang.EN).contains("does not mean it is off"));
        check("Una risposta persa non è un silenzio",
            after(4, 5, -1, -1).meaning() == Ping.Meaning.ANSWERS);
        Ping stopped = after(4, 5, -1, -1, -1);
        check("Tre di fila: ha smesso", stopped.meaning() == Ping.Meaning.STOPPED);
        check("Una spina staccata è un indizio, non una certezza",
            stopped.explain(Lang.IT).contains("probabilmente"));
        stopped.add(6);
        check("Se torna, lo dico", stopped.title(Lang.IT).equals("Ha ripreso a rispondere"));
        check("Due perse su dieci: risponde a tratti",
            after(4, -1, 5, 6, 4, -1, 5, 4, 5, 6).meaning() == Ping.Meaning.SOMETIMES);
    }

    private static void testNumbers() {
        Ping ping = after(2, 4, -1, 12, Double.NaN);
        check("Conti", ping.getSent() == 5 && ping.getAnswered() == 3
            && ping.average() == 6 && ping.getLeast() == 2 && ping.getMost() == 12);
        check("Un tempo che non è un numero è una domanda senza risposta", ping.last() < 0);
        for (int index = 0; index < 200; index++) {
            ping.add(1);
        }
        check("Il disegno tiene solo l'ultimo minuto", ping.times().size() == Ping.KEPT);
        check("Tempi nelle due lingue", Ping.time(3.42, Lang.IT).equals("3,4 ms")
            && Ping.time(3.42, Lang.EN).equals("3.4 ms")
            && Ping.time(12.6, Lang.IT).equals("13 ms") && Ping.time(-1, Lang.IT).isEmpty());
    }

    private static NetworkScanner.Result seen(String... lastNumbers) {
        NetworkScanner.Result result = new NetworkScanner.Result();
        for (String last : lastNumbers) {
            NetworkScanner.Device device = new NetworkScanner.Device("192.168.1." + last);
            device.mac = "AA:BB:CC:00:00:" + last;
            result.devices.add(device);
        }
        return result;
    }

    private static void testRemove() {
        Census census = new Census();
        long now = 1000000000000L;
        census.record("Casa", "192.168.1.1", seen("10", "11"), true, now);
        census.record("Mare", "10.0.0.1", seen("11"), true, now);
        Census.Net home = census.find("Casa", "192.168.1.1", "");
        census.setKnown("mac:AA:BB:CC:00:00:10", "Presa", Symbol.SMART);
        census.setKnown("mac:AA:BB:CC:00:00:11", "Telefono", Symbol.PHONE);
        check("Tolto: il nome se ne va", census.remove(home, "mac:AA:BB:CC:00:00:10")
            && census.entry(home, "mac:AA:BB:CC:00:00:10") == null
            && census.knownFor("mac:AA:BB:CC:00:00:10") == null);
        check("Se sta anche in un'altra rete il nome resta",
            !census.remove(home, "mac:AA:BB:CC:00:00:11")
                && census.knownFor("mac:AA:BB:CC:00:00:11") != null);
        Census again = Census.parse(census.serialize());
        check("Resta tolto dopo il salvataggio",
            again.entries(again.find("Casa", "192.168.1.1", "")).isEmpty());
        census.record("Casa", "192.168.1.1", seen("10"), true, now + 60000);
        check("Se torna è nuovo", census.newcomers(home, now + 60000).size() == 1);
    }

    public static void main(String[] args) {
        testMeaning();
        testNumbers();
        testRemove();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
