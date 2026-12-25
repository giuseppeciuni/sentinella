# Mappa del codice

Tutto il codice sta in `app/src/main/java/com/ciunix/sentinella/`, 162 classi in un solo pacchetto.
Le classi segnate **M** sono del motore: niente Android, si compilano con `javac` e si collaudano
con `test/*.java`. Le altre sono "colla" Android. Per ogni classe: che cosa fa, e chi la usa. Le
risorse: `res/values*/strings.xml` (testi), `res/drawable/` (80 icone vettoriali, `ic_*`),
`assets/vendors.txt` (produttori per prefisso MAC, generato da `tools/VendorList.java`).

## Classi per area

Guscio: barra laterale, pagine, conti
- `MainActivity`: l'unica schermata. Costruisce il guscio (barra laterale, barra in alto, pagina
  che scorre), tiene la pila delle pagine, il ciclo di vita, i permessi, l'avvio dei controlli e i
  pezzi comuni (`addFix`, `addHeading`, `addSteps`, `addProgress`...). Non disegna pagine: le
  chiede alla classe della sezione. Apre «Localizza» (`openLocate`), la scheda (`openDetail`), la
  guida (`openGuide`, `openSteps`), il resoconto (`openReport`), la fotocamera (`openLens`).
- `SideBar`: la barra stretta sempre visibile (sezioni, numeri, voce accesa) e quella larga che
  si apre sopra la pagina (rete, numeri, controllo continuo, Semplice/Tecnica, Impostazioni).
  Senza posto (`hasRoom`, 360 dp divisi per la scala dei caratteri) la barra stretta sparisce e
  `menuButton` va nella barra in alto. Da `MainActivity`.
- `Section` **M**: le sei sezioni; `Section.of` dice in quale sezione sta una cosa trovata o un
  Bluetooth sentito, una sola. Da quasi tutte le pagine, `Overview`, `Guide`.
- `Overview`: che cosa c'è da guardare in ogni sezione (dispositivi dal censimento, il resto
  dall'ultimo controllo) e i punti del radar del Controllo. Rifatta da `MainActivity.render` a
  ogni ridisegno, letta con `host.overview()` da `SideBar`, `HomePages`, `DevicePages`: numero
  e elenco devono venire dallo stesso posto (`docs/trappole.md`, Sezioni e guscio).
- `Rows`: le righe degli elenchi, uguali in ogni sezione (disegno, nome, stato, pulsante tondo
  «Localizza» da 48 dp), e la riga di un punto del radar (`of`). Con `host.rows()`.
- `Signals`: l'ascolto dal vivo comune a tutte le pagine, sopra `LiveSignals`; consegna i segnali
  solo alla pagina disegnata adesso (`Signals.Listener`). Con `host.signals()`. Ciò che sente va
  nello storico (`Inspector.heard`), qualunque sia la pagina.

Sezioni (una classe ciascuna, costruttore `(MainActivity host, Ui ui)`, metodo `render()`)
- `HomePages`: Controllo. Pannello scuro con l'esito del motore, parola per parola, e il radar
  piccolo di `Overview` (ciò che ha visto l'ultimo controllo, non dal vivo; pulsa mentre si
  controlla; un punto senza scheda porta alla sua sezione), una scheda per sezione con il numero
  e fino a tre nomi oppure il suo stato, ciò che non ho potuto controllare con i rimedi, la
  scheda «Storico», il controllo continuo con il suo interruttore.
- `WifiPages`: Wi-Fi, tre schede: «In rete» (radar dei dispositivi più l'elenco di
  `DevicePages`), «Reti vicine» (radar con le onde come seconda vista, elenco che tiene il posto),
  «Chi va e viene» (`DevicePages.renderMovements`).
- `DevicePages`: elenco dei dispositivi a gruppi («Da guardare» da `Overview`, «Adesso non ci
  sono» piegato, «Aperto verso Internet» che si apre sul posto), movimenti, la scheda di **ogni**
  cosa, trovata da un controllo o sentita dal vivo (`renderDetail`: chi è, «Localizza», «Non
  toccarla», «Che cosa fare», azioni, «Nella rete», «Dati tecnici»), la pagina del nome
  (`renderName`), i punti del radar dei dispositivi (`blips`). Da `WifiPages` e `MainActivity`.
- `StripView`: la barra di una giornata di un dispositivo. Da `DevicePages`.
- `BluetoothPages`: Bluetooth che non sono tracker; radar con le onde, «Da guardare» e gli altri
  dal più vicino, righe ferme (`Shelf`), una riga che porta ai tracker se se ne sentono; in fondo
  «Bluetooth classico», la ricerca a richiesta (`ClassicSearch`) e ciò che ha trovato.
- `ClassicSearch`: la ricerca attiva del Bluetooth classico (`startDiscovery`), solo da un tocco,
  al massimo 15 secondi e 200 apparecchi; tiene solo i classici. Da `BluetoothPages`; i risultati
  li riceve `Inspector.heardClassic`.
- `NfcPages`: «Leggi con l'NFC», dalla sezione Tracker e dal Controllo. Stato dell'NFC con le sue
  impostazioni; con la pagina aperta e in primo piano, modalità lettura (`enableReaderMode`): Android
  non apre da solo ciò che l'etichetta chiede. Usa il messaggio già letto da Android
  (`getCachedNdefMessage`), mai scrive.
- `HidPages`: «Tastiera e mouse», dalla sezione Bluetooth e dalla scheda di un accoppiato «È mio»
  che è un computer o una TV. Da Android 9 (`BluetoothHidDevice`): si registra con la pagina in
  primo piano e si cancella appena la si lascia; scelta fra gli accoppiati, riquadro del mouse
  (`Pad`), testo scritto su un thread a parte, tasti speciali. Da `MainActivity.openHid`.
- `HidKeys` **M**: descrittore HID (tastiera report 1, mouse report 2), tasti di un testo nella
  disposizione Italiana o Statunitense del computer, limiti (500 caratteri, ±127), quali
  accoppiati possono ricevere una tastiera. Da `HidPages`, `DevicePages`.
- `TrackerPages`: tracker; radar, «Cerca tracker adesso» (`MODE_TRACKERS`), un elenco che unisce
  l'ultima ricerca e l'ascolto, chi segue in cima, «Sono in un altro posto».
- `LookPages`: Stanza. «Cerca un obiettivo», «Controllo guidato» con il suo stato, «Guarda da
  vicino», il radar di ciò che è forte abbastanza da essere qui (da -70 dBm), i microfoni
  Bluetooth dichiarati (`RadioRules.hasMicrophone`, dal vivo e dalla ricerca classica), i resoconti.
