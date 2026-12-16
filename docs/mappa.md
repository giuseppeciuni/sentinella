# Mappa del codice

Tutto il codice sta in `app/src/main/java/com/ciunix/sentinella/`, 64 classi in un solo pacchetto.
Le classi segnate **M** sono del motore: niente Android, si compilano con `javac` e si collaudano
con `test/*.java`. Le altre sono "colla" Android. Per ogni classe: che cosa fa, e chi la usa. Le
risorse: `res/values*/strings.xml` (testi), `res/drawable/` (78 icone vettoriali, `ic_*`),
`assets/vendors.txt` (produttori per prefisso MAC, generato da `tools/VendorList.java`).

## Classi per area

Rete ed esito
- `NetworkScanner` **M**: scandisce la rete locale (ARP e `ip neigh`, ping, porte TCP, mDNS, SSDP,
  NetBIOS, WS-Discovery...) e classifica ogni `Device`. Lo usa `Inspector`; i suoi tipi sono usati
  quasi ovunque.
- `Names` **M**: tipo di apparecchio dal nome dichiarato. Da `NetworkScanner`, `RadioRules`.
- `Vendors` **M**: produttore dal MAC, legge `vendors.txt`. Da `Inspector`, `NetworkScanner`.
- `Symbol` **M**: il simbolo di ogni cosa trovata e il suo significato; il disegno lo fa `Ui`.
- `Verdict` **M**: unisce rete, router, Wi-Fi e Bluetooth in un esito (`Level`: ALERT, WARN,
  INCOMPLETE, CLEAR). Da `Inspector`; letto da `MainActivity`, `DevicePages`, `GuardService`,
  `RoomCheck`.
- `Advice` **M**: i passi «Che cosa fare» per ogni tipo di scoperta. Da `Verdict`, `MainActivity`,
  `LensActivity`, `RoomCheck`.
- `Times` **M**: date e durate "come le direbbe una persona".
- `Lang` **M**: enum `IT`/`EN` con `pick(it, en)`, per i testi del motore.
- `Inspector`: colla fra motore e Android. Avvia i controlli (`startCheck` dalla schermata, `check`
  dal servizio), trova il Wi-Fi, legge le reti vicine, conserva censimento, apparecchi conosciuti,
  registro dei tracker, ultimo esito. Fornisce `wifiLink()` (un `Link` legato al Wi-Fi) e
  `preferences()`. Da quasi tutte le classi Android.

Censimento
- `Census` **M**: per ogni rete chi c'era, quando è entrato e uscito, chi è conosciuto. Da
  `Inspector` (scrive), `DevicePages`, `GuardService`, `MainActivity`, `CameraActivity`,
  `RoomCheck`.
- `DevicePages`: elenco dei dispositivi, chi va e chi viene, scheda con storico, «Lo conosco». Da
  `MainActivity`.
- `StripView`: la barra di una giornata di un dispositivo. Da `DevicePages`.

Controllo continuo
- `GuardService`: servizio in primo piano con notifica fissa; giri ogni 5 minuti, controllo a ogni
  nuova rete, notifiche di sospetto e di dispositivi nuovi. Contiene `TickReceiver` (la sveglia) e
  `BootReceiver` (riavvio, aggiornamento). Acceso da `MainActivity` (pagina «Controllo continuo»).

Router
- `Gateway` **M**: SSDP e UPnP IGD in sola lettura; dà un `Report` con esito, aperture,
  raggiungibilità e firewall IPv6. Da `Inspector.askRouter`; mostrato da `MainActivity` e
  `DevicePages`.
- `Xml` **M**: lettore XML minimo e tollerante, senza DTD né entità. Da `Gateway`, `Onvif`.

Radio e tracker
- `RadioRules` **M**: regole per reti Wi-Fi sospette, tracker e apparecchi Bluetooth; `TrackerLog`
  (avvistamenti per capire se un tracker segue la persona).
- `BleSession`: una ricerca Bluetooth LE, per un controllo (`start`) o dal vivo (`startLive`). Da
  `Inspector`, `LiveSignals`.
- `Chime` **M**: le regole per far suonare un tracker (funzioni, comandi, lettura della risposta).
- `Ringer`: il collegamento GATT che esegue `Chime`, su un suo thread. Da `RingPanel`;
  `GuardService` ne guarda `isBusy()`.
- `RingPanel`: il riquadro «Fallo suonare». Da `DevicePages` (scheda tracker) e `SignalPages`.

Segnali dal vivo
- `LiveSignals`: ascolto continuo di Wi-Fi e Bluetooth. Da `SignalPages`.
- `Waves` **M**: conti del grafico a onde. `WaveView`: lo disegna. Da `MainActivity`, `SignalPages`.
- `Finder` **M**: logica della ricerca a piedi (`Scans`, `Steps`, livello, andamento, direzione).
- `FinderView`: i grafici della ricerca a piedi. `Motion`: cammina o è fermo (accelerometro).
  `Compass`: dove guarda il telefono. Tutti da `SignalPages`.
- `SignalPages`: pagine «Onde», «Trova un segnale», «Tracker». Da `MainActivity`.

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
- `LensActivity`: le pagine (ricerca, sguardo da vicino, foto, prova). Da `MainActivity.openLens`
  (`startActivityForResult`, `REQUEST_LENS`).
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
- `RoomCheck` **M**: punti, risposte, note, foto, scoperte del telefono, testo del resoconto,
  formato del file. `RoomStore`: cartelle e file dei controlli.
