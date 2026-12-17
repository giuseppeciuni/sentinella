package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Google Cast: i Chromecast, gli altoparlanti e le TV che lo hanno dentro. Non chiede permessi:
 * per scelta di Google obbedisce a chiunque stia nella stessa rete. Comanda il volume e, se l'app
 * in corso lo accetta, ciò che sta riproducendo; non accende, e non ha frecce né canali.
 *
 * Messaggi: https://github.com/home-assistant-libs/pychromecast
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Cast extends TvDialect {

    private static final int PORT = 8009;
    private static final int FIND_MS = 2800;
    private static final int CONNECT_MS = 6000;
    private static final int ANSWER_MS = 3000;

    private static final String CONNECTION = "urn:x-cast:com.google.cast.tp.connection";
    private static final String HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat";
    private static final String RECEIVER = "urn:x-cast:com.google.cast.receiver";
    private static final String MEDIA = "urn:x-cast:com.google.cast.media";
    /** L'apparecchio stesso; le app che ci girano hanno un nome loro. */
    private static final String PLATFORM = "receiver-0";

    private volatile Wire wire = null;

    private Cast(Target target) {
        super(target);
    }

    /** Chiede come sta l'apparecchio, come fa ogni telefono per mostrare il tasto Trasmetti. */
    static Dialect find(Target target) throws IOException {
        long end = TvLine.deadline(FIND_MS);
        Wire line = new Wire(target);
        try {
            line.open(TvLine.left(end));
            if (line.readStatus(TvLine.left(end))) {
                return new Cast(target);
            }
            return null;
        } catch (IOException other) {
            return null;
        } finally {
            line.close();
        }
    }

    @Override
    String name(Lang lang) {
        return "Google Cast";
    }

    @Override
    List<RemoteKey> keys() {
        Wire open = wire;
        if (open == null) {
            // Prima di collegarsi si sa solo questo
            return Arrays.asList(RemoteKey.VOLUME_UP, RemoteKey.VOLUME_DOWN, RemoteKey.MUTE);
        }
        return open.keys();
    }

    @Override
    String state(Lang lang) {
        Wire open = wire;
        if (open == null || !open.isOpen()) {
            return "";
        }
        return open.state(lang);
    }

    @Override
    Reply open(Prompt prompt) throws IOException {
        drop();
        Wire next = new Wire(target);
        connect(next, CONNECT_MS);
        if (!next.readStatus(ANSWER_MS)) {
            drop();
            throw new SocketTimeoutException("L'apparecchio non risponde");
        }
        next.awaitMedia();
        wire = next;
        return Reply.DONE;
    }

    @Override
    Reply press(RemoteKey key) throws IOException {
        Wire open = wire;
        if (open == null || !open.isOpen()) {
            throw new IOException("Apparecchio non collegato");
        }
        if (!open.keys().contains(key)) {
            return Reply.REFUSED;
        }
        return open.press(key);
    }

    // ---------------------------------------------------------------- linea

    /** Messaggi JSON dentro un protobuf, ognuno con davanti la sua misura in quattro byte. */
    private static class Wire extends TvLine {
        private int requests = 0;
        /** Il numero della domanda a cui si aspetta risposta. */
        private int waited = 0;
        private Json answer = null;

        private Json volume = Json.NONE;
        /** Dove sta l'app che riproduce qualcosa, vuoto se non ce n'è. */
        private String app = "";
        private String session = "";
        /** Ciò che sta riproducendo: il suo numero, zero se nulla, e che cosa accetta. */
        private int media = 0;
        private int accepts = 0;
        private boolean mediaKnown = true;

        Wire(Target target) {
            super(target, PORT, true, null);
        }

        @Override
        void greet() throws IOException {
            tell(PLATFORM, CONNECTION, "{\"type\": \"CONNECT\", \"origin\": {}}");
        }

        @Override
        void beat() throws IOException {
            tell(PLATFORM, HEARTBEAT, "{\"type\": \"PING\"}");
        }

        private void tell(String to, String namespace, String json) throws IOException {
            byte[] data = new Proto().put(1, 0).put(2, "sender-0").put(3, to).put(4, namespace)
                .put(5, 0).put(6, json).bytes();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int shift = 24; shift >= 0; shift = shift - 8) {
                out.write(data.length >> shift);
            }
            out.write(data, 0, data.length);
            write(out.toByteArray());
        }

        @Override
        void next() throws IOException {
            long length = 0;
            for (byte piece : read(4)) {
                length = length << 8 | (piece & 0xFF);
            }
            Proto message = Proto.parse(read(length));
            String from = message.text(2);
            String namespace = message.text(4);
            Json json = Json.parse(message.text(6));
            String type = json.get("type").text();
            if (namespace.equals(HEARTBEAT) && type.equals("PING")) {
                tell(PLATFORM, HEARTBEAT, "{\"type\": \"PONG\"}");
            } else if (namespace.equals(CONNECTION) && type.equals("CLOSE")) {
                if (from.equals(PLATFORM)) {
                    throw new EOFException("L'apparecchio ha chiuso");
                }
                onMedia(from, Json.NONE);
            } else if (namespace.equals(RECEIVER) && type.equals("RECEIVER_STATUS")) {
                onStatus(json.get("status"));
            } else if (namespace.equals(MEDIA) && type.equals("MEDIA_STATUS")) {
                onMedia(from, json.get("status").at(0));
            }
            settle(json);
        }

        private synchronized void settle(Json json) {
            if (waited != 0 && json.get("requestId").number(0) == waited) {
                answer = json;
            }
            notifyAll();
        }

        private void onStatus(Json status) throws IOException {
            Json running = Json.NONE;
            Json apps = status.get("applications");
            for (int index = 0; index < apps.size(); index++) {
                Json spaces = apps.at(index).get("namespaces");
                for (int space = 0; space < spaces.size(); space++) {
                    if (spaces.at(space).get("name").text().equals(MEDIA)) {
                        running = apps.at(index);
                    }
                }
            }
            String place = running.get("transportId").text();
            synchronized (this) {
                volume = status.get("volume");
                session = running.get("sessionId").text();
                if (place.equals(app)) {
                    return;
                }
                app = place;
                media = 0;
                mediaKnown = place.isEmpty();
            }
            if (!place.isEmpty()) {
                // Un'altra app: le si chiede che cosa sta riproducendo
                tell(place, CONNECTION, "{\"type\": \"CONNECT\", \"origin\": {}}");
                tell(place, MEDIA, "{\"type\": \"GET_STATUS\", \"requestId\": " + number() + "}");
            }
        }

        private synchronized void onMedia(String from, Json playing) {
            if (!from.equals(app)) {
                return;
            }
            mediaKnown = true;
            media = (int) playing.get("mediaSessionId").number(0);
            if (playing.has("supportedMediaCommands")) {
                accepts = (int) playing.get("supportedMediaCommands").number(0);
            }
        }

        private synchronized int number() {
            requests = requests + 1;
            return requests;
        }

        /** La risposta alla domanda, null se non arriva in tempo. fields: ciò che segue il tipo. */
        private Json ask(String to, String namespace, String type, String fields, String after,
                         int timeoutMs) throws IOException {
            int number = number();
            synchronized (this) {
                waited = number;
                answer = null;
            }
            tell(to, namespace, "{\"type\": \"" + type + "\"" + fields + ", \"requestId\": "
                + number + after + "}");
            long end = deadline(timeoutMs);
            synchronized (this) {
                while (answer == null) {
                    if (!awaitNews(end)) {
                        return null;
                    }
                }
                return answer;
            }
        }

        boolean readStatus(int timeoutMs) throws IOException {
            Json status = ask(PLATFORM, RECEIVER, "GET_STATUS", "", "", timeoutMs);
            return status != null && status.get("type").text().equals("RECEIVER_STATUS");
        }

        /** Aspetta, ma non a lungo, che l'app in corso dica che cosa accetta. */
        synchronized void awaitMedia() throws IOException {
            long end = deadline(ANSWER_MS);
            while (!mediaKnown) {
                if (!awaitNews(end)) {
                    return;
                }
            }
        }

        // ------------------------------------------------------------ tasti

        synchronized List<RemoteKey> keys() {
            List<RemoteKey> keys = new ArrayList<RemoteKey>();
            // Volume fisso: lo decide la TV a cui è attaccato
            if (!volume.get("controlType").text().equals("fixed")) {
                keys.add(RemoteKey.VOLUME_UP);
                keys.add(RemoteKey.VOLUME_DOWN);
                keys.add(RemoteKey.MUTE);
            }
            if (media != 0) {
                if ((accepts & 1) != 0) {
                    keys.add(RemoteKey.PLAY);
                    keys.add(RemoteKey.PAUSE);
                }
                keys.add(RemoteKey.STOP);
                if ((accepts & 128) != 0) {
                    keys.add(RemoteKey.PREVIOUS);
                }
                if ((accepts & 64) != 0) {
                    keys.add(RemoteKey.NEXT);
                }
            }
            return keys;
        }

        Reply press(RemoteKey key) throws IOException {
            switch (key) {
                case VOLUME_UP:
                    return setVolume("\"level\": " + level(1));
                case VOLUME_DOWN:
                    return setVolume("\"level\": " + level(-1));
                case MUTE:
                    return setVolume("\"muted\": " + !isMuted());
                case NEXT:
                    return control("QUEUE_UPDATE", ", \"jump\": 1");
                case PREVIOUS:
                    return control("QUEUE_UPDATE", ", \"jump\": -1");
                default:
                    // PLAY, PAUSE e STOP si chiamano così anche qui
                    return control(key.name(), "");
            }
        }

        private synchronized boolean isMuted() {
            return volume.get("muted").isTrue();
        }

        /** Il volume un passo più su o più giù, da 0 a 1. Quanto è un passo lo dice lui. */
        private synchronized String level(int way) {
            double step = volume.get("stepInterval").number(0.05);
            step = Math.max(0.01, Math.min(0.1, step));
            double level = volume.get("level").number(0) + way * step;
            return String.format(Locale.ROOT, "%.3f", Math.max(0, Math.min(1, level)));
        }

        private Reply setVolume(String change) throws IOException {
            return judge(ask(PLATFORM, RECEIVER, "SET_VOLUME", ", \"volume\": {" + change + "}", "",
                ANSWER_MS), "RECEIVER_STATUS");
        }

        private Reply control(String type, String fields) throws IOException {
            String place;
            int playing;
            String running;
            synchronized (this) {
                place = app;
                playing = media;
                running = session;
            }
            return judge(ask(place, MEDIA, type, fields + ", \"mediaSessionId\": " + playing,
                ", \"sessionId\": " + Json.quote(running), ANSWER_MS), "MEDIA_STATUS");
        }

        /** Chi ha obbedito risponde dicendo come sta adesso; ogni altra risposta è un no. */
        private static Reply judge(Json answer, String wanted) {
            if (answer == null) {
                return Reply.SENT;
            }
            if (answer.get("type").text().equals(wanted)) {
                return Reply.DONE;
            }
            return Reply.REFUSED;
        }

        synchronized String state(Lang lang) {
            return TvDialect.volume(lang, volume.get("level").number(-1) * 100,
                volume.get("muted").isTrue());
        }
    }
}
