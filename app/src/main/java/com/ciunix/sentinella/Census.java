package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Censimento dei dispositivi: per ogni rete ricorda chi si è visto, quando è entrato e quando
 * è uscito, e quali dispositivi l'utente ha detto di conoscere.
 * Nessuna classe Android: tutto si collauda su un PC.
 *
 * Nessuno avvisa il telefono quando un dispositivo entra o esce dalla rete: lo si capisce solo
 * confrontando un controllo con il precedente. Per questo:
 * - un'uscita vale solo dopo due controlli a vuoto, o dopo un silenzio lungo, perché i telefoni
 *   in risparmio energetico ogni tanto non rispondono;
 * - ciò che succede mentre non controllo resta "non controllato": non viene mai spacciato
 *   per presenza né per assenza.
 */
public class Census {

    /** Oltre questa distanza fra due controlli non so che cosa è successo nel mezzo. */
    public static final long GAP_MS = 45L * 60L * 1000L;
    private static final long LEAVE_MIN_MS = 2L * 60L * 1000L;
    private static final long LEAVE_SURE_MS = 20L * 60L * 1000L;
    private static final long NEW_MS = 24L * 60L * 60L * 1000L;
    private static final long KEEP_MS = 60L * 24L * 60L * 60L * 1000L;
    private static final int MAX_NETS = 30;
    private static final int MAX_ENTRIES = 400;
    private static final int MAX_SESSIONS = 80;
    private static final int MAX_WATCHED = 400;

    /** Stato di un dispositivo all'ultimo controllo: c'è, ha saltato una risposta, è uscito. */
    public enum State { ONLINE, QUIET, OFFLINE }

    /** Che cosa si sa di un periodo. */
    public enum Presence { PRESENT, ABSENT, UNWATCHED }

    /** Dispositivo che l'utente ha detto di conoscere. */
    public static class Known {
        public final String name;
        public final Symbol symbol;

        Known(String name, Symbol symbol) {
            this.name = name;
            this.symbol = symbol;
        }
    }

    /** Periodo in cui il dispositivo c'era a ogni controllo. */
    public static class Session {
        public long start = 0;
        public long end = 0;
        /** Vero se l'ho visto entrare: al controllo prima non c'era. */
        public boolean arrived = false;
        /** Vero se l'ho visto uscire. Falso se c'è ancora o se ho smesso di controllare. */
        public boolean left = false;
        /** Vero se non c'è più, anche quando non so dire a che ora è uscito. */
        public boolean gone = false;
    }

    /** Tratto di storico da disegnare. */
    public static class Stretch {
        public final long from;
        public final long to;
        public final Presence presence;

        Stretch(long from, long to, Presence presence) {
            this.from = from;
            this.to = to;
            this.presence = presence;
        }
    }

    /** Un dispositivo che entra o esce. */
    public static class Event {
        public final long time;
        public final Entry entry;
        public final boolean arrival;

        Event(long time, Entry entry, boolean arrival) {
            this.time = time;
            this.entry = entry;
            this.arrival = arrival;
        }
    }

    /** Scheda di un dispositivo in una rete. */
    public static class Entry {
        public String key = "";
        /** Ciò che se ne è capito, compresi gli indizi dei controlli passati. */
        public NetworkScanner.Device device;
        public long firstSeen = 0;
        public long lastSeen = 0;
        /** Quante volte l'ho visto entrare e uscire. */
        public int arrivals = 0;
        public int departures = 0;
        private int missed = 0;
        public final List<Session> sessions = new ArrayList<Session>();

        private Session current() {
            if (sessions.isEmpty()) {
                return null;
            }
            return sessions.get(sessions.size() - 1);
        }

        private void open(long now, boolean arrived) {
            Session session = new Session();
            session.start = now;
            session.end = now;
            session.arrived = arrived;
            sessions.add(session);
            if (arrived) {
                arrivals = arrivals + 1;
            }
            if (sessions.size() > MAX_SESSIONS) {
                sessions.remove(0);
            }
        }