- `RoomPages`: le pagine del controllo, da `MainActivity` (`PAGE_ROOM`). `RoomParts`: pezzi grafici
  comuni. `ReportPage`: il resoconto di un controllo chiuso.
- `Report`: prepara il PDF in un suo thread. `Pdf` **M**: scrive il PDF. `ReportProvider`: consegna
  PDF, foto e prove all'app scelta per condividere.

Schermate e servizi comuni
- `MainActivity`: barra, menu laterale, pagine iniziale, «Controllo continuo», «Guida»,
  «Impostazioni»; delega a `DevicePages`, `SignalPages`, `RoomPages`.
- `Ui`: colori, testi, pulsanti, icone. `Locales`: lingua scelta. `Beeper`: i suoni.
- `AdminActivity`: pagina web di un apparecchio, nel processo `:pagina`. Da `DevicePages`.

## Thread

| Nome | Di chi | Che cosa |
|---|---|---|
| `sentinella-check` | `Inspector.startCheck` | controllo avviato a mano |
| `sentinella-guard` | `GuardService` | giri e controllo a ogni rete |
| `sentinella-presence` | `Inspector` | «Risponde ancora?» |
| pool del `NetworkScanner`, `sentinella-udp` | `NetworkScanner` | sonde in parallelo, ascolto UDP |
| `sentinella-ring` | `Ringer` | collegamento a un tracker |
| `sentinella-live` | `LiveSignals` | ricerche Wi-Fi dal vivo |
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
tracker. Le risposte ad Activity e pagine tornano sempre sul thread grafico (`Handler` del main
looper).

## Che cosa si salva, dove, in che formato

Tutto nella memoria privata dell'app; `allowBackup="false"`. Nulla va nella galleria.

| Che cosa | Dove | Formato |
|---|---|---|
| Censimento | `files/censimento.txt` | testo, scritto con `AtomicFile` |
| Preferenze | `shared_prefs/sentinella.xml` | `Inspector.preferences(ctx)` |
| Flussi video | preferenze, chiave `stream:<chiave apparecchio>` | `2\|b64(url)\|b64(utente)\|password\|b64(ip)` |
| Controlli guidati | `files/stanze/<inizio ms>/controllo.txt` più le foto | testo |
| Foto senza controllo | `files/stanze/sciolte/` | JPEG |
| Resoconti | `cache/resoconti/<inizio>/Sentinella-<Luogo>-aaaa-MM-gg.pdf` | PDF; bozza `.parte` |
| Prove | `cache/prove/prova-*.zip` | ZIP con `prova.txt` e immagini (vedi `Trial`) |

Testi su righe (censimento e controlli): ogni riga comincia con una lettera di tipo, i campi sono
separati da `|`; `\\` vale `\`, `\p` vale `|`, `\n` va a capo. Una riga che non si legge si salta.
- Censimento (`Census.serialize`/`parse`): `K` apparecchio conosciuto; `N` rete; `W` periodo
  controllato; `M` MAC condiviso; `D` dispositivo; `S` periodo in rete di quel dispositivo; `E` dati
  in più del dispositivo. Limiti: 30 reti, 400 dispositivi per rete, 80 periodi, 60 giorni.
- Controllo guidato (`RoomCheck.serialize`/`parse`): `C` testa (fine, punto, punto delle foto,
  attesa, fuso orario); `L` luogo; `S` punto con risposta, ora e nota; `P` foto del punto; `F` ciò
  che ha trovato il telefono; `G` cosa non ha potuto guardare; `X` sospetto; `D` indizio del
  sospetto.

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

## Dal tocco alla notifica

Controllo a mano:
1. `MainActivity` (pulsante sulla pagina iniziale) chiama `Inspector.startCheck(this, mode)`.
2. Thread `sentinella-check` → `runCheck` (con `SCAN_LOCK`) → `doCheck`: Bluetooth acceso
   (`BleSession.start`), Wi-Fi trovato, `NetworkScanner` con il processo legato al Wi-Fi, controllo
   che la rete non sia cambiata, `recordCensus`, router (`askRouter`, solo `MODE_FULL`), reti
   vicine, Bluetooth per 10 s, registro dei tracker, `Verdict.build`.
3. `notifyFinished` passa l'`Outcome` al thread grafico → `MainActivity.onFinished` → `render()`; se
   c'è qualcosa, `beeper.found()`.

Controllo continuo:
1. `AlarmManager` → `TickReceiver.onReceive` → `GuardService.tick()` (wake lock) → `patrol()` sul
   thread del servizio. Oppure una rete nuova: `NetworkCallback` → `checkNetwork`.
2. `patrol` sceglie `MODE_FULL` (ogni 3 ore per rete) o `MODE_QUICK`; senza Wi-Fi solo tracker ogni
   15 minuti. Chiama `Inspector.check(this, mode, true)`, lo stesso `runCheck`.
3. `report(outcome)`: `verdict.alertTitle()` → notifica sul canale degli avvisi, una volta per firma
   e rete (ripetuta dopo 12 ore); `reportNew`: notifica dei dispositivi nuovi, se chiesta.
4. Toccare la notifica apre `MainActivity`.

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
