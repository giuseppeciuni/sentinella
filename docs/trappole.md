# Trappole: ciò che è stato imparato a fatica

Ogni voce: **la tentazione** → perché si rompe → che cosa fare invece. Fra parentesi il file in cui
vive la regola: prima di cambiarla leggi il commento che c'è lì. Le sezioni seguono la tabella del
punto 6 di `AGENTS.md`. Le fonti dei fatti tecnici (documenti Android, RFC, bozze IETF, codice
AOSP) sono nelle note sul ramo locale `wip/appunti`, cartella `spec/` (vedi `docs/collaudo.md`).

## Sezioni e guscio

- **Spegnere l'ascolto uscendo da una pagina e riaccenderlo entrando nella prossima** → Android
  concede cinque ricerche Bluetooth in 30 s (su molte versioni la sesta resta muta senza dirlo) e
  quattro ricerche Wi-Fi ogni due minuti: chi passa fra le sezioni le brucerebbe e vedrebbe radar
  vuoti. L'ascolto è uno solo, `Signals`, acceso da `MainActivity.listen` dove i segnali si
  vedono; sulla scheda di una cosa resta acceso 20 s (`stopSoon`), e dopo una pausa riparte non
  prima di 8 s (`RESUME_GAP_MS`). Una pagina non chiama mai `LiveSignals.start`/`stop`: riceve
  i segnali con `Signals.Listener` e li chiede con `host.signals()`. (`Signals`, `MainActivity`)
- **Lasciare che una pagina nascosta riceva segnali** → disegnerebbe su View che non ci sono più
  o farebbe partire beep e domande da una pagina chiusa. `render()` toglie il destinatario
  (`setListener(null)`) prima di disegnare e lo rimette solo per la pagina in cima; `onStop` spegne
  tutto. (`MainActivity.render`)
- **Rifare l'elenco intero a ogni segnale, in ordine di forza** → l'ordine cambia ogni secondo e
  la riga scappa da sotto il dito: si tocca la cosa sbagliata e si apre la scheda di un altro.
  Mentre la pagina è aperta ogni riga tiene il suo posto; chi arriva va in fondo al suo gruppo;
  si rifà solo la riga il cui aspetto è cambiato; chi tace sbiadisce e lascia l'elenco dopo 60 s
  (`BluetoothPages.Shelf`, `GONE_MS`); l'ordine riparte da capo solo se la pagina è rimasta chiusa
  più di 15 s (`CLOSED_MS`). Lo stesso in `WifiPages` (reti vicine), `TrackerPages.arrange`,
  `LookPages.fillList`. Anche i punti del radar restano al loro posto (`Radar.place`).
  Bluetooth e Tracker, per scelta del proprietario (dicembre 2026), si rimettono in ordine di
  vicinanza dentro ogni gruppo, ma solo ogni `REORDER_MS` (4 s) e mai se il dito è sullo schermo
  o l'ha lasciato da meno di `HOLD_MS` (3 s): `MainActivity.dispatchTouchEvent` lo ricorda
  (`touchedWithin`). Non togliere la pausa dopo il tocco: è ciò che tiene ferma la riga.
- **Colorare una cosa a modo suo in una pagina** → la stessa telecamera rossa sul radar e ambra
  nell'elenco: chi guarda non sa a quale credere, e il rosso spaventa più di quanto l'indizio
  valga. Un nome o una marca sono un indizio: ambra, come nell'esito (`Verdict`). Il colore viene
  dalla cosa trovata quando c'è (`Radar.of(finding, rssi)`, `ui.badge(finding, ...)`); solo ciò che
  non ha una voce del controllo usa il tono del segnale (`Waves.Tone`), che deve dire lo stesso
  (commit 37e2dc6). Mai il colore da solo: il segno sul disegno («!», spunta) resta. (`Waves`)
- **Contare in un posto e elencare in un altro** → la barra dice «Wi-Fi 3» e la pagina ne mostra
  due: la persona cerca la terza e non la trova, o smette di credere ai numeri. Numero della barra
  laterale, numero e nomi della scheda del Controllo e «Da guardare» del Wi-Fi vengono tutti da
  `Overview.watch(section)`, rifatta a ogni `render()`; ogni cosa sta in una sezione sola
  (`Section.of`). Una cosa nuova da segnalare si aggiunge lì, non in una pagina. Tracker e
  Bluetooth uniscono all'ascolto le voci dell'ultimo controllo: chi adesso tace resta in elenco,
  velato, con l'ora in cui si è sentito. Un nome sospetto sentito solo dal vivo si vede subito ma
  si conta dal controllo dopo. (`Overview`, `BluetoothPages`, `TrackerPages`)
- **Tenere solo nella pagina a che punto è un controllo** → dura un minuto, lo schermo si spegne
  prima, e la fine arriva mentre la pagina non ascolta: il controllo dopo partiva con la barra dove
  era rimasta (segnalato dal proprietario). Lo tiene `Inspector.progress`, che torna a zero alla
  fine di ogni controllo; la pagina lo rilegge in `onStart` e a ogni controllo nuovo.
  (`MainActivity.catchUp`; lo prova `ControlloLab.nuovoControlloDaZero`)
- **Lasciare ferma la barra mentre il controllo aspetta** → sembra bloccata: nella sezione Tracker
  saltava al 90% e restava lì per i dieci secondi dell'ascolto (segnalato dal proprietario). Ogni
  attesa la fa avanzare: con il tempo dove la durata è nota (ascolto Bluetooth, router fino a
  `Gateway.ALL_UNTIL_MS` con `Inspector.Ticker`, tabella dei vicini), a ogni lavoro finito dove si
  contano (riconoscere gli apparecchi, le porte). E solo in avanti, perché i lavori in parallelo
  finiscono in disordine (`NetworkScanner.Forward`, `Inspector.report`). Lo provano
  `ControlloLab.trackerDaZero` e `ScannerTest`.
- **Ridisegnare il radar a ogni quadro** → sessanta disegni al secondo per un impulso lento
  consumano batteria. `RadarView` chiede il quadro dopo solo mentre qualcosa si sposta; per
  l'impulso ne bastano quindici al secondo, e nessuno se la pagina non si vede.
- **Rimettere spiegazioni nelle pagine** («due righe per capire meglio») → le pagine tornano lunghe
  e due spiegazioni dello stesso fatto prima o poi si contraddicono. Le spiegazioni e i tutorial
  stanno in `Guide`, dietro il «?» della barra in alto. Nelle pagine restano solo queste righe,
  perché senza la persona sarebbe ingannata o in pericolo: l'esito non dice mai «sicuro»; che cosa
  non ho potuto controllare; davanti a una telecamera sospetta «Non toccarla: fotografala e
  coprila» con «Che cosa fare»; l'avvertenza prima del controllo guidato per chi teme qualcuno;
  l'avviso dei lampi; «Nessun cerchio non vuol dire nessuna telecamera»; la conferma prima di far
  suonare un tracker; le spiegazioni dei permessi; la didascalia del radar. Un fatto nuovo va in
  un capitolo della guida (`docs/ricette.md`).
- **Mettere la pagina dopo la barra laterale nel guscio** → la barra stretta ha una sua
  `ScrollView` (scorre sugli schermi bassi) e `Shot.take` del laboratorio allunga l'immagine
  misurando la prima `ScrollView` che trova: le immagini lunghe uscivano tagliate o vuote, e così
  ogni strumento che cerca "la" parte che scorre. In `buildShell` la colonna della pagina si
  aggiunge per prima, la barra dopo. (`MainActivity.buildShell`, `lab/.../Shot.java`)
- **Riaprire dopo una ricreazione la pagina che c'era** → scheda, «Lo conosco», «Localizza» e
  capitolo dipendono da una cosa scelta prima, tenuta in un campo che Android ha perso: si
  aprirebbero vuoti o sulla cosa sbagliata. Si ritrova la sezione, e sopra solo `PAGE_ROOM`,
  `PAGE_SETTINGS`, `PAGE_GUARD`. (`MainActivity.restore`)

## Scanner di rete

- **Chiamare `bindProcessToNetwork` per aprire una connessione verso la rete locale** → lega
  tutto il processo: un controllo che parte o finisce sposta sotto i piedi le connessioni degli
  altri (il video, il router). Lo usano solo lo scanner e "Risponde ancora?" in `Inspector`
  (sotto `SCAN_LOCK`) e `AdminActivity`, che vive in un processo suo. Tutto il resto passa da un
  `Link` (`Inspector.wifiLink`), che lega al Wi-Fi una connessione per volta. (`Inspector`)
