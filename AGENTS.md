# Sentinella: istruzioni per chi continua il lavoro

Leggi questo file tutto, prima di toccare qualunque cosa. Poi leggi la parte di `docs/trappole.md`
che riguarda l'area in cui lavori. Gli altri documenti: `docs/mappa.md` (chi fa che cosa),
`docs/ricette.md` (passi per i lavori comuni), `docs/collaudo.md` (come si prova),
`docs/sviluppo.md` (scelte tecniche, elenco dei file, come si costruisce e si firma l'APK).
Per chi legge: `README.md` (inglese) e `README.it.md` (italiano), poi manuale e guida in
`docs/en/` e `docs/it/`.

## 1. Che cos'è

App Android in Java (pacchetto `com.ciunix.sentinella`) per chi dorme in un posto non suo: cerca
telecamere, microfoni e tracker nascosti. Guarda la rete Wi-Fi a cui è collegato il telefono, il
router, le reti e gli annunci Bluetooth nei paraggi; con torcia e fotocamera cerca il riflesso degli
obiettivi; accompagna un controllo della stanza punto per punto e ne fa un PDF. Tutto resta sul
telefono. Due lingue (italiano e inglese), due aspetti (semplice e tecnico).
Dalla 3.0 una barra laterale porta a sei sezioni, una per mezzo: Controllo, Wi-Fi, Bluetooth,
Tracker, Stanza, Guida. Ognuna ha il suo radar e un «Localizza» per ogni cosa; tutte le
spiegazioni stanno nella Guida. Dalla 3.2 la scheda di un apparecchio della persona ha un
«Telecomando»: Bluetooth accoppiati e apparecchi della rete di casa; lo «Storico» del Controllo
dice chi ha sentito negli ultimi sette giorni, rete per rete, e quale tracker ha sentito in due
reti diverse.
L'app non prova mai password, non entra in nessun apparecchio, non disturba segnali, non cambia
apparecchi o impostazioni altrui, non promette mai che un posto sia sicuro.

## 2. Regole che non si rompono mai

Prodotto:
1. Mai provare o indovinare una password, mai aggirare un accesso: è illegale e tradisce lo scopo.
2. Mai disturbare segnali radio (jamming): è illegale e colpisce anche altri.
3. Mai cambiare apparecchi o impostazioni altrui. Comandi solo agli apparecchi **della persona**, uno
   per ogni suo tocco (o i passi di una sequenza che ha composto lei, che si ferma al primo che non
   arriva), mai ripetuti, mai di iniziativa dell'app; fanno eccezione gli orari che la persona ha
   messo lei, per i suoi apparecchi, che partono uno per volta e non si ripetono se non riescono
   (`TimerService`). I comandi vanno: a un Bluetooth segnato «È mio»,
   accoppiato con il telefono o, per chi non si accoppia, a basso consumo; a un apparecchio della rete segnato «Lo conosco», senza uscire dalla
   rete di casa; a un tracker solo il suono, quello aperto a tutti (`Chime`) o, se è un Tile suo,
   con la chiave del suo account. Mai funzioni di aggiornamento, apparecchi medici, telecamere.
   Al router solo le quattro domande di lettura di `Gateway.Action`. A ogni altro Bluetooth, solo
   se la persona lo chiede, la lettura dei dati aperti a tutti (`BleReader.ALLOWED`) e
   l'accoppiamento di Android (`Pairing`). Sospendere Internet a un apparecchio o bloccarlo lo fa il
   router, dalla sua pagina e con la sua password, per mano della persona: l'app dà i passi.
4. Mai scrivere "sicuro", "pulito", "nessuna telecamera". L'esito migliore è "Nessun sospetto
   trovato": l'app non vede ciò che è spento o nascosto bene, e chi legge si fiderebbe.
5. Una cosa trovata è "da verificare" finché non è certa: un falso allarme spaventa e un indizio
   debole non è una prova.
6. Nulla esce dal telefono se la persona non lo condivide lei stessa: nessun server, nessuna
   statistica, nessuna libreria che telefoni a casa. È la promessa dell'app.
7. Prima la sicurezza della persona e le prove: fotografa, copri, 112, avvisa chi ospita. Mai
   invitare a smontare un apparecchio: si perdono le prove e ci si può fare male.
8. Tutto ciò che arriva da rete, Bluetooth o file esterni è ostile: limiti di misura, numero,
   profondità e tempo; mai seguire un indirizzo verso un altro apparecchio; mai far chiudere l'app.

Tecniche:
9. `targetSdk 29` resta 29: da 30 Android nasconde i MAC dei vicini e il censimento non funziona
   più. Per questo l'app non va sul Play Store e si installa a mano. `minSdk 26`, `compileSdk 35`.
10. Niente librerie, AndroidX, Kotlin, layout XML: solo framework Android e JDK. Le pagine si
    costruiscono nel codice con `Ui`. Una libreria porterebbe codice non letto e rete non voluta.
11. Le classi del motore (Javadoc "Nessuna classe Android: tutto si collauda su un PC") non
    importano nulla da `android`, non usano `Context` né `R`: devono compilare con `javac` liscio.
12. Due lingue sempre insieme: `res/values/strings.xml` e `res/values-en/strings.xml`, stesse
    chiavi nello stesso ordine; nel motore `lang.pick("italiano", "english")`.
13. Java 11 senza lambda, riferimenti a metodo, operatore ternario `?:`, diamond `<>`, `var`,
    stream, blocchi di testo. Righe di al massimo 100 caratteri, quattro spazi, graffe sempre.
    Lo chiede il proprietario: il codice deve leggersi come quello che c'è.
14. Nuove API solo dietro `if (Build.VERSION.SDK_INT >= N)`: l'app gira da Android 8 a 16.

## 3. Come lavorare

- Prima di toccare un'area leggi la sua sezione in `docs/trappole.md` (tabella al punto 6) e
  apri i file che cambierai. Non indovinare come si comporta Android: se il codice o le trappole non
  lo dicono, cercalo nella documentazione ufficiale o chiedi.
- Per un lavoro comune (testo, impostazione, pagina, sezione, capitolo della guida, permesso,
  marca, tracker, APK di prova, versione pubblica)
  segui la ricetta in `docs/ricette.md`, passo per passo.
- Passi piccoli: una cosa per volta, poi i controlli che la riguardano (punto 4).
- Se un controllo fallisce, correggi il codice. Mai cambiare un collaudo o `tools/Controlli.java`
  per farlo passare: se credi che sia sbagliato il controllo, fermati e dillo.
- Non cambiare ciò che non capisci, anche se ti sembra inutile: quasi ogni riga strana ha un
  commento che spiega un difetto vero di qualche telefono.
- Collaudi essenziali, regola del proprietario: pochi controlli che proteggono un comportamento
  vero, una compilazione e una corsa alla fine; si ripete solo se qualcosa fallisce.
- Non dire mai che una cosa è stata provata su un telefono se non è vero. Nessun collaudo qui ha
  fotocamera, torcia o Bluetooth veri: scrivi "provato solo su PC".
- Un testo per chi legge (README, manuale, guida, note di una versione) cambia sempre nelle due
  lingue, nello stesso commit: `README.md` con `README.it.md`, `docs/en/` con `docs/it/`. Ogni
  fatto ha un posto solo; gli altri file ci rimandano con un collegamento.
- Commit in italiano, piccoli, come quelli di `git log`. Non fare push su `main` se non te lo
  chiedono; la 3.0 sta sul ramo `interfaccia-sezioni` finché il proprietario non la unisce a
  `funzioni-nuove`.
- **Fermati e chiedi al proprietario** prima di: aggiungere un permesso; aprire una connessione
  verso una destinazione nuova (soprattutto fuori dalla rete locale); cambiare una delle regole
  qui sopra; cancellare dati salvati della persona o cambiarne il formato; pubblicare (push,
  versione nuova, file fuori dal repository).

## 4. Comandi

Tutti dalla cartella del progetto. Servono un JDK 17 o 21 e, per il laboratorio, Gradle 8.13. Se
`java` o `gradle` mancano, comincia ogni comando con `. tools/strumenti.sh && ` (Linux): la prima
volta li scarica dai siti ufficiali in `~/.cache/sentinella`, senza installare nulla nel sistema.

| Hai cambiato | Prima del commit lancia |
|---|---|
| qualunque cosa | Controlli |
| una classe del motore o `test/` | motore e suoi collaudi |
| una classe Android, un testo, un'icona, il manifest | sagome **e laboratorio**: la classe che apre quella pagina (tabella in `docs/collaudo.md`), poi guarda le immagini |

Se hai cambiato una schermata, compilare non basta: una scelta che si salva ma non si vede compila
benissimo, ed è successo davvero. Se non puoi lanciare il laboratorio, dillo.

Motore e suoi collaudi (lo stesso comando di `.github/workflows/apk.yml`), circa due minuti. Il
motore è ogni classe che nel Javadoc dice «Nessuna classe Android»; ogni `test/*Test.java` è una
suite. Una classe o una suite nuova entrano da sole: basta la frase, o un nome che finisce in
`Test`.
```
SRC=app/src/main/java/com/ciunix/sentinella; OUT=$(mktemp -d)
javac --release 11 -Xlint:all -encoding UTF-8 -d $OUT \
  $(grep -l "Nessuna classe Android" $SRC/*.java) test/*.java
for f in test/*Test.java; do
  t=$(basename $f .java)
  java -cp $OUT com.ciunix.sentinella.$t > $OUT/$t.txt \
    || { grep FAIL $OUT/$t.txt; echo "$t FALLITO"; }
done
```
Buon esito: `javac` non stampa nulla (nemmeno avvisi) e non compare nessun "FALLITO". Ogni suite
scrive nel suo file "Controlli superati: N, falliti: 0" (`ScannerTest` 363 al 20 dicembre).
Le righe "SALTATO controllo ... porta riservata" di `ScannerTest` sono normali senza privilegi di
amministratore.

Tutta l'app contro le sagome di Android (`test/stubs`), dieci secondi:
```
OUT=$(mktemp -d)
javac --release 11 -Xlint:all -encoding UTF-8 -d $OUT \
  $(find test/stubs -name '*.java') app/src/main/java/com/ciunix/sentinella/*.java
```
Buon esito: nessuna riga stampata. "cannot find symbol" su `R.string.x` o su una classe `android`:
manca nelle sagome, vedi `docs/collaudo.md`.

Regole che una macchina sa controllare (vedi `docs/collaudo.md`):
`java tools/Controlli.java`, pochi secondi, **prima di ogni commit**. Buon esito: "Controlli
superati (0 avvisi)." e uscita 0. Ogni errore dice dove e, dopo "Come si rimedia:", come si
rimedia: fai quello.

Schermate e cicli di vita su PC (Robolectric): `gradle -p lab test` (126 prove, circa 4 minuti),
oppure dopo un cambiamento alle pagine solo `gradle -p lab test --tests '*.Sezioni.italiano'`, il
giro di tutte le sezioni; le immagini finiscono in `lab/build/schermate/`, guardale.

L'APK di prova lo costruisce GitHub Actions a ogni push (`gradle assembleDebug`, serve l'SDK
Android), con la chiave del repository; nello stesso giro prova anche l'APK pubblico con una
chiave usa e getta. L'APK pubblico vero lo costruisce `.github/workflows/release.yml` da un tag
`v<versionName>`, con la chiave privata del proprietario: vedi `docs/sviluppo.md`, «Le due
chiavi», e la ricetta 12b.

