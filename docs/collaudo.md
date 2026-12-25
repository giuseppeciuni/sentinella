# Collaudo

I comandi da copiare sono al punto 4 di `AGENTS.md`. Qui: che cosa prova ogni cosa, che cosa non
prova niente, come leggere un errore, e gli strumenti che stanno fuori dal ramo principale.

## Le suite del motore (`test/`)

Programmi Java con un `main`, senza librerie: ogni `check(nome, atteso, ottenuto)` stampa `OK` o
`FAIL nome: atteso X, ottenuto Y`; alla fine "Controlli superati: N, falliti: M" e uscita 1 se
qualcosa è fallito.

| Suite | Che cosa prova |
|---|---|
| `ScannerTest` | apparecchi finti su 127.0.0.x (TCP e UDP), classificazione, falsi allarmi ("Hotel Camera 101"), censimento, dispositivi nuovi, regole Wi-Fi e Bluetooth, suono dei tracker, testi dell'esito (mai promesse), inglese, annullamento, reti grandi |
| `RtspTest` | telecamere RTSP finte che rifanno i conti delle credenziali e contano i tentativi; ricostruzione dei fotogrammi |
| `OnvifTest` | domande ONVIF a telecamere finte, credenziali usate una volta |
| `GatewayTest` | router finti con difetti veri; ogni router segna le domande ricevute e devono essere solo letture |
| `RoomTest` | controllo guidato: salvataggio e rilettura (anche di file rovinati), contenuto del resoconto, struttura del PDF |
| `GlintsTest` | motore dei riflessi su una stanza simulata semplice, con torcia in ritardo; mai due accensioni a meno di mezzo secondo |
| `TrialTest` | scrive e rilegge una prova registrata, anche rovinata, e ci fa girare il motore; stampa dove ha scritto la prova finta |
| `RadarTest` | radar: fasce uguali a `nearnessShort`, chi non si sente sul bordo, nessuna sovrapposizione, posti fermi quando il segnale balla, i sospetti mai puntini, punti distribuiti sul cerchio |
| `LocateTest` | `SameDevice`: abbina per indirizzo vicino e per indirizzo nel nome, dice «probabile» quando lo è, e **non** abbina indirizzi casuali, nomi generici, nomi uguali di due apparecchi |
| `FactsTest` | schede tecniche: annunci Bluetooth e Wi-Fi veri per formato, anche tagliati o rovinati; ciò che non ha un formato certo resta in byte |
| `PingTest` | che cosa si dice di chi risponde, di chi smette e di chi non ha mai risposto; che cosa resta di un dispositivo tolto dall'elenco |
| `RemoteTest` | pulsanti della persona: un codice scritto a metà non parte, un codice ha una misura, la memoria rovinata non fa danni; quali funzioni e quali tipi di apparecchio Bluetooth non si comandano mai; pulsanti web e TCP contro un apparecchio finto, spediti una volta sola, e la verità su com'è andata: non partito, partito, non si sa; un file di pulsanti importato si aggiunge in fondo senza superare il massimo |
| `ScheduleTest` | orari del telecomando: la prossima volta attraverso il cambio dell'ora legale e nei soli giorni scelti, una volta sola non si ripete, righe rovinate o di versioni future saltate, mai più di 10 |
| `TileTest` | dialogo con un Tile contro le risposte note di python-tile-ble, byte per byte; chiave sbagliata, rifiuto, messaggi rotti |
| `TvTest` | telecomandi delle TV contro TV finte (Samsung, LG, Android TV, TCL, Google Cast): il permesso chiesto una volta, il gettone mai a un certificato diverso, il codice sbagliato mai spedito, un tasto una volta sola, TV che tacciono o mandano spazzatura |
| `HomeTest` | stereo e TV UPnP, marche con una richiesta web per tasto, climatizzatori Daikin, Gree ed ECHONET finti: si rilegge prima di comandare, si cambia una cosa sola, un comando non si ripete mai, gli indirizzi altrui non si seguono |
| `WebTest` | ciò che sta sotto i telecomandi di rete: una richiesta parte una volta sola e non segue rinvii; un JSON rotto o fatto per far danni vale niente |
| `TimelineTest` | storico dei Bluetooth: una visita finisce se ascolto e non lo sento per 3 minuti, o dopo mezz'ora senza notizie, e i giri del controllo continuo fanno una riga sola; l'ora è quella dell'ultimo annuncio, un tracker lontano dal proprietario resta da verificare, sette giorni e 3000 voci al massimo, un file guasto o d'altro tipo non fa danni; «5 min fa» |
| `FixTest` | posizione del telefono: letture che non reggono scartate (0,0, precisione di chilometri), distanze vere, zona di circa 1 km anche a Oslo e al polo, zone rovinate senza danni, il GPS di un minuto prima vale più della rete, il testo dice la precisione e mai le coordinate |
| `TrailTest` | posizioni salvate: che cosa si segna e con che peso (i rischi della rete no, una cosa da verificare resta tale), misure e tetti, quando una lettura si unisce alla riga di prima, il giorno del telefono, il tracker che si sposta sopra tutti, mai più di un anno |
| `RouterStepsTest` | passi per sospendere e bloccare: la marca dalle risposte del router, gli stessi passi nelle due lingue, mai una password suggerita |
| `HidKeysTest` | tastiera e mouse: descrittore della misura giusta, «a», «A» con le Maiuscole, «@» e «-» nelle due disposizioni, ciò che una disposizione non ha si salta e si conta, al massimo 500 caratteri, movimento a ±127, computer e TV sì, videocamere no |
| `GuideTest` | guida: ogni capitolo ha titolo, introduzione, promessa e parti, con gli stessi passi nelle due lingue; nessun testo vuoto o oltre 260 caratteri; «sicuro» e «safe» solo negati; «Se trovi qualcosa» è il primo dell'indice; ogni sezione e il suo capitolo si ritrovano |