- **Usare il nome dichiarato per togliere un sospetto** ("si chiama iPhone di Anna, quindi è un
  telefono") → il nome lo sceglie chi ha installato l'apparecchio. `Names.guess` può solo
  aggiungere indizi; il tipo `CAMERA` vince su tutti gli altri in `Device.getKind`.
  (`Names`, `NetworkScanner`)
- **Dare "telecamera" per una porta aperta** → una porta è un indizio. In `applyPortHints` la
  554 da sola vale 30 punti: "Possibile telecamera, da verificare" (`CAMERA_POSSIBLE` 25), non
  "Probabile" (`CAMERA_LIKELY` 60). Le porte deboli (8554 vale 20; 8000, 9000, 8899 valgono 10)
  sommate non passano `WEAK_CAP` 20, quindi da sole non fanno una telecamera. (`NetworkScanner`)
- **Aggiungere la parola "camera" fra quelle che indicano una telecamera** → in italiano è anche
  la stanza d'albergo: "Hotel Camera 101" diventerebbe un allarme. `CAMERA_WORDS` e
  `RadioRules.NAME_WORDS` usano solo parole composte ("ip camera", "netcam"...); `ScannerTest`
  controlla "Hotel Camera 101". (`NetworkScanner`, `RadioRules`)
- **Mostrare come innocuo ciò che non si capisce** → resta "non identificato", e l'esito lo conta.
  (`Verdict`)
- **Usare un testo arrivato dalla rete così com'è** (nome, titolo di pagina, SSID) → può essere
  lunghissimo o contenere caratteri di controllo. Passa da `NetworkScanner.clean(testo, massimo)`.
- **Scandire tutta una rete grande** → oltre `MAX_HOSTS` 1022 indirizzi si guarda solo il blocco
  del telefono e l'esito lo dice. (`NetworkScanner`)

## Censimento

- **Riconoscere un apparecchio dall'IP** → il router dà lo stesso IP a un altro: una telecamera
  erediterebbe il «Lo conosco» della TV. L'identità è il MAC (`mac:AA:BB:...`); l'IP serve solo se
  il MAC manca, e solo se il tipo non cambia (`Census.match`, `compatible`).
- **Credere che un MAC sia un apparecchio** → dietro certi ripetitori tutti hanno il MAC del
  ripetitore. Quando due IP hanno lo stesso MAC la chiave diventa `mac:...@ip` (`noteSharedMacs`,
  `macKey`). (`Census`)
- **Segnare uscito chi non ha risposto una volta** → i telefoni in risparmio saltano risposte.
  Esce solo dopo due controlli a vuoto e almeno 2 minuti, oppure dopo 20 minuti di silenzio
  (`Entry.unseen`, `LEAVE_MIN_MS`, `LEAVE_SURE_MS`). (`Census`)
- **Riempire i buchi fra due controlli** → fra due controlli lontani più di 45 minuti (`GAP_MS`)
  non si sa nulla: il periodo è "non controllato", mai presenza né assenza (`Presence.UNWATCHED`).
- **Trarre conclusioni da un controllo annullato o "sordo"** → se all'improvviso non risponde
  nessuno è il telefono che non sente (rete che isola i client): `record` riconosce chi vede ma non
  registra uscite (`isDeaf`, `scan.cancelled`).
- **Salvare altri dati sotto la chiave di un apparecchio e dimenticarsene** → la chiave cambia
  quando il MAC diventa leggibile o diventa condiviso (`adopt`). `Inspector.recordCensus` chiama
  `takeRenamed()` e sposta le credenziali con `Streams.rename`: chi aggiunge dati per chiave deve
  spostarli lì, nello stesso giro. (`Census`, `Inspector`, `Streams`)
- **Confrontare una rete con altre solo dal nome, o con i DNS IPv6** → «La rete è cambiata» guarda
  la stessa rete (nome e router uguali) e il MAC del router, e mai se Android non dice il nome
  (`Input.named`): due alberghi con «Rete Wi-Fi» darebbero l'allarme. I DNS sono solo IPv4,
  perché gli IPv6 cambiano con il prefisso del gestore. I DNS confrontati sono quelli della prima
  volta (`noteDns` non li sovrascrive): un router manomesso non diventa «normale» al controllo
  dopo. (`Census`, `Verdict.addChangedNetwork`, `Inspector.dnsOf`)
- **Cambiare il formato di `censimento.txt` senza pensarci** → è il dato più prezioso della
  persona. Righe con campi separati da `|`, caratteri speciali protetti in `write`, righe rovinate
  saltate in `parse`. Aggiungi campi in fondo alle righe, mai in mezzo, e chiedi prima.

## Storico

- **Scrivere il file dello storico a ogni elenco dell'ascolto** → l'elenco arriva sul thread
  grafico una volta al secondo. `Inspector.heard` scrive solo in memoria; il file lo scrive un
  thread a parte al massimo ogni minuto (`TIMELINE_SAVE_MS`) e quando l'ascolto si ferma
  (`Signals.stop`). (`Inspector`, `Signals`)
- **Scrivere il file fuori da `TIMELINE_LOCK`, o leggere lo storico in una presa e scriverlo in
  un'altra** → una scrittura vecchia finirebbe dopo «Cancella lo storico» e riporterebbe in vita ciò
  che la persona ha cancellato. `saveTimeline` legge e scrive nella stessa presa. (`Inspector`)
- **Chiudere una visita per una pausa in cui non ascoltavo** → il controllo continuo ascolta 10
  secondi ogni 5-15 minuti: il tracker nel borsello diventerebbe una riga a ogni giro. Una visita
  si chiude solo se ascolto e per 3 minuti non lo sento (`QUIET_MS`, anche un elenco vuoto conta:
  `Inspector.heard` non lo scarta) o dopo mezz'ora senza notizie (`UNWATCHED_MS`). (`Timeline`)
- **Prendere l'ora dell'elenco come ora dell'annuncio** → `seenAt` conta dall'accensione, e
  l'elenco dal vivo tiene chi si è sentito negli ultimi 12 secondi. `Timeline.heard` riceve l'ora
  vera e quella dall'accensione dello stesso istante, e converte. (`Timeline`)
- **Accendere l'ascolto nel Controllo o nello Storico per riempirlo** → è una decisione già presa
  (`Signals`): Android concede poche ricerche. Lo storico segna ciò che sentono le sezioni con il
  radar, «Localizza» e i controlli. La riga in cima alla pagina lo dice: senza, un giorno vuoto
  sembrerebbe un giorno senza nessuno intorno. (`HistoryPages`)
- **Aprire la scheda di ogni riga** → di un indirizzo di giorni fa non so più nulla, e la scheda
  direbbe solo che non c'è più. Si tocca solo ciò che c'è nell'ultimo controllo
  (`BluetoothPages.findingOf`). (`HistoryPages`)
- **Riconoscere una rete solo dal nome** → due alberghi chiamano la rete allo stesso modo, e il
  tracker «sentito in due reti» sparirebbe o comparirebbe per sbaglio. `Timeline.Place.same`
  confronta come `Census.find`: nome, router e MAC del router se di entrambe lo conosco. La rete la
  chiede `Inspector.currentPlace` al massimo ogni 15 secondi: l'ascolto arriva una volta al
  secondo. (`Timeline`, `Inspector`)
- **Contare «Senza Wi-Fi» come un posto per l'allarme** → può essere ovunque, anche a casa con il
  Wi-Fi spento: il tracker della persona che vive con te farebbe scattare l'allarme ogni giorno.
  `followers` conta solo reti Wi-Fi diverse, e mai ciò che la persona ha segnato. (`Timeline`)
- **Cambiare il formato di `storico.txt` senza pensarci** → come per `censimento.txt`: campi nuovi
  solo in fondo alla riga, e chiedi prima. `parse` ignora i campi in più, così il proprietario può
  tornare a una versione vecchia senza perdere lo storico. (`Timeline`)
- **Avvisare «ricompare» a ogni giro in cui il Bluetooth lo risente** → il controllo continuo
  passa ogni 5-10 minuti e ascolta 10 secondi: un giro saltato per caso sembrerebbe un ritorno.
  Ricompare solo chi torna dopo `Comeback.AWAY_MS` (30 minuti) di silenzio, o chi non c'era
  quando la persona l'ha scelto. L'ascolto arriva ogni secondo: il file `comeback` si riscrive al
  massimo una volta al minuto, o quando qualcuno torna. Un tracker o un telefono che cambia
  indirizzo diventa un'altra chiave: la scheda lo dice. (`Inspector.noticeComeback`)

## Posizione

- **Tenere il GPS acceso o aspettarlo** → consuma la batteria, e al chiuso può non rispondere
  mai. `Positions.refresh` chiede una lettura sola, al massimo una al minuto, e la annulla dopo
  `WAIT_MS`; il controllo non la aspetta: prende ciò che c'è alla fine (`current`). (`Positions`)
- **Usare librerie di Google per la posizione** → regola 10. Basta `LocationManager`; la fusione
  di GPS e rete solo da Android 12 (`FUSED_PROVIDER`), prima GPS e rete separati.
- **Fidarsi di ogni lettura** → certi telefoni danno 0,0 o una precisione di decine di
  chilometri quando non sanno nulla: `Fix.of` le scarta. La lettura più nuova non è sempre la
  migliore: al chiuso la rete dà ±500 m e il GPS di un minuto prima vale di più (`Fix.better`).
- **Contare le zone per dire quanto è lontano** → due letture a 50 m possono cadere in zone
  accanto, al confine. La distanza si misura fra i centri (`Fix.zoneMeters`), mai «zone diverse».
- **Mostrare le coordinate** → sono il dato più delicato dell'app: per ora lo schermo dice solo
  precisione, fonte e ora (`Fix.describe`, aspetto tecnico del Controllo). La pagina delle
  posizioni, il blocco con impronta e la cifratura li ha decisi il proprietario, per dopo.
- La posizione salvata è quella **del telefono** quando ha sentito qualcosa, non della cosa:
  il segnale arriva da 10 a 100 metri. Le pagine devono dirlo.
- **Segnare con una posizione vecchia** → direbbe un posto dove la cosa non c'era. `recordTrail`
  non segna nulla senza una lettura degli ultimi cinque minuti. (`Inspector`)
- **Scrivere nel database dal thread grafico, o a ogni elenco dell'ascolto** → l'elenco arriva
  una volta al secondo: `Inspector.heard` segna al massimo una volta al minuto
  (`TRAIL_LIVE_MS`), su un thread a parte. Un errore del database non ferma un controllo.
- **Caricare tutte le posizioni per mostrarle** → decisione del proprietario: si leggono 50 alla
  volta (`TrailDb.top`), già in ordine grazie al riassunto `things`.
- **Una riga a ogni lettura** → le cuffie del vicino sentite tutta la notte riempirebbero il
  file: una riga per cosa, zona e giorno; per tracker e cose da verificare una riga nuova anche
  quando tornano in una zona già vista, così resta la strada (`Trail.joins`).
- **Cancellare le righe scadute senza rifare il riassunto** → un tracker resterebbe «a 25 km»
  dopo che le righe lontane sono sparite (`TrailDb.resummarize`). Le scadenze sono per tipo,
  mai oltre un anno (`Trail.keep`), e c'è un tetto di `MAX_POINTS` righe: oltre, via prima le
  più vecchie degli apparecchi qualunque.
- **Dire «ti segue» da una posizione qualunque** → la posizione dalla rete sbaglia di 1-2 km, e
  un tracker fermo sembrerebbe viaggiare. Distanza solo da letture entro `TRAVEL_ACCURACY_M`
  (300 m), almeno `FOLLOW_M` (1,5 km: due zone accanto distano già circa 1 km) e almeno dieci
  minuti fra prima e ultima volta (`Trail.follows`). L'esito si rifà dopo aver segnato la
  posizione di adesso, se no l'ultimo passo del viaggio non conterebbe. (`Inspector.doCheck`)
- **Leggere tutte le posizioni per una pagina, o tenerle in memoria** → si chiede a `TrailDb`
  una pagina sola (`top`, `points`, con una riga in più per sapere se ce n'è un'altra), sul
  thread grafico perché sono 51 righe con l'indice. Un errore del database lascia la pagina
  vuota, non chiude l'app. (`PositionPages`)
- **Cambiare l'ordine dell'elenco solo nella domanda** → l'indice `things_list` contiene la
  stessa espressione (`FAR_FIRST`): se sono diverse SQLite non lo usa più, e con molte cose
  l'elenco rilegge e riordina tutta la tabella. Gli indici si creano in `onOpen`, non con una
  versione nuova, perché le versioni di prova che conoscono solo la 1 aprano ancora il file.
  (`TrailDb`)
- **Aggiungere un pulsante per le mappe** → il proprietario le ha rimandate: un'app di mappe o un
  sito ricevono la posizione, e `Controlli` vieta indirizzi Internet nel codice. Per ora solo
  «Copia le coordinate».
- **Credere che le coordinate siano protette** → per ora sono in chiaro in
  `databases/posizioni.db`, nella memoria privata dell'app (backup spento). Cifratura e blocco
  con impronta o PIN li ha rimandati il proprietario: arrivano insieme, prima di mostrarle.

## Controllo continuo

- **Togliere la notifica di allarme quando un giro non trova nulla** → un giro incompleto o un
  apparecchio che ha saltato una risposta farebbero sparire un sospetto vero. Si cancella solo se
  l'esito è proprio `Verdict.Level.CLEAR`, e solo allora si dimentica la firma.
  (`GuardService.report`)
- **Prendere per buona una risposta muta del router in un giro di sfondo** → l'avviso «raggiungibile
  da Internet» sparirebbe e al giro dopo tornerebbe come nuovo. Nei giri di sfondo `SILENT` e
  `REFUSED` non sostituiscono la risposta di prima della stessa rete; solo un controllo fatto a mano
  può farlo. (`Inspector.askRouter`)
- **Chiedere al router a ogni giro** → solo `MODE_FULL` chiede; i giri rapidi e quelli dei soli
  tracker riportano la risposta di prima se la rete è la stessa (`lastAnswer`, `lastAnswerKey`).
  Senza, l'avviso comparirebbe e sparirebbe. (`Inspector.doCheck`)
- **Annunciare i dispositivi nuovi confrontando con l'ultimo controllo e basta** → un giro
  annullato ripeterebbe i nomi di prima. `Census.newcomers(net, start)` dà solo chi è comparso nel
  controllo cominciato a `start` o dopo; mai al primo controllo di una rete, mai i conosciuti, il
  router o il telefono stesso. (`GuardService.reportNew`)
- **Fare un giro mentre un tracker suona** → collegato, il tracker tace e il giro non lo troverebbe,
  e la ricerca Bluetooth disturberebbe il collegamento: `patrol` salta se `Ringer.isBusy()`.
- **Scrivere i testi delle notifiche con il contesto del servizio** → il servizio può essere nato
  prima di un cambio di lingua. Usa `text(id)` di `GuardService`, che avvolge ogni volta con
  `Locales.wrap`.
- **Usare un timer interno per i giri** → a schermo spento il processore dorme. La sveglia è
  `AlarmManager.setAndAllowWhileIdle` (ogni 5 minuti, Android allunga fino a circa 10), con un
  wake lock preso appena arriva.

## Router

- **Aggiungere un'azione SOAP "solo per leggere meglio"** → le azioni possibili sono l'`enum Action`
  con quattro letture: `GetGenericPortMappingEntry`, `GetExternalIPAddress`, `GetStatusInfo`,
  `GetFirewallStatus`. `GetSpecificPortMappingEntry` sembra una lettura ma su router che passano
  dal NAT dell'operatore apre una porta per un minuto (RFC 6970, 5.7). Ogni `Add`, `Delete`, `Set`,
  `Request`, `Force` cambia il router. `GatewayTest` controlla che i router finti non ricevano
  altro. (`Gateway`)
- **Seguire un indirizzo dato dal router** → chiunque nella rete può rispondere alla ricerca SSDP
  fingendosi router. Contano solo risposte dall'IP del router; LOCATION, URLBase e controlURL devono
  essere `http` sullo stesso indirizzo letterale, altrimenti si ignorano; niente redirect.
- **Fermarsi al primo errore 606** → 606 nasconde una voce sola, dopo possono essercene altre: si
  prosegue (al massimo 16 di fila, `MAX_HIDDEN`). Un errore alla prima voce è "il router non lascia
  leggere" (`REFUSED`), non "elenco vuoto"; dopo la prima voce qualunque errore chiude l'elenco.
- **Leggere il silenzio come "tutto chiuso"** → su molti router la funzione è spenta di fabbrica, le
  aperture fatte a mano possono mancare e molte telecamere passano dal servizio del produttore
  senza aprire porte. I cinque esiti (`SILENT`, `REFUSED`, `PARTIAL`, `EMPTY`, `OPEN`) restano
  distinti e nessuno dice "sicuro".
- **Usare la descrizione di un'apertura per capire che cos'è l'apparecchio** → la scrive qualunque
  apparecchio della rete: si mostra pulita, non decide nulla.
- **Chiedere l'indirizzo esterno a ogni servizio** → `GetExternalIPAddress` si chiede solo a un
  servizio con un'apertura accesa (`readReach`): sugli altri, dietro il NAT dell'operatore, potrebbe
  aprire una porta di prova (RFC 6970, 4.2). L'indirizzo non si conserva.

## Scheda tecnica e azioni

- **Aprire lo schermo VNC di un apparecchio non segnato «Lo conosco», o a un indirizzo ricordato**
  → VNC comanda il computer: fuori casa a quell'indirizzo c'è quello di un altro. `VncActivity`
  ricontrolla il censimento, la rete (`Link.isNear`) e il MAC prima di collegarsi; la password
  si usa una volta, non si salva e non si riprova. (`Services.of`, `VncActivity.reach`)
- **Seguire il rinvio di una pagina in «Analizza HTTP»** → porterebbe il telefono da un altro
  apparecchio, o su Internet. Si mostra dove porta e se esce dall'apparecchio, e ci si ferma.
  `HttpURLConnection` non va bene: può ripetere la richiesta da sé. (`HttpCheck`, con `Web`)
- **Mandare tocchi e tasti VNC dal thread grafico** → è rete: Android chiude l'app. Partono da un
  thread a parte, in fila. (`VncActivity.send`)

- **Rifare la pagina delle porte a ogni passo della barra** → la barra avanza decine di volte, e
  «Interrompi», rifatto ogni volta, sparisce da sotto il dito: il tocco si perde. La pagina si
  rifà solo quando arriva una riga nuova, altrimenti cambiano la barra e la sua riga
  (`TechPages.onProgress`). Il nome di una porta arriva ogni 64 (`Ports.connectAll`), perché
  l'elenco resti corto.
- **Fermare un apparecchio in un modo che non sia il suo router** → sospendere Internet e bloccare li
  fa solo il router, nella sua pagina e con la sua password, e li fa la persona: qui ci sono
  l'indirizzo e i passi. Qualunque altra strada sarebbe un disturbo o una modifica alle cose degli
  altri (regole 2 e 3). Davanti a una telecamera prima le prove: chi la guarda può accorgersi che si
  è staccata. (`BlockPages`, `RouterSteps`)
- **Promettere che sospeso o bloccato voglia dire fermo** → resta acceso, può registrare sulla sua
  scheda, e un MAC inventato può cambiare. Dopo una sospensione il telefono non vede nulla di
  diverso: si dice. (`BlockPages`)
- **Togliere dall'elenco chi è in rete** → al controllo dopo ricompare, e un sospetto ancora
  collegato sparirebbe per un tocco. Si toglie solo chi è uscito (`State.ONLINE` porta al router);
  il nome e le credenziali se ne vanno solo se non è in un'altra rete. (`Inspector.remove`,
  `Census.remove`)
