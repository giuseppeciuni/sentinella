import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controlla le regole del progetto che una macchina sa controllare: testi nelle due lingue,
 * sintassi ammessa, classi del motore senza Android, API vietate, permessi e componenti del
 * manifest, parole che l'app non deve mai dire. Ogni problema è una riga
 * "file:riga: che cosa non va. Come si rimedia: ...". Gli avvisi non fanno fallire.
 *
 * Uso, dalla cartella del progetto con un JDK 11 o successivo:
 *   java tools/Controlli.java
 * Esce con 1 se c'è almeno un errore, con 0 altrimenti.
 *
 * Il codice è letto con un piccolo analizzatore lessicale: commenti e stringhe non danno falsi
 * allarmi sulla sintassi. Gli elenchi qui sotto (permessi, componenti esportati, frasi ammesse)
 * si cambiano solo di proposito, spiegando il perché nel commento accanto.
 */
public class Controlli {

    private static final String JAVA = "app/src/main/java/com/ciunix/sentinella";
    private static final String RES = "app/src/main/res";
    private static final String IT = RES + "/values/strings.xml";
    private static final String EN = RES + "/values-en/strings.xml";
    private static final String MANIFEST = "app/src/main/AndroidManifest.xml";
    private static final String GRADLE = "app/build.gradle";
    private static final String WORKFLOW = ".github/workflows/apk.yml";
    private static final String RELEASE = ".github/workflows/release.yml";
    private static final String README = "README.md";
    private static final String README_IT = "README.it.md";
    private static final String DEV = "docs/sviluppo.md";
    private static final String ME = "tools/Controlli.java";
    private static final String STUB_R = "test/stubs/com/ciunix/sentinella/R.java";
    private static final String MAP = "docs/mappa.md";
    private static final String AGENTS = "AGENTS.md";
    /** Il motore: ogni classe che lo dichiara. Questo comando sta uguale in quattro posti. */
    private static final String ENGINE_MARK = "Nessuna classe Android";
    private static final String ENGINE_JAVAC =
        "$(grep -l \"" + ENGINE_MARK + "\" $SRC/*.java) test/*.java";
    private static final String TESTS_LOOP = "for f in test/*Test.java; do";
    private static final int MAX_LINE = 100;

    /** Permessi dell'app. Aggiungerne uno è una scelta: va spiegata nel manifest e nei README. */
    private static final String[] PERMISSIONS = {
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.ACCESS_WIFI_STATE",
        "android.permission.CHANGE_WIFI_STATE",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.BLUETOOTH",
        "android.permission.BLUETOOTH_ADMIN",
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.WAKE_LOCK",
        "android.permission.CAMERA"
    };
    /** Componenti che altre app possono aprire: icona, riavvio, Bluetooth del sistema. */
    /** Componenti che altre app possono aprire: l'icona dell'app e il riavvio del telefono. */
    private static final String[] EXPORTED = {".MainActivity", ".GuardService$BootReceiver",
        ".LeftBehind"};

    /** Le sole domande che l'app fa al router: tutte di lettura (vedi Gateway). */
    private static final String[] GATEWAY_ACTIONS = {
        "GetGenericPortMappingEntry", "GetExternalIPAddress", "GetStatusInfo", "GetFirewallStatus"
    };

    /** Indirizzi di Internet ammessi nel codice: nomi di formati XML, mai contattati. */
    private static final String[] URL_OK = {
        "http://schemas.xmlsoap.org/", "http://www.w3.org/", "http://www.onvif.org/",
        "http://docs.oasis-open.org/"
    };

    /** Classi che possono legare il processo a una rete: solo Inspector, per i controlli. */
    private static final String BIND_OK = "Inspector.java";

    /** Classi che maneggiano password: non scrivono nulla nel registro. */
    private static final String[] SECRET_KEEPERS = {
        "Streams.java", "Vault.java", "Login.java", "Rtsp.java", "Onvif.java"
    };

    /*
     * Frasi che promettono sicurezza: l'esito migliore è «nulla di sospetto», mai «sicuro».
     * Sono ammesse solo negate nello stesso inciso, come «nessun avviso non vuol dire posto
     * sicuro», «I cannot tell you a place is safe», «se non ti senti al sicuro».
     */
    private static final Pattern PROMISE = Pattern.compile("(?iU)\\b("
        + "è (davvero |del tutto |completamente )?(sicur[oa]|pulit[oa])|al sicuro"
        + "|(posto|luogo|stanza|camera|casa|alloggio|appartamento|ambiente) (sicur[oa]|pulit[oa])"
        + "|(nessuna|non ci sono|niente) (telecamer[ae]|microcamer[ae]|cimic[ei])"
        + "|(nessun|non ci sono|niente) (microfon[oi]|tracker|localizzator[ei])"
        + "|tutto (a posto|ok|in ordine)|(puoi )?stare tranquill[oa]|stai tranquill[oa]"
        + "|safe|safely|(is|are|looks|seems) (clean|secure)|all clear|nothing to worry"
        + "|no (hidden )?(cameras?|microphones?|mics|bugs|trackers?)|you are fine"
        + ")\\b(?! (trovat|rilevat|vist|found|detected|seen|spotted|in (the|this) (scan|search)))");
    /** Negazione nello stesso inciso, prima della frase vietata. */
    private static final Pattern DENIAL =
        Pattern.compile("(?iU)\\b(non|not|cannot|never|n't)\\b|n't\\b");

    // Aggettivi e participi riferiti a chi usa l'app: in italiano le danno un genere
    private static final Pattern GENDER = Pattern.compile("(?iU)\\b("
        + "benvenut[oa]|car[oa] (ospite|utente)"
        + "|(sei|resti|rimani) (stat|sicur|collegat|conness|pront|sol|entrat|uscit|arrivat"
        + "|rimast|tornat|andat|convint|costrett|obbligat|preoccupat|tranquill|spiat|osservat"
        + "|seguit|registrat|ripres|attent|svegli)[oa]"
        + "|ti sei [a-zà-ù]+(at|ut|it)[oa]"
        + ")\\b");

    private static final Pattern PLACEHOLDER =
        Pattern.compile("%(\\d+\\$)?[-#+0,(]*\\d*(\\.\\d+)?[a-zA-Z%]");
    private static final Pattern STRING = Pattern.compile(
        "<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", Pattern.DOTALL);
    private static final Pattern ADDRESS =
        Pattern.compile("https?://[A-Za-z0-9.-]*[A-Za-z][A-Za-z0-9-]*\\.[A-Za-z]{2,}");
    private static final Pattern WRITING_ACTION = Pattern.compile("(^|[^A-Za-z])("
        + "(Set|Add|Delete|Create|Remove|Force|Request|Update|Upgrade|Start|Reboot)"
        + "[A-Z][A-Za-z]*(Mapping|Pinhole|Connection|Termination|Type|User|Users|Firmware"
        + "|Upgrade|Defaults|Reboot|Time|Interfaces|Hostname|DNS|NTP|Configuration|Password)"
        + "|SystemReboot|SetSystemFactoryDefault|GetSpecificPortMappingEntry)([^A-Za-z]|$)");
    private static final Pattern TODO = Pattern.compile("\\b(TODO|FIXME|XXX)\\b");