- `GuidePages`: Guida. Indice con «Se trovi qualcosa» in evidenza, capitoli (`renderChapter`), i
  passi per una cosa trovata (`setFound`), «Componi il 112» (apre il telefono con il numero
  scritto, non chiama).
- `SettingsPages`: le pagine «Impostazioni» (aspetto, lingua, suoni, notifiche, versione letta dal
  pacchetto) e «Controllo continuo», aperte dalla barra laterale e dalla scheda del Controllo.
- `HistoryPages`: lo «Storico», aperto dalla sua scheda nel Controllo, diviso per rete. In
  `PAGE_HISTORY` i tracker sentiti in due reti (`Timeline.followers`), poi una scheda per rete
  (gruppi di `Timeline.byPlace` uniti alle reti di `Census.nets`), «Senza Wi-Fi» in fondo,
  «Cancella lo storico». In `PAGE_HISTORY_NET` una rete, giorno per giorno: i Bluetooth sentiti
  lì e chi è entrato e uscito (`Census.events`, righe di `DevicePages.addMovement`); «Tutto»,
  «Solo tracker», «Solo rete», «Cancella lo storico di questa rete» (`Inspector.clearPlace`).
  Da `MainActivity`.

Radar e «Localizza»
- `Radar` **M**: dove va ogni punto. Distanza dal centro = forza del segnale sulle quattro fasce
  di `RadioRules.nearnessShort`; chi non si sente (`UNHEARD`) sta sul bordo (`RIM`); l'angolo non
  vuol dire nulla, serve solo a non sovrapporre e a lasciare ogni punto al suo posto. `Blip` è un
  punto; `Radar.of` lo fa da un `Waves.Wave` o da un `Verdict.Finding`.