        /** Non c'è più. watched: falso se è sparito mentre non controllavo. */
        private void close(boolean watched) {
            current().gone = true;
            current().left = watched;
            if (watched) {
                departures = departures + 1;
            }
            missed = 0;
        }

        /** Il dispositivo c'è. continuous: il controllo precedente è abbastanza vicino. */
        private void seen(long now, boolean continuous, boolean firstCheck) {
            Session last = current();
            if (last == null) {
                // Al primo controllo di una rete chi c'è, c'era già: non l'ho visto entrare
                open(now, !firstCheck);
            } else if (last.gone) {
                open(now, true);
            } else if (continuous && now - last.end <= GAP_MS) {
                last.end = now;
            } else {
                // Nel mezzo non guardavo: può essere rimasto sempre, può essere uscito
                open(now, false);
            }
            missed = 0;
            lastSeen = now;
        }

        private void unseen(long now, Net net) {
            Session last = current();
            if (last == null || last.gone) {
                return;
            }
            missed = missed + 1;
            long silence = now - net.silentSince(lastSeen);
            if ((missed >= 2 && silence >= LEAVE_MIN_MS) || silence >= LEAVE_SURE_MS) {
                // L'uscita l'ho vista solo se da allora ho controllato senza buchi
                close(lastSeen >= net.watched.get(net.watched.size() - 1)[0]);
            }
        }

        /** Da quando c'è, risalendo finché non trovo un'uscita o un'entrata viste davvero. */
        public long presentSince() {
            int index = sessions.size() - 1;
            if (index < 0) {
                return lastSeen;
            }
            while (index > 0 && !sessions.get(index).arrived && !sessions.get(index - 1).gone) {
                index = index - 1;
            }
            return sessions.get(index).start;
        }
    }

    /** Una rete, con i suoi dispositivi e i periodi in cui l'ho controllata. */
    public static class Net {
        public String name = "";
        public String gateway = "";
        public String gatewayMac = "";
        public long firstCheck = 0;
        public long lastCheck = 0;
        public int checks = 0;
        /** Falso se non so distinguerla da altre reti: allora non va salvata. */
        public boolean recognisable = true;
        /**
         * I DNS IPv4 che la rete dava quando l'ho conosciuta, separati da virgole: se cambiano,
         * qualcuno può aver toccato il router (Verdict). Vuoto se non li so.
         */
        public String dns = "";
        final List<long[]> watched = new ArrayList<long[]>();
        final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();
        /** MAC con cui si presentano più apparecchi: vedi noteSharedMacs. */
        final Set<String> sharedMacs = new HashSet<String>();

        private void watch(long now, boolean continuous) {
            if (continuous && !watched.isEmpty()) {
                watched.get(watched.size() - 1)[1] = now;
            } else {
                watched.add(new long[] {now, now});
            }
            if (watched.size() > MAX_WATCHED) {
                watched.remove(0);
            }
        }

        /**
         * Da quando tace chi ha risposto l'ultima volta a lastSeen: se poi c'è stato un buco il
         * silenzio comincia dal controllo che l'ha chiuso, perché prima non chiedevo nulla.
         */
        private long silentSince(long lastSeen) {
            for (long[] span : watched) {
                if (span[1] > lastSeen) {
                    return Math.max(span[0], lastSeen);
                }
            }
            return lastSeen;
        }
    }

    private final List<Net> nets = new ArrayList<Net>();
    private final Map<String, Known> known = new LinkedHashMap<String, Known>();
    /** Chiavi cambiate di recente, dalla vecchia alla nuova. */
    private final Map<String, String> renamed = new LinkedHashMap<String, String>();

    // ---------------------------------------------------------------- reti

