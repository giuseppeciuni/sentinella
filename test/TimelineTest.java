package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * Lo storico dei dispositivi sentiti: quando una visita si allunga e quando ne comincia
 * un'altra, l'ora dell'ultimo annuncio, sette giorni e tremila voci al massimo, un file guasto
 * che non fa danni. La pagina che lo mostra sta nel laboratorio (ControlloLab).
 */
public class TimelineTest {

    private static final long MIN = 60000L;
    private static final long T0 = 1765958400000L;

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    /** Un apparecchio come lo darebbe la radio; service 0xFEED è un Tile. */
    private static RadioRules.BleDevice ble(String address, String name, int service) {
        HashSet<Integer> ids = new HashSet<Integer>();
        if (service != 0) {
            ids.add(service);
        }
        return RadioRules.classifyBle(address, name, -60, null,
            new HashMap<Integer, byte[]>(), ids);
    }

    /** Lo sente adesso: l'ultimo annuncio è arrivato proprio ora. */
    private static void hear(Timeline line, RadioRules.BleDevice device, long now) {
        device.seenAt = 1000;
        line.heard(Arrays.asList(device), now, 1000);
    }

    /** Ascolta adesso e non sente nessuno. */
    private static void silence(Timeline line, long now) {
        line.heard(new ArrayList<RadioRules.BleDevice>(), now, 1000);
    }

    private static void testVisits() {
        Timeline line = new Timeline();
        RadioRules.BleDevice tile = ble("C1:00:00:00:00:0A", "", 0xFEED);
        for (long minute = 0; minute <= 12; minute++) {
            hear(line, tile, T0 + minute * MIN);
        }
        List<Timeline.Visit> visits = line.since(0);
        check("Sentito ogni minuto per 12 minuti: una visita sola", 1, visits.size());
        check("La visita dura 12 minuti", 12 * MIN, visits.get(0).last - visits.get(0).first);
        check("Un tracker resta tracker, con il suo nome", "true Tile",
            visits.get(0).isTracker() + " " + visits.get(0).title(Lang.IT));

        silence(line, T0 + 16 * MIN);
        hear(line, tile, T0 + 20 * MIN);
        check("Cercato e non sentito, poi di nuovo: un'altra visita", 2, line.since(0).size());

        // Il controllo continuo: dieci secondi ogni dieci minuti, e in mezzo non ascolto
        Timeline night = new Timeline();
        for (long round = 0; round <= 6; round++) {
            hear(night, tile, T0 + round * 10 * MIN);
        }
        check("Sentito a ogni giro del controllo continuo: una riga sola per un'ora", "1 "
            + 60 * MIN, night.size() + " " + (night.since(0).get(0).last
            - night.since(0).get(0).first));
        hear(night, tile, T0 + 60 * MIN + Timeline.UNWATCHED_MS + MIN);
        check("Senza notizie per più di mezz'ora: un'altra visita", 2, night.size());

        RadioRules.BleDevice away = ble("C1:00:00:00:00:0D", "", 0xFD5A);
        away.tracker = new RadioRules.Tracker("Tracker", RadioRules.OwnerState.SEPARATED);
        hear(line, away, T0 + 21 * MIN);
        away.tracker = new RadioRules.Tracker("Tracker", RadioRules.OwnerState.UNKNOWN);
        hear(line, away, T0 + 22 * MIN);
        Timeline.Visit kept = line.since(0).get(0);
        check("Lontano dal proprietario una volta: resta da verificare", "SEPARATED WARN",
            kept.state + " " + kept.tone);

        RadioRules.BleDevice phone = ble("c1:00:00:00:00:0b", "Pixel 8", 0);
        phone.seenAt = 40000;
        line.heard(Arrays.asList(phone), T0 + 30 * MIN, 60000);
        check("L'ora è quella dell'ultimo annuncio, non dell'elenco", T0 + 30 * MIN - 20000,
            line.since(0).get(0).last);
        check("L'indirizzo si scrive in maiuscolo", "C1:00:00:00:00:0B",
            line.since(0).get(0).address);
    }