- **Usare il comando `ping` per sapere se uno risponde** → è un altro processo e non eredita il
  legame con il Wi-Fi: con i dati mobili accesi cercherebbe lì un apparecchio di casa. `Echo` apre
  il socket nell'app e lo lega alla rete; il comando resta come riserva e per il percorso, che ne ha
  bisogno per il numero di salti. (`Echo`, `Trace`)
- **Leggere il silenzio del ping come "spento"** → molti apparecchi lo ignorano di proposito. Si dice
  «Non risponde», «Ha smesso» solo dopo tre silenzi e solo se prima rispondeva, e che la spina è
  quella solo *probabilmente*. (`Ping.meaning`, `Ping.explain`)
- **Scrivere qualcosa a una porta per riconoscerla** → una stampante stampa tutto ciò che arriva
  alla 9100, un database o un accesso remoto registra un tentativo. Su `NO_TALK` si ascolta e basta;
  altrove solo domande pubbliche, mai un accesso nemmeno vuoto. (`Ports`)
- **Provare tutte le porte da soli, o senza dirlo** → certi apparecchi economici si bloccano: parte
  solo da un tocco, con l'avviso accanto, e dura al massimo dieci minuti (`ALL_MS`). Se finisce il
  tempo o lo si ferma l'elenco è a metà e la pagina lo scrive (`examinedPartly`). (`Ports`,
  `TechPages`)
