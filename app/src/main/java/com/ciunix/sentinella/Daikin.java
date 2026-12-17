package com.ciunix.sentinella;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Climatizzatori Daikin con la scheda Wi-Fi che risponde in casa (BRP069 e simili): due pagine
 * HTTP senza password, una per leggere e una per comandare, con campi "nome=valore". Chi comanda
 * deve rimandare tutti i campi, anche quelli che non cambia: si rimandano come sono arrivati.
 * Le schede con il firmware dal 2.8 in poi parlano un'altra lingua: DaikinJson.
 * Fonti: la descrizione di ael-code/daikin-control e la libreria fredrike/pydaikin, su GitHub;
 * Daikin non pubblica un documento.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Daikin extends Climate {

    static final int PORT = 80;
    /**
     * Si riconosce da qui e non da /common/basic_info, che a certe schede scappa con dentro
     * l'account e la password del proprietario: meglio non chiederla affatto.
     */
    private static final String STATE = "/aircon/get_control_info";
    private static final String SENSORS = "/aircon/get_sensor_info";
    private static final String COMMAND = "/aircon/set_control_info";
    private static final int LEVELS = 5;
    /** f_rate: A automatica, B silenziosa, da 3 a 7 i cinque gradini. */
    private static final String AUTO_AIR = "A";
    private static final String QUIET_AIR = "B";

    /** L'ultima lettura: ciò che un tasto non tocca torna indietro da qui. */
    private volatile Map<String, String> fields;

    private Daikin(Target target, Map<String, String> fields) {
        super(target, LEVELS);
        this.fields = fields;
    }

    static Dialect find(Target target) throws IOException {
        Line line = new Line(target);
        line.within(FIND_MS);
        try {
            Map<String, String> fields = parse(line.get(PORT, STATE));
            if (isState(fields)) {
                return new Daikin(target, fields);
            }
            return DaikinJson.find(target, line);
        } catch (IOException silent) {
            // Porta chiusa, o nessuna risposta in tempo: non è uno di questi
            return null;
        }
    }

    @Override
    String name(Lang lang) {
        return lang.pick("Climatizzatore Daikin", "Daikin air conditioner");
    }

    @Override
    List<RemoteKey> keys() {
        List<RemoteKey> keys = new ArrayList<RemoteKey>(allKeys());
        if (!fields.containsKey("f_rate")) {
            keys.remove(RemoteKey.FAN_UP);
            keys.remove(RemoteKey.FAN_DOWN);
        }
        return keys;
    }

    // ---------------------------------------------------------------- lettura

    /** I campi di una risposta, vuoto se non dice "ret=OK". */
    private static Map<String, String> parse(Web.Reply reply) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        if (!reply.isOk() || !reply.text.startsWith("ret=OK")) {
            return fields;
        }
        for (String field : reply.text.split(",")) {
            int equals = field.indexOf('=');
            // I valori tornano dentro un indirizzo: solo lettere, cifre, punti e lineette
            if (equals > 0 && field.substring(equals + 1).matches("[A-Za-z0-9.-]{1,10}")) {
                fields.put(field.substring(0, equals), field.substring(equals + 1));
            }
        }
        return fields;
    }

    /** Senza uno di questi quattro non si comanda: il comando li vuole tutti. */
    private static boolean isState(Map<String, String> fields) {
        return fields.containsKey("pow") && fields.containsKey("mode")
            && fields.containsKey("stemp") && fields.containsKey("shum");
    }

    @Override
    Status read(boolean all) throws IOException {
        Map<String, String> fresh = parse(line.get(PORT, STATE));
        if (!isState(fresh)) {
            throw new IOException("Stato del climatizzatore illeggibile");
        }
        fields = fresh;
        Status status = new Status();
        status.on = fresh.get("pow").equals("1");
        status.mode = mode(fresh.get("mode"));
        status.wanted = wanted(status.mode, fresh);
        if (fresh.containsKey("f_rate")) {
            status.air = level(fresh.get("f_rate"));
        }
        if (all) {
            status.room = degrees(parse(line.get(PORT, SENSORS)).get("htemp"));
        }
        return status;
    }

    /** I gradi chiesti: mentre deumidifica o muove solo aria non contano, anche se li scrive. */
    private static double wanted(RemoteKey mode, Map<String, String> fields) {
        if (mode == RemoteKey.DRY || mode == RemoteKey.FAN) {
            return Double.NaN;
        }
        return degrees(fields.get("stemp"));
    }

    /** NaN se al posto dei gradi c'è una lettera o una lineetta. */
    private static double degrees(String text) {
        if (text != null && text.matches("[0-9]{1,2}(\\.[0-9])?")) {
            return Double.parseDouble(text);
        }
        return Double.NaN;
    }

    private static int level(String rate) {
        if (rate.matches("[3-7]")) {
            return Integer.parseInt(rate) - 2;
        }
        if (rate.equals(QUIET_AIR)) {
            return 1;
        }
        return 0;
    }

    private static RemoteKey mode(String code) {
        switch (code) {
            case "0":
            case "1":
            case "7":
                return RemoteKey.AUTO;
            case "2":
                return RemoteKey.DRY;
            case "3":
                return RemoteKey.COOL;
            case "4":
                return RemoteKey.HEAT;
            case "6":
                return RemoteKey.FAN;
            default:
                return null;
        }
    }

    private static String code(RemoteKey mode) {
        switch (mode) {
            case DRY:
                return "2";
            case COOL:
                return "3";
            case HEAT:
                return "4";
            case FAN:
                return "6";
            default:
                return "0";
        }
    }

    // ---------------------------------------------------------------- comando

    @Override
    Reply send(RemoteKey key, Status next) throws IOException {
        Map<String, String> wanted = new LinkedHashMap<String, String>(fields);
        switch (key) {
            case ON:
                wanted.put("pow", "1");
                break;
            case OFF:
                wanted.put("pow", "0");
                break;
            case WARMER:
            case COOLER:
                wanted.put("stemp", String.valueOf(next.wanted));
                break;
            case FAN_UP:
            case FAN_DOWN:
                wanted.put("f_rate", rate(key, next.air));
                break;
            default:
                choose(wanted, code(next.mode));
                next.wanted = wanted(next.mode, wanted);
                if (wanted.containsKey("f_rate")) {
                    next.air = level(wanted.get("f_rate"));
                }
        }
        StringBuilder path = new StringBuilder(COMMAND);
        char mark = '?';
        for (String name : new String[] {"mode", "pow", "shum", "stemp", "f_rate", "f_dir",
            "f_dir_ud", "f_dir_lr"}) {
            // Gli ultimi quattro solo a chi li ha scritti: certe unità non li conoscono
            if (wanted.containsKey(name)) {
                path.append(mark).append(name).append('=').append(wanted.get(name));
                mark = '&';
            }
        }
        Web.Reply reply = line.get(PORT, path.toString());
        if (reply.isOk() && reply.text.startsWith("ret=OK")) {
            return Reply.DONE;
        }
        // Per esempio "ret=PARAM NG": capito, ma quel valore non lo accetta
        return Reply.REFUSED;
    }

    /** Dalla silenziosa, "meno aria" non deve salire al primo gradino. */
    private String rate(RemoteKey key, int level) {
        if (level == 0) {
            return AUTO_AIR;
        }
        if (key == RemoteKey.FAN_DOWN && QUIET_AIR.equals(fields.get("f_rate"))) {
            return QUIET_AIR;
        }
        return String.valueOf(level + 2);
    }

    /**
     * Passa a un modo riprendendo i gradi, l'umidità e l'aria dell'ultima volta in quel modo, che
     * l'unità ricorda in dt, dh e dfr con in coda il numero del modo.
     */
    private static void choose(Map<String, String> wanted, String mode) {
        wanted.put("mode", mode);
        wanted.put("pow", "1");
        String[][] memory = {{"stemp", "dt"}, {"shum", "dh"}, {"f_rate", "dfr"}};
        for (String[] row : memory) {
            String last = wanted.get(row[1] + mode);
            if (last != null && wanted.containsKey(row[0])) {
                wanted.put(row[0], last);
            }
        }
        // L'automatico ha tre numeri e il suo ricordo sta sotto gli altri due: serve venendo da
        // un modo senza gradi
        if (mode.equals("0") && Double.isNaN(degrees(wanted.get("stemp")))
                && wanted.containsKey("dt1")) {
            wanted.put("stemp", wanted.get("dt1"));
        }
    }
}
