package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Che cosa si può fare con una porta aperta, dopo che «Porte e protocolli» l'ha guardata. Non apre
 * nulla e non fa domande nuove: sceglie solo i pulsanti. Riconosciuto vuol dire che il servizio ha
 * risposto come quel protocollo; dal numero, solo che di solito su quella porta c'è quello.
 * Lo schermo VNC comanda l'apparecchio: solo per uno della persona (own), come il Telecomando.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Services {

    /** Porta del desktop remoto di Windows. */
    static final int RDP_PORT = 3389;

    enum Kind {
        /** La pagina, nel browser isolato dell'app. */
        WEB,
        /** Una richiesta GET e ciò che risponde: stato, intestazioni, titolo, certificato. */
        HTTP,
        /** Lo schermo, dentro l'app. */
        VNC,
        /** Il desktop remoto di Windows, con un'altra app. */
        RDP,
        /** Solo l'indirizzo, da usare dove si vuole. */
        COPY
    }

    /** Un pulsante per una porta. */
    static class Action {
        final Kind kind;
        final int port;
        final boolean secure;
        /** Vero se il servizio ha risposto; falso se lo dice solo il numero della porta. */
        final boolean sure;
        /** Vero se c'è ma serve «Lo conosco»: si mostra spento, con il perché. */
        final boolean locked;

        Action(Kind kind, int port, boolean secure, boolean sure, boolean locked) {
            this.kind = kind;
            this.port = port;
            this.secure = secure;
            this.sure = sure;
            this.locked = locked;
        }
    }

    private Services() {
    }

    /** I pulsanti di una porta; vuoto per l'UDP, che non ha nulla da aprire. */
    static List<Action> of(Ports.Open open, boolean own) {
        List<Action> actions = new ArrayList<Action>();
        if (open == null || open.udp) {
            return actions;
        }
        String protocol = open.protocol.toUpperCase(Locale.ROOT);
        boolean sure = open.how == Ports.How.ANSWER;
        if (protocol.equals("VNC")) {
            actions.add(new Action(Kind.VNC, open.port, false, sure, !own));
            actions.add(new Action(Kind.COPY, open.port, false, sure, false));
            return actions;
        }
        if (protocol.equals("RDP") || open.port == RDP_PORT) {
            actions.add(new Action(Kind.RDP, open.port, false, sure, false));
            actions.add(new Action(Kind.COPY, open.port, false, sure, false));
            return actions;
        }
        // «VNC-HTTP» è la pagina web di un VNC vecchio: resta una pagina
        if (protocol.contains("HTTP")) {
            boolean secure = open.secure || protocol.contains("HTTPS");
            actions.add(new Action(Kind.WEB, open.port, secure, sure, false));
            actions.add(new Action(Kind.HTTP, open.port, secure, sure, false));
            return actions;
        }
        actions.add(new Action(Kind.COPY, open.port, open.secure, sure, false));
        return actions;
    }

    /** L'indirizzo da copiare: «192.168.1.20:8080». */
    static String address(String ip, int port) {
        if (ip.contains(":")) {
            return "[" + ip + "]:" + port;
        }
        return ip + ":" + port;
    }

    /** L'indirizzo della pagina, per il browser dell'app. */
    static String page(String ip, int port, boolean secure) {
        String scheme = "http://";
        if (secure) {
            scheme = "https://";
        }
        return scheme + address(ip, port) + "/";
    }

    /**
     * L'indirizzo per un'app di desktop remoto, nella forma che Microsoft documenta per i suoi
     * client («rdp://full%20address=s:host:porta»). Niente utente né password.
     */
    static String rdp(String ip, int port) {
        return "rdp://full%20address=s:" + address(ip, port);
    }
}
