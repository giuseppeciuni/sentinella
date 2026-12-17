package com.ciunix.sentinella;

/**
 * Collaudo su PC dei passi per bloccare un apparecchio dal router: la marca si riconosce da ciò
 * che l'app sa davvero di un router, l'operatore vince su chi lo fabbrica e nel dubbio restano i
 * passi generali. Le parole dei menu vengono dalle pagine dei produttori: qui non si provano.
 * Uso: java -cp OUT com.ciunix.sentinella.RouterStepsTest
 */
public class RouterStepsTest {

    // Marca attesa, indizi come li raccoglie lo scanner, se ha passi suoi per sospendere e bloccare
    private static final String[][] ROUTERS = {
        {"FRITZ!Box", "fritz.box\nAvm (Fritz!)", "sì", "sì"},
        {"Vodafone Station", "Vodafone Power Station\nSercomm", "sì", "sì"},
        {"TIM HUB", "TIM HUB+\nZTE", "sì", "sì"},
        {"Fastweb NeXXt", "Fastweb NeXXt", "no", "sì"},
        {"Fastweb NeXXt One", "Fastweb NeXXt One", "no", "no"},
        {"FASTGate", "myfastgate\nAskey", "no", "no"},
        {"Fastweb", "Fastweb\nTechnicolor", "no", "no"},
        {"Sky Wifi Hub", "Sky Wifi Hub\nSercomm", "sì", "sì"},
        {"WINDTRE", "WINDTRE HUB\nZyxel", "sì", "sì"},
        {"WINDTRE", "WINDTRE\nTP-Link", "sì", "sì"},
        {"WINDTRE", "Wind Tre\nZTE", "no", "no"},
        {"iliadbox", "iliadbox Server\nFreebox", "no", "no"},
        {"Freebox", "Freebox Server\nFreebox", "sì", "sì"},
        {"TP-Link Deco", "Deco X50\nTP-Link", "sì", "sì"},
        {"TP-Link", "Archer AX73\nTP-Link", "sì", "sì"},
        {"ASUS", "RT-AX58U\nAsus", "sì", "sì"},
        {"NETGEAR", "R7000\nNetgear", "sì", "sì"},
        {"D-Link", "AQUILA PRO AI M30\nD-Link", "sì", "sì"},
        {"D-Link", "DIR-850L\nD-Link", "sì", "sì"},
        {"Linksys", "Linksys Smart Wi-Fi Router", "sì", "sì"},
        {"Zyxel", "VMG8825-T50K\nZyxel", "sì", "sì"},
        {"HUAWEI", "HUAWEI WiFi AX3\nHuawei", "sì", "sì"},
        {"Xiaomi", "Mi Router 4A\nXiaomi", "no", "sì"},
        {"Google Nest Wifi", "Google Nest", "sì", "sì"},
        {"eero", "Gateway\neero", "sì", "sì"},
        {"UniFi", "UniFi Dream Machine\nUbiquiti", "no", "no"},
        {"MikroTik", "RouterOS\nMikroTik", "sì", "no"},
        {"ZTE", "ZXHN H388X\nZTE", "no", "no"},
        {"OpenWrt", "OpenWrt - LuCI", "sì", "sì"}
    };

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testBrands();
        testOperatorWins();
        testUnsure();
        testHostile();
        testDevice();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    private static void testBrands() {
        for (String[] router : ROUTERS) {
            checkRouter(router, RouterSteps.Aim.PAUSE, router[2]);
            checkRouter(router, RouterSteps.Aim.BLOCK, router[3]);
        }
    }

    /** La marca è giusta, i passi sono suoi solo se li spiega, e le due lingue vanno insieme. */
    private static void checkRouter(String[] router, RouterSteps.Aim aim, String own) {
        String name = router[1].replace('\n', ' ') + " " + aim;
        RouterSteps italian = RouterSteps.of(router[1], aim, Lang.IT);
        RouterSteps english = RouterSteps.of(router[1], aim, Lang.EN);
        check(name + ": marca", router[0], italian.maker);
        check(name + ": passi suoi", own.equals("sì"), !italian.general);
        check(name + ": stessi passi nelle due lingue", italian.steps.size() + " " + italian.app,
            english.steps.size() + " " + english.app);
        check(name + ": forma dei passi", "", faults(italian) + faults(english));
    }