- **Azzerare un «ferma» quando il lavoro comincia** → chi esce dalla pagina prima che il thread abbia
  avuto il suo turno lo lascerebbe correre da solo. Ogni avvio e ogni arresto cambiano un numero
  (`examineRun`, `traceRun`, `pingRun`) e il lavoro va avanti solo se il numero è ancora il suo.
  (`Inspector`)
- **Accoppiare da soli, riprovare, o proporlo per un tracker** → un accoppiamento dà accesso a
  contatti e messaggi, e un secondo tentativo può sembrare un attacco. Lo chiede la persona, dopo un
  avviso; i codici li vede solo lei, nella finestra di Android. Se quella finestra copre la pagina la
  risposta si perde: al ritorno si guarda fra gli apparecchi già accoppiati. (`Pairing`)
- **Leggere da un apparecchio Bluetooth tutto ciò che offre** → fra i servizi aperti ci sono battito,
  peso, glicemia di qualcuno. Solo `BleReader.ALLOWED` (nome, aspetto, scheda del produttore,
  batteria); degli altri il nome del servizio. Niente scritture, niente risposte accese; se chiede un
  codice ci si ferma; l'ascolto si mette in pausa (`Signals.pause`), perché la radio è una.
- **Dire da che indirizzo viene un annuncio guardando i bit** → i due bit alti dicono statico,
  risolvibile o no solo se l'indirizzo è casuale, e prima di Android 15 (`getAddressType`) un'app non
  può saperlo: la scheda lo scrive invece di indovinare. (`BleFacts`)
- **Aggiungere lavoro a ogni annuncio sentito** → ne arrivano centinaia al secondo. Dell'annuncio si
  tengono i byte, e si leggono quando si apre la scheda; non più di 400 apparecchi (`MAX_SEEN`).
  (`BleSession`)
- **Mandare il Wake-on-LAN all'indirizzo dell'apparecchio** → da spento non ha più un indirizzo
  IP e il router non sa a chi consegnarlo: va a tutta la rete (`Link.everyone`, dal prefisso del
  telefono), con il MAC dentro il pacchetto. Un MAC inventato (bit «locale») non serve: da spenta
  la scheda ascolta quello vero (`Wake.usable`). Un pacchetto per tocco, solo a un apparecchio
  «Lo conosco» che `RemotePages.suits` accetta e con il telefono in quella rete; nessuna risposta
  arriva, perciò l'app non dice mai «acceso». (`DevicePages.addWake`)

## Telecomando

- **Mandare un codice che la persona non ha finito di scrivere** («7E 00 04 0» completato con uno
  zero) → arriva un comando che nessuno voleva, e un codice sbagliato può bloccare l'apparecchio.
  Ciò che non si capisce non parte, e si dice perché. (`RemoteButton.read`)
- **Rimandare un comando che non ha avuto risposta** → può essere arrivato: un cancello si
  richiuderebbe. Un tocco, un comando; se il collegamento cade mentre parte si dice che non si sa, e
  ciò che era in attesa si butta. Ci si ricollega da soli solo prima di essere stati pronti.
  (`RemoteLink.forget`, `BleLink.drop`)
- **Lasciare in fila i tocchi dietro a qualcosa di lungo** (una porta che non si apre, una TV che
  chiede il permesso per due minuti) → partirebbero tutti insieme quando la persona non se li aspetta
  più. Dopo 5 s di attesa un tocco non parte, e la pagina lo dice; finché si aspetta il permesso i
  pulsanti della persona sono spenti. (`RemoteLink.queue`, `BleLink.Send`, `NetLink.use`)
- **Dire «Non è partito» quando manca la risposta** → un relè da pochi euro esegue e chiude senza dire
  nulla: chi legge così tocca un'altra volta, e il cancello si richiude. Non è partito solo se il
  collegamento non si è aperto; dopo è «Inviato», o «non so» se è caduto mentre partiva.
  (`NetCommand.send`)
- **Mandare un comando a un indirizzo ricordato senza guardare la rete** → fuori casa, a
  quell'indirizzo c'è l'apparecchio di un altro. Prima si controlla che stia nella rete del telefono,
  poi che il MAC sia ancora il suo. (`NetLink.look`)
- **Offrire ogni funzione che si può scrivere** → fra quelle c'è l'aggiornamento del programma, e un
  comando lì può lasciare l'apparecchio spento per sempre; altre le tiene Android. I servizi
  riservati sono elencati uno per uno, con la fonte; apparecchi medici e tracker non si comandano
  affatto. Le funzioni non bastano a riconoscerli: un telefono o un misuratore di pressione con la
  sola porta seriale si scopre dal tipo che dichiara. (`BleRules.limit`, `BleRules.refusal`)
- **Leggere lo stato con la stessa domanda di «Leggi il valore di adesso»** → ciò che arriva
  sembrerebbe la risposta a un comando, e una notizia di batteria finirebbe nella riga dell'esito.
  Le funzioni lette per la pagina stanno in `watched`: il loro valore va nei `values`, mai in
  `heard`. (`BleLink.Look`, `BleLink.said`)
- **Andare avanti con una sequenza dopo un passo non arrivato** → «Apri il cancello, poi accendi la
  luce del vialetto» senza il primo lascia la luce accesa davanti a un cancello chiuso; un passo
  «non so» può essere arrivato. Il passo dopo parte solo dopo un «Ricevuto» o un «Inviato», e
  intanto ogni altro tocco aspetta. Una sequenza non ne fa partire altre. (`RemotePages.stepDone`,
  `RemoteButton.stepsOf`)
- **Fidarsi di un file di pulsanti** → arriva da fuori, e può essere grande, profondo o scritto
  apposta. Se ne leggono al più 64 KB, poi `RemoteButton.load` con i suoi limiti; i pulsanti si
  aggiungono in fondo senza cancellare, e una sequenza con un passo rimasto fuori non entra, perché
  partirebbe il pulsante che qui ha quel nome. Il file non porta gettoni né chiavi: aprirebbero
  l'apparecchio a chiunque lo riceva. (`RemotePages.read`, `RemoteButton.merge`,
  `RemoteButton.exported`)