`ScannerTest` apre porte su 127.0.0.x: le due prove sulle porte 23 e 554 si saltano senza
privilegi di amministratore ("SALTATO ..."), ed è normale. Se una porta è già occupata sul PC
alcune prove possono fallire: guarda il messaggio prima di toccare il codice.

## Che cosa non prova niente

Nessun collaudo ha un telefono. Restano da provare sul telefono, e lo si dice sempre:
- fotocamera e torcia (`Lens*`): tempi, modelli, chiusure, permessi;
- Bluetooth: ricerca, collegamento e suono dei tracker (`BleSession`, `Ringer`); un Tile vero non ha
  mai ricevuto un comando da qui, e `tools/ChiaveTile.java` ha parlato solo con un server finto;
- orari e scorciatoie del telecomando: sveglie di Android a schermo spento, il servizio in primo
  piano avviato dalla sveglia, i launcher che accettano le scorciatoie;
- Wi-Fi vero: limiti delle ricerche, `bindProcessToNetwork`, reti che isolano i client;
- radar e «Localizza» con segnali veri: quanto ballano, se le fasce corrispondono alle stanze,
  se `SameDevice` abbina gli apparecchi veri (e non quelli sbagliati), la ricerca per esclusione
  su un router vero; l'ascolto comune con i limiti di Android a cinque ricerche Bluetooth in 30 s;
- `GuardService` a schermo spento, sveglie, riavvio;
- decodifica video (`MediaCodec`) e audio;
- router veri per «Aperto verso Internet»; i passi di «Sospendi» e «Blocca», presi dalle pagine di
  aiuto delle marche e mai seguiti su un router;
- ping, porte e percorso su una rete vera, con i dati mobili accesi; quanto reggono gli apparecchi
  economici a «Tutte le porte»;
- «Accoppia», «Disaccoppia» e «Chiedi all'apparecchio»: finestre, codici e tempi di Android 8-16;
- il telecomando: nessun apparecchio vero, Bluetooth o di rete, ha mai ricevuto un comando da qui;
- aspetto delle pagine su schermi e caratteri diversi, barra laterale compresa (il laboratorio
  aiuta, non sostituisce).

