package com.ciunix.sentinella;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le TV LG con webOS. I canali sono due: sul primo si chiede il permesso e si danno ordini con un
 * nome, come "ssap://audio/volumeUp", a cui la TV risponde; il secondo fa il telecomando, un tasto
 * per messaggio, e non risponde mai. La prima volta la TV chiede sullo schermo se accettare, poi
 * ci riconosce dalla chiave che ci ha dato. Accendersi da spenta non può: non ascolta nessuno.
 *
 * Messaggi e nomi: https://github.com/home-assistant-libs/aiowebostv e l'SDK aperto di LG,
 * https://github.com/ConnectSDK/Connect-SDK-Android-Core.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class LgTv extends TvDialect {

    private static final int SECURE = 3001;
    private static final int CLEAR = 3000;
    private static final int FIND_MS = 2800;
    private static final int CONNECT_MS = 6000;
    private static final int ANSWER_MS = 5000;
    /** Per un tasto: di solito risponde subito, e intanto la persona non può premere altro. */
    private static final int PRESS_MS = 3000;
    /**
     * Dopo 120 secondi è la TV a togliere la domanda e a dire di no: smettere prima vorrebbe dire
     * perdere il sì di chi stava cercando il telecomando. Intanto ai ping risponde.
     */
    private static final int CONSENT_MS = 130000;
    private static final String MEMORY = "lg";

    private static final String HELLO =
        "{\"id\": \"hello\", \"type\": \"hello\", \"payload\": {}}";
    private static final String POINTER =
        "com.webos.service.networkinput/getPointerInputSocket";
    private static final Pattern SOCKET =
        Pattern.compile("(wss?)://([0-9.]{7,15}):([0-9]{1,5})(/[!-~]{1,500})");

    private static final Map<RemoteKey, String> ORDERS = orders();
    private static final Map<RemoteKey, String> BUTTONS = buttons();

    private volatile Main main = null;
    private volatile Pad pad = null;

    private LgTv(Target target) {
        super(target);
    }

    private static Map<RemoteKey, String> orders() {
        Map<RemoteKey, String> orders = new EnumMap<RemoteKey, String>(RemoteKey.class);
        orders.put(RemoteKey.OFF, "system/turnOff");
        orders.put(RemoteKey.VOLUME_UP, "audio/volumeUp");
        orders.put(RemoteKey.VOLUME_DOWN, "audio/volumeDown");
        orders.put(RemoteKey.CHANNEL_UP, "tv/channelUp");
        orders.put(RemoteKey.CHANNEL_DOWN, "tv/channelDown");
        orders.put(RemoteKey.PLAY, "media.controls/play");
        orders.put(RemoteKey.PAUSE, "media.controls/pause");
        orders.put(RemoteKey.STOP, "media.controls/stop");
        orders.put(RemoteKey.REWIND, "media.controls/rewind");
        orders.put(RemoteKey.FORWARD, "media.controls/fastForward");
        return orders;
    }

    private static Map<RemoteKey, String> buttons() {
        Map<RemoteKey, String> buttons = new EnumMap<RemoteKey, String>(RemoteKey.class);
        buttons.put(RemoteKey.UP, "UP");
        buttons.put(RemoteKey.DOWN, "DOWN");
        buttons.put(RemoteKey.LEFT, "LEFT");
        buttons.put(RemoteKey.RIGHT, "RIGHT");
        buttons.put(RemoteKey.OK, "ENTER");
        buttons.put(RemoteKey.BACK, "BACK");
        buttons.put(RemoteKey.HOME, "HOME");
        buttons.put(RemoteKey.MENU, "MENU");
        buttons.put(RemoteKey.INPUT, "INPUT_HUB");
        // L'ordine audio/setMute vuole sapere se l'audio è già spento; il tasto lo sa da sé
        buttons.put(RemoteKey.MUTE, "MUTE");
        for (int number = 0; number < 10; number++) {
            buttons.put(RemoteKey.digit(number), String.valueOf(number));
        }
        return buttons;
    }

    /** Un saluto, a cui la TV risponde dicendo che cos'è: sullo schermo non compare nulla. */
    static Dialect find(Target target) throws IOException {
        long end = TvLine.deadline(FIND_MS);
        if (greets(new Main(target, SECURE, true), end)
                || greets(new Main(target, CLEAR, false), end)) {
            return new LgTv(target);
        }
        return null;
    }

    private static boolean greets(Main line, long end) {
        try {
            line.open(Math.min(1500, TvLine.left(end)));
            line.say("hello", HELLO);
            Json answer = line.answer(TvLine.left(end));
            return answer != null && answer.get("type").text().equals("hello");
        } catch (IOException other) {
            return false;
        } finally {
            line.close();
        }
    }

    @Override
    String name(Lang lang) {
        return lang.pick("TV LG", "LG TV");
    }

    @Override
    List<RemoteKey> keys() {
        Set<RemoteKey> keys = EnumSet.copyOf(ORDERS.keySet());
        // Collegati, ma senza il secondo canale: i suoi tasti non arriverebbero
        if (main == null || pad != null) {
            keys.addAll(BUTTONS.keySet());
        }
        return new ArrayList<RemoteKey>(keys);
    }

    @Override
    String state(Lang lang) {
        Main open = main;
        if (open == null || !open.isOpen()) {
            return "";
        }
        return open.volume(lang);
    }

    // ---------------------------------------------------------------- canali

    /** Il canale degli ordini. Ogni risposta porta il nome del messaggio a cui risponde. */
    private static class Main extends Ws {
        private static final String VOLUME = "volume";

        private final Queue<Json> answers = new ArrayDeque<Json>();
        private String waited = "";
        private int count = 0;
        private Json volume = Json.NONE;

        Main(Target target, int port, boolean secure) {
            super(target, port, secure);
        }

        @Override
        String path() {
            return "/";
        }

        @Override
        synchronized void onText(String text) {
            Json json = Json.parse(text);
            String id = json.get("id").text();
            if (id.equals(VOLUME)) {
                volume = json.get("payload");
            } else if (id.equals(waited) && answers.size() < 10) {
                answers.add(json);
                notifyAll();
            }
        }

        /** Manda un messaggio; ciò che la TV ha da dire lo rende answer(). */
        void say(String id, String message) throws IOException {
            synchronized (this) {
                waited = id;
                answers.clear();
            }
            send(message);
        }

        /** Un ordine, con il nome che ha dopo "ssap://". */
        void order(String uri) throws IOException {
            String id = String.valueOf(count);
            count = count + 1;
            say(id, "{\"id\": " + id + ", \"type\": \"request\", \"uri\": \"ssap://" + uri
                + "\", \"payload\": {}}");
        }

        /** D'ora in poi la TV dice da sé quando il volume cambia. */
        void followVolume() throws IOException {
            send("{\"id\": \"" + VOLUME + "\", \"type\": \"subscribe\", \"uri\": "
                + "\"ssap://audio/getVolume\", \"payload\": {}}");
        }

        /** La prossima risposta all'ultimo messaggio, null se non arriva in tempo. */
        synchronized Json answer(int timeoutMs) throws IOException {
            long end = deadline(timeoutMs);
            while (answers.isEmpty()) {
                if (!awaitNews(end)) {
                    return null;
                }
            }
            return answers.remove();
        }

        synchronized String volume(Lang lang) {
            // Le TV nuove mettono tutto in volumeStatus, le vecchie no
            Json status = volume.get("volumeStatus");
            if (status.names().isEmpty()) {
                status = volume;
            }
            return TvDialect.volume(lang, status.get("volume").number(-1),
                status.get("muteStatus").isTrue() || status.get("muted").isTrue());
        }
    }

    /** Il canale dei tasti. La TV non ci scrive nulla. */
    private static class Pad extends Ws {
        private final String path;

        Pad(Target target, int port, boolean secure, String path) {
            super(target, port, secure);
            this.path = path;
        }

        @Override
        String path() {
            return path;
        }

        @Override
        void onText(String text) {
        }
    }

    // ---------------------------------------------------------------- collegamento

    @Override
    Reply open(Prompt prompt) throws IOException {
        drop();
        main = null;
        pad = null;
        Grant grant = Grant.read(target.memory, MEMORY);
        Main next = new Main(target, SECURE, true);
        try {
            connect(next, CONNECT_MS);
        } catch (IOException error) {
            // Le TV più vecchie parlano solo in chiaro
            if (grant.isSecure()) {
                throw error;
            }
            next = new Main(target, CLEAR, false);
            connect(next, CONNECT_MS);
        }
        // Le TV nuove vogliono queste due domande prima della richiesta di entrare
        next.say("hello", HELLO);
        next.answer(ANSWER_MS);
        next.say("get_sys_info", "{\"id\": \"get_sys_info\", \"type\": \"request\", \"uri\": "
            + "\"ssap://system/getSystemInfo\", \"payload\": {}}");
        next.answer(ANSWER_MS);
        if (register(next, grant.tokenFor(next.print()), prompt) != Reply.DONE) {
            drop();
            return Reply.REFUSED;
        }
        next.followVolume();
        pad = pad(next);
        main = next;
        return Reply.DONE;
    }

    /** Chiede di entrare. key: la chiave della volta prima, che evita la domanda, o vuoto. */
    private Reply register(Main line, String key, Prompt prompt) throws IOException {
        line.say("register_0", registration(true, key));
        Json answer = line.answer(ANSWER_MS);
        if (isError(answer)) {
            // Dal 2026 LG rifiuta il manifesto con la firma storica: una volta sola, senza
            line.say("register_0", registration(false, key));
            answer = line.answer(ANSWER_MS);
        }
        if (isError(answer)) {
            if (key.isEmpty()) {
                return Reply.REFUSED;
            }
            // Una TV che si sta accendendo rifiuta anche chi conosce: la chiave vale ancora
            throw new IOException("La TV non accetta richieste adesso");
        }
        if (answer != null && answer.get("payload").get("pairingType").text().equals("PROMPT")) {
            prompt.onConsent();
            answer = line.answer(CONSENT_MS);
            if (answer == null || isError(answer)) {
                return Reply.REFUSED;
            }
        }
        if (answer == null) {
            throw new SocketTimeoutException("La TV non risponde");
        }
        if (!answer.get("type").text().equals("registered")) {
            return Reply.REFUSED;
        }
        Grant.save(target.memory, MEMORY, line.print(),
            answer.get("payload").get("client-key").text());
        return Reply.DONE;
    }

    private static boolean isError(Json answer) {
        return answer != null && answer.get("type").text().equals("error");
    }

    /**
     * Apre il secondo canale, null se la TV non ne dà uno. L'indirizzo lo suggerisce lei: vale
     * solo se è il suo, perché nessun apparecchio deve mandare il telefono da un altro.
     */
    private Pad pad(Main line) throws IOException {
        line.order(POINTER);
        Json answer = line.answer(ANSWER_MS);
        if (answer == null) {
            return null;
        }
        Matcher socket = SOCKET.matcher(answer.get("payload").get("socketPath").text());
        if (!socket.matches() || !socket.group(2).equals(target.host.getHostAddress())
                || Integer.parseInt(socket.group(3)) > 0xFFFF) {
            return null;
        }
        Pad next = new Pad(target, Integer.parseInt(socket.group(3)),
            socket.group(1).equals("wss"), socket.group(4));
        try {
            connect(next, CONNECT_MS);
        } catch (IOException closed) {
            return null;
        }
        if (next.secure && line.secure && !next.print().equals(line.print())) {
            next.close();
            return null;
        }
        return next;
    }

    // ---------------------------------------------------------------- tasti

    @Override
    Reply press(RemoteKey key) throws IOException {
        Main orders = main;
        Pad buttons = pad;
        if (orders == null || !orders.isOpen()) {
            throw new IOException("TV non collegata");
        }
        if (BUTTONS.containsKey(key) && buttons != null) {
            buttons.send("type:button\nname:" + BUTTONS.get(key) + "\n\n");
            return Reply.SENT;
        }
        if (!ORDERS.containsKey(key)) {
            return Reply.REFUSED;
        }
        orders.order(ORDERS.get(key));
        Json answer;
        try {
            answer = orders.answer(PRESS_MS);
        } catch (IOException fallen) {
            if (key == RemoteKey.OFF) {
                // Spegnendosi può chiudere prima di rispondere: ha fatto ciò che doveva
                return Reply.DONE;
            }
            throw fallen;
        }
        if (answer == null) {
            return Reply.SENT;
        }
        if (isError(answer) || !answer.get("payload").get("returnValue").isTrue()) {
            return Reply.REFUSED;
        }
        return Reply.DONE;
    }

    // ---------------------------------------------------------------- richiesta di entrare

    private static final String[] PERMISSIONS = {
        "LAUNCH", "LAUNCH_WEBAPP", "APP_TO_APP", "CLOSE", "TEST_OPEN", "TEST_PROTECTED",
        "CONTROL_AUDIO", "CONTROL_DISPLAY", "CONTROL_INPUT_JOYSTICK",
        "CONTROL_INPUT_MEDIA_RECORDING", "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV",
        "CONTROL_POWER", "CONTROL_TV_SCREEN", "READ_APP_STATUS", "READ_CURRENT_CHANNEL",
        "READ_INPUT_DEVICE_LIST", "READ_NETWORK_STATE", "READ_RUNNING_APPS",
        "READ_TV_CHANNEL_LIST", "WRITE_NOTIFICATION_TOAST", "READ_POWER_STATE",
        "READ_COUNTRY_INFO", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD",
        "READ_INSTALLED_APPS", "READ_SETTINGS"
    };

    /** Quelli coperti dalla firma: non se ne può togliere nessuno. */
    private static final String[] SIGNED_PERMISSIONS = {
        "TEST_SECURE", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD",
        "READ_INSTALLED_APPS", "READ_LGE_SDX", "READ_NOTIFICATIONS", "SEARCH", "WRITE_SETTINGS",
        "WRITE_NOTIFICATION_ALERT", "CONTROL_POWER", "READ_CURRENT_CHANNEL",
        "READ_RUNNING_APPS", "READ_UPDATE_INFO", "UPDATE_FROM_REMOTE_APP",
        "READ_LGE_TV_INPUT_EVENTS", "READ_TV_CURRENT_TIME"
    };

    /** La firma di LG al suo manifesto di prova, la stessa per tutti i telecomandi liberi. */
    private static final String SIGNATURE = "eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0"
        + "LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQg"
        + "Kk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaO"
        + "HE73uLrS/g7swl3/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A2"
        + "7Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o"
        + "/0lkk/N97gfVRLW5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw==";

    private static String registration(boolean signed, String key) {
        String manifest = "{\"appVersion\": \"1.1\", \"manifestVersion\": 1, \"permissions\": ";
        if (signed) {
            manifest = manifest + list(Arrays.asList(PERMISSIONS))
                + ", \"signatures\": [{\"signature\": \"" + SIGNATURE
                + "\", \"signatureVersion\": 1}], \"signed\": {\"appId\": \"com.lge.test\", "
                + "\"created\": \"20140509\", \"localizedAppNames\": {\"\": \"LG Remote App\", "
                + "\"ko-KR\": \"\\ub9ac\\ubaa8\\ucee8 \\uc571\", \"zxx-XX\": "
                + "\"\\u041b\\u0413 R\\u044d\\u043cot\\u044d A\\u041f\\u041f\"}, "
                + "\"localizedVendorNames\": {\"\": \"LG Electronics\"}, \"permissions\": "
                + list(Arrays.asList(SIGNED_PERMISSIONS))
                + ", \"serial\": \"2f930e2d2cfe083771f68e4fe7bb07\", \"vendorId\": \"com.lge\"}";
        } else {
            Set<String> all = new TreeSet<String>(Arrays.asList(PERMISSIONS));
            all.addAll(Arrays.asList(SIGNED_PERMISSIONS));
            manifest = manifest + list(all);
        }
        String known = "null";
        if (!key.isEmpty()) {
            known = Json.quote(key);
        }
        return "{\"type\": \"register\", \"id\": \"register_0\", \"payload\": {\"forcePairing\": "
            + "false, \"manifest\": " + manifest + "}, \"pairingType\": \"PROMPT\", "
            + "\"client-key\": " + known + "}}";
    }

    private static String list(Collection<String> names) {
        return "[\"" + String.join("\", \"", names) + "\"]";
    }
}