- **Far partire un comando da un intent qualunque** → `MainActivity` è esportata e la apre
  qualunque app, con gli extra che vuole: un'app qualsiasi aprirebbe il cancello. Una scorciatoia
  della schermata Home porta il segreto dell'installazione (128 bit casuali nelle preferenze
  private), confrontato a tempo costante; senza, si apre al più il telecomando senza mandare nulla.
  Parte una volta, entro 20 s, e mai da una schermata ripresa dai recenti
  (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`), che riporterebbe lo stesso intent.
  (`RemotePages.fromShortcut`, `RemotePages.fireShot`)
- **Contare su `goAsync` per un orario** → dà 10 secondi, a volte 30, e un Bluetooth che si collega
  e chiede le funzioni ne vuole di più: a schermo spento il telefono si riaddormenta a metà. La
  sveglia avvia un servizio in primo piano (`PendingIntent.getForegroundService`, possibile dallo
  sfondo con targetSdk 29) che tiene sveglio il telefono al più 35 s. Con targetSdk 31 o più
  servirebbe `SCHEDULE_EXACT_ALARM` e questo avvio dallo sfondo cambierebbe. (`TimerService`)
- **Ripetere un orario che non è riuscito, o mandarlo tardi** → un cancello che si apre alle 9 invece
  che alle 7:30, o due volte, è peggio di un orario saltato. Un tentativo solo; dopo 15 minuti di
  ritardo (telefono spento o addormentato) non parte e l'avviso lo dice; una volta sola già passata
  si toglie al riavvio. Se la pagina del telecomando è aperta non parte, perché un collegamento
  nuovo chiuderebbe il suo. (`Schedule.LATE_MS`, `TimerService.Job`, `Timers.rearm`)
- **Calcolare il prossimo orario sommando 24 ore** → al cambio dell'ora legale partirebbe un'ora
  prima o dopo. Si somma un giorno al calendario e si rimette l'ora dell'orologio; un'ora che quel
  giorno non c'è diventa quella dopo. Le sveglie restano in ora assoluta: cambiando fuso, l'orario
  si corregge dalla volta dopo. (`Schedule.next`)
- **Mandare i tasti della musica all'apparecchio** → casse e cuffie suonano ciò che manda il
  telefono: brani e volume si cambiano al lettore del telefono (`dispatchMediaKeyEvent`) e al
  volume della musica, e compaiono solo se l'uscita audio è proprio quell'apparecchio. Il nome
  dell'uscita c'è da Android 9; prima basta che sia collegato lui. (`Linked.playsAudio`,
  `RemotePages.music`)
- **Promettere che «Quando lo lascio lontano» avvisa sempre** → l'apparecchio suona solo se un
  collegamento aperto cade, e da qui il collegamento vive solo con la pagina aperta. La pagina lo
  dice. (`RemotePages.addFar`)
- **Comandare un apparecchio solo accoppiato** → serve il segno «È mio»: l'accoppiamento prova solo
  che l'apparecchio ha accettato il telefono. Chi non si accoppia (certe strisce di luci) dal
  dicembre 2026 si comanda lo stesso, per scelta del proprietario, ma il pulsante compare solo
  dopo «È mio»: se no ogni cosa dei vicini ne avrebbe uno. Senza accoppiamento niente porta
  seriale. (`RemotePages.startLink`, `DevicePages.addLooseRemote`, `Bonds.reach`)
- **Cercare fra i segnali un apparecchio accoppiato** → da collegato di solito non si annuncia più, e
  uno classico mai: non avrebbe una scheda, e non si potrebbe né comandare né disaccoppiare.
  Si chiedono ad Android. (`Bonds`)
- **Contare su `removeBond`** → c'è in ogni versione ma non è pubblico, e un telefono può non
  lasciarlo usare: se risponde no, o se il telefono dopo 8 s lo ricorda ancora, si manda alle
  impostazioni. (`Bonds.remove`, `Pairing`)
- **Chiedere le funzioni appena collegati a un accoppiato** → Android può dare l'elenco che ricorda
  da prima. Si aspettano 1600 ms, come la libreria di Nordic. (`BleLink.SETTLE_MS`)
- **Chiudere l'attesa con la prima risposta che arriva** → la misura dei messaggi Android la dice
  anche da sé, e sembrerebbe la conferma di un comando. Ogni risposta vale solo per la richiesta del
  suo tipo. (`BleLink.Kind`)
- **Dare un'altezza sua a un posto vuoto in una riga di tasti** → la riga prende quella, e i tasti
  accanto si schiacciano a un pixel: le frecce su e giù non c'erano, e tutto compilava.
  (`RemotePages.addGroup`; lo prova `TelecomandoLab.tuttiITasti`)
- **Mandare un comando con `HttpURLConnection`** → se la connessione cade può ripetere la richiesta
  da sé, e un «accendi o spegni» arrivato due volte lascia tutto com'era. Si usa `Web`, che spedisce
  una volta sola e non segue rinvii: un apparecchio non deve poter mandare il telefono altrove.
- **Chiudere il collegamento appena scritto un tasto senza conferma** → se l'apparecchio intanto
  scrive, il telefono gli risponde con un rifiuto (RST), e lui può buttare il tasto prima di averlo
  letto. Si chiude solo il proprio lato e si aspetta poco, buttando ciò che risponde. Dalle regole
  di TCP, non provato con una TV vera. (`Line.say`, per `TclTv`)
- **Fidarsi del certificato di una TV** → se l'è fatto da sé, e nessuno lo garantisce: `Tls` accetta
  quello che c'è. Prima di mandare un gettone o una chiave si confronta l'impronta (`Tls.print`)
  con quella salvata insieme al gettone: se è cambiata si chiede di nuovo il permesso.
- **Far comparire qualcosa sullo schermo mentre si cerca** → `Dialect.find` fa solo domande di
  lettura; la richiesta di permesso nasce in `open`, dopo un tocco. Altrimenti aprire una scheda
  accenderebbe un avviso sulla TV di qualcuno.
- **Seguire l'indirizzo che un apparecchio scrive in una risposta** → può portare da un altro. Una TV LG
  dice dove sta il canale dei tasti, un lettore UPnP dove sta la sua descrizione: valgono solo se
  l'indirizzo è il suo, scritto uguale. (`LgTv.pad`, `Renderer.page`)
- **Mandare un gettone in chiaro, o a un certificato cambiato** → lo leggerebbe tutta la rete, o chi ha
  preso quell'indirizzo. Il gettone sta insieme all'impronta con cui è stato dato. (`Grant`)
- **Chiudere una connessione cifrata dal thread grafico** → chiudendola Android spedisce un saluto, e
  da quel thread lancia `NetworkOnMainThreadException`. Si chiude solo il socket che sta sotto. Letto
  nei sorgenti di Android, non provato. (`TvLine.close`)
- **Dare per caduta una TV che tace** → mentre la persona si alza, guarda lo schermo e scrive un codice
  la TV può tacere per minuti: lì la pazienza è più lunga. (`TvLine.patienceMs`)
- **Presentarsi a una TV con Android con il gestore di chiavi di serie** → guarda di chi si fida la TV,
  non trova chi ha firmato il nostro certificato e non manda nulla: la TV non ci riconosce mai.
  (`Identity.Own`)
- **Alzare il volume con un tasto tenuto giù** → su certe casse un tasto è due messaggi, giù e su: se il
  secondo si perde il volume sale e non si ferma. Si legge il volume di adesso e si manda il numero
  nuovo. (`WebRemote.turn`)
- **Fare due domande insieme alla stessa porta** → una presa o una scheda Wi-Fi da pochi euro serve una
  richiesta per volta, e a due insieme non risponde: non si riconosce. `Daikin` e `WebRemote` usano
  tutti e due la 80, e vanno in fila. (`Dialects.find`)
- **Insistere con chi chiede una password** → un 401 vuol dire no: quella porta si lascia stare, e
  l'apparecchio non si riconosce. (`WebRemote.Door`)
- **Mandare a un climatizzatore lo stato che si ricorda** → il telecomando vero può averlo cambiato, e
  un «più caldo» riaccenderebbe il modo di ieri. A ogni tocco si rilegge, e si cambia una cosa sola.
  (`Climate.press`)
- **Chiedere a una scheda Daikin `/common/basic_info`** → a certe schede scappano l'account e la password
  del proprietario. Si riconosce dallo stato, e quella pagina non si apre mai. (`Daikin.STATE`)
- **Prendere per climatizzatore tutto ciò che ha il modulo Gree** → lo montano anche forni, caldaie e
  serrature. Prima di ogni comando lo stato deve essere quello di un climatizzatore. La chiave di
  partenza è uguale per tutti e pubblica: non è una password, e l'apparecchio dà la sua a chiunque
  sia in casa. (`Gree.isClimate`)
- **Aspettare la risposta ECHONET alla porta da cui si è chiesto** → arriva sempre alla 3610.
  (`Echonet.ask`)
- **Passare dai server di un produttore** → nulla esce dalla rete di casa. Un apparecchio che si
  comanda solo da Internet non si comanda da qui, e la pagina lo dice.
- **Tenere acceso un ascolto dell'app per «mi allontano»** → consuma e Android lo ferma ad app
  chiusa. L'ascolto lo fa Android (`startScan` con `PendingIntent`, filtro sull'indirizzo, modo
  `LOW_POWER`). Il `PendingIntent` è mutabile (Android ci mette i risultati) e senza
  `FLAG_CANCEL_CURRENT`, se no `stopScan` non lo ferma. Un chip senza `MATCH_LOST` risponde
  con l'errore 4 dentro l'intent: si passa una volta per sempre alle letture a gruppi. Un riavvio
  o il Bluetooth spento fermano l'ascolto: lo riaccendono `BootReceiver` e l'allarme di
  `CHECK_MS`; a Bluetooth spento nessun avviso (`Tether.pause`). (`Tethers`, `Tether`)
- **Tenere «Trova il telefono» con un ascolto dell'app** → per sentire un tasto l'apparecchio
  deve essere collegato, e ad app chiusa Android chiude il collegamento e il nostro Immediate
  Alert. Lo tiene un servizio in primo piano, acceso solo se c'è un apparecchio scelto, con
  `connectGatt(autoConnect=true)`: da lontano lo aspetta il chip, e a ogni scollegamento si
  richiama `connect()` sullo stesso oggetto. Con `targetSdk 29` non servono un tipo di servizio
  né `BLUETOOTH_CONNECT`; se un giorno sale, servono tutti e due. (`FindPhone`)
- **Far suonare il telefono a chiunque scriva nel nostro Immediate Alert** → il servizio lo vede
  ogni apparecchio collegato al telefono: l'auto, l'orologio, un vicino. Conta solo l'indirizzo
  di un apparecchio scelto, una scrittura di un byte 1 o 2 non a pezzi, una sveglia ogni
  `GAP_MS`; 0 ferma. (`FindMe.Bell.written`)
- **Indovinare la funzione del tasto di un portachiavi** → 0xFFE1 è spesso il tasto, ma è del
  produttore e su altri è una porta seriale che parla di continuo: il telefono suonerebbe da
  solo. Si ascolta solo la funzione che la persona sceglie fra quelle viste al collegamento, e una
  notizia lunga più di `MAX_NOTICE` non conta. Il «su» dello stesso tocco non ferma il suono:
  prima di `GAP_MS` si ignora. (`FindMe.Bell.notified`)
- **Avvisare «resta indietro» a ogni scollegamento** → un collegamento cade un istante e torna,
  e chi spegne il Bluetooth del telefono scollega tutto. `LeftBehind` ignora lo scollegamento se
  la radio non è `STATE_ON`, e aspetta `WAIT_MS` (8 s, sotto i 10 s concessi a `goAsync`): se nel
  frattempo arriva `ACL_CONNECTED` non avvisa. Un apparecchio spento dalla persona fa comunque
  scattare l'avviso, e il testo lo dice. Non registrare il ricevitore nel codice: ad app chiusa
  non arriverebbe nulla; nel manifest va bene perché i due messaggi ACL sono fra le eccezioni.
- **Lasciare il telefono registrato come tastiera** → resterebbe una tastiera che qualcuno può
  usare, e intanto tastiere e mouse del telefono non funzionano (Android spegne il suo lato
  «host» finché un'app è registrata). Si registra solo con «Tastiera e mouse» in cima e la
  schermata visibile, e `stop` (anche da `onStop`) chiama `unregisterApp` e chiude il profilo.
  Android può rispondere dentro `getProfileProxy`: il profilo si segna prima di chiedere, e la
  pagina si ridisegna dopo, mai dentro il proprio disegno. Un telefono senza il profilo può dire
  sì e poi tacere: dopo 4 s la pagina dice che non si può. Il computer legge posizioni di tasti
  con la sua disposizione: si sceglie quella del computer, e ciò che non ha si salta e si conta,
  mai si indovina. (`HidPages`, `HidKeys`; provato solo su PC, con un profilo finto)
- **Collegare o scollegare l'audio di cuffie e casse** → fino ad Android 16 non c'è un modo
  pubblico (`BluetoothA2dp.connect` è nascosto, bloccato da Android 9 per chi punta oltre la 28);
  `BluetoothDevice.connect` arriva con l'API 37 e vuole un permesso di sistema. Non provarci
  con la riflessione.

## Tracker

- **Far partire la ricerca del Bluetooth classico da sola, o ripeterla** → per 12-15 secondi le
  altre ricerche rallentano, e Android ne concede poche. Parte solo da un tocco in Bluetooth
  (`ClassicSearch.start`), si ferma da sola dopo `MAX_MS` e quando la schermata se ne va. Una fine
  annunciata nei primi 2 secondi è quella della ricerca di prima (`EARLY_MS`). (`ClassicSearch`)
- **Dare «Localizza» a un Bluetooth classico** → non si annuncia, e l'ascolto comune non lo sentirà
  mai: la sua voce ha `signal` vuoto, e la scheda dice di rifare la ricerca in punti diversi.
  Lo stesso per lo storico: la ricerca classica usa `Timeline.noted`, che non chiude le visite di
  chi non ha cercato. (`Verdict.addClassic`, `Inspector.heardClassic`)
- **Credere alla classe dichiarata** → la scrive l'apparecchio: un microfono dichiarato è da
  verificare, uno che tace la classe non è innocuo. E un microfono non è una telecamera:
  `symbolOf` lo lascia Bluetooth. (`RadioRules.classReason`)

- **Aggiungere un comando "utile" a un tracker** → solo la funzione di suono aperta a chi non è il
  proprietario (DULT, Dov'è FD44, AirTag di prima generazione). Niente richiesta d'identità, niente
  Pebblebee FA25, e un comando del proprietario solo per un Tile della persona, con la chiave del suo
  account: lo dimostra la chiave, che nessun altro ha. Mai suonare da soli o più volte. (`Chime`,
  `TileTalk`)
- **Prendere la chiave di un Tile dai server di Tile, dall'app** → vorrebbe dire la password della
  persona in un'app che promette di non parlare con nessuno. La prende lei, sul suo computer, con
  `tools/ChiaveTile.java`, e la scrive qui. (`RingPanel.askTileKey`)
- **Segnare «È mio» un Tile appena la persona scrive una chiave** → se è quella di un altro suo Tile,
  sparisce dai sospetti proprio quello che qualcuno le ha messo addosso. Lo segna il primo suono
  confermato, perché obbedisce solo alla sua chiave. (`RingPanel.tell`)
- **Dire che un Tile ha ricevuto il comando perché il collegamento c'è** → il comando parte solo dopo i
  saluti; se tace prima, «Non risponde». A ogni nuovo collegamento il dialogo ricomincia da capo: con
  il canale di prima ogni risposta sembrerebbe di un altro. (`Ringer.expire`, `TileTalk.again`)
- **Aspettare che un Tile dica di aver finito** → non lo dice, e quanto suona non è scritto da
  nessuna parte: dopo 35 s gli si chiede di smettere. Il numero di quel comando è dedotto
  (`TileTalk.SONG_STOP`): la pagina dice «gli ho chiesto di smettere», mai «ha smesso».
- **Ripetere o saltare un messaggio firmato** → il Tile li conta, e chiude dicendo che la chiave è
  sbagliata anche se è giusta. Un messaggio che Android non spedisce resta in attesa, uguale, fino
  alla conferma di quello prima. (`Ringer.tell`)
- **Scegliere il protocollo dall'annuncio** → conta che cosa offre il tracker dopo il
  collegamento (`Chime.functions`): un AirTag di seconda generazione si annuncia come un
  accessorio qualunque.
- **Dire "sta suonando" quando la scrittura è confermata** → una scrittura accettata non è un
  suono: il tracker può poi rifiutare. `RINGING` solo dopo la risposta `0x0000` o `0x0001`;
  `0xFFFF` è il rifiuto (di solito il proprietario è vicino); gli altri codici vogliono dire "non ho
  capito" e si prova la funzione dopo (`MISUNDERSTOOD`). Una risposta corta o strana vale
  `UNCLEAR`, mai sì. Per un AirTag di prima generazione la chiusura dopo il comando è la fine
  normale. (`Chime.read`, `Ringer`)
- **Scrivere il comando subito dopo aver acceso le risposte** → il client è occupato e la scrittura
  viene rifiutata: si scrive in `onDescriptorWrite`. Ordine: ricerca fresca (l'oggetto
  `BluetoothDevice` del `ScanResult` porta il tipo di indirizzo), fine ricerca, `connectGatt(...,
  false, ..., TRANSPORT_LE)`, 300 ms (zero per gli AirTag, che chiudono in fretta),
  `discoverServices`, descrittore 0x2902, comando, risposta. (`Ringer`)
- **Chiudere con `close()` subito, o in più punti** → fino ad Android 12 un `close()` subito dopo
  la richiesta non ferma il collegamento. Tutto finisce in `end()`, che passa da `release()` una
  volta sola: `disconnect()`, poi `close()` dopo 500 ms. Si riprova solo se nessun comando è
  partito e l'errore è venuto presto.
- **Promettere il silenzio verso chi ha messo il tracker** → il suono lo sente chiunque sia vicino:
  la conferma lo dice ogni volta. E se non si sente nulla non prova niente.
- **Gestire i messaggi Bluetooth sul thread che li consegna** → arrivano su thread diversi, tardi o
  due volte. `Ringer` li rimette in fila sul suo `HandlerThread` e scarta chi arriva dopo la fine.
- **Ricordare un tentativo di collegarsi in un file** → il proprietario ha scelto: solo in
  memoria finché l'app è aperta (`Attempts`, al massimo `MAX_KEYS` apparecchi). Chi chiude la
  pagina a metà lascia «interrotto», ma un successo già avuto resta (`Attempts.stopped`).
  L'etichetta e il bordo verdi o rossi dicono com'è andato il collegamento, non quanto la cosa è
  pericolosa: il testo accanto lo dice sempre, mai il colore da solo. (`Rows.attempt`)
- **Mettere «Fallo suonare» in fondo alla scheda** → il proprietario lo vuole fra le prime cose,
  subito sotto «Localizza» (`DevicePages.renderDetail`).
- **Seguire un beacon per indirizzo, o metterlo nel registro dei tracker** → l'indirizzo può
  cambiare, l'identità del beacon (UUID con major e minor, o l'id di AltBeacon ed Eddystone) no:
  `TrackerLog.recordBeacon` usa `Beacon.key()`. Il registro è un altro (`beacon_log`), nello
  stesso formato: le versioni vecchie non lo leggono, e la sezione Tracker non mostra beacon.
  Un beacon fermo è «fermo, non è un tracker»; solo se si sente in posti diversi a distanza di
  tempo diventa da verificare (`Verdict.addTravellingBeacon`). Eddystone TLM ed EID non hanno
  un'identità fissa: si riconoscono ma non si seguono.
- **Leggere un'etichetta NFC fuori dalla sua pagina, o aprire ciò che chiede** → la modalità
  lettura (`enableReaderMode`) vale solo con l'attività in primo piano e va tolta all'uscita
  (`MainActivity.render` e `onStop` chiamano `NfcPages.stop`); è lei che impedisce ad Android di
  aprire da solo l'indirizzo di un'etichetta. Si usa `getCachedNdefMessage`, già letto da
  Android: nessun `connect`, nessuna scrittura. `onTagDiscovered` arriva su un filo di Android:
  la pagina si ridisegna con `runOnUiThread`. Il formato del contenuto di un AirTag Apple non lo
  pubblica: si mostra l'indirizzo con i parametri, senza dare un nome ai campi. (`NfcPages`,
  `NfcTag`)

## Localizza e radar

- **Mettere sul radar, a una distanza, ciò che il telefono non sente** → un apparecchio collegato
  al router il telefono non lo sente: Android sente solo il router. Una distanza stimata da IP,
  ping o tempi di risposta sarebbe inventata e manderebbe la persona nel punto sbagliato. Senza
  un segnale suo il punto sta sul bordo, vuoto, «distanza non misurabile» (`Radar.UNHEARD`,
  `RIM`); si avvicina solo se `SameDevice` trova il segnale proprio dello stesso apparecchio. Mai
  un punto decorativo: ogni punto è un segnale o una cosa vera. (`Radar`, `DevicePages.blips`,
  `Overview`)
- **Suggerire una direzione sul radar di una sezione** (bussola, scia che gira, spicchi, punti
  messi "a destra") → un telefono non sa da che parte arriva un segnale finché la persona non si
  gira su sé stessa: chi vede un punto a destra va a destra. Sul radar delle sezioni l'angolo serve
  solo a non sovrapporre i punti; l'impulso si allarga come un sonar; sotto c'è sempre «Quanto è
  vicino, non da che parte». Spicchio e freccia esistono solo in «Localizza», dopo il giro.
  (`Radar`, `RadarView`, `RadarPanel`, `FinderView`)
- **Usare un'altra scala per la distanza** → il radar e le parole devono dire lo stesso: le fasce
  sono quelle di `RadioRules.nearnessShort` (-55, -70, -85 dBm), mai metri. (`Radar.band`)
- **Allargare le regole di `SameDevice` "per trovarne di più"** → un abbinamento sbagliato manda
  una persona spaventata a staccare l'oggetto sbagliato, e a credere che quello giusto sia
  innocuo. Mai con un indirizzo casuale o un nome generico; stesso indirizzo salvo il bit locale e
  l'ultimo byte (al massimo 7 di scarto), o le ultime tre coppie del MAC nel nome: certi; le ultime
  due coppie come ultima parola del nome, o lo stesso nome lungo con una cifra portato da un solo
  segnale e da un solo apparecchio della rete: solo probabili, e «Localizza» lo dice (`guess`).
  Senza l'elenco degli altri apparecchi (`others`) il nome uguale non abbina. Ogni regola nuova
  vuole un caso in `test/LocateTest.java` che **non** deve abbinare. (`SameDevice`)
- **Dire «staccato» al primo silenzio, nella ricerca per esclusione** → i telefoni in risparmio e
  le reti affollate saltano risposte: la persona crederebbe di aver trovato l'apparecchio
  sbagliato. «Non risponde più» solo dopo due silenzi di fila (`GONE_TIMES`) e se prima rispondeva;
  «non so» non conta mai; una domanda per volta, mai durante un controllo, solo con il telefono
  nella rete dell'apparecchio; le risposte arrivate dopo l'uscita dalla pagina si buttano
  (`presenceGen`). (`LocatePages`)

- **Aspettare una lettura Wi-Fi nuova ogni secondo** → per una rete non collegata il valore nuovo
  arriva solo con una ricerca, e Android ne concede quattro ogni due minuti all'app in primo piano
  (`Finder.Scans`, `LiveSignals.WIFI_SCAN_MS` 30 s). La rete collegata si rilegge ogni 3 s circa
  (`RSSI_POLL_MS`). Il primo rapporto dal telefono vero era "il giro non fa nulla" proprio per
  questo.
- **Spendere le ricerche a tempo** → si spendono dove la persona si ferma: `Finder.Steps`
  dall'accelerometro (qualche passo, poi fermi da un secondo). Da Android 11
  `isScanThrottleEnabled()` dice se il limite è stato tolto nelle opzioni sviluppatore.
- **Annunciare "più forte" per 2-3 dB** → con una ricerca per punto, sotto 4 dB è rumore («Come
  prima»), fra 4 e 8 è solo «forse» (`SAME_DB`, `SURE_DB`).
- **Usare l'ultimo valore o una media semplice** → i riflessi e i tre canali Bluetooth fanno buchi
  di 10 dB. Livello = mediana degli ultimi 3 s (almeno 3 letture), andamento = pendenza mediana
  (Theil-Sen) su almeno 4. Parole, onda e beep usano lo stesso livello. (`Finder`)
- **Far suonare il beep su una lettura vecchia** → suggerirebbe una vicinanza falsa: silenzio se il
  segnale è perso o vecchio. Niente beep di vicinanza neanche per esclusione o mentre un tracker
  suona. (`LocatePages.beep`)
- **Ascoltare mentre un tracker suona** → la radio è una sola: la ricerca disturba il
  collegamento, e collegato il tracker smette di annunciarsi. In «Localizza» `RingPanel.onBusy`
  mette in pausa `Signals` (`pause`) e alla ripresa ricomincia il `Finder`: le letture di prima
  direbbero che è sparito. Uscendo dalla pagina il suono si ferma e la radio torna libera.
  (`LocatePages`)

## Video

- **Usare `MediaPlayer` o `VideoView`** → apre le connessioni in un processo di sistema, fuori dal
  Wi-Fi scelto (su una rete senza Internet le manda sui dati mobili), sbaglia le password con
  caratteri speciali, non legge G.711. C'è un client RTSP scritto qui (`Rtsp`, `Rtp`), che passa
  tutto in una connessione TCP; ad Android resta `MediaCodec`. (`CameraPlayer`)
- **Riprovare con le stesse credenziali dopo un rifiuto** → sarebbe un tentativo di password e può
  bloccare la telecamera. Si usano una volta; al rifiuto ci si ferma finché la persona non chiede.
  (`Rtsp`, `Onvif`, `Login`)
- **Mandare le credenziali dove punta l'indirizzo scritto** → solo a indirizzi della rete locale
  (`Rtsp.connect`: `isLocal` o `Link.isNear`). Se la telecamera cambia IP, le credenziali la seguono
  per MAC (`Streams.Config.movedTo`): al vecchio IP può esserci un apparecchio altrui.
- **Negare la funzione se il Keystore non va** → alcuni telefoni hanno un Keystore difettoso: lì la
  password si salva in chiaro nelle preferenze private (prefisso `p`), cifrata altrimenti (prefisso
  `c`). `Vault.open` restituisce null se non si legge più: si richiede alla persona. (`Vault`)
- **Scrivere nel log** in `Streams`, `Vault`, `Login`, `Rtsp`, `Onvif` → ci passano le password.

## Fotocamera e torcia

- **Scrivere un percorso diverso per i telefoni buoni** (esposizione manuale, raffiche di
  richieste) → sui telefoni LEGACY l'esposizione manuale spegne la torcia, e ogni percorso in più è
  un percorso mai provato. Le richieste sono le stesse per tutti: `CONTROL_AE_MODE_ON`, torcia
  `FLASH_MODE_TORCH`/`OFF`, compensazione -2 stop, stabilizzazione spenta. (`LensJob.dress`,
  `LensSearch.prepare`)
- **Lasciare libera l'esposizione durante il confronto** → la torcia cambierebbe l'esposizione e i
  puntini con lei. Mentre `Glints.checking()` è vero: `CONTROL_AE_LOCK` e `CONTROL_AWB_LOCK` se ci
  sono, fuoco fermato con un solo `AF_TRIGGER_START` (in una richiesta singola: ripetuto,
  ricomincerebbe a ogni immagine) e `CANCEL` alla fine. (`LensJob.update`, `holdFocus`)
- **Accendere la torcia appena lo chiede il motore** → due accensioni a meno di 400 ms vanno
  spaziate, qualunque cosa chieda `Glints` (che già tiene 505 ms): `LensJob.TORCH_GAP_MS`, misurato
  su `LensCamera.lastTorch`, comune a ricerca e sguardo da vicino. Per questo, cambiando pagina, la
  torcia può restare spenta per un attimo: è giusto.
- **Riusare un uso della fotocamera** → ogni avvio è un `LensJob` nuovo, usato una volta. Gli
  avvisi tardivi di Android restano legati al loro e dopo `stop()` non arrivano alla pagina
  (`Notice`, `dropped`). (`LensJob`, `LensCamera`)
- **Chiudere nell'ordine che viene** → prima di Android 9 `session.close()` e poi `device.close()`,
  altrimenti si blocca; le Surface e l'`ImageReader` sono libere solo dopo `onClosed`
  (`awaitRelease`, al massimo 2 s). Mai `abortCaptures()`: blocca vari telefoni. (`LensJob.close`)
- **Credere al primo `onCameraAvailable`** → appena registrato, l'`AvailabilityCallback` racconta
  lo stato di adesso, che può essere quello vecchio: conta solo un «libera» dopo un «occupata», e
  solo se dura un secondo (`FreeWatch`).
- **Ignorare un'immagine arrivata dopo la fine** → va presa e chiusa lo stesso, altrimenti la coda
  dell'`ImageReader` si blocca (`LensSearch.onImageAvailable`). Le righe dei grigi hanno uno
  `stride`: si copiano riga per riga (`copyRows`).
- **Fidarsi che la torcia sia accesa perché è stata chiesta** → si spegne da sola per calore o
  batteria. `watchTorch` crede a «spenta» solo se il telefono prima ha detto «accesa». E alcuni
  Xiaomi la spengono dopo una foto: `LensSpecs.dropsTorch`.
- **Scrivere la foto direttamente col nome finale** → un file a metà finirebbe nel controllo
  guidato. `LensCloseUp.save`: nome `foto-<millisecondi>.tmp`, poi rinomina in `.jpg`. Alcuni
  Samsung mettono byte prima del JPEG vero: si cerca il secondo `FFD8`.
- **Tenere le foto in un campo dell'Activity fino alla fine** → Android può chiudere sia
  `LensActivity` sia `MainActivity` mentre la fotocamera è aperta. `setResult` si aggiorna dopo ogni
  foto con tutti i nomi (`RESULT_PHOTOS`); `MainActivity` ricorda `PAGE_ROOM` in
  `onSaveInstanceState`.

## Motore dei riflessi

- **Pensare che il motore guardi immagini e basta** → è un anello chiuso: dopo ogni immagine
  (`add`) chi chiama accende o spegne la torcia come dice `torch()`. Il ritardo con cui la luce
  cambia davvero (1-15 immagini, diverso per telefono) si misura dalle immagini, mai supposto.
  Durante `checking()` l'esposizione va bloccata. (`Glints`)
- **Confrontare prima di togliere ciò che brilla da sé** → lampade, spie e sveglie accese
  sembravano più forti dell'obiettivo e lo nascondevano. Il buio di poco prima esclude ciò che
  brilla da solo prima di ogni confronto (commit bf2a2a8). (`Glints`, `GlintsSpots`)
- **Ordinare i segni per numero di viste** → viti e superfici bombate brillano da ogni posto e
  vincevano; un obiettivo entrato nel cono restava quinto e spariva. Oltre i quattro segni
  (`MAX_MARKS`) restano i più forti, e `hasMore()` dice che ce n'erano altri (798f952).
- **Credere ai numeri di un simulatore** → sul simulatore dell'autore l'84% degli obiettivi
  visibili (almeno 2,5 px) è segnato al primo confronto; sulle scene di un simulatore indipendente
  mai usate per regolare (`main` dal seme 1200) meno della metà: 28-31 obiettivi su 76. Campo più
  stretto, soglie più basse e prove sommate non hanno aiutato. Mai regolare su un simulatore solo,
  e tieni da parte scene che nessuno ha usato per regolare. Il passo dopo sono prove vere:
  `tools/ProvaRiflessi.java` (vedi `docs/ricette.md`). Lì guarda per primi i punti deboli noti, su
  quelle stesse scene: gli obiettivi grandi (oltre 8 px: 6 su 20), saturi accanto a bordi lucidi o
  allungati al bordo del cono, e quelli che spiccano poco sul fondo (0 su 16).
- **Cambiare il contratto pubblico di `Glints`** (metodi, `Hint`, `Mark`) → lo usano `LensSearch`,
  `LensRecorder`, `GlintView`, `LensActivity`, `Trial` e `tools/ProvaRiflessi.java`: si può
  aggiungere, non cambiare.
- **Chiamare "telecamera" un cerchio** → è "un riflesso da controllare": anche viti, vetri e spie
  riflettono, e nessun cerchio non vuol dire nessun obiettivo.

## Controllo guidato

- **Usare `PdfDocument` di Android** → salva le foto non compresse: decine di MB. `Pdf` mette ogni
  JPEG così com'è, una foto alla volta in memoria, Helvetica WinAnsi (i caratteri che non copre
  diventano "?": niente emoji né lettere non latine nei testi del resoconto). (`Pdf`, `Report`)
- **Servire un file "in più" da `ReportProvider`** → esistono solo tre forme:
  `resoconti/<inizio>/<nome>.pdf`, `foto/<inizio>/<file>.jpg/<nome>.jpg`, `prove/prova-<n>.zip`.
  Tutto il resto, `controllo.txt` compreso, si rifiuta; il percorso canonico deve essere proprio
  quello (niente `..` né collegamenti). Solo lettura, non esportato, permesso per un file solo.
- **Dare alle foto un nome qualunque** → `RoomCheck.isPhoto` accetta solo
  `[A-Za-z0-9][A-Za-z0-9._-]{0,79}` che finisce in `.jpg`: un altro nome non entra nel controllo
  né nel provider.
- **Salvare alla fine** → si salva a ogni cambiamento (`RoomStore.save`, scrittura atomica): mentre
  la fotocamera è aperta Android può chiudere `MainActivity` e crearne un'altra. Si riparte da ciò
  che è su file, non dai campi.
- **Creare un controllo quando la fotocamera chiede la cartella** → `photoFolder()` senza
  controllo in corso dà `stanze/sciolte`; il controllo nasce solo quando arriva una foto
  (`addPhotos`), nel punto «Al buio» segnato «C'è qualcosa», e lo si dice.
- **Ridisegnare la pagina dopo aver salvato una nota** → si perderebbero cursore e tastiera mentre
  la persona scrive. `render()` può arrivare in ogni momento: `RoomPages` rimette il cursore dove
  era; chi scrive salva senza ridisegnare.
- **Mettere nel resoconto tutti gli apparecchi della rete** → gli altri possono essere di altre
  persone: entrano solo i sospetti, degli altri solo il numero. (`RoomCheck`)
- **Salvare un'etichetta NFC nel controllo da `NfcPages`** → il controllo aperto sta in memoria
  in `RoomPages`, e il suo prossimo salvataggio cancellerebbe la lettura: passa da
  `RoomPages.addReading`. Nel file sono righe `N` (ora, identificativo) e `I` (tipo, valore,
  parametri) dopo le foto del punto: la 2.4.1 e le altre versioni senza NFC le saltano e leggono il
  resto uguale; il proprietario ha detto sì a questo cambiamento (dicembre 2026). Al massimo
  `MAX_READINGS` per punto. (`RoomCheck`, `RoomPages`, `NfcPages`)

## Guida

- **Scrivere una spiegazione in `strings.xml` per una pagina** → finisce di nuovo nella pagina
  (vedi Sezioni e guscio). I testi della guida stanno nel motore, `Guide`, nelle due lingue con
  `lang.pick`: si collaudano su PC (`GuideTest`) e restano in un posto solo.
- **Riscrivere nella guida che cosa fare con una cosa trovata** → due versioni dei passi di
  sicurezza prima o poi divergono. I passi stanno in `Advice` (`forDevice`, `forTracker`...);
  «Se trovi qualcosa» (FOUND) e `openSteps` li richiamano. L'ordine resta quello della regola 7:
  fotografa, copri, 112, avvisa; mai smontare.
- **Far chiamare il 112 all'app** → una chiamata partita per sbaglio spaventa e costa. «Componi il
  112» apre il telefono con il numero scritto (`ACTION_DIAL`, nessun permesso): chiama la persona.
  (`GuidePages.dial`, `GuidaLab`)
- **Un radar d'esempio che sembra vero** → il radar della guida è fatto di punti inventati
  (`Guide.example`): va segnato come esempio, altrimenti sembra un segnale che c'è.

## Suoni

- **Suonare quando un controllo finisce senza nulla** → il silenzio non deve sembrare "tutto a
  posto" e un suono di fine sì. Due note (`found()`) solo se `verdict.activeCount() > 0`, solo per
  un controllo avviato dalla persona e solo con l'app visibile; mai per i giri del controllo
  continuo, che ha le sue notifiche. (`MainActivity`) L'altra sola volta è in «Localizza» per
  esclusione, quando l'apparecchio smette di rispondere: lì la persona ha staccato qualcosa e
  guarda l'oggetto, non lo schermo. (`LocatePages`)
- **Usare i suoni di sistema o chiedere il focus audio** → il volume di sistema su molti telefoni è
  quasi muto, e il focus fermerebbe la musica o la chiamata. `Beeper` usa `USAGE_MEDIA` (volume
  della musica), nessun focus.
- **Suonare col telefono in silenzioso** → vince il telefono: niente suono se la suoneria non è
  normale o c'è una chiamata (`Beeper.mayPlay`). Un beep lo sente anche chi è vicino. La sola
  eccezione è «Trova il telefono», chiesto dalla persona per un suo apparecchio: flusso della
  sveglia (`USAGE_ALARM`), che la suoneria in silenzioso non spegne, volume della sveglia al
  massimo per il suono e poi rimesso, al più `FindMe.RING_MS`. Con «Non disturbare» a silenzio
  totale tace anche la sveglia. (`FindPhone.ring`)
- **Creare un `AudioTrack` per beep** → uno solo, statico, riscritto a ogni suono; se il telefono lo
  rifiuta l'app resta muta e va avanti. `release()` in `onDestroy`.

## Schermate

- **Credere che una pagina venga disegnata una volta** → `MainActivity.render()` ridisegna tutta la
  pagina corrente a ogni cambiamento: fine di un controllo, rotazione, lingua, un tocco su una
  scheda o sul pulsante della grafica tecnica. Non tenere stato nelle View: ciò che deve restare
  (scheda scelta, ordine delle righe, posto dei punti) sta nei campi della classe della sezione.
  «Localizza» (`PAGE_LOCATE`) e la pagina del nome (`PAGE_NAME`) non si ridisegnano a fine
  controllo; mentre arrivano i segnali nessuna pagina si ridisegna: si aggiornano radar, righe e
  testi.
- **Salvare una scelta senza mostrarla** → non tutte le pagine si ridisegnano dopo un tocco, e una
  scelta che non si vede sembra un guasto: fino alla 2.4 in «Registra una prova» la risposta toccata
  restava spenta. Ora la voce di `Ui.segments` si accende da sé (`lightUp`); un comando nuovo, fatto
  in altro modo, deve mostrare subito ciò che è stato scelto.
- **Provare solo su uno schermo largo** → deve restare usabile a 330 dp con caratteri a 1.3, e a
  411 dp con la barra laterale, che lascia alla pagina 330-350 dp. `Ui.isCramped()` (sotto 320 dp
  divisi per la scala dei caratteri) fa impilare i pezzi; `SideBar.hasRoom()` (sotto 360 dp)
  toglie la barra stretta e mette il menu nella barra in alto. Le pagine si giudicano a quella
  larghezza (`Navigazione`, `Sezioni` nel laboratorio).
- **Pulsanti piccoli o senza nome** → bersagli di almeno 48 dp; un pulsante solo icona ha una
  descrizione che dice che cosa fa (`Ui.iconButton`, `Ui.makeButton`). Un testo che cambia da solo
  sta in una live region (`setAccessibilityLiveRegion`).
- **Colori a caso** → due ambienti: "carta" (chiaro, `Ui.PAGE`, `CARD`, `TEXT`...) per leggere;
  "notte" (`Ui.night()`, `NIGHT_*`, `MINT`) per ciò che è dal vivo: barra laterale, pannello del
  radar, «Localizza», «Cerca un obiettivo». Rosso e ambra solo per ciò che va guardato, verde
  menta per ciò che è tuo o conosciuto, grigio per il resto.
- **Una Activity nuova senza la lingua scelta** → ogni Activity e il servizio chiamano
  `Locales.wrap` in `attachBaseContext`; i testi del motore usano `ui.lang` / `Locales.lang`.
- **Passare dati alla pagina web con campi statici** → `AdminActivity` gira nel processo
  `:pagina`: i campi statici di `Inspector` lì sono un'altra copia. Si passa tutto negli extra
  dell'Intent.
- **Aprire una pagina chiesta da un Intent esterno** → `MainActivity` è esportata (avvio): da un
  Intent apre solo la sezione Wi-Fi (`PAGE_WIFI`), che non fa nulla da sé (`addRequested`).

## Pubblicazione

- **Firmare un APK pubblico con `app/sentinella.keystore`** → la sua password è nel repository:
  chiunque firmerebbe un falso aggiornamento che si installa sopra l'app vera e ne eredita
  permessi e dati. `assembleRelease` senza le variabili `SENTINELLA_*` si ferma
  (`controllaChiave` in `app/build.gradle`), e `tools/firma.sh` rifiuta un APK firmato con quella
  chiave. Non aggiungere ripieghi «se manca la chiave privata usa quella di prova».
- **Togliere `checkReleaseBuilds = false`** → il lint che precede un APK di rilascio considera
  fatale `ExpiredTargetSdkVersion`, e `targetSdk 29` è voluto: la release si fermerebbe.
- **Accendere R8 (`minifyEnabled true`)** → l'APK pubblicato non sarebbe più il codice che si
  legge nel repository, e le classi chiamate per nome potrebbero sparire. Resta spento.
- **Tag diverso da `v` + `versionName`** → `release.yml` si ferma. Un `versionName` con il
  trattino (`3.0-prova`) esce come pre-release, che il collegamento «latest» di GitHub salta: nei
  documenti si rimanda sempre alla pagina delle Releases, non a un file.
- **Collegare un artefatto di Actions per chi installa** → chi non è entrato in GitHub riceve
  404. Agli altri si dà solo la pagina delle Releases.
- **Cambiare o rigenerare la chiave privata** → gli APK nuovi non aggiornano più quelli
  installati: chi ha l'app dovrebbe disinstallarla e perdere i dati. `tools/chiave.sh` non
  sovrascrive mai una chiave; la decisione è solo del proprietario.
- **Passare un APK di prova a un'altra persona** → è firmato con la chiave pubblica. Per passare
  da un APK di prova a quello pubblicato bisogna disinstallare (i dati si perdono): dirlo sempre.
- **Ridurre a pochi colori le immagini dei README** → il rosso dei sospetti diventava l'arancione
  di «da verificare»: un'informazione falsa. `docs/immagini/` si rifà dalle schermate del
  laboratorio (`z1`, `z2`, `z6`, `d4-direzione`; in inglese `ze1`, `ze2`, `ze6`,
  `de4-direzione`), larghe 380 pixel e a colori pieni, quando una di quelle pagine cambia.
- **Scrivere un segreto nel registro di Actions** → niente `set -x` nei passi con la chiave; le
  password passano a `keytool` con `-storepass:env`, mai sulla riga di comando.