- `RadarView`: disegna il radar (cerchi con il nome della fascia, chi tiene il telefono al
  centro, punti con il loro segno, il bordo a trattini per chi non si sente, un impulso lento che
  parte dal centro, fermo se le animazioni sono spente) e sceglie il punto più vicino al tocco
  (entro 28 dp). Il `Radar` che ricorda i posti gli si ripassa a ogni ridisegno (`setRadar`). Da
  `RadarPanel`, `HomePages` (piccolo, `setCompact`), `GuidePages` (radar d'esempio).
- `RadarPanel`: il pannello scuro in cima alle sezioni: radar o onde, la didascalia «Quanto è
  vicino, non da che parte», sotto la cosa scelta con «Localizza» (o «Ascolto…», o il vuoto), i
  due tasti radar/onde in alto a destra; la scelta radar/onde vale per tutte le sezioni finché
  l'app resta aperta (campo statico). Da `WifiPages`, `BluetoothPages`, `TrackerPages`,
  `LookPages`; i punti li dà la sezione (`RadarPanel.Source`), chiesti di nuovo a ogni `refresh()`.
- `WavePanel`: le onde, seconda vista degli stessi segnali; la creano `WifiPages` (reti vicine) e
  `BluetoothPages` e la danno al pannello con `RadarPanel.setWaves`.
- `Waves` **M**: conti delle onde e colore di un segnale (`Tone`). `WaveView`: le disegna, da
  `WavePanel`.
- `SameDevice` **M**: il segnale proprio (Bluetooth o Wi-Fi) di un apparecchio di rete, con regole
  strette; `Match.sure` falso se è solo probabile. Da `DevicePages`, `Overview`, `LocatePages`.
- `LocatePages`: la pagina «Localizza» di una cosa sola (`Target`): con un segnale, «Avvicinati»
  e «Da che parte?» sullo stesso radar; senza, per esclusione con `Inspector.checkPresence`. Il
  riquadro `RingPanel` per i tracker. Da `MainActivity.openLocate`.
- `Finder` **M**: livello, andamento, tappe del giro, conto delle ricerche Wi-Fi (`Scans`), passi
  (`Steps`). `FinderView`: il radar grande di «Localizza» (anello, spicchi, freccia, risposte per
  esclusione). `Motion`: cammina o è fermo (accelerometro). `Compass`: dove guarda il telefono.
- `LiveSignals`: ascolto di Wi-Fi e Bluetooth (thread `sentinella-live` più `BleSession.startLive`).
  Da `Signals`; `LocatePages` ne usa `follow`, `scanNow`, `setPeriodic`.

Rete ed esito
- `NetworkScanner` **M**: scandisce la rete locale (ARP e `ip neigh`, ping, porte TCP, mDNS, SSDP,
  NetBIOS, WS-Discovery...) e classifica ogni `Device`. Lo usa `Inspector`; i suoi tipi sono usati
  quasi ovunque.
- `Names` **M**: tipo di apparecchio dal nome dichiarato. Da `NetworkScanner`, `RadioRules`.
- `Vendors` **M**: produttore dal MAC, legge `vendors.txt`. Da `Inspector`, `NetworkScanner`.
- `Symbol` **M**: il simbolo di ogni cosa trovata e il suo significato; il disegno lo fa `Ui`.
- `Verdict` **M**: unisce rete, router, Wi-Fi e Bluetooth in un esito (`Level`: ALERT, WARN,
  INCOMPLETE, CLEAR) fatto di `Finding`; fra i rischi di rete «La rete è cambiata»
  (`addChangedNetwork`: router o DNS diversi dalle altre volte), fra i Bluetooth i classici che si
  dichiarano microfono o videocamera (`addClassic`). Da `Inspector`; letto da `Overview`,
  `HomePages`, `DevicePages`, `GuardService`, `RoomCheck`.
- `Times` **M**: date e durate "come le direbbe una persona".
- `Lang` **M**: enum `IT`/`EN` con `pick(it, en)`, per i testi del motore.
- `Inspector`: colla fra motore e Android. Avvia i controlli (`startCheck` dalla schermata, `check`
  dal servizio), trova il Wi-Fi, legge le reti vicine, conserva censimento, apparecchi conosciuti,
  registro dei tracker, ultimo esito; «risponde ancora?» (`checkPresence`). Fornisce `wifiLink()`
  (un `Link` legato al Wi-Fi) e `preferences()`. Da quasi tutte le classi Android.

Censimento
- `Census` **M**: per ogni rete chi c'era, quando è entrato e uscito, chi è conosciuto, i DNS
  della prima volta (`noteDns`) e gli altri router con lo stesso nome (`otherRouters`);
  `Census.remove` toglie un dispositivo («Togli dall'elenco»). Da `Inspector` (scrive),
  `DevicePages`, `Overview`, `GuardService`, `CameraActivity`, `RoomCheck`.
- `Comeback` **M**: «Avvisami se ricompare»: le cose scelte e quando le ho sentite l'ultima
  volta; ricompare chi torna dopo `AWAY_MS` (30 minuti) o non c'era quando è stato scelto. Da
  `Inspector` (ascolto dal vivo e controlli, avviso con `GuardService.tellComeback`) e
  `DevicePages` (la scelta).
- `Timeline` **M**: lo storico dei Bluetooth sentiti, tracker compresi: una visita per indirizzo
  e per rete del telefono (`Place`, riconosciuta come in `Census.find`), chiusa quando ascolto e
  per 3 minuti non lo sento, dopo mezz'ora senza notizie (così il controllo continuo, 10 secondi
  ogni 5-15 minuti, fa una riga sola) o quando il telefono cambia rete; sette giorni, al massimo
  3000 visite. `byPlace` divide per rete, `followers` trova i tracker sentiti in due reti Wi-Fi.
  Scrive `Inspector` (dal vivo per `Signals`, e a ogni controllo, con la rete di
  `Inspector.currentPlace`); leggono `HistoryPages` e `HomePages`.

Posizione del telefono
- `Fix` **M**: una posizione con precisione, ora e fonte (GPS, rete, fusione); `of` scarta le
  letture che non reggono, `better` sceglie fra due, `distance` in metri, `zone` la zona di circa
  un chilometro e `zoneMeters` la distanza fra i centri di due zone. Da `Positions`, `HomePages`.
- `Positions`: chiede ad Android una lettura sola (`refresh`, all'inizio di ogni controllo) e
  tiene l'ultima buona (`current`, non più vecchia di cinque minuti). Da `Inspector`, che la
  mette in `Outcome.fix` e la dà a `TrailDb`.
- `Trail` **M**: le regole delle posizioni salvate: che cosa si segna da un controllo
  (`fromCheck`: la rete, le voci dell'esito, gli apparecchi di rete, i Bluetooth, le reti vicine)
  e dall'ascolto (`fromLive`), con il peso (`DEVICE` < `NETWORK` < `FINDING` < `TRACKER`, e
  `FOLLOWING` per il tracker a più di 1,5 km dal primo posto); quando una lettura si unisce a una
  riga (`joins`), le scadenze (`keep`, mai oltre un anno); `follows` dice se un tracker si è
  spostato con la persona (`Travel`: almeno 1,5 km dal primo posto in almeno dieci minuti, solo
  da letture entro 300 m) e `travelText` lo scrive. Da `Inspector`, `TrailDb`, `Verdict`,
  `TrackerPages`.
- `TrailDb`: il database SQLite delle posizioni, `points` (una riga per cosa, zona e giorno) e
  `things` (un riassunto per cosa, già ordinabile); `record`, `purge` (scadenze e tetto),
  `top` (una pagina di 50), `points`, `travels` (quanto si sono spostate le cose chieste),
  `clear`. Scrive `Inspector.recordTrail` a ogni controllo e al massimo una volta al minuto
  dall'ascolto; a ogni controllo `Inspector` legge i `travels` dei tracker sentiti e li passa
  all'esito (`Verdict.Input.travels`), che rifà se uno segue.
- `PositionPages`: le pagine delle posizioni, aperte dalla scheda «Posizioni» del Controllo
  (`HomePages.addPositions`, `MainActivity.openPositions`): `render` l'elenco, 50 cose per volta
  da `TrailDb.top`; `renderThing` le posizioni di una cosa (`PAGE_POSITION`), 50 per volta, con
  «Copia le coordinate». Nessuna mappa: il proprietario le ha rimandate.

Scheda tecnica e azioni su una cosa trovata
- `Facts` **M**: una scheda tecnica, a gruppi di nome e valore; `text()` per «Copia tutto». La
  riempiono le quattro classi qui sotto e `BleReader`; la mostra `TechPages`.
- `BleFacts` **M**: l'annuncio Bluetooth letto byte per byte. `WifiFacts` **M**: ciò che dichiara
  una rete vicina. `LanFacts` **M**: ciò che un dispositivo della rete ha risposto, con la domanda
  da cui viene. Da `TechPages`; i dati della rete in uso li dà `Inspector.connectionFacts`.
- `TechPages`: la pagina `PAGE_TECH`, quattro forme (`Mode`: FACTS, PING, PORTS, PATH). Ogni
  domanda parte da un tocco e si ferma uscendo (`leave`). Da `DevicePages`, `BlockPages`.
- `Ports` **M**: le porte di un solo apparecchio e che cosa ci parla, con domande innocue. Da
  `Inspector.examine`.
- `Wake` **M**: il «pacchetto magico» del Wake-on-LAN, quali MAC lo possono ricevere, l'indirizzo
  di tutta la rete dal prefisso. Da `DevicePages` («Accendi»), con `Inspector.wifiLink`.
- `Services` **M**: quali pulsanti sotto ogni porta trovata (pagina, analisi HTTP, schermo VNC,
  desktop remoto, copia l'indirizzo); VNC spento se l'apparecchio non è della persona. Da
  `TechPages.addServices`.
- `HttpCheck` **M**: «Analizza HTTP», una GET sola con `Web`: stato, tempi, intestazioni,
  titolo, TLS e certificato; i rinvii si dicono, non si seguono. Da `TechPages.startHttp`.
- `Vnc` **M**: il client RFB (VNC) su un collegamento già aperto e controllato; schermo in un
  `int[]`, limiti su misura e rettangoli. `VncActivity`: la pagina, solo per un apparecchio
  «Lo conosco», nella rete del telefono e con lo stesso MAC; la password non si salva, uscendo
  ci si scollega. Da `TechPages`.
- `Trace` **M**: il percorso a salti con il comando `ping`, solo nella rete locale. Da
  `Inspector.trace`; la sua riserva di ping serve anche a `Echo`.
- `Ping` **M**: i conti di una serie di ping e che cosa vuol dire. `Echo`: una domanda, con un socket
  legato al Wi-Fi. Da `Inspector.ping`. `PingPanel`: la pagina, con il beep; `PingView`: l'ultimo
  minuto disegnato. Da `TechPages`.
- `BleReader`: «Chiedi all'apparecchio», legge le poche cose aperte a tutti e si scollega. Da
  `TechPages`.
- `Pairing`: il riquadro «Accoppia»; fa tutto Android, nella sua finestra. A chi è già accoppiato
  offre «Telecomando» e «Disaccoppia». Da `DevicePages`, mai per un tracker.
- `Bonds`: gli apparecchi accoppiati con il telefono, anche quando tacciono, e il modo di farli
  dimenticare. Da `DevicePages`, `BluetoothPages`, `Pairing`, `RemotePages`.
- `BlockPages`: `PAGE_BLOCK`, «Sospendi Internet» e «Blocca dal router»: l'indirizzo da copiare, i
  passi, la pagina del router. `RouterSteps` **M**: dove si tocca, per marca. Lo fa la persona con la
  password del router; l'app non cambia nulla.

Telecomandi
- `RemotePages`: la pagina `PAGE_REMOTE`, «Telecomando»: a che punto è il collegamento, i tasti a
  gruppi, i pulsanti della persona. `suits` dice per quali cose ha senso; `ask` chiede se
  l'apparecchio è suo prima del primo collegamento. Tiene il `RemoteLink` in corso:
  `MainActivity.render` lo apre quando la pagina si vede e lo chiude appena la si lascia.
- `ButtonPage`: la pagina `PAGE_BUTTON`, dove la persona fa o cambia un pulsante: nome, funzione,
  codice. Usa il collegamento di `RemotePages`.
- `RemoteLink`: un collegamento come lo vede la pagina (`State`, `Result`, `Watcher`), con il suo
  thread e la fila dei tocchi (`queue`, `forget`). Tre modi: `BleLink`, Bluetooth a basso consumo, una richiesta per volta; `SerialLink`, la
  porta seriale del Bluetooth classico; `NetLink`, un apparecchio della rete.
- `BleRules` **M**: quali funzioni Bluetooth accettano un comando e quali mai, come si chiamano, i
  comandi standard già pronti. Da `BleLink`, `SerialLink`, `ButtonPage`, `BleReader`.
- `RemoteButton` **M**: un pulsante della persona: legge il codice come lo scrivono i manuali, salva
  e rilegge. `NetCommand` **M**: un pulsante per la rete (web, TCP o UDP), sempre e solo verso lo
  stesso apparecchio, e il segnale che lo accende.
- `RemoteStore`: pulsanti, permessi dati dalle TV e chiave del Tile, sotto la chiave
  dell'apparecchio. Da `RemotePages`; `Inspector` li rinomina e li toglie con il dispositivo.
- `Schedule` **M**: un orario di un pulsante o di una sequenza («ogni giorno alle 7:30», «una
  volta»): la prossima volta nel fuso del telefono, salvataggio a righe con versione. Da `Timers`.
- `Timers`: gli orari salvati e le sveglie esatte di Android (`setExactAndAllowWhileIdle`) che li
  fanno partire; li riarma anche `GuardService.BootReceiver`. Da `RemotePages`, `ButtonPage`,
  `RemoteStore` (rinomina e toglie con l'apparecchio).
- `TimerService`: servizio in primo piano avviato dalla sveglia: un collegamento senza pagina, un
  solo tentativo, al più `DEADLINE_MS`, poi un avviso con com'è andata.
- `Dialects` **M**: prova tutti i modi di comandare un apparecchio della rete e dice quali parla. Da
  `NetLink`. Un modo nuovo è una sottoclasse di `Dialect` e una riga qui.
- `RemoteKey` **M**: i tasti, gli stessi per ogni marca, a gruppi e con il nome nelle due lingue.
- `Dialect` **M**: un modo di comandare un apparecchio della rete, uno standard o la lingua di una
  marca. Ogni sottoclasse ne parla uno: `find` dice se l'apparecchio lo parla, `open` si collega,
  `press` manda un tasto.
- Le TV, sopra `TvDialect` **M** (le linee aperte, da chiudere insieme, e il volume a parole) e
  `TvLine` **M** (una connessione che resta aperta, con un thread suo che ascolta): `SamsungTv` **M** e
  `LgTv` **M**, con i WebSocket di `Ws` **M** e il gettone di `Grant` **M**; `AndroidTv` **M**, con il
  certificato di `Identity` **M**; `Cast` **M** (Google Cast). Le ultime due parlano in `Proto` **M**.
- La casa, sopra `Line` **M** (un `Link` con una scadenza, che un altro thread può tagliare):
  `TclTv` **M** (le TV TCL senza Android: un messaggio per tasto sulla porta 4123, con `Line.say`),
  `Renderer` **M** (stereo e TV, UPnP AV), `WebRemote` **M** (una richiesta web per
  tasto: Roku, Philips, Yamaha, Bose, Denon e Marantz, Shelly, Tasmota, WLED). Sopra `Climate`
  **M**, cioè i tasti e lo stato di un climatizzatore: `Daikin` **M** e `DaikinJson` **M** (firmware
  vecchio e nuovo), `Gree` **M**, `Echonet` **M** (anche le luci).
- `Web` **M**: una richiesta HTTP spedita una volta sola. `Tls` **M**: la cifratura con chi ha un
  certificato fatto in casa. `Json` **M**: legge le risposte. Da chi estende `Dialect`.

Guida
- `Guide` **M**: tutte le spiegazioni e i tutorial, undici capitoli (`Topic`: START, RADAR,
  WIFI, BLUETOOTH, TRACKERS, LOOK, FOUND, LIMITS, WATCH, HISTORY, DATA) fatti di parti (`Part`:
  passi da fare o
  cose da sapere) di `Advice.Step`; `Guide.of(section)` dà il capitolo del «?» di una sezione.
  Da `GuidePages`, `MainActivity`.
- `Advice` **M**: i passi «Che cosa fare» per ogni tipo di cosa trovata, e i segni (`Sign`) dei
  passi. Da `Verdict`, `Guide`, `GuidePages`, `LensActivity`, `RoomCheck`.

Controllo continuo
- `GuardService`: servizio in primo piano con notifica fissa; giri ogni 5 minuti, controllo a ogni
  nuova rete, notifiche di sospetto e di dispositivi nuovi. Contiene `TickReceiver` (la sveglia) e
  `BootReceiver` (riavvio, aggiornamento). Acceso da `MainActivity.setGuard` (scheda del
  Controllo, barra larga, pagina «Controllo continuo»).

Router
- `Gateway` **M**: SSDP e UPnP IGD in sola lettura; dà un `Report` con esito, aperture,
  raggiungibilità e firewall IPv6. Da `Inspector.askRouter`; mostrato da `DevicePages`.
- `Xml` **M**: lettore XML minimo e tollerante, senza DTD né entità. Da `Gateway`, `Onvif`.

Radio e tracker
- `RadioRules` **M**: regole per reti Wi-Fi sospette, tracker e apparecchi Bluetooth, anche
  classici (`classifyClassic`, la classe dichiarata);
  `nearnessShort` (le quattro distanze a parole); `TrackerLog` (avvistamenti per capire se un
  tracker segue la persona; lo stesso formato, in una voce sua, per i beacon con
  `recordBeacon`); `beaconOf` (iBeacon, AltBeacon, Eddystone dai byte dell'annuncio).
- `BleSession`: una ricerca Bluetooth LE, per un controllo (`start`) o dal vivo (`startLive`). Da
  `Inspector`, `LiveSignals`.
- `NfcTag` **M**: legge un messaggio NDEF (indirizzi con i prefissi abbreviati, testi, poster,
  reti Wi-Fi di cui dà solo il nome, app da aprire, contatti) con limiti di misura, numero e
  profondità; riconosce un indirizzo di Apple (forse un AirTag). Da `NfcPages`.
- `Chime` **M**: le regole per far suonare un tracker (funzioni, comandi, lettura della risposta).
- `TileTalk` **M**: il dialogo con un Tile della persona, ogni comando firmato con la sua chiave. Da
  `Ringer`, quando ha una chiave; `RingPanel` la chiede, `RemoteStore` la tiene cifrata.
- `Ringer`: il collegamento GATT che esegue `Chime` o `TileTalk`, su un suo thread. Da `RingPanel`;
  `GuardService` ne guarda `isBusy()`.
- `Attempts` **M**: l'ultimo tentativo di collegarsi a ogni apparecchio («Accoppia», «Chiedi
  all'apparecchio», «Fallo suonare», «Telecomando») e com'è andato, in memoria finché l'app è
  aperta. Lo scrivono `Pairing`, `TechPages`, `RingPanel`, `RemotePages`; lo mostra `Rows`.
- `Linked`: quali accoppiati sono collegati al telefono adesso (profili A2DP e Headset, GATT),
  in sola lettura. Da `DevicePages` (riga «Collegato al telefono adesso») e `BluetoothPages`;
  `LeftBehind` lo aggiorna a ogni collegamento o scollegamento.
- `LeftBehind`: «Avvisami se resta indietro». Ricevitore del manifest per `ACL_DISCONNECTED`
  e `ACL_CONNECTED`: se un accoppiato «È mio» scelto dalla persona si scollega e non torna in
  `WAIT_MS`, una notifica sul suo canale. La scelta la mette `DevicePages`.
- `Tethers`: «Avvisami se mi allontano», per un Bluetooth «È mio» non accoppiato. Ricevitore non
  esportato: l'ascolto con filtro sull'indirizzo affidato ad Android (`startScan` con
  `PendingIntent`, prima `FIRST_MATCH`|`MATCH_LOST`, poi letture a gruppi se il chip risponde
  `SCAN_FAILED_FEATURE_UNSUPPORTED`) e un allarme ogni `CHECK_MS` che controlla e riaccende. Lo
  riaccende anche `GuardService.BootReceiver`. La scelta la mette `DevicePages`.
- `FindPhone`: «Trova il telefono». Servizio in primo piano non esportato, acceso da `apply`
  solo se c'è un apparecchio scelto: offre il servizio Immediate Alert (`openGattServer`), tiene
  `connectGatt(autoConnect=true)` verso ogni scelto, ascolta la funzione del tasto scelta e fa
  suonare il telefono sul flusso della sveglia, con la notifica «Ferma». `MainActivity.onStart`
  lo zittisce (`hush`) e lo riaccende (`apply`). La scelta la mette `DevicePages.addFindMe`.
- `FindMe` **M**: chi è scelto, la funzione del tasto fra quelle viste, e il campanello (`Bell`):
  quale scrittura o notizia suona, ferma o non conta (misura, valore, `GAP_MS`, `RING_MS`). Da
  `FindPhone` e `DevicePages`.
- `Tether` **M**: chi va detto lontano, con la conferma (`CONFIRM_MS`) dopo la notizia del chip o
  dopo `AWAY_MS` di silenzio; un avviso per allontanamento; i risvegli del giorno. Da `Tethers`.
- `RingPanel`: il riquadro «Fallo suonare», e per un Tile «È mio: ho la sua chiave». Da `DevicePages`
  (scheda tracker) e `LocatePages`, che mentre suona mette in pausa l'ascolto (`onBusy` →
  `Signals.pause`).

Video di una telecamera propria
- `CameraActivity`: la pagina del video, con indirizzo e credenziali scritte dalla persona. Da
  `DevicePages`, solo per apparecchi segnati «Lo conosco».
- `CameraPlayer`: riceve da `Rtsp`, decodifica con `MediaCodec`, disegna; audio con `AudioTrack`.
- `Rtsp` **M**: client RTSP su TCP; `Rtp` **M**: ricompone H.264, H.265, AAC, G.711.
- `Login` **M**: Basic e Digest con le credenziali date. `Onvif` **M**: chiede alla telecamera i
  suoi indirizzi video. `Link` **M**: interfaccia delle connessioni (Android: `Inspector.wifiLink`).
- `Streams`: salva indirizzo e credenziali per apparecchio. `Vault`: cifra la password con il
  Keystore. Da `CameraActivity`, `Inspector`.

Cerca un obiettivo
- `LensActivity`: le pagine (inizio, ricerca, sguardo da vicino, foto, prova). Da
  `MainActivity.openLens` (`startActivityForResult`, `REQUEST_LENS`); il «?» in alto chiude con
  `RESULT_GUIDE` e `MainActivity` apre il capitolo LOOK.
- `LensCamera`: possiede il thread della fotocamera; un solo `LensJob` per volta. `LensJob`: un uso
  della fotocamera, dall'apertura alla chiusura. `LensSearch` e `LensCloseUp` ne sono le due forme.
- `LensSpecs`: che cosa dichiara la fotocamera e che cosa se ne usa (misure, `darker`, `degrees`,
  `dropsTorch`).
- `GlintView`: disegna le immagini grigie e i cerchi. `LensPicture`: «Salva immagine».
  `LensRecorder`: «Registra una prova».
- `Glints` **M**: il motore dei riflessi, con `GlintsSpots` **M** (trova i puntini), `GlintsTrack`
  **M** (un puntino seguito), `GlintsMotion` **M** (movimento della scena).
- `Trial` **M**: formato delle prove registrate. Da `LensRecorder`, `LensActivity`,
  `tools/ProvaRiflessi.java`.

Controllo guidato
- `RoomCheck` **M**: punti, risposte, note, foto, etichette NFC lette (`Reading`), scoperte del
  telefono, testo del resoconto, formato del file. Le etichette arrivano da `NfcPages` attraverso
  `RoomPages.addReading`. `RoomStore`: cartelle e file dei controlli. Da `RoomPages`, `LookPages`.
- `RoomPages`: le pagine del controllo (`PAGE_ROOM`), aperte da `LookPages`. `RoomParts`: pezzi
  grafici comuni. `ReportPage`: il resoconto di un controllo chiuso (`openReport` da `LookPages`;
  Indietro torna alla Stanza).
- `Report`: prepara il PDF in un suo thread. `Pdf` **M**: scrive il PDF. `ReportProvider`: consegna
  PDF, foto e prove all'app scelta per condividere.

Servizi comuni
- `Ui`: colori, testi, pulsanti, icone, segni delle cose trovate. `Locales`: lingua scelta.
  `Beeper`: i suoni.
- `AdminActivity`: pagina web di un apparecchio, nel processo `:pagina`. Da `DevicePages`,
  `BlockPages` (quella del router).

## Pagine e pila

`MainActivity.pages` è una pila di nomi di pagina (`PAGE_*`). In fondo c'è sempre una sezione:
`PAGE_HOME` (Controllo), `PAGE_WIFI`, `PAGE_BLUETOOTH`, `PAGE_TRACKERS`, `PAGE_LOOK` (Stanza),
`PAGE_GUIDE`. Sopra, le pagine aperte da lì: `PAGE_DETAIL` (scheda), `PAGE_NAME` («Lo conosco»),
`PAGE_TECH` (informazioni tecniche, ping, porte, percorso), `PAGE_BLOCK` (sospendi o blocca dal
router), `PAGE_REMOTE` (telecomando) con `PAGE_BUTTON` (un suo pulsante), `PAGE_LOCATE`,
`PAGE_ROOM` (controllo guidato o resoconto), `PAGE_CHAPTER` (capitolo o passi di una cosa trovata),
`PAGE_GUARD`, `PAGE_SETTINGS`, `PAGE_HID` («Tastiera e mouse»: registrata come tastiera solo
finché è in cima e la schermata è visibile), `PAGE_ALERTS` e `PAGE_FINDME` (dai riquadri della
scheda di un Bluetooth «È mio» non tracker, `DevicePages.addHub`: «Avvisi» e «Trova il
telefono»).
- `open(page)` mette in cima e ricorda lo scorrimento della pagina di sotto (`offsets`); `back()`
  toglie la cima e ritrova lo scorrimento quando la pagina è misurata (`pendingOffset`).
- `goTo(section)` (barra laterale, schede del Controllo, «Vai a» della guida) svuota la pila e
  riparte dalla sezione, in cima, con una dissolvenza di 120 ms.
- Indietro: chiude la barra larga se è aperta; nel controllo guidato chiede prima a `RoomPages`;
  poi toglie la cima; da una sezione torna al Controllo; dal Controllo esce dall'app.
- `render()` ridisegna la pagina in cima per intero: rifà `Overview`, la barra laterale (nascosta
  su «Localizza», che è a tutto schermo e scura), i colori, la barra in alto (indietro o menu,
  titolo, grafica tecnica, «?» che apre il capitolo della pagina: `helpOf`), poi l'ascolto, poi
  la pagina. A fine controllo non si ridisegnano `PAGE_NAME` e `PAGE_BUTTON` (si sta scrivendo),
  `PAGE_REMOTE` (i tasti scapperebbero da sotto il dito), `PAGE_HID` (si scrive e si muove il
  dito sul riquadro) né `PAGE_LOCATE`.
- Che cosa si ritrova dopo che Android ha ricreato la schermata (`onSaveInstanceState` salva la
  pagina in cima e la sezione): la sezione; sopra, solo `PAGE_ROOM` (sopra la Stanza),
  `PAGE_SETTINGS`, `PAGE_GUARD`, `PAGE_HID`. Scheda, dati tecnici, blocco, telecomando, nome, «Localizza» e
  capitolo non si riaprono: la cosa che mostravano era in un campo e si è persa.
- Da un Intent esterno (`MainActivity` è esportata) si apre solo il Controllo, o la sezione Wi-Fi
  se l'extra `page` vale `wifi` (notifica dei dispositivi nuovi): nessuna delle due fa nulla da sé.

## Thread

| Nome | Di chi | Che cosa |
|---|---|---|
| `sentinella-check` | `Inspector.startCheck` | controllo avviato a mano |
| `sentinella-guard` | `GuardService` | giri e controllo a ogni rete |
| `sentinella-presence` | `Inspector.checkPresence` | «Localizza» per esclusione: una domanda per volta |
| `sentinella-examine`, `sentinella-porte` | `Inspector.examine`, `Ports` | porte e protocolli di un apparecchio |
| `sentinella-trace`, `sentinella-ping` | `Inspector.trace`, `Inspector.ping` | percorso; un ping al secondo |
| `sentinella-connection` | `TechPages` | dati della rete in uso |
| `sentinella-read` | `BleReader` | collegamento a un apparecchio Bluetooth |
| pool del `NetworkScanner`, `sentinella-udp` | `NetworkScanner` | sonde in parallelo, ascolto UDP |
| `sentinella-ring` | `Ringer` | collegamento a un tracker |
| `sentinella-remote`, `sentinella-serial` | `BleLink` e `NetLink`, `SerialLink` | telecomando: un comando per volta |
| `sentinella-close` | `NetLink` | chiude un collegamento che sta ancora aspettando |
| `sentinella-live` | `LiveSignals` | ricerche e letture Wi-Fi dal vivo, elenco Bluetooth ogni secondo |
| `sentinella-tastiera` | `HidPages` | scrive un testo sul computer, un tasto per volta |
| `sentinella-storico` | `Inspector.saveTimelineSoon` | scrive lo storico: al massimo ogni minuto, e quando l'ascolto si ferma |
| `sentinella-fotocamera` | `LensCamera` | tutto ciò che tocca la fotocamera |
| `sentinella-immagine` | `LensPicture` | «Salva immagine» |
| `sentinella-prova` | `LensRecorder` | scrittura della prova |
| `sentinella-copia` | `LensActivity` | copia di una prova dove sceglie la persona |
| `sentinella-resoconto` | `Report` | PDF |
| un lettore singolo | `RoomParts` | miniature |
| `sentinella-video`, `sentinella-rtsp`, `sentinella-audio` | `CameraPlayer` | video |
| `sentinella-onvif` | `CameraActivity` | domanda ONVIF |
| `sentinella-dns` | `AdminActivity` | risolve nomi sul Wi-Fi |

Un controllo per volta: `Inspector.runCheck` tiene `SCAN_LOCK`, quindi quello a mano e quello del
servizio si mettono in fila. `CENSUS_LOCK` e `LOG_LOCK` proteggono censimento e registro dei
tracker. `TIMELINE_LOCK` apre lo storico e ne scrive il file, leggendo e scrivendo nella stessa
presa: una scrittura vecchia non può finire dopo «Cancella lo storico». Le risposte ad Activity e pagine tornano sempre sul thread grafico (`Handler` del main
looper).

## Che cosa si salva, dove, in che formato

Tutto nella memoria privata dell'app; `allowBackup="false"`. Nulla va nella galleria.

| Che cosa | Dove | Formato |
|---|---|---|
| Censimento | `files/censimento.txt` | testo, scritto con `AtomicFile` |
| Storico dei Bluetooth | `files/storico.txt` | testo, scritto con `AtomicFile` |
| Preferenze | `shared_prefs/sentinella.xml` | `Inspector.preferences(ctx)` |
| Flussi video | preferenze, chiave `stream:<chiave apparecchio>` | `2\|b64(url)\|b64(utente)\|password\|b64(ip)` |
| Pulsanti del telecomando | preferenze, chiave `buttons:<chiave apparecchio>` | JSON, versione 1 (`RemoteButton.save`) |
| Permessi dati da una TV, chiave del Tile | preferenze, `tokens:<chiave>` e `tile:<chiave>` | testo cifrato da `Vault` |
| Controlli guidati | `files/stanze/<inizio ms>/controllo.txt` più le foto | testo |
| Foto senza controllo | `files/stanze/sciolte/` | JPEG |
| Resoconti | `cache/resoconti/<inizio>/Sentinella-<Luogo>-aaaa-MM-gg.pdf` | PDF; bozza `.parte` |
| Prove | `cache/prove/prova-*.zip` | ZIP con `prova.txt` e immagini (vedi `Trial`) |
| Posizioni | `databases/posizioni.db` | SQLite, tabelle `points` e `things` (`TrailDb`); coordinate per ora in chiaro |

Testi su righe (censimento e controlli): ogni riga comincia con una lettera di tipo, i campi sono
separati da `|`; `\\` vale `\`, `\p` vale `|`, `\n` va a capo. Una riga che non si legge si salta.
- Censimento (`Census.serialize`/`parse`): `K` apparecchio conosciuto; `N` rete (nome, router,
  MAC del router, primo e ultimo controllo, controlli, riconoscibile, e in fondo i DNS della prima
  volta, che una versione vecchia ignora); `W` periodo
  controllato; `M` MAC condiviso; `D` dispositivo; `S` periodo in rete di quel dispositivo; `E` dati
  in più del dispositivo. Limiti: 30 reti, 400 dispositivi per rete, 80 periodi, 60 giorni.
- Controllo guidato (`RoomCheck.serialize`/`parse`): `C` testa (fine, punto, punto delle foto,
  attesa, fuso orario); `L` luogo; `S` punto con risposta, ora e nota; `P` foto del punto; `F` ciò
  che ha trovato il telefono; `G` cosa non ha potuto guardare; `X` sospetto; `D` indizio del
  sospetto.

Storico (`Timeline.serialize`/`parse`): prima riga `sentinella-storico 1`, poi una visita per
riga con quattordici campi separati da tabulazioni: inizio, fine, indirizzo, segnale più forte,
simbolo, tono, tipo di tracker, stato del tracker, motivo del sospetto, produttore, nome, e la rete
del telefono: nome, router, MAC del router (tutti vuoti senza Wi-Fi). Le righe di undici campi,
scritte prima della divisione per rete, si scartano: lo ha deciso il proprietario. I testi
si puliscono entrando: niente tabulazioni né a capo, al massimo 40 caratteri. Limiti: 3000 visite,
sette giorni, 2 MB. Una riga che non si legge si salta, campi in più in fondo si ignorano, un file
d'altro tipo vale vuoto.

Password dei flussi (`Vault`): chiave AES/GCM nel Keystore Android, alias `sentinella-telecamere`.
Valore salvato: `c...` cifrato, `p...` in chiaro dove il Keystore non funziona.

Prove (`LensRecorder`): le ultime 10, al massimo 28 MB l'una, immagini fino a 1280×960.

Chiavi delle preferenze

| Chiave | Classe | Valore |
|---|---|---|
| `technical` | `MainActivity` | aspetto tecnico sì/no |
| `asked_location` | `MainActivity` | permesso posizione già chiesto |
| `lingua` | `Locales` | `""` (come il telefono), `it`, `en` |
| `sounds` | `Beeper` | suoni sì/no, predefinito sì |
| `guard_enabled`, `guard_tell_new` | `GuardService` | controllo continuo, avviso per ogni nuovo |
| `alert_signature`, `alert_time` | `GuardService` | ultimo avviso dato, per non ripeterlo |
| `trusted` | `Inspector` | insieme dei MAC o chiavi segnati come propri |
| `tracker_log` | `Inspector` | avvistamenti dei tracker |
| `asked_camera` | `LensActivity` | permesso fotocamera già chiesto |
| `room_saving` | `ReportPage` | resoconto in attesa di essere salvato |
| `room_place` | `RoomPages` | ultimo luogo scritto |
| `stream:<chiave>` | `Streams` | flusso di una telecamera propria |
| `buttons:<chiave>`, `tokens:<chiave>`, `tile:<chiave>` | `RemoteStore` | telecomandi e Tile della persona |
| `hid_host`, `hid_layout` | `HidPages` | accoppiato scelto per «Tastiera e mouse», disposizione dei tasti (`ITALIAN`, `US`) |
| `remote_timers` | `Timers` | orari del telecomando |
| `remote_secret` | `RemotePages` | segreto delle scorciatoie sulla schermata Home |
| `remote_file` | `RemotePages` | apparecchio del file di pulsanti scelto |

## Dal tocco alla notifica

Controllo a mano:
1. Un pulsante chiama `MainActivity.startCheck(mode)`: quello tondo o «Controlla di nuovo» del
   Controllo (`HomePages`, `MODE_FULL`), «Aggiorna» del Wi-Fi (`DevicePages`), «Cerca tracker
   adesso» (`TrackerPages`, `MODE_TRACKERS`), il punto della rete del controllo guidato
   (`RoomPages`). Chiede il permesso della posizione se serve, poi `Inspector.startCheck`.
2. Thread `sentinella-check` → `runCheck` (con `SCAN_LOCK`) → `doCheck`: Bluetooth acceso
   (`BleSession.start`), Wi-Fi trovato, `NetworkScanner` con il processo legato al Wi-Fi, controllo
   che la rete non sia cambiata, `recordCensus`, router (`askRouter`, solo `MODE_FULL`), reti
   vicine, Bluetooth per 10 s, registro dei tracker, `Verdict.build`.
3. `notifyFinished` passa l'`Outcome` al thread grafico → il `watcher` di `MainActivity`
   (`onFinished`) → `render()` (non su `PAGE_NAME` né su `PAGE_LOCATE`): `Overview` si rifà, e
   con lei numeri della barra, schede del Controllo, «Da guardare» delle sezioni. Due note
   (`beeper.found()`) solo se il controllo l'ha avviato la persona e c'è qualcosa.

Controllo continuo:
1. `AlarmManager` → `TickReceiver.onReceive` → `GuardService.tick()` (wake lock) → `patrol()` sul
   thread del servizio. Oppure una rete nuova: `NetworkCallback` → `checkNetwork`.
2. `patrol` sceglie `MODE_FULL` (ogni 3 ore per rete) o `MODE_QUICK`; senza Wi-Fi solo tracker ogni
   15 minuti. Chiama `Inspector.check(this, mode, true)`, lo stesso `runCheck`.
3. `report(outcome)`: `verdict.alertTitle()` → notifica sul canale degli avvisi, una volta per firma
   e rete (ripetuta dopo 12 ore); `reportNew`: notifica dei dispositivi nuovi, se chiesta.
4. Toccare la notifica apre `MainActivity`.

## Un segnale dal vivo, fino al radar

1. `MainActivity.listen(page)`: sulle sezioni Wi-Fi, Bluetooth, Tracker, Stanza e su «Localizza»
   `signals.start()`; su una pagina aperta da una di queste (la scheda) `signals.stopSoon()`, che
   spegne dopo 20 s se nessuno riaccende; altrove, e in `onStop`, `signals.stop()`.
2. `Signals.start` → `LiveSignals.start`: `BleSession.startLive` (annunci Bluetooth) e il thread
   `sentinella-live`, che a ogni giro chiede una ricerca Wi-Fi se è ora (ogni 30 s, `Finder.Scans`),
   legge le reti (`Inspector.readNetworks`), prende i Bluetooth degli ultimi 12 s e posta tutto
   sul thread grafico.
3. `Signals` tiene le liste (`networks()`, `devices()`, null se Android non le lascia leggere) e
   le passa solo alla pagina impostata in `render()` (`setListener`): `onSignals()`, circa una volta
   al secondo. Una pagina nascosta non riceve nulla.
4. La sezione rifà i punti (`RadarPanel.Source.blips()`: `Radar.of(Waves.of(...))` per i segnali,
   `Radar.of(finding, rssi)` per le cose trovate), `RadarPanel.refresh` → `Radar.place` (fascia,
   posto stabile, niente sovrapposizioni) → `RadarView`. Le righe sotto si aggiornano solo dove è
   cambiato ciò che mostrano (`BluetoothPages.Shelf`, `WifiPages.refreshNetworks`).
5. I dispositivi della rete non hanno un segnale: per ognuno `SameDevice.find` cerca fra le liste
   il suo segnale proprio; se c'è, `Signals.rssiOf` dà la forza, altrimenti `Radar.UNHEARD` e il
   punto sta sul bordo, vuoto.

## «Localizza»

1. Un tocco sul pulsante tondo di una riga, sulla cosa scelta nel pannello o sulla scheda →
   `MainActivity.openLocate(finding)` o `openLocate(blip)` → `LocatePages.setTarget(Target)` →
   `open(PAGE_LOCATE)`.
2. `setTarget`: se è un apparecchio di rete senza segnale, `SameDevice.find` con gli altri
   apparecchi della rete; trovato, si segue quel segnale (`guess` se solo probabile, e la pagina lo
   dice); se no, si cerca per esclusione. `live().follow(chiave)` sceglie il segnale di cui
   ricevere ogni lettura.
3. Con un segnale: `LiveSignals` consegna ogni lettura (`onReading(rssi, taken)`; Bluetooth a ogni
   annuncio, rete collegata ogni 3 s, altre reti solo dopo una ricerca) → `Signals` →
   `LocatePages.read` → `Finder` (livello mediano, pendenza, punti dove ci si ferma, tappe del
   giro con `Compass`) → `FinderView` ogni 100 ms (`frame`) e il beep (`beat`). «Avvicinati»: un
   anello alla sua distanza; «Da che parte?»: le tappe del giro, poi spicchio e freccia.
4. Per esclusione: finché la pagina si vede, `leadPresence` chiede `Inspector.checkPresence`, una
   domanda per volta, ogni 2 s, mai durante un controllo e solo se il telefono è nella rete
   dell'apparecchio (`whereIsPhone`). «Non risponde più» e `beeper.found()` solo dopo due silenzi
   di fila e se prima rispondeva; «non so» non conta. Intanto ogni 5 s si riprova `SameDevice`:
   se compare un suo segnale, la pagina propone di seguirlo.
5. Uscendo (`render` di un'altra pagina, `onStop`), `stopListening` spegne bussola, passi e beep,
   ferma il suono del tracker e rende inutile ogni risposta ancora in volo (`presenceGen`).

## Un'immagine in «Cerca un obiettivo»

1. `LensActivity` → `LensCamera.search(view, blinking, watcher)` → nuovo `LensSearch` aperto sul
   thread `sentinella-fotocamera`: un `ImageReader` YUV da 3 immagini, `TEMPLATE_PREVIEW`.
2. `onImageAvailable` → `acquireLatestImage`, solo il piano dei grigi, copiato riga per riga
   (`copyRows`), immagine chiusa subito.
3. `glints.add(grigi, tempo)` → `update()`: torcia e blocchi dell'esposizione come dice il motore
   (`torch()`, `checking()`), rispettando i 400 ms.
4. `LensRecorder.offer` se si registra una prova; `GlintView.offer` solo se `glints.visible()`
   (immagine illuminata e ferma).
5. `tell` → `Sight` sul thread grafico → `LensActivity.onSight`: testi, cerchi, vibrazione e
   `beeper.tick` per un segno nuovo che non scivola.

## Una foto, fino al PDF

1. Sguardo da vicino: `LensCloseUp.save` scrive `foto-<ms>.tmp` nella cartella data da
   `RoomPages.photoFolder()`, poi lo rinomina in `.jpg`. «Salva immagine» (`LensPicture`) fa lo
   stesso.
2. `onPhoto(nome)` → `LensActivity` aggiunge il nome e aggiorna subito `setResult`
   (`RESULT_PHOTOS`).
3. All'uscita `MainActivity.onActivityResult(REQUEST_LENS)` → `roomPages.addPhotos(nomi)` → riga
   `P` nel punto in corso, `RoomStore.save`.
4. Controllo chiuso → `ReportPage` → `Report` sul thread `sentinella-resoconto`: per ogni foto
   riduce a 1600 px, JPEG 80, impronta SHA-256 dell'originale; `Pdf` scrive in `<nome>.pdf.parte`,
   poi rinomina.
5. Condividere: `ReportProvider` dà alla sola app scelta il permesso di leggere quel file.
