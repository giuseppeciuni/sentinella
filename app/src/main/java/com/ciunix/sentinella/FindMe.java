package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * «Trova il telefono» dal tasto di un Bluetooth a basso consumo «È mio»: un portachiavi, un
 * telecomando. Due strade. La prima è lo standard (Find Me Profile, Bluetooth SIG): il telefono
 * offre il servizio Immediate Alert (0x1802) e l'apparecchio scrive nel suo Alert Level (0x2A06)
 * un byte, 0 basta, 1 leggero, 2 forte. La seconda la sceglie la persona: molti portachiavi
 * economici non scrivono nulla ma mandano una notizia da una loro funzione (spesso 0xFFE1), che
 * non è dello standard; vale solo quella che la persona ha scelto, mai una indovinata.
 *
 * Tutto ciò che arriva è ostile: chi non è scelto non suona, la misura dev'essere esatta, una
 * sveglia ogni pochi secondi al più, e il suono si ferma da solo dopo 30 secondi. Chiesto dal
 * proprietario (dicembre 2026).
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class FindMe {

    static final UUID ALERT_SERVICE = BleRules.id("1802");
    static final UUID ALERT_LEVEL = BleRules.id("2a06");
    /** Il suono più lungo: chi non trova il telefono in mezzo minuto ripreme il tasto. */
    static final long RING_MS = 30 * 1000L;
    /** Fra due sveglie: un tasto che ripete, o che manda «giù» e «su», non fa un coro. */
    static final long GAP_MS = 3 * 1000L;
    static final int MAX_KEYS = 8;
    /** Funzioni che notificano offerte alla scelta, per apparecchio. */
    static final int MAX_OFFERED = 12;
    /** Una notizia più lunga non è un tasto. */
    static final int MAX_NOTICE = 20;
    private static final int MAX_KEY = 40;
    private static final int MAX_NAME = 60;
    private static final Pattern TARGET = Pattern.compile(
        "gatt/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9]{1,2}");

    /** Che cosa fare dopo una notizia dall'apparecchio. */
    enum Act { RING, STOP, NOTHING }

    /** Un apparecchio scelto. */
    static final class Choice {
        final String name;
        /** La funzione che la persona ha scelto per il tasto, vuota se solo lo standard. */
        String button = "";
        /** Le funzioni che notificano, viste all'ultimo collegamento. */
        final List<String> offered = new ArrayList<String>();

        Choice(String name) {
            this.name = name;
        }
    }

    private final Map<String, Choice> choices = new LinkedHashMap<String, Choice>();

    boolean isEmpty() {
        return choices.isEmpty();
    }

    boolean isWatched(String key) {
        return choices.containsKey(key);
    }

    List<String> keys() {
        return new ArrayList<String>(choices.keySet());
    }

    boolean watch(String key, String name) {
        if (key.length() > MAX_KEY || key.indexOf('|') >= 0 || key.indexOf('\n') >= 0
                || choices.containsKey(key) || choices.size() >= MAX_KEYS) {
            return false;
        }
        String clean = name.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        if (clean.length() > MAX_NAME) {
            clean = clean.substring(0, MAX_NAME);
        }
        choices.put(key, new Choice(clean));
        return true;
    }

    void unwatch(String key) {
        choices.remove(key);
    }

    String nameOf(String key) {
        Choice choice = choices.get(key);
        if (choice == null) {
            return "";
        }
        return choice.name;
    }

    String buttonOf(String key) {
        Choice choice = choices.get(key);
        if (choice == null) {
            return "";
        }
        return choice.button;
    }

    List<String> offered(String key) {
        Choice choice = choices.get(key);
        if (choice == null) {
            return new ArrayList<String>();
        }
        return new ArrayList<String>(choice.offered);
    }

    /** Ciò che l'apparecchio dice di avere: solo nomi ben fatti, e non troppi. */
    void offer(String key, List<String> targets) {
        Choice choice = choices.get(key);
        if (choice == null) {
            return;
        }
        choice.offered.clear();
        for (String target : targets) {
            if (choice.offered.size() == MAX_OFFERED) {
                break;
            }
            if (isTarget(target) && !choice.offered.contains(target)) {
                choice.offered.add(target);
            }
        }
    }

    /** Vuoto toglie la scelta; altrimenti solo una funzione che l'apparecchio ha offerto. */
    boolean setButton(String key, String target) {
        Choice choice = choices.get(key);
        if (choice == null) {
            return false;
        }
        if (target.isEmpty() || choice.offered.contains(target)) {
            choice.button = target;
            return true;
        }
        return false;
    }

    static boolean isTarget(String target) {
        return TARGET.matcher(target).matches();
    }

    /**
     * Il nome per chi legge di una funzione salvata come «gatt/servizio/funzione/numero»: il
     * numero e il servizio, perché la persona la ritrovi nelle istruzioni del portachiavi. Non
     * BleRules.name: per 0xFFE1 direbbe «Porta seriale», ed è quasi sempre il tasto.
     */
    static String nameOfTarget(String target, Lang lang) {
        if (!isTarget(target)) {
            return target;
        }
        String[] parts = target.split("/");
        try {
            String name = lang.pick("Funzione ", "Function ")
                + shortName(UUID.fromString(parts[2])) + lang.pick(", servizio ", ", service ")
                + shortName(UUID.fromString(parts[1]));
            int number = Integer.parseInt(parts[3]);
            if (number > 0) {
                name = name + " (" + (number + 1) + ")";
            }
            return name;
        } catch (IllegalArgumentException e) {
            return target;
        }
    }

    private static String shortName(UUID id) {
        if (BleRules.codeOf(id) >= 0) {
            return BleRules.shortOf(id);
        }
        return id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /** «gatt/servizio/funzione/numero» di una funzione vista adesso. */
    static String targetOf(UUID service, UUID id, int number) {
        return ("gatt/" + service + "/" + id + "/" + number).toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- campanello

    /** Lo stato del suono: vive solo finché vive il servizio, e non si salva. */
    static final class Bell {
        private boolean ringing = false;
        private long rangAt = 0;
        private boolean ever = false;
        private String ringer = "";

        boolean isRinging() {
            return ringing;
        }

        /** Chi l'ha fatto suonare, per la notifica. */
        String ringer() {
            return ringer;
        }

        /**
         * Una scrittura sul nostro Alert Level. Lo standard la vuole senza risposta, di un byte;
         * scritture a pezzi o da un'altra posizione non sono di un portachiavi.
         */
        Act written(FindMe choices, String key, UUID characteristic, boolean prepared,
                    int offset, byte[] value, long now) {
            if (!choices.isWatched(key) || !ALERT_LEVEL.equals(characteristic) || prepared
                    || offset != 0 || value == null || value.length != 1) {
                return Act.NOTHING;
            }
            int level = value[0] & 0xFF;
            if (level == 0) {
                if (ringing) {
                    ringing = false;
                    return Act.STOP;
                }
                return Act.NOTHING;
            }
            if (level > 2) {
                return Act.NOTHING;
            }
            return ring(key, now);
        }

        /**
         * Una notizia da una funzione dell'apparecchio: vale solo quella scelta. Mentre suona,
         * il tasto premuto di nuovo lo ferma, ma non il «su» dello stesso tocco.
         */
        Act notified(FindMe choices, String key, String target, byte[] value, long now) {
            String button = choices.buttonOf(key);
            if (button.isEmpty() || !button.equals(target) || value == null
                    || value.length == 0 || value.length > MAX_NOTICE) {
                return Act.NOTHING;
            }
            if (ringing) {
                if (now - rangAt >= GAP_MS) {
                    ringing = false;
                    return Act.STOP;
                }
                return Act.NOTHING;
            }
            return ring(key, now);
        }

        private Act ring(String key, long now) {
            if (ringing || (ever && now - rangAt < GAP_MS && now >= rangAt)) {
                return Act.NOTHING;
            }
            ringing = true;
            ever = true;
            rangAt = now;
            ringer = key;
            return Act.RING;
        }

        /** Vero se suona da più di RING_MS: va fermato. */
        boolean expired(long now) {
            return ringing && (now - rangAt >= RING_MS || now < rangAt);
        }

        /** Fermato dalla persona, dal tempo o dall'app aperta. */
        void stopped() {
            ringing = false;
        }
    }

    // ---------------------------------------------------------------- salvataggio

    /** Una riga per apparecchio: «chiave|nome|funzione scelta|offerte separate da virgole». */
    String serialize() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Choice> entry : choices.entrySet()) {
            Choice choice = entry.getValue();
            out.append(entry.getKey()).append('|').append(choice.name).append('|')
                .append(choice.button).append('|');
            for (int index = 0; index < choice.offered.size(); index++) {
                if (index > 0) {
                    out.append(',');
                }
                out.append(choice.offered.get(index));
            }
            out.append('\n');
        }
        return out.toString();
    }

    /** Il testo salvato è dell'app, ma un file rovinato non deve far danni. */
    static FindMe parse(String text) {
        FindMe findMe = new FindMe();
        if (text == null) {
            return findMe;
        }
        for (String line : text.split("\n")) {
            String[] fields = line.split("\\|", -1);
            if (fields.length != 4 || fields[0].isEmpty() || !findMe.watch(fields[0], fields[1])) {
                continue;
            }
            List<String> offered = new ArrayList<String>();
            if (!fields[3].isEmpty()) {
                for (String target : fields[3].split(",")) {
                    offered.add(target);
                }
            }
            findMe.offer(fields[0], offered);
            findMe.setButton(fields[0], fields[2]);
        }
        return findMe;
    }
}