## 5. Lo stile, con esempi

Lambda: così no `addAction(R.drawable.ic_lens, testo, v -> host.openLens(false))`, così sì
(da `DevicePages.addDeviceActions`)
```java
addAction(R.drawable.ic_lens, s(R.string.dev_find_lens), new View.OnClickListener() {
    @Override
    public void onClick(View view) {
        host.openLens(false);
    }
});
```
Ternario e diamond: così no `int ink = on ? onInk : offInk;` e `new ArrayList<>()`, così sì
```java
int ink = offInk;
if (on) {
    ink = onInk;
}
List<String> names = new ArrayList<String>();
```
Testo con apostrofo, in due lingue: così no una riga sola, in un file solo, con `l'accesso`
senza barra; così sì, nello stesso punto dei due file, dentro la sezione giusta:
```xml
<string name="lens_blank_text">Forse l\'accesso alla fotocamera è spento nelle impostazioni
    rapide del telefono, oppure qualcosa la copre.</string>                    <!-- values -->
<string name="lens_blank_text">Camera access may be off in the phone\'s quick settings, or
    something is covering the camera.</string>                                 <!-- values-en -->
```
(Qui vanno a capo per stare nella pagina; nel file ognuna sta su una riga.) Virgolette: « » in
italiano, “ ” in inglese. Niente punti esclamativi, niente emoji, niente gergo nell'aspetto
semplice.
Genere della persona: così no «Sei collegato al Wi-Fi», «Sei sicuro?», «Benvenuto»; così sì
«Il telefono non è collegato al Wi-Fi» (`cam_title_no_wifi`): si parla dell'oggetto o dell'azione.
L'app parla in prima persona («non posso vedere i dispositivi») e dà del tu.
Motore senza Android: così no, in `RoomCheck`, `context.getString(R.string.room_title)`; così sì
```java
return lang.pick("Controllo della stanza", "Room check");
```
Commenti in italiano che dicono perché, non che cosa: `// Con l'esposizione manuale i telefoni
più vecchi ignorano la torcia` (`LensJob`). Nomi in inglese, brevi. Separatori di sezione come
`// ---------------------------------------------------------------- richieste`.

