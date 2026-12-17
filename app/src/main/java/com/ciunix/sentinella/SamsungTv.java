package com.ciunix.sentinella;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Le TV Samsung con Tizen, dal 2016 in poi. I tasti passano da un WebSocket cifrato; la prima
 * volta la TV chiede sullo schermo se accettare, poi ci riconosce dal gettone che ci ha dato.
 * Non conferma mai un tasto. Accetta solo chi sta nella sua stessa sottorete: agli altri risponde
 * che il tempo è finito senza aver chiesto nulla.
 *
 * Indirizzi, messaggi e nomi dei tasti: https://github.com/xchwarze/samsung-tv-ws-api e le
 * segnalazioni di chi la usa.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class SamsungTv extends TvDialect {

    private static final int SECURE = 8002;
    private static final int CLEAR = 8001;
    private static final int CONNECT_MS = 6000;
    /** Chi ci conosce risponde subito; se tace, sullo schermo c'è la domanda. */
    private static final int QUICK_MS = 1000;
    private static final int CONSENT_MS = 40000;
    private static final String MEMORY = "samsung";
    private static final Map<RemoteKey, String> CODES = codes();

    private volatile Channel channel = null;

    private SamsungTv(Target target) {
        super(target);
    }

    private static Map<RemoteKey, String> codes() {
        Map<RemoteKey, String> codes = new EnumMap<RemoteKey, String>(RemoteKey.class);
        codes.put(RemoteKey.POWER, "KEY_POWER");
        codes.put(RemoteKey.UP, "KEY_UP");
        codes.put(RemoteKey.DOWN, "KEY_DOWN");
        codes.put(RemoteKey.LEFT, "KEY_LEFT");
        codes.put(RemoteKey.RIGHT, "KEY_RIGHT");
        codes.put(RemoteKey.OK, "KEY_ENTER");
        codes.put(RemoteKey.BACK, "KEY_RETURN");
        codes.put(RemoteKey.HOME, "KEY_HOME");
        codes.put(RemoteKey.MENU, "KEY_MENU");
        codes.put(RemoteKey.INPUT, "KEY_SOURCE");
        codes.put(RemoteKey.VOLUME_UP, "KEY_VOLUP");
        codes.put(RemoteKey.VOLUME_DOWN, "KEY_VOLDOWN");
        codes.put(RemoteKey.MUTE, "KEY_MUTE");
        codes.put(RemoteKey.CHANNEL_UP, "KEY_CHUP");
        codes.put(RemoteKey.CHANNEL_DOWN, "KEY_CHDOWN");
        codes.put(RemoteKey.PLAY, "KEY_PLAY");
        codes.put(RemoteKey.PAUSE, "KEY_PAUSE");
        codes.put(RemoteKey.STOP, "KEY_STOP");
        codes.put(RemoteKey.REWIND, "KEY_REWIND");
        codes.put(RemoteKey.FORWARD, "KEY_FF");
        for (int number = 0; number < 10; number++) {
            codes.put(RemoteKey.digit(number), "KEY_" + number);
        }
        return codes;
    }

    /** Legge la scheda che la TV dà a chiunque: sullo schermo non compare nulla. */
    static Dialect find(Target target) throws IOException {
        Json info;
        try {
            info = Json.parse(Web.ask(target.link, target.host, CLEAR, false, "GET", "/api/v2/",
                "", "", 1500).text);
        } catch (IOException other) {
            return null;
        }
        Json device = info.get("device");
        String type = info.get("type").text() + device.get("type").text();
        // Quelle del 2014 e 2015 ("15_HAWKM") hanno la scheda ma vogliono altri messaggi
        if (!type.contains("Samsung SmartTV")
                || device.get("model").text().matches("1[0-5]_.*")) {
            return null;
        }
        return new SamsungTv(target);
    }

    @Override
    String name(Lang lang) {
        return lang.pick("TV Samsung", "Samsung TV");
    }

    @Override
    List<RemoteKey> keys() {
        return new ArrayList<RemoteKey>(CODES.keySet());
    }

    // ---------------------------------------------------------------- collegamento

    /** Il canale dei tasti. La TV risponde alla richiesta di entrare con un evento. */
    private static class Channel extends Ws {
        private static final String ENTER = "ms.channel.connect";
        private static final String NO = "ms.channel.unauthorized";
        /** Nessuno ha risposto alla domanda, o il telefono sta in un'altra sottorete. */
        private static final String LATE = "ms.channel.timeOut";

        private final Grant grant;
        private String verdict = "";
        private String token = "";

        Channel(Target target, int port, boolean secure, Grant grant) {
            super(target, port, secure);
            this.grant = grant;
        }

        @Override
        String path() {
            String name = Base64.getEncoder().encodeToString(
                "Sentinella".getBytes(StandardCharsets.UTF_8));
            String path = "/api/v2/channels/samsung.remote.control?name=" + encode(name);
            // In chiaro il gettone non si manda: lo leggerebbe tutta la rete
            if (secure && !grant.tokenFor(print()).isEmpty()) {
                path = path + "&token=" + encode(grant.tokenFor(print()));
            }
            return path;
        }

        private static String encode(String text) {
            try {
                return URLEncoder.encode(text, "UTF-8");
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        /** Prima della risposta certe TV mandano altri eventi: si saltano. */
        @Override
        synchronized void onText(String text) {
            Json json = Json.parse(text);
            String event = json.get("event").text();
            if (event.equals(ENTER)) {
                token = json.get("data").get("token").text();
            }
            if (event.equals(ENTER) || event.equals(NO) || event.equals(LATE)) {
                verdict = event;
                notifyAll();
            }
        }

        /** Finché aspetta la persona, una TV potrebbe non rispondere nemmeno ai ping. */
        @Override
        synchronized int patienceMs() {
            if (verdict.isEmpty()) {
                return 2 * CONSENT_MS;
            }
            return super.patienceMs();
        }

        /** Che cosa ha deciso la TV; vuoto se nel tempo dato non ha deciso. */
        synchronized String await(int timeoutMs) throws IOException {
            long end = deadline(timeoutMs);
            while (verdict.isEmpty()) {
                if (!awaitNews(end)) {
                    return "";
                }
            }
            return verdict;
        }

        synchronized boolean isRefused() {
            return verdict.equals(NO);
        }

        synchronized String token() {
            return token;
        }
    }

    @Override
    Reply open(Prompt prompt) throws IOException {
        drop();
        Grant grant = Grant.read(target.memory, MEMORY);
        Channel next = new Channel(target, SECURE, true, grant);
        try {
            connect(next, CONNECT_MS);
        } catch (IOException error) {
            // Le TV con il gettone rifiutano la porta in chiaro: ci si va solo se è l'unica
            if (next.isReached() || grant.isSecure()) {
                throw error;
            }
            next = new Channel(target, CLEAR, false, grant);
            connect(next, CONNECT_MS);
        }
        String verdict = next.await(QUICK_MS);
        if (verdict.isEmpty()) {
            prompt.onConsent();
            verdict = next.await(CONSENT_MS);
        }
        if (!verdict.equals(Channel.ENTER)) {
            drop();
            if (next.secure && verdict.equals(Channel.NO)) {
                // Un gettone rifiutato non vale più: la prossima volta la TV farà la domanda
                target.memory.put(MEMORY, null);
            }
            return Reply.REFUSED;
        }
        if (next.secure) {
            Grant.save(target.memory, MEMORY, next.print(), next.token());
        }
        channel = next;
        return Reply.DONE;
    }

    // ---------------------------------------------------------------- tasti

    @Override
    Reply press(RemoteKey key) throws IOException {
        Channel open = channel;
        String code = CODES.get(key);
        if (code == null) {
            return Reply.REFUSED;
        }
        if (open == null || !open.isOpen()) {
            throw new IOException("TV non collegata");
        }
        if (open.isRefused()) {
            return Reply.REFUSED;
        }
        open.send("{\"method\": \"ms.remote.control\", \"params\": {\"Cmd\": \"Click\", "
            + "\"DataOfCmd\": \"" + code + "\", \"Option\": \"false\", "
            + "\"TypeOfRemote\": \"SendRemoteKey\"}}");
        return Reply.SENT;
    }
}
