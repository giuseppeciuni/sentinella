package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lo storico dei dispositivi Bluetooth sentiti, tracker compresi: chi c'era e quando, per sette
 * giorni. Una visita va dalla prima all'ultima volta che ho sentito lo stesso indirizzo; finisce
 * quando lo cerco e per un po' non lo sento, o dopo mezz'ora senza notizie. Nessuno avvisa
 * quando un apparecchio se ne va: dico solo da quando a quando l'ho sentito.
 * Telefoni e molti tracker cambiano indirizzo ogni quarto d'ora circa, quindi lo stesso
 * apparecchio può avere più visite. Nomi e produttori arrivano dagli annunci, che chiunque può
 * scrivere: si puliscono entrando e si rileggono dal file con limiti.
 * Ogni visita ricorda la rete Wi-Fi a cui era collegato il telefono: dice dove ero io, non dove
 * era l'apparecchio, ma basta a dividere lo storico per posto e a vedere chi mi segue.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Timeline {

    /** Tanto silenzio mentre ascolto chiude la visita: se torna, ne comincia un'altra. */
    public static final long QUIET_MS = 3L * 60L * 1000L;
    /**
     * Fra due volte che l'ho sentito senza ascoltare in mezzo, come fra due giri del controllo
     * continuo (10 secondi ogni 5-15 minuti), la visita continua solo se sono vicine così:
     * altrimenti il tracker nel borsello diventerebbe una riga a ogni giro.
     */
    public static final long UNWATCHED_MS = 30L * 60L * 1000L;
    /** Quanto si tiene; poi si cancella da solo. */
    public static final long KEEP_MS = 7L * 24L * 60L * 60L * 1000L;
    /** Dove passa tanta gente le visite sono tante: oltre, se ne vanno le più vecchie. */
    public static final int MAX_VISITS = 3000;
    private static final int MAX_TEXT = 40;
    private static final int MAX_REASON = 120;
    private static final int MAX_FILE = 2 * 1024 * 1024;
    /**
     * Le righe scritte prima della divisione per rete ne hanno 11: si scartano, scelta del
     * proprietario. Una versione vecchia dell'app legge le nuove e ignora i tre campi in fondo.
     */
    private static final int FIELDS = 14;
    private static final String HEADER = "sentinella-storico 1";
    private static final Pattern ADDRESS = Pattern.compile("[0-9A-F:]{1,17}");

    /**
     * La rete a cui era collegato il telefono. Due reti si distinguono come nel censimento
     * (Census.find): stesso nome, stesso router e, se di entrambe lo conosco, stesso MAC del
     * router. Nome e router vuoti: nessun Wi-Fi.
     */
    public static class Place {
        public static final Place NONE = new Place("", "", "");
        public final String name;
        public final String gateway;
        public final String router;

        public Place(String name, String gateway, String router) {
            this.name = clean(name, MAX_TEXT);
            this.gateway = clean(gateway, MAX_TEXT);
            this.router = clean(router, 17).toUpperCase(Locale.ROOT);
        }

        public boolean isWifi() {
            return !name.isEmpty() || !gateway.isEmpty();
        }

        public boolean same(Place other) {
            boolean sameRouter = router.equals(other.router) || router.isEmpty()
                || other.router.isEmpty();
            return name.equals(other.name) && gateway.equals(other.gateway) && sameRouter;
        }
    }

    /** Un apparecchio sentito, da quando a quando, in millisecondi dell'ora vera. */
    public static class Visit {
        public String address = "";
        public String name = "";
        public String maker = "";
        /** Tipo di tracker, in italiano come lo salva RadioRules; vuoto se non è un tracker. */
        public String tracker = "";
        /** Se un tracker si è detto lontano dal proprietario anche una volta sola, resta così. */
        public RadioRules.OwnerState state = RadioRules.OwnerState.UNKNOWN;
        /** Perché il nome o il produttore fanno pensare a una telecamera; vuoto se non c'è. */
        public String reason = "";
        public Symbol symbol = Symbol.BLUETOOTH;
        public Waves.Tone tone = Waves.Tone.NORMAL;
        public long first = 0;
        public long last = 0;
        public int strongest = -127;
        public Place place = Place.NONE;
        /** Vero se l'ho cercato senza sentirlo: non si allunga più. Non va sul file. */
        boolean closed = false;

        public String key() {
            return "ble:" + address;
        }

        public boolean isTracker() {
            return symbol == Symbol.TRACKER;
        }

        /** Il nome come nelle altre pagine: annunciato, tipo di tracker o produttore. */
        public String title(Lang lang) {
            return device().title(lang);
        }

        /** L'apparecchio com'era quando l'ho sentito, quanto basta per chiamarlo per nome. */
        public RadioRules.BleDevice device() {
            RadioRules.BleDevice device = new RadioRules.BleDevice();
            device.address = address;
            device.name = name;
            device.maker = maker;
            device.rssi = strongest;
            if (!tracker.isEmpty()) {
                device.tracker = new RadioRules.Tracker(tracker, state);
            }
            if (!reason.isEmpty()) {
                device.nameReason = reason;
            }
            return device;
        }

        Visit copy() {
            Visit copy = new Visit();
            copy.address = address;
            copy.name = name;
            copy.maker = maker;
            copy.tracker = tracker;
            copy.state = state;
            copy.reason = reason;
            copy.symbol = symbol;
            copy.tone = tone;
            copy.first = first;
            copy.last = last;
            copy.strongest = strongest;
            copy.place = place;
            return copy;
        }
    }

    private final List<Visit> visits = new ArrayList<Visit>();
    /** L'ultima visita di ogni indirizzo: è quella che si allunga. */
    private final Map<String, Visit> latest = new HashMap<String, Visit>();

    /**
     * Segna gli apparecchi di un elenco, anche vuoto: vuol dire che ho ascoltato e non ho
     * sentito nessuno. place è la rete del telefono in quel momento. wallNow è l'ora vera e
     * bootNow lo stesso istante in millisecondi dall'accensione, l'orologio di seenAt: così
     * ognuno ha l'ora del suo ultimo annuncio, non quella in cui è arrivato l'elenco.
     */
    public synchronized void heard(List<RadioRules.BleDevice> devices, Place place, long wallNow,
                                   long bootNow) {
        record(devices, place, wallNow, bootNow, true);
    }

    /**
     * Come heard, ma per chi non ha ascoltato tutto, come la ricerca del Bluetooth classico:
     * chi manca dall'elenco non è stato cercato, e la sua visita resta aperta.
     */
    public synchronized void noted(List<RadioRules.BleDevice> devices, Place place, long wallNow,
                                   long bootNow) {
        record(devices, place, wallNow, bootNow, false);
    }

    private void record(List<RadioRules.BleDevice> devices, Place place, long wallNow,
                        long bootNow, boolean complete) {
        Set<String> here = new HashSet<String>();
        for (RadioRules.BleDevice device : devices) {
            String address = clean(device.address, 17).toUpperCase(Locale.ROOT);
            if (!ADDRESS.matcher(address).matches()) {
                continue;
            }
            long seen = wallNow;
            if (device.seenAt > 0 && device.seenAt <= bootNow) {
                seen = wallNow - (bootNow - device.seenAt);
            }
            here.add(address);
            Visit visit = latest.get(address);
            if (visit != null && seen < visit.first - QUIET_MS) {
                // Un elenco vecchio arrivato tardi: la visita di allora non si riapre
                continue;
            }
            // Cambiata rete, cambiato posto: il tracker nel borsello ha una riga per ognuno
            if (visit == null || visit.closed || seen > visit.last + UNWATCHED_MS
                    || !visit.place.same(place)) {
                visit = new Visit();
                visit.address = address;
                visit.place = place;
                visit.first = seen;
                visit.last = seen;
                visits.add(visit);
                latest.put(address, visit);
            }
            visit.first = Math.min(visit.first, seen);
            visit.last = Math.max(visit.last, seen);
            update(visit, device);
        }
        // Chi manca da questo elenco e tace da un po' l'ho cercato senza sentirlo
        for (Visit visit : latest.values()) {
            if (complete && !here.contains(visit.address) && wallNow - visit.last > QUIET_MS) {
                visit.closed = true;
            }
        }
        prune(wallNow);
    }

    /** Ciò che si sa si aggiunge: un nome arriva spesso dopo, un sospetto non si dimentica. */
    private static void update(Visit visit, RadioRules.BleDevice device) {
        String name = clean(device.name, MAX_TEXT);
        if (!name.isEmpty()) {
            visit.name = name;
        }
        String maker = clean(device.maker, MAX_TEXT);
        if (!maker.isEmpty()) {
            visit.maker = maker;
        }
        if (device.tracker != null) {
            visit.tracker = clean(device.tracker.type, MAX_TEXT);
            // L'ordine dell'enum va dal più grave: lontano, vicino al proprietario, non detto
            if (device.tracker.state.ordinal() < visit.state.ordinal()) {
                visit.state = device.tracker.state;
            }
        }
        if (device.nameReason != null) {
            visit.reason = clean(device.nameReason, MAX_REASON);
        }
        Symbol symbol = RadioRules.symbolOf(device);
        if (symbol != Symbol.BLUETOOTH) {
            visit.symbol = symbol;
        }
        // Come Waves.of: un nome da telecamera o un tracker lontano dal suo proprietario
        if (!visit.reason.isEmpty() || visit.state == RadioRules.OwnerState.SEPARATED) {
            visit.tone = Waves.Tone.WARN;
        }
        visit.strongest = Math.max(visit.strongest, Math.max(-127, Math.min(20, device.rssi)));
    }

    /** Toglie ciò che ha più di sette giorni e, oltre il massimo, le visite più vecchie. */
    private void prune(long now) {
        boolean removed = false;
        Iterator<Visit> all = visits.iterator();
        while (all.hasNext()) {
            if (all.next().last < now - KEEP_MS) {
                all.remove();
                removed = true;
            }
        }
        if (visits.size() > MAX_VISITS) {
            sortByLast(visits, false);
            visits.subList(0, visits.size() - MAX_VISITS).clear();
            removed = true;
        }
        if (removed) {
            relink();
        }
    }

    private void relink() {
        latest.clear();
        for (Visit visit : visits) {
            Visit known = latest.get(visit.address);
            if (known == null || visit.last > known.last) {
                latest.put(visit.address, visit);
            }
        }
    }

    private static void sortByLast(List<Visit> list, final boolean newestFirst) {
        Collections.sort(list, new Comparator<Visit>() {
            @Override
            public int compare(Visit one, Visit other) {
                if (newestFirst) {
                    return Long.compare(other.last, one.last);
                }
                return Long.compare(one.last, other.last);
            }
        });
    }

    /** Le visite finite dopo from, dalla più recente: copie, che non cambiano mentre le leggi. */
    public synchronized List<Visit> since(long from) {
        List<Visit> found = new ArrayList<Visit>();
        for (Visit visit : visits) {
            if (visit.last >= from) {
                found.add(visit.copy());
            }
        }
        sortByLast(found, true);
        return found;
    }

    /** Toglie le visite fatte in una rete, o senza Wi-Fi con Place.NONE. */
    public synchronized void remove(Place place) {
        Iterator<Visit> all = visits.iterator();
        while (all.hasNext()) {
            if (all.next().place.same(place)) {
                all.remove();
            }
        }
        relink();
    }

    public synchronized int size() {
        return visits.size();
    }

    public synchronized void clear() {
        visits.clear();
        latest.clear();
    }

    // ---------------------------------------------------------------- per rete

    /** Le visite di una rete, con i conti da mostrare sulla sua scheda. */
    public static class Group {
        public Place place;
        public final List<Visit> visits = new ArrayList<Visit>();
        public long first = Long.MAX_VALUE;
        public long last = 0;
        public int trackers = 0;
        /** Qualcosa da guardare: un nome da telecamera o un tracker lontano dal proprietario. */
        public boolean warn = false;
    }

    /**
     * Le visite divise per rete, dalla rete sentita per ultima. Quelle senza Wi-Fi fanno un
     * gruppo come gli altri. mine: chiavi segnate dalla persona, che non danno allarme.
     */
    public static List<Group> byPlace(List<Visit> visits, Set<String> mine) {
        List<Group> groups = new ArrayList<Group>();
        for (Visit visit : visits) {
            Group group = groupOf(groups, visit.place);
            if (group == null) {
                group = new Group();
                group.place = visit.place;
                groups.add(group);
            }
            // Il MAC del router a volte arriva dopo: il gruppo prende il più preciso
            if (group.place.router.isEmpty() && !visit.place.router.isEmpty()) {
                group.place = visit.place;
            }
            group.visits.add(visit);
            group.first = Math.min(group.first, visit.first);
            group.last = Math.max(group.last, visit.last);
            if (visit.isTracker()) {
                group.trackers = group.trackers + 1;
            }
            if (visit.tone == Waves.Tone.WARN && !mine.contains(visit.key())) {
                group.warn = true;
            }
        }
        Collections.sort(groups, new Comparator<Group>() {
            @Override
            public int compare(Group one, Group other) {
                return Long.compare(other.last, one.last);
            }
        });
        return groups;
    }

    private static Group groupOf(List<Group> groups, Place place) {
        for (Group group : groups) {
            if (group.place.same(place)) {
                return group;
            }
        }
        return null;
    }

    /** Un tracker sentito in più reti: l'ultima visita e le reti, dall'ultima. */
    public static class Follower {
        public Visit latest;
        public final List<Place> places = new ArrayList<Place>();
    }

    /**
     * I tracker sentiti in almeno due reti Wi-Fi diverse: chi resta in un posto è di solito di
     * qualcun altro, chi va da un posto all'altro con me forse mi segue. Non conto «senza
     * Wi-Fi»: può essere ovunque, anche a casa con il Wi-Fi spento. Né i tracker segnati dalla
     * persona. Se un tracker cambia indirizzo fra un posto e l'altro qui non si vede.
     */
    public static List<Follower> followers(List<Visit> visits, Set<String> mine) {
        List<Visit> newest = new ArrayList<Visit>(visits);
        sortByLast(newest, true);
        Map<String, Follower> found = new HashMap<String, Follower>();
        List<Follower> order = new ArrayList<Follower>();
        for (Visit visit : newest) {
            if (!visit.isTracker() || !visit.place.isWifi() || mine.contains(visit.key())) {
                continue;
            }
            Follower follower = found.get(visit.address);
            if (follower == null) {
                follower = new Follower();
                follower.latest = visit;
                found.put(visit.address, follower);
                order.add(follower);
            }
            boolean known = false;
            for (Place place : follower.places) {
                if (place.same(visit.place)) {
                    known = true;
                }
            }
            if (!known) {
                follower.places.add(visit.place);
            }
        }
        List<Follower> followers = new ArrayList<Follower>();
        for (Follower follower : order) {
            if (follower.places.size() >= 2) {
                followers.add(follower);
            }
        }
        return followers;
    }

    // ---------------------------------------------------------------- file

    /** Una riga per visita, campi separati da tabulazioni; i testi non ne contengono. */
    public synchronized String serialize() {
        StringBuilder text = new StringBuilder(HEADER).append('\n');
        for (Visit visit : visits) {
            text.append(visit.first).append('\t').append(visit.last).append('\t')
                .append(visit.address).append('\t').append(visit.strongest).append('\t')
                .append(visit.symbol.name()).append('\t').append(visit.tone.name()).append('\t')
                .append(visit.tracker).append('\t').append(visit.state.name()).append('\t')
                .append(visit.reason).append('\t')
                .append(visit.maker).append('\t').append(visit.name).append('\t')
                .append(visit.place.name).append('\t').append(visit.place.gateway).append('\t')
                .append(visit.place.router).append('\n');
        }
        return text.toString();
    }

    /** Rilegge il file; una riga che non torna si salta, un file d'altro tipo vale vuoto. */
    public static Timeline parse(String text) {
        Timeline timeline = new Timeline();
        String all = text;
        if (all.length() > MAX_FILE) {
            all = all.substring(0, MAX_FILE);
        }
        String[] lines = all.split("\n", MAX_VISITS + 2);
        if (lines.length == 0 || !lines[0].equals(HEADER)) {
            return timeline;
        }
        for (int index = 1; index < lines.length && timeline.visits.size() < MAX_VISITS;
                index++) {
            Visit visit = read(lines[index]);
            if (visit != null) {
                timeline.visits.add(visit);
            }
        }
        timeline.relink();
        return timeline;
    }

    /** Campi in più in fondo si ignorano: così una versione vecchia legge un file nuovo. */
    private static Visit read(String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length < FIELDS) {
            return null;
        }
        Visit visit = new Visit();
        try {
            visit.first = Long.parseLong(fields[0]);
            visit.last = Long.parseLong(fields[1]);
            visit.strongest = Math.max(-127, Math.min(20, Integer.parseInt(fields[3])));
        } catch (NumberFormatException broken) {
            return null;
        }
        visit.address = clean(fields[2], 17).toUpperCase(Locale.ROOT);
        if (!ADDRESS.matcher(visit.address).matches() || visit.first <= 0
                || visit.last < visit.first) {
            return null;
        }
        try {
            visit.symbol = Symbol.valueOf(fields[4]);
        } catch (IllegalArgumentException unknown) {
            visit.symbol = Symbol.BLUETOOTH;
        }
        try {
            visit.tone = Waves.Tone.valueOf(fields[5]);
        } catch (IllegalArgumentException unknown) {
            visit.tone = Waves.Tone.NORMAL;
        }
        visit.tracker = clean(fields[6], MAX_TEXT);
        try {
            visit.state = RadioRules.OwnerState.valueOf(fields[7]);
        } catch (IllegalArgumentException unknown) {
            visit.state = RadioRules.OwnerState.UNKNOWN;
        }
        visit.reason = clean(fields[8], MAX_REASON);
        visit.maker = clean(fields[9], MAX_TEXT);
        visit.name = clean(fields[10], MAX_TEXT);
        visit.place = new Place(fields[11], fields[12], fields[13]);
        return visit;
    }

    /** Niente caratteri di controllo né spazi in fila, e non oltre max caratteri. */
    static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        StringBuilder clean = new StringBuilder();
        for (int index = 0; index < text.length() && clean.length() < max; index++) {
            char letter = text.charAt(index);
            if (Character.isISOControl(letter) || Character.isWhitespace(letter)) {
                if (clean.length() > 0 && clean.charAt(clean.length() - 1) != ' ') {
                    clean.append(' ');
                }
            } else {
                clean.append(letter);
            }
        }
        // Il taglio non lascia mezzo carattere, come la prima metà di un'emoji
        int end = clean.length();
        if (end > 0 && Character.isHighSurrogate(clean.charAt(end - 1))) {
            clean.setLength(end - 1);
        }
        return clean.toString().trim();
    }
}