## 6. Dove stanno le cose

| Area | File principali | In `docs/trappole.md` |
|---|---|---|
| Guscio: barra laterale, pila delle pagine, conti, ascolto comune | `MainActivity`, `SideBar`, `Section`, `Overview`, `Rows`, `Signals` | Sezioni e guscio |
| Sezione Controllo, impostazioni | `HomePages`, `SettingsPages`, `Overview` | Sezioni e guscio |
| Storico: chi ho sentito in sette giorni; «Avvisami se ricompare» | `HistoryPages`, `Timeline`, `Comeback`, `Signals`, `Inspector` | Storico |
| Posizione del telefono e posizioni salvate | `Positions`, `Fix`, `Trail`, `TrailDb`, `PositionPages` | Posizione |
| Scanner di rete ed esito | `NetworkScanner`, `Names`, `Vendors`, `Symbol`, `Verdict`, `Inspector` | Scanner di rete |
| Sezione Wi-Fi, censimento e storico | `WifiPages`, `DevicePages`, `Census`, `StripView`, `Times` | Censimento |
| Controllo continuo | `GuardService`, `Inspector`, `SettingsPages` | Controllo continuo |
| Aperto verso Internet | `Gateway`, `Xml` | Router |
| Informazioni tecniche di ogni cosa | `TechPages`, `Facts`, `BleFacts`, `WifiFacts`, `LanFacts`, `BleReader` | Scheda tecnica e azioni |
| Ping, porte e protocolli, percorso | `TechPages`, `Ping`, `Echo`, `PingPanel`, `PingView`, `Ports`, `Trace`, `Inspector` | Scheda tecnica e azioni |
| Che cosa aprire su una porta: pagina, analisi HTTP, schermo VNC, desktop remoto; Wake-on-LAN | `TechPages`, `Services`, `HttpCheck`, `Vnc`, `VncActivity`, `Wake` | Scheda tecnica e azioni |
| Accoppia; sospendi, blocca, togli dall'elenco | `Pairing`, `BlockPages`, `RouterSteps`, `DevicePages`, `Census` | Scheda tecnica e azioni |
| Telecomando: pagina, pulsanti della persona, accoppiati; avvisi «resta indietro» e «mi allontano»; «Trova il telefono» dal tasto; orari | `RemotePages`, `ButtonPage`, `RemoteButton`, `RemoteStore`, `Schedule`, `Timers`, `TimerService`, `Bonds`, `Tether`, `Tethers`, `LeftBehind`, `Linked`, `FindMe`, `FindPhone` | Telecomando |
| Telecomando: collegamenti Bluetooth | `RemoteLink`, `BleLink`, `SerialLink`, `BleRules` | Telecomando |
| Telecomando: apparecchi della rete | `NetLink`, `NetCommand`, `Dialects`, `Dialect`, `RemoteKey`, `Web`, `Tls`, `Json` | Telecomando |
| Telecomando: TV | `TvDialect`, `TvLine`, `SamsungTv`, `LgTv`, `AndroidTv`, `TclTv`, `Cast`, `Ws`, `Grant`, `Identity`, `Proto` | Telecomando |
| Telecomando: stereo, interruttori, climatizzatori | `Renderer`, `WebRemote`, `Climate`, `Daikin`, `DaikinJson`, `Gree`, `Echonet`, `Line` | Telecomando |
| Sezioni Bluetooth e Tracker, suono dei tracker, lettura NFC, tastiera e mouse | `BluetoothPages`, `ClassicSearch`, `TrackerPages`, `NfcPages`, `NfcTag`, `HidPages`, `HidKeys`, `Attempts`, `RadioRules`, `BleSession`, `Chime`, `TileTalk`, `Ringer`, `RingPanel` | Tracker |
| Radar di ogni sezione | `Radar`, `RadarView`, `RadarPanel`, `WavePanel`, `Waves`, `WaveView` | Localizza e radar |
| «Localizza» | `LocatePages`, `SameDevice`, `Finder`, `FinderView`, `LiveSignals`, `Motion`, `Compass` | Localizza e radar |
| Video di una telecamera propria | `CameraActivity`, `CameraPlayer`, `Rtsp`, `Rtp`, `Login`, `Onvif`, `Streams`, `Vault`, `Link` | Video |
| Sezione Stanza | `LookPages`, poi le due righe sotto | Fotocamera e torcia, Controllo guidato |
| Cerca un obiettivo: fotocamera | `LensActivity`, `LensCamera`, `LensJob`, `LensSearch`, `LensCloseUp`, `LensSpecs`, `GlintView`, `LensPicture`, `LensRecorder` | Fotocamera e torcia |
| Motore dei riflessi | `Glints`, `GlintsMotion`, `GlintsSpots`, `GlintsTrack`, `Trial`, `tools/ProvaRiflessi.java` | Motore dei riflessi |
| Controllo guidato e PDF | `RoomCheck`, `RoomPages`, `RoomParts`, `RoomStore`, `Report`, `ReportPage`, `ReportProvider`, `Pdf` | Controllo guidato |
| Guida: spiegazioni, tutorial, che cosa fare | `Guide`, `GuidePages`, `Advice` | Guida |
| Suoni | `Beeper` | Suoni |
| Aspetto, lingua, pagina web | `Ui`, `Locales`, `Lang`, `AdminActivity`, i due `strings.xml` | Schermate |
| Documenti, firma e pubblicazione | `README.md`, `README.it.md`, `docs/sviluppo.md`, `app/build.gradle`, `.github/workflows/release.yml`, `.github/note-rilascio.md`, `tools/chiave.sh`, `tools/firma.sh` | Pubblicazione |