## Le sagome di Android (`test/stubs`)

Classi Android ridotte alla firma, quanto basta perché `javac` controlli sintassi e tipi di tutta
l'app senza l'SDK. Non entrano nell'APK e Actions non le compila: le compili tu (secondo comando
di `AGENTS.md`). Errori tipici:
- `cannot find symbol ... R.string.xxx` o `R.drawable.xxx`: manca la riga in
  `test/stubs/com/ciunix/sentinella/R.java`. Aggiungila nella classe giusta, in ordine alfabetico,
  con un numero intero non usato da nessun'altra riga.
- `cannot find symbol` su una classe o un metodo `android.*` che il codice usa davvero: la sagoma
  non ce l'ha. Aggiungi la firma minima nel file `test/stubs/android/...` della classe, con un corpo
  vuoto o `return null;`/`0`/`false`, copiando nomi e tipi dalla documentazione Android ufficiale.
  Non inventare un metodo che Android non ha: le sagome devono dire il vero.
- Un errore nel codice dell'app: correggi il codice.

## Controlli automatici e laboratorio

- `java tools/Controlli.java`: le regole che una macchina sa controllare (stile, lingue allineate,
  classi del motore senza Android, permessi, parole vietate...). Ogni errore dice il file, la riga e,
  dopo "Come si rimedia:", che cosa fare: fallo alla lettera. Le righe con "avviso:" non bloccano,
  ma vanno lette. Dentro lo strumento ci sono elenchi da cambiare solo apposta, spiegando perché e
  dopo averlo chiesto al proprietario: `PERMISSIONS`, `EXPORTED`, `GATEWAY_ACTIONS`, `URL_OK`,
  `SECRET_KEEPERS`, `BIND_OK`.
