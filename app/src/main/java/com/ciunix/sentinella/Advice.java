package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Che cosa fare, un passo alla volta: ogni passo ha un disegno, un titolo e una spiegazione.
 * Nessuna classe Android: tutto si collauda su un PC.
 * Regole fisse: prima le prove e la sicurezza della persona; mai password tentate, mai
 * disturbi radio, mai invitare a smontare l'apparecchio.
 */
public class Advice {

    /** Disegno che accompagna un passo; a scegliere l'immagine pensa Ui. */
    public enum Sign {
        PHOTO, COVER, CALL, UNPLUG, MUTE, MESSAGE, SEARCH, WALK, CELLULAR, ADMIN, TORCH, EYE_OFF,
        CAMERA, MINI_CAMERA, WIFI, DEVICES, TAG,
        // Questi li usa solo la guida, che sceglie da sé il loro disegno (GuidePages.iconOf)
        LOCATE, RADAR, WAVES, ROUTER, GLOBE, SHIELD, CLOCK, BLUETOOTH, VOLUME, GUARD, CHECKLIST,
        LENS, TECHNICAL, HELP, WIFI_TRAP, ALERT, REMOTE, KEY
    }

    /** Un passo da fare. */
    public static class Step {
        public final Sign sign;
        public final String title;
        public final String text;

        Step(Sign sign, String title, String text) {
            this.sign = sign;
            this.title = title;
            this.text = text;
        }
    }

    private static Step step(Sign sign, Lang lang, String title, String text, String titleEn,
                             String textEn) {
        return new Step(sign, lang.pick(title, titleEn), lang.pick(text, textEn));
    }

    private static Step photo(Lang lang) {
        return step(Sign.PHOTO, lang, "Fotografa l'apparecchio com'è",
            "Con il punto in cui si trova: può servire come prova.",
            "Photograph the device as it is",
            "Along with the spot where it sits: it may serve as evidence.");
    }

    private static Step cover(Lang lang) {
        return step(Sign.COVER, lang, "Copri l'obiettivo",
            "Un panno o un adesivo bastano: smette di vedere subito, senza rovinare nulla.",
            "Cover the lens",
            "A cloth or a sticker is enough: it stops seeing at once, and nothing gets damaged.");
    }

    private static Step call(Lang lang) {
        return step(Sign.CALL, lang, "È nascosto? Chiama il 112",
            "Riprendere di nascosto chi sta in un alloggio è un reato: non smontare nulla e "
            + "lascia tutto com'è finché non arrivano.",
            "Is it hidden? Call the emergency number (112 in Europe)",
            "Secretly filming people in their lodging is a crime: do not take anything apart "
            + "and leave everything as it is until help arrives.");
    }

    private static Step unplug(Lang lang) {
        return step(Sign.UNPLUG, lang, "È in vista? Stacca la spina",
            "Se non ti serve, puoi staccarlo finché resti lì, senza smontarlo.",
            "Is it in plain sight? Unplug it",
            "If you do not need it, you can unplug it while you stay there, without taking it "
            + "apart.");
    }

    private static Step message(Lang lang) {
        return step(Sign.MESSAGE, lang, "Avvisa chi ti ospita",
            "O la piattaforma di prenotazione: devono dirti che cosa c'è in casa.",
            "Tell your host",
            "Or the booking platform: they must tell you what is in the place.");
    }

    private static Step follow(Lang lang) {
        return step(Sign.WALK, lang, "Cerca da dove arriva",
            "Tocca «Localizza» e cammina piano: il punto va verso il centro del radar quando ti "
            + "avvicini.",
            "Find where it comes from",
            "Tap “Locate” and walk slowly: the dot moves towards the centre of the radar as you "
            + "get closer.");
    }

