[English](README.md) · **Italiano**

# Sentinella

Sentinella è un'app Android per chi dorme in un posto che non è il suo: una casa vacanze, una
camera d'albergo, una stanza in affitto. Aiuta a cercare telecamere, microfoni e tracker nascosti,
e dice in parole semplici che cosa ha trovato e che cosa non ha potuto controllare.

**Di fretta?** [Installala](#installazione) · [Se trovi qualcosa](#se-trovi-qualcosa) ·
[Il primo controllo in cinque minuti](#il-primo-controllo-in-cinque-minuti) ·
[Che cosa non sa fare](#che-cosa-non-sa-fare) · [Manuale](docs/it/manuale.md) ·
[Guida](docs/it/guida.md)

| Controllo | Wi-Fi | Localizza | Guida |
|---|---|---|---|
| <img src="docs/immagini/it-controllo.png" width="190" alt="Sezione Controllo: un avviso che è stato trovato qualcosa di sospetto, un radar piccolo e il numero delle cose da guardare nella sezione Wi-Fi"> | <img src="docs/immagini/it-wifi.png" width="190" alt="Sezione Wi-Fi: un radar con i dispositivi della rete, una telecamera segnata in rosso sul bordo e il pulsante Localizza"> | <img src="docs/immagini/it-localizza.png" width="190" alt="Pagina Localizza: un radar grande con una freccia che indica da dove arriva più forte il segnale di una telecamera"> | <img src="docs/immagini/it-guida.png" width="190" alt="Sezione Guida: l'elenco dei capitoli, con Se trovi qualcosa in cima in rosso"> |

<sub>Schermate disegnate su un computer con dispositivi e nomi inventati, non prese da un telefono
vero.</sub>

## Che cosa fa

L'app guarda la rete Wi-Fi a cui è collegato il telefono, il suo router, le reti Wi-Fi e i segnali
Bluetooth nei paraggi; con torcia e fotocamera aiuta a cercare il riflesso di un obiettivo;
accompagna un controllo della stanza punto per punto e ne fa un resoconto in PDF. E gli apparecchi
tuoi, dalla TV al climatizzatore, li può comandare come un telecomando. Due aspetti,
**Semplice** (icone grandi, poche parole) e **Tecnica** (indirizzi, porte, potenza del segnale,
canali), e due lingue, italiano e inglese. Una barra laterale porta alle sezioni; un numero
sull'icona dice quante cose ci sono da guardare.

| Sezione | Che cosa ci trovi |
|---|---|
| **Controllo** | L'esito in parole semplici, un radar piccolo, una scheda per ogni sezione, ciò che non è stato possibile controllare e come rimediare, lo storico dei Bluetooth e dei tracker sentiti negli ultimi sette giorni, rete per rete, con in cima i tracker sentiti in due reti, le posizioni in cui il telefono ha sentito ogni cosa (50 per volta, prima chi ti segue), il controllo continuo. |
| **Wi-Fi** | *In rete*: ogni dispositivo della rete, prima i sospetti, con nome, produttore e indizi; «Lo conosco»; ciò che il router lascia «Aperto verso Internet». *Reti vicine*: le reti intorno, sul radar o come onde. *Movimenti*: chi entra ed esce dalla rete. |
| **Bluetooth** | Gli apparecchi che si annunciano via Bluetooth e non sono tracker. Prima quelli da guardare: un nome da telecamera, o il codice di un produttore di telecamere. |
| **Tracker** | «Cerca tracker adesso», in cima i tracker che potrebbero seguirti (sentiti in reti Wi-Fi diverse, o a più di 1,5 km di distanza per il GPS), «Sono in un altro posto», «Fallo suonare» per quelli che lo permettono e, con la sua chiave, per il tuo Tile, «Leggi con l'NFC» per un tracker trovato. |
| **Stanza** | «Cerca un obiettivo» con torcia e fotocamera, il controllo guidato in dieci punti con il suo PDF, «Guarda da vicino», un radar di ciò che trasmette abbastanza forte da essere in questa stanza. |
| **Guida** | Undici capitoli, primo «Se trovi qualcosa». Il **?** in alto in ogni pagina apre il capitolo di quella pagina. |
| **Localizza** | Da ogni riga: un radar grande per una cosa sola, per arrivarci; «Da che parte?» per trovare la direzione girandosi; per i dispositivi che il telefono non sente, una ricerca staccando una spina alla volta. |
| **Ogni scheda** | Tocca qualunque riga (dispositivo della rete, apparecchio Bluetooth, rete, tracker) per la sua scheda: che cos'è, «Localizza», che cosa fare. «Informazioni tecniche» dà sempre ogni particolare al livello esperto, con «Copia tutto». Per i dispositivi della rete, «Ping» (se risponde e in quanto; con un beep che aiuta a trovare la sua spina), «Porte e protocolli» (quali porte sono aperte e che cosa ci parla) e «Percorso» (la strada dal telefono fino a lui, solo dentro la rete locale); «Sospendi Internet» e «Blocca dal router», che fa il router con la sua password, con i passi da seguire; «Togli dall'elenco» per chi se n'è andato. Per un apparecchio Bluetooth che non è un tracker, «Accoppia», con la finestra di Android, dopo un avviso, e «Disaccoppia». |
| **Telecomando** | Dalla scheda di un apparecchio tuo. Nella rete di casa: TV Samsung, LG, Philips, TCL e con Android, Chromecast, Roku, stereo Yamaha, Bose, Denon e con DLNA, climatizzatori Daikin, con il modulo Gree o con ECHONET Lite, interruttori Shelly e Tasmota. Via Bluetooth, per gli apparecchi accoppiati: i comandi standard e i pulsanti che ti fai tu, con i codici del produttore. Mai attraverso i server di un produttore: quasi tutti gli altri climatizzatori si comandano solo dalla loro app. |
| **Impostazioni** | Semplice o Tecnica, lingua, suoni, notifiche, il controllo continuo, il numero di versione. |

Ogni funzione nei particolari è nel [manuale](docs/it/manuale.md).

## Che cosa non sa fare

L'esito migliore è «Nessun sospetto trovato». Non vuol dire mai che il posto sia sicuro.

- Telecamere e registratori **spenti**, o che registrano su **scheda di memoria**, in rete non
  compaiono. «Cerca un obiettivo» può trovarne il riflesso, ma non sempre, e può non vedere gli
  obiettivi più piccoli, quelli coperti o dietro un vetro scuro. Ogni riflesso è da controllare,
  non è una telecamera.
- Gli apparecchi con una **SIM**, su un'altra rete Wi-Fi o su una parte separata della rete restano
  invisibili. Molti alberghi isolano gli ospiti fra loro: l'esito allora dice «controllo
  incompleto».
- **Microfoni e registratori senza radio** non trasmettono nulla: nessuna app può trovarli.
- Il radar dice **quanto è vicino** un segnale, mai in metri, e non da che parte arriva.
- I tracker vicini al proprietario cambiano identità ogni 15 minuti circa; alcuni li può far
  suonare solo il proprietario.
- Vede ciò che succede mentre controlla. Il controllo continuo riempie i buchi, non tutti.

Per questo l'app chiede sempre di guardare anche la stanza. L'elenco intero è nel manuale e nel
capitolo della guida [Che cosa non vedo](docs/it/guida.md#che-cosa-non-vedo).

## Installazione

Sentinella non è sul Play Store: il file lo installi tu. Il motivo è negli
[avvisi che puoi vedere](#avvisi-che-puoi-vedere).

### Che cosa serve

- Un telefono con **Android 8 o successivo**. Circa 1 MB di spazio. Nessun account.
- Perché funzioni tutto: Wi-Fi, Bluetooth, posizione del telefono accesa; una fotocamera con la
  torcia per «Cerca un obiettivo».

### Passi

1. Sul telefono apri la **[pagina dei rilasci](https://github.com/giuseppeciuni/sentinella/releases)**
   («Releases»). La versione più recente sta in cima; finché è una prova può essere segnata
   «Pre-release».
2. Sotto **Assets** tocca **`Sentinella.apk`** per scaricarlo. Non serve un account GitHub.
   (I file della scheda *Actions* li vede solo chi ha fatto l'accesso a GitHub: gli altri trovano
   una pagina 404. Usa i rilasci.)
3. Apri il file scaricato, dalla notifica del browser o da *Download*.
4. Se Android dice che il browser o il gestore dei file non può installare app, tocca
   **Impostazioni**, accendi **Installa app sconosciute** per quell'app e torna indietro.
5. Tocca **Installa**, poi **Apri**. Quando l'app chiede la **Posizione**, consentila: il perché è
   in [permessi](#permessi).

### Avvisi che puoi vedere

Parole e pulsanti esatti cambiano da telefono a telefono.

- **L'app è stata creata per una versione precedente di Android e non include le protezioni della
  privacy più recenti**: lo dice Google Play Protect (in inglese «This app was built for an older
  version of Android…»). Tocca **OK** per proseguire. È voluto: Sentinella dichiara una versione di
  Android più vecchia (target 29) perché, dalla successiva, Android nasconde gli indirizzi fisici
  dei dispositivi della rete e l'app non saprebbe più riconoscerli. Per lo stesso motivo non può
  stare sul Play Store.
- **Play Protect può proporre di mandare l'app a Google perché la esamini.** Decidi tu; con
  qualunque risposta l'installazione prosegue.
- **Avvisi sulle app sconosciute** dal browser o dal gestore dei file: vedi il passo 4.

### Brasile, Indonesia, Singapore e Thailandia

Dal 30 settembre 2026, in questi quattro paesi, i telefoni Android certificati installano app di
sviluppatori non verificati da Google solo in due modi. Lo sviluppatore di Sentinella non è ancora
verificato.

- **Il percorso avanzato di Google**: accendi le opzioni sviluppatore, rispondi a un breve
  controllo che nessuno ti stia facendo pressione, riavvia e sblocca il telefono, torna dopo
  un'attesa di 24 ore che si fa una volta sola, e conferma. Da lì l'avviso ha il pulsante per
  installare comunque («Install anyway»).
- **ADB** da un computer, che è escluso dalla regola: `adb install Sentinella.apk`.

Google dice che la estenderà a tutto il mondo nel 2027, senza una data. Altrove oggi non vale.
Fonti, in inglese: [verifica degli sviluppatori](https://developer.android.com/developer-verification),
[domande frequenti](https://developer.android.com/developer-verification/guides/faq),
[avvisi di Play Protect](https://developers.google.com/android/play-protect/warning-dev-guidance).

### Aggiornare

Scarica il nuovo `Sentinella.apk` dai rilasci e installalo sopra il vecchio: nomi, storico e
controlli restano. Se avevi installato uno dei file di prova precedenti (per esempio
`app-debug.apk`), era firmato con un'altra chiave e Android rifiuterà l'aggiornamento: prima
disinstallalo. I suoi dati si perdono.

### Togliere l'app

Disinstallala come ogni app (*Impostazioni › App › Sentinella › Disinstalla*). Tutto ciò che ha
salvato se ne va con lei, perché tiene i suoi dati solo nella sua memoria privata e fuori dai
backup del telefono. I PDF e le immagini che hai salvato in una cartella scelta da te restano lì.

## Il primo controllo in cinque minuti

1. Collega il telefono al **Wi-Fi** del posto, quello che ti hanno dato con la password.
2. Apri Sentinella e tocca il grande pulsante tondo **Controlla**. Ci vuole circa un minuto: rete,
   reti vicine e Bluetooth.
3. Leggi l'esito, poi apri ciò che sta sotto **Da guardare**, prima il rosso. Tocca una riga per
   sapere che cos'è, gli indizi e che cosa fare. Segna le tue cose con **Lo conosco**.
4. Vai in **Tracker** e tocca **Cerca tracker adesso**. Se hai un dubbio, ripeti la ricerca.
5. Vai in **Stanza**, abbassa le luci e tocca **Cerca un obiettivo**. Un oggetto alla volta, da
   mezzo metro: ciò che guarda verso il letto, la doccia e il posto in cui ti cambi.

Con altri dieci minuti, il **controllo guidato** in *Stanza* ti accompagna in dieci punti e ti dà
un PDF. Prima di dormire puoi attivare il **controllo continuo** in *Controllo*.

## Permessi

| Permesso | Perché |
|---|---|
| Posizione (precisa) | Android la richiede per leggere reti Wi-Fi e segnali Bluetooth. L'app non usa il GPS e non registra dove sei. Deve essere accesa anche la posizione del telefono. |
| Posizione «Consenti sempre» (facoltativo) | Cercare i tracker e leggere il nome della rete ad app chiusa, per il controllo continuo. |
| Bluetooth | Sentire i tracker e i dispositivi vicini; collegarsi solo quando lo chiedi tu: per far suonare un tracker, accoppiare un apparecchio, leggerne i dati pubblici, comandarne uno tuo. |
| Wi-Fi e rete | Conoscere la rete attuale ed elencare quelle nei paraggi. |
| Internet | Parlare con i dispositivi della rete locale. Nessun server esterno. |
| Notifiche | Avvisarti quando il controllo continuo trova qualcosa. |
| Fotocamera | Cercare i riflessi degli obiettivi e fare le foto del controllo guidato. Si chiede solo lì. |
| NFC | Leggere un tracker trovato o un'etichetta appoggiati al telefono, solo dalla pagina «Leggi con l'NFC». Non si chiede: Android lo concede da solo. Senza NFC la pagina lo dice. |
| Vibrazione | Far vibrare il telefono mentre suona per «Fai suonare il telefono dal suo tasto». Non si chiede: Android lo concede all'installazione. |
| Servizio in primo piano, avvio al riavvio, wake lock | Il controllo continuo. |

La bussola e il sensore di movimento usati da *Localizza* non chiedono permessi.

## Riservatezza

- Nessun account, nessuna statistica, nessun server. Nulla esce dal telefono se non lo condividi tu.
- L'app parla solo con i dispositivi della rete Wi-Fi a cui è collegato il telefono, router
  compreso; «Percorso» non va mai oltre. Si collega via Bluetooth solo quando lo chiedi tu: per
  far suonare un tracker, per accoppiare un apparecchio con la finestra di Android, per comandarne
  uno tuo, o per leggere i pochi dati che ogni apparecchio mostra a chiunque (nome, produttore,
  batteria).
- Le immagini della fotocamera restano sullo schermo. Si tengono solo le foto e le immagini che
  scegli di salvare, nella memoria privata dell'app, non nella galleria, e fuori dai backup.
- Al router fa solo domande di lettura, e non prova mai password. Manda comandi solo agli apparecchi
  che dici tuoi, uno per ogni tuo tocco, e solo dentro la rete di casa.

I particolari sono nel capitolo della guida [I tuoi dati](docs/it/guida.md#i-tuoi-dati).

## Se trovi qualcosa

Prima la tua sicurezza, poi le prove.

1. **In pericolo? Allontanati e chiama il numero di emergenza:** il **112** in tutta Europa; altrove
   il numero del posto.
2. **Temi una persona che ti sta vicino?** Potrebbe accorgersi che stai cercando. Parlane prima con
   chi può aiutarti. In Italia il **1522** (violenza e stalking) è gratuito e attivo a ogni ora.
3. **Non toccarlo e non smontarlo:** si perdono le prove e ci si può fare male.
4. **Fotografalo com'è**, con il punto in cui si trova.
5. **Copri l'obiettivo** con un panno o un adesivo.
6. **Una telecamera nascosta?** Chiama il 112 e lascia tutto com'è finché non arrivano.
7. **Avvisa chi ti ospita** o la piattaforma della prenotazione. Il PDF del controllo guidato può
   accompagnare il messaggio.

Che cosa fare per ogni tipo di cosa trovata (microfono, tracker, tracker che ti segue, rete
trappola, apparecchio aperto verso Internet) è nel capitolo della guida
[Se trovi qualcosa](docs/it/guida.md#se-trovi-qualcosa).

## Documenti

- [Manuale](docs/it/manuale.md): ogni pagina e ogni funzione nei particolari.
- [Guida](docs/it/guida.md): la guida dell'app, capitolo per capitolo.
- [Sviluppo](docs/sviluppo.md): scelte tecniche, come si compila, come si prova.
- Versioni in inglese: [README](README.md), [manual](docs/en/manual.md),
  [guide](docs/en/guide.md), [development](docs/en/development.md).

## Uso lecito e avvertenze

Usa Sentinella solo per controllare i posti in cui stai e apparecchi tuoi. Legge ciò che i
dispositivi dichiarano da soli; non prova mai password, non disturba segnali e non entra in nessun
apparecchio. Il telecomando usalo solo su apparecchi tuoi, o con il permesso di chi ne è
proprietario. Cerca le porte aperte, e soprattutto tutte le porte, solo su apparecchi tuoi o del
posto in cui stai. Le leggi su riservatezza, registrazioni e radio cambiano da paese a paese: di
come la usi rispondi tu. L'app non dà garanzie: un controllo può non vedere qualcosa e può dare
falsi allarmi. I nomi di prodotti e aziende appartengono ai loro proprietari; Sentinella non ha
legami con nessuno di loro.

## Stato del progetto

Versione **3.2-prova**, una versione di prova. Il motore è collaudato su un computer con
dispositivi, router e telecamere finti; le schermate sono disegnate e controllate su un computer,
senza fotocamera, torcia né Bluetooth veri. Le versioni precedenti sono state provate in parte su
un telefono vero; questa solo su un computer.

Non è mai stata provata:
- con router veri, per «Aperto verso Internet» e per i passi di «Sospendi Internet» e «Blocca dal
  router», presi dalle pagine pubbliche di produttori e operatori;
- con apparecchi veri, per «Accoppia», «Disaccoppia», «Ping» e «Telecomando», di qualunque marca;
- con tracker veri, per «Fallo suonare», e con un Tile vero;
- con le fotocamere di molti telefoni diversi.

Problemi e domande: [GitHub Issues](https://github.com/giuseppeciuni/sentinella/issues).

## Licenza

La licenza non è ancora stata scelta. Fino ad allora tutti i diritti sono riservati: puoi leggere
il codice e installare l'app per te, ma non ridistribuirla.
