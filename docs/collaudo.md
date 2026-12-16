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

`ScannerTest` apre porte su 127.0.0.x: le due prove sulle porte 23 e 554 si saltano senza
privilegi di amministratore ("SALTATO ..."), ed è normale. Se una porta è già occupata sul PC
alcune prove possono fallire: guarda il messaggio prima di toccare il codice.

## Che cosa non prova niente

Nessun collaudo ha un telefono. Restano da provare sul telefono, e lo si dice sempre:
- fotocamera e torcia (`Lens*`): tempi, modelli, chiusure, permessi;
- Bluetooth: ricerca, collegamento e suono dei tracker (`BleSession`, `Ringer`);
- Wi-Fi vero: limiti delle ricerche, `bindProcessToNetwork`, reti che isolano i client;
- `GuardService` a schermo spento, sveglie, riavvio;
- decodifica video (`MediaCodec`) e audio;
- router veri per «Aperto verso Internet»;
- aspetto delle pagine su schermi e caratteri diversi (il laboratorio aiuta, non sostituisce).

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
  lancia tutto (80 prove, 3-5 minuti); `gradle -p lab test --tests '*.OgniPagina'` una classe sola,
  quella che apre ogni pagina nei due aspetti: è la prima da lanciare dopo un cambiamento alle
  schermate. Le immagini finiscono in `lab/build/schermate/`: aprile e guardale, una prova verde non
  dice se un testo esce dallo schermo. I limiti sono in `lab/LEGGIMI.md`.

  | Hai toccato | Classe del laboratorio | Immagini |
  |---|---|---|
  | qualunque pagina: si apre nei due aspetti? | `OgniPagina` | |
  | pagina iniziale, dispositivi, onde, menu, impostazioni, guida; inglese; schermo stretto | `Schermate` | `01` - `38` |
  | controllo continuo e avviso dei dispositivi nuovi | `AvvisoLab` | `a`, `b`, `c` |
  | «Trova un segnale»: avvicinati | `Segnali` | `s1` - `s9` |
  | «Trova un segnale»: da che parte | `Direzione` | `d` |
  | video di una telecamera propria: pagine | `VideoTelecamera` | `50` - `59` |
  | video: avvio, errori, chiusura | `LettoreVideo` | |
  | aperto verso Internet | `PortsShots` | `p` |
  | far suonare un tracker | `RingLab` | |
  | controllo guidato, resoconto, PDF | `Room` | `60` - `64` |
  | suoni | `SoundShots` | `s01` - `s04` |
  | «Cerca un obiettivo»: pagine | `LensShots` | `l` |
  | «Cerca un obiettivo»: immagini salvate, prove registrate | `LensImmagini` | `i` |
  | «Cerca un obiettivo»: ordine con cui si apre e chiude la fotocamera | `LensLife` | |

  Una pagina nuova, o un gesto nuovo, vuole una prova nella classe della sua area: fa il gesto e
  controlla che cosa vede la persona.
- GitHub Actions, a ogni push: prima `Controlli`, poi i collaudi del motore, poi l'APK. A parte, il
  job `schermate` lancia il laboratorio: se fallisce si vede, ma l'APK esce lo stesso.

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
