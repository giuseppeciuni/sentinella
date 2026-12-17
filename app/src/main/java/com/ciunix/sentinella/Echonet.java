package com.ciunix.sentinella;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ECHONET Lite, lo standard aperto degli apparecchi di casa giapponesi: climatizzatori di molte
 * marche, e luci. Pacchetti UDP senza password; ogni apparecchio è un oggetto con delle
 * proprietà, ognuna un numero di un byte. Un comando nomina solo le proprietà che cambia.
 * Può essere spento: sulle schede Wi-Fi di Mitsubishi Electric lo si accende dall'app della marca
 * (scottyphillips/echonetlite_homeassistant, su GitHub).
 * Fonti: ECHONET Lite Specification 1.14, parte 2 (il pacchetto), e Detailed Requirements for
 * ECHONET Device Objects, Release R (le classi), dal sito echonet.jp.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Echonet extends Climate {

    /** Le risposte arrivano sempre qui, non alla porta da cui si è chiesto (parte 2, 1.2). */
    static final int PORT = 3610;
    private static final int WAIT_MS = 900;
    /** Quanto si ascolta su una porta prima di guardare l'altra. */
    private static final int TURN_MS = 50;

    /** Oggetti: gruppo, classe, numero. */
    private static final int NODE = 0x0EF001;
    private static final int CONTROLLER = 0x05FF01;
    private static final int AIR_CONDITIONER = 0x0130;
    private static final List<Integer> LIGHTS = Arrays.asList(0x0290, 0x0291);

    /** Servizi: la domanda, e sedici dopo il suo sì. Il no di 0x61 è 0x51, quello di 0x62 0x52. */
    private static final int SET = 0x61;
    private static final int GET = 0x62;

    /** Proprietà. */
    private static final int POWER = 0x80;
    private static final int SETTABLE = 0x9E;
    private static final int AIR = 0xA0;
    private static final int MODE = 0xB0;
    private static final int DEGREES = 0xB3;
    private static final int ROOM = 0xBB;
    private static final int OBJECTS = 0xD6;

    private static final int ON = 0x30;
    private static final int OFF = 0x31;
    private static final int AUTO_AIR = 0x41;
    /** Gli otto gradini vanno da 0x31 a 0x38. */
    private static final int NO_AIR = 0x30;
    private static final int LEVELS = 8;
    /** I modi, dal primo in poi. */
    private static final int FIRST_MODE = 0x41;
    private static final List<RemoteKey> MODES = Arrays.asList(RemoteKey.AUTO, RemoteKey.COOL,
        RemoteKey.HEAT, RemoteKey.DRY, RemoteKey.FAN);

    private final int object;
    private volatile List<RemoteKey> keys = allKeys();

    private Echonet(Target target, int object) {
        super(target, LEVELS);
        this.object = object;
    }

    static Dialect find(Target target) throws IOException {
        Line line = new Line(target);
        line.within(FIND_MS);
        // L'elenco comincia con il loro numero, poi tre byte per oggetto
        byte[] objects = ask(line, NODE, GET, 3, OBJECTS).get(OBJECTS);
        Dialect light = null;
        for (int at = 1; at + 2 < objects.length; at = at + 3) {
            int object = (objects[at] & 0xFF) << 16 | (objects[at + 1] & 0xFF) << 8
                | objects[at + 2] & 0xFF;
            if (object >> 8 == AIR_CONDITIONER) {
                return new Echonet(target, object);
            }
            if (light == null && LIGHTS.contains(object >> 8)) {
                light = new Light(target, object);
            }
        }
        return light;
    }

    @Override
    String name(Lang lang) {
        return lang.pick("Climatizzatore (ECHONET Lite)", "Air conditioner (ECHONET Lite)");
    }

    @Override
    List<RemoteKey> keys() {
        return keys;
    }

    // ---------------------------------------------------------------- pacchetti

    /** Una risposta. */
    private static class Answer {
        /** Falso se non è arrivata. */
        boolean heard = false;
        /** Vero se tutto ciò che si è chiesto è andato bene. */
        boolean good = false;
        private final Map<Integer, byte[]> values = new HashMap<Integer, byte[]>();

        /** Il valore di una proprietà, vuoto se non c'è. */
        byte[] get(int property) {
            byte[] value = values.get(property);
            if (value == null) {
                return new byte[0];
            }
            return value;
        }

        /** Il valore di una proprietà di un byte, -1 se non c'è. */
        int number(int property) {
            byte[] value = get(property);
            if (value.length != 1) {
                return -1;
            }
            return value[0] & 0xFF;
        }
    }

    /**
     * Manda una domanda o un comando a un oggetto e aspetta la risposta. Per una domanda si danno
     * le proprietà; per un comando ogni proprietà è seguita dal suo valore. Una domanda si può
     * ripetere, un comando mai: times vale uno.
     */
    private static Answer ask(Line line, int object, int service, int times, int... list)
            throws IOException {
        int id = (int) (System.nanoTime() >> 10) & 0xFFFF;
        byte[] packet = packet(id, object, service, list);
        Answer answer = new Answer();
        DatagramSocket fixed = null;
        try (DatagramSocket socket = line.udp()) {
            try {
                fixed = line.listener(PORT);
            } catch (IOException busy) {
                // Un'altra app la tiene per sé: resta chi risponde a chi ha chiesto
            }
            for (int time = 0; time < times && !answer.heard; time++) {
                long until = System.nanoTime() + Math.min(WAIT_MS, line.left()) * 1000000L;
                socket.send(new DatagramPacket(packet, packet.length, line.host, PORT));
                while (!answer.heard && until > System.nanoTime()) {
                    if (fixed != null) {
                        read(answer, line.hear(fixed, TURN_MS), id, object, service);
                    }
                    if (!answer.heard) {
                        read(answer, line.hear(socket, TURN_MS), id, object, service);
                    }
                }
            }
        } finally {
            if (fixed != null) {
                fixed.close();
            }
        }
        return answer;
    }

    private static byte[] packet(int id, int object, int service, int... list) {
        int each = 1;
        if (service == SET) {
            each = 2;
        }
        int count = list.length / each;
        byte[] packet = new byte[12 + count * (each + 1)];
        int[] head = {0x10, 0x81, id >> 8, id, CONTROLLER >> 16, CONTROLLER >> 8, CONTROLLER,
            object >> 16, object >> 8, object, service, count};
        for (int at = 0; at < head.length; at++) {
            packet[at] = (byte) head[at];
        }
        int at = head.length;
        for (int index = 0; index < list.length; index = index + each) {
            packet[at] = (byte) list[index];
            packet[at + 1] = (byte) (each - 1);
            if (each == 2) {
                packet[at + 2] = (byte) list[index + 1];
            }
            at = at + each + 1;
        }
        return packet;
    }

    /** Riempie answer se il pacchetto è la risposta a quella domanda ed è intero. */
    private static void read(Answer answer, byte[] packet, int id, int object, int service) {
        if (packet == null || packet.length < 12 || packet[0] != 0x10
                || packet[1] != (byte) 0x81 || packet[2] != (byte) (id >> 8)
                || packet[3] != (byte) id || packet[4] != (byte) (object >> 16)
                || packet[5] != (byte) (object >> 8) || packet[6] != (byte) object) {
            return;
        }
        int kind = packet[10] & 0xFF;
        if (kind != service + 0x10 && kind != service - 0x10) {
            return;
        }
        Map<Integer, byte[]> values = new HashMap<Integer, byte[]>();
        int at = 12;
        for (int left = packet[11] & 0xFF; left > 0; left--) {
            if (at + 2 > packet.length || at + 2 + (packet[at + 1] & 0xFF) > packet.length) {
                return;
            }
            int end = at + 2 + (packet[at + 1] & 0xFF);
            // Vuota vuol dire che questa proprietà non si legge
            if (end > at + 2) {
                values.put(packet[at] & 0xFF, Arrays.copyOfRange(packet, at + 2, end));
            }
            at = end;
        }
        answer.values.putAll(values);
        answer.good = kind == service + 0x10;
        answer.heard = true;
    }

    /** Manda un comando, una volta sola: proprietà e valore, a coppie. */
    private static Reply command(Line line, int object, int... list) throws IOException {
        Answer answer = ask(line, object, SET, 1, list);
        if (answer.heard && answer.good) {
            return Reply.DONE;
        }
        if (answer.heard) {
            return Reply.REFUSED;
        }
        // La risposta si è persa: si guarda se ha obbedito
        for (int index = 0; index < list.length; index = index + 2) {
            if (ask(line, object, GET, 3, list[index]).number(list[index]) != list[index + 1]) {
                throw new IOException("Comando spedito, ma nessuna risposta");
            }
        }
        return Reply.DONE;
    }

    // ---------------------------------------------------------------- climatizzatore

    @Override
    Status read(boolean all) throws IOException {
        Answer answer = ask(line, object, GET, 3, POWER, MODE, DEGREES, AIR, ROOM, SETTABLE);
        int power = answer.number(POWER);
        if (power < 0) {
            throw new IOException("Il climatizzatore non dice come sta");
        }
        if (answer.get(SETTABLE).length > 0) {
            keys = offered(codes(answer.get(SETTABLE)));
        }
        Status status = new Status();
        status.on = power == ON;
        int mode = answer.number(MODE) - FIRST_MODE;
        if (mode >= 0 && mode < MODES.size()) {
            status.mode = MODES.get(mode);
        }
        // Oltre 50 non sono gradi: 0xFD è "non so"
        int degrees = answer.number(DEGREES);
        if (degrees >= 0 && degrees <= 50 && status.mode != RemoteKey.FAN) {
            status.wanted = degrees;
        }
        int air = answer.number(AIR);
        if (air == AUTO_AIR) {
            status.air = 0;
        } else if (air > NO_AIR && air <= NO_AIR + LEVELS) {
            status.air = air - NO_AIR;
        }
        // Un byte con il segno; gli ultimi due in su e l'ultimo in giù vogliono dire altro
        int room = answer.number(ROOM);
        if (room >= 0 && room != 0x7E && room != 0x7F && room != 0x80) {
            status.room = (byte) room;
        }
        return status;
    }

    /** Le proprietà di una mappa: un elenco se sono poche, altrimenti un bit per ognuna. */
    private static Set<Integer> codes(byte[] map) {
        Set<Integer> codes = new HashSet<Integer>();
        if ((map[0] & 0xFF) < 16) {
            for (int at = 1; at < map.length; at++) {
                codes.add(map[at] & 0xFF);
            }
            return codes;
        }
        // Il byte dà la seconda cifra, il bit la prima, da 8 a F (Release R, allegato 1)
        for (int at = 1; at < map.length && at <= 16; at++) {
            for (int bit = 0; bit < 8; bit++) {
                if ((map[at] >> bit & 1) == 1) {
                    codes.add(0x80 + bit * 16 + at - 1);
                }
            }
        }
        return codes;
    }

    private static List<RemoteKey> offered(Set<Integer> settable) {
        List<RemoteKey> keys = new ArrayList<RemoteKey>(allKeys());
        if (!settable.contains(POWER)) {
            keys.removeAll(Arrays.asList(RemoteKey.ON, RemoteKey.OFF));
        }
        if (!settable.contains(DEGREES)) {
            keys.removeAll(Arrays.asList(RemoteKey.WARMER, RemoteKey.COOLER));
        }
        if (!settable.contains(MODE)) {
            keys.removeAll(MODES);
        }
        if (!settable.contains(AIR)) {
            keys.removeAll(Arrays.asList(RemoteKey.FAN_UP, RemoteKey.FAN_DOWN));
        }
        return keys;
    }

    @Override
    Reply send(RemoteKey key, Status next) throws IOException {
        switch (key) {
            case ON:
                return command(line, object, POWER, ON);
            case OFF:
                return command(line, object, POWER, OFF);
            case WARMER:
            case COOLER:
                return command(line, object, DEGREES, (int) next.wanted);
            case FAN_UP:
            case FAN_DOWN:
                if (next.air == 0) {
                    return command(line, object, AIR, AUTO_AIR);
                }
                return command(line, object, AIR, NO_AIR + next.air);
            default:
                // Ogni modo può avere i suoi gradi: si sapranno alla prossima lettura
                next.wanted = Double.NaN;
                return command(line, object, POWER, ON, MODE,
                    FIRST_MODE + MODES.indexOf(next.mode));
        }
    }

    // ---------------------------------------------------------------- luce

    /** Una luce, di cui ogni apparecchio capisce almeno acceso e spento. */
    private static class Light extends Dialect {
        private static final int OPEN_MS = 4000;
        private static final int PRESS_MS = 6000;
        private final Line line;
        private final int object;
        /** ON, OFF, o -1 se non si sa. */
        private volatile int power = -1;

        Light(Target target, int object) {
            super(target);
            this.line = new Line(target);
            this.object = object;
        }

        @Override
        String name(Lang lang) {
            return lang.pick("Luce (ECHONET Lite)", "Light (ECHONET Lite)");
        }

        @Override
        List<RemoteKey> keys() {
            return Arrays.asList(RemoteKey.ON, RemoteKey.OFF);
        }

        @Override
        Reply open(Prompt prompt) throws IOException {
            line.mend();
            line.within(OPEN_MS);
            power = ask(line, object, GET, 3, POWER).number(POWER);
            if (power < 0) {
                throw new IOException("La luce non risponde");
            }
            return Reply.DONE;
        }

        @Override
        Reply press(RemoteKey key) throws IOException {
            int wanted = OFF;
            if (key == RemoteKey.ON) {
                wanted = ON;
            } else if (key != RemoteKey.OFF) {
                return Reply.REFUSED;
            }
            line.within(PRESS_MS);
            power = -1;
            Reply reply = command(line, object, POWER, wanted);
            if (reply == Reply.DONE) {
                power = wanted;
            }
            return reply;
        }

        @Override
        String state(Lang lang) {
            if (power == ON) {
                return lang.pick("Accesa", "On");
            }
            if (power == OFF) {
                return lang.pick("Spenta", "Off");
            }
            return "";
        }

        @Override
        void close() {
            line.cut();
        }
    }
}