    /** Da due a cinque passi brevi e finiti, e mai una password; vuoto se va tutto bene. */
    private static String faults(RouterSteps found) {
        StringBuilder faults = new StringBuilder();
        if (found.steps.size() < 2 || found.steps.size() > 5) {
            faults.append("numero di passi ").append(found.steps.size()).append("; ");
        }
        for (String step : found.steps) {
            // La password la sa chi gestisce il router: qui non se ne suggerisce mai una
            boolean hint = step.matches("(?i).*(admin|default|predefinit|1234).*");
            if (hint || step.length() > 90 || !step.endsWith(".")) {
                faults.append(step).append("; ");
            }
        }
        return faults.toString();
    }

    private static void testOperatorWins() {
        check("Una Vodafone Station fatta da Technicolor", "Vodafone Station",
            maker("Technicolor\nVodafone Station"));
        check("Un TIM HUB fatto da Huawei, anche se si dice router Huawei", "TIM HUB",
            maker("Huawei Router\nTIMHUB.homenet.telecomitalia.it"));
        check("Un router WINDTRE fatto da TP-Link", "WINDTRE", maker("TP-Link\nWINDTRE"));
        check("Un FRITZ!Box resta un FRITZ!Box anche da un operatore", "FRITZ!Box",
            maker("FRITZ!Box 7530\nWINDTRE"));
    }

    private static void testUnsure() {
        String general = RouterSteps.of((String) null, RouterSteps.Aim.BLOCK, Lang.IT).steps
            .toString();
        // Solo il produttore della scheda: potrebbe essere il modem di un operatore o un telefono
        String[] unsure = {
            "", "Home Gateway", "Huawei", "Technicolor", "Xiaomi", "Freebox", "Mi WiFi",
            "Rete di Tim\nHub", "OpenWRT router", "Art Deco Hotel", "Word Link"
        };
        for (String hints : unsure) {
            RouterSteps found = RouterSteps.of(hints, RouterSteps.Aim.BLOCK, Lang.IT);
            check("Nel dubbio passi generali: «" + hints.replace('\n', ' ') + "»",
                " true " + general, found.maker + " " + found.general + " " + found.steps);
        }
        NetworkScanner.Device none = null;
        check("Nessun router", "",
            RouterSteps.of(none, RouterSteps.Aim.PAUSE, Lang.EN).maker);
    }

    private static void testHostile() {
        StringBuilder text = new StringBuilder("\u0000\u001b[31m<script>\ud800 tim\u0007hub%s ");
        while (text.length() < 2000000) {
            text.append("zzz\r\n‮");
        }
        RouterSteps found = RouterSteps.of(text + "vodafone station", RouterSteps.Aim.PAUSE,
            Lang.IT);
        String shown = found.maker + found.app + found.steps;
        check("Un testo enorme si legge solo all'inizio", "TIM HUB", found.maker);
        check("Nulla di ciò che manda il router si mostra", "false",
            shown.contains("zzz") || shown.contains("script") || shown.contains("%s"));
    }

    /** Dal router vero e proprio, con i campi che riempie lo scanner. */
    private static void testDevice() {
        NetworkScanner.Device router = new NetworkScanner.Device("192.168.1.1");
        router.vendor = "Technicolor";
        check("Dal solo produttore non si capisce", "",
            RouterSteps.of(router, RouterSteps.Aim.BLOCK, Lang.IT).maker);
        router.fact(NetworkScanner.WEB, "Title", "Vodafone Station", "HTTP :80");
        check("Il titolo della pagina lo dice", "Vodafone Station",
            RouterSteps.of(router, RouterSteps.Aim.BLOCK, Lang.IT).maker);
    }

    private static String maker(String hints) {
        return RouterSteps.of(hints, RouterSteps.Aim.PAUSE, Lang.IT).maker;
    }
}
