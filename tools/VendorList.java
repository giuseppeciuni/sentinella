import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Prepara app/src/main/assets/vendors.txt, l'elenco dei produttori di schede di rete letto
 * dalla classe Vendors. Parte dall'elenco pubblico IEEE (MA-L, MA-M, MA-S) nella copia
 * distribuita da systemd, accorcia i nomi e segna che cosa produce di solito ogni marca.
 *
 * Uso, da riga di comando con un JDK 11 o successivo:
 *   curl -O https://raw.githubusercontent.com/systemd/systemd/main/hwdb.d/20-OUI.hwdb
 *   java tools/VendorList.java 20-OUI.hwdb app/src/main/assets/vendors.txt
 *
 * Riga prodotta: codice del tipo, nome, tabulazione, prefissi separati da uno spazio.
 * Codici: c telecamere, s apparecchi smart e loro moduli radio, w robot domestici, h audio,
 * v TV, t telefoni, k computer, p stampanti, g console, n archivi di rete, r router,
 * - se la marca fa un po' di tutto.
 */
public class VendorList {

    /** Parte del nome ufficiale (minuscola), nome da mostrare, codice. Vince la prima trovata. */
    private static final String[][] BRANDS = {
        // Videosorveglianza
        {"hikvision", "Hikvision", "c"}, {"zhejiang dahua", "Dahua", "c"},
        {"hangzhou huacheng network", "Imou (Dahua)", "c"}, {"reolink", "Reolink", "c"},
        {"ezviz", "Ezviz", "c"}, {"zhejiang uniview", "Uniview", "c"},
        {"axis communications", "Axis", "c"}, {"vivotek", "Vivotek", "c"},
        {"mobotix", "Mobotix", "c"}, {"hanwha vision", "Hanwha Vision", "c"},
        {"samsung techwin", "Samsung Techwin", "c"}, {"amcrest", "Amcrest", "c"},
        {"ring llc", "Ring", "c"}, {"arlo technology", "Arlo", "c"}, {"wyze labs", "Wyze", "c"},
        {"blink by amazon", "Blink", "c"}, {"tiandy", "Tiandy", "c"},
        {"verkada", "Verkada", "c"}, {"avigilon", "Avigilon", "c"},
        {"lorex technology", "Lorex", "c"}, {"swann communications", "Swann", "c"},
        {"geovision", "GeoVision", "c"}, {"acti corporation", "ACTi", "c"},
        {"milesight", "Milesight", "c"}, {"jovision", "Jovision", "c"},
        {"reecam", "Reecam", "c"}, {"sunell", "Sunell", "c"}, {"zmodo", "Zmodo", "c"},
        {"bosch security", "Bosch Security", "c"}, {"bosch sicherheit", "Bosch Security", "c"},
        {"flir systems", "Flir", "c"}, {"raysharp", "Raysharp", "c"},
        {"shanghai xiaoyi", "Yi (Xiaoyi)", "c"}, {"cctv", "", "c"}, {"surveillance", "", "c"},
        // Apparecchi smart, domotica e moduli radio che si trovano anche nelle mini telecamere
        {"espressif", "Espressif", "s"}, {"tuya smart", "Tuya", "s"}, {"shelly", "Shelly", "s"},
        {"high-flying electronics", "High-Flying", "s"},
        {"hi-flying electronics", "High-Flying", "s"},
        {"bouffalo lab", "Bouffalo Lab", "s"}, {"altobeam", "AltoBeam", "s"},
        {"ai-thinker", "Ai-Thinker", "s"}, {"winner microelectronics", "Winner Micro", "s"},
        {"broadlink", "BroadLink", "s"}, {"philips lighting", "Philips Hue", "s"},
        {"signify", "Philips Hue", "s"}, {"ikea of sweden", "Ikea", "s"},
        {"yeelink", "Yeelight", "s"},
        {"gosund", "Gosund", "s"}, {"meross", "Meross", "s"}, {"woan technology", "SwitchBot", "s"},
        {"lumi united", "Aqara", "s"}, {"shenzhen bilian", "LB-Link", "s"},
        {"fn-link", "Fn-Link", "s"},
        {"beken corporation", "Beken", "s"}, {"ogemray", "Ogemray", "s"},
        {"netatmo", "Netatmo", "s"},
        {"nest labs", "Google Nest", "s"}, {"tado gmbh", "tado", "s"},
        {"raspberry pi", "Raspberry Pi", "s"}, {"bticino", "BTicino", "s"},
        {"vimar spa", "Vimar", "s"},
        {"somfy", "Somfy", "s"}, {"comelit", "Comelit", "s"}, {"urmet", "Urmet", "s"},
        // Robot domestici: diversi modelli hanno una telecamera
        {"irobot corporation", "iRobot", "w"}, {"roborock", "Roborock", "w"},
        {"dreame technology", "Dreame", "w"}, {"dreame innovation", "Dreame", "w"},
        // Audio e assistenti vocali
        {"sonos, inc", "Sonos", "h"}, {"sonos inc", "Sonos", "h"},
        {"amazon technologies", "Amazon", "h"},
        {"amazon.com", "Amazon", "h"}, {"bose corporation", "Bose", "h"},
        {"bang & olufsen", "Bang & Olufsen", "h"}, {"sound united", "Denon / Marantz", "h"},
        {"yamaha corporation", "Yamaha", "h"}, {"harman international", "Harman", "h"},
        // TV
        {"roku, inc", "Roku", "v"}, {"vizio, inc", "Vizio", "v"}, {"tcl king", "TCL", "v"},
        {"hisense", "Hisense", "v"}, {"skyworth", "Skyworth", "v"},
        {"tp vision", "Philips TV", "v"},
        {"vestel", "Vestel", "v"},
        // Telefoni
        {"oppo mobile", "Oppo", "t"}, {"vivo mobile", "Vivo", "t"}, {"oneplus", "OnePlus", "t"},
        {"realme", "Realme", "t"}, {"motorola mobility", "Motorola", "t"},
        {"hmd global", "Nokia (HMD)", "t"},
        {"fairphone", "Fairphone", "t"}, {"nothing technology", "Nothing", "t"},
        {"tecno mobile", "Tecno", "t"},
        {"infinix", "Infinix", "t"}, {"huawei device", "Huawei", "t"},
        {"honor device", "Honor", "t"},
        // Computer
        {"intel corporate", "Intel", "k"}, {"intel corporation", "Intel", "k"},
        {"dell inc", "Dell", "k"},
        {"micro-star int", "MSI", "k"}, {"giga-byte", "Gigabyte", "k"},
        {"acer incorporated", "Acer", "k"},
        {"framework computer", "Framework", "k"},
        // Stampanti
        {"brother industries", "Brother", "p"}, {"seiko epson", "Epson", "p"},
        {"canon inc", "Canon", "p"},
        {"kyocera document", "Kyocera", "p"}, {"lexmark", "Lexmark", "p"}, {"xerox", "Xerox", "p"},
        {"ricoh company", "Ricoh", "p"}, {"konica minolta", "Konica Minolta", "p"},
        // Console
        {"nintendo", "Nintendo", "g"}, {"sony interactive", "PlayStation", "g"},
        {"sony computer ent", "PlayStation", "g"}, {"valve corporation", "Valve", "g"},
        // Archivi di rete
        {"synology", "Synology", "n"}, {"qnap systems", "Qnap", "n"}, {"asustor", "Asustor", "n"},
        {"western digital", "Western Digital", "n"},
        // Router e modem
        {"avm ", "Avm (Fritz!)", "r"}, {"netgear", "Netgear", "r"}, {"sagemcom", "Sagemcom", "r"},
        {"arcadyan", "Arcadyan", "r"}, {"zyxel", "Zyxel", "r"}, {"technicolor", "Technicolor", "r"},
        {"vantiva", "Technicolor", "r"}, {"fiberhome", "FiberHome", "r"},
        {"askey computer", "Askey", "r"},
        {"adb broadband", "ADB", "r"}, {"eero inc", "eero", "r"}, {"linksys", "Linksys", "r"},
        {"cisco", "Cisco", "r"}, {"ruckus", "Ruckus", "r"}, {"routerboard", "MikroTik", "r"},
        {"keenetic", "Keenetic", "r"}, {"commscope", "CommScope", "r"},
        {"arris group", "Arris", "r"},
        {"sky uk", "Sky", "r"}, {"aruba, a hewlett", "Aruba", "r"},
        // Marche che fanno di tutto: serve solo un nome leggibile
        {"apple, inc", "Apple", "-"}, {"samsung electro", "Samsung", "-"},
        {"google, inc", "Google", "-"},
        {"huawei technologies", "Huawei", "-"}, {"xiaomi", "Xiaomi", "-"},
        {"zte corporation", "ZTE", "-"},
        {"tp-link", "TP-Link", "-"}, {"d-link", "D-Link", "-"}, {"sercomm", "Sercomm", "-"},
        {"ubiquiti", "Ubiquiti", "-"}, {"asustek", "Asus", "-"}, {"lenovo", "Lenovo", "-"},
        {"hewlett packard enterprise", "HP Enterprise", "-"}, {"hewlett packard", "HP", "-"},
        {"hp inc", "HP", "-"}, {"microsoft", "Microsoft", "-"}, {"sony", "Sony", "-"},
        {"lg electronics", "LG", "-"}, {"lg innotek", "LG", "-"}, {"panasonic", "Panasonic", "-"},
        {"hon hai precision", "Foxconn (Hon Hai)", "-"}, {"azurewave", "AzureWave", "-"},
        {"ampak", "Ampak", "-"}, {"liteon", "Lite-On", "-"}, {"lite-on", "Lite-On", "-"},
        {"murata manufacturing", "Murata", "-"}, {"realtek", "Realtek", "-"},
        {"garmin international", "Garmin", "-"}, {"fitbit", "Fitbit", "-"},
        {"logitech", "Logitech", "-"},
        {"texas instruments", "Texas Instruments", "-"},
        {"silicon laboratories", "Silicon Labs", "-"},
        {"nokia", "Nokia", "-"}, {"philips", "Philips", "-"}, {"belkin", "Belkin", "-"}
    };