    private static final List<Problem> problems = new ArrayList<Problem>();

    public static void main(String[] args) throws IOException {
        if (!Files.isRegularFile(Paths.get(MANIFEST))) {
            System.out.println("Avvialo dalla cartella del progetto: java tools/Controlli.java");
            System.exit(2);
        }
        List<Source> app = sources(Paths.get(JAVA));
        List<Source> style = new ArrayList<Source>(app);
        style.addAll(sources(Paths.get("tools")));
        style.addAll(sources(Paths.get("test")));
        for (Source source : style) {
            checkSyntax(source);
        }
        checkTexts(app);
        checkEngine(app);
        checkApis(app);
        checkManifest();
        checkGradle();
        checkIcons();
        checkStubR();
        checkDocs(app);
        checkReadmes();
        checkLinks(Paths.get("."));
        report();
    }

    // ---------------------------------------------------------------- sintassi e stile

    private static void checkSyntax(Source s) {
        for (int i = 0; i < s.lines.size(); i++) {
            String line = s.lines.get(i);
            if (line.indexOf('\t') >= 0) {
                error(s.path, i + 1, "tabulazione",
                    "rientra con 4 spazi per livello, mai con il tasto Tab.");
            }
            int length = line.codePointCount(0, line.length());
            if (length > MAX_LINE) {
                error(s.path, i + 1, "riga di " + length + " caratteri, il massimo è " + MAX_LINE,
                    "vai a capo dopo una virgola o prima di un operatore (+, &&, ||) e rientra "
                    + "la riga nuova di 4 spazi in più.");
            }
        }
        for (Token comment : s.comments) {
            if (TODO.matcher(comment.text).find()) {
                error(s.path, comment.line, "promemoria TODO/FIXME nel codice",
                    "fai subito ciò che manca oppure togli il commento; ciò che resta da fare va "
                    + "scritto nel resoconto del lavoro, non nel codice.");
            }
        }
        List<Token> t = s.tokens;
        for (int i = 0; i < t.size(); i++) {
            Token token = t.get(i);
            if (token.kind == Token.TEXT_BLOCK) {
                error(s.path, token.line, "blocco di testo \"\"\" non ammesso",
                    "usa stringhe normali, una per riga, unite con +.");
            } else if (token.is("->")) {
                error(s.path, token.line, "lambda (->) non ammessa",
                    "scrivi una classe anonima, per esempio new Runnable() { @Override public "
                    + "void run() { ... } }.");
            } else if (token.is("::")) {
                error(s.path, token.line, "riferimento a metodo (::) non ammesso",
                    "scrivi una classe anonima il cui metodo chiama quello che volevi.");
            } else if (token.is("?") && !isWildcard(t, i)) {
                error(s.path, token.line, "operatore ternario (? :) non ammesso",
                    "dichiara la variabile prima e assegnala dentro un if/else con le graffe.");
            } else if (token.is("<") && at(t, i + 1).is(">")) {
                error(s.path, token.line, "diamante <> non ammesso",
                    "ripeti il tipo fra le parentesi, per esempio new ArrayList<String>().");
            } else if (token.is("var") && !at(t, i - 1).is(".") && at(t, i + 1).isWord()
                && (at(t, i + 2).is("=") || at(t, i + 2).is(":") || at(t, i + 2).is(";"))) {
                error(s.path, token.line, "var non ammesso",
                    "scrivi il tipo della variabile, per esempio String name = ...");
            } else if (isStream(t, i)) {
                error(s.path, token.line, "stream non ammessi",
                    "usa un ciclo for su una lista e, se serve, una lista per i risultati.");
            } else if (token.is("if") || token.is("for") || token.is("while")
                || token.is("else") || token.is("do")) {
                checkBraces(s, t, i);
            }
        }
    }

    /** Vero se il ? è il tipo jolly di un generico, come in List<?> o <? extends T>. */
    private static boolean isWildcard(List<Token> t, int i) {
        Token next = at(t, i + 1);
        Token before = at(t, i - 1);
        if (next.is(">") || next.is(",")) {
            return true;
        }
        return (next.is("extends") || next.is("super")) && (before.is("<") || before.is(","));
    }

    private static boolean isStream(List<Token> t, int i) {
        Token token = t.get(i);
        if (token.is("IntStream") || token.is("LongStream") || token.is("DoubleStream")
            || token.is("Collectors")) {
            return true;
        }
        if ((token.is("stream") || token.is("parallelStream")) && at(t, i - 1).is(".")) {
            return at(t, i + 1).is("(") || at(t, i - 2).is("util");
        }
        return false;
    }

    private static void checkBraces(Source s, List<Token> t, int i) {
        Token token = t.get(i);
        if (at(t, i - 1).is(".")) {
            return;
        }
        int next = i + 1;
        if (token.is("if") || token.is("for") || token.is("while")) {
            next = afterParens(t, i + 1);
            if (next < 0) {
                return;
            }
            boolean doWhile = token.is("while") && at(t, next).is(";") && at(t, i - 1).is("}");
            if (doWhile) {
                return;
            }
        }
        Token body = at(t, next);
        if (body.is("{") || (token.is("else") && body.is("if"))) {
            return;
        }
        error(s.path, token.line, token.text + " senza graffe",
            "metti il corpo fra { e }, anche se è una riga sola.");
    }

