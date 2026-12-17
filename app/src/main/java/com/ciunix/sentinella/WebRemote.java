package com.ciunix.sentinella;

import java.io.IOException;
import java.net.ConnectException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Marche che si comandano con una richiesta HTTP per tasto, senza password: Roku, TV Philips,
 * Yamaha MusicCast, Bose SoundTouch, Denon e Marantz, e chi sa solo accendere e spegnere (Shelly,
 * Tasmota, WLED). Ogni marca è una tabella: una domanda di sola lettura che la riconosce e una
 * parola per ogni tasto. Chi chiede una password non si riconosce: qui non se ne provano.
 * La fonte dei messaggi è scritta accanto a ogni marca.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class WebRemote extends Dialect {

    private static final int FIND_MS = 3000;
    /** Per una risposta, quando sulla stessa porta ci sono altre marche da provare. */
    private static final int ASK_MS = 1000;
    private static final int OPEN_MS = 4000;
    private static final int PRESS_MS = 5000;
    private static final int RELEASE_MS = 1500;
    private static final int MAX_MODEL = 40;
    /** Cinquanta tocchi per tutta la corsa del volume. */
    private static final int TOUCHES = 50;
    private static final int UNKNOWN = -1;
    private static final String JSON = "Content-Type: application/json\r\n";
    private static final int[] PORTS =
        {80, Denon.PORT, Roku.PORT, Philips.PORT, SoundTouch.PORT};

    final Line line;
    final int port;
    private final String italian;
    private final String english;
    private final String model;
    /**
     * Una parola per ogni tasto: un nome, un percorso o un corpo, come vuole la marca. Con %d il
     * volume si manda per numero. Due parole per MUTE sono quella che toglie l'audio e quella che
     * lo rimette.
     */
    final Map<RemoteKey, String> words = new EnumMap<RemoteKey, String>(RemoteKey.class);
    /** Null se l'apparecchio non lo dice. */
    volatile Boolean on = null;
    volatile Boolean muted = null;
    volatile int volume = UNKNOWN;
    int most = 100;

    private WebRemote(Door door, String italian, String english, String model) {
        super(door.target);
        this.line = new Line(door.target);
        this.port = door.port;
        this.italian = italian;
        this.english = english;
        this.model = NetworkScanner.clean(model, MAX_MODEL);
    }

    /** Legge com'è adesso l'apparecchio. */
    abstract void read() throws IOException;

    /** Manda una parola, una volta sola. */
    abstract Reply send(String word) throws IOException;

    // ---------------------------------------------------------------- ricerca

    /** Una porta da riconoscere: una domanda dopo l'altra, finché una marca risponde. */
    private static class Door {
        final Target target;
        final int port;
        private final Line line;
        private boolean shut = false;

        Door(Target target, Line line, int port) {
            this.target = target;
            this.line = line;
            this.port = port;
        }

        /** Il testo di una pagina, vuoto se non c'è. */
        String page(String path, int atMost) {
            if (shut) {
                return "";
            }
            try {
                Web.Reply reply = line.ask(port, "GET", path, "", "", atMost);
                // Chi chiede una password si lascia stare: nessun'altra domanda
                shut = reply.status == 401;
                if (reply.isOk()) {
                    return reply.text;
                }
            } catch (ConnectException closed) {
                shut = true;
            } catch (IOException ignored) {
                // A questa non risponde: forse alla prossima
            }
            return "";
        }
    }

    /** Bussa a tutte le porte insieme: la prima marca che risponde è quella. */
    static Dialect find(final Target target) throws IOException {
        List<Line> lines = new ArrayList<Line>();
        List<Callable<Dialect>> jobs = new ArrayList<Callable<Dialect>>();
        for (int port : PORTS) {
            final Line line = new Line(target);
            final Door door = new Door(target, line, port);
            line.within(FIND_MS);
            lines.add(line);
            jobs.add(new Callable<Dialect>() {
                @Override
                public Dialect call() throws IOException {
                    Dialect found = knock(door);
                    if (found == null) {
                        throw new IOException("Nessuna marca conosciuta");
                    }
                    return found;
                }
            });
        }
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        try {
            return pool.invokeAny(jobs);
        } catch (ExecutionException nobody) {
            return null;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException("Ricerca interrotta");
        } finally {
            pool.shutdownNow();
            for (Line line : lines) {
                line.cut();
            }
        }
    }

    private static Dialect knock(Door door) {
        switch (door.port) {
            case Roku.PORT:
                return Roku.find(door);
            case Philips.PORT:
                return Philips.find(door);
            case SoundTouch.PORT:
                return SoundTouch.find(door);
            case Denon.PORT:
                return Denon.find(door);
            default:
                Dialect found = Plug.find(door);
                if (found == null) {
                    found = MusicCast.find(door);
                }
                if (found == null) {
                    found = Denon.find(door);
                }
                return found;
        }
    }

    // ---------------------------------------------------------------- tasti

    @Override
    String name(Lang lang) {
        String brand = lang.pick(italian, english);
        if (model.isEmpty()) {
            return brand;
        }
        return brand + " (" + model + ")";
    }

    @Override
    List<RemoteKey> keys() {
        return Collections.unmodifiableList(new ArrayList<RemoteKey>(words.keySet()));
    }

    @Override
    Reply open(Prompt prompt) throws IOException {
        line.mend();
        line.within(OPEN_MS);
        read();
        return Reply.DONE;
    }

    @Override
    Reply press(RemoteKey key) throws IOException {
        String word = words.get(key);
        if (word == null) {
            return Reply.REFUSED;
        }
        line.within(PRESS_MS);
        if (key.group == RemoteKey.Group.POWER) {
            return power(key, word);
        }
        if (word.contains("%d")) {
            return turn(key, word);
        }
        if (key == RemoteKey.MUTE && word.contains(" ")) {
            return mute(word.split(" "));
        }
        if (Boolean.FALSE.equals(on)) {
            // Un tasto qualunque può averlo acceso
            on = null;
        }
        return send(word);
    }

    private Reply power(RemoteKey key, String word) throws IOException {
        Boolean before = on;
        // Se la risposta si perde, o se il tasto è uno solo, non si sa più com'è
        on = null;
        Reply reply = send(word);
        if (reply == Reply.REFUSED) {
            on = before;
        } else if (key != RemoteKey.POWER) {
            on = key == RemoteKey.ON;
        }
        return reply;
    }

    /** Si parte dal volume di adesso: qualcuno può averlo cambiato a mano. */
    private Reply turn(RemoteKey key, String word) throws IOException {
        read();
        int now = volume;
        if (now == UNKNOWN) {
            return Reply.REFUSED;
        }
        int step = Math.max(1, Math.round(most / (float) TOUCHES));
        int wanted = Math.max(0, now - step);
        if (key == RemoteKey.VOLUME_UP) {
            // Chi è già oltre il limite non scende chiedendo di salire
            wanted = Math.max(now, Math.min(most, now + step));
        }
        volume = UNKNOWN;
        Reply reply = send(String.format(Locale.ROOT, word, wanted));
        volume = now;
        if (reply == Reply.DONE) {
            volume = wanted;
        }
        return reply;
    }

    /** both: la parola che toglie l'audio e quella che lo rimette. Quale serve, lo si legge. */
    private Reply mute(String[] both) throws IOException {
        read();
        Boolean now = muted;
        if (now == null) {
            return Reply.REFUSED;
        }
        String word = both[0];
        if (now) {
            word = both[1];
        }
        muted = null;
        Reply reply = send(word);
        muted = now;
        if (reply == Reply.DONE) {
            muted = !now;
        }
        return reply;
    }

    @Override
    void close() {
        line.cut();
    }

    // ---------------------------------------------------------------- stato

    @Override
    String state(Lang lang) {
        List<String> parts = new ArrayList<String>();
        Boolean now = on;
        if (Boolean.FALSE.equals(now)) {
            return lang.pick("Spento", "Off");
        }
        if (now != null) {
            parts.add(lang.pick("acceso", "on"));
        }
        if (volume != UNKNOWN) {
            parts.add("volume " + volume);
        }
        if (Boolean.TRUE.equals(muted)) {
            parts.add(lang.pick("senza audio", "muted"));
        }
        return Renderer.sentence(parts);
    }

    /** Dopo un tasto: il comando è già andato, se lo stato non si legge pazienza. */
    void refresh() {
        try {
            read();
        } catch (IOException ignored) {
            // Si leggerà la prossima volta
        }
    }

    static Reply told(Web.Reply reply) {
        if (reply.isOk()) {
            return Reply.DONE;
        }
        return Reply.REFUSED;
    }

    /** Sì o no, scritto come lo scrive ogni marca; null se non è né l'uno né l'altro. */
    static Boolean truth(String text) {
        String word = text.toLowerCase(Locale.ROOT);
        if (word.equals("true") || word.equals("on")) {
            return true;
        }
        if (word.equals("false") || word.equals("off") || word.equals("standby")) {
            return false;
        }
        return null;
    }

    static int whole(String text) {
        if (text.matches("[0-9]{1,5}")) {
            return Integer.parseInt(text);
        }
        return UNKNOWN;
    }

    // ---------------------------------------------------------------- Roku

    /**
     * Roku, lettori e TV: External Control Protocol. Fonti: la libreria rokuecp e il collegamento
     * di openHAB (github.com/openhab/openhab-addons).
     */
    private static class Roku extends WebRemote {
        static final int PORT = 8060;
        private static final String INFO = "/query/device-info";

        static Dialect find(Door door) {
            Xml info = Xml.parse(door.page(INFO, FIND_MS)).first("device-info");
            if (info == null) {
                return null;
            }
            return new Roku(door, info);
        }

        Roku(Door door, Xml info) {
            super(door, "Roku", "Roku", info.childText("friendly-model-name"));
            words.put(RemoteKey.UP, "Up");
            words.put(RemoteKey.DOWN, "Down");
            words.put(RemoteKey.LEFT, "Left");
            words.put(RemoteKey.RIGHT, "Right");
            words.put(RemoteKey.OK, "Select");
            words.put(RemoteKey.BACK, "Back");
            words.put(RemoteKey.HOME, "Home");
            // Il tasto con l'asterisco
            words.put(RemoteKey.MENU, "Info");
            words.put(RemoteKey.PLAY_PAUSE, "Play");
            words.put(RemoteKey.REWIND, "Rev");
            words.put(RemoteKey.FORWARD, "Fwd");
            if (info.childText("is-tv").equals("true")) {
                // Tutto maiuscolo, o i modelli più vecchi non lo capiscono (openHAB)
                words.put(RemoteKey.ON, "POWERON");
                words.put(RemoteKey.OFF, "PowerOff");
                words.put(RemoteKey.VOLUME_UP, "VolumeUp");
                words.put(RemoteKey.VOLUME_DOWN, "VolumeDown");
                words.put(RemoteKey.MUTE, "VolumeMute");
                words.put(RemoteKey.CHANNEL_UP, "ChannelUp");
                words.put(RemoteKey.CHANNEL_DOWN, "ChannelDown");
            }
        }

        @Override
        void read() throws IOException {
            String mode = Xml.parse(line.get(port, INFO).text).textOf("power-mode");
            on = null;
            if (!mode.isEmpty()) {
                // Da spenta dice Ready o DisplayOff (openHAB)
                on = mode.equals("PowerOn");
            }
        }

        /** Con i comandi dalla rete limitati nelle sue impostazioni, Roku risponde 403. */
        @Override
        Reply send(String word) throws IOException {
            return told(line.ask(port, "POST", "/keypress/" + word, "", "", line.left()));
        }
    }

    // ---------------------------------------------------------------- Philips

    /**
     * TV Philips con JointSpace, quelle che non chiedono un codice. Fonti: JointSpace API
     * Documentation per la versione 1, la libreria haphilipsjs per la 5 e la 6.
     */
    private static class Philips extends WebRemote {
        static final int PORT = 1925;
        private final String base;

        static Dialect find(Door door) {
            for (String base : new String[] {"/1", "/6", "/5"}) {
                Json system = parse(door.page(base + "/system", ASK_MS));
                // La prima pagina è aperta a tutti: il volume solo dove non serve un codice
                if (system.has("menulanguage")
                        && parse(door.page(base + "/audio/volume", ASK_MS)).has("current")) {
                    return new Philips(door, base, system.get("model").text());
                }
            }
            return null;
        }

        Philips(Door door, String base, String model) {
            super(door, "TV Philips", "Philips TV", model);
            this.base = base;
            words.put(RemoteKey.POWER, "Standby");
            words.put(RemoteKey.UP, "CursorUp");
            words.put(RemoteKey.DOWN, "CursorDown");
            words.put(RemoteKey.LEFT, "CursorLeft");
            words.put(RemoteKey.RIGHT, "CursorRight");
            words.put(RemoteKey.OK, "Confirm");
            words.put(RemoteKey.BACK, "Back");
            words.put(RemoteKey.HOME, "Home");
            words.put(RemoteKey.MENU, "Options");
            words.put(RemoteKey.INPUT, "Source");
            words.put(RemoteKey.VOLUME_UP, "VolumeUp");
            words.put(RemoteKey.VOLUME_DOWN, "VolumeDown");
            words.put(RemoteKey.MUTE, "Mute");
            words.put(RemoteKey.CHANNEL_UP, "ChannelStepUp");
            words.put(RemoteKey.CHANNEL_DOWN, "ChannelStepDown");
            words.put(RemoteKey.PLAY_PAUSE, "PlayPause");
            words.put(RemoteKey.STOP, "Stop");
            words.put(RemoteKey.PREVIOUS, "Previous");
            words.put(RemoteKey.NEXT, "Next");
            words.put(RemoteKey.REWIND, "Rewind");
            words.put(RemoteKey.FORWARD, "FastForward");
            for (int digit = 0; digit <= 9; digit++) {
                words.put(RemoteKey.digit(digit), "Digit" + digit);
            }
        }

        /** Certe TV lasciano virgole di troppo, che in JSON non si può (haphilipsjs). */
        private static Json parse(String text) {
            return Json.parse(text.replace("{,", "{").replace(",}", "}").replace(",,", ","));
        }

        @Override
        void read() throws IOException {
            Json sound = parse(line.get(port, base + "/audio/volume").text);
            volume = whole(sound.get("current").text());
            muted = truth(sound.get("muted").text());
        }

        @Override
        Reply send(String word) throws IOException {
            Reply reply = told(line.ask(port, "POST", base + "/input/key", JSON,
                "{\"key\":" + Json.quote(word) + "}", line.left()));
            if (word.startsWith("Volume") || word.equals("Mute")) {
                refresh();
            }
            return reply;
        }
    }

    // ---------------------------------------------------------------- Yamaha

    /**
     * Yamaha MusicCast: stereo, ricevitori, soundbar e altoparlanti. Tutto con GET, anche i
     * comandi. Fonte: Yamaha Extended Control API Specification (Basic) 2.00.
     */
    private static class MusicCast extends WebRemote {
        private static final String BASE = "/YamahaExtendedControl/v1/";

        static Dialect find(Door door) {
            Json info = Json.parse(door.page(BASE + "system/getDeviceInfo", ASK_MS));
            if (!info.has("response_code") || !info.has("model_name")) {
                return null;
            }
            return new MusicCast(door, info.get("model_name").text());
        }

        MusicCast(Door door, String model) {
            super(door, "Yamaha MusicCast", "Yamaha MusicCast", model);
            words.put(RemoteKey.ON, "main/setPower?power=on");
            words.put(RemoteKey.OFF, "main/setPower?power=standby");
            words.put(RemoteKey.VOLUME_UP, "main/setVolume?volume=%d");
            words.put(RemoteKey.VOLUME_DOWN, "main/setVolume?volume=%d");
            words.put(RemoteKey.MUTE, "main/setMute?enable=true main/setMute?enable=false");
            words.put(RemoteKey.PLAY, "netusb/setPlayback?playback=play");
            words.put(RemoteKey.PAUSE, "netusb/setPlayback?playback=pause");
            words.put(RemoteKey.STOP, "netusb/setPlayback?playback=stop");
            words.put(RemoteKey.PREVIOUS, "netusb/setPlayback?playback=previous");
            words.put(RemoteKey.NEXT, "netusb/setPlayback?playback=next");
        }

        @Override
        void read() throws IOException {
            Json status = Json.parse(line.get(port, BASE + "main/getStatus").text);
            on = truth(status.get("power").text());
            muted = truth(status.get("mute").text());
            volume = whole(status.get("volume").text());
            most = Math.max(0, whole(status.get("max_volume").text()));
        }

        /** Il sì o il no è nel testo: la risposta è sempre 200. */
        @Override
        Reply send(String word) throws IOException {
            Json reply = Json.parse(line.get(port, BASE + word).text);
            if (reply.get("response_code").text().equals("0")) {
                return Reply.DONE;
            }
            return Reply.REFUSED;
        }
    }

    // ---------------------------------------------------------------- Bose

    /**
     * Bose SoundTouch. Fonte: la libreria libsoundtouch. Il documento di Bose (SoundTouch Web
     * API) dice le stesse cose, ma ha delle condizioni d'uso per chi pubblica un'app.
     */
    private static class SoundTouch extends WebRemote {
        static final int PORT = 8090;
        private static final String MUTE = "MUTE";

        static Dialect find(Door door) {
            Xml info = Xml.parse(door.page("/info", FIND_MS)).first("info");
            if (info == null || info.attribute("deviceID").isEmpty()) {
                return null;
            }
            return new SoundTouch(door, info.childText("type"));
        }

        SoundTouch(Door door, String model) {
            super(door, "Bose", "Bose", model);
            words.put(RemoteKey.POWER, "POWER");
            // Non i tasti del volume: con quelli, se il rilascio si perde, sale e non si ferma
            words.put(RemoteKey.VOLUME_UP, "<volume>%d</volume>");
            words.put(RemoteKey.VOLUME_DOWN, "<volume>%d</volume>");
            words.put(RemoteKey.MUTE, MUTE);
            words.put(RemoteKey.PLAY, "PLAY");
            words.put(RemoteKey.PAUSE, "PAUSE");
            words.put(RemoteKey.STOP, "STOP");
            words.put(RemoteKey.PREVIOUS, "PREV_TRACK");
            words.put(RemoteKey.NEXT, "NEXT_TRACK");
        }

        @Override
        void read() throws IOException {
            Xml sound = Xml.parse(line.get(port, "/volume").text);
            volume = whole(sound.textOf("actualvolume"));
            muted = truth(sound.textOf("muteenabled"));
            Xml playing = Xml.parse(line.get(port, "/now_playing").text).first("nowPlaying");
            on = null;
            if (playing != null && !playing.attribute("source").isEmpty()) {
                on = !playing.attribute("source").equals("STANDBY");
            }
        }

        /** Un tasto è fatto di due messaggi, giù e su. */
        @Override
        Reply send(String word) throws IOException {
            Reply reply;
            if (word.startsWith("<")) {
                reply = told(line.ask(port, "POST", "/volume", "", word, line.left()));
            } else {
                try {
                    reply = told(line.ask(port, "POST", "/key", "", key("press", word),
                        line.left()));
                } finally {
                    release(word);
                }
            }
            if (word.startsWith("<") || word.equals(MUTE)) {
                // Alzare il volume rimette anche l'audio
                refresh();
            }
            return reply;
        }

        /** Senza, il tasto resta giù: parte anche a risposta persa, o a pagina già chiusa. */
        private void release(String word) throws IOException {
            Line last = new Line(target);
            last.within(RELEASE_MS);
            last.ask(port, "POST", "/key", "", key("release", word), RELEASE_MS);
        }

        private static String key(String state, String word) {
            return "<key state=\"" + state + "\" sender=\"Gabbo\">" + word + "</key>";
        }
    }

    // ---------------------------------------------------------------- Denon e Marantz

    /**
     * Ricevitori Denon e Marantz con la rete: le pagine che usa l'app della marca, sulla porta 80
     * e dal 2016 sulla 8080. Fonte: la libreria denonavr, con le risposte vere che conserva.
     */
    private static class Denon extends WebRemote {
        static final int PORT = 8080;
        private static final String BASE = "/goform/";
        private static final String STATUS = BASE + "formMainZone_MainZoneXmlStatus.xml";
        private static final String DIRECT = "formiPhoneAppDirect.xml?";
        /** Due domande, e le risposte nello stesso ordine: acceso, e senza audio. */
        private static final String QUESTIONS = "<?xml version='1.0' encoding='utf-8'?>\n"
            + "<tx><cmd id=\"1\">GetAllZonePowerStatus</cmd>"
            + "<cmd id=\"1\">GetAllZoneMuteStatus</cmd></tx>";

        static Dialect find(Door door) {
            Xml info = Xml.parse(door.page(BASE + "Deviceinfo.xml", FIND_MS))
                .first("Device_Info");
            if (info != null && info.childText("CommApiVers").matches("0210|0220|0250|030[01]")) {
                String brand = "Denon";
                if (info.childText("BrandCode").equals("1")) {
                    brand = "Marantz";
                }
                return new Denon(door, brand, brand,
                    info.childText("ModelName").replace("*", ""));
            }
            // I più vecchi hanno solo questa, che non dice né marca né modello
            if (value(door.page(STATUS, FIND_MS), "MasterVolume").isEmpty()) {
                return null;
            }
            return new Denon(door, "Denon o Marantz", "Denon or Marantz", "");
        }

        Denon(Door door, String italian, String english, String model) {
            super(door, italian, english, model);
            words.put(RemoteKey.ON, "formiPhoneAppPower.xml?1+PowerOn");
            words.put(RemoteKey.OFF, "formiPhoneAppPower.xml?1+PowerStandby");
            words.put(RemoteKey.UP, DIRECT + "MNCUP");
            words.put(RemoteKey.DOWN, DIRECT + "MNCDN");
            words.put(RemoteKey.LEFT, DIRECT + "MNCLT");
            words.put(RemoteKey.RIGHT, DIRECT + "MNCRT");
            words.put(RemoteKey.OK, DIRECT + "MNENT");
            words.put(RemoteKey.BACK, DIRECT + "MNRTN");
            words.put(RemoteKey.MENU, DIRECT + "MNOPT");
            words.put(RemoteKey.VOLUME_UP, DIRECT + "MVUP");
            words.put(RemoteKey.VOLUME_DOWN, DIRECT + "MVDOWN");
            words.put(RemoteKey.MUTE, "formiPhoneAppMute.xml?1+MuteOn"
                + " formiPhoneAppMute.xml?1+MuteOff");
            words.put(RemoteKey.PLAY, DIRECT + "NS9A");
            words.put(RemoteKey.PAUSE, DIRECT + "NS9B");
            words.put(RemoteKey.STOP, DIRECT + "NS9C");
        }

        /** In quella pagina ogni cosa sta in un elemento "value" dentro il suo. */
        private static String value(String page, String name) {
            Xml item = Xml.parse(page).first(name);
            if (item == null) {
                return "";
            }
            return item.childText("value");
        }

        @Override
        void read() throws IOException {
            String page = line.get(port, STATUS).text;
            String power = value(page, "Power");
            String mute = value(page, "Mute");
            if (power.isEmpty()) {
                // Quelli dal 2016 non hanno più la pagina, ma rispondono a queste domande
                List<Xml> answers = Xml.parse(line.ask(port, "POST", BASE + "AppCommand.xml", "",
                    QUESTIONS, line.left()).text).all("cmd");
                if (answers.size() == 2) {
                    power = answers.get(0).childText("zone1");
                    mute = answers.get(1).childText("zone1");
                }
            }
            on = truth(power);
            muted = truth(mute);
        }

        @Override
        Reply send(String word) throws IOException {
            return told(line.get(port, BASE + word));
        }
    }

    // ---------------------------------------------------------------- interruttori e luci

    /**
     * Interruttori, prese e luci: solo acceso e spento, solo il primo canale. Fonti: i documenti
     * di chi li fa, shelly-api-docs.shelly.cloud, tasmota.github.io/docs e kno.wled.ge.
     */
    private static class Plug extends WebRemote {
        /**
         * Famiglia, nome nelle due lingue, la pagina che dice com'è e il campo in cui lo dice, le
         * parole per accendere e per spegnere. Con una graffa sono un corpo per quella pagina.
         */
        private static final String[][] TABLE = {
            {"shelly 1", "Interruttore Shelly", "Shelly switch", "/relay/0", "ison",
                "/relay/0?turn=on", "/relay/0?turn=off"},
            {"shelly 1", "Luce Shelly", "Shelly light", "/light/0", "ison",
                "/light/0?turn=on", "/light/0?turn=off"},
            {"shelly 2", "Interruttore Shelly", "Shelly switch", "/rpc/Switch.GetStatus?id=0",
                "output", "/rpc/Switch.Set?id=0&on=true", "/rpc/Switch.Set?id=0&on=false"},
            {"shelly 2", "Luce Shelly", "Shelly light", "/rpc/Light.GetStatus?id=0",
                "output", "/rpc/Light.Set?id=0&on=true", "/rpc/Light.Set?id=0&on=false"},
            {"wled", "Luce WLED", "WLED light", "/json/state", "on",
                "{\"on\":true}", "{\"on\":false}"},
            // Un comando senza valore è una domanda. Con più relè il primo si chiama POWER1. Dalla
            // 15.4.0.2 Tasmota ascolta solo la propria pagina, finché chi l'ha installato non
            // mette SetOption128 a 1: qui non ci si finge quella pagina
            {"tasmota", "Interruttore Tasmota", "Tasmota switch", "/cm?cmnd=Power", "POWER",
                "/cm?cmnd=Power%20On", "/cm?cmnd=Power%20Off"}};
        private final String status;
        private final String field;

        static Dialect find(Door door) {
            String family = family(door);
            for (String[] row : TABLE) {
                if (row[0].equals(family)) {
                    Json now = Json.parse(door.page(row[3], ASK_MS));
                    for (String field : new String[] {row[4], row[4] + "1"}) {
                        if (now.has(field)) {
                            return new Plug(door, row, field);
                        }
                    }
                }
            }
            return null;
        }

        /** Shelly si presenta anche quando ha una password, e dice di averla. */
        private static String family(Door door) {
            Json shelly = Json.parse(door.page("/shelly", ASK_MS));
            if (shelly.has("mac") && shelly.get("gen").number(1) >= 2
                    && !shelly.get("auth_en").isTrue()) {
                return "shelly 2";
            }
            if (shelly.has("mac") && shelly.has("auth") && !shelly.get("auth").isTrue()) {
                return "shelly 1";
            }
            if (Json.parse(door.page("/json/info", ASK_MS)).get("brand").text().equals("WLED")) {
                return "wled";
            }
            return "tasmota";
        }

        Plug(Door door, String[] row, String field) {
            super(door, row[1], row[2], "");
            this.status = row[3];
            this.field = field;
            words.put(RemoteKey.ON, row[5]);
            words.put(RemoteKey.OFF, row[6]);
        }

        @Override
        void read() throws IOException {
            on = truth(Json.parse(line.get(port, status).text).get(field).text());
        }

        @Override
        Reply send(String word) throws IOException {
            if (word.startsWith("{")) {
                return told(line.ask(port, "POST", status, JSON, word, line.left()));
            }
            return told(line.get(port, word));
        }
    }
}