    // Forme societarie e parole che allungano il nome senza aiutare a capire chi è
    private static final Set<String> NOISE = new HashSet<String>(Arrays.asList(
        "co", "ltd", "inc", "corp", "corporation", "corporate", "company", "limited", "llc", "gmbh",
        "ag", "ab", "as", "a/s", "oy", "bv", "b.v", "nv", "sa", "s.a", "sas", "spa", "s.p.a", "srl",
        "s.r.l", "sl", "plc", "pte", "pty", "pvt", "kg", "kk", "ltda", "lda", "incorporated",
            "intl",
        "the", "&"));
    private static final Set<String> CITIES = new HashSet<String>(Arrays.asList(
        "shenzhen", "hangzhou", "beijing", "shanghai", "guangdong", "guangzhou", "dongguan",
        "zhejiang", "chengdu", "xiamen", "nanjing", "wuhan", "qingdao", "jiangsu", "sichuan",
        "hunan", "fujian", "ningbo", "suzhou", "zhuhai", "huizhou", "foshan"));
    private static final int MAX_NAME = 30;

    public static void main(String[] args) throws IOException {
        Map<String, List<String>> lines = new TreeMap<String, List<String>>();
        int prefixes = 0;
        try (BufferedReader reader = Files.newBufferedReader(Paths.get(args[0]),
                StandardCharsets.UTF_8)) {
            String prefix = "";
            String line = reader.readLine();
            while (line != null) {
                if (line.startsWith("OUI:") && line.endsWith("*")) {
                    prefix = line.substring(4, line.length() - 1);
                } else if (line.contains("ID_OUI_FROM_DATABASE=") && !prefix.isEmpty()) {
                    String label = label(line.substring(line.indexOf('=') + 1).trim());
                    if (label != null) {
                        if (!lines.containsKey(label)) {
                            lines.put(label, new ArrayList<String>());
                        }
                        lines.get(label).add(prefix);
                        prefixes = prefixes + 1;
                    }
                    prefix = "";
                }
                line = reader.readLine();
            }
        }
        try (Writer out = Files.newBufferedWriter(Paths.get(args[1]), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, List<String>> entry : lines.entrySet()) {
                out.write(entry.getKey() + "\t" + String.join(" ", entry.getValue()) + "\n");
            }
        }
        System.out.println(lines.size() + " nomi, " + prefixes + " prefissi");
    }