    /** Indice del token dopo la parentesi che chiude quella in posizione open, o -1. */
    private static int afterParens(List<Token> t, int open) {
        if (!at(t, open).is("(")) {
            return -1;
        }
        int depth = 0;
        for (int i = open; i < t.size(); i++) {
            if (t.get(i).is("(")) {
                depth = depth + 1;
            } else if (t.get(i).is(")")) {
                depth = depth - 1;
                if (depth == 0) {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------- testi

    private static void checkTexts(List<Source> app) throws IOException {
        Map<String, Text> it = strings(IT);
        Map<String, Text> en = strings(EN);
        compareKeys(it, en, IT, EN);
        compareKeys(en, it, EN, IT);
        compareOrder(it, en);
        for (Text text : it.values()) {
            Text other = en.get(text.name);
            if (other != null && !placeholders(text.value).equals(placeholders(other.value))) {
                error(EN, other.line, "«" + text.name + "» ha i segnaposto "
                    + placeholders(other.value) + ", in italiano " + placeholders(text.value),
                    "usa gli stessi segnaposto (%1$s, %2$d...) nelle due lingue, con gli stessi "
                    + "numeri.");
            }
        }
        checkValues(IT, it, true);
        checkValues(EN, en, false);

        Map<String, Token> used = new LinkedHashMap<String, Token>();
        Map<String, String> usedIn = new LinkedHashMap<String, String>();
        for (Source s : app) {
            List<Token> t = s.tokens;
            for (int i = 0; i + 4 < t.size(); i++) {
                if (t.get(i).is("R") && t.get(i + 1).is(".") && t.get(i + 2).is("string")
                    && t.get(i + 3).is(".") && !usedIn.containsKey(t.get(i + 4).text)) {
                    used.put(t.get(i + 4).text, t.get(i + 4));
                    usedIn.put(t.get(i + 4).text, s.path);
                }
            }
            checkPicks(s);
        }
        Set<String> inXml = xmlReferences();
        for (Map.Entry<String, Token> entry : used.entrySet()) {
            if (!it.containsKey(entry.getKey())) {
                error(usedIn.get(entry.getKey()), entry.getValue().line,
                    "R.string." + entry.getKey() + " non esiste",
                    "aggiungi <string name=\"" + entry.getKey() + "\"> in " + IT + " e in " + EN
                    + ", nella stessa posizione, oppure correggi il nome.");
            }
        }
        for (Text text : it.values()) {
            if (!used.containsKey(text.name) && !inXml.contains(text.name)) {
                error(IT, text.line, "«" + text.name + "» non è usata dal codice né dalle "
                    + "risorse",
                    "usala con getString(R.string." + text.name + ") oppure toglila da tutti e "
                    + "due i file di testi.");
            }
        }
    }

    private static void compareKeys(Map<String, Text> one, Map<String, Text> other,
            String onePath, String otherPath) {
        int line = 1;
        for (Text text : one.values()) {
            if (other.containsKey(text.name)) {
                line = other.get(text.name).line + 1;
            } else {
                error(otherPath, line, "manca «" + text.name + "», che c'è in " + onePath + ":"
                    + text.line, "aggiungi la stessa chiave tradotta qui, nella stessa "
                    + "posizione dell'altro file.");
            }
        }
    }

    /** Segnala solo il primo spostamento: gli altri di solito ne sono la conseguenza. */
    private static void compareOrder(Map<String, Text> it, Map<String, Text> en) {
        List<String> a = new ArrayList<String>();
        for (String name : it.keySet()) {
            if (en.containsKey(name)) {
                a.add(name);
            }
        }
        List<String> b = new ArrayList<String>();
        for (String name : en.keySet()) {
            if (it.containsKey(name)) {
                b.add(name);
            }
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equals(b.get(i))) {
                error(EN, en.get(b.get(i)).line, "«" + b.get(i) + "» fuori posto: in "
                    + IT + " a questo punto c'è «" + a.get(i) + "» (riga "
                    + it.get(a.get(i)).line + ")", "metti le chiavi nello stesso ordine nei "
                    + "due file, nella stessa sezione.");
                return;
            }
        }
    }

    private static void checkValues(String path, Map<String, Text> texts, boolean italian) {
        for (Text text : texts.values()) {
            String value = text.value;
            boolean quoted = value.length() > 1 && value.startsWith("\"") && value.endsWith("\"");
            if (!quoted && unescaped(value, '\'')) {
                error(path, text.line, "apostrofo senza \\ in «" + text.name + "»",
                    "scrivi \\' al posto di ' (per esempio un\\'altra).");
            }
            if (!quoted && unescaped(value, '"')) {
                String quotes = "“ ”";
                if (italian) {
                    quotes = "« »";
                }
                error(path, text.line, "virgolette \" in «" + text.name + "»: Android le toglie",
                    "usa " + quotes + ".");
            }
            checkWords(path, text.line, text.name, value, italian);
        }
    }

    /** Testi del motore: gli argomenti di lang.pick("italiano", "english"), pezzi uniti. */
    private static void checkPicks(Source s) {
        List<Token> t = s.tokens;
        for (int i = 0; i + 1 < t.size(); i++) {
            if (!t.get(i).is("pick") || !t.get(i + 1).is("(") || !at(t, i - 1).is(".")) {
                continue;
            }
            int end = afterParens(t, i + 1) - 1;
            int depth = 0;
            int line = t.get(i).line;
            StringBuilder text = new StringBuilder();
            for (int j = i + 1; j <= end; j++) {
                Token token = t.get(j);
                if (token.is("(")) {
                    depth = depth + 1;
                } else if (token.kind == Token.STRING) {
                    text.append(token.text);
                } else if (token.is(")") || token.is(",")) {
                    if (depth == 1) {
                        checkWords(s.path, line, "", text.toString(), token.is(","));
                        text.setLength(0);
                        line = at(t, j + 1).line;
                    }
                    if (token.is(")")) {
                        depth = depth - 1;
                    }
                }
            }
        }
    }

    private static void checkWords(String path, int line, String key, String text,
            boolean italian) {
        String place = "";
        if (!key.isEmpty()) {
            place = " in «" + key + "»";
        }
        Matcher promise = PROMISE.matcher(text);
        while (promise.find()) {
            if (!denied(text, promise.start())) {
                error(path, line, "«" + promise.group() + "»" + place + ": l'app non promette "
                    + "mai che un posto è sicuro o che non c'è nulla", "di' che cosa hai "
                    + "trovato, per esempio «Non ho trovato nulla di sospetto» / «Nothing "
                    + "suspicious found», e ricorda i limiti («non vuol dire che il posto sia "
                    + "sicuro»).");
                break;
            }
        }
        if (text.indexOf('!') >= 0) {
            error(path, line, "punto esclamativo" + place,
                "togli il punto esclamativo: l'app parla con calma; usa il punto.");
        }
        for (int i = 0; i < text.length(); i = i + Character.charCount(text.codePointAt(i))) {
            int c = text.codePointAt(i);
            if (c >= 0x1F000 || (c >= 0x2600 && c <= 0x27BF)) {
                error(path, line, "emoji o simbolo grafico" + place,
                    "togli il simbolo; se serve un'immagine usa un'icona di res/drawable.");
                break;
            }
        }
        Matcher gender = GENDER.matcher(text);
        if (italian && gender.find()) {
            warning(path, line, "«" + gender.group() + "»" + place + " dà un genere alla "
                + "persona", "riferisci la parola al telefono o alla stanza, oppure usa un "
                + "verbo: «sei collegato» → «il telefono è collegato», «benvenuto» → "
                + "«ciao».");
        }
    }

    /** Vero se fra l'inizio dell'inciso (dopo . , ; : ? !) e at c'è una negazione. */
    private static boolean denied(String text, int at) {
        int start = 0;
        for (int i = 0; i < at; i++) {
            if (".,;:?!".indexOf(text.charAt(i)) >= 0) {
                start = i + 1;
            }
        }
        return DENIAL.matcher(text.substring(start, at)).find();
    }

    private static boolean unescaped(String value, char c) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == c && (i == 0 || value.charAt(i - 1) != '\\')) {
                return true;
            }
        }
        return false;
    }

    private static List<String> placeholders(String value) {
        List<String> found = new ArrayList<String>();
        Matcher m = PLACEHOLDER.matcher(value);
        while (m.find()) {
            if (!m.group().equals("%%")) {
                found.add(m.group());
            }
        }
        Collections.sort(found);
        return found;
    }

    private static Map<String, Text> strings(String path) throws IOException {
        String xml = read(path);
        Map<String, Text> texts = new LinkedHashMap<String, Text>();
        Matcher m = STRING.matcher(xml);
        while (m.find()) {
            Text text = new Text(m.group(1), m.group(2), lineOf(xml, m.start()));
            if (texts.containsKey(text.name)) {
                error(path, text.line, "«" + text.name + "» ripetuta (prima alla riga "
                    + texts.get(text.name).line + ")", "tieni una sola delle due.");
            } else {
                texts.put(text.name, text);
            }
        }
        return texts;
    }

