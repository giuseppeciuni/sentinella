package com.ciunix.sentinella;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Controllo guidato di una stanza: i punti da guardare, le risposte, le note, le foto, ciò che
 * ha trovato il telefono e, alla fine, il testo del resoconto.
 * A guardare e a decidere è la persona: qui si tiene il conto, senza mai dire che un posto è
 * sicuro. Il resoconto può finire in mano ad altri: dei dispositivi di rete senza nulla di
 * sospetto, che possono essere di altre persone, si ricorda solo quanti erano.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class RoomCheck {

    /**
     * I punti del giro, nell'ordine. Chi cerca senza una guida salta il soffitto e le prese: qui
     * vengono subito dopo la rete, quando l'attenzione è fresca. Il buio viene dopo gli oggetti,
     * perché la torcia serve a tornare su ciascuno di loro e non a illuminare la stanza a caso.
     */
    public enum Stop {
        NETWORK("La rete Wi-Fi",
            "Guardo quali apparecchi sono collegati a questa rete e che cosa trasmette qui "
            + "intorno. Ci metto circa un minuto: intanto puoi andare avanti. Ciò che è spento, o "
            + "registra su una scheda, qui non compare.",
            "The Wi-Fi network",
            "I look at which devices are connected to this network and at what is transmitting "
            + "around here. It takes about a minute: meanwhile you can go on. Whatever is off, or "
            + "records to a card, does not show up here."),
        CEILING("Il soffitto",
            "Da lassù si vede tutta la stanza, eppure chi cerca senza una guida spesso lo salta. "
            + "Guarda rilevatori di fumo, lampade, griglie e condizionatore: cerca un forellino o "
            + "un vetrino scuro che non ha motivo di esserci.",
            "The ceiling",
            "From up there the whole room can be seen, yet people searching on their own often "
            + "skip it. Look at smoke detectors, lamps, grilles and the air conditioner: look for "
            + "a tiny hole or a dark glass with no reason to be there."),
        SOCKETS("Prese e caricabatterie",
            "Anche queste si saltano facilmente, e lì la corrente non manca mai. Guarda da vicino "
            + "prese, prese multiple e caricabatterie che non sono tuoi, soprattutto se rivolti "
            + "verso il letto. Cerca un foro in più: un obiettivo nascosto può essere largo uno o "
            + "due millimetri.",
            "Sockets and chargers",
            "These are easy to skip too, and there the power never runs out. Look closely at "
            + "sockets, power strips and chargers that are not yours, especially if they face the "
            + "bed. Look for an extra hole: a hidden lens can be one or two millimetres wide."),
        BED("Ciò che guarda il letto",
            "Siediti sul letto e guardati intorno: è il posto migliore per trovare una telecamera "
            + "puntata lì, perché il suo obiettivo guarda verso di te. Passa in rassegna un "
            + "oggetto alla volta, senza saltarne.",
            "What faces the bed",
            "Sit on the bed and look around: it is the best place to find a camera aimed at it, "
            + "because its lens is looking at you. Go through one object at a time, without "
            + "skipping any."),
        OBJECTS("Gli oggetti sui mobili",
            "Sveglie, cornici, peluche, purificatori d'aria, televisore: oggetti qualunque, che "
            + "nessuno guarda due volte. Cerca forellini e vetrini scuri, anche in griglie, viti "
            + "e fessure dove non servono.",
            "Objects on the furniture",
            "Alarm clocks, picture frames, soft toys, air purifiers, the television: ordinary "
            + "things that nobody looks at twice. Look for tiny holes and dark glass, also in "
            + "grilles, screws and slots that have no reason to be there."),
        BATHROOM("Bagno e doccia",
            "Qui una telecamera non ha mai un motivo per esserci. Guarda tutto ciò che è rivolto "
            + "verso la doccia e verso il punto in cui ti cambi: griglie, prese, mensole, ganci, "
            + "flaconi.",
            "Bathroom and shower",
            "A camera never has a reason to be here. Look at everything that faces the shower and "
            + "the place where you get changed: grilles, sockets, shelves, hooks, bottles."),
        DARK("Al buio, con la torcia",
            "Abbassa le luci e torna sugli oggetti che hai già guardato. Un obiettivo rimanda "
            + "indietro la luce della torcia anche a telecamera spenta: mettiti a mezzo metro, un "
            + "oggetto alla volta, e spostati piano di lato. I più piccoli possono sfuggire.",
            "In the dark, with the torch",
            "Dim the lights and go back to the objects you have already looked at. A lens sends "
            + "the torch light back even when the camera is off: stand half a metre away, one "
            + "object at a time, and move slowly sideways. The smallest ones can be missed."),
        DOOR("Porta e spioncino",
            "Uno spioncino può servire anche a guardare dentro: coprilo con carta o nastro finché "
            + "resti qui. Poi guarda la cornice della porta e ciò che le sta di fronte.",
            "Door and peephole",
            "A peephole can also be used to look in: cover it with paper or tape while you stay "
            + "here. Then look at the door frame and at whatever is opposite the door."),
        CABLES("Cavi e apparecchi vicino al router",
            "Segui con lo sguardo i cavi che partono dal router e dalle prese. Cerca apparecchi "
            + "senza una funzione evidente e cavi che spariscono dietro i mobili. Non serve "
            + "staccare nulla: basta capire dove vanno.",
            "Cables and devices near the router",
            "Follow with your eyes the cables that leave the router and the sockets. Look for "
            + "devices with no obvious purpose and cables that disappear behind furniture. There "
            + "is no need to unplug anything: just work out where they go."),
        BELONGINGS("Le tue cose, borse e auto",
            "Un tracker è poco più grande di una moneta e può dire dove vai a chi l'ha messo. "
            + "Guarda in tasche, fodere e fondo delle borse; in auto sotto i sedili, nei "
            + "passaruota, nei paraurti e nel vano della ruota di scorta.",
            "Your things, bags and car",
            "A tracker is little bigger than a coin and can tell whoever planted it where you go. "
            + "Look in pockets, linings and the bottom of bags; in the car, under the seats, in "
            + "the wheel arches, in the bumpers and in the spare wheel well.");

        private final String title;
        private final String text;
        private final String titleEn;
        private final String textEn;

        Stop(String title, String text, String titleEn, String textEn) {
            this.title = title;
            this.text = text;
            this.titleEn = titleEn;
            this.textEn = textEn;
        }

        public String title(Lang lang) {
            return lang.pick(title, titleEn);
        }

        /** Che cosa guardare e perché. */
        public String text(Lang lang) {
            return lang.pick(text, textEn);
        }
    }

    /** Com'è andata a un punto. */
    public enum Answer {
        NONE("Non guardato", "Not looked at"),
        FINE("Niente di strano", "Nothing strange"),
        SOMETHING("C'è qualcosa", "There is something"),
        PARTIAL("Controllato solo in parte", "Checked only in part"),
        SKIPPED("Saltato", "Skipped");

        private final String label;
        private final String labelEn;

        Answer(String label, String labelEn) {
            this.label = label;
            this.labelEn = labelEn;
        }

        public String label(Lang lang) {
            return lang.pick(label, labelEn);
        }
    }

    /** Una foto: il nome del file dentro la cartella del controllo, e quando è stata scattata. */
    public static class Photo {
        public final String name;
        public final long time;

        Photo(String name, long time) {
            this.name = name;
            this.time = time;
        }
    }

    /** Una cosa da verificare trovata dal telefono. */
    public static class Suspect {
        /** Chiave della sua scheda nell'app. */
        public final String key;
        public final Symbol symbol;
        public final String name;
        /** Che cosa sembra, con la prudenza con cui lo dice l'esito. */
        public final String about;
        public final List<String> clues = new ArrayList<String>();
        /** Vero se poi la persona ha detto che è suo o che è normale: non va più segnalato. */
        private boolean accepted = false;

        Suspect(String key, Symbol symbol, String name, String about) {
            this.key = key;
            this.symbol = symbol;
            this.name = name;
            this.about = about;
        }
    }

    /** Esito di un controllo della rete o dei tracker, ridotto a ciò che può uscire dall'app. */
    public static class Findings {
        public long time = 0;
        /** Falso se qualcosa non si è lasciato guardare per intero. */
        private boolean complete = false;
        private String network = "";
        // Quanti ne ha visti; -1 se non li ha potuti cercare
        private int devices = -1;
        private int unknown = 0;
        private int networks = -1;
        private int bluetooth = -1;
        /** Cose da verificare che non stanno in elenco perché erano troppe. */
        private int more = 0;
        /** Ciò che il telefono non ha potuto controllare. */
        public final List<String> gaps = new ArrayList<String>();
        private final List<Suspect> suspects = new ArrayList<Suspect>();

        /** Le cose ancora da verificare. */
        public List<Suspect> active() {
            List<Suspect> active = new ArrayList<Suspect>();
            for (Suspect suspect : suspects) {
                if (!suspect.accepted) {
                    active.add(suspect);
                }
            }
            return active;
        }

        public String headline(Lang lang) {
            int count = active().size() + more;
            if (count == 1) {
                return lang.pick("C'è una cosa da verificare", "There is one thing to check");
            }
            if (count > 1) {
                return lang.pick("Ci sono " + count + " cose da verificare",
                    "There are " + count + " things to check");
            }
            if (!complete) {
                return lang.pick("Nessun sospetto trovato, ma il controllo è incompleto",
                    "Nothing suspicious found, but the check is incomplete");
            }
            return lang.pick("Nessun sospetto trovato", "Nothing suspicious found");
        }
    }

    /** Un punto del giro con ciò che la persona ha risposto, scritto e fotografato. */
    public static class Point {
        public final Stop stop;
        public Answer answer = Answer.NONE;
        /** Quando è arrivata la risposta. */
        private long time = 0;
        public String note = "";
        public final List<Photo> photos = new ArrayList<Photo>();
        /** Le etichette NFC che la persona ha letto e aggiunto a questo punto. */
        public final List<Reading> readings = new ArrayList<Reading>();
        /** Solo per la rete e per i tracker; null se il telefono non li ha cercati. */
        public Findings findings = null;

        Point(Stop stop) {
            this.stop = stop;
        }
    }

    /**
     * Un'etichetta NFC letta con «Leggi con l'NFC» (un tracker trovato, un adesivo): ciò che
     * conteneva, così come l'ha letto NfcTag, per il resoconto.
     */
    public static class Reading {
        public final long time;
        public final String id;
        public final List<NfcTag.Item> items = new ArrayList<NfcTag.Item>();

        Reading(long time, String id) {
            this.time = time;
            this.id = clip(id, MAX_ID);
        }

        public boolean isApple() {
            for (NfcTag.Item item : items) {
                if (item.isApple()) {
                    return true;
                }
            }
            return false;
        }

        void add(NfcTag.Kind kind, String value, List<String> parts) {
            if (items.size() >= NfcTag.MAX_RECORDS) {
                return;
            }
            List<String> kept = new ArrayList<String>();
            for (String part : parts) {
                if (kept.size() < NfcTag.MAX_PARTS) {
                    kept.add(clip(part, NfcTag.MAX_TEXT));
                }
            }
            items.add(new NfcTag.Item(kind, clip(value, NfcTag.MAX_TEXT), kept));
        }
    }

    /** Un punto con più etichette di così è un errore, non un controllo. */
    static final int MAX_READINGS = 10;
    private static final int MAX_ID = 60;

    private static String clip(String text, int max) {
        if (text.length() > max) {
            return text.substring(0, max);
        }
        return text;
    }

    /** Aggiunge un'etichetta letta a un punto. Falso se il punto ne ha già troppe. */
    public boolean addReading(Stop stop, long time, String id, NfcTag tag) {
        Point point = points.get(stop);
        if (point.readings.size() >= MAX_READINGS) {
            return false;
        }
        Reading reading = new Reading(time, id);
        for (NfcTag.Item item : tag.items) {
            reading.add(item.kind, item.value, item.parts);
        }
        point.readings.add(reading);
        return true;
    }

    /** Oltre questo numero un elenco di sospetti non lo legge più nessuno: il resto si conta. */
    private static final int MAX_SUSPECTS = 30;
    private static final int MAX_CLUES = 12;
    private static final int MAX_NAME = 60;
    private static final int MAX_CLUE = 200;
    private static final int MAX_PLACE_IN_NAME = 40;

    /** Quando è cominciato; è anche il nome della sua cartella. */
    public final long started;
    /** Quando è stato chiuso; 0 se è in corso. Da chiuso non cambia più. */
    public long finished = 0;
    public String place = "";
    /** Il punto in cui ci si trova; null in fondo al giro. */
    public Stop at = Stop.NETWORK;
    /** Il punto che ha aperto la fotocamera; null se è stata aperta da un'altra pagina. */
    public Stop photosFor = null;
    /** Il punto che aspetta l'esito di un controllo, e da quando; null se non ce n'è uno. */
    public Stop waiting = null;
    public long waitingSince = 0;
    /** Fuso orario del posto: il resoconto si può preparare anche dopo essere tornati a casa. */
    private ZoneId zone;
    private final Map<Stop, Point> points = new EnumMap<Stop, Point>(Stop.class);

    /** Il fuso del controllo: gli orari si scrivono in quello. */
    public ZoneId zone() {
        return zone;
    }

    public RoomCheck(long started, ZoneId zone) {
        this.started = started;
        this.zone = zone;
        for (Stop stop : Stop.values()) {
            points.put(stop, new Point(stop));
        }
    }

    // ---------------------------------------------------------------- risposte

    public Point point(Stop stop) {
        return points.get(stop);
    }

    public void setAnswer(Stop stop, Answer answer, long now) {
        points.get(stop).answer = answer;
        points.get(stop).time = now;
    }

    /** Il prossimo punto senza risposta, ricominciando dall'inizio; null se non ce ne sono. */
    public Stop next(Stop from) {
        Stop[] all = Stop.values();
        for (int step = 1; step <= all.length; step++) {
            Stop stop = all[(from.ordinal() + step) % all.length];
            if (points.get(stop).answer == Answer.NONE) {
                return stop;
            }
        }
        return null;
    }

    /** Vero se il nome può essere quello di una foto: mai un percorso, mai un file nascosto. */
    static boolean isPhoto(String name) {
        return name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}") && name.endsWith(".jpg");
    }

    /** Aggiunge una foto a un punto. Falso se c'è già o se il nome non è accettabile. */
    public boolean addPhoto(Stop stop, String name, long time) {
        if (!isPhoto(name)) {
            return false;
        }
        for (Photo photo : photos()) {
            if (photo.name.equals(name)) {
                return false;
            }
        }
        points.get(stop).photos.add(new Photo(name, time));
        return true;
    }

    /** Tutte le foto, nell'ordine in cui il resoconto le mostra e le numera. */
    public List<Photo> photos() {
        List<Photo> all = new ArrayList<Photo>();
        for (Point point : inOrder()) {
            all.addAll(point.photos);
        }
        return all;
    }

    /** Prima ciò che va chiarito, poi ciò che è stato guardato, in fondo il resto. */
    private List<Point> inOrder() {
        List<Point> ordered = with(Answer.SOMETHING);
        ordered.addAll(with(Answer.PARTIAL));
        ordered.addAll(with(Answer.FINE));
        ordered.addAll(with(Answer.SKIPPED));
        ordered.addAll(with(Answer.NONE));
        return ordered;
    }

    /** I punti con questa risposta. */
    public List<Point> with(Answer answer) {
        List<Point> found = new ArrayList<Point>();
        for (Point point : points.values()) {
            if (point.answer == answer) {
                found.add(point);
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- ciò che trova il telefono

    /**
     * Registra l'esito di un controllo: di tutta la rete, oppure dei soli tracker se il punto è
     * quello delle proprie cose. Al punto della rete risponde il telefono; agli altri risponde
     * sempre la persona, perché solo lei può guardare in una borsa.
     */
    public void take(Stop stop, Verdict verdict, Verdict.Input input, long time) {
        Findings found = new Findings();
        found.time = time;
        if (stop == Stop.NETWORK) {
            found.network = NetworkScanner.clean(input.networkName, MAX_NAME);
            if (input.scan != null) {
                found.devices = verdict.deviceCount;
                found.unknown = verdict.unknownCount;
                found.complete = !input.scan.cancelled && !input.scan.isIsolationLikely();
            }
            if (input.networks != null) {
                found.networks = verdict.networkCount;
            }
            found.gaps.addAll(verdict.gaps);
        }
        if (input.bluetooth != null) {
            found.bluetooth = verdict.bluetoothCount;
            found.complete = found.complete || stop == Stop.BELONGINGS;
        }
        for (Verdict.Finding finding : verdict.findings) {
            boolean wanted = stop == Stop.NETWORK
                || finding.source == Verdict.Source.BLUETOOTH;
            if (wanted && finding.isActive()) {
                addSuspect(found, finding);
            }
        }
        points.get(stop).findings = found;
        if (stop == Stop.NETWORK) {
            setAnswer(stop, judge(found), time);
        }
    }

    private static void addSuspect(Findings found, Verdict.Finding finding) {
        if (found.suspects.size() >= MAX_SUSPECTS) {
            found.more = found.more + 1;
            return;
        }
        String about = finding.title;
        if (finding.source == Verdict.Source.BLUETOOTH) {
            // Il titolo di un tracker parla a chi ha il telefono in mano («ti sta seguendo»)
            about = finding.type;
        }
        Suspect suspect = new Suspect(finding.key, finding.symbol,
            NetworkScanner.clean(finding.name, MAX_NAME), about);
        for (String clue : finding.details) {
            if (suspect.clues.size() < MAX_CLUES) {
                suspect.clues.add(NetworkScanner.clean(clue, MAX_CLUE));
            }
        }
        found.suspects.add(suspect);
    }

    private static Answer judge(Findings found) {
        if (!found.active().isEmpty() || found.more > 0) {
            return Answer.SOMETHING;
        }
        if (found.complete) {
            return Answer.FINE;
        }
        return Answer.PARTIAL;
    }

    /**
     * Ciò che la persona ha segnato come suo o come normale esce dai sospetti; se ci ripensa ci
     * torna. keys: le chiavi di tutto ciò che ha segnato.
     */
    public void setAccepted(Set<String> keys) {
        for (Point point : points.values()) {
            if (point.findings != null) {
                for (Suspect suspect : point.findings.suspects) {
                    suspect.accepted = keys.contains(suspect.key);
                }
            }
        }
        Point network = points.get(Stop.NETWORK);
        if (network.findings != null) {
            network.answer = judge(network.findings);
        }
    }

    /** Che cosa fare se la persona ha trovato qualcosa a questo punto. */
    public static List<Advice.Step> whatToDo(Stop stop, Lang lang) {
        if (stop != Stop.BELONGINGS) {
            // L'oggetto è già lì davanti: gli stessi passi di un obiettivo trovato con la torcia
            return Advice.forLens(lang);
        }
        List<Advice.Step> steps = new ArrayList<Advice.Step>();
        steps.add(new Advice.Step(Advice.Sign.PHOTO,
            lang.pick("Fotografalo prima di toccarlo", "Photograph it before touching it"),
            lang.pick("Con il punto in cui si trova: può servire come prova.",
                "Along with the spot where it is: it may serve as evidence.")));
        steps.add(new Advice.Step(Advice.Sign.CALL,
            lang.pick("Temi che qualcuno ti segua? Chiama il 112", "Afraid someone is "
                + "following you? Call the emergency number (112 in Europe)"),
            lang.pick("Prima di toglierlo o spegnerlo: chi l'ha messo può accorgersi che "
                + "l'hai trovato.", "Before removing it or switching it off: whoever planted "
                + "it may notice that you found it.")));
        steps.add(new Advice.Step(Advice.Sign.WALK,
            lang.pick("Non portarlo a casa con te", "Do not take it home with you"),
            lang.pick("Vai in un posto con altre persone.",
                "Go somewhere with other people around.")));
        return steps;
    }

    // ---------------------------------------------------------------- date e nomi

    private String format(long time, String pattern, Lang lang) {
        Locale locale = Locale.ITALIAN;
        if (lang.isEnglish()) {
            locale = Locale.ENGLISH;
        }
        return Instant.ofEpochMilli(time).atZone(zone)
            .format(DateTimeFormatter.ofPattern(pattern, locale));
    }

    /** Giorno e ora per intero: un resoconto si rilegge anche dopo anni. */
    private String moment(long time, Lang lang) {
        return format(time, "d MMMM yyyy, HH:mm", lang);
    }

    /** Quando è cominciato, per intero. */
    public String date(Lang lang) {
        return moment(started, lang);
    }

    /** Nell'elenco delle risposte basta l'ora, se il giorno è quello in cui è cominciato. */
    private String hour(long time, Lang lang) {
        if (format(time, "yyyyMMdd", lang).equals(format(started, "yyyyMMdd", lang))) {
            return Times.clock(time, zone);
        }
        return moment(time, lang);
    }

    /** Nome dei file che escono dall'app, senza estensione: si deve capire che cosa sono. */
    public String fileName() {
        // Senza accenti e simboli: qualche programma di posta o di archivio li rovina
        String plain = Normalizer.normalize(place, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replaceAll("[^A-Za-z0-9]+", "-");
        plain = plain.substring(0, Math.min(MAX_PLACE_IN_NAME, plain.length()))
            .replaceAll("^-|-$", "");
        if (!plain.isEmpty()) {
            plain = plain + "-";
        }
        return "Sentinella-" + plain + format(started, "yyyy-MM-dd", Lang.EN);
    }

    // ---------------------------------------------------------------- conti

    /** Quanti punti sono stati guardati e in quanti c'è qualcosa, in una frase. */
    public String summary(Lang lang) {
        int total = points.size();
        int something = with(Answer.SOMETHING).size();
        int partial = with(Answer.PARTIAL).size();
        int looked = something + partial + with(Answer.FINE).size();
        if (looked == 0) {
            return lang.pick("Nessun punto guardato", "No stops checked");
        }
        String text = lang.pick(looked + " punti su " + total + " guardati",
            looked + " stops out of " + total + " checked");
        if (looked == 1) {
            text = lang.pick("1 punto su " + total + " guardato",
                "1 stop out of " + total + " checked");
        }
        if (partial > 0) {
            text = text + lang.pick(" (" + partial + " solo in parte)",
                " (" + partial + " only in part)");
        }
        if (something == 0 && isPhoneWorried()) {
            return text + lang.pick(", ma il telefono ha trovato qualcosa da verificare",
                ", but the phone found something to check");
        }
        if (something == 0) {
            return text + lang.pick(", nessun sospetto trovato", ", nothing suspicious found");
        }
        String verb = " need";
        if (something == 1) {
            verb = " needs";
        }
        return text + lang.pick(", in " + something + " c'è qualcosa da chiarire",
            ", " + something + verb + " clearing up");
    }

    /** Vero se a un punto il telefono ha trovato qualcosa, qualunque risposta abbia avuto. */
    private boolean isPhoneWorried() {
        for (Point point : points.values()) {
            if (point.findings != null && judge(point.findings) == Answer.SOMETHING) {
                return true;
            }
        }
        return false;
    }

    /** La frase che chiude ogni resoconto. */
    public static String closing(Lang lang) {
        return lang.pick("Questo resoconto dice che cosa è stato guardato e che cosa si è visto. "
            + "Non dimostra che non ci siano telecamere o microfoni.",
            "This report says what was looked at and what was seen. It does not prove that there "
            + "are no cameras or microphones.");
    }

    // ---------------------------------------------------------------- resoconto

    /** Titolo del documento, con il posto e il giorno: sta in fondo a ogni pagina. */
    public String reportTitle(Lang lang) {
        String title = lang.pick("Sentinella, controllo di una stanza",
            "Sentinella, room check");
        if (!place.isEmpty()) {
            title = title + " · " + place;
        }
        return title + " · " + format(started, "d MMMM yyyy", lang);
    }

    /** Il resoconto, un blocco dopo l'altro: lo può leggere chi ospita, o la polizia. */
    public List<Pdf.Block> report(Lang lang) {
        List<Pdf.Block> blocks = new ArrayList<Pdf.Block>();
        addFirstPage(blocks, lang);
        List<Photo> numbered = photos();
        if (!with(Answer.SOMETHING).isEmpty()) {
            add(blocks, Pdf.Kind.HEADING, lang.pick("Da chiarire", "To clear up"));
            add(blocks, Pdf.Kind.TEXT, lang.pick("Qui la persona ha visto qualcosa che per ora "
                + "non si spiega, oppure il telefono ha trovato un apparecchio da verificare. Da "
                + "solo non basta a dire che è una telecamera o un microfono.",
                "Here the person saw something that has no explanation yet, or the phone found a "
                + "device to verify. On its own this is not enough to say that it is a camera or "
                + "a microphone."));
            for (Point point : with(Answer.SOMETHING)) {
                add(blocks, Pdf.Kind.ENTRY, point.stop.title(lang) + ", "
                    + hour(point.time, lang));
                addDetails(blocks, point, numbered, lang);
            }
        }
        List<Point> others = with(Answer.PARTIAL);
        others.addAll(with(Answer.FINE));
        addPoints(blocks, lang.pick("Gli altri punti guardati", "The other stops checked"), others,
            numbered, lang);
        List<Point> missing = with(Answer.SKIPPED);
        missing.addAll(with(Answer.NONE));
        addPoints(blocks, lang.pick("Non controllati", "Not checked"), missing, numbered, lang);
        addSignals(blocks, lang);
        if (!numbered.isEmpty()) {
            add(blocks, Pdf.Kind.HEADING, lang.pick("Le foto", "The photos"));
            add(blocks, Pdf.Kind.TEXT, lang.pick("Quelle stampate qui sono copie ridotte. Il "
                + "codice SHA-256 sotto ognuna è l'impronta del file originale: un file con lo "
                + "stesso codice è la stessa foto, senza modifiche.",
                "Those printed here are reduced copies. The SHA-256 code below each one is the "
                + "fingerprint of the original file: a file with the same code is the same photo, "
                + "unaltered."));
        }
        add(blocks, Pdf.Kind.NOTICE, closing(lang));
        return blocks;
    }

    private static void add(List<Pdf.Block> blocks, Pdf.Kind kind, String text) {
        blocks.add(new Pdf.Block(kind, text, ""));
    }

    private static void addFact(List<Pdf.Block> blocks, String name, String value) {
        blocks.add(new Pdf.Block(Pdf.Kind.FACT, name, value));
    }

    /** Che cosa, dove, quando, con quale esito e con quali limiti. */
    private void addFirstPage(List<Pdf.Block> blocks, Lang lang) {
        add(blocks, Pdf.Kind.TITLE, lang.pick("Resoconto del controllo di una stanza",
            "Report of a room check"));
        add(blocks, Pdf.Kind.TEXT, lang.pick("Una persona ha cercato telecamere, microfoni e "
            + "tracker nascosti nel posto in cui si trovava, un punto alla volta, con l'aiuto "
            + "dell'app Sentinella. A guardare e a decidere è stata la persona; dove si parla di "
            + "rete e di segnali radio, a controllare è stata l'app.",
            "A person looked for hidden cameras, microphones and trackers in the place where they "
            + "were, one stop at a time, with the help of the Sentinella app. The person looked "
            + "and decided; where the network and radio signals are mentioned, the app did the "
            + "checking."));
        String where = place;
        if (where.isEmpty()) {
            where = lang.pick("Non indicato", "Not stated");
        }
        addFact(blocks, lang.pick("Dove", "Where"), where);
        addFact(blocks, lang.pick("Cominciato", "Started"), moment(started, lang));
        addFact(blocks, lang.pick("Finito", "Finished"), moment(finished, lang));
        addFact(blocks, lang.pick("Fuso orario", "Time zone"),
            "UTC" + format(started, "xxx", lang) + " (" + zone.getId() + ")");
        int something = with(Answer.SOMETHING).size();
        Pdf.Kind frame = Pdf.Kind.NOTICE;
        if (something > 0 || isPhoneWorried()) {
            frame = Pdf.Kind.WARNING;
        }
        add(blocks, frame, summary(lang));
        addFact(blocks, lang.pick("Punti con niente di strano", "Stops with nothing strange"),
            String.valueOf(with(Answer.FINE).size()));
        addFact(blocks, lang.pick("Punti da chiarire", "Stops to clear up"),
            String.valueOf(something));
        addFact(blocks, lang.pick("Controllati solo in parte", "Checked only in part"),
            String.valueOf(with(Answer.PARTIAL).size()));
        addFact(blocks, lang.pick("Non controllati", "Not checked"),
            String.valueOf(with(Answer.SKIPPED).size() + with(Answer.NONE).size()));
        addFact(blocks, lang.pick("Foto", "Photos"), String.valueOf(photos().size()));
        add(blocks, Pdf.Kind.HEADING, lang.pick("Limiti", "Limits"));
        add(blocks, Pdf.Kind.TEXT, lang.pick("Il controllo è stato fatto a vista, con un "
            + "telefono: non è una perizia. Una telecamera spenta, molto piccola, ben nascosta o "
            + "collegata a un'altra rete può sfuggire; un microfono che non trasmette non si può "
            + "rilevare. Gli orari sono quelli dell'orologio del telefono.",
            "The check was done by eye, with a phone: it is not an expert assessment. A camera "
            + "that is off, very small, well hidden or on another network can be missed; a "
            + "microphone that does not transmit cannot be detected. Times are those of the "
            + "phone's clock."));
    }

    /** Una riga per punto, seguita da nota e foto se ce ne sono. */
    private void addPoints(List<Pdf.Block> blocks, String heading, List<Point> list,
                           List<Photo> numbered, Lang lang) {
        if (list.isEmpty()) {
            return;
        }
        add(blocks, Pdf.Kind.HEADING, heading);
        for (Point point : list) {
            String value = point.answer.label(lang);
            if (point.answer != Answer.NONE) {
                value = value + ", " + hour(point.time, lang);
            }
            addFact(blocks, point.stop.title(lang), value);
            addDetails(blocks, point, numbered, lang);
        }
    }

    private void addDetails(List<Pdf.Block> blocks, Point point, List<Photo> numbered,
                            Lang lang) {
        if (!point.note.trim().isEmpty()) {
            add(blocks, Pdf.Kind.TEXT, lang.pick("Nota della persona: ", "The person's note: ")
                + lang.pick("«", "\u201C") + point.note.trim() + lang.pick("»", "\u201D"));
        }
        if (point.findings != null) {
            for (Suspect suspect : point.findings.active()) {
                add(blocks, Pdf.Kind.NAME, suspect.name + " · " + suspect.about);
                for (String clue : suspect.clues) {
                    add(blocks, Pdf.Kind.BULLET, clue);
                }
            }
            if (point.findings.more > 0) {
                add(blocks, Pdf.Kind.TEXT, lang.pick("Altre cose da verificare, non elencate: ",
                    "Other things to check, not listed: ") + point.findings.more);
            }
        }
        for (Reading reading : point.readings) {
            addReading(blocks, reading, lang);
        }
        for (Photo photo : point.photos) {
            blocks.add(new Pdf.Block(Pdf.Kind.PHOTO, lang.pick("Foto ", "Photo ")
                + (numbered.indexOf(photo) + 1) + " · " + point.stop.title(lang) + " · "
                + format(photo.time, "d MMMM yyyy, HH:mm:ss", lang), photo.name));
        }
        boolean bare = point.note.trim().isEmpty() && point.photos.isEmpty()
            && point.findings == null && point.readings.isEmpty();
        if (point.answer == Answer.SOMETHING && bare) {
            add(blocks, Pdf.Kind.TEXT, lang.pick("Nessuna nota e nessuna foto.",
                "No note and no photo."));
        }
    }

    /** Un'etichetta NFC: ciò che c'era scritto, mai aperto, e se forse è un AirTag. */
    private void addReading(List<Pdf.Block> blocks, Reading reading, Lang lang) {
        String title = lang.pick("Etichetta NFC letta alle ", "NFC tag read at ")
            + hour(reading.time, lang);
        if (!reading.id.isEmpty()) {
            title = title + lang.pick(" · identificativo ", " · identifier ") + reading.id;
        }
        add(blocks, Pdf.Kind.NAME, title);
        if (reading.isApple()) {
            add(blocks, Pdf.Kind.TEXT, lang.pick("Indirizzo di Apple: forse un AirTag o un "
                + "accessorio di «Dov'è». Secondo Apple la pagina di questo indirizzo mostra il "
                + "numero di serie e le ultime quattro cifre del telefono di chi l'ha registrato.",
                "Apple address: maybe an AirTag or a Find My accessory. According to Apple the "
                + "page at this address shows the serial number and the last four digits of the "
                + "phone number of whoever registered it."));
        }
        if (reading.items.isEmpty()) {
            add(blocks, Pdf.Kind.BULLET, lang.pick("Nessun contenuto leggibile",
                "No readable content"));
        }
        for (NfcTag.Item item : reading.items) {
            add(blocks, Pdf.Kind.BULLET, NfcTag.kindName(item.kind, lang) + ": " + item.value);
            for (String part : item.parts) {
                add(blocks, Pdf.Kind.BULLET, "   " + part);
            }
        }
        add(blocks, Pdf.Kind.TEXT, lang.pick("Letta senza aprire nulla e senza scrivere "
            + "sull'etichetta.", "Read without opening anything and without writing on the tag."));
    }

    /** I conti della rete, e ciò che il telefono non ha potuto vedere. */
    private void addSignals(List<Pdf.Block> blocks, Lang lang) {
        add(blocks, Pdf.Kind.HEADING, lang.pick("Rete e segnali radio",
            "Network and radio signals"));
        Findings network = points.get(Stop.NETWORK).findings;
        Findings trackers = points.get(Stop.BELONGINGS).findings;
        if (network == null) {
            add(blocks, Pdf.Kind.TEXT, lang.pick("La rete Wi-Fi non è stata controllata.",
                "The Wi-Fi network was not checked."));
        } else {
            addFact(blocks, lang.pick("Esito", "Outcome"), network.headline(lang));
            addFact(blocks, lang.pick("Quando", "When"), moment(network.time, lang));
            String name = network.network;
            if (name.isEmpty()) {
                name = lang.pick("Nessuna: telefono non collegato",
                    "None: phone not connected");
            }
            addFact(blocks, lang.pick("Rete Wi-Fi", "Wi-Fi network"), name);
            String devices = counted(network.devices, lang);
            if (network.devices >= 0) {
                devices = devices + lang.pick(", di cui non identificati: ",
                    ", of which unidentified: ") + network.unknown;
            }
            addFact(blocks, lang.pick("Dispositivi in rete", "Devices on the network"), devices);
            addFact(blocks, lang.pick("Reti Wi-Fi nei paraggi", "Wi-Fi networks nearby"),
                counted(network.networks, lang));
            addFact(blocks, lang.pick("Bluetooth nei paraggi", "Bluetooth nearby"),
                counted(network.bluetooth, lang));
        }
        if (trackers != null) {
            addFact(blocks, lang.pick("Ricerca dei tracker", "Search for trackers"),
                trackerLine(trackers, lang));
        }
        if (network != null || trackers != null) {
            add(blocks, Pdf.Kind.TEXT, lang.pick("I dispositivi senza nulla di sospetto possono "
                + "essere di altre persone: qui c'è solo il loro numero.",
                "Devices with nothing suspicious may belong to other people: only their number is "
                + "given here."));
        }
        if (network != null && !network.gaps.isEmpty()) {
            add(blocks, Pdf.Kind.ENTRY, lang.pick("Che cosa l'app non ha potuto controllare",
                "What the app could not check"));
            for (String gap : network.gaps) {
                add(blocks, Pdf.Kind.BULLET, gap);
            }
        }
    }

    private static String counted(int number, Lang lang) {
        if (number < 0) {
            return lang.pick("Non controllati", "Not checked");
        }
        return String.valueOf(number);
    }

    /** Com'è andata la ricerca dei soli tracker, in una riga. */
    public String trackerLine(Findings found, Lang lang) {
        if (found.bluetooth < 0) {
            return hour(found.time, lang) + lang.pick(", non riuscita: Bluetooth non disponibile",
                ", failed: Bluetooth not available");
        }
        return hour(found.time, lang) + ", " + found.bluetooth
            + lang.pick(" dispositivi Bluetooth sentiti. ", " Bluetooth devices heard. ")
            + found.headline(lang);
    }

    // ---------------------------------------------------------------- salvataggio

    /** Trasforma il controllo in testo, una riga per ogni cosa, con le stesse regole di Census. */
    public String serialize() {
        StringBuilder out = new StringBuilder();
        write(out, "C", text(finished), name(at), name(photosFor), name(waiting),
            text(waitingSince), zone.getId());
        write(out, "L", place);
        for (Point point : points.values()) {
            write(out, "S", point.stop.name(), point.answer.name(), text(point.time), point.note);
            for (Photo photo : point.photos) {
                write(out, "P", photo.name, text(photo.time));
            }
            // Righe N e I: le versioni che non le conoscono le saltano, il resto si legge uguale
            for (Reading reading : point.readings) {
                write(out, "N", text(reading.time), reading.id);
                for (NfcTag.Item item : reading.items) {
                    List<String> fields = new ArrayList<String>();
                    fields.add("I");
                    fields.add(item.kind.name());
                    fields.add(item.value);
                    fields.addAll(item.parts);
                    write(out, fields.toArray(new String[0]));
                }
            }
            if (point.findings != null) {
                writeFindings(out, point.findings);
            }
        }
        return out.toString();
    }

    private static void writeFindings(StringBuilder out, Findings found) {
        write(out, "F", text(found.time), String.valueOf(found.complete), found.network,
            text(found.devices), text(found.unknown), text(found.networks),
            text(found.bluetooth), text(found.more));
        for (String gap : found.gaps) {
            write(out, "G", gap);
        }
        for (Suspect suspect : found.suspects) {
            write(out, "X", suspect.key, suspect.symbol.name(), suspect.name, suspect.about,
                String.valueOf(suspect.accepted));
            for (String clue : suspect.clues) {
                write(out, "D", clue);
            }
        }
    }

    private static String text(long value) {
        return String.valueOf(value);
    }

    private static String name(Stop stop) {
        if (stop == null) {
            return "";
        }
        return stop.name();
    }

    /** Il punto con questo nome, oppure null. */
    private static Stop stop(String name) {
        for (Stop stop : Stop.values()) {
            if (stop.name().equals(name)) {
                return stop;
            }
        }
        return null;
    }

    /** Scrive una riga; note e nomi possono contenere qualunque carattere. */
    private static void write(StringBuilder out, String... fields) {
        for (int index = 0; index < fields.length; index++) {
            if (index > 0) {
                out.append('|');
            }
            out.append(fields[index].replace("\\", "\\\\").replace("|", "\\p")
                .replace("\n", "\\n").replace("\r", " "));
        }
        out.append('\n');
    }

    private static String[] split(String line) {
        String[] fields = line.split("\\|", -1);
        for (int index = 0; index < fields.length; index++) {
            StringBuilder out = new StringBuilder();
            String field = fields[index];
            int at = 0;
            while (at < field.length()) {
                char letter = field.charAt(at);
                if (letter == '\\' && at + 1 < field.length()) {
                    at = at + 1;
                    letter = field.charAt(at);
                    if (letter == 'p') {
                        letter = '|';
                    } else if (letter == 'n') {
                        letter = '\n';
                    }
                }
                out.append(letter);
                at = at + 1;
            }
            fields[index] = out.toString();
        }
        return fields;
    }

    /** Ricostruisce un controllo dal testo salvato. Le righe rovinate vengono saltate. */
    public static RoomCheck parse(long started, String text) {
        RoomCheck check = new RoomCheck(started, ZoneId.systemDefault());
        Point point = null;
        Findings found = null;
        Suspect suspect = null;
        Reading reading = null;
        for (String line : text.split("\n")) {
            try {
                String[] fields = split(line);
                String type = fields[0];
                if (type.equals("C")) {
                    check.finished = Long.parseLong(fields[1]);
                    check.at = stop(fields[2]);
                    check.photosFor = stop(fields[3]);
                    check.waiting = stop(fields[4]);
                    check.waitingSince = Long.parseLong(fields[5]);
                    check.zone = ZoneId.of(fields[6]);
                } else if (type.equals("L")) {
                    check.place = fields[1];
                } else if (type.equals("S")) {
                    found = null;
                    suspect = null;
                    reading = null;
                    point = check.points.get(stop(fields[1]));
                    point.answer = Answer.valueOf(fields[2]);
                    point.time = Long.parseLong(fields[3]);
                    point.note = fields[4];
                } else if (type.equals("N") && point != null) {
                    reading = null;
                    if (point.readings.size() < MAX_READINGS) {
                        reading = new Reading(Long.parseLong(fields[1]), fields[2]);
                        point.readings.add(reading);
                    }
                } else if (type.equals("I") && reading != null) {
                    List<String> parts = new ArrayList<String>();
                    for (int index = 3; index < fields.length; index++) {
                        parts.add(fields[index]);
                    }
                    reading.add(NfcTag.Kind.valueOf(fields[1]), fields[2], parts);
                } else if (type.equals("P") && point != null) {
                    check.addPhoto(point.stop, fields[1], Long.parseLong(fields[2]));
                } else if (type.equals("F") && point != null) {
                    suspect = null;
                    found = null;
                    found = readFindings(fields);
                    point.findings = found;
                } else if (type.equals("G") && found != null) {
                    found.gaps.add(fields[1]);
                } else if (type.equals("X") && found != null) {
                    suspect = null;
                    suspect = new Suspect(fields[1], Symbol.parse(fields[2]), fields[3],
                        fields[4]);
                    suspect.accepted = Boolean.parseBoolean(fields[5]);
                    found.suspects.add(suspect);
                } else if (type.equals("D") && suspect != null) {
                    suspect.clues.add(fields[1]);
                }
            } catch (RuntimeException ignored) {
                // Riga non valida: la salto e tengo il resto
            }
        }
        return check;
    }

    private static Findings readFindings(String[] fields) {
        Findings found = new Findings();
        found.time = Long.parseLong(fields[1]);
        found.complete = Boolean.parseBoolean(fields[2]);
        found.network = fields[3];
        found.devices = Integer.parseInt(fields[4]);
        found.unknown = Integer.parseInt(fields[5]);
        found.networks = Integer.parseInt(fields[6]);
        found.bluetooth = Integer.parseInt(fields[7]);
        found.more = Integer.parseInt(fields[8]);
        return found;
    }
}
