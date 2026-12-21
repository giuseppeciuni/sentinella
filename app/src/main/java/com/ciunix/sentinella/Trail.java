package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le regole delle posizioni salvate: che cosa si segna (tracker, cose da verificare, la rete di
 * ogni controllo, ogni altro apparecchio), quando una lettura si unisce alla riga di prima, per
 * quanto si tiene, e in che ordine si mostra. Il database è `TrailDb`; qui solo le decisioni,
 * così si collaudano senza telefono.
 *
 * <p>Nessuna classe Android: tutto si collauda su un PC.
 */
final class Trail {

    /** Tipi, in ordine di importanza: il numero più alto passa davanti. */
    static final int DEVICE = 0;
    static final int NETWORK = 1;
    static final int FINDING = 2;
    static final int TRACKER = 3;
    /** Un tracker sentito a più di FOLLOW_M dal primo posto: in cima a tutto. */
    static final int FOLLOWING = 4;

    static final long DAY_MS = 24L * 60L * 60L * 1000L;
    /** Scelte per la scadenza; un anno è il massimo per ogni tipo, deciso dal proprietario. */
    static final long[] KEEP_CHOICES = {
        DAY_MS, 7 * DAY_MS, 30 * DAY_MS, 91 * DAY_MS, 182 * DAY_MS, 365 * DAY_MS
    };
    static final long KEEP_MAX = 365 * DAY_MS;

    /** Da quanto lontano un tracker conta come «ti segue»: due zone accanto non bastano. */
    static final double FOLLOW_M = 1500;
    /** E da quanto tempo: un salto del GPS in un minuto non è un viaggio. */
    static final long FOLLOW_MIN_MS = 10L * 60L * 1000L;
    /**
     * Una lettura più incerta di così non conta per la distanza: la posizione dalla rete sbaglia
     * di chilometri, e un tracker fermo sembrerebbe viaggiare.
     */
    static final float TRAVEL_ACCURACY_M = 300f;
    /** Quante cose per pagina. */
    static final int PAGE = 50;
    /** Tetto delle righe: oltre, via le più vecchie degli apparecchi qualunque, poi le altre. */
    static final int MAX_POINTS = 200000;
    /** Quante cose segno da un controllo solo: una rete di albergo ne ha centinaia, non di più. */
    static final int MAX_PER_ROUND = 2000;
    static final int MAX_KEY = 120;
    static final int MAX_LABEL = 60;

    private Trail() {
    }

    /** Quanto si è spostata una cosa insieme al telefono, dalle posizioni salvate. */
    static final class Travel {
        /** Metri fra il primo posto e il più lontano, solo da letture precise. */
        double far = 0;
        int zones = 0;
        long first = 0;
        long last = 0;
    }

    /** Vero se un tracker è stato sentito lontano dal primo posto, e non in un attimo. */
    static boolean follows(Travel travel) {
        return travel != null && travel.far >= FOLLOW_M
            && travel.last - travel.first >= FOLLOW_MIN_MS;
    }

    /** «Sentito in 3 zone, la più lontana a 14 km dal primo posto, nell'arco di 2 ore». */
    static String travelText(Travel travel, Lang lang) {
        String span = Times.duration(travel.last - travel.first, lang);
        return lang.pick("Sentito in " + travel.zones + " zone, la più lontana a "
            + km(travel.far, lang) + " dal primo posto, nell'arco di " + span,
            "Heard in " + travel.zones + " areas, the farthest " + km(travel.far, lang)
            + " from the first place, over " + span);
    }

    /** «1,5 km» sotto i dieci chilometri, «14 km» sopra; con il punto in inglese. */
    static String km(double meters, Lang lang) {
        double value = Math.max(0, meters) / 1000.0;
        if (value >= 10) {
            return Math.round(value) + " km";
        }
        long tenths = Math.round(value * 10);
        String text = (tenths / 10) + lang.pick(",", ".") + (tenths % 10);
        return text + " km";
    }

    /** Una cosa sentita adesso: chiave come nel resto dell'app, tipo, nome da mostrare. */
    static final class Sighting {
        final String key;
        final int kind;
        final String label;

        Sighting(String key, int kind, String label) {
            this.key = key;
            this.kind = kind;
            this.label = label;
        }
    }

    // ---------------------------------------------------------------- che cosa si segna