## 7. Stato al 17 dicembre 2026

- Versione 3.2-prova sul ramo `interfaccia-sezioni`: l'interfaccia a sezioni (3.0); una scheda
  per ogni cosa trovata, con informazioni tecniche, ping, porte e protocolli, percorso,
  «Accoppia», e nella rete «Sospendi Internet», «Blocca dal router» e «Togli dall'elenco» (3.1);
  il «Telecomando» per gli apparecchi della persona, Bluetooth e di rete, «Disaccoppia», il suono
  del proprio Tile e lo «Storico» per rete di chi ha sentito in sette giorni (3.2). Non ancora
  unita a `funzioni-nuove` (2.4.1); `main` è ancora alla 2.0. `versionCode` resta 7 come la
  2.4.1, di proposito: Android rifiuta di installare un `versionCode` più basso, e il
  proprietario deve poter passare dall'una all'altra e tornare indietro senza disinstallare (le
  versioni vecchie leggono i dati salvati da questa; solo lo storico scritto da una versione
  senza reti si scarta, come ha deciso lui). Il proprietario prova
  sul suo telefono: le sue segnalazioni sono le uniche prove su un apparecchio vero. La 3.0, la
  3.1 e la 3.2 sono provate solo su PC.
- Il motore dei riflessi è al limite di ciò che i simulatori insegnano: il passo dopo sono prove
  registrate dal telefono (`prova-*.zip`), rifatte girare con `tools/ProvaRiflessi.java`.
