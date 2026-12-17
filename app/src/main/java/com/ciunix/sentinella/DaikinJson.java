package com.ciunix.sentinella;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Locale;

/**
 * Climatizzatori Daikin con il firmware della scheda dal 2.8 in poi: una pagina sola, a cui si
 * mandano domande e comandi in JSON. Lo stato è un albero di nodi con nomi a codice e valori in
 * esadecimale; un comando scrive solo i nodi che cambia.
 * Fonte: la libreria fredrike/pydaikin su GitHub (daikin_brp084.py e le risposte vere che
 * raccoglie); Daikin non pubblica un documento.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class DaikinJson extends Climate {

    private static final String PAGE = "/dsiot/multireq";
    private static final String UNIT = "/dsiot/edge/adr_0100.dgc_status";
    private static final String QUESTION = "{\"requests\": [{\"op\": 2, \"to\": \"" + UNIT
        + "?filter=pv,pt,md\"}]}";
    private static final int LEVELS = 5;
    /** Risposta a un comando accettato. */
    private static final int WRITTEN = 2004;
    private static final String POWER = "e_A002/p_01";
    private static final String MODE = "e_3001/p_01";
    private static final String ROOM = "e_A00B/p_01";

    /** I nodi dell'ultima lettura, sotto l'unità interna (e_1002). */
    private Json unit;

    private DaikinJson(Target target, Json unit) {
        super(target, LEVELS);
        this.unit = unit;
    }

    static Dialect find(Target target, Line line) throws IOException {
        Json unit = ask(line);
        if (value(unit, POWER).isEmpty() || value(unit, MODE).isEmpty()) {
            return null;
        }
        return new DaikinJson(target, unit);
    }

    @Override
    String name(Lang lang) {
        return lang.pick("Climatizzatore Daikin", "Daikin air conditioner");
    }

    @Override
    List<RemoteKey> keys() {
        return allKeys();
    }

    // ---------------------------------------------------------------- lettura

    /** L'unità interna, vuota se questa pagina non c'è. */
    private static Json ask(Line line) throws IOException {
        Json answer;
        try {
            answer = post(line, QUESTION, line.left() / 2);
        } catch (SocketTimeoutException missed) {
            // Queste schede ogni tanto perdono una domanda e rispondono a quella dopo. Una
            // lettura si può ripetere; un comando mai
            answer = post(line, QUESTION, line.left());
        }
        return child(answer.get("pc"), "e_1002");
    }

    /** La parte della risposta che riguarda l'unità interna. */
    private static Json post(Line line, String body, int atMost) throws IOException {
        Web.Reply reply = line.ask(Daikin.PORT, "POST", PAGE,
            "Content-Type: application/json\r\n", body, atMost);
        if (!reply.isOk()) {
            return Json.NONE;
        }
        Json answers = Json.parse(reply.text).get("responses");
        for (int index = 0; index < answers.size(); index++) {
            if (answers.at(index).get("fr").text().equals(UNIT)) {
                return answers.at(index);
            }
        }
        return Json.NONE;
    }

    /** Il nodo con quel nome. Certi firmware ne mandano anche senza nome: si saltano. */
    private static Json child(Json node, String name) {
        Json children = node.get("pch");
        for (int index = 0; index < children.size(); index++) {
            if (children.at(index).get("pn").text().equals(name)) {
                return children.at(index);
            }
        }
        return Json.NONE;
    }

    /** Il valore di un nodo, "gruppo/voce", in maiuscolo; vuoto se manca. */
    private static String value(Json unit, String path) {
        Json node = unit;
        for (String name : path.split("/")) {
            node = child(node, name);
        }
        String text = node.get("pv").text();
        if (text.matches("([0-9a-fA-F]{2}){1,4}")) {
            return text.toUpperCase(Locale.ROOT);
        }
        return "";
    }

    @Override
    Status read(boolean all) throws IOException {
        Json fresh = ask(line);
        String power = value(fresh, POWER);
        if (power.isEmpty() || value(fresh, MODE).isEmpty()) {
            throw new IOException("Stato del climatizzatore illeggibile");
        }
        unit = fresh;
        Status status = new Status();
        status.on = !power.equals("00");
        status.mode = mode(value(fresh, MODE));
        status.wanted = wanted(status.mode);
        status.air = air(status.mode);
        String room = value(fresh, ROOM);
        if (!room.isEmpty()) {
            // Un byte con il segno, in gradi interi
            status.room = (byte) Integer.parseInt(room.substring(0, 2), 16);
        }
        return status;
    }

    private static RemoteKey mode(String code) {
        switch (code) {
            case "0300":
                return RemoteKey.AUTO;
            case "0200":
                return RemoteKey.COOL;
            case "0100":
                return RemoteKey.HEAT;
            case "0500":
                return RemoteKey.DRY;
            case "0000":
                return RemoteKey.FAN;
            default:
                return null;
        }
    }

    private static String code(RemoteKey mode) {
        switch (mode) {
            case COOL:
                return "0200";
            case HEAT:
                return "0100";
            case DRY:
                return "0500";
            case FAN:
                return "0000";
            default:
                return "0300";
        }
    }

    /** Dove un modo tiene i suoi gradi e la sua aria; vuoto se in quel modo non si scelgono. */
    private static String degreesNode(RemoteKey mode) {
        if (mode == RemoteKey.COOL) {
            return "p_02";
        }
        if (mode == RemoteKey.HEAT) {
            return "p_03";
        }
        if (mode == RemoteKey.AUTO) {
            return "p_1D";
        }
        return "";
    }

    private static String airNode(RemoteKey mode) {
        if (mode == RemoteKey.COOL) {
            return "p_09";
        }
        if (mode == RemoteKey.HEAT) {
            return "p_0A";
        }
        if (mode == RemoteKey.AUTO) {
            return "p_26";
        }
        if (mode == RemoteKey.FAN) {
            return "p_28";
        }
        return "";
    }

    /** I gradi chiesti in un modo: un byte, in mezzi gradi. */
    private double wanted(RemoteKey mode) {
        String text = value(unit, "e_3001/" + degreesNode(mode));
        if (text.isEmpty()) {
            return Double.NaN;
        }
        return Integer.parseInt(text.substring(0, 2), 16) / 2.0;
    }

    /** L'aria in un modo: "0A00" automatica, "0B00" silenziosa, da "0300" a "0700" i gradini. */
    private int air(RemoteKey mode) {
        String text = value(unit, "e_3001/" + airNode(mode));
        if (text.matches("0[3-7]00")) {
            return text.charAt(1) - '0' - 2;
        }
        if (text.equals("0A00")) {
            return 0;
        }
        if (text.equals("0B00")) {
            return 1;
        }
        return UNKNOWN;
    }

    // ---------------------------------------------------------------- comando

    @Override
    Reply send(RemoteKey key, Status next) throws IOException {
        String nodes;
        switch (key) {
            case ON:
                nodes = group("e_A002", "p_01", "01");
                break;
            case OFF:
                nodes = group("e_A002", "p_01", "00");
                break;
            case WARMER:
            case COOLER:
                nodes = group("e_3001", degreesNode(next.mode),
                    String.format(Locale.ROOT, "%02x", (int) (next.wanted * 2)));
                break;
            case FAN_UP:
            case FAN_DOWN:
                nodes = group("e_3001", airNode(next.mode), rate(key, next));
                break;
            default:
                nodes = group("e_A002", "p_01", "01") + ", "
                    + group("e_3001", "p_01", code(next.mode));
                next.wanted = wanted(next.mode);
                next.air = air(next.mode);
        }
        Json answer = post(line, "{\"requests\": [{\"op\": 3, \"pc\": {\"pn\": \"dgc_status\", "
            + "\"pch\": [{\"pn\": \"e_1002\", \"pch\": [" + nodes + "]}]}, \"to\": \"" + UNIT
            + "\"}]}", line.left());
        if (answer.get("rsc").number(0) == WRITTEN) {
            return Reply.DONE;
        }
        return Reply.REFUSED;
    }

    private static String group(String group, String node, String value) {
        return "{\"pn\": \"" + group + "\", \"pch\": [{\"pn\": \"" + node + "\", \"pv\": \""
            + value + "\"}]}";
    }

    /** Dalla silenziosa, "meno aria" non deve salire al primo gradino. */
    private String rate(RemoteKey key, Status next) {
        if (next.air == 0) {
            return "0A00";
        }
        String now = value(unit, "e_3001/" + airNode(next.mode));
        if (key == RemoteKey.FAN_DOWN && now.equals("0B00")) {
            return now;
        }
        return "0" + (next.air + 2) + "00";
    }
}