    private static void testLimits() {
        Timeline line = new Timeline();
        hear(line, ble("C1:00:00:00:00:01", "Vecchio", 0), T0);
        hear(line, ble("C1:00:00:00:00:02", "Nuovo", 0), T0 + Timeline.KEEP_MS + MIN);
        check("Dopo sette giorni se ne va da solo", "Nuovo 1", line.since(0).get(0).name + " "
            + line.since(0).size());

        Timeline crowd = new Timeline();
        List<RadioRules.BleDevice> many = new ArrayList<RadioRules.BleDevice>();
        for (int index = 0; index < Timeline.MAX_VISITS + 5; index++) {
            RadioRules.BleDevice device = ble(String.format("C2:00:00:00:%02X:%02X",
                index / 256, index % 256), "", 0);
            device.seenAt = 1 + index;
            many.add(device);
        }
        crowd.heard(many, T0, Timeline.MAX_VISITS + 5);
        List<Timeline.Visit> kept = crowd.since(0);
        check("Oltre il massimo restano le più recenti", Timeline.MAX_VISITS + " C2:00:00:00:00:05",
            kept.size() + " " + kept.get(kept.size() - 1).address);
    }

    private static void testFile() {
        Timeline line = new Timeline();
        hear(line, ble("C1:00:00:00:00:0A", "", 0xFEED), T0);
        hear(line, ble("C1:00:00:00:00:0C", "Cuffie di casa", 0), T0 + MIN);
        Timeline again = Timeline.parse(line.serialize());
        check("Si salva e si rilegge uguale", line.serialize(), again.serialize());

        String broken = "sentinella-storico 1\n"
            + "1\t2\tC3:00:00:00:00:01\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\tbuono\n"
            + "x\t2\tC3:00:00:00:00:02\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\tnumero rotto\n"
            + "1\t2\t../../etc\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\tindirizzo strano\n"
            + "1\t2\tC3:00:00:00:00:03\t-50\tCHE\tCOSA\t\tBOH\t\t\tsimbolo ignoto\n"
            + "1\t2\tC3:00:00:00:00:04\t-50\n"
            + "5\t1\tC3:00:00:00:00:05\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\tfinisce prima\n"
            + "1\t2\tC3:00:00:00:00:06\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\t"
            + "\u0007lungo".repeat(200) + "\n";
        Timeline read = Timeline.parse(broken);
        List<Timeline.Visit> visits = read.since(0);
        check("Un file guasto: restano solo le righe buone", 3, visits.size());
        String names = "";
        String symbols = "";
        for (Timeline.Visit visit : visits) {
            names = names + "|" + visit.name.length();
            symbols = symbols + "|" + visit.symbol;
        }
        check("Nomi puliti e corti", true, names.contains("|40") && !names.contains("|1000"));
        check("Un simbolo ignoto vale Bluetooth", true, symbols.contains("BLUETOOTH"));
        check("Un file d'altro tipo vale vuoto", 0, Timeline.parse("ciao\n1\t2").size());
        check("Un campo in più in fondo, da una versione nuova, non rovina la riga", 1,
            Timeline.parse("sentinella-storico 1\n"
                + "1\t2\tC3:00:00:00:00:07\t-50\tPHONE\tNORMAL\t\tUNKNOWN\t\t\tnome\tnuovo\n")
                .size());
    }

    private static void testAgo() {
        check("Adesso", "adesso", Times.ago(T0 - 20000, T0, Lang.IT));
        check("Cinque minuti fa", "5 min fa", Times.ago(T0 - 5 * MIN - 1000, T0, Lang.IT));
        check("Tre ore fa, in inglese", "3 h ago", Times.ago(T0 - 190 * MIN, T0, Lang.EN));
    }

    public static void main(String[] args) {
        testVisits();
        testLimits();
        testFile();
        testAgo();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