- Mai provati su apparecchi veri: router reali per «Aperto verso Internet» e per i passi di
  «Sospendi» e «Blocca», tracker reali per «Fallo suonare», «Accoppia» e «Chiedi all'apparecchio»,
  il ping con i dati mobili accesi, la fotocamera di molti modelli diversi. E tutto il
  «Telecomando»: ogni marca di TV, stereo, climatizzatore e interruttore, e ogni apparecchio
  Bluetooth, sono stati provati solo contro apparecchi finti scritti leggendo le fonti citate nel
  codice. Lo stesso per il suono di un Tile e per `tools/ChiaveTile.java` con un account vero.
- Pronta per essere pubblicata su GitHub, fra le Releases: README in inglese e in italiano,
  manuale e guida nelle due lingue, `release.yml` che firma con una chiave privata e controlla
  la firma. Il repository è pubblico e contiene `app/sentinella.keystore` con la sua password:
  chiunque può firmare un "aggiornamento" con quella, perciò gli APK firmati così restano solo
  per il telefono del proprietario. Mancano, e li fa solo il proprietario: la chiave privata
  (`bash tools/chiave.sh`, poi i due segreti su GitHub); la licenza (finché non la sceglie,
  tutti i diritti sono riservati: si può leggere e installare, non ridistribuire); la scelta del
  numero della prima versione pubblica; l'unione in `main`, a cui rimandano le note della
  versione; le condizioni d'uso di Bose. Il documento della sua SoundTouch Web API chiede, a chi
  distribuisce un'app fatta con quel materiale, un contratto per l'utente e regole sul marchio: o
  si accettano, o prima di pubblicare si toglie `WebRemote.SoundTouch` con il suo collaudo.
