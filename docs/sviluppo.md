# Sviluppo di Sentinella

La parte tecnica del progetto: come è fatta l'app, come si prova, come si costruisce e si
pubblica l'APK. Che cosa fa l'app e come si installa sta nel [README](../README.md) (in inglese,
con la pagina in italiano accanto). Una versione breve in inglese per chi vuole contribuire è in
[docs/en/development.md](en/development.md).

Le regole del progetto, i comandi e lo stato del lavoro sono in [AGENTS.md](../AGENTS.md) (anche
per gli assistenti di programmazione; `CLAUDE.md` lo richiama). Accanto a questo file:
[mappa.md](mappa.md) dice chi fa che cosa e dove finiscono i dati, [trappole.md](trappole.md) gli
errori già fatti per ogni area, [ricette.md](ricette.md) i passi per i lavori comuni,
[collaudo.md](collaudo.md) come si prova senza telefono e che cosa resta da provare con uno.

## Stato

Il motore è collaudato su PC (vedi «Collaudo»), con dispositivi, router e telecamere finti. L'app
intera si compila con le librerie di Android 15, e le schermate sono state disegnate e controllate
su PC con Robolectric, che però non ha fotocamera, torcia né collegamenti Bluetooth: la ricerca
degli obiettivi e il suono dei tracker sono collaudati solo nelle loro regole. Il proprietario
prova la 2.4.1 sul suo telefono; la 3.0, con le sezioni, è **provata solo su PC**.

## Scelte tecniche da conoscere

- **targetSdk 29, voluto.** Da 30 Android impedisce di leggere gli indirizzi MAC dei
  vicini (`ip neigh`). Conseguenze: l'app non può andare sul Play Store e va installata a
  mano, e Play Protect avvisa che è fatta per una versione vecchia di Android. Se nemmeno così i
  MAC sono leggibili, l'app lo dichiara e prosegue senza.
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
- **APK pubblico senza R8**: non si accorcia né si offusca il codice, così quello pubblicato è
  quello che si legge qui. Le due firme sono spiegate in «Le due chiavi».