    /** Controllo a vista della stanza: trova ciò che in rete non si vede. */
    public static List<Step> lookAround(Lang lang) {
        return list(
            step(Sign.CAMERA, lang, "Guarda dove punterebbe",
                "Letto, doccia, bagno, zona dove ti cambi: una telecamera nascosta guarda lì.",
                "Look where it would point",
                "Bed, shower, bathroom, the place where you get changed: a hidden camera looks "
                + "there."),
            step(Sign.MINI_CAMERA, lang, "Controlla gli oggetti rivolti lì",
                "Rilevatori di fumo, sveglie, caricabatterie, prese multiple, cornici, peluche, "
                + "purificatori d'aria, televisori.",
                "Check the objects facing that way",
                "Smoke detectors, alarm clocks, chargers, power strips, picture frames, soft "
                + "toys, air purifiers, televisions."),
            step(Sign.SEARCH, lang, "Cerca forellini e vetrini scuri",
                "Anche in griglie, viti e fessure dove non servono.",
                "Look for tiny holes and dark glass",
                "Also in grilles, screws and slots that have no reason to be there."),
            step(Sign.TORCH, lang, "Spegni la luce e usa la torcia",
                "Illumina piano la stanza: un obiettivo riflette un puntino brillante. «Cerca un "
                + "obiettivo» lo fa con te e ti segna i riflessi da controllare.",
                "Turn off the light and use the torch",
                "Sweep the room slowly: a lens reflects a bright little dot. “Find a lens” does "
                + "it with you and marks the reflections to check."),
            step(Sign.PHOTO, lang, "Al buio usa la fotocamera anteriore",
                "Alcune telecamere notturne mostrano lucine violacee che a occhio nudo non si "
                + "vedono.",
                "In the dark, use the front camera",
                "Some night cameras show purplish lights that the naked eye cannot see."),
            step(Sign.UNPLUG, lang, "Segui i cavi",
                "Apparecchi collegati alla corrente o al router senza una funzione evidente, "
                + "cavi che spariscono dietro i mobili.",
                "Follow the cables",
                "Devices plugged into power or the router with no obvious purpose, cables that "
                + "disappear behind furniture."),
            step(Sign.TAG, lang, "Per i tracker: borse e auto",
                "Tasche, fodere, sotto i sedili, passaruota, paraurti, vano della ruota di "
                + "scorta.",
                "For trackers: bags and car",
                "Pockets, linings, under the seats, wheel arches, bumpers, the spare wheel "
                + "well."),
            step(Sign.CALL, lang, "Se trovi qualcosa",
                "Non smontarlo: fotografa, avvisa chi ti ospita o la piattaforma e, se ti senti "
                + "in pericolo, chiama il 112.",
                "If you find something",
                "Do not take it apart: photograph it, tell your host or the platform and, if "
                + "you feel in danger, call the emergency number (112 in Europe)."));
    }

    /** Ciò che l'app non può vedere: va detto sempre, qualunque sia l'esito. */
    public static List<Step> blindSpots(Lang lang) {
        return list(
            step(Sign.CAMERA, lang, "Telecamere spente o con scheda di memoria",
                "Se non trasmettono, in rete non si vedono. «Cerca un obiettivo» può trovarne il "
                + "riflesso, ma non sempre.",
                "Cameras that are off or record to a memory card",
                "If they do not transmit, they do not show up on the network. “Find a lens” may "
                + "catch their reflection, but not always."),
            step(Sign.CELLULAR, lang, "Apparecchi con una SIM o su un'altra rete",
                "Restano invisibili: controllo solo la rete Wi-Fi a cui è collegato il telefono.",
                "Devices with a SIM or on another network",
                "They stay invisible: I only check the Wi-Fi network the phone is connected to."),
            step(Sign.DEVICES, lang, "Reti che isolano i dispositivi",
                "In molti alberghi e locali ogni telefono vede solo il router: l'esito lo dice "
                + "come controllo incompleto.",
                "Networks that isolate devices",
                "In many hotels and venues each phone can only see the router: the outcome "
                + "calls it an incomplete check."),
            step(Sign.MUTE, lang, "Microfoni e registratori senza radio",
                "Non trasmettono nulla: nessuna app li può rilevare.",
                "Microphones and recorders with no radio",
                "They transmit nothing: no app can detect them."),
            step(Sign.TAG, lang, "Tracker che cambiano identità",
                "Lo fanno di continuo: non sempre si capisce se è lo stesso di prima.",
                "Trackers that change identity",
                "They do it all the time: it is not always clear whether it is the same one as "
                + "before."),
            step(Sign.EYE_OFF, lang, "Ciò che succede mentre non controllo",
                "Confronto un controllo con l'altro: chi entra ed esce nel mezzo può sfuggirmi.",
                "What happens while I am not checking",
                "I compare one check with the next: whoever comes and goes in between may "
                + "escape me."),
            step(Sign.ROUTER, lang, "Il segnale di chi è collegato al router",
                "Ne vedo l'indirizzo, ma il telefono sente solo il router: sul radar stanno sul "
                + "bordo, e si trovano per esclusione.",
                "The signal of devices connected to the router",
                "I see their address, but the phone only hears the router: on the radar they "
                + "sit on the rim, and they are found by elimination."),
            step(Sign.DEVICES, lang, "Reti molto grandi",
                "Oltre 1022 indirizzi guardo solo il blocco del telefono, e l'esito lo dice.",
                "Very large networks",
                "Beyond 1022 addresses I only look at the phone's own block, and the outcome "
                + "says so."),
            step(Sign.SHIELD, lang, "Con una VPN che blocca il resto",
                "Se la VPN blocca le connessioni fuori da lei, il controllo della rete può non "
                + "riuscire.",
                "With a VPN that blocks everything else",
                "If the VPN blocks connections outside it, the network check may fail."),
            step(Sign.SEARCH, lang, "Per questo guarda anche tu",
                "Il controllo a vista trova ciò che in rete non compare.",
                "That is why you should look too",
                "A visual check finds what does not show up on the network."));
    }

