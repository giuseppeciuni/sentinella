package com.ciunix.sentinella;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Climatizzatori Gree, e quelli delle molte marche che montano lo stesso modulo Wi-Fi: un
 * messaggio JSON per pacchetto UDP, con dentro la parte che conta, cifrata. La chiave di partenza
 * è uguale per tutti e non è una password: serve solo a chiedere all'apparecchio la sua, che lui
 * dà a chiunque sia nella rete di casa. Un comando nomina solo ciò che cambia.
 * Con lo stesso modulo e le stesse parole ci sono anche forni, caldaie, lavastoviglie e
 * serrature: prima di ogni comando lo stato deve essere quello di un climatizzatore.
 * Fonti: la libreria cmroche/greeclimate e la descrizione tomikaa87/gree-remote, su GitHub; Gree
 * non pubblica un documento.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Gree extends Climate {

    static final int PORT = 7000;
    /** Da quando si chiede a quando si richiede, se non risponde: un pacchetto si può perdere. */
    private static final int WAIT_MS = 900;
    private static final int LEVELS = 5;
    private static final int GOOD = 200;
    /** Sotto questo nome la chiave dell'apparecchio sta in memoria. */
    private static final String NOTE = "gree";
    private static final Key OLD = new Key(false, "a3K8Bx%2r8Y7#xDh");
    private static final Key NEW = new Key(true, "{yxAHAY_Lm6pbC/<");
    private static final String COLUMNS = "\"Pow\", \"Mod\", \"SetTem\", \"TemUn\", \"TemRec\", "
        + "\"TemSen\", \"WdSpd\", \"Quiet\", \"Tur\"";
    /** Il loro numero è quello che "Mod" vuole. */
    private static final List<RemoteKey> MODES = Arrays.asList(RemoteKey.AUTO, RemoteKey.COOL,
        RemoteKey.DRY, RemoteKey.FAN, RemoteKey.HEAT);

    /** I gradi che un climatizzatore può avere: gli altri apparecchi lì scrivono zero. */
    private static final int COLDEST = 8;
    private static final int HOTTEST = 40;

    /** Come l'apparecchio chiama se stesso: va scritto in ogni messaggio. */
    private final String id;
    /** Null finché l'apparecchio non ha dato la sua. */
    private Key key = null;
    private volatile Map<String, Integer> fields = new LinkedHashMap<String, Integer>();

    private Gree(Target target, String id) {
        super(target, LEVELS);
        this.id = id;
        this.key = Key.read(target.memory.get(NOTE));
    }

    static Dialect find(Target target) throws IOException {
        Line line = new Line(target);
        line.within(FIND_MS);
        Json self = exchange(line, "{\"t\": \"scan\"}", new Key[] {OLD, NEW}, "dev", 3);
        String id = self.get("mac").text();
        if (id.isEmpty()) {
            id = self.get("cid").text();
        }
        id = id.replaceAll("[:.-]", "").toLowerCase(Locale.ROOT);
        // Torna dentro i messaggi: solo ciò che un indirizzo può contenere
        if (!id.matches("[0-9a-z]{6,32}")) {
            return null;
        }
        Gree found = new Gree(target, id);
        try {
            found.line.within(line.left());
            found.read(true);
        } catch (IOException other) {
            // Ha questo modulo ma non è un climatizzatore, o non lo ha detto in tempo
            return null;
        }
        return found;
    }

    @Override
    String name(Lang lang) {
        // Sull'apparecchio c'è quasi sempre un'altra marca
        return lang.pick("Climatizzatore con modulo Gree", "Air conditioner with a Gree module");
    }

    @Override
    List<RemoteKey> keys() {
        List<RemoteKey> keys = new ArrayList<RemoteKey>(allKeys());
        if (!fields.isEmpty() && !fields.containsKey("WdSpd")) {
            keys.remove(RemoteKey.FAN_UP);
            keys.remove(RemoteKey.FAN_DOWN);
        }
        return keys;
    }

    // ---------------------------------------------------------------- chiavi

    /** Una chiave e il suo modo di cifrare: AES in ECB, o in GCM sui firmware più nuovi. */
    static class Key {
        private static final byte[] NONCE = {0x54, 0x40, 0x78, 0x44, 0x49, 0x67, 0x5a, 0x51,
            0x6c, 0x5e, 0x63, 0x13};
        private static final byte[] EXTRA =
            "qualcomm-test".getBytes(StandardCharsets.US_ASCII);
        private static final int TAG = 16;

        final boolean gcm;
        private final String text;

        Key(boolean gcm, String text) {
            this.gcm = gcm;
            this.text = text;
        }

        /** Da ciò che note ha scritto; null se non c'è o non è una chiave. */
        static Key read(String note) {
            if (note == null || !note.matches("(ecb|gcm) [!-~]{16}")) {
                return null;
            }
            return new Key(note.startsWith("gcm"), note.substring(4));
        }

        String note() {
            if (gcm) {
                return "gcm " + text;
            }
            return "ecb " + text;
        }

        /** Uno nuovo ogni volta: in GCM Java non ne lascia usare uno due volte. */
        private Cipher cipher(int direction, String padding) throws GeneralSecurityException {
            SecretKeySpec secret = new SecretKeySpec(text.getBytes(StandardCharsets.US_ASCII),
                "AES");
            Cipher cipher;
            if (gcm) {
                cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(direction, secret, new GCMParameterSpec(TAG * 8, NONCE));
                cipher.updateAAD(EXTRA);
            } else {
                cipher = Cipher.getInstance("AES/ECB/" + padding);
                cipher.init(direction, secret);
            }
            return cipher;
        }

        /** I campi "pack" e, in GCM, "tag" di un messaggio. */
        String seal(String pack) throws IOException {
            byte[] sealed;
            try {
                sealed = cipher(Cipher.ENCRYPT_MODE, "PKCS5Padding")
                    .doFinal(pack.getBytes(StandardCharsets.UTF_8));
            } catch (GeneralSecurityException error) {
                throw new IOException("Cifratura non riuscita", error);
            }
            int end = sealed.length;
            String tag = "";
            if (gcm) {
                end = sealed.length - TAG;
                tag = ", \"tag\": \"" + base64(sealed, end, sealed.length) + "\"";
            }
            return "\"pack\": \"" + base64(sealed, 0, end) + "\"" + tag;
        }

        private static String base64(byte[] bytes, int from, int to) {
            return Base64.getEncoder().encodeToString(Arrays.copyOfRange(bytes, from, to));
        }

        /** Il contenuto di una risposta, NONE se non è cifrata con questa chiave. */
        Json unseal(Json message) {
            try {
                byte[] sealed = Base64.getDecoder().decode(message.get("pack").text());
                if (gcm) {
                    byte[] tag = Base64.getDecoder().decode(message.get("tag").text());
                    int length = sealed.length;
                    sealed = Arrays.copyOf(sealed, length + tag.length);
                    System.arraycopy(tag, 0, sealed, length, tag.length);
                }
                // Non tutti riempiono la fine allo stesso modo: conta solo fin dove chiude il JSON
                String plain = new String(cipher(Cipher.DECRYPT_MODE, "NoPadding")
                    .doFinal(sealed), StandardCharsets.UTF_8);
                return Json.parse(plain.substring(0, plain.lastIndexOf('}') + 1));
            } catch (IllegalArgumentException | GeneralSecurityException wrong) {
                return Json.NONE;
            }
        }
    }

    /**
     * Manda un messaggio e aspetta la risposta di quel tipo, cifrata con una delle chiavi date;
     * NONE se non arriva. Una domanda si può ripetere, un comando mai: times vale uno.
     */
    private static Json exchange(Line line, String message, Key[] keys, String type, int times)
            throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = line.udp()) {
            for (int time = 0; time < times; time++) {
                long until = System.nanoTime() + Math.min(WAIT_MS, line.left()) * 1000000L;
                socket.send(new DatagramPacket(bytes, bytes.length, line.host, PORT));
                while (until > System.nanoTime()) {
                    byte[] heard = line.hear(socket,
                        (int) ((until - System.nanoTime()) / 1000000L));
                    if (heard == null) {
                        break;
                    }
                    Json answer = Json.parse(new String(heard, StandardCharsets.UTF_8));
                    for (Key key : keys) {
                        Json pack = key.unseal(answer);
                        // I firmware non scrivono il tipo tutti allo stesso modo: "bindOk"
                        if (pack.get("t").text().equalsIgnoreCase(type)) {
                            return pack;
                        }
                    }
                }
            }
        }
        return Json.NONE;
    }

    /** Come exchange, per ciò che va dentro una busta cifrata. slot: 1 con la chiave generica. */
    private Json ask(Key with, int slot, String pack, String type, int times)
            throws IOException {
        String message = "{\"cid\": \"app\", \"i\": " + slot + ", \"t\": \"pack\", \"uid\": 0, "
            + "\"tcid\": \"" + id + "\", " + with.seal(pack) + "}";
        return exchange(line, message, new Key[] {with}, type, times);
    }

    /** Chiede all'apparecchio la sua chiave e la ricorda. */
    private Key bind() throws IOException {
        // Certi firmware rispondono solo a chi li ha appena cercati
        exchange(line, "{\"t\": \"scan\"}", new Key[] {OLD, NEW}, "dev", 2);
        // Quale delle due vuole non lo dice: a quella sbagliata tace
        for (Key generic : new Key[] {OLD, NEW, OLD, NEW}) {
            Json answer = ask(generic, 1,
                "{\"t\": \"bind\", \"mac\": \"" + id + "\", \"uid\": 0}", "bindok", 1);
            String note = new Key(generic.gcm, answer.get("key").text()).note();
            Key own = Key.read(note);
            if (own != null) {
                target.memory.put(NOTE, note);
                return own;
            }
        }
        throw new IOException("Il climatizzatore non ha dato la sua chiave");
    }

    // ---------------------------------------------------------------- lettura

    @Override
    Status read(boolean all) throws IOException {
        Json answer = Json.NONE;
        if (key != null) {
            answer = status();
        }
        if (answer == Json.NONE && (key == null || all)) {
            // Con la chiave di prima non risponde: forse è stato azzerato e ne ha una nuova
            key = bind();
            answer = status();
        }
        Map<String, Integer> fresh = new LinkedHashMap<String, Integer>();
        for (int index = 0; index < answer.get("cols").size(); index++) {
            String value = answer.get("dat").at(index).text();
            if (value.matches("-?[0-9]{1,4}")) {
                fresh.put(answer.get("cols").at(index).text(), Integer.valueOf(value));
            }
        }
        if (!isClimate(fresh)) {
            throw new IOException("Nessuna risposta da climatizzatore");
        }
        fields = fresh;
        Status status = new Status();
        status.on = fresh.get("Pow").intValue() != 0;
        int mode = fresh.get("Mod").intValue();
        if (mode >= 0 && mode < MODES.size()) {
            status.mode = MODES.get(mode);
        }
        status.wanted = wanted(status.mode);
        status.air = Math.min(LEVELS, Math.max(UNKNOWN, number("WdSpd", UNKNOWN)));
        status.room = room(number("TemSen", 0));
        return status;
    }

    private static boolean isClimate(Map<String, Integer> fields) {
        Integer degrees = fields.get("SetTem");
        return fields.containsKey("Pow") && fields.containsKey("Mod") && degrees != null
            && degrees.intValue() >= COLDEST && degrees.intValue() <= HOTTEST;
    }

    /** Mentre muove solo aria i gradi li scrive, ma non contano. */
    private double wanted(RemoteKey mode) {
        if (mode == RemoteKey.FAN) {
            return Double.NaN;
        }
        return number("SetTem", 0);
    }

    private Json status() throws IOException {
        return ask(key, 0, "{\"t\": \"status\", \"mac\": \"" + id + "\", \"cols\": [" + COLUMNS
            + "]}", "dat", 3);
    }

    private int number(String name, int other) {
        Integer value = fields.get(name);
        if (value == null) {
            return other;
        }
        return value.intValue();
    }

    /**
     * I gradi in casa. Per non avere numeri negativi quasi tutti i firmware aggiungono quaranta,
     * altri no, e non lo dicono: ma in una casa non ci sono più di quaranta gradi. Zero vuol dire
     * che il sensore non c'è.
     */
    private static double room(int raw) {
        if (raw <= 0 || raw > 90) {
            return Double.NaN;
        }
        if (raw < 40) {
            return raw;
        }
        return raw - 40;
    }

    // ---------------------------------------------------------------- comando

    @Override
    Reply send(RemoteKey pressed, Status next) throws IOException {
        Map<String, Integer> wanted = new LinkedHashMap<String, Integer>();
        switch (pressed) {
            case ON:
                wanted.put("Pow", 1);
                break;
            case OFF:
                wanted.put("Pow", 0);
                break;
            case WARMER:
            case COOLER:
                wanted.put("SetTem", (int) next.wanted);
                for (String name : new String[] {"TemRec", "TemUn"}) {
                    // I gradi vanno con la loro unità, ma solo a chi l'ha scritta
                    if (fields.containsKey(name)) {
                        wanted.put(name, number(name, 0));
                    }
                }
                if (number("TemUn", 0) != 0) {
                    // In Fahrenheit TemRec sceglie fra due gradi che in Celsius sono lo stesso:
                    // con zero ce n'è sempre uno
                    wanted.put("TemRec", 0);
                }
                break;
            case FAN_UP:
            case FAN_DOWN:
                wanted.put("WdSpd", next.air);
                for (String name : new String[] {"Quiet", "Tur"}) {
                    // Silenzioso e turbo vincono sul gradino: accesi, il tasto non farebbe nulla
                    if (number(name, 0) != 0) {
                        wanted.put(name, 0);
                    }
                }
                break;
            default:
                wanted.put("Pow", 1);
                wanted.put("Mod", MODES.indexOf(next.mode));
                next.wanted = wanted(next.mode);
        }
        StringBuilder names = new StringBuilder();
        StringBuilder values = new StringBuilder();
        for (Map.Entry<String, Integer> field : wanted.entrySet()) {
            if (names.length() > 0) {
                names.append(", ");
                values.append(", ");
            }
            names.append('"').append(field.getKey()).append('"');
            values.append(field.getValue());
        }
        Json answer = ask(key, 0, "{\"t\": \"cmd\", \"mac\": \"" + id + "\", \"opt\": [" + names
            + "], \"p\": [" + values + "]}", "res", 1);
        if (answer == Json.NONE) {
            // La conferma si è persa, o questo firmware non ne dà: si guarda se ha obbedito
            read(false);
            if (!fields.entrySet().containsAll(wanted.entrySet())) {
                throw new IOException("Comando spedito, ma il climatizzatore non lo ha eseguito");
            }
            return Reply.DONE;
        }
        if (answer.get("r").number(GOOD) == GOOD) {
            return Reply.DONE;
        }
        return Reply.REFUSED;
    }
}