    /** Nomi dei testi citati come @string/nome nel manifest e nelle risorse. */
    private static Set<String> xmlReferences() throws IOException {
        List<Path> files = new ArrayList<Path>();
        files.add(Paths.get(MANIFEST));
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(Paths.get(RES))) {
            for (Path dir : dirs) {
                files.addAll(list(dir, ".xml"));
            }
        }
        Set<String> names = new HashSet<String>();
        Pattern reference = Pattern.compile("@string/(\\w+)");
        for (Path file : files) {
            Matcher m = reference.matcher(read(file.toString()));
            while (m.find()) {
                names.add(m.group(1));
            }
        }
        return names;
    }

    // ---------------------------------------------------------------- motore senza Android

    private static void checkEngine(List<Source> app) throws IOException {
        for (String path : new String[] {WORKFLOW, RELEASE, AGENTS, DEV}) {
            String text = read(path);
            if (!text.contains(ENGINE_JAVAC) || !text.contains(TESTS_LOOP)) {
                error(path, lineWith(path, "javac --release"), "il collaudo del motore non è "
                    + "quello comune", "il comando javac finisce con «" + ENGINE_JAVAC + "» e le "
                    + "suite si lanciano con «" + TESTS_LOOP + "»: copia il blocco da "
                    + WORKFLOW + ".");
            }
        }
        Set<String> engine = engineFiles(app);
        for (Source s : app) {
            boolean declared = false;
            for (Token comment : s.comments) {
                declared = declared || comment.text.contains(ENGINE_MARK);
            }
            if (engine.contains(s.name()) && !declared) {
                error(s.path, 1, "contiene «" + ENGINE_MARK + "» fuori da un commento, e grep "
                    + "la compila con il motore", "la frase sta solo in fondo al Javadoc della "
                    + "classe: «Nessuna classe Android: tutto si collauda su un PC.»");
            }
            if (engine.contains(s.name())) {
                checkNoAndroid(s);
            }
        }
    }

    private static void checkNoAndroid(Source s) {
        List<Token> t = s.tokens;
        String remedy = "il motore non usa Android: passa i dati già letti come parametri e "
            + "lascia la parte Android a una classe di collegamento (vedi Inspector).";
        for (int i = 0; i < t.size(); i++) {
            Token token = t.get(i);
            if ((token.is("android") || token.is("androidx")) && at(t, i + 1).is(".")
                && !at(t, i - 1).is(".")) {
                error(s.path, token.line, "classe del motore che usa " + token.text + ".*",
                    remedy);
            } else if (token.is("Context")) {
                error(s.path, token.line, "classe del motore che usa Context", remedy);
            } else if (token.is("R") && at(t, i + 1).is(".") && !at(t, i - 1).is(".")) {
                error(s.path, token.line, "classe del motore che usa R, le risorse di "
                    + "Android", "i testi del "
                    + "motore si scrivono con lang.pick(\"italiano\", \"english\"), non con "
                    + "R.string.");
            }
        }
    }

    /** Nomi dei file del motore: quelli che grep trova, come nel collaudo. */
    private static Set<String> engineFiles(List<Source> app) {
        Set<String> engine = new HashSet<String>();
        for (Source s : app) {
            if (s.code.contains(ENGINE_MARK)) {
                engine.add(s.name());
            }
        }
        return engine;
    }

    // ---------------------------------------------------------------- API vietate

    private static void checkApis(List<Source> app) {
        for (Source s : app) {
            Set<String> threads = new HashSet<String>();
            List<Token> t = s.tokens;
            for (int i = 0; i + 1 < t.size(); i++) {
                if (t.get(i).is("Thread") && t.get(i + 1).isWord()) {
                    threads.add(t.get(i + 1).text);
                }
            }
            boolean secret = Arrays.asList(SECRET_KEEPERS).contains(s.name());
            for (int i = 0; i < t.size(); i++) {
                checkApi(s, t, i, threads, secret);
            }
        }
    }

    private static void checkApi(Source s, List<Token> t, int i, Set<String> threads,
            boolean secret) {
        Token token = t.get(i);
        if (token.is("MediaPlayer")) {
            error(s.path, token.line, "MediaPlayer non ammesso", "il video passa dal client "
                + "Rtsp dell'app e da MediaCodec (vedi CameraPlayer): MediaPlayer manderebbe la "
                + "connessione fuori dal Wi-Fi; i suoni si fanno con Beeper.");
        } else if (token.is("bindProcessToNetwork") && !s.name().equals(BIND_OK)) {
            error(s.path, token.line, "bindProcessToNetwork fuori da " + BIND_OK,
                "lega la singola connessione con Link (network.openConnection, socketFactory) "
                + "invece di tutto il processo.");
        } else if (token.is("abortCaptures")) {
            error(s.path, token.line, "abortCaptures non ammesso", "chiudi la sessione con "
                + "close(), come fa LensJob: abortCaptures blocca diversi telefoni.");
        } else if (token.is("System") && at(t, i + 1).is(".") && at(t, i + 2).is("exit")) {
            error(s.path, token.line, "System.exit nell'app", "chiudi la pagina con finish() "
                + "o fermati con return: Android decide quando chiudere il processo.");
        } else if ((token.is("stop") || token.is("suspend")) && at(t, i - 1).is(".")
            && at(t, i + 1).is("(") && isThread(t, i - 2, threads)) {
            error(s.path, token.line, "Thread." + token.text + "() non ammesso",
                "chiedi al thread di fermarsi con interrupt() o con un campo volatile che il "
                + "thread controlla, e chiudi i suoi socket.");
        } else if (secret && isLogging(t, i)) {
            error(s.path, token.line, "registro in " + s.name() + ", che maneggia password",
                "togli la riga: qui niente Log, System.out o printStackTrace, così nessuna "
                + "password o indirizzo con credenziali finisce nel registro del telefono.");
        } else if (token.kind == Token.STRING) {
            checkLiteral(s, token);
        }
    }

    private static boolean isLogging(List<Token> t, int i) {
        Token token = t.get(i);
        if (token.is("printStackTrace")) {
            return true;
        }
        if (!at(t, i + 1).is(".")) {
            return false;
        }
        return token.is("Log") || token.is("System") && (at(t, i + 2).is("out")
            || at(t, i + 2).is("err"));
    }

    private static boolean isThread(List<Token> t, int i, Set<String> threads) {
        Token target = at(t, i);
        if (target.is(")") && at(t, i - 1).is("(") && at(t, i - 2).is("currentThread")) {
            return true;
        }
        return target.isWord() && threads.contains(target.text) && !at(t, i - 1).is(".");
    }

    private static void checkLiteral(Source s, Token token) {
        Matcher address = ADDRESS.matcher(token.text);
        while (address.find()) {
            boolean allowed = false;
            for (String prefix : URL_OK) {
                allowed = allowed || token.text.startsWith(prefix, address.start());
            }
            if (!allowed) {
                error(s.path, token.line, "indirizzo di Internet " + address.group()
                    + " nel codice", "l'app parla solo con i dispositivi della rete locale: "
                    + "togli l'indirizzo. Se è solo il nome di un formato XML che non si "
                    + "contatta mai, aggiungilo a URL_OK in " + ME + ".");
            }
        }
        Matcher action = WRITING_ACTION.matcher(token.text);
        if (action.find()) {
            error(s.path, token.line, "domanda " + action.group(2) + " che cambia o rivela un "
                + "apparecchio altrui", "l'app legge e basta: usa solo le domande di lettura "
                + "già presenti in Gateway e Onvif.");
        }
        if (s.name().equals("Gateway.java") && token.text.matches("Get[A-Z][A-Za-z]+")
            && !Arrays.asList(GATEWAY_ACTIONS).contains(token.text)) {
            error(s.path, token.line, "domanda al router " + token.text + " non prevista",
                "le domande al router sono solo " + String.join(", ", GATEWAY_ACTIONS)
                + ". Una nuova va controllata sulle specifiche UPnP: deve solo leggere.");
        }
    }

    // ---------------------------------------------------------------- manifest e Gradle

    private static void checkManifest() throws IOException {
        String xml = read(MANIFEST);
        Set<String> wanted = new LinkedHashSet<String>(Arrays.asList(PERMISSIONS));
        Matcher permission = Pattern.compile(
            "<uses-permission[^>]*android:name=\"([^\"]+)\"").matcher(xml);
        while (permission.find()) {
            String name = permission.group(1);
            if (!wanted.remove(name)) {
                error(MANIFEST, lineOf(xml, permission.start()), "permesso " + name
                    + " non previsto", "toglilo. Se serve davvero, spiegalo nel commento sopra, "
                    + "nelle tabelle Permissions del " + README + " e Permessi del " + README_IT
                    + " e aggiungilo a PERMISSIONS in "
                    + ME + ".");
            }
        }
        for (String name : wanted) {
            error(MANIFEST, 1, "manca il permesso " + name, "rimettilo, oppure toglilo da "
                + "PERMISSIONS in " + ME + " e dalle tabelle Permissions del " + README
                + " e Permessi del " + README_IT + ".");
        }
        Matcher application = Pattern.compile("<application\\b[^>]*>").matcher(xml);
        boolean found = application.find();
        if (!found || !application.group().contains("android:allowBackup=\"false\"")) {
            int line = 1;
            if (found) {
                line = lineOf(xml, application.start());
            }
            error(MANIFEST, line, "manca android:allowBackup=\"false\" in <application>",
                "rimettilo: censimento e password non devono finire nei backup.");
        }
        Matcher component = Pattern.compile(
            "<(activity|service|receiver|provider)\\b([^>]*?)(/?)>").matcher(xml);
        while (component.find()) {
            checkComponent(xml, component);
        }
    }

    private static void checkComponent(String xml, Matcher component) {
        String attributes = component.group(2);
        int line = lineOf(xml, component.start());
        Matcher name = Pattern.compile("android:name=\"([^\"]+)\"").matcher(attributes);
        String shown = component.group(1);
        if (name.find()) {
            shown = name.group(1);
        }
        boolean filters = false;
        if (component.group(3).isEmpty()) {
            int close = xml.indexOf("</" + component.group(1) + ">", component.end());
            filters = close > 0 && xml.substring(component.end(), close).contains("<intent-filter");
        }
        if (!attributes.contains("android:exported=")) {
            error(MANIFEST, line, shown + " senza android:exported",
                "scrivi android:exported=\"false\": senza, con un intent-filter, Android lo "
                + "aprirebbe a tutte le app.");
        } else if (attributes.contains("android:exported=\"true\"")
            && !Arrays.asList(EXPORTED).contains(shown)) {
            error(MANIFEST, line, shown + " esportato: altre app possono aprirlo",
                "metti android:exported=\"false\". Solo se un'altra app deve davvero aprirlo, "
                + "spiega il perché nel commento sopra e aggiungi il nome a EXPORTED in " + ME
                + ".");
        }
        if (filters && attributes.contains("android:exported=\"false\"")
            && Arrays.asList(EXPORTED).contains(shown)) {
            error(MANIFEST, line, shown + " deve essere esportato",
                "rimetti android:exported=\"true\": senza, il sistema non può aprirlo.");
        }
    }

    private static void checkGradle() throws IOException {
        String gradle = read(GRADLE);
        expect(gradle, "minSdk", "26", "Android 8 è il più vecchio che l'app regge");
        expect(gradle, "targetSdk", "29",
            "da 30 in poi Android nasconde i MAC dei vicini (vedi " + DEV + ")");
        expect(gradle, "compileSdk", "35", "si compila con le API di Android 15");
        for (String path : new String[] {GRADLE, "build.gradle"}) {
            List<String> lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).trim().matches("(dependencies\\b|implementation|api|kapt|"
                    + "compileOnly|runtimeOnly)\\b.*")) {
                    error(path, i + 1, "dipendenza nel build dell'app", "l'app usa solo il "
                        + "framework Android e il JDK: togli la dipendenza e scrivi il codice "
                        + "che serve, piccolo, dentro l'app.");
                }
            }
        }
        if (Files.isDirectory(Paths.get(RES, "layout"))) {
            error(RES + "/layout", 1, "layout XML non ammessi", "costruisci la pagina nel "
                + "codice con Ui, come le altre, e togli la cartella.");
        }
    }

    private static void expect(String gradle, String name, String value, String why)
            throws IOException {
        Matcher m = Pattern.compile("\\b" + name + "\\s+(\\d+)").matcher(gradle);
        if (!m.find()) {
            error(GRADLE, 1, "manca " + name, "rimetti " + name + " " + value + ": " + why + ".");
        } else if (!m.group(1).equals(value)) {
            error(GRADLE, lineOf(gradle, m.start()), name + " " + m.group(1) + " invece di "
                + value, "rimetti " + name + " " + value + ": " + why + ".");
        }
    }

    /** Icone: disegni vettoriali 24x24, tratto 1.8 con estremi tondi, come ic_lens. */
    private static void checkIcons() throws IOException {
        for (Path file : list(Paths.get(RES, "drawable"), ".xml")) {
            String xml = read(file.toString());
            if (!xml.contains("<vector")) {
                continue;
            }
            String remedy = "copia l'intestazione e gli attributi di tratto da "
                + "res/drawable/ic_lens.xml.";
            if (!xml.contains("android:width=\"24dp\"") || !xml.contains("android:height=\"24dp\"")
                || !xml.contains("android:viewportWidth=\"24\"")) {
                error(file.toString(), 1, "icona non 24x24", remedy);
            }
            Matcher stroke = Pattern.compile("android:strokeWidth=\"([^\"]+)\"").matcher(xml);
            while (stroke.find()) {
                if (!stroke.group(1).equals("1.8")) {
                    error(file.toString(), lineOf(xml, stroke.start()), "tratto "
                        + stroke.group(1) + " invece di 1.8", remedy);
                }
            }
            Matcher cap = Pattern.compile("android:strokeLineCap=\"([^\"]+)\"").matcher(xml);
            while (cap.find()) {
                if (!cap.group(1).equals("round")) {
                    error(file.toString(), lineOf(xml, cap.start()), "estremi del tratto «"
                        + cap.group(1) + "» invece di «round»", remedy);
                }
            }
        }
    }

    // ---------------------------------------------------------------- sagoma di R

    /**
     * La sagoma R.java di test/stubs deve avere le stesse risorse dell'app: con una in meno javac
     * rifiuta il codice su PC, con una in più il codice potrebbe usare una risorsa che non c'è.
     */
    private static void checkStubR() throws IOException {
        Map<String, Set<String>> wanted = new LinkedHashMap<String, Set<String>>();
        wanted.put("color", namesIn(RES + "/values", "<color\\s+name=\"([^\"]+)\""));
        wanted.put("drawable", fileNames(Paths.get(RES, "drawable")));
        wanted.put("mipmap", mipmaps());
        wanted.put("string", new TreeSet<String>(strings(IT).keySet()));
        wanted.put("style", namesIn(RES + "/values", "<style\\s+name=\"([^\"]+)\""));
        List<String> lines = Files.readAllLines(Paths.get(STUB_R), StandardCharsets.UTF_8);
        Pattern section = Pattern.compile("\\s*public static final class (\\w+) \\{");
        Pattern entry = Pattern.compile("\\s*public static final int (\\w+) = (\\d+);");
        int free = 0;
        Map<String, List<String>> names = new LinkedHashMap<String, List<String>>();
        Map<String, List<Integer>> rows = new LinkedHashMap<String, List<Integer>>();
        String current = "";
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = section.matcher(lines.get(i));
            Matcher e = entry.matcher(lines.get(i));
            if (m.matches()) {
                current = m.group(1);
                names.put(current, new ArrayList<String>());
                rows.put(current, new ArrayList<Integer>());
                rows.get(current).add(i + 1);
            } else if (e.matches() && names.containsKey(current)) {
                names.get(current).add(e.group(1));
                rows.get(current).add(i + 1);
                free = Math.max(free, Integer.parseInt(e.group(2)) + 1);
            }
        }
        for (Map.Entry<String, Set<String>> kind : wanted.entrySet()) {
            String type = kind.getKey();
            List<String> have = names.get(type);
            if (have == null) {
                error(STUB_R, 4, "manca la classe R." + type, "aggiungi dentro R la riga "
                    + "«    public static final class " + type + " {», poi una riga per risorsa "
                    + "e «    }».");
                continue;
            }
            for (String name : kind.getValue()) {
                if (!have.contains(name)) {
                    error(STUB_R, rowFor(have, rows.get(type), name), "manca R." + type + "."
                        + name, "aggiungi in questa riga, dentro la classe " + type + ", «"
                        + "        public static final int " + name + " = " + free + ";».");
                    free = free + 1;
                }
            }
            for (int i = 0; i < have.size(); i++) {
                if (!kind.getValue().contains(have.get(i))) {
                    error(STUB_R, rows.get(type).get(i + 1), "R." + type + "." + have.get(i)
                        + " non esiste fra le risorse dell'app", "togli la riga.");
                }
            }
        }
    }

    /** Riga in cui va name per restare in ordine alfabetico; rows[0] è l'apertura della classe. */
    private static int rowFor(List<String> have, List<Integer> rows, String name) {
        for (int i = 0; i < have.size(); i++) {
            if (have.get(i).compareTo(name) > 0) {
                return rows.get(i + 1);
            }
        }
        return rows.get(rows.size() - 1) + 1;
    }

    private static Set<String> namesIn(String dir, String regex) throws IOException {
        Set<String> found = new TreeSet<String>();
        for (Path file : list(Paths.get(dir), ".xml")) {
            Matcher m = Pattern.compile(regex).matcher(read(file.toString()));
            while (m.find()) {
                found.add(m.group(1).replace('.', '_'));
            }
        }
        return found;
    }

    private static Set<String> fileNames(Path dir) throws IOException {
        Set<String> found = new TreeSet<String>();
        for (Path file : list(dir, ".xml")) {
            found.add(file.getFileName().toString().replace(".xml", ""));
        }
        return found;
    }

    private static Set<String> mipmaps() throws IOException {
        Set<String> found = new TreeSet<String>();
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(Paths.get(RES), "mipmap*")) {
            for (Path dir : dirs) {
                found.addAll(fileNames(dir));
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- documenti

    /** Ogni classe è descritta dove un nuovo arrivato la cerca, e i conti scritti tornano. */
    private static void checkDocs(List<Source> app) throws IOException {
        Set<String> engine = engineFiles(app);
        String map = read(MAP);
        String agents = read(AGENTS);
        int from = agents.indexOf("\n## 6.");
        int to = agents.indexOf("\n## ", from + 1);
        if (from < 0 || to < 0) {
            error(AGENTS, 1, "non trovo la sezione «## 6. Dove stanno le cose»",
                "rimetti il titolo com'era: la tabella delle classi sta lì.");
            from = 0;
            to = 0;
        }
        String table = agents.substring(from, to);
        String readme = read(DEV);
        String engineList = readmeBullet(readme, "**senza Android**");
        String androidList = readmeBullet(readme, "**di collegamento ad Android**");
        for (Source s : app) {
            String name = "`" + s.name().replace(".java", "") + "`";
            boolean isEngine = engine.contains(s.name());
            if (!map.contains(name)) {
                String mark = "";
                if (isEngine) {
                    mark = " **M**";
                }
                error(MAP, lineWith(MAP, "## Classi per area"), name + " non è descritta",
                    "aggiungi nella sua area una riga «- " + name + mark + ": che cosa fa. Da "
                    + "chi è usata.»");
            }
            if (!table.contains(name)) {
                error(AGENTS, lineWith(AGENTS, "## 6."), name + " manca nella tabella",
                    "aggiungila nella colonna «File principali» della riga della sua area.");
            }
            String bullet = androidList;
            String which = "**di collegamento ad Android**";
            if (isEngine) {
                bullet = engineList;
                which = "**senza Android**";
            }
            if (!bullet.contains(name)) {
                error(DEV, lineWith(DEV, "file sorgente."), name + " manca nell'elenco dei "
                    + "file sorgente", "aggiungila alla voce " + which + ", con due parole su "
                    + "che cosa fa, e aggiorna i numeri scritti in lettere.");
            }
        }
        int total = app.size();
        checkCount(readme, "^- (\\S+) file sorgente", total, "file sorgente");
        checkCount(readme, "^  - (\\S+) \\*\\*senza Android\\*\\*", engine.size(),
            "**senza Android**");
        checkCount(readme, "^  - (\\S+) \\*\\*di collegamento ad Android\\*\\*",
            total - engine.size(), "**di collegamento ad Android**");
        Matcher classes = Pattern.compile("(\\d+) classi in un solo pacchetto").matcher(map);
        if (classes.find() && Integer.parseInt(classes.group(1)) != total) {
            error(MAP, lineOf(map, classes.start()), classes.group(1) + " classi, ma sono "
                + total, "scrivi «" + total + " classi in un solo pacchetto».");
        }
    }

    /** La voce dell'elenco di docs/sviluppo.md che contiene marker, fino alla successiva. */
    private static String readmeBullet(String readme, String marker) {
        int start = readme.indexOf(marker);
        if (start < 0) {
            return "";
        }
        int end = readme.indexOf("\n  - ", start);
        int blank = readme.indexOf("\n\n", start);
        if (end < 0 || (blank >= 0 && blank < end)) {
            end = blank;
        }
        if (end < 0) {
            end = readme.length();
        }
        return readme.substring(start, end);
    }

    private static void checkCount(String readme, String regex, int count, String what)
            throws IOException {
        Matcher m = Pattern.compile(regex, Pattern.MULTILINE).matcher(readme);
        String right = italian(count);
        String shown = right.substring(0, 1).toUpperCase(Locale.ROOT) + right.substring(1);
        if (!m.find()) {
            error(DEV, lineWith(DEV, "## Scelte tecniche"), "manca la riga «" + shown + " "
                + what + "»", "rimettila nell'elenco dei file sorgente.");
        } else if (!m.group(1).toLowerCase(Locale.ROOT).equals(right)) {
            error(DEV, lineOf(readme, m.start()), "«" + m.group(1) + " " + what + "», ma "
                + "sono " + count, "scrivi «" + shown + "» al posto di «" + m.group(1) + "».");
        }
    }

    /** Un numero da 1 a 199 scritto in lettere, come «sessantaquattro» o «ventitré». */
    static String italian(int n) {
        String[] small = {"", "uno", "due", "tre", "quattro", "cinque", "sei", "sette", "otto",
            "nove", "dieci", "undici", "dodici", "tredici", "quattordici", "quindici", "sedici",
            "diciassette", "diciotto", "diciannove"};
        String[] tens = {"", "", "venti", "trenta", "quaranta", "cinquanta", "sessanta",
            "settanta", "ottanta", "novanta"};
        String hundred = "";
        int rest = n;
        if (rest >= 100) {
            hundred = "cento";
            rest = rest - 100;
        }
        if (rest < 20) {
            return hundred + small[rest];
        }
        String ten = tens[rest / 10];
        int unit = rest % 10;
        if (unit == 1 || unit == 8) {
            ten = ten.substring(0, ten.length() - 1);
        }
        String last = small[unit];
        if (unit == 3) {
            last = "tré";
        }
        return hundred + ten + last;
    }

    // ---------------------------------------------------------------- documenti pubblici

    /**
     * Le due pagine d'ingresso dicono le stesse cose: stesso numero di sezioni, e i permessi
     * spiegati in una tabella con le stesse righe.
     */
    private static void checkReadmes() throws IOException {
        if (!Files.isRegularFile(Paths.get(README_IT))) {
            error(README_IT, 1, "manca la pagina in italiano", "il " + README + " in inglese e il "
                + README_IT + " in italiano vanno sempre insieme.");
            return;
        }
        String en = read(README);
        String it = read(README_IT);
        int enSections = sections(en);
        int itSections = sections(it);
        if (enSections != itSections) {
            error(README_IT, 1, enSections + " sezioni «## » in " + README + ", " + itSections
                + " qui", "le due pagine hanno le stesse sezioni nello stesso ordine: un testo per "
                + "chi legge cambia sempre nelle due lingue.");
        }
        int enRows = permissionRows(README, en, "## Permissions");
        int itRows = permissionRows(README_IT, it, "## Permessi");
        if (enRows > 0 && itRows > 0 && enRows != itRows) {
            error(README_IT, lineWith(README_IT, "## Permessi"), "la tabella dei permessi ha "
                + itRows + " righe, quella di " + README + " " + enRows, "i permessi sono gli "
                + "stessi: la tabella ha le stesse righe nelle due lingue.");
        }
    }

    /** Titoli «## » fuori dai blocchi di codice. */
    private static int sections(String text) {
        int count = 0;
        boolean code = false;
        for (String line : text.split("\n")) {
            if (line.startsWith("```")) {
                code = !code;
            } else if (!code && line.startsWith("## ")) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Righe della tabella sotto il titolo heading, senza intestazione; 0 con un errore. */
    private static int permissionRows(String path, String text, String heading)
            throws IOException {
        int from = text.indexOf("\n" + heading + "\n");
        if (from < 0) {
            error(path, 1, "manca la sezione «" + heading + "»", "rimettila, con la tabella che "
                + "spiega ogni permesso: chi installa l'app deve sapere perché lo chiede.");
            return 0;
        }
        int to = text.indexOf("\n## ", from + 1);
        if (to < 0) {
            to = text.length();
        }
        int rows = 0;
        for (String line : text.substring(from, to).split("\n")) {
            if (line.startsWith("|") && !line.matches("\\|[-| :]+\\|")) {
                rows = rows + 1;
            }
        }
        if (rows < 2) {
            error(path, lineWith(path, heading), "nella sezione «" + heading + "» non c'è la "
                + "tabella dei permessi", "rimettila: una riga per permesso, con il perché.");
            return 0;
        }
        return rows - 1;
    }

    /** Ogni collegamento relativo di un file .md porta a un file che c'è. */
    private static void checkLinks(Path dir) throws IOException {
        Pattern link = Pattern.compile("\\]\\(([^)\\s]+)\\)");
        for (Path file : markdown(dir)) {
            String name = file.normalize().toString();
            String text = read(file.toString());
            boolean code = false;
            String[] lines = text.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].startsWith("```")) {
                    code = !code;
                    continue;
                }
                Matcher m = link.matcher(lines[i]);
                while (!code && m.find()) {
                    String target = m.group(1);
                    int hash = target.indexOf('#');
                    if (hash >= 0) {
                        target = target.substring(0, hash);
                    }
                    if (target.isEmpty() || target.matches("[a-z]+:.*")) {
                        continue;
                    }
                    Path resolved = file.getParent().resolve(target).normalize();
                    if (!Files.exists(resolved)) {
                        error(name, i + 1, "il collegamento «" + m.group(1) + "» porta a un file "
                            + "che non c'è", "correggi il percorso, relativo alla cartella di "
                            + "questo file, o togli il collegamento.");
                    }
                }
            }
        }
    }

    /** I file .md del progetto, senza ciò che git non conserva (build, cache) e .git. */
    private static List<Path> markdown(Path dir) throws IOException {
        List<Path> found = new ArrayList<Path>();
        List<String> skip = Arrays.asList(".git", "build", ".gradle", ".idea");
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (Files.isDirectory(entry) && !skip.contains(name)) {
                    found.addAll(markdown(entry));
                } else if (name.endsWith(".md")) {
                    found.add(entry);
                }
            }
        }
        Collections.sort(found);
        return found;
    }

    // ---------------------------------------------------------------- esito

    private static void report() {
        Collections.sort(problems, new Comparator<Problem>() {
            @Override
            public int compare(Problem a, Problem b) {
                if (a.warning != b.warning) {
                    return Boolean.compare(a.warning, b.warning);
                }
                if (!a.path.equals(b.path)) {
                    return a.path.compareTo(b.path);
                }
                return Integer.compare(a.line, b.line);
            }
        });
        int errors = 0;
        int warnings = 0;
        Set<String> shown = new HashSet<String>();
        for (Problem p : problems) {
            String line = p.path + ":" + p.line + ": " + p.what;
            if (!shown.add(line)) {
                continue;
            }
            String kind = "";
            if (p.warning) {
                kind = "avviso: ";
                warnings = warnings + 1;
            } else {
                errors = errors + 1;
            }
            System.out.println(p.path + ":" + p.line + ": " + kind + p.what + ". Come si rimedia: "
                + p.remedy);
        }
        if (errors > 0) {
            System.out.println("Controlli: " + errors + " errori, " + warnings + " avvisi.");
            System.exit(1);
        }
        System.out.println("Controlli superati (" + warnings + " avvisi).");
    }

    private static void error(String path, int line, String what, String remedy) {
        problems.add(new Problem(path, line, what, remedy, false));
    }

    private static void warning(String path, int line, String what, String remedy) {
        problems.add(new Problem(path, line, what, remedy, true));
    }

    // ---------------------------------------------------------------- file

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    /** Riga in cui compare per la prima volta needle, oppure 1. */
    private static int lineWith(String path, String needle) throws IOException {
        String text = read(path);
        return lineOf(text, Math.max(0, text.indexOf(needle)));
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line = line + 1;
            }
        }
        return line;
    }

    /** File che finiscono con suffix in dir e nelle sottocartelle, in ordine; test/stubs no. */
    private static List<Path> list(Path dir, String suffix) throws IOException {
        List<Path> found = new ArrayList<Path>();
        if (!Files.isDirectory(dir) || dir.equals(Paths.get("test", "stubs"))) {
            return found;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            for (Path entry : entries) {
                if (Files.isDirectory(entry)) {
                    found.addAll(list(entry, suffix));
                } else if (entry.getFileName().toString().endsWith(suffix)) {
                    found.add(entry);
                }
            }
        }
        Collections.sort(found);
        return found;
    }

    private static List<Source> sources(Path dir) throws IOException {
        List<Source> found = new ArrayList<Source>();
        for (Path file : list(dir, ".java")) {
            found.add(new Source(file.toString(), read(file.toString())));
        }
        return found;
    }

    private static Token at(List<Token> tokens, int i) {
        if (i < 0 || i >= tokens.size()) {
            return Token.NONE;
        }
        return tokens.get(i);
    }

    // ---------------------------------------------------------------- tipi

    private static final class Problem {
        final String path;
        final int line;
        final String what;
        final String remedy;
        final boolean warning;

        Problem(String path, int line, String what, String remedy, boolean warning) {
            this.path = path;
            this.line = line;
            this.what = what;
            this.remedy = remedy;
            this.warning = warning;
        }
    }

    private static final class Text {
        final String name;
        final String value;
        final int line;

        Text(String name, String value, int line) {
            this.name = name;
            this.value = value;
            this.line = line;
        }
    }

    private static final class Token {
        static final char WORD = 'w';
        static final char NUMBER = 'n';
        static final char STRING = 's';
        static final char CHAR = 'c';
        static final char TEXT_BLOCK = 't';
        static final char SYMBOL = 'o';
        static final char COMMENT = 'k';
        static final Token NONE = new Token(SYMBOL, "", 0);

        final char kind;
        final String text;
        final int line;

        Token(char kind, String text, int line) {
            this.kind = kind;
            this.text = text;
            this.line = line;
        }

        /** Vero per una parola o un simbolo uguale a text; mai per stringhe e commenti. */
        boolean is(String text) {
            return (kind == WORD || kind == SYMBOL) && this.text.equals(text);
        }

        boolean isWord() {
            return kind == WORD;
        }
    }

    /**
     * Un file Java diviso in parole, numeri, stringhe e simboli, con i commenti a parte. Basta
     * per le regole di stile: non serve capire la grammatica, solo non confondere il codice
     * con ciò che sta nei commenti e nelle stringhe.
     */
    private static final class Source {
        private static final String[] SYMBOLS = {
            ">>>=", "<<=", "...", "->", "::", "++", "--", "&&", "||", "==", "!=", "<=", ">=",
            "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<"
        };

        final String path;
        final List<String> lines;
        final List<Token> tokens = new ArrayList<Token>();
        final List<Token> comments = new ArrayList<Token>();
        private final String code;
        private int pos = 0;
        private int line = 1;

        Source(String path, String code) {
            this.path = path;
            this.code = code;
            this.lines = Arrays.asList(code.split("\r?\n", -1));
            while (pos < code.length()) {
                next();
            }
        }

        String name() {
            return Paths.get(path).getFileName().toString();
        }

        private void next() {
            char c = code.charAt(pos);
            int start = line;
            if (c == '\n') {
                line = line + 1;
                pos = pos + 1;
            } else if (Character.isWhitespace(c)) {
                pos = pos + 1;
            } else if (code.startsWith("//", pos)) {
                int end = code.indexOf('\n', pos);
                if (end < 0) {
                    end = code.length();
                }
                comments.add(new Token(Token.COMMENT, code.substring(pos, end), start));
                pos = end;
            } else if (code.startsWith("/*", pos)) {
                comments.add(new Token(Token.COMMENT, until("*/", pos + 2), start));
            } else if (code.startsWith("\"\"\"", pos)) {
                tokens.add(new Token(Token.TEXT_BLOCK, until("\"\"\"", pos + 3), start));
            } else if (c == '"' || c == '\'') {
                tokens.add(new Token(kindOf(c), quoted(c), start));
            } else if (Character.isJavaIdentifierStart(c)) {
                int end = pos;
                while (end < code.length() && Character.isJavaIdentifierPart(code.charAt(end))) {
                    end = end + 1;
                }
                tokens.add(new Token(Token.WORD, code.substring(pos, end), start));
                pos = end;
            } else if (Character.isDigit(c)
                || (c == '.' && pos + 1 < code.length()
                && Character.isDigit(code.charAt(pos + 1)))) {
                tokens.add(new Token(Token.NUMBER, number(), start));
            } else {
                String symbol = String.valueOf(c);
                for (String candidate : SYMBOLS) {
                    if (code.startsWith(candidate, pos)) {
                        symbol = candidate;
                        break;
                    }
                }
                tokens.add(new Token(Token.SYMBOL, symbol, start));
                pos = pos + symbol.length();
            }
        }

        private static char kindOf(char quote) {
            if (quote == '"') {
                return Token.STRING;
            }
            return Token.CHAR;
        }

        /** Testo fino a end escluso, contando le righe; pos va dopo end. */
        private String until(String end, int from) {
            int stop = code.indexOf(end, from);
            if (stop < 0) {
                stop = code.length();
            }
            String text = code.substring(from, stop);
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) == '\n') {
                    line = line + 1;
                }
            }
            pos = Math.min(code.length(), stop + end.length());
            return text;
        }

        /** Contenuto di una stringa o di un carattere, con le sequenze \ lasciate com'erano. */
        private String quoted(char quote) {
            int end = pos + 1;
            while (end < code.length() && code.charAt(end) != quote && code.charAt(end) != '\n') {
                if (code.charAt(end) == '\\') {
                    end = end + 1;
                }
                end = end + 1;
            }
            String text = code.substring(pos + 1, Math.min(end, code.length()));
            pos = Math.min(code.length(), end + 1);
            return text;
        }

        private String number() {
            int end = pos;
            while (end < code.length()) {
                char c = code.charAt(end);
                char before = code.charAt(Math.max(pos, end - 1));
                boolean exponent = (c == '+' || c == '-') && (before == 'e' || before == 'E')
                    && !code.startsWith("0x", pos) && !code.startsWith("0X", pos);
                if (!Character.isLetterOrDigit(c) && c != '_' && c != '.' && !exponent) {
                    break;
                }
                end = end + 1;
            }
            String text = code.substring(pos, end);
            pos = end;
            return text;
        }
    }
}