    /**
     * Le cose di un controllo: ogni voce dell'esito (con il suo peso), gli apparecchi della rete,
     * i Bluetooth e le reti Wi-Fi nei paraggi, e la rete del controllo. Le voci sui rischi della
     * rete stessa non sono cose con un posto: la rete c'è già come NETWORK.
     */
    static List<Sighting> fromCheck(Verdict.Input input, Verdict verdict) {
        Map<String, Sighting> found = new LinkedHashMap<String, Sighting>();
        if (input == null) {
            return new ArrayList<Sighting>();
        }
        if (!input.networkKey.isEmpty()) {
            put(found, "net:" + input.networkKey, NETWORK, input.networkName);
        }
        if (verdict != null) {
            for (Verdict.Finding finding : verdict.findings) {
                if (finding.key.isEmpty() || finding.key.startsWith("risk:")) {
                    continue;
                }
                int kind = DEVICE;
                if (finding.tracker) {
                    kind = TRACKER;
                } else if (finding.level == Verdict.Level.ALERT
                    || finding.level == Verdict.Level.WARN) {
                    kind = FINDING;
                }
                String label = finding.name;
                if (label.isEmpty()) {
                    label = finding.title;
                }
                put(found, finding.key, kind, label);
            }
        }
        if (input.scan != null) {
            for (NetworkScanner.Device device : input.scan.devices) {
                if (!device.key.isEmpty()) {
                    put(found, device.key, DEVICE, device.getTitle(input.lang));
                }
            }
        }
        if (input.bluetooth != null) {
            for (RadioRules.BleDevice device : input.bluetooth) {
                put(found, "ble:" + device.address, kindOf(device), labelOf(device));
            }
        }
        if (input.networks != null) {
            for (RadioRules.WifiNet net : input.networks) {
                put(found, "wifi:" + net.bssid, DEVICE, net.ssid);
            }
        }
        return limit(found);
    }

    /** Ciò che sente l'ascolto dal vivo: solo Bluetooth, i tracker con il loro peso. */
    static List<Sighting> fromLive(List<RadioRules.BleDevice> devices) {
        Map<String, Sighting> found = new LinkedHashMap<String, Sighting>();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                put(found, "ble:" + device.address, kindOf(device), labelOf(device));
            }
        }
        return limit(found);
    }

    /** Il nome annunciato; per un tracker muto il suo tipo, «AirTag», che si legge meglio. */
    private static String labelOf(RadioRules.BleDevice device) {
        // Il nome può mancare del tutto: Android lo dà null a chi non lo annuncia
        if ((device.name == null || device.name.isEmpty()) && device.tracker != null) {
            return device.tracker.type;
        }
        return device.name;
    }

    private static int kindOf(RadioRules.BleDevice device) {
        if (device.tracker != null) {
            return TRACKER;
        }
        if (device.nameReason != null) {
            return FINDING;
        }
        return DEVICE;
    }

    /** Una chiave sola per cosa, con il peso più alto e il primo nome non vuoto. */
    private static void put(Map<String, Sighting> found, String key, int kind, String label) {
        String cleanKey = NetworkScanner.clean(key, MAX_KEY);
        if (cleanKey.isEmpty() || cleanKey.endsWith(":")) {
            return;
        }
        String cleanLabel = NetworkScanner.clean(label, MAX_LABEL);
        Sighting before = found.get(cleanKey);
        if (before != null) {
            int bestKind = Math.max(before.kind, kind);
            String bestLabel = before.label;
            if (bestLabel.isEmpty()) {
                bestLabel = cleanLabel;
            }
            found.put(cleanKey, new Sighting(cleanKey, bestKind, bestLabel));
            return;
        }
        found.put(cleanKey, new Sighting(cleanKey, kind, cleanLabel));
    }

    /** Al massimo MAX_PER_ROUND, i più importanti prima. */
    private static List<Sighting> limit(Map<String, Sighting> found) {
        List<Sighting> out = new ArrayList<Sighting>();
        for (int kind = TRACKER; kind >= DEVICE && out.size() < MAX_PER_ROUND; kind--) {
            for (Sighting sighting : found.values()) {
                if (sighting.kind == kind && out.size() < MAX_PER_ROUND) {
                    out.add(sighting);
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- righe

    /** Il giorno della lettura, contato dal 1970 nel fuso del telefono (offset in millisecondi). */
    static long day(long time, long offset) {
        return Math.floorDiv(time + offset, DAY_MS);
    }

    /**
     * Vero se una lettura nuova si unisce a una riga già scritta invece di aprirne un'altra: stessa
     * zona e stesso giorno. Per tracker e cose da verificare solo con l'ultima riga, così
     * andare e tornare lascia la strada fatta; per il resto con qualunque riga del giorno, così le
     * cuffie del vicino sentite tutta la notte sono una riga sola.
     */
    static boolean joins(int kind, boolean lastRow, String rowZone, long rowDay, String zone,
                         long today) {
        if (!rowZone.equals(zone) || rowDay != today) {
            return false;
        }
        return lastRow || kind < FINDING;
    }

    /** La distanza più grande dal primo posto, aggiornata con una zona nuova. */
    static double farther(double far, String firstZone, String zone) {
        double meters = Fix.zoneMeters(firstZone, zone);
        if (meters < 0) {
            return far;
        }
        return Math.max(far, meters);
    }

    /** Il peso con cui ordinare: un tracker che si è spostato con la persona sta sopra tutti. */
    static int rank(int kind, double far) {
        if (kind == TRACKER && far >= FOLLOW_M) {
            return FOLLOWING;
        }
        return Math.max(DEVICE, Math.min(TRACKER, kind));
    }

    /**
     * Per quanto si tengono le righe di un tipo: la scelta della persona se è una di quelle
     * ammesse, altrimenti un anno. Mai più di un anno.
     */
    static long keep(long chosen) {
        for (long choice : KEEP_CHOICES) {
            if (choice == chosen) {
                return chosen;
            }
        }
        return KEEP_MAX;
    }
}
