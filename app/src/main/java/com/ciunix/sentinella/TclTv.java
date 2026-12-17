package com.ciunix.sentinella;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Le TV TCL con il sistema di TCL, senza Android né Roku (come le serie S69 e S79), e certe Thomson
 * fatte sulla stessa base. Prendono i tasti come piccoli messaggi XML sulla porta 4123, quelli
 * dell'app nScreen di TCL: senza password, senza permesso e senza conferme. Spente non ascoltano:
 * dalla rete si spengono soltanto, e per accenderle resta il segnale di risveglio della pagina.
 * Le TCL con Google TV o Android TV le comanda AndroidTv, quelle con Roku WebRemote.
 *
 * Il messaggio è quello catturato dall'app nScreen in https://github.com/featherbear/tcl-link, lo
 * stesso che mandano https://github.com/Zigazou/opentclremote e
 * https://github.com/Charykun/SymconTCLRemote. Quali tasti fanno qualcosa: la tabella provata su
 * una S69 in https://github.com/popeen/WebRemote-TCL-S69.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class TclTv extends Dialect {

    private static final int PORT = 4123;
    private static final int FIND_MS = 1400;
    private static final int PRESS_MS = 4000;
    /** Quanto si lascia alla TV per leggere il messaggio prima di chiudere: lei non conferma. */
    private static final int READ_MS = 400;

    private static final Map<RemoteKey, String> CODES = codes();

    private final Line line;

    private TclTv(Target target) {
        super(target);
        this.line = new Line(target);
    }

    /*
     * Solo i tasti che sulla S69 fanno qualcosa. Lì TR_KEY_HOME e TR_KEY_INPUT non fanno nulla: la
     * pagina iniziale è il portale del tasto «Smart TV», e gli ingressi li apre «Source». Dei tasti
     * della riproduzione funziona solo quello che fa partire e mette in pausa.
     */
    private static Map<RemoteKey, String> codes() {
        Map<RemoteKey, String> codes = new EnumMap<RemoteKey, String>(RemoteKey.class);
        codes.put(RemoteKey.OFF, "TR_KEY_POWER");
        codes.put(RemoteKey.UP, "TR_KEY_UP");
        codes.put(RemoteKey.DOWN, "TR_KEY_DOWN");
        codes.put(RemoteKey.LEFT, "TR_KEY_LEFT");
        codes.put(RemoteKey.RIGHT, "TR_KEY_RIGHT");
        codes.put(RemoteKey.OK, "TR_KEY_OK");
        codes.put(RemoteKey.BACK, "TR_KEY_BACK");
        codes.put(RemoteKey.HOME, "TR_KEY_SMARTTV");
        codes.put(RemoteKey.MENU, "TR_KEY_MAINMENU");
        codes.put(RemoteKey.INPUT, "TR_KEY_SOURCE");
        codes.put(RemoteKey.VOLUME_UP, "TR_KEY_VOL_UP");
        codes.put(RemoteKey.VOLUME_DOWN, "TR_KEY_VOL_DOWN");
        codes.put(RemoteKey.MUTE, "TR_KEY_MUTE");
        codes.put(RemoteKey.CHANNEL_UP, "TR_KEY_CH_UP");
        codes.put(RemoteKey.CHANNEL_DOWN, "TR_KEY_CH_DOWN");
        codes.put(RemoteKey.PLAY_PAUSE, "TR_KEY_PLAYPAUSE");
        for (int number = 0; number < 10; number++) {
            codes.put(RemoteKey.digit(number), "TR_KEY_" + number);
        }
        return codes;
    }

    /**
     * Guarda se la porta 4123 è aperta: si apre il collegamento e si richiude, senza mandare nulla.
     * La porta è registrata anche per Z-Wave (IANA): per questo in Dialects viene dopo i modi che
     * riconoscono l'apparecchio da una risposta.
     */
    static Dialect find(Target target) throws IOException {
        try {
            target.link.tcp(target.host, PORT, FIND_MS).close();
            return new TclTv(target);
        } catch (IOException closed) {
            return null;
        }
    }

    @Override
    String name(Lang lang) {
        return lang.pick("TV TCL", "TCL TV");
    }

    @Override
    List<RemoteKey> keys() {
        return new ArrayList<RemoteKey>(CODES.keySet());
    }

    /**
     * Ogni tasto su un collegamento nuovo, come fa SymconTCLRemote: uno tenuto aperto la TV lo
     * chiude da sé quando resta fermo (opentclremote).
     */
    @Override
    Reply press(RemoteKey key) throws IOException {
        String code = CODES.get(key);
        if (code == null) {
            return Reply.REFUSED;
        }
        line.within(PRESS_MS);
        line.say(PORT, message(code), READ_MS);
        return Reply.SENT;
    }

    /** Il messaggio di un tasto, scritto come lo scrive l'app nScreen. */
    static byte[] message(String code) {
        return ("<?xml version=\"1.0\" encoding=\"utf-8\"?><root><action name=\"setKey\" "
            + "eventAction=\"TR_DOWN\" keyCode=\"" + code + "\" /></root>")
            .getBytes(StandardCharsets.US_ASCII);
    }

    @Override
    void close() {
        line.cut();
    }
}
