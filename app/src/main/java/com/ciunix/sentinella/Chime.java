package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Le regole per far suonare un tracker trovato. I produttori lo permettono a chiunque, senza
 * account, proprio perché chi è seguito di nascosto possa trovarlo. Qui c'è solo quella funzione:
 * nessun comando riservato al proprietario, nessuna richiesta di identità, e nessun comando che
 * il produttore non offra apertamente, come quello dei vecchi Pebblebee.
 * Se suonare lo decide sempre il tracker: vicino al suo proprietario di solito rifiuta.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Chime {

    /** Una funzione sonora: dove si scrive, che cosa, e se il tracker risponde. */
    public enum Function {
        /**
         * Formato comune contro il tracciamento indesiderato. Servizio, caratteristica e codici
         * (Sound_Start 0x0300, Sound_Stop 0x0301, byte meno significativo per primo) vengono
         * dalla bozza IETF draft-ietf-dult-accessory-protocol, paragrafi 3.11 e 3.13.4.
         */
        DULT("15190001-12F4-C226-88ED-2AC5579F2A85", "8E0C0001-1D68-FB92-BF61-48377421680E",
            new byte[] {0x00, 0x03}, new byte[] {0x01, 0x03}, true),
        /**
         * Accessori Dov'è di altre marche e AirPods: gli stessi codici con un byte 0x01 davanti.
         * Riferimento pubblico: il codice di AirGuard (seemoo-lab), AppleFindMy.kt.
         */
        FIND_MY("0000FD44-0000-1000-8000-00805F9B34FB", "4F860003-943B-49EF-BED4-2F730304427A",
            new byte[] {0x01, 0x00, 0x03}, new byte[] {0x01, 0x01, 0x03}, true),
        /**
         * AirTag di prima generazione: un byte solo, nessuna risposta e nessun modo di fermarlo.
         * Quando ha finito è lui a chiudere il collegamento. Riferimento: AirGuard, come sopra.
         */
        AIRTAG("7DFC9000-7D1C-4951-86AA-8D9728F8D66C", "7DFC9001-7D1C-4951-86AA-8D9728F8D66C",
            new byte[] {(byte) 0xAF}, null, false);

        public final UUID service;
        public final UUID characteristic;
        public final byte[] start;
        /** Comando per smettere, null se non esiste. */
        public final byte[] stop;
        /** Vero se risponde ai comandi: le risposte vanno accese prima di mandarne uno. */
        public final boolean answers;

        Function(String service, String characteristic, byte[] start, byte[] stop,
                 boolean answers) {
            this.service = UUID.fromString(service);
            this.characteristic = UUID.fromString(characteristic);
            this.start = start;
            this.stop = stop;
            this.answers = answers;
        }
    }

    /** Che cosa ha detto il tracker. */
    public enum Reply {
        /** Sta suonando: ha accettato, oppure suonava già. */
        RINGING,
        /** Non suona: di solito il proprietario è vicino, o lo era fino a poco fa. */
        REFUSED,
        /** Ha finito di suonare. */
        FINISHED,
        /** Ha ricevuto il comando di smettere. */
        HUSHED,
        /** Non ha capito il comando: un'altra funzione, forse; il proprietario non c'entra. */
        MISUNDERSTOOD,
        /** Nulla che si capisca: non vale né come un sì né come un no. */
        UNCLEAR
    }

    /** Se ha senso proporre di farlo suonare. */
    public enum Offer {
        /** È lontano dal suo proprietario: dovrebbe accettare. */
        YES,
        /** Non dichiara se il proprietario è vicino: può rifiutare. */
        MAYBE,
        /** Non suona per chi non è il proprietario, o non adesso: lo spiega whyNot. */
        NO
    }

    // Codici delle risposte e degli esiti: stessa bozza IETF, tabelle 18 e 19
    private static final int SOUND_START = 0x0300;
    private static final int SOUND_STOP = 0x0301;
    private static final int COMMAND_RESPONSE = 0x0302;
    private static final int SOUND_COMPLETED = 0x0303;
    private static final int SUCCESS = 0x0000;
    /** A chi chiede di suonare risponde così chi sta già suonando. */
    private static final int INVALID_STATE = 0x0001;
    /** Il no di chi ha vicino il proprietario (o non sa suonare): l'unico vero rifiuto. */
    private static final int INVALID_COMMAND = 0xFFFF;

    private static final String AIRTAG_TYPE = "AirTag";
    private static final String AIRPODS_TYPE = "AirPods";
    /** Un Tile non suona per gli altri: per il proprietario, con la sua chiave, c'è TileTalk. */
    static final String TILE_TYPE = "Tile";
    /** Tipi, come li chiama RadioRules, che offrono la funzione a chiunque li trovi. */
    private static final List<String> OPEN_TYPES = Arrays.asList(AIRTAG_TYPE, AIRPODS_TYPE,
        "Accessorio della rete Apple Dov'è", "Tracker", "Tracker della rete Apple",
        "Tracker della rete Google", "Tracker Google Find Hub");

    // ---------------------------------------------------------------- a chi si può chiedere

    public static Offer offer(RadioRules.Tracker tracker) {
        if (!OPEN_TYPES.contains(tracker.type)
                || tracker.state == RadioRules.OwnerState.NEAR_OWNER) {
            return Offer.NO;
        }
        if (tracker.state == RadioRules.OwnerState.UNKNOWN) {
            return Offer.MAYBE;
        }
        return Offer.YES;
    }

    /** Perché non lo propongo, e che cosa si può fare invece. */
    public static String whyNot(RadioRules.Tracker tracker, Lang lang) {
        if (tracker.type.equals("Samsung SmartTag")) {
            return lang.pick("Uno SmartTag non suona su richiesta di altre app. Può farlo l'app "
                + "SmartThings di Samsung, con la ricerca dei tag sconosciuti («Unknown tag "
                + "alerts»).",
                "A SmartTag does not ring for other apps. Samsung's SmartThings app can make it "
                + "ring, with “Unknown tag alerts”.");
        }
        if (tracker.type.equals(TILE_TYPE)) {
            return lang.pick("Un Tile suona solo per il suo proprietario. Se non è tuo, l'app Tile "
                + "può dirti se ce n'è uno che si sposta con te: la funzione è «Scan and Secure».",
                "A Tile only rings for its owner. If it is not yours, the Tile app can tell you "
                + "whether one is moving along with you: the function is “Scan and Secure”.");
        }
        if (tracker.type.equals("Chipolo")) {
            return lang.pick("Questo Chipolo usa la rete del suo produttore: suona solo per il "
                + "proprietario, dalla sua app.",
                "This Chipolo uses its maker's own network: it only rings for its owner, from "
                + "their app.");
        }
        if (tracker.state == RadioRules.OwnerState.NEAR_OWNER) {
            return lang.pick("Adesso dichiara di avere vicino il suo proprietario, e così non "
                + "suona per gli altri. Può accettare quando ne resta lontano per circa mezz'ora.",
                "Right now it says its owner is nearby, so it does not ring for others. It may "
                + "accept once it has been away from its owner for about half an hour.");
        }
        return lang.pick("Questo tracker non dichiara una funzione per farlo suonare aperta a "
            + "tutti.", "This tracker does not declare a ring function open to everyone.");
    }

    // ---------------------------------------------------------------- che cosa dirgli

    /**
     * Funzioni da provare, in ordine, fra quelle che il tracker offre davvero. Contano i servizi
     * trovati dopo il collegamento e non l'annuncio: un AirTag di seconda generazione, per
     * esempio, si annuncia come un accessorio qualunque.
     */
    public static List<Function> functions(RadioRules.Tracker tracker, Collection<UUID> services) {
        Function[] order = {Function.DULT, Function.FIND_MY, Function.AIRTAG};
        if (tracker.type.equals(AIRTAG_TYPE)) {
            order = new Function[] {Function.AIRTAG, Function.DULT, Function.FIND_MY};
        } else if (tracker.type.equals(AIRPODS_TYPE)) {
            order = new Function[] {Function.FIND_MY, Function.DULT, Function.AIRTAG};
        }
        List<Function> found = new ArrayList<Function>();
        for (Function function : order) {
            if (services.contains(function.service)) {
                found.add(function);
            }
        }
        return found;
    }

    /** Gli AirTag chiudono in fretta il collegamento con chi non li usa: non bisogna indugiare. */
    public static boolean isHasty(RadioRules.Tracker tracker) {
        return tracker.type.equals(AIRTAG_TYPE);
    }

    /**
     * Legge una risposta. Arriva da un apparecchio sconosciuto: se è corta o strana vale come
     * nessuna risposta, mai come un sì.
     */
    public static Reply read(Function function, byte[] value) {
        // Chi non ha risposte accese e parla lo stesso non va creduto
        if (!function.answers) {
            return Reply.UNCLEAR;
        }
        int from = 0;
        // Per FIND_MY la forma delle risposte è dedotta da quella dei comandi: il byte in più
        // davanti è probabile, non certo
        if (function == Function.FIND_MY && value.length > 0 && value[0] == 0x01) {
            from = 1;
        }
        int code = number(value, from);
        if (code == SOUND_COMPLETED) {
            return Reply.FINISHED;
        }
        int command = number(value, from + 2);
        int status = number(value, from + 4);
        if (code != COMMAND_RESPONSE || status < 0) {
            return Reply.UNCLEAR;
        }
        if (command == SOUND_STOP) {
            return Reply.HUSHED;
        }
        if (command != SOUND_START) {
            return Reply.UNCLEAR;
        }
        if (status == SUCCESS || status == INVALID_STATE) {
            return Reply.RINGING;
        }
        if (status == INVALID_COMMAND) {
            return Reply.REFUSED;
        }
        // Configurazione, lunghezza o parametro sbagliati: il comando non era nella sua lingua
        return Reply.MISUNDERSTOOD;
    }

    /** Due byte, il meno significativo per primo; -1 se il messaggio finisce prima. */
    private static int number(byte[] value, int at) {
        if (at + 2 > value.length) {
            return -1;
        }
        return (value[at] & 0xFF) | ((value[at + 1] & 0xFF) << 8);
    }
}