- La strada di pubblicazione è provata solo in parte: su PC lo script della chiave, il controllo
  della firma, i passi di `release.yml` con file finti e la sintassi YAML; su GitHub l'APK
  pubblico si costruisce a ogni push con una chiave usa e getta. La prima release vera non l'ha
  ancora fatta nessuno.

Decisioni già prese, da non riaprire senza il proprietario:

| Decisione | Perché |
|---|---|
| `targetSdk 29` | da 30 i MAC dei vicini spariscono |
| Client RTSP scritto qui, non `MediaPlayer` | `MediaPlayer` esce dal Wi-Fi, sbaglia le password con caratteri speciali, non legge G.711 |
| PDF scritto qui (`Pdf`), non `PdfDocument` | quello salva le foto non compresse: decine di MB |
| Al router solo 4 domande di lettura, mai `GetSpecificPortMappingEntry` | su certi router quella apre una porta |
| Solo suono aperto a tutti per i tracker; niente comando Pebblebee FA25 | non è una funzione dichiarata per chi non è il proprietario |
| «Blocca» e «Sospendi Internet» sono passi da fare nella pagina del router, non un comando dell'app | lo fa chi ha la password del router; qualunque altra strada è un disturbo o una modifica alle cose altrui. Aperta, e la decide il proprietario: un comando diretto al proprio FRITZ!Box, con la sua password |
| Telecomando: Bluetooth solo se segnato «È mio» (accoppiato, o a basso consumo se non si accoppia); rete solo se segnato «Lo conosco», e solo dentro casa; mai telecamere, router, telefoni, apparecchi medici, tracker | un comando muove cose vere: serve la prova che è della persona. Chi non si accoppia (certe strisce di luci) l'ha aperto il proprietario (dicembre 2026): il pulsante compare solo dopo «È mio» |
| Mai i server di un produttore, nemmeno per un climatizzatore che si comanda solo così | nulla esce dal telefono; la pagina dice che serve l'app del produttore |
| La chiave di un Tile la prende la persona con `tools/ChiaveTile.java`, sul suo computer | l'app non parla con Tile e non chiede la password di nessun account |
| Porte, percorso e ping solo verso la rete locale, e solo a richiesta | nulla esce dalla rete; certi apparecchi si bloccano |
| «Avvisami se resta indietro» solo per un Bluetooth accoppiato e «È mio», scelto apparecchio per apparecchio, dal messaggio di Android `ACL_DISCONNECTED`; niente comando per collegare o scollegare l'audio | Android avvisa anche ad app chiusa, senza batteria in più. Collegare e scollegare un profilo audio non è pubblico per le app fino ad Android 16 (`BluetoothDevice.connect` è dell'API 37 e chiede un permesso di sistema): detto al proprietario (dicembre 2026) |
| NFC solo in lettura, solo con la pagina «Leggi con l'NFC» aperta: si mostra ciò che l'etichetta contiene, mai si apre un indirizzo né si scrive; della rete Wi-Fi solo il nome; nel controllo della stanza, e quindi nel PDF, solo con «Aggiungi al controllo della stanza» | un'etichetta può essere messa lì per far fare qualcosa al telefono; l'ha chiesto il proprietario (dicembre 2026), con il permesso NFC |
| «Avvisami se mi allontano» per un Bluetooth «È mio» non accoppiato (un Tile): ascolto affidato ad Android con un filtro sull'indirizzo (`startScan` con `PendingIntent`), al minimo consumo; prima la notizia «non lo sento più» del chip, altrimenti letture a gruppi e un controllo ogni 5 minuti | l'ha chiesto il proprietario (dicembre 2026) per il suo Tile, con il minimo di batteria; l'app non resta accesa |
| «Trova il telefono» dal tasto di un Bluetooth a basso consumo «È mio» (non un tracker): servizio in primo piano piccolo, acceso solo se un apparecchio è scelto, con `connectGatt(autoConnect=true)` e il servizio Immediate Alert dello standard; vale anche la notizia di una funzione del produttore, solo se la persona la sceglie fra quelle viste; suono e vibrazione (permesso VIBRATE, chiesto dal proprietario) sul flusso della sveglia, volume della sveglia al massimo e poi rimesso, al più 30 s, una sveglia ogni 3 s | l'ha chiesto il proprietario (dicembre 2026); un vicino collegato al telefono non lo fa suonare, e senza il servizio Android chiuderebbe il collegamento |
| Telecomando a orario: un pulsante o una sequenza della persona «nei giorni scelti alle HH:MM» o «una volta», al più 10 orari; sveglia esatta di Android e servizio in primo piano per al più 30 s, un solo tentativo, mai ripetuto, poi un avviso; la rete solo dalla rete dell'apparecchio; dopo un riavvio si riarmano | l'ha chiesto il proprietario, dicembre 2026; è l'unico comando che parte senza un tocco, e lo ha messo la persona |
| Scorciatoia sulla schermata Home per un pulsante: parte una volta, solo con il segreto dell'installazione nell'intent | `MainActivity` la apre qualunque app: senza segreto un'altra app potrebbe aprire un cancello |
| Wake-on-LAN solo per un apparecchio «Lo conosco» che il Telecomando accetta, con il telefono in quella rete, un pacchetto per tocco a tutta la rete (porta 9) | accende un apparecchio: è un comando, come il Telecomando; l'ha chiesto il proprietario (dicembre 2026) |
| Schermo VNC solo per un apparecchio «Lo conosco», nella rete del telefono e con il suo MAC; desktop remoto e altre app per tutti, con un avviso se non è segnato come suo | VNC comanda il computer, come il Telecomando; l'ha deciso il proprietario (dicembre 2026), portando i servizi 1-4 dalla 5.4 di un altro ramo |
| Fotocamera: stesse richieste su tutti i telefoni, esposizione automatica | l'esposizione manuale spegne la torcia sui telefoni vecchi |
| Torcia: al massimo due lampi al secondo, e luce fissa come scelta pari | rischio per chi soffre di epilessia |
| Motore dei riflessi: niente altre regolazioni su simulatori | campo più stretto, soglie più basse e prove sommate sono stati provati e non migliorano sulle scene mai viste |
| Pagina web di un apparecchio in un processo a parte, cookie cancellati | l'apparecchio può essere quello sospetto |
| Beep con il volume della musica | quello dei suoni di sistema è quasi muto su molti telefoni |
| Due chiavi: quella del repository per le prove, una privata del proprietario per ciò che si pubblica; mai la prima in una release | con la chiave pubblica chiunque firmerebbe un falso aggiornamento che eredita permessi e dati |
| APK pubblico senza R8 e con `checkReleaseBuilds = false` | il codice pubblicato è quello del repository; il lint di rilascio si fermerebbe su `targetSdk 29`, voluto |
| Barra laterale sempre visibile, una sezione per mezzo (Wi-Fi, Bluetooth, Tracker, Stanza) | l'ha chiesta il proprietario; ogni cosa trovata sta in una sezione sola (`Section.of`) |
| Il radar dice quanto è vicino, mai da che parte: niente bussola, scia che gira, spicchi | il telefono non conosce la direzione finché la persona non si gira in «Localizza» |
| Spiegazioni e tutorial solo nella Guida; nelle pagine restano le poche righe che, tolte, ingannerebbero o metterebbero a rischio (`docs/trappole.md`, Sezioni e guscio) | pagine corte; una spiegazione sola da tenere vera |
| Un ascolto dal vivo solo, comune a tutte le pagine (`Signals`) | Android concede poche ricerche: spegnere e riaccendere a ogni pagina le consuma |
