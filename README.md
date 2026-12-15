# Sentinella

App Android che controlla il posto in cui ti trovi e ti dice se ha trovato apparecchi che
possono violare la tua riservatezza. Tutto resta sul telefono: nessun account, nessuna
statistica, nessun server esterno. Le uniche connessioni sono le sonde verso i dispositivi
della rete Wi-Fi a cui sei collegato.

Stato: il motore di rilevamento è collaudato su PC (vedi "Collaudo"). L'APK **non è ancora
stato compilato né provato su un telefono**.

## Che cosa rileva

| Dove | Che cosa | Come |
|---|---|---|
| Rete Wi-Fi | Telecamere IP, registratori NVR/DVR, videocitofoni | ONVIF (WS-Discovery), RTSP, porte Dahua 37777 / XMeye 34567 / Hikvision 8000 / Reolink 9000, intestazioni e titoli delle pagine web, certificato HTTPS, UPnP, mDNS, prefissi MAC dei produttori |
| Rete Wi-Fi | Mini telecamere spia P2P | protocollo PPPP/CS2 (UDP 32108), in broadcast e a ogni indirizzo |
| Rete Wi-Fi | Apparecchi con microfono: altoparlanti smart, assistenti vocali, smart TV, Chromecast, baby monitor | Google Cast, Sonos, AirPlay, Amazon, UPnP MediaRenderer, nomi dichiarati |
| Rete Wi-Fi | Dispositivi smart di tipo non chiaro (Tuya, HomeKit, ESP) | porta 6668, mDNS, nomi |
| Rete Wi-Fi | Apparecchi comandabili a distanza | Telnet, VNC, desktop remoto |
| Rete Wi-Fi | Possibile intercettazione del traffico | più indirizzi con lo stesso MAC del router |
| Rete Wi-Fi | Rete senza cifratura; rete "gemella" con lo stesso nome ma senza protezione | elenco delle reti |
| Nei paraggi | Reti Wi-Fi create da telecamere | nome della rete, produttore del punto di accesso |
| Bluetooth | AirTag e accessori Dov'è, AirPods, Google Find Hub, tracker DULT, Samsung SmartTag, Tile, Chipolo, Pebblebee | annunci Bluetooth LE |
| Bluetooth | Dispositivi con nome tipico di telecamere | nome annunciato |

Ogni dispositivo della rete finisce in elenco. Quelli di cui non si capisce nulla sono
mostrati come **non identificati**, non come innocui. Ogni segnalazione elenca gli indizi;
una sola porta aperta dà "da verificare", non "telecamera".

L'app legge solo ciò che i dispositivi dichiarano da soli. Non prova password e non accede
a nessun apparecchio.

## Che cosa NON può rilevare

L'esito migliore è "nessun sospetto trovato". Non significa che il posto sia sicuro.

- Telecamere e registratori spenti, o che registrano su scheda di memoria senza rete.
- Apparecchi collegati con una SIM, a un'altra rete Wi-Fi o a una VLAN separata.
- Dispositivi su reti che isolano i client (frequente in alberghi e locali): l'app lo
  dichiara come "controllo incompleto".
- Microfoni e registratori senza radio.
- Tracker vicini al proprietario nel tempo: cambiano indirizzo ogni 15 minuti circa. Si può
  seguire solo un tracker lontano dal proprietario, per circa 24 ore.
- Reti molto grandi (più di 1022 indirizzi): viene controllato solo il blocco del telefono.
- Con una VPN in modalità "blocca le connessioni senza VPN" la scansione può fallire.

Per questo nell'app c'è sempre la guida al controllo a vista della stanza.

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

Il flusso esegue prima il collaudo del motore, poi `gradle assembleDebug`.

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
| Bluetooth | Ascoltare gli annunci dei tracker. |
| Wi-Fi e rete | Conoscere la rete attuale ed elencare quelle nei paraggi. |
| Internet | Aprire connessioni verso i dispositivi della rete locale. Nessun server esterno. |
| Notifiche | Avvisarti quando la protezione automatica trova qualcosa. |
| Servizio in primo piano, avvio al riavvio, wake lock | Protezione automatica. |

## Protezione automatica

Si attiva dall'app. Un servizio controlla ogni rete Wi-Fi a cui il telefono si collega
(anche senza Internet), non ripete il controllo della stessa rete per 30 minuti, scarta i
risultati se la rete cambia a metà, e ogni 15 minuti circa cerca i tracker. Riparte dopo il
riavvio. Alcuni telefoni chiudono le app in background: in quel caso escludi Sentinella
dal risparmio energetico.

## Scelte tecniche da conoscere

- **targetSdk 29, voluto.** Da 30 Android impedisce di leggere gli indirizzi MAC dei
  vicini (`ip neigh`). Conseguenze: l'app non può andare sul Play Store e va installata a
  mano. Se nemmeno così i MAC sono leggibili, l'app lo dichiara e prosegue senza.
- Solo framework Android e JDK: niente AndroidX, niente Kotlin, niente layout XML.
- Sei file sorgente. Tre senza Android (`RadioRules`, `NetworkScanner`, `Verdict`),
  collaudabili su PC; tre di collegamento ad Android (`Inspector`, `GuardService`,
  `MainActivity`).

## Collaudo

Serve solo un JDK (11 o successivo):

```
SRC=app/src/main/java/com/ciunix/sentinella
javac --release 11 -Xlint:all -encoding UTF-8 -d /tmp/out \
  $SRC/RadioRules.java $SRC/NetworkScanner.java $SRC/Verdict.java test/ScannerTest.java
java -cp /tmp/out com.ciunix.sentinella.ScannerTest
```

Il collaudo avvia dispositivi finti su 127.0.0.x (server TCP e UDP) e verifica che vengano
trovati e classificati; controlla poi regole Wi-Fi e Bluetooth, falsi allarmi (per esempio
"Hotel Camera 101"), annullamento e reti grandi. Senza privilegi di amministratore salta i
due controlli sulle porte 23 e 554.

`test/stubs` contiene sagome minime delle classi Android: servono solo a far controllare a
`javac` sintassi e tipi dei tre file Android, senza SDK. Non entrano nell'APK.

```
javac --release 11 -Xlint:all -encoding UTF-8 -d /tmp/outa \
  $(find test/stubs -name '*.java') app/src/main/java/com/ciunix/sentinella/*.java
```
