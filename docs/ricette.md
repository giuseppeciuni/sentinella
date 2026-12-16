# Ricette

Passi per i lavori più comuni. Ogni ricetta finisce con i controlli del punto 4 di `AGENTS.md`;
qui si dice solo quali. "Motore" = la prima serie di comandi, "sagome" = la seconda,
"Controlli" = `java tools/Controlli.java` (sempre, prima del commit, anche dove non è ripetuto),
"schermate" = `gradle -p lab test --tests '*.Classe'`, poi aprire le immagini e guardarle.

Se la novità la vede la persona, aggiungila anche al `README.md`, nella sezione di quella funzione:
è l'unica descrizione completa dell'app.

## 1. Cambiare o aggiungere un testo

1. Trova la chiave: `grep -n 'testo che vedi' app/src/main/res/values/strings.xml`.
2. Cambia la stessa chiave in `values/strings.xml` e in `values-en/strings.xml`. Una chiave nuova va
   nella sezione giusta (i commenti `<!-- Suoni -->`, `<!-- Impostazioni -->`...), **alla stessa
   posizione nei due file**: sono allineati riga per riga.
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

Modello da copiare: i suoni (`Beeper.isOn`/`setOn`, `MainActivity.addSoundSettings`).
1. Nella classe che userà l'impostazione: una costante `private static final String KEY_... =
   "nome_chiave";` e due metodi statici che leggono e scrivono con
   `Inspector.preferences(context)`, con il valore predefinito scritto lì una volta sola. Il nome
   della chiave non deve esistere già (tabella in `docs/mappa.md`).
2. In `MainActivity.renderSettings()` aggiungi una sezione: `addHeading(...)`, poi
   `ui.segments(icone o null, nomi, scelto, false, new Ui.Choice() { ... })`, poi la nota con
   `ui.label(testo, 15, Ui.SOFT, false)`. Nell'`onChosen` salva. La voce toccata si accende da sé;
   chiama anche `render()` se altro nella pagina cambia con la scelta.
3. Testi nuovi (titolo, scelte, nota) nella sezione `<!-- Impostazioni -->` o in quella dell'area,
   nelle due lingue, più `R.java` delle sagome (ricetta 1).
4. Usa l'impostazione dove serve, leggendola ogni volta (non in un campo statico: `AdminActivity` e
   `GuardService` possono leggerla da un altro momento o processo).
5. Una riga per la chiave nuova nella tabella delle preferenze di `docs/mappa.md`.
6. Controlli: sagome, Controlli, schermate: `gradle -p lab test --tests '*.Schermate.settings'`
   disegna `lab/build/schermate/19-impostazioni.png`.

## 3. Aggiungere una pagina al menu

1. In `MainActivity`: `static final String PAGE_XXX = "xxx";` accanto agli altri.
2. `grep -n PAGE_GUIDE MainActivity.java` e ripeti per la nuova pagina ogni posto in cui compare: la
   voce in `renderDrawer()` (`addDrawerItem(list, R.drawable.ic_..., getString(R.string.menu_xxx),
   "", PAGE_XXX)`), il ramo in `render()`, il metodo `renderXxx()` che costruisce la pagina con
   `ui`.
3. Il metodo `renderXxx()` può essere chiamato in ogni momento e più volte (`render()` ridisegna
   tutto): non avviare lavori lì dentro senza controllare che non siano già partiti.
4. Una pagina lunga o con stato proprio va in una classe a parte, come `DevicePages` e
   `SignalPages` (costruttore con `MainActivity host, Ui ui`).
5. Icona: un `VectorDrawable` in `res/drawable/ic_xxx.xml`, copiando la forma di uno esistente; poi
   `R.java` delle sagome, classe `drawable`.
6. Testo del menu `menu_xxx` nella sezione `<!-- Menu laterale -->`, due lingue.
7. Controlli: sagome, Controlli, schermate del laboratorio.

## 4. Una nuova marca di telecamere, o una porta

- Prefissi MAC: la marca va nella tabella `BRANDS` di `tools/VendorList.java` con codice `c`, poi si
  rigenera l'elenco (ricetta 12). I prefissi certi di Hikvision e Dahua stanno anche in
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

## 5. Un nuovo tracker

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

## 6. Una nuova classe del motore

1. Il Javadoc della classe dice che cosa fa e finisce con `Nessuna classe Android: tutto si collauda
   su un PC.` Nessun `import android`, nessun `Context`, nessun `R`; testi con `Lang`.
2. Aggiungila all'elenco `javac` in tre posti identici: `.github/workflows/apk.yml`, `README.md`
   (sezione «Collaudo»), `AGENTS.md` (punto 4). Altrimenti Actions non la collauda.
3. Un collaudo in `test/` (stesso stile: `check(nome, atteso, ottenuto)`, testi in italiano), e se è
   una suite nuova aggiungi la riga `java -cp ... NomeTest` negli stessi tre posti.
4. Controlli: motore, sagome, Controlli.

## 7. Un nuovo permesso

**Fermati e chiedi al proprietario.** Ogni permesso in più cambia ciò che la persona deve accettare.
Se dice sì:
1. `<uses-permission>` in `app/src/main/AndroidManifest.xml`.
2. Chiedilo nel momento in cui serve, con una spiegazione prima (modello: `LensActivity`,
   `requestPermissions(..., REQUEST_CAMERA)` e la chiave `asked_camera`), e gestisci il no: la
   funzione dice che cosa non può fare, l'app non si chiude.
3. Aggiungilo alla sezione «Permessi» del `README.md`, nelle due righe: a che cosa serve e che cosa
   succede senza.
4. Controlli: sagome (la costante `Manifest.permission.X` deve esistere nelle sagome).

## 8. Un nuovo collaudo

1. Nella suite dell'area (`ScannerTest`, `RtspTest`, `OnvifTest`, `GatewayTest`, `RoomTest`,
   `GlintsTest`, `TrialTest`), in un metodo `testQualcosa()` chiamato da `main`.
2. Un nome che dice il comportamento («Porta 8000 da sola non è telecamera»), atteso e ottenuto
   con `check`. Pochi casi che proteggono un comportamento vero, compreso il caso che non deve
   scattare.
3. Prima di correggere un difetto scrivi il collaudo che lo mostra, e guardalo fallire.
4. Controlli: motore.

## 9. Correggere un difetto segnalato dal telefono

1. Fatti dire: modello e versione di Android, pagina, che cosa ha fatto, che cosa si aspettava,
   aspetto semplice o tecnico, una schermata. Per «Cerca un obiettivo», chiedi una prova registrata
   (ricetta 10).
2. Trova il percorso in `docs/mappa.md` e leggi la sezione dell'area in `docs/trappole.md`: spesso
   il comportamento strano è voluto (per esempio il Wi-Fi che si aggiorna ogni 30 s).
3. Riproducilo prima di correggerlo, e guarda la prova fallire: nel motore con un collaudo
   (ricetta 8); in una schermata con una prova del laboratorio che fa lo stesso gesto e controlla
   che cosa vede la persona (modello: `LensImmagini.prova`). Se dipende da come si comporta
   Android, cerca la causa nella documentazione ufficiale della API: non indovinare.
4. Trovata la causa, cerca con `grep` se lo stesso errore c'è altrove, e correggilo nel punto da cui
   passano tutti. Non aggiungere altro.
5. Attento ai rimedi che fanno danni: ridisegnare una pagina può cancellare ciò che la persona ha
   appena scritto o scelto (`renderTrial` crea ogni volta una prova nuova).
6. Commit che dice che cosa vedrà la persona, come quelli in `git log`
   («Riflessi: le luci accese non nascondono più un obiettivo»).
7. Nel messaggio al proprietario scrivi "provato solo su PC" e che cosa deve guardare sul telefono.

## 10. Rifare girare una prova registrata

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

## 11. Pubblicare un APK

Solo se il proprietario lo chiede.
1. In `app/build.gradle` aumenta `versionCode` di uno e cambia `versionName` (commit «Versione
   2.5», come `git log`). Non toccare `targetSdk` né la firma.
2. Push sul ramo `funzioni-nuove` (mai su `main`, che è del proprietario). Ogni push avvia
   `.github/workflows/apk.yml`: collaudi del motore, `gradle assembleDebug`, artefatto
   `Sentinella-apk`.
3. Controlla su GitHub, scheda Actions, che l'esecuzione sia verde, poi di' al proprietario dove
   scaricare l'APK. Si installa sopra la versione di prima perché la
   firma è sempre `app/sentinella.keystore`.

## 12. Aggiornare l'elenco dei produttori

Serve scaricare un file da Internet: chiedi prima. Poi, come nella sezione del `README.md`:
```
curl -O https://raw.githubusercontent.com/systemd/systemd/main/hwdb.d/20-OUI.hwdb
java tools/VendorList.java 20-OUI.hwdb app/src/main/assets/vendors.txt
```
Controlla con `git diff --stat` che `vendors.txt` sia cambiato poco (circa 30 000 righe in tutto);
non mettere il file scaricato nel repository. Poi: motore (`ScannerTest` prova alcuni prefissi).
