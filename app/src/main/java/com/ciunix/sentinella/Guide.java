package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * La guida: tutte le spiegazioni e i passi dell'app, in un posto solo e in due lingue. Ogni
 * capitolo è fatto di parti: passi da fare (come si cerca, come si usa) e cose da sapere (che
 * cosa vedo, che cosa no, perché). Che cosa fare con una cosa trovata sta in Advice: qui si
 * richiama, non si riscrive.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Guide {

    /** Un capitolo. */
    public enum Topic {
        START, RADAR, WIFI, BLUETOOTH, TRACKERS, LOOK, FOUND, LIMITS, WATCH, HISTORY, DATA
    }

    /** Una parte di un capitolo, con il suo titoletto. */
    public static class Part {
        /** Vero per i passi da fare in ordine, falso per le cose da sapere. */
        public final boolean tutorial;
        public final String heading;
        public final List<Advice.Step> steps;

        Part(boolean tutorial, String heading, List<Advice.Step> steps) {
            this.tutorial = tutorial;
            this.heading = heading;
            this.steps = steps;
        }
    }

    private Guide() {
    }

    public static String title(Topic topic, Lang lang) {
        switch (topic) {
            case START:
                return lang.pick("Per cominciare", "Getting started");
            case RADAR:
                return lang.pick("Leggere il radar", "Reading the radar");
            case WIFI:
                return "Wi-Fi";
            case BLUETOOTH:
                return "Bluetooth";
            case TRACKERS:
                return lang.pick("Tracker", "Trackers");
            case LOOK:
                return lang.pick("Cercare a vista", "Looking around");
            case FOUND:
                return lang.pick("Se trovi qualcosa", "If you find something");
            case LIMITS:
                return lang.pick("Che cosa non vedo", "What I cannot see");
            case WATCH:
                return lang.pick("Controllo continuo", "Continuous check");
            case HISTORY:
                return lang.pick("Storico", "History");
            default:
                return lang.pick("I tuoi dati", "Your data");
        }
    }

    /** Una riga per l'indice: che cosa saprai dopo averlo letto. */
    public static String promise(Topic topic, Lang lang) {
        switch (topic) {
            case START:
                return lang.pick("Da dove partire appena arrivi in un posto nuovo.",
                    "Where to begin as soon as you arrive somewhere new.");
            case RADAR:
                return lang.pick("Che cosa dice il radar e come si arriva a un apparecchio.",
                    "What the radar tells you and how to walk up to a device.");
            case WIFI:
                return lang.pick("Chi c'è nella rete, chi va e viene, che cosa è aperto.",
                    "Who is on the network, who comes and goes, what is open.");
            case BLUETOOTH:
                return lang.pick("Che cosa si sente via Bluetooth e quando è da guardare.",
                    "What can be heard over Bluetooth and when to look at it.");
            case TRACKERS:
                return lang.pick("Come si cerca un tracker e come si capisce se ti segue.",
                    "How to search for a tracker and tell whether it follows you.");
            case LOOK:
                return lang.pick("Dove guardare, come si cerca un obiettivo, il controllo "
                    + "guidato.",
                    "Where to look, how to find a lens, the guided check.");
            case FOUND:
                return lang.pick("Che cosa fare subito, un passo alla volta.",
                    "What to do right away, one step at a time.");
            case LIMITS:
                return lang.pick("Ciò che mi sfugge, e perché devi guardare anche tu.",
                    "What escapes me, and why you should look too.");
            case WATCH:
                return lang.pick("Come ti avviso mentre dormi o sei fuori, e i suoni.",
                    "How I warn you while you sleep or are out, and the sounds.");
            case HISTORY:
                return lang.pick("Chi ho sentito negli ultimi sette giorni, e quando.",
                    "Who I heard in the last seven days, and when.");
            default:
                return lang.pick("Che cosa resta sul telefono e che cosa esce solo se lo "
                    + "condividi tu.",
                    "What stays on the phone and what leaves only if you share it.");
        }
    }

    /** La riga che apre il capitolo. */
    public static String intro(Topic topic, Lang lang) {
        switch (topic) {
            case START:
                return lang.pick("Guardo la rete e i segnali radio; la stanza la guardiamo "
                    + "insieme. Bastano pochi minuti.",
                    "I look at the network and the radio signals; we look at the room "
                    + "together. It takes a few minutes.");
            case RADAR:
                return lang.pick("Il radar dice quanto è vicino un segnale, non da che parte "
                    + "arriva.",
                    "The radar tells how close a signal is, not which way it comes from.");
            case WIFI:
                return lang.pick("La rete a cui è collegato il telefono, il suo router e le "
                    + "reti nei paraggi.",
                    "The network the phone is connected to, its router and the networks "
                    + "nearby.");
            case BLUETOOTH:
                return lang.pick("Cuffie, orologi, telefoni, TV: ciò che si annuncia via "
                    + "Bluetooth vicino a te.",
                    "Headphones, watches, phones, TVs: whatever announces itself over "
                    + "Bluetooth near you.");
            case TRACKERS:
                return lang.pick("AirTag, SmartTag, Tile, Chipolo, Pebblebee e gli altri che si "
                    + "annunciano via Bluetooth, entro qualche metro da te.",
                    "AirTag, SmartTag, Tile, Chipolo, Pebblebee and the others that announce "
                    + "themselves over Bluetooth, within a few metres of you.");
            case LOOK:
                return lang.pick("Ciò che è spento o registra su scheda in rete non compare: si "
                    + "trova solo guardando. Bastano cinque minuti.",
                    "Whatever is off or records to a card does not show up on the network: "
                    + "only looking will find it. Five minutes are enough.");
            case FOUND:
                return lang.pick("Prima la tua sicurezza, poi le prove. Non smontare nulla: si "
                    + "perdono le prove e ci si può fare male.",
                    "Your safety first, then the evidence. Do not take anything apart: the "
                    + "evidence is lost and you can get hurt.");
            case LIMITS:
                return lang.pick("Non posso dirti che un posto è sicuro, solo che cosa ho "
                    + "trovato. Ecco ciò che mi sfugge.",
                    "I cannot tell you that a place is safe, only what I found. Here is "
                    + "what escapes me.");
            case WATCH:
                return lang.pick("Mentre dormi o sei fuori guardo la rete da solo, e ti avviso "
                    + "se arriva qualcosa.",
                    "While you sleep or are out I watch the network on my own, and warn you "
                    + "if something turns up.");
            case HISTORY:
                return lang.pick("Segno i Bluetooth e i tracker che sento, e chi entra o esce "
                    + "dalla rete. Dico quando li ho sentiti, non quando sono arrivati o andati "
                    + "via.",
                    "I record the Bluetooth devices and trackers I hear, and who joins or leaves "
                    + "the network. I say when I heard them, not when they arrived or left.");
            default:
                return lang.pick("Tutto resta sul telefono: nessun dato esce dalla rete "
                    + "locale.",
                    "Everything stays on the phone: no data leaves the local network.");
        }
    }

    /** L'ordine dell'indice: prima che cosa fare se si trova qualcosa. */
    public static List<Topic> order() {
        List<Topic> all = new ArrayList<Topic>();
        Collections.addAll(all, Topic.FOUND, Topic.START, Topic.RADAR, Topic.WIFI,
            Topic.BLUETOOTH, Topic.TRACKERS, Topic.LOOK, Topic.LIMITS, Topic.WATCH, Topic.HISTORY,
            Topic.DATA);
        return Collections.unmodifiableList(all);
    }

    /** Il capitolo che segue nell'indice, oppure null dopo l'ultimo. */
    public static Topic next(Topic topic) {
        List<Topic> all = order();
        int index = all.indexOf(topic);
        if (index < 0 || index + 1 >= all.size()) {
            return null;
        }
        return all.get(index + 1);
    }

    /** La sezione in cui si fa ciò che il capitolo spiega, oppure null se non ce n'è una. */
    public static Section sectionOf(Topic topic) {
        switch (topic) {
            case START:
            case WATCH:
            case HISTORY:
                return Section.CHECK;
            case RADAR:
            case LOOK:
                return Section.ROOM;
            case WIFI:
                return Section.WIFI;
            case BLUETOOTH:
                return Section.BLUETOOTH;
            case TRACKERS:
                return Section.TRACKERS;
            default:
                return null;
        }
    }

    /** Il capitolo di una sezione: lo apre il punto interrogativo in alto. */
    public static Topic of(Section section) {
        switch (section) {
            case WIFI:
                return Topic.WIFI;
            case BLUETOOTH:
                return Topic.BLUETOOTH;
            case TRACKERS:
                return Topic.TRACKERS;
            case ROOM:
                return Topic.LOOK;
            default:
                return Topic.START;
        }
    }

    /** I passi di un capitolo, tutti di seguito. */
    public static List<Advice.Step> steps(Topic topic, Lang lang) {
        List<Advice.Step> all = new ArrayList<Advice.Step>();
        for (Part part : parts(topic, lang)) {
            all.addAll(part.steps);
        }
        return all;
    }

    /** Le parti di un capitolo, nell'ordine in cui si leggono. */
    public static List<Part> parts(Topic topic, Lang lang) {
        switch (topic) {
            case START:
                return start(lang);
            case RADAR:
                return radar(lang);
            case WIFI:
                return wifi(lang);
            case BLUETOOTH:
                return bluetooth(lang);
            case TRACKERS:
                return trackers(lang);
            case LOOK:
                return look(lang);
            case FOUND:
                return found(lang);
            case LIMITS:
                return limits(lang);
            case WATCH:
                return watch(lang);
            case HISTORY:
                return history(lang);
            default:
                return data(lang);
        }
    }

    /**
     * Il radar d'esempio del capitolo sul radar: una telecamera da guardare nella stanza, il tuo
     * telefono accanto, una TV più lontana e un apparecchio collegato al router, che non si sente.
     */
    public static List<Radar.Blip> example(Lang lang) {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        blips.add(blip("esempio:1", lang.pick("Telecamera", "Camera"), Symbol.CAMERA,
            Waves.Tone.ALERT, -62));
        blips.add(blip("esempio:2", lang.pick("Il tuo orologio", "Your watch"), Symbol.WATCH,
            Waves.Tone.OWN, -48));
        blips.add(blip("esempio:3", "TV", Symbol.TV, Waves.Tone.NORMAL, -80));
        blips.add(blip("esempio:4", lang.pick("Presa smart", "Smart plug"), Symbol.SMART,
            Waves.Tone.NORMAL, Radar.UNHEARD));
        return blips;
    }

    private static Radar.Blip blip(String key, String label, Symbol symbol, Waves.Tone tone,
                                   int rssi) {
        Radar.Blip blip = new Radar.Blip();
        blip.key = key;
        blip.label = label;
        blip.symbol = symbol;
        blip.tone = tone;
        blip.rssi = rssi;
        return blip;
    }

    // ---------------------------------------------------------------- aiuti

    private static Advice.Step step(Advice.Sign sign, Lang lang, String title, String text,
                                    String titleEn, String textEn) {
        return new Advice.Step(sign, lang.pick(title, titleEn), lang.pick(text, textEn));
    }

    private static Part how(String heading, Advice.Step... steps) {
        return new Part(true, heading, list(steps));
    }

    private static Part how(String heading, List<Advice.Step> steps) {
        return new Part(true, heading, steps);
    }

    private static Part why(String heading, Advice.Step... steps) {
        return new Part(false, heading, list(steps));
    }

    private static List<Advice.Step> list(Advice.Step... steps) {
        List<Advice.Step> all = new ArrayList<Advice.Step>();
        Collections.addAll(all, steps);
        return Collections.unmodifiableList(all);
    }

    private static List<Part> parts(Part... parts) {
        List<Part> all = new ArrayList<Part>();
        Collections.addAll(all, parts);
        return Collections.unmodifiableList(all);
    }

    // ---------------------------------------------------------------- per cominciare

    private static List<Part> start(Lang lang) {
        return parts(
            how(lang.pick("I primi minuti", "The first minutes"),
                step(Advice.Sign.WIFI, lang, "Collega il telefono al Wi-Fi del posto",
                    "Quello che ti hanno dato, con la password. Solo da lì vedo gli apparecchi "
                    + "collegati alla rete.",
                    "Connect the phone to the place's Wi-Fi",
                    "The one you were given, with the password. Only from there can I see the "
                    + "devices connected to the network."),
                step(Advice.Sign.SEARCH, lang, "Tocca «Controlla»",
                    "In circa un minuto guardo la rete, le reti Wi-Fi nei paraggi e il "
                    + "Bluetooth. Puoi lasciare aperta l'app.",
                    "Tap “Check”",
                    "In about a minute I look at the network, the Wi-Fi networks nearby and "
                    + "Bluetooth. You can leave the app open."),
                step(Advice.Sign.HELP, lang, "Guarda prima «Da guardare»",
                    "In ogni sezione ciò che è sospetto viene per primo. Il numero sulla barra "
                    + "laterale dice quante cose guardare in quella sezione.",
                    "Look at “To look at” first",
                    "In every section the suspicious things come first. The number on the side "
                    + "bar tells how many things to look at in that section."),
                step(Advice.Sign.TAG, lang, "Cerca i tracker",
                    "Nella sezione Tracker: un tracker può restare in silenzio per qualche "
                    + "istante, quindi se hai un dubbio ripeti la ricerca.",
                    "Search for trackers",
                    "In the Trackers section: a tracker can stay silent for a moment, so if in "
                    + "doubt search again."),
                step(Advice.Sign.CAMERA, lang, "Poi guarda la stanza",
                    "Ciò che non trasmette si trova solo guardando: in Stanza ti aiuto con la "
                    + "torcia e con un controllo guidato di circa dieci minuti.",
                    "Then look at the room",
                    "What does not transmit can only be found by looking: in Room I help you "
                    + "with the torch and with a guided check of about ten minutes.")),
            why(lang.pick("Da sapere", "Good to know"),
                step(Advice.Sign.EYE_OFF, lang, "Nessun sospetto non vuol dire posto sicuro",
                    "L'esito migliore è «Nessun sospetto trovato»: non vedo ciò che è spento o "
                    + "nascosto bene. Per questo guarda anche tu.",
                    "No suspicion does not mean a safe place",
                    "The best outcome is “Nothing suspicious found”: I cannot see what is off "
                    + "or well hidden. That is why you should look too."),
                step(Advice.Sign.DEVICES, lang, "Che cosa non ho potuto controllare",
                    "Se mancano il Wi-Fi, il Bluetooth o il permesso «Posizione», l'esito lo "
                    + "dice e ti mostra come rimediare.",
                    "What I could not check",
                    "If Wi-Fi, Bluetooth or the “Location” permission are missing, the outcome "
                    + "says so and shows you how to fix it."),
                step(Advice.Sign.GLOBE, lang, "Perché serve la «Posizione»",
                    "Android la richiede per leggere le reti Wi-Fi nei paraggi e cercare i "
                    + "tracker, e deve essere accesa anche sul telefono. Non registro dove sei.",
                    "Why “Location” is needed",
                    "Android requires it to read nearby Wi-Fi networks and search for trackers, "
                    + "and it must be on in the phone too. I do not record where you are."),
                step(Advice.Sign.HELP, lang, "Il punto interrogativo",
                    "In alto nelle pagine: apre questa guida al capitolo che le spiega.",
                    "The question mark",
                    "At the top of the pages: it opens this guide at the chapter that "
                    + "explains them."),
                step(Advice.Sign.TECHNICAL, lang, "Semplice o Tecnica",
                    "Semplice: icone grandi e poche parole. Tecnica: indirizzi, porte, potenza "
                    + "del segnale e canali. Si cambia con l'icona in alto.",
                    "Simple or Technical",
                    "Simple: big icons and few words. Technical: addresses, ports, signal "
                    + "strength and channels. Switch with the icon at the top."),
                step(Advice.Sign.GLOBE, lang, "Lingua",
                    "Vale per le schermate, gli esiti e le notifiche. I dettagli tecnici già "
                    + "salvati cambiano lingua al prossimo controllo completo.",
                    "Language",
                    "It applies to screens, outcomes and notifications. Technical details "
                    + "already saved change language at the next full check.")));
    }

    // ---------------------------------------------------------------- radar

    private static List<Part> radar(Lang lang) {
        return parts(
            why(lang.pick("Come si legge", "How to read it"),
                step(Advice.Sign.RADAR, lang, "Al centro ci sei tu",
                    "Ogni punto è un apparecchio o una rete che il telefono sente. Toccalo per "
                    + "sapere che cos'è.",
                    "You are at the centre",
                    "Every dot is a device or a network the phone can hear. Tap it to find out "
                    + "what it is."),
                step(Advice.Sign.WAVES, lang, "Più è vicino al centro, più il segnale è forte",
                    "I cerchi sono quattro: a pochi passi, nella stanza, nei paraggi, lontano. "
                    + "Nella grafica tecnica: da -55, -70 e -85 dBm.",
                    "The closer to the centre, the stronger the signal",
                    "There are four rings: a few steps away, in the room, nearby, far away. In "
                    + "the technical view: from -55, -70 and -85 dBm."),
                step(Advice.Sign.DEVICES, lang, "Non sono metri",
                    "Muri, mobili e persone, anche il tuo corpo, indeboliscono il segnale: un "
                    + "apparecchio dietro un muro sembra più lontano di quanto è.",
                    "They are not metres",
                    "Walls, furniture and people, your own body too, weaken the signal: a "
                    + "device behind a wall seems farther away than it is."),
                step(Advice.Sign.LOCATE, lang, "Non so da che parte",
                    "Il telefono misura solo la forza. Dove sta un punto lungo il cerchio serve "
                    + "solo a non sovrapporli: la direzione la scopri girandoti.",
                    "I do not know which way",
                    "The phone only measures strength. Where a dot sits along its ring only "
                    + "keeps dots apart: you find the direction by turning around."),
                step(Advice.Sign.ALERT, lang, "I colori",
                    "Rosso e arancio: da guardare. Verde: tuoi o conosciuti. Grigio: il resto. "
                    + "Il segno sul disegno, «!» o la spunta, dice lo stesso senza colori.",
                    "The colours",
                    "Red and amber: to look at. Green: yours or known. Grey: the rest. The mark "
                    + "on the icon, “!” or the tick, says the same without colours."),
                step(Advice.Sign.ROUTER, lang, "Punti vuoti sul bordo",
                    "Distanza non misurabile: sono collegati al router, e Android mi fa sentire "
                    + "solo il router. Si trovano per esclusione, come spiego qui sotto.",
                    "Hollow dots on the rim",
                    "Distance not measurable: they are connected to the router, and Android "
                    + "only lets me hear the router. They are found by elimination, see below."),
                step(Advice.Sign.CLOCK, lang, "Le reti Wi-Fi si aggiornano piano",
                    "Android concede quattro ricerche Wi-Fi ogni due minuti, circa una ogni "
                    + "mezzo minuto. La rete collegata si rilegge ogni 3 secondi circa.",
                    "Wi-Fi networks update slowly",
                    "Android allows four Wi-Fi scans every two minutes, about one every half "
                    + "minute. The connected network is read again every 3 seconds or so."),
                step(Advice.Sign.BLUETOOTH, lang, "Il Bluetooth si muove dal vivo",
                    "Alcuni apparecchi però si fanno sentire solo ogni paio di secondi.",
                    "Bluetooth moves live",
                    "Some devices, though, only make themselves heard every couple of "
                    + "seconds.")),
            how(lang.pick("Come si localizza un segnale", "How to locate a signal"),
                step(Advice.Sign.LOCATE, lang, "Tocca «Localizza»",
                    "Sotto il radar, o sul pulsante tondo accanto a un nome: si apre un radar "
                    + "grande con quella cosa sola.",
                    "Tap “Locate”",
                    "Under the radar, or on the round button next to a name: a large radar "
                    + "opens with that one thing."),
                step(Advice.Sign.WALK, lang, "Cammina piano",
                    "Un cerchio luminoso dice a che distanza è, non da che parte. Se il punto va "
                    + "verso il centro ti stai avvicinando.",
                    "Walk slowly",
                    "A glowing ring tells how far it is, not which way. If the dot moves "
                    + "towards the centre you are getting closer."),
                step(Advice.Sign.CLOCK, lang, "Per il Wi-Fi fermati in ogni punto",
                    "Uso le poche ricerche dove ti fermi: fai qualche passo, poi fermati per un "
                    + "secondo. Ti dico fra quanti secondi arriva la prossima misura.",
                    "For Wi-Fi, stop at each spot",
                    "I spend the few scans where you stop: take a few steps, then hold still "
                    + "for a second. I tell you how many seconds until the next reading."),
                step(Advice.Sign.WALK, lang, "Gira piano su te stesso",
                    "Telefono contro il petto: il tuo corpo fa da schermo a ciò che arriva da "
                    + "dietro. Per il Wi-Fi a tappe, quando te lo dico. Poi segui la freccia.",
                    "Turn slowly on the spot",
                    "Phone against your chest: your body shields what comes from behind. For "
                    + "Wi-Fi in stops, when I tell you. Then follow the arrow.")),
            why(lang.pick("Mentre cerchi", "While you search"),
                step(Advice.Sign.WAVES, lang, "Piccole differenze sono rumore",
                    "Sotto i 4 dB è «come prima», fra 4 e 8 dB è solo un «forse»: fai ancora "
                    + "qualche passo nella stessa direzione.",
                    "Small differences are noise",
                    "Under 4 dB it is “same as before”, between 4 and 8 dB only a “maybe”: take "
                    + "a few more steps in the same direction."),
                step(Advice.Sign.SEARCH, lang, "Uguale da tutte le parti?",
                    "Forse sei a un passo dalla sorgente, oppure ci sono troppi riflessi. "
                    + "Spostati di qualche passo e ricomincia.",
                    "The same on every side?",
                    "You may be a step from the source, or there are too many reflections. "
                    + "Move a few steps and start again."),
                step(Advice.Sign.LOCATE, lang, "Se la bussola non risponde",
                    "Disegna un otto nell'aria con il telefono, lontano da oggetti di metallo. "
                    + "Senza bussola non so da che parte guardi: avvicinati e basta.",
                    "If the compass does not respond",
                    "Draw a figure of eight in the air with the phone, away from metal objects. "
                    + "Without a compass I do not know where you face: just get closer."),
                step(Advice.Sign.VOLUME, lang, "Il beep",
                    "Accelera e sale di tono mentre ti avvicini, come un sensore di "
                    + "parcheggio. Tace se il segnale si perde.",
                    "The beep",
                    "It speeds up and rises in pitch as you get closer, like a parking sensor. "
                    + "It stops if the signal is lost."),
                step(Advice.Sign.EYE_OFF, lang, "Se non lo sento più",
                    "È lontano, spento, oppure ha cambiato identità. Torna dove si sentiva.",
                    "If I no longer hear it",
                    "It is far away, off, or it changed identity. Go back to where it could be "
                    + "heard.")),
            how(lang.pick("Come si trova un apparecchio che il telefono non sente",
                "How to find a device the phone cannot hear"),
                step(Advice.Sign.ROUTER, lang, "Perché non lo sento",
                    "È collegato al router: il telefono parla con il router, non con lui. Però "
                    + "posso chiedergli se risponde ancora.",
                    "Why I cannot hear it",
                    "It is connected to the router: the phone talks to the router, not to it. "
                    + "But I can ask whether it still answers."),
                step(Advice.Sign.LOCATE, lang, "Apri «Localizza»",
                    "Il radar pulsa a ogni sua risposta. Tieni la pagina aperta mentre cerchi.",
                    "Open “Locate”",
                    "The radar pulses at each of its answers. Keep the page open while you "
                    + "search."),
                step(Advice.Sign.UNPLUG, lang, "Stacca una spina alla volta",
                    "Spegni o stacca un apparecchio, guarda se il radar pulsa ancora, poi "
                    + "passa al prossimo. Senza smontare nulla.",
                    "Unplug one thing at a time",
                    "Switch off or unplug one device, see whether the radar still pulses, then "
                    + "move on to the next. Without taking anything apart."),
                step(Advice.Sign.VOLUME, lang, "Quando smette di rispondere, è lui",
                    "Te lo dico anche con un suono. Se non ne ho la certezza, aspetta un minuto "
                    + "e riprova: i telefoni in risparmio saltano qualche risposta.",
                    "When it stops answering, that is the one",
                    "I tell you with a sound too. If I am not sure, wait a minute and try "
                    + "again: phones saving power skip some answers."),
                step(Advice.Sign.BLUETOOTH, lang, "Se manda anche un segnale suo",
                    "Alcuni apparecchi hanno anche il Bluetooth o una rete propria: se lo "
                    + "riconosco, puoi seguirlo come gli altri.",
                    "If it also sends its own signal",
                    "Some devices also have Bluetooth or a network of their own: if I recognise "
                    + "it, you can follow it like the others."),
                step(Advice.Sign.UNPLUG, lang, "Poi rimetti tutto com'era",
                    "Tranne ciò che non ti convince: quello può restare staccato finché resti "
                    + "lì.",
                    "Then put everything back",
                    "Except what does not convince you: that can stay unplugged while you stay "
                    + "there.")));
    }

    // ---------------------------------------------------------------- Wi-Fi

    private static List<Part> wifi(Lang lang) {
        return parts(
            how(lang.pick("Come si guarda la rete", "How to look at the network"),
                step(Advice.Sign.WIFI, lang, "Collegati e tocca «Controlla»",
                    "Il controllo completo dura circa un minuto e interroga ogni apparecchio; "
                    + "quello rapido circa 10 secondi e dice chi c'è e chi è uscito.",
                    "Connect and tap “Check”",
                    "The full check takes about a minute and asks every device; the quick one "
                    + "about 10 seconds and tells who is there and who left."),
                step(Advice.Sign.HELP, lang, "Parti da «Da guardare»",
                    "Tocca una riga per la sua scheda: che cos'è, gli indizi, che cosa fare.",
                    "Start from “To look at”",
                    "Tap a row for its card: what it is, the clues, what to do."),
                step(Advice.Sign.DEVICES, lang, "Dai un nome a ciò che conosci",
                    "Con «Lo conosco»: lo riconoscerai sempre e non te lo segnalerò più.",
                    "Name what you know",
                    "With “I know it”: you will always recognise it and I will not report it "
                    + "again.")),
            why(lang.pick("Che cosa vedo", "What I see"),
                step(Advice.Sign.DEVICES, lang, "Ogni apparecchio della rete",
                    "Con il nome che dichiara, la marca e lo stato. La marca viene da un elenco "
                    + "dentro l'app: nessuna richiesta esce dal telefono.",
                    "Every device on the network",
                    "With the name it declares, its maker and its state. The maker comes from a "
                    + "list inside the app: no request leaves the phone."),
                step(Advice.Sign.SEARCH, lang, "Il nome lo sceglie chi l'ha installato",
                    "Mi aiuta a capire che cos'è, ma un nome rassicurante non toglie mai un "
                    + "sospetto.",
                    "The name is chosen by whoever installed it",
                    "It helps me tell what it is, but a reassuring name never removes a "
                    + "suspicion."),
                step(Advice.Sign.CAMERA, lang, "Un indizio non è una prova",
                    "Una porta da telecamera, da sola, fa dire al massimo «possibile "
                    + "telecamera, da verificare». Resta da verificare finché non la vedi tu.",
                    "A clue is not proof",
                    "A camera port alone makes me say at most “possible camera, to be "
                    + "checked”. It stays to be checked until you see it."),
                step(Advice.Sign.DEVICES, lang, "Non li conosci ancora",
                    "Di solito sono telefoni e computer di altre persone. Non identificato non "
                    + "vuol dire innocuo: se sono troppi per il posto, guarda la stanza.",
                    "You do not know them yet",
                    "They are usually other people's phones and computers. Unidentified does "
                    + "not mean harmless: if there are too many for the place, look around."),
                step(Advice.Sign.ROUTER, lang, "«La rete è cambiata»",
                    "Se la stessa rete ha un router diverso, o DNS diversi dalle altre volte. "
                    + "Spesso è un router nuovo o un altro posto con lo stesso nome; può anche "
                    + "essere un router finto. Finché non è chiaro, niente banca e password.",
                    "“The network has changed”",
                    "If the same network has a different router, or DNS servers different from "
                    + "the other times. Often it is a new router or another place with the same "
                    + "name; it may also be a fake router. Until it is clear, no banking or "
                    + "passwords."),
                step(Advice.Sign.CHECKLIST, lang, "«Lo conosco» vale per l'indirizzo MAC",
                    "Un altro apparecchio che prende lo stesso IP non eredita il nome. Un MAC "
                    + "generato a caso può cambiare: allora ricompare come nuovo.",
                    "“I know it” goes by MAC address",
                    "Another device taking the same IP does not inherit the name. A random MAC "
                    + "may change: then it shows up as new."),
                step(Advice.Sign.ADMIN, lang, "Pagina di amministrazione",
                    "La apro solo se lo chiedi, e non provo password: entra solo se è tuo o te "
                    + "l'hanno data. Molte telecamere si comandano solo dall'app di chi le fa.",
                    "Administration page",
                    "I open it only if you ask, and I try no passwords: go in only if it is "
                    + "yours or you were given it. Many cameras only work from their maker's "
                    + "app."),
                step(Advice.Sign.CAMERA, lang, "Il video di una telecamera tua",
                    "Su una telecamera che hai segnato come tua, «Mostra il video» usa l'indirizzo "
                    + "e le credenziali che conosci, una volta sola, e solo in rete locale.",
                    "The video of your own camera",
                    "On a camera you marked as yours, “Show the video” uses the address and "
                    + "credentials you know, once only, and only on the local network.")),
            why(lang.pick("Sapere di più di un apparecchio", "Learn more about a device"),
                step(Advice.Sign.TECHNICAL, lang, "Informazioni tecniche",
                    "In fondo a ogni scheda, sempre al livello esperto: indirizzi, produttore, "
                    + "nomi, servizi, certificati. «Copia tutto» li mette negli appunti.",
                    "Technical information",
                    "At the bottom of every card, always at expert level: addresses, maker, "
                    + "names, services, certificates. “Copy all” puts them on the clipboard."),
                step(Advice.Sign.WAVES, lang, "Ping",
                    "Gli chiedo ogni secondo se risponde, e in quanto tempo. Con il beep stacchi "
                    + "una spina alla volta senza guardare: quando tace, probabilmente era la "
                    + "sua. Chi tace sempre non è per forza spento.",
                    "Ping",
                    "I ask it every second whether it answers, and how fast. With the beep you "
                    + "unplug one thing at a time without looking: when it goes quiet, that was "
                    + "probably its plug. One that never answers is not necessarily off."),
                step(Advice.Sign.SEARCH, lang, "Porte e protocolli",
                    "Quali porte sono aperte e che cosa ci risponde: chiedo soltanto, mai un "
                    + "accesso. Tutte le porte solo su un apparecchio tuo o del posto in cui "
                    + "stai: certi apparecchi economici si bloccano.",
                    "Ports and protocols",
                    "Which ports are open and what answers there: I only ask, never log in. All "
                    + "the ports only on a device of yours or of the place where you are "
                    + "staying: some cheap devices stall."),
                step(Advice.Sign.DEVICES, lang, "Che cosa puoi aprire",
                    "Sotto le porte: la pagina e la sua analisi, il desktop remoto con un'altra "
                    + "app, l'indirizzo da copiare. Lo schermo VNC solo su un apparecchio tuo, "
                    + "segnato «Lo conosco»: la password non la salvo.",
                    "What you can open",
                    "Below the ports: the page and its analysis, remote desktop with another "
                    + "app, the address to copy. The VNC screen only on a device of yours, marked "
                    + "“I know it”: I do not save the password."),
                step(Advice.Sign.ROUTER, lang, "Percorso",
                    "La strada dal telefono all'apparecchio, solo dentro la rete locale: dice se "
                    + "c'è un altro router in mezzo.",
                    "Route",
                    "The path from the phone to the device, only inside the local network: it "
                    + "tells whether there is another router in between."),
                step(Advice.Sign.CHECKLIST, lang, "Togli dall'elenco",
                    "Per chi non è più in rete: cancello la sua storia in questa rete. Vale solo "
                    + "per l'app: se torna, ricompare come nuovo.",
                    "Remove from the list",
                    "For what is no longer on the network: I delete its history on this network. "
                    + "It only concerns the app: if it comes back, it shows up as new.")),
            how(lang.pick("Comandare TV, stereo e clima",
                "Control a TV, stereo or air conditioner"),
                step(Advice.Sign.REMOTE, lang, "Apri la scheda e tocca «Telecomando»",
                    "Solo su ciò che è tuo. Cerco da me come parlargli: TV Samsung, LG, Philips, "
                    + "TCL e con Android, Chromecast, Roku, stereo, climatizzatori Daikin, Gree "
                    + "ed ECHONET Lite, interruttori Shelly.",
                    "Open the card and tap “Remote control”",
                    "Only on what is yours. I find out by myself how to talk to it: Samsung, LG, "
                    + "Philips, TCL and Android TVs, Chromecast, Roku, stereos, Daikin, Gree and "
                    + "ECHONET Lite air conditioners, Shelly switches."),
                step(Advice.Sign.HELP, lang, "La prima volta può chiedere a te",
                    "Una TV può domandare sul suo schermo se accettare questo telefono, o mostrare "
                    + "un codice da scrivere qui. Poi se lo ricorda. Dopo un no, di solito si "
                    + "cambia idea nelle sue impostazioni.",
                    "The first time it may ask you",
                    "A TV may ask on its screen whether to accept this phone, or show a code to "
                    + "type here. Then it remembers. After a no, you usually change your mind in "
                    + "its settings."),
                step(Advice.Sign.CHECKLIST, lang, "Un tocco, un comando",
                    "Da me non ripeto nulla. «Ricevuto» vuol dire che l'apparecchio ha confermato; "
                    + "«Inviato» che non dà conferme: guarda se l'ha fatto.",
                    "One tap, one command",
                    "I repeat nothing by myself. “Received” means the device confirmed; “Sent” "
                    + "that it gives no confirmation: look whether it did it."),
                step(Advice.Sign.GLOBE, lang, "Se non so come comandarlo",
                    "Molti climatizzatori e apparecchi smart obbediscono solo ai server di chi li "
                    + "fa: con quelli non parlo, serve la loro app. Se conosci un comando che "
                    + "accetta dalla rete di casa, fatti un pulsante.",
                    "If I do not know how to control it",
                    "Many air conditioners and smart devices only obey their maker's servers: I "
                    + "do not talk to those, you need their app. If you know a command it accepts "
                    + "from the home network, make a button.")),
            how(lang.pick("Fermare un apparecchio dal router", "Stop a device from the router"),
                step(Advice.Sign.PHOTO, lang, "Prima le prove",
                    "Se è una telecamera, fotografala com'è: chi la guarda può accorgersi che si "
                    + "è staccata.",
                    "Evidence first",
                    "If it is a camera, photograph it as it is: whoever watches may notice it "
                    + "went offline."),
                step(Advice.Sign.ROUTER, lang, "Lo fa il router, con la sua password",
                    "Nella scheda tocca «Sospendi Internet» o «Blocca dal router»: trovi "
                    + "l'indirizzo da copiare e i passi. Se il router non è tuo, chiedi a chi ti "
                    + "ospita.",
                    "The router does it, with its password",
                    "On the card tap “Pause its Internet” or “Block from the router”: you find "
                    + "the address to copy and the steps. If the router is not yours, ask your "
                    + "host."),
                step(Advice.Sign.GLOBE, lang, "Che cosa cambia",
                    "Sospeso, non esce più su Internet. Bloccato, di solito non entra più in "
                    + "rete: alcuni router gli tolgono solo Internet. In ogni caso resta acceso, "
                    + "e se registra su una scheda di memoria continua.",
                    "What changes",
                    "Paused, it no longer reaches the Internet. Blocked, it usually no longer "
                    + "gets on the network: some routers only take its Internet away. Either way "
                    + "it stays on, and if it records on a memory card it goes on."),
                step(Advice.Sign.WAVES, lang, "Controlla, e se serve torna indietro",
                    "Se il router lo tiene fuori dalla rete, il ping tace. Se gli toglie solo "
                    + "Internet, da qui non si vede. Si torna indietro dallo stesso posto, nel "
                    + "router.",
                    "Check, and undo it if needed",
                    "If the router keeps it off the network, the ping goes quiet. If it only "
                    + "takes its Internet away, that cannot be seen from here. You undo it in the "
                    + "same place, in the router.")),
            why(lang.pick("Aperto verso Internet", "Open to the Internet"),
                step(Advice.Sign.GLOBE, lang, "Chiedo al router che cosa lascia entrare",
                    "Nel controllo completo: quali porte apre verso Internet e verso chi. Leggo "
                    + "soltanto: nel router non cambio nulla, e da Internet non provo.",
                    "I ask the router what it lets in",
                    "In the full check: which ports it opens to the Internet and to whom. I "
                    + "only read: I change nothing in the router, and I do not try from the "
                    + "Internet."),
                step(Advice.Sign.EYE_OFF, lang, "Il silenzio non dimostra nulla",
                    "Su molti router la funzione è spenta, le porte aperte a mano possono "
                    + "mancare, e molte telecamere si collegano da sole al loro produttore.",
                    "Silence proves nothing",
                    "On many routers the feature is off, ports opened by hand may be missing, "
                    + "and many cameras connect by themselves to their maker."),
                step(Advice.Sign.CHECKLIST, lang, "Elenco a metà o negato",
                    "Se il router ne nasconde una parte o non mi lascia leggerlo, non so se ci "
                    + "sono porte aperte, e lo dico.",
                    "List incomplete or refused",
                    "If the router hides part of it or does not let me read it, I do not know "
                    + "whether ports are open, and I say so."),
                step(Advice.Sign.GLOBE, lang, "Filtro IPv6 spento",
                    "Un apparecchio con un indirizzo IPv6 pubblico si può raggiungere da "
                    + "Internet anche senza porte aperte.",
                    "IPv6 filter off",
                    "A device with a public IPv6 address can be reached from the Internet even "
                    + "with no open ports.")),
            why(lang.pick("Chi va e viene", "Who comes and goes"),
                step(Advice.Sign.CLOCK, lang, "Confronto un controllo con l'altro",
                    "Nessuno mi avvisa quando qualcuno entra o esce: chi entra ed esce nel "
                    + "mezzo può sfuggirmi.",
                    "I compare one check with the next",
                    "Nobody tells me when something joins or leaves: whatever comes and goes "
                    + "in between may escape me."),
                step(Advice.Sign.CLOCK, lang, "Quando un'uscita vale",
                    "Dopo due controlli a vuoto e almeno 2 minuti, oppure dopo 20 minuti di "
                    + "silenzio. I telefoni in risparmio escono e rientrano spesso: è normale.",
                    "When a departure counts",
                    "After two empty checks and at least 2 minutes, or after 20 minutes of "
                    + "silence. Phones saving power often leave and come back: that is normal."),
                step(Advice.Sign.EYE_OFF, lang, "«Non controllavo»",
                    "Fra due controlli lontani più di 45 minuti non so nulla: la striscia lo "
                    + "segna così, mai presente né assente.",
                    "“Not watching”",
                    "Between two checks more than 45 minutes apart I know nothing: the strip "
                    + "marks it that way, never present nor absent."),
                step(Advice.Sign.GUARD, lang, "Per uno storico vero",
                    "Attiva il controllo continuo: guarda la rete ogni 5-10 minuti. Con i soli "
                    + "controlli a mano lo storico ha molti buchi.",
                    "For a real history",
                    "Turn on the continuous check: it looks at the network every 5-10 minutes. "
                    + "With manual checks only, the history has many gaps.")),
            why(lang.pick("Reti vicine", "Nearby networks"),
                step(Advice.Sign.WIFI, lang, "Le reti intorno a te",
                    "Anche quelle a cui il telefono non è collegato. Android le aggiorna ogni "
                    + "mezzo minuto circa.",
                    "The networks around you",
                    "Including those the phone is not connected to. Android updates them about "
                    + "every half minute."),
                step(Advice.Sign.CAMERA, lang, "Reti create da telecamere",
                    "Le riconosco dal nome o dalla marca dell'apparecchio che le trasmette.",
                    "Networks created by cameras",
                    "I recognise them by their name or by the maker of the device that "
                    + "broadcasts them."),
                step(Advice.Sign.WIFI_TRAP, lang, "Reti trappola",
                    "Una rete aperta con lo stesso nome di una protetta, o un apparecchio che si "
                    + "finge il router, può leggere ciò che passa. Vedi «Se trovi qualcosa».",
                    "Trap networks",
                    "An open network with the same name as a protected one, or a device "
                    + "posing as the router, can read what goes through. See “If you find "
                    + "something”."),
                step(Advice.Sign.WIFI, lang, "Rete senza protezione",
                    "Se non è cifrata, o lo è in modo ormai inutile, chi è vicino può leggere "
                    + "ciò che non viaggia già protetto.",
                    "Unprotected network",
                    "If it is not encrypted, or only in a way that is now useless, anyone "
                    + "nearby can read whatever does not travel already protected."),
                step(Advice.Sign.WAVES, lang, "Le onde",
                    "Al posto del radar: più alta è l'onda, più è vicino. Nella grafica "
                    + "tecnica ogni rete sta sul suo canale, larga quanto la banda che occupa.",
                    "The waves",
                    "Instead of the radar: the higher the wave, the closer it is. In the "
                    + "technical view each network sits on its channel, as wide as its "
                    + "band.")));
    }

    // ---------------------------------------------------------------- Bluetooth

    private static List<Part> bluetooth(Lang lang) {
        return parts(
            why(lang.pick("Che cosa sento", "What I hear"),
                step(Advice.Sign.BLUETOOTH, lang, "Gli annunci, dal vivo",
                    "Molti apparecchi si annunciano via Bluetooth di continuo, anche senza "
                    + "collegarsi a nulla. Li sento finché sono abbastanza vicini.",
                    "Announcements, live",
                    "Many devices keep announcing themselves over Bluetooth, even without "
                    + "connecting to anything. I hear them while they are close enough."),
                step(Advice.Sign.MINI_CAMERA, lang, "Quando è da guardare",
                    "Se ha un nome da telecamera, o si annuncia con il codice di un produttore "
                    + "di telecamere. È un indizio: il nome lo sceglie chi l'ha installato.",
                    "When to look at it",
                    "If it has a camera-like name, or announces itself with a camera maker's "
                    + "code. It is a clue: the name is chosen by whoever installed it."),
                step(Advice.Sign.SEARCH, lang, "Il Bluetooth classico, a richiesta",
                    "Microspie audio e auricolari spesso non si annunciano: «Cerca il Bluetooth "
                    + "classico», in fondo alla pagina, li chiama per 15 secondi. Chi si dichiara "
                    + "microfono o videocamera è da verificare.",
                    "Classic Bluetooth, on request",
                    "Audio bugs and earpieces often do not advertise: “Search classic "
                    + "Bluetooth”, at the bottom of the page, calls them for 15 seconds. One that "
                    + "declares itself a microphone or a video camera needs checking."),
                step(Advice.Sign.TAG, lang, "I tracker hanno una sezione loro",
                    "Se ne sento uno, te lo indico: lo trovi in Tracker.",
                    "Trackers have their own section",
                    "If I hear one, I point you to it: you find it in Trackers."),
                step(Advice.Sign.GLOBE, lang, "Che cosa serve",
                    "Bluetooth acceso, posizione accesa e permesso «Posizione». Con il "
                    + "Bluetooth spento sento solo le reti Wi-Fi.",
                    "What it needs",
                    "Bluetooth on, location on and the “Location” permission. With Bluetooth "
                    + "off I only hear Wi-Fi networks.")),
            how(lang.pick("Come si arriva a un apparecchio", "How to reach a device"),
                step(Advice.Sign.RADAR, lang, "Toccalo sul radar o nell'elenco",
                    "Sotto il radar vedi che cos'è e quanto è vicino.",
                    "Tap it on the radar or in the list",
                    "Under the radar you see what it is and how close."),
                step(Advice.Sign.LOCATE, lang, "Poi «Localizza»",
                    "Cammina piano e guarda il punto: come fare è nel capitolo «Leggere il "
                    + "radar».",
                    "Then “Locate”",
                    "Walk slowly and watch the dot: how to do it is in the chapter “Reading "
                    + "the radar”."),
                step(Advice.Sign.WAVES, lang, "Le onde",
                    "Al posto del radar puoi vedere le onde: più alta è l'onda, più è vicino.",
                    "The waves",
                    "Instead of the radar you can see the waves: the higher the wave, the "
                    + "closer it is.")),
            why(lang.pick("Collegarsi a un apparecchio", "Connecting to a device"),
                step(Advice.Sign.BLUETOOTH, lang, "Accoppia, solo se è tuo",
                    "Nella scheda. Fa tutto Android, nella sua finestra: i codici li vedi tu, io "
                    + "no. Dopo, il telefono e l'apparecchio si riconoscono da soli. Per un "
                    + "tracker non lo propongo mai.",
                    "Pair, only if it is yours",
                    "On the card. Android does everything, in its own window: you see the codes, "
                    + "I do not. Afterwards the phone and the device recognise each other. I "
                    + "never offer it for a tracker."),
                step(Advice.Sign.TECHNICAL, lang, "Chiedi all'apparecchio",
                    "Nelle informazioni tecniche: mi collego pochi secondi e leggo solo ciò che "
                    + "mostra a tutti, come nome, produttore e batteria. Non scrivo nulla e, se "
                    + "chiede un codice, smetto.",
                    "Ask the device",
                    "In the technical information: I connect for a few seconds and read only "
                    + "what it shows to everybody, such as name, maker and battery. I write "
                    + "nothing and, if it asks for a code, I stop."),
                step(Advice.Sign.UNPLUG, lang, "Disaccoppia",
                    "Nella stessa scheda, anche se adesso l'apparecchio tace: il telefono lo "
                    + "dimentica e non si collega più da solo. Se anche l'apparecchio ricorda il "
                    + "telefono, toglilo pure da lì.",
                    "Unpair",
                    "On the same card, even if the device is silent now: the phone forgets it and "
                    + "no longer connects by itself. If the device remembers the phone too, "
                    + "remove it there as well.")),
            how(lang.pick("Comandare un apparecchio tuo", "Control your own device"),
                step(Advice.Sign.REMOTE, lang, "Accoppialo, poi tocca «Telecomando»",
                    "È nella scheda di ogni apparecchio accoppiato. I comandi partono solo se lo "
                    + "hai segnato come tuo, uno per ogni tocco, mai di mia iniziativa. Se è "
                    + "collegato a un altro telefono, prima scollegalo da lì.",
                    "Pair it, then tap “Remote control”",
                    "It is on the card of every paired device. Commands only leave if you marked "
                    + "it as yours, one for each tap, never on my own. If it is connected to "
                    + "another phone, disconnect it there first."),
                step(Advice.Sign.VOLUME, lang, "I comandi già pronti",
                    "Sono pochi, perché pochi sono uguali per ogni marca: farlo suonare o "
                    + "vibrare, mettergli l'ora. Di casse e cuffie il volume lo comandano già i "
                    + "tasti del telefono.",
                    "Ready-made commands",
                    "They are few, because few are the same for every maker: make it ring or "
                    + "buzz, set its clock. The volume of speakers and headphones already follows "
                    + "the phone's own keys."),
                step(Advice.Sign.TECHNICAL, lang, "Fai i tuoi pulsanti",
                    "Con «Nuovo pulsante» vedi le funzioni che accettano comandi: ne scegli una, "
                    + "scrivi il codice e un nome. Il codice lo dà il produttore, o chi ha già "
                    + "studiato quel modello: io non posso indovinarlo.",
                    "Make your own buttons",
                    "With “New button” you see the functions that accept commands: pick one, "
                    + "type the code and a name. The code comes from the maker, or from someone "
                    + "who already studied that model: I cannot guess it."),
                step(Advice.Sign.ALERT, lang, "Un codice sbagliato può bloccarlo",
                    "Provalo mentre guardi l'apparecchio, soprattutto se muove, scalda o apre "
                    + "qualcosa. Le funzioni di aggiornamento, gli apparecchi medici e i tracker "
                    + "non si comandano mai da qui.",
                    "A wrong code can block it",
                    "Try it while you watch the device, above all if it moves, heats or opens "
                    + "something. Update functions, medical devices and trackers are never "
                    + "controlled from here.")));
    }

    // ---------------------------------------------------------------- tracker

    private static List<Part> trackers(Lang lang) {
        return parts(
            how(lang.pick("Come si cerca un tracker", "How to search for a tracker"),
                step(Advice.Sign.TAG, lang, "Tocca «Cerca tracker adesso»",
                    "Servono Bluetooth e posizione accesi e il permesso «Posizione». Un "
                    + "tracker può tacere per qualche istante: se hai un dubbio, ripeti.",
                    "Tap “Search for trackers now”",
                    "Bluetooth and location must be on, with the “Location” permission. A "
                    + "tracker can stay silent for a moment: if in doubt, search again."),
                step(Advice.Sign.WALK, lang, "Ti sta seguendo? Cerca in due posti",
                    "Cerca qui. Poi spostati davvero, qualche centinaio di metri, e cerca di "
                    + "nuovo dopo almeno dieci minuti. Se lo ritrovo nei due posti, ti avviso.",
                    "Following you? Search in two places",
                    "Search here. Then really move, a few hundred metres, and search again "
                    + "after at least ten minutes. If I find it in both places, I warn you."),
                step(Advice.Sign.WIFI, lang, "Come riconosco i posti",
                    "Dalle reti Wi-Fi visibili e, con la posizione accesa, dalla distanza: se "
                    + "lo sento a più di 1,5 km dal primo posto, ti avviso. Senza reti né GPS, "
                    + "per esempio in galleria, tocca «Sono in un altro posto».",
                    "How I recognise places",
                    "By the visible Wi-Fi networks and, with location on, by distance: if I "
                    + "hear it more than 1.5 km from the first place, I warn you. With no "
                    + "networks and no GPS, in a tunnel for example, tap “I am somewhere else”."),
                step(Advice.Sign.LOCATE, lang, "Avvicinati con «Localizza»",
                    "Il punto va verso il centro quando ti avvicini. Dove cercarlo e che cosa "
                    + "fare sono in «Se trovi qualcosa».",
                    "Get closer with “Locate”",
                    "The dot moves towards the centre as you get closer. Where to look and "
                    + "what to do are in “If you find something”.")),
            why(lang.pick("Far suonare un tracker", "Making a tracker ring"),
                step(Advice.Sign.VOLUME, lang, "Tocca «Fallo suonare» e conferma",
                    "Uso solo la funzione contro gli inseguimenti che i produttori offrono a "
                    + "tutti, senza account. Mai di mia iniziativa: solo quando lo chiedi tu.",
                    "Tap “Make it ring” and confirm",
                    "I only use the anti-stalking feature that makers offer to everyone, with "
                    + "no account. Never on my own: only when you ask."),
                step(Advice.Sign.CALL, lang, "Lo sente chiunque sia vicino",
                    "Anche chi l'ha messo. Se temi qualcuno, prima vai dove ci sono altre "
                    + "persone e chiama il 112. Quando lo trovi, fotografalo prima di toccarlo.",
                    "Anyone nearby will hear it",
                    "Including whoever planted it. If you fear someone, first go where there "
                    + "are other people and call 112. When you find it, photograph it before "
                    + "touching it."),
                step(Advice.Sign.CLOCK, lang, "Suona al massimo mezzo minuto",
                    "Se non sai ancora dov'è, avvicinati e fallo suonare di nuovo. Alcuni non "
                    + "confermano mai: allora resta in ascolto.",
                    "It rings for half a minute at most",
                    "If you still do not know where it is, get closer and make it ring again. "
                    + "Some never confirm: then keep listening."),
                step(Advice.Sign.EYE_OFF, lang, "Può rifiutare",
                    "Di solito se il proprietario è vicino, o lo era da poco: riprova fra "
                    + "mezz'ora. SmartTag, Tile e certi Chipolo suonano solo per il proprietario.",
                    "It may refuse",
                    "Usually if its owner is near, or was until recently: try again in half an "
                    + "hour. SmartTag, Tile and some Chipolo ring only for their owner."),
                step(Advice.Sign.KEY, lang, "Fai suonare il tuo Tile",
                    "Serve la sua chiave, che sta nel tuo account. Con i server di Tile non "
                    + "parlo: la leggi da un computer con «ChiaveTile», che sta con il codice di "
                    + "Sentinella, e la scrivi nella scheda. Trattala come una password.",
                    "Make your own Tile ring",
                    "It takes its key, which sits in your account. I do not talk to Tile's "
                    + "servers: read it from a computer with “ChiaveTile”, which comes with "
                    + "Sentinella's code, and type it on the card. Treat it like a password."),
                step(Advice.Sign.MUTE, lang, "Il silenzio non dimostra nulla",
                    "L'altoparlante può essere coperto, guasto o scollegato. Cercalo anche "
                    + "seguendo il segnale.",
                    "Silence proves nothing",
                    "The speaker may be covered, broken or disconnected. Look for it by "
                    + "following the signal too.")),
            why(lang.pick("Da sapere", "Good to know"),
                step(Advice.Sign.TAG, lang, "Cambiano identità",
                    "Circa ogni 15 minuti se il proprietario è vicino, ogni 24 ore se è "
                    + "lontano. Nel tempo riconosco solo quelli lontani dal proprietario, che "
                    + "sono anche quelli usati per seguire qualcuno.",
                    "They change identity",
                    "About every 15 minutes if the owner is near, every 24 hours if far. Over "
                    + "time I recognise only those away from their owner, which are also the "
                    + "ones used to follow someone."),
                step(Advice.Sign.CHECKLIST, lang, "«È mio» dura circa un giorno",
                    "Poi il tuo tracker cambia indirizzo e potrei non riconoscerlo più come "
                    + "tuo. Un Tile di solito tiene lo stesso.",
                    "“It's mine” lasts about a day",
                    "Then your tracker changes address and I may no longer recognise it as "
                    + "yours. A Tile usually keeps the same one."),
                step(Advice.Sign.GUARD, lang, "Anche da solo",
                    "Con il controllo continuo cerco i tracker ogni 15 minuti circa.",
                    "On my own too",
                    "With the continuous check I search for trackers about every 15 "
                    + "minutes.")));
    }

    // ---------------------------------------------------------------- a vista

    private static List<Part> look(Lang lang) {
        return parts(
            how(lang.pick("Dove guardare", "Where to look"), Advice.lookAround(lang)),
            how(lang.pick("Come si cerca un obiettivo", "How to find a lens"),
                step(Advice.Sign.TORCH, lang, "Scegli la luce: lampi o fissa",
                    "Con i lampi, circa due al secondo e solo a telefono fermo, distinguo "
                    + "meglio i riflessi. La luce fissa è per chi non sopporta i lampi.",
                    "Choose the light: flashing or steady",
                    "With flashes, about two a second and only while the phone is still, I "
                    + "tell glints apart better. Steady light is for those who cannot bear "
                    + "flashes."),
                step(Advice.Sign.ALERT, lang, "Epilessia: solo luce fissa",
                    "Vale anche per chi è nella stanza con te. Se ti senti male copri un occhio "
                    + "con la mano, girati dall'altra parte e ferma tutto.",
                    "Epilepsy: steady light only",
                    "This also applies to whoever is in the room with you. If you feel unwell, "
                    + "cover one eye with your hand, turn away and stop everything."),
                step(Advice.Sign.TORCH, lang, "Abbassa le luci",
                    "La torcia deve essere la luce più forte. Una luce debole può restare "
                    + "accesa.",
                    "Dim the lights",
                    "The torch must be the brightest light. A dim light can stay on."),
                step(Advice.Sign.CAMERA, lang, "Un oggetto alla volta, da mezzo metro",
                    "Prese, caricabatterie, sveglie, rilevatori di fumo, cornici: ciò che è "
                    + "rivolto verso il letto, la doccia e il posto dove ti cambi.",
                    "One object at a time, from half a metre",
                    "Sockets, chargers, alarm clocks, smoke detectors, frames: whatever faces "
                    + "the bed, the shower and the place where you change."),
                step(Advice.Sign.WALK, lang, "Immobile tre secondi, poi di lato",
                    "Poi una decina di centimetri più in là: un obiettivo rimanda la luce solo "
                    + "da certe angolazioni. Girare su te stesso non serve.",
                    "Still for three seconds, then sideways",
                    "Then ten centimetres or so further along: a lens sends light back only "
                    + "from certain angles. Turning on the spot does not help."),
                step(Advice.Sign.SEARCH, lang, "Dove compare un cerchio, guarda da vicino",
                    "Riflettono anche viti, vetri e spie luminose: a decidere sei tu. «Guarda "
                    + "da vicino» ingrandisce e scatta una foto.",
                    "Where a circle appears, look closely",
                    "Screws, glass and indicator lights reflect too: you decide. “Look "
                    + "closely” magnifies and takes a photo.")),
            why(lang.pick("Da sapere sugli obiettivi", "About lenses"),
                step(Advice.Sign.LENS, lang, "Come funziona",
                    "Un obiettivo rimanda la luce verso chi la manda: alla torcia brilla come "
                    + "un puntino. Anche se la telecamera è spenta o registra su una scheda.",
                    "How it works",
                    "A lens sends light back where it came from: under the torch it shines "
                    + "like a dot. Even if the camera is off or records to a card."),
                step(Advice.Sign.LENS, lang, "Obiettivo o altro?",
                    "Obiettivo: vetrino tondo, piccolo, liscio e scuro; il riflesso resta lì e "
                    + "si spegne se ti sposti ancora. Vite: un taglio o una croce.",
                    "Lens or something else?",
                    "Lens: small, round, smooth, dark glass; the glint stays put and goes out "
                    + "if you move further. Screw: a slot or a cross."),
                step(Advice.Sign.LENS, lang, "Spie e superfici lucide",
                    "Spia o ricevitore a infrarossi: plastica colorata, oppure opaca. "
                    + "Superficie lucida: il riflesso le scivola sopra mentre ti muovi.",
                    "Lights and shiny surfaces",
                    "Indicator light or infrared receiver: coloured plastic, or matt. Shiny "
                    + "surface: the glint slides over it as you move."),
                step(Advice.Sign.EYE_OFF, lang, "Nessun cerchio non vuol dire nessuna "
                    + "telecamera",
                    "Posso perdere gli obiettivi più piccoli e quelli coperti, dietro un vetro "
                    + "scuro, rivolti altrove, accanto a superfici lucide o fra tanti puntini.",
                    "No circle does not mean no camera",
                    "I can miss the smallest lenses and those covered, behind dark glass, "
                    + "facing away, next to shiny surfaces or among many bright dots."),
                step(Advice.Sign.TORCH, lang, "Senza torcia o fotocamera",
                    "Al buio tieni una torcia accanto all'occhio: un obiettivo brilla come un "
                    + "puntino. Se la torcia si spegne da sola, il telefono è caldo o scarico.",
                    "With no torch or camera",
                    "In the dark hold a torch next to your eye: a lens shines like a dot. If "
                    + "the torch goes off by itself, the phone is hot or low on battery.")),
            how(lang.pick("Come si fa il controllo guidato", "How to do the guided check"),
                step(Advice.Sign.CHECKLIST, lang, "Una stanza in dieci punti",
                    "Ti dico dove guardare e perché, un punto alla volta: bastano circa dieci "
                    + "minuti. A guardare e a decidere sei tu.",
                    "A room in ten stops",
                    "I tell you where to look and why, one stop at a time: about ten minutes "
                    + "are enough. You are the one who looks and decides."),
                step(Advice.Sign.CALL, lang, "Temi una persona vicina?",
                    "Chi ti osserva può accorgersi che stai cercando: prima leggi «Se trovi "
                    + "qualcosa» e parlane con chi può aiutarti.",
                    "Afraid of someone close to you?",
                    "Whoever watches you may notice that you are searching: first read “If "
                    + "you find something” and talk to someone who can help."),
                step(Advice.Sign.PHOTO, lang, "Rispondi a ogni punto",
                    "«Niente di strano», «C'è qualcosa» o «Salta», con una nota e le foto che "
                    + "vuoi. Al punto della rete risponde il telefono.",
                    "Answer each stop",
                    "“Nothing strange”, “There is something” or “Skip”, with a note and any "
                    + "photos you like. At the network stop the phone answers."),
                step(Advice.Sign.CHECKLIST, lang, "Chiudi e prepara il PDF",
                    "Un resoconto con le foto, da tenere o da mandare a chi ti ospita, alla "
                    + "piattaforma o alla polizia. Chiuso, il controllo non si cambia più.",
                    "Close it and prepare the PDF",
                    "A report with the photos, to keep or send to your host, the platform or "
                    + "the police. Once closed, the check can no longer change."),
                step(Advice.Sign.PHOTO, lang, "Condividi anche le foto originali",
                    "Nel PDF ci sono copie ridotte. Gli originali valgono di più come prova: "
                    + "hanno lo stesso numero, e il loro codice è scritto nel resoconto.",
                    "Share the original photos too",
                    "The PDF holds reduced copies. The originals are worth more as evidence: "
                    + "they have the same number, and their code is written in the report."),
                step(Advice.Sign.EYE_OFF, lang, "Il resoconto non è una garanzia",
                    "Dice che cosa è stato guardato e che cosa si è visto. Non dimostra che non "
                    + "ci siano telecamere o microfoni, e lo scrive.",
                    "The report is not a guarantee",
                    "It says what was looked at and what was seen. It does not prove there are "
                    + "no cameras or microphones, and it says so.")));
    }

    // ---------------------------------------------------------------- se trovi qualcosa

    private static List<Part> found(Lang lang) {
        return parts(
            why(lang.pick("Prima di tutto", "First of all"),
                step(Advice.Sign.CALL, lang, "In pericolo? Chiama il 112",
                    "In Europa il 112 risponde in ogni paese. Altrove usa il numero di "
                    + "emergenza del posto. Se puoi, prima allontanati.",
                    "In danger? Call the emergency number",
                    "In Europe 112 answers in every country. Elsewhere use the local emergency "
                    + "number. If you can, move away first."),
                step(Advice.Sign.MESSAGE, lang, "Temi una persona che ti sta vicino?",
                    "Chi ti osserva può accorgersi che cerchi: parlane prima con chi può "
                    + "aiutarti. In Italia il 1522, contro violenza e stalking, è gratuito e "
                    + "attivo a ogni ora.",
                    "Afraid of someone close to you?",
                    "Whoever watches you may notice you are searching: talk first to someone "
                    + "who can help. In Italy 1522, against violence and stalking, is free and "
                    + "open at all hours."),
                step(Advice.Sign.SEARCH, lang, "Un indizio non è ancora una prova",
                    "Ciò che segno resta «da verificare» finché non lo vedi tu: un riflesso può "
                    + "essere una vite, un nome può ingannare. Guarda con calma.",
                    "A clue is not proof yet",
                    "What I mark stays “to be checked” until you see it: a glint may be a "
                    + "screw, a name may mislead. Look calmly.")),
            how(lang.pick("Una telecamera", "A camera"), Advice.forLens(lang)),
            how(lang.pick("Un microfono o un altoparlante smart",
                "A microphone or a smart speaker"), Advice.forMicrophone(lang)),
            how(lang.pick("Un tracker", "A tracker"), Advice.forTracker(false, lang)),
            how(lang.pick("Un tracker che ti segue", "A tracker following you"),
                Advice.forTracker(true, lang)),
            how(lang.pick("Una rete trappola o senza protezione",
                "A trap network or an unprotected one"), Advice.forNetwork(lang)),
            how(lang.pick("Un apparecchio aperto verso Internet",
                "A device open to the Internet"), Advice.forExposed(false, false, lang)),
            how(lang.pick("Qualcosa che non riconosci", "Something you do not recognise"),
                Advice.forUnknown(lang)));
    }

    // ---------------------------------------------------------------- limiti

    private static List<Part> limits(Lang lang) {
        return parts(why(lang.pick("Ciò che mi sfugge", "What escapes me"),
            Advice.blindSpots(lang).toArray(new Advice.Step[0])));
    }

    // ---------------------------------------------------------------- storico

    private static List<Part> history(Lang lang) {
        return parts(
            how(lang.pick("Come si legge", "How to read it"),
                step(Advice.Sign.WIFI, lang, "Una scheda per rete",
                    "Ogni rete Wi-Fi in cui è stato il telefono ha la sua scheda, con quando ci "
                    + "sei stato e che cosa ho sentito. Toccala per vedere solo quel posto. «Senza "
                    + "Wi-Fi» raccoglie ciò che ho sentito in strada, in auto o con i dati mobili.",
                    "One card per network",
                    "Every Wi-Fi network the phone has been on has its card, with when you were "
                    + "there and what I heard. Tap it to see only that place. “No Wi-Fi” gathers "
                    + "what I heard in the street, in the car or on mobile data."),
                step(Advice.Sign.ALERT, lang, "«Forse ti segue»",
                    "Un tracker sentito in due reti diverse va in cima: uno che va con te da un "
                    + "posto all'altro può voler dire che qualcuno ti segue. Da verificare: può "
                    + "essere di chi viaggia con te. Se cambia indirizzo nel frattempo mi sfugge.",
                    "“May be following you”",
                    "A tracker heard on two different networks goes to the top: one that goes "
                    + "with you from place to place may mean someone is following you. To be "
                    + "checked: it may belong to someone travelling with you. If it changes "
                    + "address meanwhile I miss it."),
                step(Advice.Sign.CLOCK, lang, "Una riga, un apparecchio",
                    "L'ora è l'ultima volta che l'ho sentito. Sotto: che cos'è, per quanto l'ho "
                    + "sentito se più di un minuto e, nelle ultime ore, quanto tempo fa. Chi "
                    + "entra o esce dalla rete compare come nei «Movimenti» del Wi-Fi.",
                    "One row, one device",
                    "The time is the last time I heard it. Below: what it is, how long I heard "
                    + "it if over a minute and, in the last hours, how long ago. Who joins or "
                    + "leaves the network shows up as in the Wi-Fi “Activity”."),
                step(Advice.Sign.TAG, lang, "«Solo tracker»",
                    "Mostra solo i tracker. Uno lontano dal suo proprietario è da verificare: se "
                    + "torna in più giorni o in più posti, guarda la sezione Tracker.",
                    "“Trackers only”",
                    "Shows only the trackers. One away from its owner needs checking: if it "
                    + "comes back over several days or in several places, look at the Trackers "
                    + "section."),
                step(Advice.Sign.DEVICES, lang, "Lo stesso telefono più volte",
                    "Telefoni e molti tracker cambiano indirizzo circa ogni quarto d'ora: lo "
                    + "stesso apparecchio può avere più righe, e una riga nuova non vuol dire un "
                    + "apparecchio nuovo.",
                    "The same phone several times",
                    "Phones and many trackers change address about every quarter of an hour: "
                    + "the same device can have several rows, and a new row does not mean a new "
                    + "device.")),
            why(lang.pick("Le posizioni", "Positions"),
                step(Advice.Sign.LOCATE, lang, "Dove era il telefono",
                    "Nella scheda «Posizioni» del Controllo: 50 cose per volta, prima chi ti "
                    + "segue. È la posizione del telefono quando l'ha sentita, non della cosa: "
                    + "la cosa era entro qualche decina di metri.",
                    "Where the phone was",
                    "In the “Positions” card of Check: 50 things at a time, those following you "
                    + "first. It is the phone's position when it heard it, not the thing's: the "
                    + "thing was within a few tens of metres."),
                step(Advice.Sign.CLOCK, lang, "Quando la segno",
                    "A ogni controllo e, mentre ascolto, al massimo una volta al minuto; solo se "
                    + "la posizione è accesa e recente. La tengo fino a un anno.",
                    "When I note it",
                    "At every check and, while I listen, at most once a minute; only if location "
                    + "is on and recent. I keep it up to one year.")),
            why(lang.pick("Quando ascolto", "When I listen"),
                step(Advice.Sign.BLUETOOTH, lang, "Con l'app aperta",
                    "Nelle sezioni Wi-Fi, Bluetooth, Tracker e Stanza, in «Localizza» e a ogni "
                    + "controllo. Nel Controllo e nella Guida non ascolto: Android concede poche "
                    + "ricerche.",
                    "With the app open",
                    "In the Wi-Fi, Bluetooth, Trackers and Room sections, in “Locate” and at "
                    + "every check. In Check and in the Guide I do not listen: Android allows "
                    + "few searches."),
                step(Advice.Sign.GUARD, lang, "Con l'app chiusa",
                    "Solo se il controllo continuo è acceso, e solo i tracker: una decina di "
                    + "secondi ogni 5-15 minuti. Chi c'è a ogni giro resta su una riga sola.",
                    "With the app closed",
                    "Only if the continuous check is on, and only trackers: about ten seconds "
                    + "every 5-15 minutes. One that is there at every round stays on one row."),
                step(Advice.Sign.EYE_OFF, lang, "Un giorno vuoto",
                    "Vuol dire che non ascoltavo, o che non ho sentito nessuno. Ciò che è spento "
                    + "o non si annuncia mi sfugge.",
                    "An empty day",
                    "It means I was not listening, or heard no one. What is off or does not "
                    + "announce itself escapes me.")),
            why(lang.pick("Che cosa resta", "What is kept"),
                step(Advice.Sign.SHIELD, lang, "Sette giorni, sul telefono",
                    "Poi si cancella da solo. «Cancella lo storico» toglie subito Bluetooth e "
                    + "tracker di tutte le reti; entrate e uscite restano nei «Movimenti» del "
                    + "Wi-Fi. «Cancella lo storico di questa rete» toglie tutto ciò che ho sentito "
                    + "lì.",
                    "Seven days, on the phone",
                    "Then it deletes itself. “Clear the history” removes at once the Bluetooth "
                    + "devices and trackers of every network; who joined and left stays in the "
                    + "Wi-Fi “Activity”. “Clear this network's history” removes everything I "
                    + "heard there.")));
    }

    // ---------------------------------------------------------------- controllo continuo

    private static List<Part> watch(Lang lang) {
        return parts(
            how(lang.pick("Come si attiva", "How to turn it on"),
                step(Advice.Sign.GUARD, lang, "Attivalo in Controllo",
                    "Ogni 5-10 minuti guardo chi è entrato e chi è uscito dalla rete, anche a "
                    + "schermo spento, e cerco i tracker. Se arriva qualcosa ti avviso.",
                    "Turn it on in Check",
                    "Every 5-10 minutes I look at who joined and left the network, even with "
                    + "the screen off, and search for trackers. If something turns up I warn "
                    + "you."),
                step(Advice.Sign.GLOBE, lang, "Posizione: «Consenti sempre»",
                    "Per riconoscere la rete e cercare i tracker ad app chiusa Android lo "
                    + "richiede. Se non compare: Impostazioni, Autorizzazioni, Posizione.",
                    "Location: “Allow all the time”",
                    "Android requires it to recognise the network and search for trackers "
                    + "with the app closed. If it does not show: Settings, Permissions, "
                    + "Location."),
                step(Advice.Sign.MESSAGE, lang, "Tieni accese le notifiche",
                    "Senza, non potrei avvisarti. Una notifica fissa resta visibile finché è "
                    + "attivo: la richiede Android.",
                    "Keep notifications on",
                    "Without them I could not warn you. A fixed notification stays visible "
                    + "while it is on: Android requires it."),
                step(Advice.Sign.CLOCK, lang, "Se gli avvisi non arrivano",
                    "Alcuni telefoni chiudono le app per risparmiare batteria: escludi "
                    + "Sentinella dal risparmio energetico, o lo storico avrà buchi.",
                    "If alerts do not arrive",
                    "Some phones close apps to save battery: exclude Sentinella from battery "
                    + "saving, or the history will have gaps.")),
            why(lang.pick("Che cosa fa", "What it does"),
                step(Advice.Sign.WIFI, lang, "Ogni rete a cui ti colleghi",
                    "Anche senza Internet. Un controllo completo ogni 3 ore; a telefono fermo "
                    + "Android allunga i giri fino a circa dieci minuti. Riparte dopo il "
                    + "riavvio.",
                    "Every network you connect to",
                    "Even without Internet. A full check every 3 hours; with the phone still "
                    + "Android stretches the rounds to about ten minutes. It restarts after a "
                    + "reboot."),
                step(Advice.Sign.ALERT, lang, "«Solo sospetti»",
                    "Ti avviso se trovo qualcosa da guardare, e non ripeto lo stesso avviso per "
                    + "12 ore.",
                    "“Suspicious only”",
                    "I warn you if I find something to look at, and I do not repeat the same "
                    + "alert for 12 hours."),
                step(Advice.Sign.DEVICES, lang, "«Anche i nuovi»",
                    "Anche per ogni apparecchio mai visto prima in quella rete, esclusi quelli "
                    + "che conosci. Chi cambia indirizzo può sembrare nuovo più volte.",
                    "“New ones too”",
                    "Also for every device never seen before on that network, except those you "
                    + "know. One that changes address may look new more than once."),
                step(Advice.Sign.EYE_OFF, lang, "Nessun avviso non vuol dire posto sicuro",
                    "Vale la regola di sempre: ciò che è spento o nascosto bene mi sfugge.",
                    "No alert does not mean a safe place",
                    "The usual rule holds: what is off or well hidden escapes me."),
                step(Advice.Sign.CLOCK, lang, "Costa batteria",
                    "Un giro ogni pochi minuti, anche di notte: tienilo acceso quando ti serve.",
                    "It costs battery",
                    "A round every few minutes, at night too: keep it on when you need it.")),
            why(lang.pick("Suoni", "Sounds"),
                step(Advice.Sign.VOLUME, lang, "Quando suono",
                    "Due note quando un controllo avviato da te trova qualcosa da guardare, un "
                    + "beep quando «Cerca un obiettivo» segna un riflesso, e mentre ti guido.",
                    "When I make a sound",
                    "Two notes when a check you started finds something to look at, a beep "
                    + "when “Find a lens” marks a glint, and while I guide you."),
                step(Advice.Sign.MUTE, lang, "Se non c'è nulla, taccio",
                    "Il silenzio a fine controllo non vuol dire «tutto a posto». Taccio anche "
                    + "con il telefono in silenzioso, in vibrazione o durante una chiamata.",
                    "If there is nothing, I stay quiet",
                    "Silence at the end of a check does not mean “all clear”. I also stay "
                    + "quiet with the phone on silent, on vibrate or during a call."),
                step(Advice.Sign.VOLUME, lang, "Il volume",
                    "È quello di musica e video: si regola con i tasti laterali. Non fermo la "
                    + "musica. I suoni si spengono in Impostazioni.",
                    "The volume",
                    "It is the music and video volume: set it with the side keys. I do not "
                    + "stop your music. Sounds can be turned off in Settings."),
                step(Advice.Sign.EYE_OFF, lang, "Un beep lo sente anche chi è vicino",
                    "O chi sta ascoltando la stanza. Il suono delle notifiche lo decide "
                    + "Android, nelle impostazioni delle notifiche dell'app.",
                    "People nearby hear a beep too",
                    "Or whoever is listening to the room. The notification sound is up to "
                    + "Android, in the app's notification settings.")));
    }

    // ---------------------------------------------------------------- dati

    private static List<Part> data(Lang lang) {
        return parts(
            why(lang.pick("Che cosa resta sul telefono", "What stays on the phone"),
                step(Advice.Sign.SHIELD, lang, "Nessun server",
                    "Non mando nulla a nessuno: niente account, niente statistiche. Nulla esce "
                    + "dalla rete locale se non lo condividi tu.",
                    "No server",
                    "I send nothing to anyone: no account, no statistics. Nothing leaves the "
                    + "local network unless you share it."),
                step(Advice.Sign.GLOBE, lang, "Non registro dove sei",
                    "Il permesso «Posizione» serve solo a leggere reti e Bluetooth. I posti dei "
                    + "tracker li riconosco dalle reti Wi-Fi visibili.",
                    "I do not record where you are",
                    "The “Location” permission only serves to read networks and Bluetooth. I "
                    + "recognise tracker places by the visible Wi-Fi networks."),
                step(Advice.Sign.ROUTER, lang, "Leggo, e comando solo se lo chiedi",
                    "Al router faccio solo domande di lettura. Comandi ne mando solo agli "
                    + "apparecchi che dici tuoi, dal telecomando, e a un tracker per farlo "
                    + "suonare: uno per ogni tuo tocco. Non provo password.",
                    "I read, and command only if you ask",
                    "I only ask the router reading questions. I send commands only to the devices "
                    + "you say are yours, from the remote, and to a tracker to make it ring: one "
                    + "for each tap of yours. I try no passwords."),
                step(Advice.Sign.LENS, lang, "Le immagini della fotocamera",
                    "Restano sullo schermo: non le salvo e non le invio. Restano solo le foto e "
                    + "le immagini che salvi tu.",
                    "Camera images",
                    "They stay on the screen: I neither save nor send them. Only the photos "
                    + "and images you save are kept."),
                step(Advice.Sign.PHOTO, lang, "Foto e resoconti",
                    "Nella memoria privata dell'app, non nella galleria. Escono solo verso "
                    + "l'app che scegli per condividerli, o nella cartella che scegli.",
                    "Photos and reports",
                    "In the app's private storage, not in the gallery. They leave only towards "
                    + "the app you choose to share them with, or the folder you choose."),
                step(Advice.Sign.ADMIN, lang, "Password di una telecamera tua",
                    "Restano nella memoria privata dell'app, cifrate quando il telefono lo "
                    + "permette. Un altro lettore che scegli riceve anche quelle.",
                    "Passwords of your own camera",
                    "They stay in the app's private storage, encrypted when the phone allows "
                    + "it. Another player you choose receives them too."),
                step(Advice.Sign.KEY, lang, "Permessi delle TV e chiave del Tile",
                    "Stanno nello stesso posto, cifrati allo stesso modo. Se togli l'apparecchio "
                    + "dall'elenco, cancello il suo permesso e i pulsanti che gli avevi fatto.",
                    "TV permissions and the Tile key",
                    "They sit in the same place, encrypted the same way. If you remove the device "
                    + "from the list, I delete its permission and the buttons you made for it."),
                step(Advice.Sign.GLOBE, lang, "La pagina di un apparecchio",
                    "Si apre in una parte separata dell'app e parla solo con lui. Quando la "
                    + "chiudi, cookie e cache si cancellano.",
                    "A device's page",
                    "It opens in a separate part of the app and talks only to that device. "
                    + "When you close it, cookies and cache are deleted."),
                step(Advice.Sign.TECHNICAL, lang, "Le prove dei riflessi",
                    "Nella grafica tecnica puoi registrarne una: resta sul telefono finché non "
                    + "la condividi, e tengo solo le ultime dieci. Può mostrare la stanza.",
                    "Glint recordings",
                    "In the technical view you can record one: it stays on the phone until "
                    + "you share it, and I keep only the last ten. It may show the room.")),
            why(lang.pick("Che cosa si cancella", "What can be deleted"),
                step(Advice.Sign.CLOCK, lang, "Lo storico di una rete",
                    "Perdi entrate, uscite e dispositivi visti in quella rete. I nomi che hai "
                    + "dato restano.",
                    "A network's history",
                    "You lose arrivals, departures and devices seen on that network. The names "
                    + "you gave stay."),
                step(Advice.Sign.BLUETOOTH, lang, "I Bluetooth e i tracker sentiti",
                    "Si cancellano da soli dopo sette giorni, o subito dalla pagina «Storico» "
                    + "del Controllo.",
                    "Bluetooth devices and trackers heard",
                    "They delete themselves after seven days, or at once from the “History” "
                    + "page in Check."),
                step(Advice.Sign.DEVICES, lang, "Un dispositivo solo",
                    "Con «Togli dall'elenco», quando non è più in rete. Il suo nome resta solo se "
                    + "è anche in un'altra rete.",
                    "One device",
                    "With “Remove from the list”, once it is no longer on the network. Its name "
                    + "stays only if it is also on another network."),
                step(Advice.Sign.CHECKLIST, lang, "Un controllo guidato",
                    "Cancello risposte, note, foto e PDF. Ciò che hai già condiviso o salvato "
                    + "altrove resta dov'è.",
                    "A guided check",
                    "I delete answers, notes, photos and PDF. What you already shared or saved "
                    + "elsewhere stays where it is.")));
    }
}