    private static List<Step> list(Step... steps) {
        List<Step> all = new ArrayList<Step>();
        Collections.addAll(all, steps);
        return Collections.unmodifiableList(all);
    }

    /** Passi per un dispositivo della rete. Vuoto se non c'è nulla da fare. */
    public static List<Step> forDevice(NetworkScanner.Device device, Lang lang) {
        NetworkScanner.Kind kind = device.getKind();
        if (kind == NetworkScanner.Kind.CAMERA) {
            if (device.getAdminUrl().isEmpty()) {
                return list(photo(lang), cover(lang), call(lang), unplug(lang), message(lang));
            }
            return list(photo(lang), cover(lang), call(lang), unplug(lang),
                step(Sign.ADMIN, lang, "Hai la password? Spegni il video",
                    "Dalla pagina di amministrazione puoi disattivare ripresa e registrazione.",
                    "Got the password? Turn off the video",
                    "From the administration page you can switch off filming and recording."),
                message(lang));
        }
        if (kind == NetworkScanner.Kind.MICROPHONE) {
            return forMicrophone(lang);
        }
        if (kind == NetworkScanner.Kind.SMART) {
            return list(
                step(Sign.SEARCH, lang, "Cerca che cos'è",
                    "Di solito una presa, una lampadina o un sensore. Guarda se ha un forellino "
                    + "o un vetrino scuro: alcune mini telecamere usano le stesse schede.",
                    "Find out what it is",
                    "Usually a plug, a light bulb or a sensor. See whether it has a tiny hole "
                    + "or a dark glass: some mini cameras use the same boards."),
                step(Sign.UNPLUG, lang, "Se non ti convince, stacca la spina",
                    "Finché resti lì, senza smontarlo.",
                    "If you are not convinced, unplug it",
                    "While you stay there, without taking it apart."),
                message(lang));
        }
        if (kind == NetworkScanner.Kind.REMOTE) {
            return list(
                step(Sign.CELLULAR, lang, "Per le cose delicate usa i dati mobili",
                    "Banca, acquisti e password: meglio non su questa rete, se non è tua.",
                    "Use mobile data for sensitive things",
                    "Banking, shopping and passwords: better not on this network, if it is not "
                    + "yours."));
        }
        if (kind == NetworkScanner.Kind.UNKNOWN) {
            return forUnknown(lang);
        }
        return list();
    }

    /** Passi per un apparecchio con un microfono: altoparlante smart, TV, baby monitor. */
    public static List<Step> forMicrophone(Lang lang) {
        return list(
            step(Sign.MUTE, lang, "Spegni il microfono",
                "Molti altoparlanti hanno un tasto con un microfono barrato.",
                "Turn off the microphone",
                "Many speakers have a button showing a crossed-out microphone."),
            step(Sign.UNPLUG, lang, "Oppure stacca la spina",
                "Finché resti lì: quando vai via riattaccala.",
                "Or unplug it",
                "While you stay there: plug it back in when you leave."),
            message(lang));
    }

