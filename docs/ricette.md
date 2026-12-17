# Ricette

Passi per i lavori più comuni. Ogni ricetta finisce con i controlli del punto 4 di `AGENTS.md`;
qui si dice solo quali. "Motore" = la prima serie di comandi, "sagome" = la seconda,
"Controlli" = `java tools/Controlli.java` (sempre, prima del commit, anche dove non è ripetuto),
"schermate" = `gradle -p lab test --tests '*.Classe'`, poi aprire le immagini e guardarle.

Se la novità la vede la persona, aggiungila anche al manuale, nella sezione di quella funzione:
`docs/en/manual.md` e `docs/it/manuale.md`, sempre insieme (è l'unica descrizione completa
dell'app); se cambia che cosa l'app fa o non fa, anche `README.md` e `README.it.md`. Se è una
scelta tecnica, `docs/sviluppo.md`. Se va spiegata alla persona, la spiegazione va nella Guida
(ricetta 4), non nella pagina.

## 1. Cambiare o aggiungere un testo

1. Trova la chiave: `grep -n 'testo che vedi' app/src/main/res/values/strings.xml`.
2. Cambia la stessa chiave in `values/strings.xml` e in `values-en/strings.xml`. Una chiave nuova va
   nella sezione giusta (i commenti `<!-- Suoni -->`, `<!-- Impostazioni -->`, `<!-- 3.0 wifi -->`...),
   **alla stessa posizione nei due file**: sono allineati riga per riga.
   È una spiegazione, un «come si fa», un «perché»? Non è un testo di pagina: va in `Guide`
   (ricetta 4). In una pagina stanno un titolo, uno stato in una riga e l'azione; le poche righe
   che restano comunque sono elencate in `docs/trappole.md`, Sezioni e guscio.
3. Apostrofo `\'`, segnaposto `%1$s`, `%2$d`. Italiano « », inglese “ ”. Parla della cosa, non
   della persona (genere, vedi `AGENTS.md` punto 5). Mai "sicuro".
4. Chiave nuova: aggiungila anche in `test/stubs/com/ciunix/sentinella/R.java`, classe `string`,
   in ordine alfabetico, con un numero che non c'è già (per esempio il più alto più uno).
   Senza, le sagome non compilano.
5. Il testo sta nel motore (`lang.pick(...)`)? Cambia entrambe le lingue nella stessa chiamata e
   cerca nei `test/` il vecchio testo: alcuni collaudi lo confrontano (per esempio "Hotel Camera
   101", "Nessun sospetto trovato").
6. Controlli: sagome; motore se hai toccato una classe del motore; Controlli.

## 2. Aggiungere un'impostazione

Modello da copiare: i suoni (`Beeper.isOn`/`setOn`, `SettingsPages.addSoundSettings`).
1. Nella classe che userà l'impostazione: una costante `private static final String KEY_... =
   "nome_chiave";` e due metodi statici che leggono e scrivono con
   `Inspector.preferences(context)`, con il valore predefinito scritto lì una volta sola. Il nome
   della chiave non deve esistere già (tabella in `docs/mappa.md`).
2. In `SettingsPages.renderSettings()` aggiungi un metodo `addXxx()` come `addSoundSettings`:
   `host.addHeading(...)`, poi `ui.segments(icone o null, nomi, scelto, false, new Ui.Choice()
   { ... })`. Nell'`onChosen` salva; la voce toccata si accende da sé, chiama `host.render()` se
   altro nella pagina cambia con la scelta. Niente nota che spiega: la spiegazione va nel capitolo
   WATCH o DATA della guida (ricetta 4). Resta una riga sola se senza la persona sarebbe a rischio
   (come `controllo_sounds_heard`: un suono lo sente anche chi è vicino).
3. Testi nuovi (titolo, scelte) nella sezione `<!-- Impostazioni -->` o in quella dell'area,
   nelle due lingue, più `R.java` delle sagome (ricetta 1).
4. Usa l'impostazione dove serve, leggendola ogni volta (non in un campo statico: `AdminActivity` e
   `GuardService` possono leggerla da un altro momento o processo).
5. Una riga per la chiave nuova nella tabella delle preferenze di `docs/mappa.md`.
6. Controlli: sagome, Controlli, schermate: `gradle -p lab test --tests '*.ControlloLab'`
   disegna `lab/build/schermate/c10-impostazioni.png`.

## 3. Aggiungere una pagina a una sezione

Una pagina si apre da una sezione e ci si torna con Indietro (pila in `docs/mappa.md`, «Pagine e
pila»). Modello: «Controllo continuo» (`PAGE_GUARD`, `SettingsPages.renderGuard`).
1. In `MainActivity`: `static final String PAGE_XXX = "xxx";` fra «Le pagine che si aprono da una
   sezione».
2. Il metodo che la disegna, `renderXxx()`, nella classe della sezione (o in una classe nuova con
   costruttore `(MainActivity host, Ui ui)`, creata in `onCreate` accanto alle altre). Scrive in
   `host.root()`. Può essere chiamato in ogni momento e più volte (`render()` ridisegna tutto): non
   avviare lavori lì dentro senza controllare che non siano già partiti; ciò che deve restare fra
   due disegni sta nei campi della classe, non nelle View.
3. In `MainActivity.render()` un ramo `else if (PAGE_XXX.equals(page)) { ... }`. Se mostra segnali
   dal vivo: `signals.setListener(classe)` nel ramo, la classe `implements Signals.Listener`, e
   `PAGE_XXX` in `isLive`. Se no, nulla: aperta sopra una sezione dal vivo, l'ascolto resta acceso
   20 s da sé (`stopSoon`).
4. Titolo nella barra in alto: un ramo in `titleOf` (senza, c'è il nome della sezione). Il «?»
   apre `Guide.of(section())`; se la pagina ha un capitolo suo, un ramo in `helpOf`.
5. Aprila con `host.open(MainActivity.PAGE_XXX)` da un pulsante o una riga. Se mostra una cosa
   scelta, passa la cosa prima, con un metodo `setXxx(...)` come `openDetail` → `setDetail`.
6. Dopo una ricreazione si riapre solo se non dipende da una cosa scelta: in quel caso aggiungila
   alla condizione di `restore` (come `PAGE_SETTINGS`); altrimenti non fare nulla. Se la persona ci
   scrive o segue un segnale, aggiungila alla condizione di `watcher.onFinished` che non ridisegna.
7. Testi nuovi (ricetta 1); il titolo è un testo come gli altri.
8. Laboratorio: il nome della pagina nell'elenco di `OgniPagina` se si apre senza una cosa scelta,
   e una prova nella classe della sezione che fa il gesto e guarda il risultato.
9. Controlli: sagome, Controlli, schermate.

## 3b. Aggiungere una sezione

Una sezione nuova cambia la barra laterale che il proprietario ha voluto: **fermati e chiedi**.
Ogni cosa trovata sta in una sezione sola, quindi anche i conti cambiano. Se dice sì:
1. `Section` (motore): il valore nuovo nell'ordine della barra; in `Section.of` che cosa ci va.
2. `MainActivity`: `PAGE_XXX` fra le sezioni, poi `pageOf`, `nameOf`, il ramo in `render()`
   (con `signals.setListener` se è dal vivo) e `isLive` se ascolta.
3. Una classe `XxxPages` come `BluetoothPages`: in cima un `RadarPanel` con la sua
   `RadarPanel.Source`, poi «Da guardare» da `host.overview().watch(Section.XXX)`, poi il resto
   con `host.rows()`, ogni riga con «Localizza». Nessuna spiegazione nella pagina.
4. `SideBar.iconOf` (icona: ricetta 3c), testo del nome (`menu_xxx` o `side_xxx`, due lingue).
5. Guida: un capitolo (ricetta 4) e `Guide.of`/`Guide.sectionOf` per collegarli; `GuideTest`
   controlla che si ritrovino.
6. `HomePages.render`: una `addSection(Section.XXX, stato, numeri)` come le altre.
7. Laboratorio: la pagina in `OgniPagina`; `Sezioni` gira su `Section.values()`: guarda le sue
   immagini (`z*`, `zs*` a 330 dp con caratteri grandi, `ze*` in inglese).
8. `docs/mappa.md`, tabella al punto 6 di `AGENTS.md`, l'elenco dei file in `docs/sviluppo.md`,
   il manuale nelle due lingue.
9. Controlli: motore (`Section` è del motore), sagome, Controlli, schermate.

## 3c. Un'icona nuova

Un `VectorDrawable` in `res/drawable/ic_xxx.xml`, copiando la forma di uno esistente (24×24,
tratti come gli altri); poi la riga in `R.java` delle sagome, classe `drawable`.

## 4. Un capitolo o un passo della guida

Tutte le spiegazioni stanno in `Guide` (motore), in due lingue nello stesso punto.
- Un passo in un capitolo che c'è: trova il metodo del capitolo (`start`, `radar`, `wifi`,
  `bluetooth`, `trackers`, `look`, `found`, `limits`, `watch`, `data`) e aggiungi nella parte
  giusta `step(Advice.Sign.X, lang, "Titolo", "Testo.", "Title", "Text.")`. Le parti sono
  `how(...)` (passi da fare, numerati) o `why(...)` (cose da sapere). Testi brevi: `GuideTest`
  rifiuta oltre 260 caratteri e «sicuro»/«safe» non negati.
- Un segno nuovo: aggiungilo a `Advice.Sign` nel gruppo «li usa solo la guida» e dagli il disegno
  in `GuidePages.iconOf(Advice.Sign)`.
- Che cosa fare con una cosa trovata non si scrive qui: sta in `Advice` (`forDevice`,
  `forTracker`...), e il capitolo FOUND lo richiama.
- Un capitolo nuovo: un valore in `Guide.Topic`, poi un ramo in `title`, `promise`, `intro`,
  `parts` e un metodo con le sue parti; il posto nell'indice in `order()`; `sectionOf` se si fa
  in una sezione; `GuidePages.iconOf(Topic)` se non ha la sua sezione. `GuideTest` controlla
  che ci sia tutto nelle due lingue.
- Per aprirlo da una pagina: `host.openGuide(Guide.Topic.X)`.
- Se hai tolto un testo da una pagina per metterlo qui, non cancellare la chiave da `strings.xml`
  se non sei tu a integrare: `java tools/Controlli.java` la segnalerà come non usata.
- Controlli: motore (`GuideTest`), sagome, schermate `gradle -p lab test --tests '*.GuidaLab'`
  (immagini `g*`).

## 5. Una nuova marca di telecamere, o una porta

- Prefissi MAC: la marca va nella tabella `BRANDS` di `tools/VendorList.java` con codice `c`, poi si
  rigenera l'elenco (ricetta 13). I prefissi certi di Hikvision e Dahua stanno anche in
  `RadioRules.VENDORS` (servono alle reti Wi-Fi delle telecamere); aggiungi lì solo prefissi presi
  dall'elenco IEEE.
- Nome dichiarato: parole in `NetworkScanner.CAMERA_WORDS` o in `Names`. Mai parole che sono anche
  di uso comune (trappola "camera").
- Percorso RTSP consueto: `Rtsp.USUAL_PATHS`, solo se documentato dal produttore. È un suggerimento
  per la persona, l'app non lo prova da sé.
- Porta: `NetworkScanner.TCP_PORTS` (elenco delle porte sondate), poi il suo peso in
  `applyPortHints`: debole con `addCameraWeak` se la usa anche altro, forte con `addCamera` solo se
  la usano quasi soltanto le telecamere. Se porta video RTSP, anche `NetworkScanner.RTSP_PORTS`: lo
  scanner fa una domanda RTSP e solo la risposta conferma la telecamera. Poi
  `Gateway.SENSITIVE_TCP`, che deve restare allineato, perché la stessa porta aperta verso Internet
  vale un avviso. Infine l'elenco dei pesi in `docs/trappole.md`, se lo cambi.
- Collaudo: un caso in `test/ScannerTest.java` vicino a quelli simili (`testVideoPorts`,
  `testMacAndNames`), compreso un caso che **non** deve diventare telecamera.
- Controlli: motore, sagome.

## 6. Un nuovo tracker

1. Fonte: la documentazione pubblica del produttore o una specifica. Annotala nel commento.
2. Riconoscerlo: `RadioRules.classifyTracker` (servizio o dati del produttore). Il tipo si scrive in
   italiano; se non è un nome di prodotto, aggiungi la traduzione in `RadioRules.trackerType`.
3. Il suo identificativo di servizio va anche in `BleSession.TRACKER_SERVICES`: a schermo spento
   Android consegna solo gli annunci che passano quei filtri, e il controllo continuo non lo
   vedrebbe.
4. Farlo suonare: solo se il produttore offre il suono **a chi non è il proprietario** con un
   protocollo pubblico. Altrimenti `Chime.offer` deve dire di no con la ragione (`whyNot`), come per
   SmartTag, Tile, Chipolo. Ogni nuovo comando: fermati e chiedi.
5. Collaudo in `ScannerTest` (`testTrackerRules`, `testChime`).
6. Controlli: motore, sagome. Su un telefono non l'ha provato nessuno: dillo.

## 6b. Una nuova marca da comandare in rete

1. Fonte: la documentazione del produttore o una libreria aperta che la usa già. Annotala nel
   commento. Se si comanda solo dai server del produttore, o vuole una password, qui non si fa.
2. Basta una richiesta web per tasto, senza permesso? È una tabella in più in `WebRemote`: una
   domanda di sola lettura che la riconosce, una parola per ogni tasto, come si legge lo stato. Se no,
   una sottoclasse di `Dialect`: sopra `TvLine` se la connessione resta aperta, sopra `Line` se no,
   sopra `Climate` se è un climatizzatore.
3. `find` non fa comparire nulla sull'apparecchio, non cambia nulla e finisce entro tre secondi.
   `press` manda una cosa sola, una volta sola. Le regole per tutte sono nel Javadoc di `Dialect`.
4. Aggiungila a `Dialects.find` e a `COUNT`, dalla più precisa alla più generica: la pagina propone
   per prima la prima che risponde.
5. Collaudo contro un apparecchio finto, in `TvTest` o `HomeTest`: si riconosce, un tocco manda un
   comando solo, una risposta strana non fa danni, chi tace non blocca la pagina.
6. La marca nella tabella del capitolo «Telecomando» del manuale e nel `README`, nelle due lingue.
7. Controlli: motore, sagome, Controlli. Con un apparecchio vero non l'ha provata nessuno: dillo.

## 7. Una nuova classe del motore

1. Il Javadoc della classe dice che cosa fa e finisce con `Nessuna classe Android: tutto si collauda
   su un PC.` Nessun `import android`, nessun `Context`, nessun `R`; testi con `Lang`.
2. Non c'è un elenco da aggiornare: il collaudo compila ogni classe che contiene quella frase
   (`grep -l`), in Actions, in `docs/sviluppo.md` e al punto 4 di `AGENTS.md`. Aggiungila invece
   alla voce **senza Android** dell'elenco dei file in `docs/sviluppo.md`, con due parole su che
   cosa fa, e aggiorna i numeri scritti in lettere.
3. Un collaudo in `test/` (stesso stile: `check(nome, atteso, ottenuto)`, testi in italiano). Una
   suite nuova si chiama `NomeTest.java` e parte da sola; descrivila in `docs/collaudo.md`.
4. Controlli: motore, sagome, Controlli.

## 8. Un nuovo permesso

**Fermati e chiedi al proprietario.** Ogni permesso in più cambia ciò che la persona deve accettare.
Se dice sì:
1. `<uses-permission>` in `app/src/main/AndroidManifest.xml`.
2. Chiedilo nel momento in cui serve, con una spiegazione prima (modello: `LensActivity`,
   `requestPermissions(..., REQUEST_CAMERA)` e la chiave `asked_camera`), e gestisci il no: la
   funzione dice che cosa non può fare, l'app non si chiude.
3. Aggiungilo alla tabella «Permissions» del `README.md` e «Permessi» del `README.it.md`, una
   riga in ognuna: a che cosa serve e che cosa succede senza. `Controlli` vuole lo stesso numero
   di righe nelle due tabelle.
4. Controlli: sagome (la costante `Manifest.permission.X` deve esistere nelle sagome).

## 9. Un nuovo collaudo

1. Nella suite dell'area (`ScannerTest`, `RtspTest`, `OnvifTest`, `GatewayTest`, `RoomTest`,
   `GlintsTest`, `TrialTest`), in un metodo `testQualcosa()` chiamato da `main`.
2. Un nome che dice il comportamento («Porta 8000 da sola non è telecamera»), atteso e ottenuto
   con `check`. Pochi casi che proteggono un comportamento vero, compreso il caso che non deve
   scattare.
3. Prima di correggere un difetto scrivi il collaudo che lo mostra, e guardalo fallire.
4. Controlli: motore.

## 10. Correggere un difetto segnalato dal telefono

1. Fatti dire: modello e versione di Android, pagina, che cosa ha fatto, che cosa si aspettava,
   aspetto semplice o tecnico, una schermata. Per «Cerca un obiettivo», chiedi una prova registrata
   (ricetta 11).
2. Trova il percorso in `docs/mappa.md` e leggi la sezione dell'area in `docs/trappole.md`: spesso
   il comportamento strano è voluto (per esempio il Wi-Fi che si aggiorna ogni 30 s).
3. Riproducilo prima di correggerlo, e guarda la prova fallire: nel motore con un collaudo
   (ricetta 9); in una schermata con una prova del laboratorio che fa lo stesso gesto e controlla
   che cosa vede la persona (modello: `LensImmagini.prova`). Se dipende da come si comporta
   Android, cerca la causa nella documentazione ufficiale della API: non indovinare.
4. Trovata la causa, cerca con `grep` se lo stesso errore c'è altrove, e correggilo nel punto da cui
   passano tutti. Non aggiungere altro.
5. Attento ai rimedi che fanno danni: ridisegnare una pagina può cancellare ciò che la persona ha
   appena scritto o scelto (`renderTrial` crea ogni volta una prova nuova).
6. Commit che dice che cosa vedrà la persona, come quelli in `git log`
   («Riflessi: le luci accese non nascondono più un obiettivo»).
7. Nel messaggio al proprietario scrivi "provato solo su PC" e che cosa deve guardare sul telefono.

## 11. Rifare girare una prova registrata

Il telefono, in aspetto tecnico, con «Registra una prova» crea `prova-<n>.zip` (immagini grigie,
`prova.txt` con ciò che ha detto il motore e la risposta della persona; formato nel Javadoc di
`Trial`). Sul PC:
```
OUT=$(mktemp -d)
javac -d $OUT app/src/main/java/com/ciunix/sentinella/{Glints*,Trial}.java tools/ProvaRiflessi.java
java -cp $OUT ProvaRiflessi prova-3.zip
```
Stampa una riga per immagine con ciò che ha detto il telefono e ciò che dice il motore di adesso
(`telefono | motore`), poi "Alla fine: ..." e la risposta della persona («obiettivo sì/no/non so»);
scrive accanto allo zip due PNG, `-ultima` e `-differenza`. Se il motore di adesso e il telefono
non concordano sulla stessa prova, il motore è cambiato da quando è stata registrata.
Cambiando `Glints`, rifai girare tutte le prove che hai e confronta: un miglioramento su una non
deve peggiorare le altre.

## 12. Un APK di prova per il proprietario

Solo se il proprietario lo chiede. È firmato con la chiave del repository: serve solo al suo
telefono, mai ad altre persone.
1. In `app/build.gradle` aumenta `versionCode` di uno e cambia `versionName` (commit «Versione
   2.5», come `git log`). Non toccare `targetSdk` né le firme.
2. Push sul ramo di lavoro (mai su `main`, che è del proprietario). Ogni push avvia
   `.github/workflows/apk.yml`: controlli, collaudi del motore, `gradle assembleDebug`, artefatto
   `Sentinella-apk`, prova dell'APK pubblico con una chiave usa e getta.
3. Controlla su GitHub, scheda Actions, che l'esecuzione sia verde, poi di' al proprietario dove
   scaricare l'APK: l'artefatto si scarica solo da chi è entrato in GitHub. Si installa sopra la
   versione di prima perché la firma è sempre `app/sentinella.keystore`.

## 12b. Una versione pubblica, con un tag

**La decide e la fa sempre il proprietario**: lui solo ha la chiave privata, e una versione
pubblicata non si ritira dai telefoni di chi l'ha installata. Chi lavora sul codice prepara, il
proprietario mette il tag.
1. Una volta sola, prima della prima versione: `bash tools/chiave.sh` sul PC del proprietario, poi
   i due segreti su GitHub come dice lo script (`docs/sviluppo.md`, «Le due chiavi»).
2. `versionName` in `app/build.gradle` (con il trattino, per esempio `3.0-prova`, esce come
   pre-release) e `versionCode` più alto di ogni versione pubblicata. Se cambia che cosa sa fare
   l'app, aggiorna `.github/note-rilascio.md` nelle due lingue.
3. Il ramo è unito in `main` (le note rimandano al README di `main`) e l'ultima esecuzione di
   `apk.yml` è verde, compresa la prova dell'APK pubblico.
4. Il proprietario mette il tag sul commit e lo manda:
   `git tag v3.0-prova && git push origin v3.0-prova`. Il tag deve essere `v` + `versionName`.
5. `.github/workflows/release.yml` rifà controlli e collaudi, firma, controlla la firma
   (`tools/firma.sh`), crea la release con `Sentinella.apk`, `Sentinella.apk.sha256` e le note
   con le impronte. Se fallisce non pubblica nulla: leggi l'errore nella scheda Actions,
   correggi, cancella il tag (`git push origin :v3.0-prova`, `git tag -d v3.0-prova`) e rimettilo.
6. Guarda la pagina della release: file, impronte, pre-release se c'è il trattino.

## 13. Aggiornare l'elenco dei produttori

Serve scaricare un file da Internet: chiedi prima. Poi, come in `docs/sviluppo.md`:
```
curl -O https://raw.githubusercontent.com/systemd/systemd/main/hwdb.d/20-OUI.hwdb
java tools/VendorList.java 20-OUI.hwdb app/src/main/assets/vendors.txt
```
Controlla con `git diff --stat` che `vendors.txt` sia cambiato poco (circa 30 000 righe in tutto);
non mettere il file scaricato nel repository. Poi: motore (`ScannerTest` prova alcuni prefissi).