    /** Codice e nome leggibile, oppure null se l'assegnazione non dice chi è il produttore. */
    static String label(String official) {
        String lower = official.toLowerCase(Locale.ROOT);
        if (lower.equals("private") || lower.startsWith("ieee registration")) {
            return null;
        }
        for (String[] brand : BRANDS) {
            boolean starts = lower.startsWith(brand[0].trim())
                || lower.contains(" " + brand[0].trim())
                || lower.contains("(" + brand[0].trim());
            if (starts) {
                if (brand[1].isEmpty()) {
                    return brand[2] + shorten(official);
                }
                return brand[2] + brand[1];
            }
        }
        String name = shorten(official);
        if (name.isEmpty()) {
            return null;
        }
        return "-" + name;
    }

    /** Toglie forme societarie, parentesi e città iniziali; aggiusta le maiuscole. */
    static String shorten(String official) {
        String text = official.replace('，', ',').replaceAll("[\\(（][^\\)）]*[\\)）]", " ");
        text = text.replaceAll("[,;\"|\\t]", " ").trim();
        List<String> words = new ArrayList<String>();
        for (String word : text.split("\\s+")) {
            String bare = word.toLowerCase(Locale.ROOT).replaceAll("^\\.+|\\.+$", "");
            if (!bare.isEmpty() && !NOISE.contains(bare)) {
                words.add(word.replaceAll("\\.+$", ""));
            }
        }
        if (words.size() > 1 && CITIES.contains(words.get(0).toLowerCase(Locale.ROOT))) {
            words.remove(0);
        }
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            String shown = word;
            // Le parole tutte maiuscole e lunghe sono grida, non sigle
            if (word.length() > 4 && word.equals(word.toUpperCase(Locale.ROOT))) {
                shown = word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT);
            }
            if (out.length() + shown.length() + 1 > MAX_NAME) {
                break;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(shown);
        }
        return out.toString();
    }
}
