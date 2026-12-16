# Sentinella

App Android che controlla il posto in cui ti trovi e ti dice se ha trovato apparecchi che
possono violare la tua riservatezza. Tutto resta sul telefono: nessun account, nessuna
statistica, nessun server esterno. Le uniche connessioni sono le sonde verso i dispositivi
della rete Wi-Fi a cui è collegato il telefono, router compreso, e il collegamento Bluetooth a un
tracker quando chiedi tu di farlo suonare.

Stato: il motore è collaudato su PC (vedi "Collaudo"), con dispositivi, router e telecamere
finti. L'app intera si compila con le librerie di Android 15, e le schermate sono state
disegnate e controllate su PC con Robolectric, che però non ha fotocamera, torcia né
collegamenti Bluetooth: la ricerca degli obiettivi e il suono dei tracker sono collaudati solo
nelle loro regole. Il proprietario prova la 2.4.1 sul suo telefono; la 3.0, con le sezioni, è
**provata solo su PC**.

## Che cosa fa

L'app ha due modalità, che si cambiano con un tocco (l'icona in alto in ogni pagina):

- **Semplice**: icone grandi, poche parole, un esito scritto come lo direbbe una persona.
- **Tecnica**: indirizzi IP e MAC, porte, potenza in dBm, canali.

### Sezioni e barra laterale

Una barra laterale scura, sempre a sinistra, porta a sei sezioni, una per mezzo: **Controllo**,
**Wi-Fi**, **Bluetooth**, **Tracker**, **Stanza**, **Guida**; in fondo **Impostazioni**. Sull'icona
di ogni sezione c'è il numero delle cose da guardare, rosso se c'è un sospetto, ambra se è da
verificare. Il pulsante in cima la apre larga, con i nomi per esteso, la rete, il controllo
continuo e Semplice/Tecnica. Sugli schermi stretti, o con caratteri molto grandi, la barra
stretta sparisce e si apre dal pulsante in alto a sinistra. Ogni cosa trovata sta in una sezione
sola, quindi i numeri non contano due volte la stessa cosa.

- **Controllo**: in cima l'esito, con le parole del motore, e un radar piccolo con ciò che ha
  visto l'ultimo controllo; sotto, una scheda per ogni sezione con il suo numero e i primi nomi;
  ciò che non ho potuto controllare, con il modo di rimediare; il controllo continuo.
- **Wi-Fi**: tre schede. «In rete»: i dispositivi della rete, prima quelli da guardare, con
  «Lo conosco» a un tocco e «Aperto verso Internet». «Reti vicine»: le reti intorno, sul radar o
  come onde. «Chi va e viene»: lo storico.
- **Bluetooth**: gli apparecchi Bluetooth che non sono tracker, prima quelli da guardare.
- **Tracker**: «Cerca tracker adesso», un elenco con in cima chi potrebbe seguirti, «Sono in un
  altro posto».
- **Stanza**: «Cerca un obiettivo», il controllo guidato con il suo stato, «Guarda da vicino», il
  radar di ciò che trasmette abbastanza forte da essere in questa stanza, i resoconti.
