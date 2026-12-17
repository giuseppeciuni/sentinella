package com.ciunix.sentinella;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Dove si blocca un apparecchio, o gli si sospende Internet, nel router di ogni marca: i passi,
 * con le parole dei suoi menu. Li fa la persona, con la password del router: qui non si cambia
 * nulla.
 * Le parole fra virgolette vengono solo da pagine ufficiali di chi fa il router o di chi lo
 * fornisce. Nel dubbio valgono i passi generali: un menu sbagliato fa perdere più tempo.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class RouterSteps {

    /** Che cosa si vuole: fermare Internet per un po', oppure tenere fuori l'apparecchio. */
    public enum Aim { PAUSE, BLOCK }

    /**
     * Marche riconosciute e i loro segni: parole intere, una accanto all'altra; con il più devono
     * esserci entrambe, anche lontane. L'ordine conta: vince la prima trovata.
     */
    private enum Brand {
        // Un FRITZ!Box ha i suoi menu anche quando lo fornisce un operatore
        FRITZ("FRITZ!Box", "fritz box", "fritzbox", "avm", "fritz technology", "fritz gmbh"),
        // Gli operatori prima di chi fabbrica: i menu sono i loro, chiunque faccia il router
        VODAFONE("Vodafone Station", "vodafone station", "vodafone power station",
            "vodafone wi fi 6 station", "vodafone italia", "vodafone omnitel"),
        TIM("TIM HUB", "tim hub", "timhub", "modemtim", "telecomitalia", "telecom italia"),
        // NeXXt One ha altri menu, e la sua pagina non parla di filtri
        NEXXT_ONE("Fastweb NeXXt One", "nexxt one"),
        NEXXT("Fastweb NeXXt", "nexxt+fastweb"),
        FASTGATE("FASTGate", "fastgate", "myfastgate"),
        FASTWEB("Fastweb", "fastweb"),
        SKY("Sky Wifi Hub", "sky wifi", "sky wi fi", "skywifi"),
        // WINDTRE fornisce router di più fabbriche: i suoi manuali spiegano quelli di queste due
        WINDTRE_ZYXEL("WINDTRE", "windtre+zyxel", "wind tre+zyxel", "home life hub+zyxel"),
        WINDTRE_TPLINK("WINDTRE", "windtre+tp link", "wind tre+tp link"),
        WINDTRE("WINDTRE", "windtre", "wind tre", "home life hub"),
        ILIADBOX("iliadbox", "iliadbox", "myiliadbox", "iliad"),
        // «Freebox» da solo non basta: è anche il produttore della scheda di rete di iliadbox
        FREEBOX("Freebox", "freebox server", "freebox os", "mafreebox"),
        DECO("TP-Link Deco", "tplinkdeco", "deco+tp link", "deco+tplink"),
        TPLINK("TP-Link", "tp link", "tplink", "tplinkwifi"),
        ASUS("ASUS", "asus", "asustek", "asusrouter"),
        NETGEAR("NETGEAR", "netgear", "routerlogin", "orbilogin"),
        DLINK_AQUILA("D-Link", "aquila pro"),
        DLINK("D-Link", "d link", "dlink", "dlinkrouter"),
        LINKSYS("Linksys", "linksys", "linksyssmartwifi"),
        ZYXEL("Zyxel", "zyxel"),
        // Chi fa anche telefoni, o modem per altri, si riconosce solo dal nome di un suo router
        HUAWEI("HUAWEI", "huawei wifi", "huawei wi fi", "huawei router", "huawei mesh"),
        XIAOMI("Xiaomi", "miwifi", "xiaomi+router", "redmi router"),
        GOOGLE("Google Nest Wifi", "google nest", "nest wifi", "nest wi fi", "google wifi",
            "google wi fi"),
        EERO("eero", "eero"),
        UNIFI("UniFi", "unifi"),
        MIKROTIK("MikroTik", "mikrotik", "routeros"),
        ZTE("ZTE", "zte"),
        // Molti router di marca si annunciano «OpenWrt» senza averne le pagine: serve LuCI
        OPENWRT("OpenWrt", "openwrt+luci", "openwrt lan");

        final String maker;
        final String[] signs;

        Brand(String maker, String... signs) {
            this.maker = maker;
            this.signs = signs;
        }
    }

    /** I passi mentre si scrivono: ognuno nasce nelle due lingue insieme, così non ne manca uno. */
    private static class Draft {
        final List<String> steps = new ArrayList<String>();
        final Lang lang;
        String app = "";

        Draft(Lang lang) {
            this.lang = lang;
        }

        void step(String italian, String english) {
            steps.add(lang.pick(italian, english));
        }
    }

    // Il testo viene da apparecchi della rete: oltre questa misura non si legge
    private static final int MAX_HINTS = 4000;

    /** Marca riconosciuta, come la scrive chi la fa; vuota se non riconosciuta. */
    public final String maker;
    /** Da due a cinque passi brevi, un gesto per riga, le parole dei menu fra virgolette. */
    public final List<String> steps;
    /** Nome dell'app del router se si fa di solito da lì; vuoto se si fa dalla pagina. */
    public final String app;
    /** Vero se i passi valgono per ogni router, e non sono quelli spiegati da quella marca. */
    public final boolean general;

    private RouterSteps(String maker, Draft draft, boolean general) {
        this.maker = maker;
        this.steps = Collections.unmodifiableList(draft.steps);
        this.app = draft.app;
        this.general = general;
    }

    /** Passi per il router della rete; quelli generali se il router non si conosce (null). */
    public static RouterSteps of(NetworkScanner.Device router, Aim aim, Lang lang) {
        StringBuilder hints = new StringBuilder();
        if (router != null) {
            hints.append(router.getName()).append('\n').append(router.vendor);
            for (NetworkScanner.Datum datum : router.getData()) {
                boolean title = datum.topic.equals(NetworkScanner.WEB)
                    && datum.name.equals("Title");
                if (title || datum.topic.equals(NetworkScanner.NAME)
                        || datum.topic.equals(NetworkScanner.IDENTITY)) {
                    hints.append('\n').append(datum.value);
                }
            }
        }
        return of(hints.toString(), aim, lang);
    }

    /** Passi dagli indizi: nome, produttore, modello, titoli delle pagine, uno per riga. */
    static RouterSteps of(String hints, Aim aim, Lang lang) {
        Draft draft = new Draft(lang);
        Brand brand = brandOf(hints);
        String maker = "";
        if (brand != null) {
            maker = brand.maker;
            if (aim == Aim.BLOCK) {
                block(brand, draft);
            } else {
                pause(brand, draft);
            }
        }
        boolean general = draft.steps.isEmpty();
        if (general) {
            anyRouter(aim, draft);
        }
        return new RouterSteps(maker, draft, general);
    }

    // ---------------------------------------------------------------- riconoscere la marca

    private static Brand brandOf(String hints) {
        String plain = plain(hints);
        for (Brand brand : Brand.values()) {
            for (String sign : brand.signs) {
                if (hasAll(plain, sign.split("\\+"))) {
                    return brand;
                }
            }
        }
        return null;
    }

    private static boolean hasAll(String plain, String[] words) {
        for (String word : words) {
            if (!plain.contains(" " + word + " ")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Solo lettere e cifre minuscole, senza accenti, con uno spazio ai lati di ogni parola. Le
     * righe restano divise: la fine di un nome e l'inizio del successivo non fanno una marca.
     */
    private static String plain(String hints) {
        if (hints == null) {
            return "";
        }
        String text = hints;
        if (text.length() > MAX_HINTS) {
            text = text.substring(0, MAX_HINTS);
        }
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        text = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\n]+", " ");
        return " " + text.replace("\n", " \n ") + " ";
    }

    // ---------------------------------------------------------------- passi generali

    private static void anyRouter(Aim aim, Draft draft) {
        draft.step("Apri la pagina o l'app del router ed entra con la sua password.",
            "Open the router's page or app and sign in with its password.");
        draft.step("Cerca l'elenco dei dispositivi collegati, di solito «Dispositivi» o «Rete».",
            "Look for the list of connected devices, usually “Devices” or “Network”.");
        draft.step("Trova quello con l'indirizzo che cerchi e aprilo.",
            "Find the one with the address you are looking for and open it.");
        if (aim == Aim.BLOCK) {
            draft.step("Scegli «Blocca», oppure negagli l'accesso nel «Filtro MAC».",
                "Choose “Block”, or deny it access in the “MAC filter”.");
            draft.step("Salva, poi controlla che non sia più fra i dispositivi collegati.",
                "Save, then check that it is no longer among the connected devices.");
        } else {
            draft.step("Scegli la voce che ferma Internet: «Pausa», «Blocca», «Parental Control».",
                "Choose the item that stops the Internet: “Pause”, “Block”, “Parental Control”.");
            draft.step("Salva. Per ridargli Internet torna qui e togli la pausa.",
                "Save. To give it the Internet back, return here and remove the pause.");
        }
    }

    // ---------------------------------------------------------------- sospendere Internet

    /** Non scrive nulla se quella marca non lo spiega in una pagina ufficiale. */
    private static void pause(Brand brand, Draft draft) {
        switch (brand) {
            case FRITZ:
                fritzFilter(draft);
                draft.step("Resta nella rete di casa. Per ridargli Internet clicca «Sblocca».",
                    "It stays in the home network. To give it the Internet back, click “Unblock”.");
                break;
            case VODAFONE:
                vodafone(draft);
                draft.step("Per ridargli Internet sbloccalo dalla lista dei «Bloccati».",
                    "To give it the Internet back, unblock it from the “Bloccati” list.");
                break;
            case TIM:
                timRule(draft);
                draft.step("Scegli in quali giorni e ore può navigare e in quali no, poi salva.",
                    "Choose on which days and hours it may go online or not, then save.");
                break;
            case SKY:
                skyPause(draft);
                draft.step("Per ridargli Internet prima, scegli «Riattiva dispositivo».",
                    "To give it the Internet back sooner, choose “Riattiva dispositivo”.");
                break;
            case WINDTRE_ZYXEL:
                zyxelRule(draft);
                break;
            case ZYXEL:
                zyxelRule(draft);
                draft.step("Se usi l'app MPro Mesh, basta «Pause Internet» nella sua scheda.",
                    "If you use the MPro Mesh app, “Pause Internet” on its page is enough.");
                break;
            case FREEBOX:
                draft.app = "Free";
                draft.step("Nell'app Free apri «Profils», poi «Créer un profil enfant».",
                    "In the Free app open “Profils”, then “Créer un profil enfant”.");
                draft.step("Scegli il dispositivo da mettere nel profilo e conferma.",
                    "Choose the device to put in the profile and confirm.");
                draft.step("Nei «Détails» del profilo tocca «Créer une nouvelle pause».",
                    "In the profile's “Détails” tap “Créer une nouvelle pause”.");
                draft.step("Scegli le ore e i giorni della pausa, poi «Valider».",
                    "Choose the hours and days of the pause, then “Valider”.");
                break;
            case DECO:
                draft.app = "Deco";
                draft.step("Nell'app Deco apri il controllo genitori, «Parental Controls».",
                    "In the Deco app open “Parental Controls”.");
                tplinkProfile(draft);
                break;
            case WINDTRE_TPLINK:
            case TPLINK:
                draft.step("Nella pagina del router apri «Parental Control».",
                    "On the router's page open “Parental Controls”.");
                tplinkProfile(draft);
                break;
            case ASUS:
                draft.step("Nella pagina del router apri «Network Map», poi «Client» al centro.",
                    "On the router's page open “Network Map”, then “Clients” in the middle.");
                draft.step("Clicca l'icona del dispositivo che cerchi.",
                    "Click the icon of the device you are looking for.");
                draft.step("Metti «Blocca accesso a Internet» su «ON», poi clicca «Applica».",
                    "Set “Block Internet Access” to “ON”, then click “Apply”.");
                break;
            case NETGEAR:
                draft.app = "Nighthawk";
                draft.step("Apri l'app Nighthawk, oppure l'app Orbi se il router è un Orbi.",
                    "Open the Nighthawk app, or the Orbi app if the router is an Orbi.");
                draft.step("Tocca l'elenco dei dispositivi, «Device Manager».",
                    "Tap the list of devices, “Device Manager”.");
                draft.step("Scorri verso destra quello che cerchi e tocca il simbolo di pausa.",
                    "Swipe right on the one you are looking for and tap the pause icon.");
                draft.step("Per ridargli Internet tocca il simbolo di avvio, nello stesso punto.",
                    "To give it the Internet back, tap the play icon in the same place.");
                break;
            case DLINK_AQUILA:
                aquila(draft);
                break;
            case DLINK:
                dlink(draft);
                break;
            case LINKSYS:
                draft.step("Nella pagina del router apri «Parental Controls» e accendilo.",
                    "On the router's page open “Parental Controls” and turn it on.");
                draft.step("Scegli dall'elenco il dispositivo che cerchi.",
                    "Pick the device you are looking for from the list.");
                draft.step("In «Block Internet access» scegli «Always», poi clicca «Ok».",
                    "In “Block Internet access” choose “Always”, then click “Ok”.");
                break;
            case HUAWEI:
                huawei(draft);
                break;
            case GOOGLE:
                googlePause(draft);
                draft.step("Per ridargli Internet prima, tocca «Dispositivo in pausa».",
                    "To give it the Internet back sooner, tap “Paused device”.");
                break;
            case EERO:
                draft.app = "eero";
                draft.step("Nell'app eero cerca il dispositivo in «Dispositivi» e toccalo.",
                    "In the eero app look for the device in “Devices” and tap it.");
                draft.step("Tocca «Metti in pausa dispositivo».",
                    "Tap “Pause device”.");
                draft.step("Per ridargli Internet tocca «Riprendi dispositivo».",
                    "To give it the Internet back, tap “Resume device”.");
                break;
            case MIKROTIK:
                draft.step("Entra nel router e apri «IP», poi «Kid Control».",
                    "Sign in to the router and open “IP”, then “Kid Control”.");
                draft.step("Crea un profilo e aggiungi il dispositivo con il suo indirizzo MAC.",
                    "Create a profile and add the device by its MAC address.");
                draft.step("Metti in pausa il profilo con «pause»; «resume» gli ridà Internet.",
                    "Pause the profile with “pause”; “resume” gives it the Internet back.");
                break;
            case OPENWRT:
                draft.step("Apri «Rete», «Firewall», «Regole di Traffico» e aggiungi una regola.",
                    "Open “Network”, “Firewall”, “Traffic Rules” and add a rule.");
                draft.step("Mettila dalla zona «lan» alla zona «wan», con l'azione «rifiuta».",
                    "Set it from the “lan” zone to the “wan” zone, with the action “reject”.");
                draft.step("In «Impostazioni avanzate» scegli il suo «Indirizzo MAC di origine».",
                    "In “Advanced Settings” choose its “Source MAC address”.");
                draft.step("Clicca «Salva & Applica». Per ridargli Internet togli la regola.",
                    "Click “Save & Apply”. To give it the Internet back, remove the rule.");
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- bloccare

    /** Non scrive nulla se quella marca non lo spiega in una pagina ufficiale. */
    private static void block(Brand brand, Draft draft) {
        switch (brand) {
            case FRITZ:
                fritzFilter(draft);
                newPassword(draft);
                break;
            case VODAFONE:
                vodafone(draft);
                draft.step("Nella vecchia app Vodafone Station parti da «Connettività».",
                    "In the old Vodafone Station app start from “Connettività”.");
                break;
            case TIM:
                timRule(draft);
                draft.step("Tienilo senza Internet tutti i giorni e a tutte le ore, poi salva.",
                    "Keep it without Internet every day and at all hours, then save.");
                break;
            case NEXXT:
                draft.app = "MyFastweb";
                draft.step("Nell'app MyFastweb apri «Gestisci NeXXt», poi «La mia rete».",
                    "In the MyFastweb app open “Gestisci NeXXt”, then “La mia rete”.");
                draft.step("Da «Vai alle impostazioni» apri «Altre impostazioni», «MAC filter».",
                    "From “Vai alle impostazioni” open “Altre impostazioni”, “MAC filter”.");
                // Il filtro è un elenco di ammessi: chi non c'è, di tutta la casa, perde Internet
                draft.step("Attiva il filtro: naviga solo chi è nell'elenco, gli altri no.",
                    "Turn the filter on: only those in the list go online, the others do not.");
                draft.step("Con «aggiungi dispositivo» metti il tuo telefono e quelli di casa.",
                    "With “aggiungi dispositivo” add your phone and those of the house.");
                draft.step("Lascia fuori solo quello che cerchi.",
                    "Leave out only the one you are looking for.");
                break;
            case SKY:
                skyPause(draft);
                pauseEnds(draft);
                break;
            case WINDTRE_ZYXEL:
            case ZYXEL:
                draft.step("Nella pagina del modem apri «Sicurezza», poi «Filtro MAC».",
                    "On the modem's page open “Security”, then “MAC Filter”.");
                draft.step("Accendi il filtro e scegli di negare l'accesso a chi è nella lista.",
                    "Turn the filter on and choose “Deny” for those in the list.");
                draft.step("Aggiungi alla lista un nome e l'indirizzo MAC, e attiva la regola.",
                    "Add a name and the MAC address to the list, and make the rule active.");
                draft.step("Clicca «Applica».", "Click “Apply”.");
                break;
            case FREEBOX:
                draft.app = "Free";
                draft.step("Nell'app Free, nella pagina della Freebox, apri «Appareils».",
                    "In the Free app, on the Freebox page, open “Appareils”.");
                draft.step("Tocca il dispositivo che cerchi, fra quelli connessi o disconnessi.",
                    "Tap the device you are looking for, connected or disconnected.");
                draft.step("Scegli di bloccarlo: passa fra i «Bloqués» e non entra più in rete.",
                    "Choose to block it: it moves to “Bloqués” and can no longer join.");
                break;
            case DECO:
                draft.app = "Deco";
                draft.step("Nell'app Deco apri l'elenco completo dei dispositivi collegati.",
                    "In the Deco app open the full list of connected clients.");
                draft.step("Tocca quello con l'indirizzo che cerchi.",
                    "Tap the one with the address you are looking for.");
                draft.step("Scegli la voce che lo blocca, «Block»: vale anche per chi usa il cavo.",
                    "Choose “Block”: it also works for devices on a cable.");
                break;
            case WINDTRE_TPLINK:
            case TPLINK:
                draft.step("Nella pagina del router apri «Avanzate», poi «Sicurezza».",
                    "On the router's page open “Advanced”, then “Security”.");
                draft.step("Apri «Controllo Accessi» e accendilo.",
                    "Open “Access Control” and turn it on.");
                draft.step("Scegli «Blacklist», che nei modelli nuovi si chiama «Deny List».",
                    "Choose “Blacklist”, called “Deny List” on newer models.");
                draft.step("Scegli il dispositivo fra quelli online, o scrivi l'indirizzo MAC.",
                    "Pick the device among those online, or enter its MAC address.");
                draft.step("Clicca «Blocca» o «Aggiungi»: vale per il Wi-Fi e per il cavo.",
                    "Click “Block” or “Add”: it works for Wi-Fi and for cable.");
                break;
            case ASUS:
                draft.step("Nella pagina del router apri «Rete» e il profilo del Wi-Fi.",
                    "On the router's page open “Network” and the Wi-Fi profile.");
                draft.step("In «Abilita filtro MAC» scegli «Rifiuta».",
                    "In “Enable MAC Filter” choose “Reject”.");
                draft.step("In «Elenco filtro MAC» aggiungi il dispositivo.",
                    "In “MAC Filter list” add the device.");
                draft.step("Clicca «Applica». Vale per il Wi-Fi, non per il cavo.",
                    "Click “Apply”. It works for Wi-Fi, not for cable.");
                draft.step("Nei modelli meno recenti è in «Wireless», «Filtro MAC Wireless».",
                    "On older models it is in “Wireless”, “Wireless MAC Filter”.");
                break;
            case NETGEAR:
                draft.step("Nella pagina del router apri «ADVANCED», poi «Security».",
                    "On the router's page open “ADVANCED”, then “Security”.");
                draft.step("Apri «Access Control» e spunta «Turn on Access Control».",
                    "Open “Access Control” and tick “Turn on Access Control”.");
                draft.step("Spunta il dispositivo che cerchi, poi clicca «Block» e «Apply».",
                    "Tick the device you are looking for, then click “Block” and “Apply”.");
                newPassword(draft);
                break;
            case DLINK_AQUILA:
                aquila(draft);
                break;
            case DLINK:
                dlink(draft);
                break;
            case LINKSYS:
                draft.step("Nella pagina del router apri «Wireless», poi «MAC Filtering».",
                    "On the router's page open “Wireless”, then “MAC Filtering”.");
                draft.step("Spunta «Enabled» e scegli «Deny access for the listed MAC addresses».",
                    "Tick “Enabled” and choose “Deny access for the listed MAC addresses”.");
                draft.step("Con «Add MAC Address» aggiungi il suo indirizzo, poi clicca «Save».",
                    "With “Add MAC Address” add its address, then click “Save”.");
                draft.step("Clicca «Apply», poi «Ok». Vale per il Wi-Fi, non per il cavo.",
                    "Click “Apply”, then “Ok”. It works for Wi-Fi, not for cable.");
                break;
            case HUAWEI:
                huawei(draft);
                break;
            case XIAOMI:
                draft.app = "Xiaomi Home";
                draft.step("Nell'app Xiaomi Home tocca la scheda del router.",
                    "In the Xiaomi Home app tap the router's card.");
                draft.step("Apri «Security management», poi «Anti-Hacking Protection».",
                    "Open “Security management”, then “Anti-Hacking Protection”.");
                draft.step("In «Blacklist» aggiungi il dispositivo che cerchi.",
                    "In “Blacklist” add the device you are looking for.");
                break;
            case GOOGLE:
                googlePause(draft);
                pauseEnds(draft);
                break;
            case EERO:
                draft.app = "eero";
                draft.step("Nell'app eero cerca il dispositivo in «Dispositivi» e toccalo.",
                    "In the eero app look for the device in “Devices” and tap it.");
                draft.step("Tocca l'icona delle altre opzioni, in alto a destra.",
                    "Tap the more options icon, in the top-right corner.");
                draft.step("Tocca «Blocca dispositivo»: passa fra i «Bloccati».",
                    "Tap “Block device”: it moves to the “Blocked” section.");
                break;
            case OPENWRT:
                draft.step("Apri «Rete», poi «Wireless», e modifica la rete Wi-Fi.",
                    "Open “Network”, then “Wireless”, and edit the Wi-Fi network.");
                draft.step("In «Filtro MAC» scegli «Consenti tutti tranne quelli elencati».",
                    "In “MAC-Filter” choose “Allow all except listed”.");
                draft.step("In «Lista MAC» aggiungi l'indirizzo del dispositivo.",
                    "In “MAC-List” add the address of the device.");
                draft.step("Clicca «Salva & Applica». Vale per il Wi-Fi, non per il cavo.",
                    "Click “Save & Apply”. It works for Wi-Fi, not for cable.");
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- passi in comune

    private static void fritzFilter(Draft draft) {
        draft.step("Nella pagina del router apri «Internet», poi «Filtri».",
            "On the router's page open “Internet”, then “Filter”.");
        draft.step("Nella tabella trova il dispositivo che cerchi.",
            "Find the device you are looking for in the table.");
        // Le pagine ufficiali in inglese usano entrambe le parole per lo stesso pulsante
        draft.step("Clicca «Blocca» accanto al suo nome.",
            "Click “Block” or “Lock” next to its name.");
    }

    /** Dove il blocco ferma solo Internet, e l'apparecchio resta nella rete di casa. */
    private static void newPassword(Draft draft) {
        draft.step("Perde solo Internet: per tenerlo fuori dal Wi-Fi cambia anche la password.",
            "It only loses the Internet: to keep it off the Wi-Fi, change the password too.");
    }

    /** Dove la marca spiega solo una pausa, e non un blocco. */
    private static void pauseEnds(Draft draft) {
        draft.step("Finita la pausa ritorna: per tenerlo fuori cambia la password del Wi-Fi.",
            "After the pause it comes back: to keep it out, change the Wi-Fi password.");
    }

    private static void vodafone(Draft draft) {
        draft.app = "My Vodafone";
        draft.step("In Italia apri l'app My Vodafone, la linea fissa, poi «Gestisci modem».",
            "In Italy open the My Vodafone app, the landline, then “Gestisci modem”.");
        draft.step("Fra i dispositivi connessi tocca quello che cerchi.",
            "Among the connected devices tap the one you are looking for.");
        draft.step("Scegli la voce che lo blocca, di solito «Blocca Dispositivo», e conferma.",
            "Choose the item that blocks it, usually “Blocca Dispositivo”, and confirm.");
    }

    private static void timRule(Draft draft) {
        draft.step("Nella pagina del modem cerca «Parental Control» o «Controllo accessi».",
            "On the modem's page look for “Parental Control” or “Controllo accessi”.");
        draft.step("Apri la parte per dispositivo, in alcuni modelli «Access Control».",
            "Open the part for single devices, “Access Control” on some models.");
        draft.step("Aggiungi una regola con l'indirizzo MAC del dispositivo.",
            "Add a rule with the MAC address of the device.");
    }

    private static void skyPause(Draft draft) {
        draft.app = "Sky Wifi";
        draft.step("Nell'app Sky Wifi apri «WiFi» e tocca il dispositivo che cerchi.",
            "In the Sky Wifi app open “WiFi” and tap the device you are looking for.");
        draft.step("Scegli «Metti in Pausa dispositivo».",
            "Choose “Metti in Pausa dispositivo”.");
        draft.step("Scegli per quanto tempo, poi conferma con «Pausa».",
            "Choose for how long, then confirm with “Pausa”.");
    }

    private static void zyxelRule(Draft draft) {
        draft.step("Nella pagina del modem apri «Sicurezza», poi «Parental Control».",
            "On the modem's page open “Security”, then “Parental Control”.");
        draft.step("Se lo chiede, spegni prima «MESH» dal menu «Wireless».",
            "If it asks, first turn “MESH” off in the “Wireless” menu.");
        draft.step("Aggiungi una regola e scegli il dispositivo che cerchi.",
            "Add a rule and choose the device you are looking for.");
        // Lo stesso menu, secondo il modello, chiede le ore bloccate oppure quelle consentite
        draft.step("Scegli giorni e ore, e leggi bene se sono quelli con Internet o senza.",
            "Choose days and hours, and check whether they are those with Internet or without.");
    }

    private static void tplinkProfile(Draft draft) {
        draft.step("Crea un profilo e metti dentro il dispositivo che cerchi.",
            "Create a profile and put the device you are looking for in it.");
        draft.step("Tocca la pausa del profilo; toccala di nuovo per ridargli Internet.",
            "Tap the profile's pause button; tap it again to give it the Internet back.");
    }

    private static void aquila(Draft draft) {
        draft.app = "AQUILA PRO AI";
        draft.step("Nell'app AQUILA PRO AI scegli il luogo in cui si trova il router.",
            "In the AQUILA PRO AI app choose the location of the router.");
        draft.step("Tocca «Client».", "Tap “Clients”.");
        draft.step("Tocca «Blocca» accanto al dispositivo; «Sblocca» lo fa rientrare.",
            "Tap “Block” next to the device; “Unblock” lets it back in.");
    }

    private static void dlink(Draft draft) {
        draft.step("Nella pagina del router clicca «Connected Clients».",
            "On the router's page click “Connected Clients”.");
        draft.step("Clicca la matita accanto al dispositivo che cerchi.",
            "Click the pencil next to the device you are looking for.");
        draft.step("Accendi «Parental Control» e scegli l'orario «Always OFF».",
            "Turn “Parental Control” on and choose the “Always OFF” schedule.");
        draft.step("Clicca «Save».", "Click “Save”.");
    }

    private static void huawei(Draft draft) {
        draft.step("Nella pagina del router apri l'elenco dei dispositivi, «Manage Device».",
            "On the router's page open the list of devices, “Manage Device”.");
        draft.step("Spegni «Internet Access» accanto a quello che cerchi: non entra più nel Wi-Fi.",
            "Turn off “Internet Access” next to the one you want: it can no longer join.");
        draft.step("Nell'app AI Life la voce è «Allow»; chi usa il cavo non ce l'ha.",
            "In the AI Life app the item is “Allow”; devices on a cable do not have it.");
        draft.step("Per farlo rientrare cercalo fra i bloccati, «Blocked», e toglilo da lì.",
            "To let it back in, look for it among those “Blocked” and remove it from there.");
    }

    private static void googlePause(Draft draft) {
        draft.app = "Google Home";
        draft.step("Nell'app Google Home apri «Preferiti», «Wi-Fi», poi «Dispositivi».",
            "In the Google Home app open “Home”, “Wifi”, then “Devices”.");
        draft.step("Tocca quello che cerchi, poi «Metti in pausa il dispositivo».",
            "Tap the one you are looking for, then “Pause device”.");
        draft.step("Scegli quanto dura la pausa, poi tocca «Salva».",
            "Choose how long the pause lasts, then tap “Save”.");
    }
}