    /** Rete già vista con questo nome e questo router, oppure null. */
    public synchronized Net find(String name, String gateway, String gatewayMac) {
        Net best = null;
        for (Net net : nets) {
            // Il MAC del router distingue due reti con lo stesso nome, ma non sempre si legge
            boolean sameRouter = net.gatewayMac.equals(gatewayMac) || net.gatewayMac.isEmpty()
                || gatewayMac.isEmpty();
            if (net.name.equals(name) && net.gateway.equals(gateway) && sameRouter
                    && (best == null || net.lastCheck > best.lastCheck)) {
                best = net;
            }
        }
        return best;
    }

    /** Le reti ricordate: copia dell'elenco, le reti sono quelle vive. */
    public synchronized List<Net> nets() {
        return new ArrayList<Net>(nets);
    }

    /** Ultima rete controllata, oppure null. */
    public synchronized Net latest() {
        Net best = null;
        for (Net net : nets) {
            if (best == null || net.lastCheck > best.lastCheck) {
                best = net;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- registrazione

    /**
     * Registra un controllo e assegna a ogni dispositivo la sua chiave. Restituisce la rete.
     * recognisable: falso se il telefono non rivela il nome della rete né il MAC del router.
     */
    public synchronized Net record(String name, String gateway, NetworkScanner.Result scan,
                                   boolean recognisable, long now) {
        Net net = find(name, gateway, scan.gatewayMac);
        if (net == null) {
            net = new Net();
            net.name = name;
            net.gateway = gateway;
            nets.add(net);
        }
        if (net.gatewayMac.isEmpty()) {
            net.gatewayMac = scan.gatewayMac;
        }
        net.recognisable = recognisable;
        noteSharedMacs(net, scan);
        if (scan.cancelled || isDeaf(net, scan)) {
            // Controllo inaffidabile: riconosco chi vedo, ma non traggo conclusioni sugli altri
            for (NetworkScanner.Device device : scan.devices) {
                Entry entry = match(net, device);
                if (entry != null) {
                    remember(entry, device);
                } else {
                    device.key = newKey(net, device);
                }
            }
            return net;
        }
        boolean firstCheck = net.checks == 0;
        boolean continuous = !firstCheck && now >= net.lastCheck && now - net.lastCheck <= GAP_MS;
        net.watch(now, continuous);
        Set<Entry> present = new HashSet<Entry>();
        for (NetworkScanner.Device device : scan.devices) {
            Entry entry = match(net, device);
            if (entry == null) {
                entry = new Entry();
                entry.key = newKey(net, device);
                entry.firstSeen = now;
                net.entries.put(entry.key, entry);
            }
            remember(entry, device);
            entry.seen(now, continuous, firstCheck);
            present.add(entry);
        }
        for (Entry entry : net.entries.values()) {
            if (!present.contains(entry) && scan.covered.contains(entry.device.ip)) {
                entry.unseen(now, net);
            }
        }
        if (firstCheck) {
            net.firstCheck = now;
        }
        net.lastCheck = now;
        net.checks = net.checks + 1;
        prune(net, now);
        return net;
    }

    /** Se all'improvviso non risponde più nessuno, il problema è del telefono e non degli altri. */
    private static boolean isDeaf(Net net, NetworkScanner.Result scan) {
        if (!scan.isIsolationLikely()) {
            return false;
        }
        int online = 0;
        for (Entry entry : net.entries.values()) {
            if (entry.lastSeen == net.lastCheck) {
                online = online + 1;
            }
        }
        return online >= 3;
    }

    private static void remember(Entry entry, NetworkScanner.Device device) {
        if (entry.device != null) {
            device.absorb(entry.device);
        }
        entry.device = device;
        device.key = entry.key;
    }

    /**
     * Dietro certi ripetitori Wi-Fi tutti gli apparecchi si presentano con il MAC del
     * ripetitore. Lì il MAC da solo non identifica nessuno e serve anche l'indirizzo IP,
     * altrimenti una telecamera finirebbe nella scheda, e nel "lo conosco", di un telefono.
     */
    private void noteSharedMacs(Net net, NetworkScanner.Result scan) {
        Map<String, String> owners = new HashMap<String, String>();
        for (NetworkScanner.Device device : scan.devices) {
            if (!device.mac.isEmpty() && owners.put(device.mac, device.ip) != null) {
                share(net, device.mac);
            }
        }
    }

    private void share(Net net, String mac) {
        Entry entry = net.entries.get("mac:" + mac);
        net.sharedMacs.add(mac);
        if (entry != null) {
            adopt(net, entry, macKey(net, mac, entry.device.ip));
        }
    }

    private static String macKey(Net net, String mac, String ip) {
        if (net.sharedMacs.contains(mac)) {
            return "mac:" + mac + "@" + ip;
        }
        return "mac:" + mac;
    }

    /**
     * Trova la scheda di un dispositivo. Il MAC identifica; l'indirizzo IP, che può passare da
     * un apparecchio all'altro, basta solo se il MAC manca e il tipo non cambia: una telecamera
     * non deve ereditare il "lo conosco" dato alla TV o al telefono che aveva quell'indirizzo.
     */
    private Entry match(Net net, NetworkScanner.Device device) {
        if (!device.mac.isEmpty()) {
            Entry byMac = net.entries.get(macKey(net, device.mac, device.ip));
            if (byMac != null) {
                if (byMac.device.ip.equals(device.ip) || compatible(byMac, device)) {
                    return byMac;
                }
                // Stesso MAC ma indirizzo e tipo diversi: sono due apparecchi dietro un ripetitore
                share(net, device.mac);
            }
            Entry anonymous = net.entries.get(addressKey(net, device));
            if (anonymous != null && compatible(anonymous, device)) {
                return adopt(net, anonymous, macKey(net, device.mac, device.ip));
            }
            return null;
        }
        Entry best = null;
        for (Entry entry : net.entries.values()) {
            if (entry.device.ip.equals(device.ip) && compatible(entry, device)
                    && (best == null || entry.lastSeen > best.lastSeen)) {
                best = entry;
            }
        }
        return best;
    }

    private boolean compatible(Entry entry, NetworkScanner.Device device) {
        NetworkScanner.Kind before = entry.device.getKind();
        NetworkScanner.Kind now = device.getKind();
        if (now == NetworkScanner.Kind.CAMERA && before != now && knownAsHarmless(entry.key)) {
            return false;
        }
        return before == now || before == NetworkScanner.Kind.UNKNOWN
            || now == NetworkScanner.Kind.UNKNOWN;
    }

    /** Vero se l'utente conosce chi ha questa chiave, e non come telecamera. */
    private boolean knownAsHarmless(String key) {
        Known owner = known.get(key);
        return owner != null && !owner.symbol.isCamera();
    }

    /** Il MAC, prima illeggibile, ora si legge: la scheda passa alla chiave più solida. */
    private Entry adopt(Net net, Entry entry, String key) {
        net.entries.remove(entry.key);
        Known owner = known.remove(entry.key);
        if (owner != null) {
            known.put(key, owner);
            renamed.put(entry.key, key);
        }
        entry.key = key;
        net.entries.put(key, entry);
        return entry;
    }

    private static String addressKey(Net net, NetworkScanner.Device device) {
        return "dev:" + net.name + "|" + net.gateway + "|" + device.ip;
    }

    private String newKey(Net net, NetworkScanner.Device device) {
        if (!device.mac.isEmpty()) {
            return macKey(net, device.mac, device.ip);
        }
        String key = addressKey(net, device);
        // I nomi dati dall'utente restano anche dopo aver cancellato lo storico
        boolean camera = device.getKind() == NetworkScanner.Kind.CAMERA;
        if (net.entries.containsKey(key) || (camera && knownAsHarmless(key))) {
            key = key + "|" + device.getKind().name();
        }
        return key;
    }

    private void prune(Net net, long now) {
        List<Entry> strangers = new ArrayList<Entry>();
        for (Entry entry : net.entries.values()) {
            if (!known.containsKey(entry.key)) {
                strangers.add(entry);
            }
        }
        Collections.sort(strangers, new Comparator<Entry>() {
            @Override
            public int compare(Entry first, Entry second) {
                return Long.compare(first.lastSeen, second.lastSeen);
            }
        });
        for (Entry entry : strangers) {
            if (now - entry.lastSeen > KEEP_MS || net.entries.size() > MAX_ENTRIES) {
                net.entries.remove(entry.key);
            }
        }
        while (nets.size() > MAX_NETS) {
            Net oldest = nets.get(0);
            for (Net other : nets) {
                if (other.lastCheck < oldest.lastCheck) {
                    oldest = other;
                }
            }
            nets.remove(oldest);
        }
    }

    /**
     * Dispositivi conosciuti che hanno cambiato chiave dall'ultima volta che l'ho chiesto: chi
     * tiene altri dati sotto quella chiave deve spostarli.
     */
    synchronized Map<String, String> takeRenamed() {
        Map<String, String> changes = new LinkedHashMap<String, String>(renamed);
        renamed.clear();
        return changes;
    }

    // ---------------------------------------------------------------- "lo conosco"

    public synchronized Known knownFor(String key) {
        return known.get(key);
    }

    public synchronized Set<String> knownKeys() {
        return new HashSet<String>(known.keySet());
    }

    public synchronized void setKnown(String key, String name, Symbol symbol) {
        known.put(key, new Known(NetworkScanner.clean(name, 40), symbol));
    }

    public synchronized void forget(String key) {
        known.remove(key);
    }

    /**
     * Toglie un dispositivo dall'elenco di una rete, con la sua storia. Il nome dato dall'utente
     * resta solo se il dispositivo sta anche in un'altra rete. Vero se è stato dimenticato.
     */
    public synchronized boolean remove(Net net, String key) {
        net.entries.remove(key);
        for (Net other : nets) {
            if (other.entries.containsKey(key)) {
                return false;
            }
        }
        known.remove(key);
        return true;
    }

    /** Ricorda i DNS della rete la prima volta che li so; poi restano quelli. */
    public synchronized void noteDns(Net net, String dns) {
        if (net.dns.isEmpty() && dns != null) {
            net.dns = dns;
        }
    }

    /**
     * I MAC di altri router con lo stesso nome di rete e lo stesso indirizzo, diversi da
     * gatewayMac: la rete è la stessa di prima, il router no. Vuoto se non so il MAC di adesso.
     */
    public synchronized List<String> otherRouters(String name, String gateway,
                                                  String gatewayMac) {
        List<String> found = new ArrayList<String>();
        if (gatewayMac.isEmpty()) {
            return found;
        }
        for (Net net : nets) {
            if (net.name.equals(name) && net.gateway.equals(gateway) && !net.gatewayMac.isEmpty()
                    && !net.gatewayMac.equals(gatewayMac) && !found.contains(net.gatewayMac)) {
                found.add(net.gatewayMac);
            }
        }
        return found;
    }

    /** Cancella lo storico di una rete, ma non i nomi dati dall'utente. */
    public synchronized void clearHistory(Net net) {
        nets.remove(net);
    }

    // ---------------------------------------------------------------- lettura

    public synchronized List<Entry> entries(Net net) {
        return new ArrayList<Entry>(net.entries.values());
    }

    public synchronized Entry entry(Net net, String key) {
        return net.entries.get(key);
    }

    public State stateOf(Net net, Entry entry) {
        if (entry.lastSeen == net.lastCheck) {
            return State.ONLINE;
        }
        Session last = entry.current();
        // Chi tace da prima di un buco non ha solo saltato una risposta: per ora non c'è
        boolean recent = net.lastCheck - entry.lastSeen <= GAP_MS;
        if (last != null && !last.gone && recent) {
            return State.QUIET;
        }
        return State.OFFLINE;
    }

    /** Vero se è comparso nelle ultime 24 ore in una rete che controllavo già da prima. */
    public boolean isNew(Net net, Entry entry, long now) {
        return entry.firstSeen > net.firstCheck && now - entry.firstSeen < NEW_MS;
    }

    /**
     * Dispositivi visti per la prima volta nell'ultimo controllo della rete, se quel controllo è
     * avvenuto da from in poi: chi controlla passa l'ora d'inizio del suo giro, così un giro
     * annullato o sordo, che non registra nulla, non ripete i nomi di un controllo precedente.
     * Mai al primo controllo, dove tutti sono nuovi; mai i dispositivi conosciuti né il router.
     */
    public synchronized List<Entry> newcomers(Net net, long from) {
        List<Entry> found = new ArrayList<Entry>();
        if (net.lastCheck < from) {
            return found;
        }
        for (Entry entry : net.entries.values()) {
            if (entry.firstSeen == net.lastCheck && entry.firstSeen > net.firstCheck
                    && !known.containsKey(entry.key) && !entry.device.gateway) {
                found.add(entry);
            }
        }
        return found;
    }

    /** Entrate e uscite viste da una certa data in poi, la più recente per prima. */
    public synchronized List<Event> events(Net net, long from) {
        List<Event> events = new ArrayList<Event>();
        for (Entry entry : net.entries.values()) {
            for (Session session : entry.sessions) {
                if (session.arrived && session.start >= from) {
                    events.add(new Event(session.start, entry, true));
                }
                if (session.left && session.end >= from) {
                    events.add(new Event(session.end, entry, false));
                }
            }
        }
        Collections.sort(events, new Comparator<Event>() {
            @Override
            public int compare(Event first, Event second) {
                return Long.compare(second.time, first.time);
            }
        });
        return events;
    }

    /** Storico fra due istanti, senza buchi: presente, assente, non controllato. */
    public synchronized List<Stretch> timeline(Net net, Entry entry, long from, long to) {
        List<Stretch> line = new ArrayList<Stretch>();
        long cursor = from;
        for (long[] span : net.watched) {
            long start = Math.max(span[0], from);
            long end = Math.min(span[1], to);
            if (span[1] < from || span[0] > to) {
                continue;
            }
            addStretch(line, cursor, start, Presence.UNWATCHED);
            cursor = start;
            for (Session session : entry.sessions) {
                long first = Math.max(session.start, start);
                long last = Math.min(session.end, end);
                if (session.end >= start && session.start <= end) {
                    addStretch(line, cursor, first, Presence.ABSENT);
                    line.add(new Stretch(first, last, Presence.PRESENT));
                    cursor = last;
                }
            }
            addStretch(line, cursor, end, Presence.ABSENT);
            cursor = end;
        }
        addStretch(line, cursor, to, Presence.UNWATCHED);
        return line;
    }

    private static void addStretch(List<Stretch> line, long from, long to, Presence presence) {
        if (to > from) {
            line.add(new Stretch(from, to, presence));
        }
    }

    // ---------------------------------------------------------------- salvataggio

    /** Copia indipendente: la schermata la legge senza disturbare un controllo in corso. */
    public Census copy() {
        return parse(serialize(true));
    }

    /** Trasforma il censimento in testo, per salvarlo su file. */
    public String serialize() {
        return serialize(false);
    }

    private synchronized String serialize(boolean everything) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Known> item : known.entrySet()) {
            write(out, "K", item.getKey(), item.getValue().name, item.getValue().symbol.name());
        }
        for (Net net : nets) {
            if (!net.recognisable && !everything) {
                continue;
            }
            // I DNS in fondo: una versione vecchia legge la riga e li ignora
            write(out, "N", net.name, net.gateway, net.gatewayMac, text(net.firstCheck),
                text(net.lastCheck), text(net.checks), String.valueOf(net.recognisable),
                net.dns);
            for (long[] span : net.watched) {
                write(out, "W", text(span[0]), text(span[1]));
            }
            for (String mac : net.sharedMacs) {
                write(out, "M", mac);
            }
            for (Entry entry : net.entries.values()) {
                write(out, "D", entry.key, entry.device.ip, entry.device.mac,
                    String.valueOf(entry.device.gateway), text(entry.firstSeen),
                    text(entry.lastSeen), text(entry.arrivals), text(entry.departures),
                    text(entry.missed));
                for (Session session : entry.sessions) {
                    write(out, "S", text(session.start), text(session.end),
                        String.valueOf(session.arrived), String.valueOf(session.left),
                        String.valueOf(session.gone));
                }
                for (String[] row : entry.device.save()) {
                    String[] fields = new String[row.length + 1];
                    fields[0] = "E";
                    System.arraycopy(row, 0, fields, 1, row.length);
                    write(out, fields);
                }
            }
        }
        return out.toString();
    }

    private static String text(long value) {
        return String.valueOf(value);
    }

    /** Scrive una riga; i nomi arrivano da fuori e possono contenere qualunque carattere. */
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
                    char code = field.charAt(at);
                    if (code == 'p') {
                        out.append('|');
                    } else if (code == 'n') {
                        out.append('\n');
                    } else {
                        out.append(code);
                    }
                } else {
                    out.append(letter);
                }
                at = at + 1;
            }
            fields[index] = out.toString();
        }
        return fields;
    }

    /** Ricostruisce il censimento dal testo salvato. Le righe rovinate vengono saltate. */
    public static Census parse(String text) {
        Census census = new Census();
        if (text == null) {
            return census;
        }
        Net net = null;
        Entry entry = null;
        for (String line : text.split("\n")) {
            try {
                String[] fields = split(line);
                String type = fields[0];
                if (type.equals("K")) {
                    census.known.put(fields[1], new Known(fields[2], Symbol.parse(fields[3])));
                } else if (type.equals("N")) {
                    entry = null;
                    net = readNet(fields);
                    census.nets.add(net);
                } else if (type.equals("W") && net != null) {
                    net.watched.add(new long[] {Long.parseLong(fields[1]),
                        Long.parseLong(fields[2])});
                } else if (type.equals("M") && net != null) {
                    net.sharedMacs.add(fields[1]);
                } else if (type.equals("D") && net != null) {
                    entry = null;
                    entry = readEntry(fields);
                    net.entries.put(entry.key, entry);
                } else if (type.equals("S") && entry != null) {
                    Session session = new Session();
                    session.start = Long.parseLong(fields[1]);
                    session.end = Long.parseLong(fields[2]);
                    session.arrived = Boolean.parseBoolean(fields[3]);
                    session.left = Boolean.parseBoolean(fields[4]);
                    session.gone = Boolean.parseBoolean(fields[5]);
                    entry.sessions.add(session);
                } else if (type.equals("E") && entry != null) {
                    String[] row = new String[fields.length - 1];
                    System.arraycopy(fields, 1, row, 0, row.length);
                    entry.device.load(row);
                }
            } catch (RuntimeException ignored) {
                // Riga non valida: la salto e tengo il resto
            }
        }
        return census;
    }

    private static Net readNet(String[] fields) {
        Net net = new Net();
        net.name = fields[1];
        net.gateway = fields[2];
        net.gatewayMac = fields[3];
        net.firstCheck = Long.parseLong(fields[4]);
        net.lastCheck = Long.parseLong(fields[5]);
        net.checks = Integer.parseInt(fields[6]);
        net.recognisable = Boolean.parseBoolean(fields[7]);
        if (fields.length > 8) {
            net.dns = fields[8];
        }
        return net;
    }

    private static Entry readEntry(String[] fields) {
        Entry entry = new Entry();
        entry.key = fields[1];
        entry.device = new NetworkScanner.Device(fields[2]);
        entry.device.mac = fields[3];
        entry.device.gateway = Boolean.parseBoolean(fields[4]);
        entry.device.key = entry.key;
        entry.firstSeen = Long.parseLong(fields[5]);
        entry.lastSeen = Long.parseLong(fields[6]);
        entry.arrivals = Integer.parseInt(fields[7]);
        entry.departures = Integer.parseInt(fields[8]);
        entry.missed = Integer.parseInt(fields[9]);
        return entry;
    }
}