- `lab/`: progetto Gradle con Robolectric che apre davvero le Activity su un Android simulato nel
  PC. Serve un JDK 17 o 21 e Gradle 8.13 (se mancano: `. tools/strumenti.sh`). `gradle -p lab test`
  lancia tutto (126 prove, circa 4 minuti): per regola del proprietario sono le sole indispensabili.
  Dopo un cambiamento alle schermate lancia prima `gradle -p lab test --tests '*.Sezioni.italiano'`,
  il giro di tutte le sezioni, e `'*.OgniPagina'`, che apre ogni pagina nei due aspetti. Le
  immagini finiscono in `lab/build/schermate/`: aprile e guardale, una prova verde non dice se un
  testo esce dallo schermo. I limiti sono in `lab/LEGGIMI.md`.

  | Hai toccato | Classe del laboratorio | Immagini |
  |---|---|---|
  | qualunque pagina: si apre nei due aspetti? | `OgniPagina` | `y` |
  | le sei sezioni e la barra laterale: italiano, tecnica, stretto con caratteri grandi, inglese | `Sezioni` | `z`, `zt`, `zs`, `ze` |
  | barra laterale, pila, indietro, ricreazione, ascolto acceso solo dove serve | `Navigazione` | `n0`, `n411-` |
  | radar e pannello del radar, onde come seconda vista | `RadarLab` | `r01` - `r11` |
  | Controllo, controllo continuo, Impostazioni; lo Storico per rete, dall'ascolto vero fino al file, all'allarme del tracker in due reti e a «Cancella» | `ControlloLab` | `c01` - `c15` |
  | Wi-Fi: in rete, reti vicine, movimenti, scheda di una cosa | `WifiLab` | `w` |
  | Bluetooth e Tracker, righe ferme e ordine di vicinanza, tentativi di collegarsi, «Fallo suonare» nella scheda, Bluetooth classico, permesso e Bluetooth spento | `RadioLab` | `r1` - `r9`, `ra` - `re` |
  | scheda di ogni cosa, informazioni tecniche, accoppia, ping, porte, percorso, sospendi, blocca, togli; che cosa aprire su una porta, VNC e Wake-on-LAN solo dopo «Lo conosco», avviso «resta indietro» | `SchedaLab` | `t1` - `t9`, `ta` - `tn` |
  | telecomando: un tocco manda solo il codice scritto, mai senza «È mio», mai a un telefono; anche senza accoppiamento, dopo «È mio»; un tocco in attesa dietro a uno non riuscito non parte più; ogni tasto è alto abbastanza; legge batteria e livello senza scrivere nulla; i tasti della musica vanno al lettore del telefono; una sequenza manda i pulsanti nell'ordine scelto; un file importato si aggiunge in fondo e salta un pulsante rovinato; una scorciatoia senza il segreto non manda nulla, con il segreto una volta; «A orario» arma una sveglia esatta; «Disaccoppia» | `TelecomandoLab` | `tel` |
  | «Trova il telefono»: solo per un Bluetooth a basso consumo «È mio», mai per un tracker; la funzione del tasto scelta fra quelle viste; una scrittura 0x02 sul nostro Alert Level suona solo se viene dall'apparecchio scelto, e «Ferma» lo ferma | `TrovaLab` | `trova` |
  | telecomando di rete, dalla pagina ai socket, con una TV e un climatizzatore finti: il permesso sullo schermo, un comando per tocco, i tasti fermi sotto il dito, il collegamento chiuso andando via; un apparecchio spento, e il telefono in un'altra rete | `ReteLab` | `rete` |
  | «Tastiera e mouse», con un profilo HID finto: senza risposta dice che non si può; registrato solo con la pagina aperta e visibile; il testo parte tasto per tasto e dice che cosa ha saltato | `TastieraLab` | `hid` |
  | Stanza, inizio del controllo guidato e di «Cerca un obiettivo» | `StanzaLab` | `s1` - `s5` |
  | Guida, «Componi il 112» | `GuidaLab` | `g` |
  | «Localizza»: avvicinati | `Segnali` | `s1` - `s6` |
  | «Localizza»: da che parte | `Direzione` | `d1` - `d5` |
  | «Localizza» per esclusione | `LocalizzaLab` | `x1` - `x9` |
  | controllo continuo e avviso dei dispositivi nuovi | `AvvisoLab` | `a1` - `a4` |
  | video di una telecamera propria: pagine | `VideoTelecamera` | |
  | video: avvio, errori, chiusura | `LettoreVideo` | |
  | aperto verso Internet | `PortsShots` | `p1` - `p7` |
  | far suonare un tracker | `RingLab` | |
  | posizioni: il database con il SQLite vero (righe unite, ordine, scadenze, letture imprecise) e la pagina, dal Controllo all'elenco, alle posizioni di una cosa e a «Copia» | `PosizioniLab` | `pos1` - `pos3` |
  | far suonare un Tile proprio, con la sua chiave: un Tile finto che rifà ogni firma, e che tace o cade; è «mio» solo dopo che ha suonato | `TileLab` | `tile` |
  | controllo guidato, resoconto, PDF | `Room` | |
  | suoni | `SoundShots` | `s01`, `s02` |
  | «Cerca un obiettivo»: pagine | `LensShots` | `l` |
  | «Cerca un obiettivo»: immagini salvate, prove registrate | `LensImmagini` | `i` |
  | «Cerca un obiettivo»: ordine con cui si apre e chiude la fotocamera | `LensLife` | |

  Le varianti stretta, inglese e tecnica stanno solo in `Sezioni`. Attenzione ai nomi: `r01-...`
  sono di `RadarLab`, `r1-...` di `RadioLab`; `s1-mai` è di `StanzaLab`, `s1-cammina` di `Segnali`.
  Una pagina nuova, o un gesto nuovo, vuole una prova nella classe della sua area: fa il gesto e
  controlla che cosa vede la persona. Gli aiuti per le sezioni sono in `Aiuti` (`vai` apre una
  pagina, `senti` consegna segnali finti come farebbe `Signals`, `localizza` apre «Localizza» su
  una cosa).
