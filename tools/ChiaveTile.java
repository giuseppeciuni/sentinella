import java.io.Console;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le chiavi dei Tile della persona, da scrivere in Sentinella per farli suonare da lì. La lancia la
 * persona sul suo computer, con il suo account Tile; l'app non lo fa, perché non parla mai con
 * nessun server:
 *
 *   java tools/ChiaveTile.java
 *
 * Chiede e-mail e password, entra nell'account come fa l'app Tile, e stampa nome e chiave di ogni
 * Tile. Non salva nulla; la password va solo ai server di Tile, su una connessione cifrata. Una
 * chiave fa suonare quel Tile a chiunque la abbia: va trattata come una password.
 *
 * L'interfaccia non è pubblica: è quella che usano pytile (bachya, licenza MIT), la libreria
 * dell'integrazione Tile di Home Assistant, e python-tile-ble (joostlek, MIT). Tile può cambiarla
 * quando vuole. Provato solo con un server finto, mai con un account vero.
 */
public class ChiaveTile {

    private static final String SERVER = "https://production.tile-api.com/api/v1/";
    // Come si presentano le due librerie qui sopra
    private static final String APP = "ios-tile-production";
    private static final String VERSION = "2.89.1.4774";
    private static final String AGENT = "Tile/4774 CFNetwork/1312 Darwin/21.0.0";
    /** Un'etichetta Tile da attaccare non suona, e il server risponde così. */
    private static final int NO_DETAILS = 412;

    private static final Pattern ID = Pattern.compile("\"tile_id\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern NAME =
        Pattern.compile("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern KEY = Pattern.compile("\"auth_key\"\\s*:\\s*\"([^\"]+)\"");

    private final String server;
    private final String me = UUID.randomUUID().toString();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager())
        .connectTimeout(Duration.ofSeconds(15)).build();

    private ChiaveTile(String server) {
        this.server = server;
    }

    private HttpResponse<String> ask(String method, String path, String form)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server + path))
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", AGENT)
            .header("tile_api_version", "1.0")
            .header("tile_app_id", APP)
            .header("tile_app_version", VERSION)
            .header("tile_client_uuid", me);
        if (form == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, HttpRequest.BodyPublishers.ofString(form));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String field(String name, String value) {
        return name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** Vero se è andata; altrimenti dice perché. */
    private static boolean isGood(HttpResponse<String> response, String step) {
        if (response.statusCode() / 100 == 2) {
            return true;
        }
        if (response.statusCode() == 401) {
            System.out.println("E-mail o password non sono quelle dell'account Tile.");
        } else {
            System.out.println(step + ": il server ha risposto " + response.statusCode() + ".");
        }
        return false;
    }

    private static String first(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "";
    }

    /** Il nome com'è davvero: nel JSON virgolette e accenti arrivano in codice. */
    private static String plain(String text) {
        StringBuilder out = new StringBuilder();
        for (int at = 0; at < text.length(); at++) {
            char one = text.charAt(at);
            if (one == '\\' && at + 1 < text.length()) {
                at = at + 1;
                one = text.charAt(at);
                if (one == 'u' && at + 4 < text.length()) {
                    one = (char) Integer.parseInt(text.substring(at + 1, at + 5), 16);
                    at = at + 4;
                }
            }
            out.append(one);
        }
        return out.toString();
    }

    private boolean run(String email, String password) throws IOException, InterruptedException {
        if (!isGood(ask("PUT", "clients/" + me, field("app_id", APP) + "&"
                + field("app_version", VERSION) + "&" + field("locale", "en-US")), "Inizio")) {
            return false;
        }
        if (!isGood(ask("POST", "clients/" + me + "/sessions", field("email", email) + "&"
                + field("password", password)), "Accesso")) {
            return false;
        }
        HttpResponse<String> states = ask("GET", "tiles/tile_states", null);
        if (!isGood(states, "Elenco")) {
            return false;
        }
        int found = 0;
        Matcher ids = ID.matcher(states.body());
        while (ids.find()) {
            HttpResponse<String> tile = ask("GET", "tiles/"
                + URLEncoder.encode(ids.group(1), StandardCharsets.UTF_8), null);
            if (tile.statusCode() != NO_DETAILS && isGood(tile, "Un Tile")) {
                String key = first(KEY, tile.body());
                if (key.isEmpty()) {
                    key = "nessuna chiave: non si fa suonare da qui";
                }
                System.out.println();
                System.out.println(plain(first(NAME, tile.body())));
                System.out.println("  " + key);
                found = found + 1;
            }
        }
        if (found == 0) {
            System.out.println("In questo account non c'è nessun Tile.");
        }
        return found > 0;
    }

    /** Un argomento, per provarlo: l'indirizzo di un server finto. */
    public static void main(String[] args) throws IOException, InterruptedException {
        Console console = System.console();
        if (console == null) {
            System.out.println("Avvialo da un terminale: deve chiederti e-mail e password.");
            System.exit(1);
        }
        String server = SERVER;
        if (args.length == 1) {
            server = args[0];
        }
        String email = console.readLine("E-mail dell'account Tile: ");
        char[] password = console.readPassword("Password (non si vede mentre la scrivi): ");
        if (email == null || password == null
                || !new ChiaveTile(server).run(email.trim(), new String(password))) {
            System.exit(1);
        }
        System.out.println();
        System.out.println("In Sentinella: scheda del Tile, «È mio: ho la sua chiave».");
    }
}