- **Guida**: tutte le spiegazioni e i tutorial in dieci capitoli, primo «Se trovi qualcosa». Il
  «?» in alto in ogni pagina apre il capitolo di quella pagina. Nelle pagine restano solo le
  poche righe che, tolte, ingannerebbero o metterebbero a rischio (l'esito non dice mai «sicuro»,
  «Non toccarla: fotografala e coprila» davanti a una telecamera, l'avviso dei lampi...).

Ogni riga ha a destra un pulsante tondo **Localizza**; toccando la riga si apre la scheda della
cosa: chi è, «Localizza», che cosa fare (nella guida), le azioni.

### Il radar

In cima a ogni sezione c'è un radar scuro, dal vivo. Al centro ci sei tu; la distanza dal centro è
la forza del segnale, sulle stesse quattro fasce delle parole: «a pochi passi», «nella stanza»,
«nei paraggi», «lontano». Mai metri: la forza dipende anche da muri, corpi e antenne.

- **Il radar dice quanto è vicino, non da che parte**: un telefono non sa da dove arriva un
  segnale finché non ti giri. Per questo non c'è bussola né lancetta che gira, solo un impulso
  che si allarga, e la posizione di un punto lungo il cerchio non vuol dire nulla: serve solo a
  non sovrapporre i punti e a lasciarli fermi mentre i segnali cambiano.
- **I dispositivi collegati al router il telefono non li sente**: Android sente solo il router.
  Stanno sul bordo, vuoti, «distanza non misurabile». Si avvicinano solo se l'app capisce che lo
  stesso apparecchio trasmette anche un suo segnale Bluetooth o Wi-Fi (stesso indirizzo salvo
  l'ultima cifra, o il suo indirizzo nel nome della rete). A volte l'abbinamento è solo
  **probabile** (un nome uguale e raro), e «Localizza» lo dice.
- Rosso e ambra: da guardare. Verde: tuo o conosciuto. Grigio: il resto. Il colore non è mai da
  solo: il disegno porta anche un segno.
- Nelle sezioni Wi-Fi (reti vicine) e Bluetooth due tasti nell'angolo passano alle **onde**: ogni
  segnale è una parabola, più alta quanto più è forte; nella grafica tecnica ogni rete sta sul suo
  canale, larga quanto la banda che occupa, con la scala in dBm.
- Il Bluetooth si aggiorna **dal vivo**; le reti Wi-Fi **ogni mezzo minuto circa**: è un limite di
  Android, che concede quattro ricerche ogni due minuti. Fa eccezione la rete a cui sei collegato.
- L'ascolto è uno solo per tutte le pagine e si ferma quando l'app non si vede.

### Scanner di rete

Ogni dispositivo collegato alla rete Wi-Fi compare con icona, nome comprensibile, produttore
e stato (in rete, uscito, sospetto, non identificato).

- **Nome**: lo ricava da ciò che il dispositivo dichiara da solo, cioè mDNS, UPnP, NetBIOS,
  il DNS del router e il titolo della pagina web. Se nessuna fonte risponde, usa la marca
  ("Dispositivo Intel") o un'ipotesi dichiarata come tale ("Forse un telefono").
- **Produttore**: dalle prime cifre dell'indirizzo MAC, con l'elenco IEEE che è dentro
  l'app. Nessuna richiesta esce dal telefono. Un MAC generato a caso (privacy dei telefoni
  moderni) non ha produttore.
- **Controllo completo**: dura circa un minuto e interroga ogni dispositivo.
- **Aggiornamento rapido**: circa 10 secondi. Dice chi c'è e chi se n'è andato e interroga
  solo i dispositivi nuovi.

### Storico

Per ogni dispositivo l'app mostra quando è entrato e uscito dalla rete, quante volte, e una
striscia per ogni giorno. La pagina "Chi va e viene" mette insieme tutti i dispositivi.

Va letto con queste avvertenze:

- Il telefono **non riceve avvisi** quando un dispositivo entra o esce. Lo capisce
  confrontando un controllo con il precedente.
- Un'uscita vale solo dopo **due controlli a vuoto**, o dopo un silenzio lungo.
- Ciò che succede mentre non si controlla è segnato come **non controllato**. Non diventa
  mai presenza né assenza.
- I telefoni in risparmio energetico smettono di rispondere ogni tanto: escono e rientrano
  spesso anche se sono sempre lì.

Per uno storico vero serve il **Controllo continuo** (vedi sotto). Con soli controlli fatti
a mano lo storico ha molti buchi.

### Censimento: "Lo conosco"

Su ogni dispositivo si può toccare **Lo conosco** e dargli un nome e un tipo. Da quel momento
non viene più segnalato. Il censimento vale per **indirizzo MAC**: se un altro apparecchio
prende lo stesso IP, non eredita il nome né la fiducia. Un MAC generato a caso può cambiare:
in quel caso il dispositivo ricompare come nuovo.

### Localizza

Una pagina a tutto schermo per una cosa sola, costruita su un radar grande.

Se il telefono sente il suo segnale (Bluetooth o rete Wi-Fi):

- **Avvicinati**: la cosa è un anello alla sua distanza («è su questo cerchio»), con il punto più
  forte raggiunto e l'andamento. Se cresce, vai nella direzione giusta. Un beep accelera e sale di
  tono, come un sensore di parcheggio.
- **Da che parte?**: ti giri su te stesso con il telefono sul petto. Il corpo fa da schermo a ciò
  che arriva da dietro, e sul radar compaiono uno spicchio e una freccia che seguono il telefono.

È una stima. Muri, mobili e riflessi la disturbano: ripeti la misura da due punti diversi. La
bussola non richiede permessi.

Per una rete Wi-Fi il giro si fa **a tappe**: l'app dice quando fermarti e quando girarti, e fra
quanti secondi arriva la prossima misura. Sono quattro tappe, circa mezzo minuto, perché Android
concede quattro ricerche ogni due minuti; sei per la rete a cui il telefono è collegato, che si
legge ogni tre secondi.

Per avvicinarsi a una rete a cui il telefono **non** è collegato le ricerche si spendono dove ti
fermi: l'accelerometro (nessun permesso) capisce quando, dopo qualche passo, stai fermo per circa
un secondo e mezzo, e solo allora misuro. Ogni misura si confronta con quella di prima: sotto i
4 dB è rumore («Come prima»), fra 4 e 8 dB è solo «forse», oltre è «più forte» o «più debole».
Con una sola ricerca per punto, a parità di distanza, il fading porta una differenza di almeno
4 dB quasi una volta su due. C'è anche «Misura adesso»; senza accelerometro si misura a tempo.

Per Bluetooth e rete collegata il livello è la **mediana** delle letture degli ultimi 3 secondi
(almeno tre), e «ti stai avvicinando» viene dalla **pendenza mediana** (Theil-Sen) su almeno
quattro letture: 4 dB lungo la finestra. Parole, radar e beep usano lo stesso livello. Scelti su
una simulazione (300 camminate da 90 s a 1 m/s verso e via dalla sorgente, fading di Rice K=3 dB
per ciascuno dei tre canali, ombra del corpo 6 dB): con annunci ogni 0,2-0,5 s il ritardo medio
scende da 3,7 a 1,1 s e il tempo in cui si dice la direzione sbagliata dal 29% al 6-12%; ogni
secondo da 3,4 a 1,7 s e dal 27% al 16%. Con letture ogni 2-3 s nessun metodo fa miracoli: la
pendenza aspetta più a lungo (circa 4 s) ma sbaglia molto meno (dal 22% al 7% per la rete
collegata). Per le parole sulla distanza il 5 GHz conta 6 dB in più: alla stessa distanza arriva
più debole del 2,4 GHz.

Un dispositivo collegato al router che il telefono non sente si cerca **per esclusione**: mentre
la pagina è aperta l'app gli chiede di continuo, una domanda alla volta, se risponde ancora; tu
stacchi una spina alla volta. Quando smette di rispondere l'app lo dice e suona: era quella. Lo
dice solo dopo due silenzi di fila, e solo se prima rispondeva; una risposta incerta non conta.
Serve che il telefono sia collegato alla stessa rete, e non chiede nulla mentre un controllo è in
corso. Se nel frattempo compare un segnale proprio dell'apparecchio, propone di seguire quello.

### Cerca un obiettivo

Serve per le telecamere che in rete non si vedono: spente, con scheda di memoria, con una SIM. Un
obiettivo rimanda la luce verso chi la manda; la torcia sta accanto alla fotocamera, quindi un
obiettivo compare come un puntino brillante.

- Si usa **un oggetto alla volta, da mezzo metro**: si sta fermi tre secondi, poi ci si sposta di
  lato di una decina di centimetri. Un obiettivo piccolo rimanda la luce solo dentro un cono
  stretto: girare su sé stessi non serve.
- Finché il telefono si muove la torcia resta accesa. Quando si ferma lampeggia poche volte, e
  l'app confronta le immagini con e senza luce: così scarta lampade e spie, che brillano anche da
  sole.
- Ogni puntino segnato è **un riflesso da controllare**, non una telecamera: anche viti, vetri e
  plastiche lucide riflettono. «Guarda da vicino» ingrandisce, spiega le differenze e fotografa.
- **Può non vedere gli obiettivi più piccoli**, per esempio quelli nascosti in un caricabatterie, e
  quelli coperti, dietro un vetro scuro, girati altrove o in mezzo a tanti puntini chiari, come
  una stoffa a pallini. Nelle prove pubblicate, app e
  rilevatori di telecamere nascoste ne lasciano sfuggire molte ([UCL, SOUPS 2026](https://www.usenix.org/system/files/soups2026-polamarasetty.pdf),
  [EFF, 2026](https://www.eff.org/deeplinks/2026/12/we-tested-20-apps-claim-find-hidden-cameras-they-were-confusing-often-unreliable)).
  Aiuta a guardare meglio, non sostituisce gli occhi.
- I lampi sono al massimo due al secondo. Chi soffre di epilessia fotosensibile, o non li
  sopporta, sceglie la **luce fissa**: allora vengono segnate anche lampade e spie.
- Un tondo ingrandisce quattro volte il primo riflesso fermo, preso dallo stesso fotogramma: si
  vede subito se è un vetrino rotondo o il taglio di una vite.
- Le immagini restano sullo schermo. Si salvano solo le foto che scatti tu e le immagini che
  salvi con **«Salva immagine»** (il fotogramma con i cerchi numerati, sotto ogni punto
  ingrandito, la data e l'ora), e finiscono nel controllo guidato.
- Nella grafica tecnica, **«Registra una prova»** ripete il confronto e salva per al massimo
  cinque secondi i grigi della parte centrale (fino a 1280×960, JPEG di qualità 95), con ciò che
  ne ha detto il motore e la tua risposta («c'è un obiettivo vero?»), in uno zip di al massimo
  28 MB nella cache dell'app; restano le ultime dieci. Lascia il telefono solo se la condividi o la
  salvi in una cartella. Sul PC la si rifà girare con `tools/ProvaRiflessi.java`:
  `javac -d /tmp/prove app/src/main/java/com/ciunix/sentinella/{Glints*,Trial}.java tools/ProvaRiflessi.java`
  e poi `java -cp /tmp/prove ProvaRiflessi prova-*.zip`.

### Controllo guidato

Accompagna nella stanza in dieci punti, con le prese e il soffitto fra i primi perché chi cerca da
solo spesso li salta. Per ogni punto dice che cosa guardare; tu rispondi «Niente di strano», «C'è
qualcosa» o «Salta», con una nota e le foto che vuoi. Al punto della rete risponde il telefono,
con l'esito del suo controllo.

- Alla fine c'è un **resoconto in PDF** da tenere o da mandare a chi ospita, alla piattaforma o alla
  polizia: che cosa è stato guardato, che cosa si è visto, che cosa è rimasto fuori. Contiene gli
  indizi sui soli apparecchi sospetti: gli altri possono essere di altre persone, e se ne dice solo
  il numero.
- Sotto ogni foto ci sono l'ora e l'impronta SHA-256 dell'originale, che si può condividere a parte.
- Il resoconto **non dimostra** che nel posto non ci siano telecamere o microfoni, e lo dice.
- Foto e controlli stanno nella memoria privata dell'app, non nella galleria. Escono solo verso
  l'app che scegli per condividerli, o nella cartella che scegli per salvare il PDF.

### Aperto verso Internet

Nel controllo completo l'app chiede al router, con UPnP e **in sola lettura**, quali porte lascia
aperte verso Internet e verso quale apparecchio. È il router a dirlo: da Internet l'app non prova.

- Viene segnalato, anche se è tuo, ciò che può riprendere, ascoltare o custodire file, e ciò che
  non si riesce a riconoscere; su qualunque apparecchio, una porta che di solito serve a un video,
  a una pagina di amministrazione o a un comando a distanza. Le porte che aprono da sole console,
  chiamate e scambi di file sono solo elencate.
- Se il router sta a sua volta dietro un'altra rete, le aperture sono elencate senza avviso: da
  Internet di solito non ci si arriva.
- Oltre a trovare il router e leggerne la scheda, l'app può fargli solo quattro domande, tutte di
  lettura, e nessun comando: non è in grado di cambiarlo.
- Se il router tace, o se l'elenco è vuoto, **non vuol dire che da fuori nessuno possa guardare**.
  Molti router hanno la funzione spenta, le porte aperte a mano possono mancare, e molte telecamere
  si collegano da sole al servizio di chi le produce.

### Pagina di amministrazione

Se un dispositivo ha una pagina web di gestione, l'app la apre al suo interno. Mini
telecamere P2P di solito non ne hanno una.

- L'app **non prova password**: se ti serve il login, lo scrivi tu.
- La pagina può parlare **solo con quel dispositivo**.
- Gira in un **processo separato** dall'app. Quando la chiudi, cookie e cache vengono
  cancellati.

### Flusso video

Per una telecamera **che hai dichiarato tua** (con «Lo conosco») compare «Mostra il video».
Inserisci tu l'indirizzo RTSP e, se servono, nome utente e password; l'app mostra il flusso al
suo interno.

- Vale **solo** per una telecamera tua, nella rete a cui è collegato il telefono. Un indirizzo
  che porta su Internet viene rifiutato.
- L'app **non prova password e non aggira l'autenticazione**: usa ciò che scrivi, una volta. Se
  la telecamera rifiuta si ferma, e riprova solo se lo chiedi tu.
- L'indirizzo si può trovare in tre modi: per le marche più diffuse l'app propone il percorso
  consueto; «Trova l'indirizzo (ONVIF)» lo chiede alla telecamera, con le tue credenziali;
  altrimenti lo scrivi a mano.
- Se la telecamera **cambia indirizzo IP**, le credenziali la seguono: non vanno mai a chi ha
  preso il suo posto.
- Legge video **H.264 e H.265**, audio **AAC e G.711**. MJPEG no: in quel caso l'app offre di
  aprire il flusso in un altro lettore, e avvisa che riceverà le credenziali.
- L'audio parte spento. Il telefono di traverso, o l'apposito pulsante, mostra il video a
  schermo intero.
- Sopra il video c'è sempre scritto se è **in diretta, fermo o in pausa**. Se il collegamento
  cade dopo che il video si è visto, l'app riprova da sola per circa un minuto.
- Quando il video non parte, l'app dice perché: password, percorso, porta, formato, telecamera
  occupata o spenta.
- La password si salva cifrata, con una chiave che resta nel Keystore del telefono. Tutto si
  cancella con «Dimentica questa telecamera» o con «Non lo conosco più».

### Come disattivare un apparecchio

Per ogni sospetto l'app propone passi con disegni, in questo ordine di prudenza:

1. fotografa l'apparecchio com'è;
2. copri l'obiettivo;
3. se è nascosto, chiama il 112;
4. se è in vista, stacca la spina;
5. avvisa chi ospita (albergo, padrone di casa).

Se non sai quale spina sia, usa **Localizza**: per un apparecchio che il telefono non sente la
ricerca è per esclusione (vedi sopra). Se hai accesso al router, **Blocca dal router** apre la pagina del router
e ti dice quale indirizzo bloccare.

L'app non tenta password e non disturba il segnale. Disturbare il segnale o provare
password su apparecchi altrui è illegale. L'app non ti invita nemmeno a smontare
l'apparecchio.

### Far suonare un tracker

Un tracker trovato si può far suonare anche se non è tuo: è la funzione contro gli inseguimenti
che i produttori offrono a chiunque, senza account. L'app usa solo quella: si collega al tracker
via Bluetooth solo quando tocchi «Fallo suonare» e confermi.

| Tracker | Si può far suonare? |
|---|---|
| AirTag, accessori Apple Dov'è, AirPods | Sì, se il proprietario è lontano |
| Google Find Hub e gli altri che seguono lo standard DULT | Sì, se il proprietario è lontano; chi non lo dichiara può rifiutare |
| Samsung SmartTag, Tile, Chipolo con la sua app | No: solo il proprietario, o l'app del produttore |

Di solito un tracker rifiuta se il proprietario è vicino o lo era da poco. Il silenzio non prova
nulla: l'altoparlante può essere stato coperto o scollegato. Il suono lo sente anche chi ti sta
intorno, e l'app lo ricorda prima di avviarlo.

### Controllo continuo

Si attiva dall'app (prima si chiamava "Protezione automatica"). Un servizio:

- controlla ogni rete Wi-Fi a cui il telefono si collega, anche senza Internet, e scarta i
  risultati se la rete cambia a metà;
- fa un **giro ogni 5-10 minuti**, anche a schermo spento: guarda chi è entrato e chi è
  uscito, e riempie lo storico (a telefono fermo Android allunga da solo l'intervallo
  fino a circa dieci minuti);
- fa un **controllo completo ogni 3 ore** della stessa rete;
- cerca i tracker Bluetooth ogni 15 minuti circa;
- avvisa con una notifica solo se trova qualcosa di sospetto, e non ripete lo stesso avviso
  per 12 ore;
- **se lo chiedi**, avvisa anche per ogni dispositivo mai visto prima in quella rete, con una
  notifica a parte che si può silenziare da sola. Un telefono che cambia indirizzo può risultare
  nuovo più di una volta;
- riparte dopo il riavvio.

Costa batteria. Alcuni telefoni chiudono le app in background: in quel caso escludi
Sentinella dal risparmio energetico, altrimenti lo storico avrà buchi.

### Suoni

Per chi guarda la stanza e non lo schermo, l'app fa brevi beep: due note quando un controllo
avviato da te trova qualcosa da guardare (nessun suono se non c'è nulla: il silenzio non vuol dire
"tutto a posto"), un beep quando «Cerca un obiettivo» segna un riflesso nuovo, e la guida di
«Localizza», più il suono di quando, per esclusione, l'apparecchio smette di rispondere. Sono
accesi di norma; si spengono in Impostazioni o con l'altoparlante nelle
pagine che li usano. Con il telefono in silenzioso o in vibrazione, e durante una chiamata,
tacciono comunque. Il volume è quello di musica e video. Non fermano la musica. Un beep lo sente
anche chi è vicino. Il suono delle notifiche, come quelle del controllo continuo, si cambia nelle
impostazioni di Android.

## Che cosa rileva

| Dove | Che cosa | Come |
|---|---|---|
| Rete Wi-Fi | Telecamere IP, registratori NVR/DVR, videocitofoni | ONVIF (WS-Discovery), RTSP, porte Dahua 37777 / XMeye 34567 / Hikvision 8000 / Reolink 9000, intestazioni e titoli delle pagine web, certificato HTTPS, UPnP, mDNS (anche telecamere HomeKit), servizio PSIA, produttore dal MAC (elenco IEEE, con molti produttori di telecamere) |
| Rete Wi-Fi | Mini telecamere spia P2P | protocollo PPPP/CS2 (UDP 32108), in broadcast e a ogni indirizzo |
| Rete Wi-Fi | Telefoni usati come telecamera | nomi e pagine di app come IP Webcam e DroidCam |
| Rete Wi-Fi | Apparecchi con microfono: altoparlanti smart, assistenti vocali, smart TV, Chromecast, baby monitor | Google Cast, Sonos, AirPlay, Amazon, UPnP MediaRenderer, nomi dichiarati |
| Rete Wi-Fi | Dispositivi smart di tipo non chiaro (Tuya, HomeKit, Matter, ESP, Raspberry Pi), robot aspirapolvere | porta 6668, mDNS, nomi, produttore dal MAC |
| Rete Wi-Fi | Apparecchi comandabili a distanza | Telnet, VNC, desktop remoto |
| Rete Wi-Fi | Possibile intercettazione del traffico | più indirizzi con lo stesso MAC del router |
| Rete Wi-Fi | Rete senza cifratura; rete "gemella" con lo stesso nome ma senza protezione | elenco delle reti |
| Router | Apparecchi raggiungibili da Internet | porte dichiarate via UPnP, in sola lettura |
| Nella stanza | Riflessi che possono venire da un obiettivo | torcia e fotocamera |
| Nei paraggi | Reti Wi-Fi create da telecamere | nome della rete, produttore del punto di accesso |
| Bluetooth | AirTag e accessori Dov'è, AirPods, Google Find Hub, tracker DULT, Samsung SmartTag, Tile, Chipolo, Pebblebee | annunci Bluetooth LE |
| Bluetooth | Dispositivi con nome tipico di telecamere, o che si annunciano con il codice di un produttore di telecamere | nome e dati di produttore nell'annuncio |

Ogni dispositivo della rete finisce in elenco. Quelli di cui non si capisce nulla sono
mostrati come **non identificati**, non come innocui. Ogni segnalazione elenca gli indizi;
una sola porta aperta dà "da verificare", non "telecamera". Il nome con cui un apparecchio
si presenta aiuta a capire che cos'è, ma non cancella mai un sospetto.

L'app legge solo ciò che i dispositivi dichiarano da soli. Non prova password e non accede
a nessun apparecchio: la pagina di amministrazione si apre solo se la apri tu. L'unico comando
che manda a un apparecchio altrui è far suonare un tracker (e smettere), quando tocchi tu il
pulsante.

Tutto ciò che è stato capito di un apparecchio resta nel censimento: se a un controllo
successivo una risposta si perde, una telecamera già riconosciuta resta tale.

## Che cosa NON può rilevare

L'esito migliore è "nessun sospetto trovato". Non significa che il posto sia sicuro.

- Telecamere e registratori spenti, o che registrano su scheda di memoria senza rete: in rete
  non compaiono. «Cerca un obiettivo» può trovarne il riflesso, ma non sempre.
- Apparecchi collegati con una SIM, a un'altra rete Wi-Fi o a una VLAN separata: come sopra.
- Dispositivi su reti che isolano i client (frequente in alberghi e locali): l'app lo
  dichiara come "controllo incompleto".
- Microfoni e registratori senza radio.
- Tracker vicini al proprietario nel tempo: cambiano indirizzo ogni 15 minuti circa. Si può
  seguire solo un tracker lontano dal proprietario, per circa 24 ore.
- Reti molto grandi (più di 1022 indirizzi): viene controllato solo il blocco del telefono.
- Con una VPN in modalità "blocca le connessioni senza VPN" la scansione può fallire.
- Il segnale dei dispositivi collegati al router: il telefono non può misurarlo. Sul radar
  stanno sul bordo, e «Localizza» li cerca per esclusione, a meno che lo stesso apparecchio
  trasmetta un suo segnale; l'abbinamento a volte è solo probabile.
- Da che parte arriva un segnale: il radar lo dice solo in «Localizza», dopo che ti sei girato.
- Ciò che accade quando nessun controllo è in corso: lo storico lo segna "non controllato".

Per questo nell'app c'è sempre la sezione Stanza, e nella guida il capitolo «Che cosa non vedo».

## Come ottenere l'APK

### Con GitHub Actions (senza installare nulla)

1. Crea un repository su GitHub e carica questa cartella:
   ```
   git init && git add . && git commit -m "Sentinella" 
   git branch -M main
   git remote add origin https://github.com/UTENTE/sentinella.git
   git push -u origin main
   ```
2. Su GitHub apri **Actions**, scegli l'ultima esecuzione di **APK**.
3. In fondo alla pagina, sotto **Artifacts**, scarica `Sentinella-apk` (uno zip con
   `app-debug.apk`).

Il flusso esegue prima `tools/Controlli.java` (le regole del progetto), poi il collaudo del motore,
poi `gradle assembleDebug`. A parte, il job `schermate` apre ogni pagina su un Android simulato e
allega le immagini: se fallisce, l'APK esce lo stesso.

### Con Android Studio

Apri la cartella, attendi la sincronizzazione, poi **Build > Build APK(s)**. Da riga di
comando, con Gradle 8.13, JDK 17 e Android SDK 35: `gradle assembleDebug`. L'APK è in
`app/build/outputs/apk/debug/app-debug.apk`.

L'APK è firmato con `app/sentinella.keystore`, sempre lo stesso: ogni nuova versione
aggiorna la precedente senza disinstallare.

## Installazione

1. Copia `app-debug.apk` sul telefono (Android 8 o successivo) e aprilo.
2. Consenti l'installazione da origini sconosciute per l'app con cui lo apri.
3. Play Protect può mostrare un avviso perché l'app non viene dal Play Store e dichiara
   una versione di Android non recente (vedi sotto): scegli di installare comunque.

In alternativa: `adb install -r app-debug.apk`.

## Permessi

| Permesso | Perché |
|---|---|
| Posizione (precisa) | Android la richiede per leggere reti Wi-Fi e annunci Bluetooth. L'app non usa il GPS e non registra dove sei. Deve essere accesa anche la posizione del telefono. |
| Posizione "Consenti sempre" (facoltativo) | Cercare i tracker e leggere il nome della rete anche ad app chiusa. |
| Bluetooth | Ascoltare gli annunci dei tracker e dei dispositivi vicini. Collegarsi a un tracker, solo per farlo suonare quando lo chiedi tu. |
| Wi-Fi e rete | Conoscere la rete attuale ed elencare quelle nei paraggi. |
| Internet | Aprire connessioni verso i dispositivi della rete locale. Nessun server esterno. |
| Notifiche | Avvisarti quando il controllo continuo trova qualcosa. |
| Fotocamera | Cercare i riflessi degli obiettivi e scattare le foto del controllo guidato. Si chiede solo lì; il resto dell'app funziona anche senza. |
| Servizio in primo piano, avvio al riavvio, wake lock | Controllo continuo. |

La bussola (per «Da che parte?» in «Localizza») non richiede alcun permesso.

## Scelte tecniche da conoscere

- **targetSdk 29, voluto.** Da 30 Android impedisce di leggere gli indirizzi MAC dei
  vicini (`ip neigh`). Conseguenze: l'app non può andare sul Play Store e va installata a
  mano. Se nemmeno così i MAC sono leggibili, l'app lo dichiara e prosegue senza.
- Solo framework Android e JDK: niente AndroidX, niente Kotlin, niente layout XML. Le pagine
  sono disegnate dal codice; le icone sono disegni vettoriali in `res/drawable`.
- **Traffico in chiaro permesso** (`usesCleartextTraffic`): quasi nessun apparecchio di casa
  ha una pagina HTTPS valida, e senza questo la pagina di amministrazione non si aprirebbe.
  Il traffico in chiaro resta nella rete locale.
- **Safe Browsing e statistiche di WebView spenti.** Con Safe Browsing acceso, Google
  riceverebbe l'indirizzo delle pagine aperte; le statistiche invierebbero dati d'uso.
  L'app promette che nulla esce dal telefono, quindi sono disattivati.
- **Censimento in un file privato dell'app** (`censimento.txt`, nella cartella interna),
  scritto in modo atomico e **escluso dal backup** (`allowBackup="false"`). Se disinstalli
  l'app, lo perdi.
- **Elenco dei produttori** in `assets/vendors.txt`: letto sul telefono, mai scaricato.
- **Client RTSP scritto per l'app**, al posto del lettore di Android (`MediaPlayer`). Quello
  apre le connessioni in un processo di sistema: su un Wi-Fi senza Internet le manda sui dati
  mobili. Inoltre non decodifica le password con caratteri speciali, non legge l'audio G.711 e
  accumula qualche secondo di ritardo. Qui ogni connessione è legata al Wi-Fi e tutto passa
  dentro una sola connessione TCP; ad Android resta la decodifica (`MediaCodec`).
- **Credenziali della telecamera** nelle preferenze private, escluse dal backup. La password è
  cifrata con una chiave del Keystore; se il Keystore del telefono è difettoso si salva in
  chiaro, sempre lì.
- **PDF scritto dall'app** (`Pdf`), al posto del `PdfDocument` di Android. Quello salva le foto
  senza comprimerle: un resoconto con qualche foto peserebbe decine di megabyte. Qui ogni JPEG
  entra così com'è, una foto alla volta in memoria, con l'Helvetica che ogni lettore di PDF ha
  già (i caratteri che non copre diventano "?"). E, senza Android, si collauda su PC.
- **Beep generati dall'app** (`Beeper`): una sinusoide con attacco e coda morbidi, scritta in un
  solo `AudioTrack` statico che a ogni beep si ferma, si riscrive e riparte. Niente file, niente
  thread, nessuna attesa per chi chiama; volume di musica e video, nessuna richiesta di focus.
  Se il telefono rifiuta la traccia, l'app resta muta e va avanti.
- Ottantadue file sorgente.
  - Trentuno **senza Android**, collaudabili su PC: `Symbol`, `Names`, `Vendors`,
    `RadioRules`, `NetworkScanner`, `Census`, `Times`, `Advice`, `Verdict`, `Waves`, `Finder`,
    `Lang`; `Section` (le sezioni), `Radar` (dove va ogni punto del radar), `SameDevice` (il
    segnale proprio di un apparecchio di rete), `Guide` (la guida); per il video `Link` (la rete
    da usare), `Login` (Basic e Digest), `Rtsp` (il collegamento), `Rtp` (dai pacchetti ai
    fotogrammi), `Onvif` (la ricerca dell'indirizzo); `Xml` (le risposte di telecamere e router),
    `Gateway` (le domande al router), `Chime` (il suono dei tracker), `Glints` con
    `GlintsMotion`, `GlintsSpots` e `GlintsTrack` (i riflessi degli obiettivi), `Trial` (una
    prova registrata), `RoomCheck` (il controllo guidato e il testo del resoconto), `Pdf`.
  - Cinquantuno **di collegamento ad Android**: `Inspector`, `GuardService`, `MainActivity` (il
    guscio e la pila delle pagine), `SideBar` (la barra laterale), `Overview` (che cosa c'è da
    guardare in ogni sezione), `Rows` (le righe degli elenchi), `Signals` (l'ascolto comune);
    le sezioni `HomePages`, `WifiPages`, `DevicePages`, `BluetoothPages`, `TrackerPages`,
    `LookPages`, `GuidePages`, `SettingsPages`; il radar `RadarView`, `RadarPanel`,
    `WavePanel`, `WaveView`; «Localizza» `LocatePages`, `FinderView`, `Compass`, `Motion` (passi
    e soste); `AdminActivity` (la pagina di amministrazione, in un processo a parte),
    `CameraActivity`, `CameraPlayer`, `Streams` e `Vault` (il video di una telecamera propria, la
    sua configurazione e la password cifrata), `BleSession`, `LiveSignals`, `Locales` (la
    lingua), `Ui`, `StripView`; `LensActivity`, `LensSearch`, `LensCloseUp`, `LensCamera`,
    `LensJob`, `LensSpecs`, `GlintView`, `LensPicture` e `LensRecorder` (la ricerca degli
    obiettivi: fotocamera, torcia, sguardo da vicino, immagini salvate, prove registrate);
    `Ringer` e `RingPanel` (far suonare un tracker); `RoomPages`, `RoomParts`, `RoomStore`,
    `Report`, `ReportPage` e `ReportProvider` (il controllo guidato, il PDF e la sua
    condivisione); `Beeper` (i beep).

## Lingua

L'app è in italiano e in inglese. Di norma segue la lingua del telefono (italiano per tutte
le lingue diverse dall'inglese); da **Impostazioni**, in fondo alla barra laterale, si sceglie fra
Sistema, Italiano e English, e la scelta vale anche per esiti e notifiche.

- I testi delle schermate stanno in `app/src/main/res/values/strings.xml` (italiano) e
  `app/src/main/res/values-en/strings.xml` (inglese).
- I testi del motore (esiti, consigli, indizi) non dipendono da Android: ogni classe riceve
  un `Lang` e sceglie fra le due versioni, così si collaudano su PC in entrambe le lingue.
- Gli indizi tecnici di un dispositivo già salvato restano nella lingua in cui sono stati
  scritti fino al controllo completo successivo; titoli, spiegazioni e consigli cambiano
  subito.

## Per chi continua il lavoro

Le regole, i comandi e lo stato del progetto sono in `AGENTS.md` (anche per gli assistenti di
programmazione; `CLAUDE.md` lo richiama). In `docs/`: `mappa.md` dice chi fa che cosa e dove
finiscono i dati, `trappole.md` gli errori già fatti per ogni area, `ricette.md` i passi per i
lavori comuni, `collaudo.md` come si prova senza telefono e che cosa resta da provare con uno.

## Collaudo

`java tools/Controlli.java` controlla in pochi secondi le regole del progetto: le due lingue
allineate, lo stile, i permessi, le classi del motore senza Android. `gradle -p lab test` apre le
schermate vere su un Android simulato (vedi `lab/LEGGIMI.md`).

Se sul PC mancano Java o Gradle, `. tools/strumenti.sh` li scarica dai siti ufficiali in una cache,
ne controlla l'impronta e li usa solo in quella shell (Linux).

Per il motore serve solo un JDK (11 o successivo):

```
SRC=app/src/main/java/com/ciunix/sentinella
javac --release 11 -Xlint:all -encoding UTF-8 -d /tmp/out \
  $SRC/Lang.java $SRC/Symbol.java $SRC/Names.java $SRC/Vendors.java \
  $SRC/RadioRules.java $SRC/NetworkScanner.java $SRC/Census.java $SRC/Times.java \
  $SRC/Advice.java $SRC/Verdict.java $SRC/Waves.java $SRC/Finder.java \
  $SRC/Link.java $SRC/Login.java $SRC/Rtp.java $SRC/Rtsp.java $SRC/Xml.java \
  $SRC/Onvif.java $SRC/Gateway.java $SRC/Chime.java $SRC/RoomCheck.java $SRC/Pdf.java \
  $SRC/Glints*.java $SRC/Trial.java $SRC/Section.java $SRC/Radar.java \
  $SRC/SameDevice.java $SRC/Guide.java test/*.java
java -cp /tmp/out com.ciunix.sentinella.ScannerTest
java -cp /tmp/out com.ciunix.sentinella.RtspTest
java -cp /tmp/out com.ciunix.sentinella.OnvifTest
java -cp /tmp/out com.ciunix.sentinella.GatewayTest
java -cp /tmp/out com.ciunix.sentinella.RoomTest
java -cp /tmp/out com.ciunix.sentinella.GlintsTest
java -cp /tmp/out com.ciunix.sentinella.TrialTest
java -cp /tmp/out com.ciunix.sentinella.RadarTest
java -cp /tmp/out com.ciunix.sentinella.LocateTest
java -cp /tmp/out com.ciunix.sentinella.GuideTest
```

`RtspTest` e `OnvifTest` parlano con telecamere finte che ricalcolano per conto loro l'impronta
delle credenziali e contano i tentativi. La ricostruzione dei fotogrammi è stata confrontata, bit
per bit, con video veri impacchettati da ffmpeg e da GStreamer. La decodifica sul telefono, che
dipende dal modello, resta da provare.

`ScannerTest` avvia dispositivi finti su 127.0.0.x (server TCP e UDP) e verifica che vengano
trovati e classificati; controlla poi regole Wi-Fi e Bluetooth, falsi allarmi (per esempio
"Hotel Camera 101"), annullamento e reti grandi. Senza privilegi di amministratore salta i
due controlli sulle porte 23 e 554. Controlla anche le regole per far suonare un tracker, gli
avvisi per i dispositivi nuovi e quali porte aperte meritano un avviso.

`GatewayTest` avvia router finti su 127.0.0.x, ognuno con un difetto di quelli veri: elenchi che
non finiscono, voci nascoste, risposte da chi non è il router. Ogni router segna le domande che
riceve, e il collaudo verifica che siano solo di lettura.

`RoomTest` controlla il controllo guidato: salvataggio e rilettura, anche di un file rovinato,
conti, che cosa entra nel resoconto e che cosa no, e la struttura del PDF, con le foto intatte.

`GlintsTest` mette il motore dei riflessi davanti a una stanza simulata, con la torcia che
risponde in ritardo: un obiettivo va segnato anche con la mano che trema, lampade, spie che
lampeggiano da sole e riflessi lunghi o larghi no; la torcia non si riaccende mai prima di mezzo
secondo, e con la luce fissa non si spegne mai. `TrialTest` scrive e rilegge una prova registrata,
anche rovinata apposta, e ci fa girare sopra il motore.

`test/stubs` contiene sagome minime delle classi Android: servono solo a far controllare a
`javac` sintassi e tipi dei file Android, senza SDK. Non entrano nell'APK.

```
javac --release 11 -Xlint:all -encoding UTF-8 -d /tmp/outa \
  $(find test/stubs -name '*.java') app/src/main/java/com/ciunix/sentinella/*.java
```

## Aggiornare l'elenco dei produttori

`assets/vendors.txt` si genera con `tools/VendorList.java`. I dati vengono dall'**elenco
pubblico IEEE** (MA-L, MA-M, MA-S) nella copia distribuita da systemd (`hwdb.d/20-OUI.hwdb`).
Lo strumento accorcia i nomi e segna che cosa produce di solito ogni marca (telecamere,
apparecchi smart, audio, TV e così via). Da riga di comando, con un JDK 11 o successivo:

```
curl -O https://raw.githubusercontent.com/systemd/systemd/main/hwdb.d/20-OUI.hwdb
java tools/VendorList.java 20-OUI.hwdb app/src/main/assets/vendors.txt
```

Ogni riga del file prodotto ha un codice del tipo, il nome, una tabulazione e i prefissi. Le
marche di videosorveglianza sono nella tabella `BRANDS` dello strumento: per riconoscerne
una nuova si aggiunge lì e si rigenera il file.