- GitHub Actions, a ogni push: prima `Controlli`, poi i collaudi del motore, poi l'APK di prova,
  poi l'APK pubblico con una chiave usa e getta (controllata con `tools/firma.sh`), e la prova che
  senza chiave privata `assembleRelease` si ferma. A parte, il job `schermate` lancia il
  laboratorio: se fallisce si vede, ma l'APK esce lo stesso.
- Con un tag `v<versionName>`, `release.yml` rifà `Controlli` e collaudi e pubblica (ricetta 12b).
  Provati solo su PC, con file finti: i passi di shell, `tools/firma.sh` con un `apksigner` finto,
  `tools/chiave.sh` con una HOME temporanea. Una release vera non c'è ancora stata.

## Strumenti sul ramo locale `wip/appunti`

Il proprietario tiene nel suo repository un ramo locale `wip/appunti`, mai pubblicato: un ramo a sé
(senza storia in comune con l'app) con le note, i fatti verificati con le fonti, i due simulatori
del motore dei riflessi e gli script usati per costruire e provare l'app senza SDK. Lavorando su una
copia del repository, il ramo si chiama `origin/wip/appunti`; in quella del proprietario,
`wip/appunti`.

Leggere un file senza cambiare ramo:
```
git show wip/appunti:spec/00-regole.md
git ls-tree -r --name-only wip/appunti | grep -v '/v/'
```
Avere tutti i file in una cartella a parte, senza toccare quella di lavoro:
```
git worktree add --detach ../appunti wip/appunti
# ... uso ...
git worktree remove ../appunti
```
Cartelle: `spec/` (regole e fatti con le fonti), `lavoro/*/STATO*.md` (note di ogni lavoro),
`kit/` (script del laboratorio: contengono percorsi di una macchina che non c'è più, vanno
adattati), `laboratorio/sagome/` (prove Robolectric).

### I due simulatori del motore dei riflessi

Fanno girare `Glints` in un anello chiuso su stanze inventate: torcia con ritardo, mano che trema,
obiettivi, viti, lampade, spie. Sono due, scritti da persone diverse, e servono proprio perché
diversi: **mai regolare il motore su uno solo**, e tieni da parte scene su cui nessuno ha regolato.
I numeri dei simulatori non sono quelli di un telefono (`docs/trappole.md`, motore dei riflessi).

Dalla cartella del progetto, con il ramo in `../appunti` come sopra e un JDK 21:
```
SRC=app/src/main/java/com/ciunix/sentinella; A=$(mktemp -d); B=$(mktemp -d)
# Simulatore dell'autore del motore (circa 10 s)
javac --release 21 -nowarn -encoding UTF-8 -d $A $SRC/Glints*.java ../appunti/lavoro/motore2/sim/*.java
java -Xmx1500m -Djava.awt.headless=true -cp $A com.ciunix.sentinella.Bench 2 1000 obiettivo
# Simulatore indipendente, scritto solo dalla fisica e dal contratto pubblico (circa 30 s)
javac -nowarn -d $B $SRC/Glints*.java ../appunti/lavoro/controprova/sim/Sim.java
java -cp $B com.ciunix.sentinella.Sim main 1000 1
```
`Bench semi primoSeme voci...` stampa ritmo della torcia (RITMO), tempi e suggerimenti; ne esiste
una copia identica in `lavoro/riflessi/sim/`. `Sim insieme primoSeme quanti` stampa una riga per
scena e alla fine le percentuali, per esempio "lens found@1st check, all  1 / 1". Le scene `main`
dal seme 1200 sono state usate solo come esame finale (risultati in `lavoro/motore2/v/*/esame/`):
usale per giudicare, non per regolare. Per un confronto vero servono decine di scene (decine di
minuti); lo script `lavoro/controprova/controprova.sh` le divide su più processi.
Il codice dei simulatori non segue lo stile dell'app (è uno strumento di laboratorio): non copiarlo
nell'app.
