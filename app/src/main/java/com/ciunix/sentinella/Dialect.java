package com.ciunix.sentinella;

import java.io.IOException;
import java.net.InetAddress;
import java.util.List;

/**
 * Un modo di comandare un apparecchio della rete di casa: uno standard aperto, o la lingua di una
 * marca. Ogni sottoclasse ne parla uno solo e ha un metodo
 * {@code static Dialect find(Target target) throws IOException} che dice se l'apparecchio lo
 * parla: domande di sola lettura, al massimo tre secondi, nulla che si veda o si senta
 * sull'apparecchio; null se non lo parla.
 *
 * Regole per tutte. Si parla solo con l'indirizzo di Target, mai con un altro che l'apparecchio
 * suggerisce. Un tasto è un comando: se non arriva non si ripete da solo. Nessuna password si
 * prova o si indovina: se serve un permesso, lo dà la persona sullo schermo dell'apparecchio.
 * Ciò che arriva è ostile: misura, numero e tempo hanno un limite.
 *
 * open, enter e press bloccano: si chiamano da un thread a parte, uno per volta.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class Dialect {

    /** L'apparecchio da comandare, e come ci si arriva. */
    static class Target {
        final Link link;
        final InetAddress host;
        final Memory memory;

        Target(Link link, InetAddress host, Memory memory) {
            this.link = link;
            this.host = host;
            this.memory = memory;
        }
    }

    /**
     * Che cosa ricordare di questo apparecchio fra una volta e l'altra: il gettone o la chiave
     * che ci ha dato dopo il permesso. Sul telefono sta cifrato.
     */
    interface Memory {
        /** Null se non c'è. */
        String get(String name);

        /** Con null lo si dimentica. */
        void put(String name, String value);
    }

    /** Ciò che serve dalla persona mentre ci si collega. Chiamato dal thread di open(). */
    interface Prompt {
        /** Sullo schermo dell'apparecchio c'è una domanda: aspetto che qualcuno risponda di sì. */
        void onConsent();
    }

    /** Come è andata. */
    enum Reply {
        /** L'apparecchio ha risposto di sì. */
        DONE,
        /** Spedito: questo modo di parlare non dà conferme. */
        SENT,
        /** Ha risposto di no, o la persona non ha dato il permesso. */
        REFUSED,
        /** Solo da open(): l'apparecchio mostra un codice, da passare a enter(). */
        CODE
    }

    final Target target;

    Dialect(Target target) {
        this.target = target;
    }

    /** Come si presenta a chi legge: "TV Samsung", "Climatizzatore Daikin". */
    abstract String name(Lang lang);

    /** I tasti che l'apparecchio accetta. Può cambiare dopo open(). */
    abstract List<RemoteKey> keys();

    /**
     * Si collega, se serve un collegamento. Qui, e non in find(), può comparire una domanda sullo
     * schermo dell'apparecchio: prima di aspettare la risposta si avvisa prompt.
     */
    Reply open(Prompt prompt) throws IOException {
        return Reply.DONE;
    }

    /**
     * Il codice letto sullo schermo dell'apparecchio, dopo che open() ha risposto CODE. REFUSED se
     * non è quello: si può riscrivere. Se l'apparecchio non lo aspetta più dà un errore, e si
     * ricomincia da open().
     */
    Reply enter(String code) throws IOException {
        return Reply.REFUSED;
    }

    /** Manda un tasto, una volta sola. */
    abstract Reply press(RemoteKey key) throws IOException;

    /** Che cosa dice di sé adesso: "Acceso, freddo, 24°", "Volume 23". Vuoto se non lo dice. */
    String state(Lang lang) {
        return "";
    }

    /** Chiude tutto. Da qualunque thread: ciò che era in corso finisce con un errore. */
    void close() {
    }
}