    /** Passi per un apparecchio della rete di cui non si è capito nulla. */
    public static List<Step> forUnknown(Lang lang) {
        return list(
            step(Sign.SEARCH, lang, "È uno dei tuoi?",
                "Tocca «Localizza» e spegni una cosa alla volta: quando smette di rispondere è "
                + "lui, e puoi dargli un nome con «Lo conosco».",
                "Is it one of yours?",
                "Tap “Locate” and switch off one thing at a time: when it stops answering, that "
                + "is the one, and you can name it with “I know it”."));
    }

    /** Passi per una telecamera che si fa sentire via radio: rete propria o Bluetooth. */
    public static List<Step> forRadioCamera(Lang lang) {
        return list(follow(lang), photo(lang), cover(lang), call(lang), message(lang));
    }

    /** Passi quando la ricerca ottica ha trovato davvero un obiettivo. */
    public static List<Step> forLens(Lang lang) {
        return list(photo(lang), cover(lang), call(lang), unplug(lang), message(lang));
    }

    /** Passi per un tracker; following: lo stesso è stato visto in luoghi diversi. */
    public static List<Step> forTracker(boolean following, Lang lang) {
        Step bags = step(Sign.TAG, lang, "Guarda tra le tue cose",
            "Borse, tasche, giacche, fodere e auto.",
            "Look through your things",
            "Bags, pockets, jackets, linings and car.");
        if (following) {
            return list(
                step(Sign.CALL, lang, "Temi che qualcuno ti segua? Chiama il 112",
                    "Prima di toglierlo o spegnerlo: chi l'ha messo può accorgersene, e il "
                    + "tracker serve come prova.",
                    "Afraid someone is following you? Call the emergency number (112 in Europe)",
                    "Before removing it or switching it off: whoever planted it may notice, "
                    + "and the tracker is evidence."),
                follow(lang), bags,
                step(Sign.WALK, lang, "Non tornare a casa con il tracker addosso",
                    "Vai in un posto con altre persone.",
                    "Do not go home with the tracker on you",
                    "Go somewhere with other people around."));
        }
        return list(follow(lang), bags,
            step(Sign.WALK, lang, "Spostati e ricontrolla",
                "Se lo ritrovo anche in un altro posto, ti avviso che ti sta seguendo.",
                "Move and check again",
                "If I find it in another place too, I will warn you that it is following "
                + "you."));
    }

    /** Passi quando il problema è la rete stessa. */
    public static List<Step> forNetwork(Lang lang) {
        return list(
            step(Sign.CELLULAR, lang, "Per le cose delicate usa i dati mobili",
                "Banca, acquisti e password: oppure usa una VPN.",
                "Use mobile data for sensitive things",
                "Banking, shopping and passwords: or use a VPN."),
            step(Sign.WIFI, lang, "Controlla a che rete è collegato il telefono",
                "Scegli quella con la password, chiedendo il nome esatto a chi ti ospita.",
                "Check which network the phone is connected to",
                "Choose the one with the password, asking your host for its exact name."));
    }

    private static Step closeOpening(Lang lang) {
        return step(Sign.WIFI, lang, "Togli l'apertura nelle impostazioni del router",
            "Nella pagina del router cancella questa voce: di solito sta sotto «UPnP» o «Port "
            + "forwarding». Se il router non è tuo, chiedilo a chi lo gestisce.",
            "Remove the opening in the router's settings",
            "In the router's page delete this entry: it is usually under “UPnP” or “Port "
            + "forwarding”. If the router is not yours, ask whoever manages it.");
    }

    /** Passi quando il router lascia raggiungere da Internet questo stesso telefono. */
    public static List<Step> forExposedPhone(Lang lang) {
        return list(closeOpening(lang));
    }

    /**
     * Passi per un apparecchio che il router lascia raggiungere da Internet. known: l'utente ha
     * detto di conoscerlo, quindi non c'è nulla da documentare o da chiedere a chi ospita.
     */
    public static List<Step> forExposed(boolean known, boolean camera, Lang lang) {
        Step close = closeOpening(lang);
        Step password = step(Sign.ADMIN, lang, "Se l'apparecchio è tuo, cambia la password",
            "Quella di fabbrica la conoscono tutti. Installa anche gli aggiornamenti.",
            "If the device is yours, change its password",
            "Everybody knows the factory one. Install the updates too.");
        if (known) {
            return list(close, password);
        }
        if (camera) {
            return list(photo(lang), cover(lang), call(lang), message(lang), close, password);
        }
        return list(message(lang), close, password);
    }
}