- Centosessantadue file sorgente.
  - Ottantadue **senza Android**, collaudabili su PC: `Symbol`, `Names`, `Vendors`,
    `RadioRules`, `NetworkScanner`, `Census`, `Timeline` (chi ho sentito in sette giorni), `Comeback` (chi ricompare), `Tether` (chi è lontano), `NfcTag` (che cosa c'è in un'etichetta NFC), `HidKeys` (i tasti e il mouse del telefono come
    tastiera), `Fix`
    (una posizione del telefono, la distanza e la zona), `Trail` (che cosa si segna delle
    posizioni, come si ordina, quanto si tiene),
    `Times`, `Advice`, `Verdict`, `Waves`, `Finder`, `Lang`; `Section` (le sezioni), `Radar`
    (dove va ogni punto del radar), `SameDevice` (il
    segnale proprio di un apparecchio di rete), `Guide` (la guida); per il video `Link` (la rete
    da usare), `Login` (Basic e Digest), `Rtsp` (il collegamento), `Rtp` (dai pacchetti ai
    fotogrammi), `Onvif` (la ricerca dell'indirizzo); `Xml` (le risposte di telecamere e router),
    `Gateway` (le domande al router), `Chime` (il suono dei tracker), `Attempts` (i tentativi
    di collegarsi), `TileTalk` (quello di un Tile della persona, con la sua chiave), `Glints` con
    `GlintsMotion`, `GlintsSpots` e `GlintsTrack` (i riflessi degli obiettivi), `Trial` (una
    prova registrata), `RoomCheck` (il controllo guidato e il testo del resoconto), `Pdf`;
    `Facts` con `BleFacts`, `WifiFacts` e `LanFacts` (le schede tecniche), `Ports` (porte e
    protocolli di un apparecchio), `Services` (che cosa aprire su una porta), `HttpCheck`
    («Analizza HTTP»), `Vnc` (lo schermo di un computer), `Wake` (il Wake-on-LAN), `Trace` (il percorso), `Ping` (i conti di una serie di ping),
    `RouterSteps` (dove si tocca nella pagina del router); per i telecomandi `RemoteKey` (i
    tasti), `Dialect` (un modo di comandare), `Dialects` (quali parla un apparecchio), `Web` (una
    richiesta HTTP mai ripetuta), `Tls` (la cifratura), `Json` (le risposte); le TV `SamsungTv`,
    `LgTv`, `AndroidTv`, `TclTv` e `Cast`, con `TvDialect`, `TvLine`, `Ws`, `Grant`, `Identity`
    e `Proto`; la casa `Renderer`, `WebRemote`, `Daikin`, `DaikinJson`, `Gree` ed `Echonet`, con
    `Climate` e `Line`; `BleRules` (quali funzioni Bluetooth accettano un comando), `FindMe` (quale tasto fa suonare il
    telefono), `RemoteButton`
    e `NetCommand` (i pulsanti della persona), `Schedule` (i loro orari).
  - Ottanta **di collegamento ad Android**: `Inspector`, `Positions` (la posizione del
    telefono), `TrailDb` (il database delle posizioni), `PositionPages` (le sue pagine), `GuardService`, `LeftBehind` (l'avviso «resta indietro»), `Linked` (chi è collegato), `Tethers` (l'avviso «mi allontano»), `FindPhone` (trova il telefono), `NfcPages` (la lettura NFC), `HidPages` (tastiera e mouse), `MainActivity` (il
    guscio e la pila delle pagine), `SideBar` (la barra laterale), `Overview` (che cosa c'è da
    guardare in ogni sezione), `Rows` (le righe degli elenchi), `Signals` (l'ascolto comune);
    le sezioni `HomePages`, `WifiPages`, `DevicePages`, `BluetoothPages`, `TrackerPages`,
    `LookPages`, `GuidePages`, `SettingsPages`, `HistoryPages` (lo storico); il radar
    `RadarView`, `RadarPanel`,
    `WavePanel`, `WaveView`; «Localizza» `LocatePages`, `FinderView`, `Compass`, `Motion` (passi
    e soste); `AdminActivity` (la pagina di amministrazione, in un processo a parte),
    `CameraActivity`, `CameraPlayer`, `Streams` e `Vault` (il video di una telecamera propria, la
    sua configurazione e la password cifrata), `VncActivity` (lo schermo VNC), `BleSession`, `LiveSignals`, `Locales` (la
    lingua), `Ui`, `StripView`; `LensActivity`, `LensSearch`, `LensCloseUp`, `LensCamera`,
    `LensJob`, `LensSpecs`, `GlintView`, `LensPicture` e `LensRecorder` (la ricerca degli
    obiettivi: fotocamera, torcia, sguardo da vicino, immagini salvate, prove registrate);
    `Ringer` e `RingPanel` (far suonare un tracker); `TechPages` (le informazioni tecniche),
    `Echo` (un ping legato al Wi-Fi), `PingPanel` e `PingView` (la sua pagina), `BleReader`
    (chiedi all'apparecchio), `Pairing` (accoppia e disaccoppia), `Bonds` (gli accoppiati),
    `ClassicSearch` (la ricerca del Bluetooth classico),
    `BlockPages` (sospendi e blocca, dal router); `RemotePages` e `ButtonPage` (il telecomando e i
    suoi pulsanti), `RemoteLink` con `BleLink`, `SerialLink` e `NetLink` (i collegamenti),
    `RemoteStore` (ciò che si ricorda di ogni apparecchio comandato), `Timers` e `TimerService`
    (i pulsanti a orario);
    `RoomPages`, `RoomParts`, `RoomStore`,
    `Report`, `ReportPage` e `ReportProvider` (il controllo guidato, il PDF e la sua
    condivisione); `Beeper` (i beep).

`java tools/Controlli.java` controlla che ogni classe sia in uno dei due elenchi e che i numeri
scritti in lettere tornino.

## Lingua

L'app è in italiano e in inglese; che cosa vede chi la usa è nel README.

- I testi delle schermate stanno in `app/src/main/res/values/strings.xml` (italiano) e
  `app/src/main/res/values-en/strings.xml` (inglese), con le stesse chiavi nello stesso ordine.
- I testi del motore (esiti, consigli, indizi, guida) non dipendono da Android: ogni classe
  riceve un `Lang` e sceglie fra le due versioni, così si collaudano su PC in entrambe le lingue.
- I documenti per chi legge stanno anche loro in due lingue (`README.md` e `README.it.md`,
  `docs/en/` e `docs/it/`): un testo cambia sempre in tutte e due.

## Collaudo

`java tools/Controlli.java` controlla in pochi secondi le regole del progetto: le due lingue
allineate, lo stile, i permessi, le classi del motore senza Android, i collegamenti fra i
documenti. `gradle -p lab test` apre le schermate vere su un Android simulato (vedi
[lab/LEGGIMI.md](../lab/LEGGIMI.md)).

Se sul PC mancano Java o Gradle, `. tools/strumenti.sh` li scarica dai siti ufficiali in una cache,
ne controlla l'impronta e li usa solo in quella shell (Linux).

Per il motore serve solo un JDK (11 o successivo). Il motore è ogni classe che nel Javadoc dice
«Nessuna classe Android», e ogni `test/*Test.java` è una suite: una classe o una suite nuova
entrano da sole, e GitHub Actions lancia lo stesso comando.

```
SRC=app/src/main/java/com/ciunix/sentinella; OUT=$(mktemp -d)
javac --release 11 -Xlint:all -encoding UTF-8 -d $OUT \
  $(grep -l "Nessuna classe Android" $SRC/*.java) test/*.java
for f in test/*Test.java; do
  java -cp $OUT com.ciunix.sentinella.$(basename $f .java) || echo "$f FALLITO"
done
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

Le altre suite (`RadarTest`, `LocateTest`, `GuideTest`...) sono descritte in
[collaudo.md](collaudo.md), con ciò che nessun collaudo prova.

`test/stubs` contiene sagome minime delle classi Android: servono solo a far controllare a
`javac` sintassi e tipi dei file Android, senza SDK. Non entrano nell'APK.

```
javac --release 11 -Xlint:all -encoding UTF-8 -d /tmp/outa \
  $(find test/stubs -name '*.java') app/src/main/java/com/ciunix/sentinella/*.java
```

## Rifare girare una prova registrata

Nella grafica tecnica, «Registra una prova» di «Cerca un obiettivo» salva uno zip con le immagini
grigie, ciò che ne ha detto il motore e la risposta della persona. Sul PC la si rifà girare con
`tools/ProvaRiflessi.java`:

```
javac -d /tmp/prove app/src/main/java/com/ciunix/sentinella/{Glints*,Trial}.java tools/ProvaRiflessi.java
java -cp /tmp/prove ProvaRiflessi prova-*.zip
```

Come leggere ciò che stampa: [ricette.md](ricette.md), ricetta 11.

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

## Come si costruisce l'APK

### APK di prova, con GitHub Actions

Ogni push avvia `.github/workflows/apk.yml`: prima `tools/Controlli.java` (le regole del
progetto), poi il collaudo del motore, poi `gradle assembleDebug`, e infine una prova dell'APK
pubblico con una chiave usa e getta (vedi sotto). Su GitHub, scheda **Actions**, l'ultima
esecuzione di **APK**: in fondo, sotto **Artifacts**, c'è `Sentinella-apk` (uno zip con
`app-debug.apk`). Gli artefatti si scaricano solo da chi è entrato in GitHub: per gli altri il
collegamento dà 404, ed è per questo che chi usa l'app scarica dalle Releases.

A parte, il job `schermate` apre ogni pagina su un Android simulato e allega le immagini: se
fallisce, l'APK esce lo stesso.

### Con Android Studio o da riga di comando

Apri la cartella, attendi la sincronizzazione, poi **Build > Build APK(s)**. Da riga di
comando, con Gradle 8.13, JDK 17 e Android SDK 35: `gradle assembleDebug`. L'APK è in
`app/build/outputs/apk/debug/app-debug.apk`; sul telefono, con il debug USB acceso,
`adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Le due chiavi

Android installa un aggiornamento solo se è firmato con la stessa chiave della versione
installata. Chi ha la chiave di un'app può quindi firmare un «aggiornamento» qualunque, che si
installa sopra quella vera e ne eredita permessi e dati. Per chi teme di essere controllato da una
persona vicina è un pericolo concreto. Per questo le chiavi sono due.

- **Chiave di prova**, `app/sentinella.keystore`, nel repository con la sua password: firma gli
  APK di `assembleDebug`, quelli di Actions e di Android Studio. Il proprietario la usa per
  aggiornare il suo telefono senza disinstallare. Chiunque può usarla: un APK firmato così non va
  mai dato ad altri.
- **Chiave privata**, solo del proprietario, fuori dal repository
  (`~/.sentinella/sentinella-release.keystore`, PKCS12, RSA 4096): firma gli APK pubblicati.
  La crea una volta sola `bash tools/chiave.sh`, che chiede la password due volte senza mostrarla,
  non sovrascrive mai una chiave che c'è già e spiega che cosa incollare nei segreti di GitHub
  (`SENTINELLA_KEYSTORE_BASE64`, `SENTINELLA_KEYSTORE_PASSWORD`). Persa la chiave o la password,
  nessuno potrà più aggiornare l'app: va tenuta una copia su un altro supporto.

`gradle assembleRelease` legge la chiave privata dall'ambiente (`SENTINELLA_KEYSTORE`,
`SENTINELLA_KEYSTORE_PASSWORD`, `SENTINELLA_KEY_ALIAS`, `SENTINELLA_KEY_PASSWORD`); senza, si
ferma con un messaggio, e non usa mai la chiave di prova. `tools/firma.sh` controlla che un APK
abbia una firma sola, valida, fatta con la chiave privata e non con quella di prova, e ne scrive
l'impronta.

Le due chiavi non si scambiano: chi ha installato un APK di prova deve disinstallarlo, perdendo i
dati, prima di installare quello pubblicato.

## Pubblicare una versione

La pubblica sempre il proprietario, che ha la chiave: i passi sono in [ricette.md](ricette.md),
ricetta 12b. In breve: `versionName` in `app/build.gradle`, poi un tag `v` + `versionName` (per
esempio `v3.0-prova`). Il tag avvia `.github/workflows/release.yml`, che rifà controlli e
collaudi, firma con la chiave dei segreti, controlla la firma con `tools/firma.sh`, e crea la
release con `Sentinella.apk`, `Sentinella.apk.sha256` e le note di
[.github/note-rilascio.md](../.github/note-rilascio.md), in cui scrive l'impronta del file e del
certificato. Una versione con il trattino (`3.0-prova`) esce come pre-release. Alla fine il file
della chiave viene cancellato anche se qualcosa è fallito.

Perché il giorno della release non sia la prima volta, `apk.yml` costruisce a ogni push anche
l'APK pubblico con una chiave usa e getta, e controlla che senza chiave la costruzione si fermi.
