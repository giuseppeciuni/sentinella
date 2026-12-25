[English](../en/manual.md) · **Italiano**

# Manuale di Sentinella

Ogni pagina e ogni funzione dell'app, sezione per sezione. Per installarla e per che cosa fare se
trovi qualcosa parti dal [README](../../README.it.md); i passi da seguire con l'app in mano sono
nella [guida](guida.md); come è fatta dentro, come si compila e come si prova è in
[sviluppo](../sviluppo.md).

## Indice

1. [Come è fatta l'app](#come-è-fatta-lapp)
2. [Controllo](#controllo)
3. [Il radar e le onde](#il-radar-e-le-onde)
4. [Wi-Fi](#wi-fi)
5. [Bluetooth](#bluetooth)
6. [Tracker](#tracker)
7. [Stanza](#stanza)
8. [Localizza](#localizza)
9. [La scheda di ogni cosa](#la-scheda-di-ogni-cosa)
10. [Telecomando](#telecomando)
11. [Controllo continuo](#controllo-continuo)
12. [Suoni](#suoni)
13. [Impostazioni e lingua](#impostazioni-e-lingua)
14. [Che cosa rileva](#che-cosa-rileva)
15. [Che cosa non può rilevare](#che-cosa-non-può-rilevare)

I permessi e il loro perché sono nel README, alla voce
[Permessi](../../README.it.md#permessi).

## Come è fatta l'app

L'app ha due aspetti, che si cambiano con un tocco (l'icona in alto in ogni pagina, o
Impostazioni):

- **Semplice**: icone grandi, poche parole, un esito scritto come lo direbbe una persona.
- **Tecnica**: indirizzi IP e MAC, porte, potenza in dBm, canali.

Una barra laterale scura, sempre a sinistra, porta a sei sezioni, una per mezzo: **Controllo**,
**Wi-Fi**, **Bluetooth**, **Tracker**, **Stanza**, **Guida**; in fondo **Impostazioni**.
Sull'icona di ogni sezione c'è il numero delle cose da guardare, rosso se c'è un sospetto, ambra se
è da verificare. Il pulsante in cima la apre larga, con i nomi per esteso, la rete, il controllo
continuo e Semplice/Tecnica. Sugli schermi stretti, o con caratteri molto grandi, la barra stretta
sparisce e si apre dal pulsante in alto a sinistra. Ogni cosa trovata sta in una sezione sola,
quindi i numeri non contano due volte la stessa cosa.

Ogni riga ha a destra un pulsante tondo **Localizza**; toccando la riga si apre la
[scheda](#la-scheda-di-ogni-cosa) della cosa.

La **Guida** raccoglie le spiegazioni e i tutorial in undici capitoli, primo «Se trovi qualcosa»;
il **?** in alto in ogni pagina apre il capitolo di quella pagina. Nelle pagine restano solo le
poche righe che, tolte, ingannerebbero o metterebbero a rischio: l'esito non dice mai «sicuro»,
davanti a una telecamera c'è «Non toccarla: fotografala e coprila», prima dei lampi c'è l'avviso.

## Controllo

In cima l'esito, con le parole del motore, e un radar piccolo con ciò che ha visto l'ultimo
controllo; sotto, una scheda per ogni sezione con il suo numero e i primi nomi; ciò che non ho
potuto controllare, con il modo di rimediare (Wi-Fi, Bluetooth, posizione, permesso «Posizione»);
lo [storico](#storico) e il [controllo continuo](#controllo-continuo).

L'esito migliore è «Nessun sospetto trovato», o «Nessun sospetto trovato, ma il controllo è
incompleto» se qualcosa non si è potuto guardare. Non vuol dire mai che il posto sia sicuro.

Quando un controllo avviato da te trova qualcosa da guardare l'app suona due note; se non c'è nulla
tace (vedi [Suoni](#suoni)).

### Storico

La scheda **Storico** del Controllo mostra chi l'app ha sentito negli ultimi sette giorni, diviso
per rete Wi-Fi. Ogni rete in cui è stato il telefono ha una scheda: l'ultima volta che c'eri e
quanti tracker, Bluetooth e apparecchi in rete ha sentito. **Senza Wi-Fi**, in fondo, raccoglie
ciò che ha sentito mentre il telefono non era collegato a nessuna rete.

In cima compare **«… forse ti segue»** per ogni tracker sentito in due reti diverse, per esempio a
casa e in albergo: chi resta in un posto è di solito di qualcun altro, chi va con te da un posto
all'altro no. È da verificare: può essere di chi viaggia con te. Non conta «Senza Wi-Fi», né i
tracker che hai segnato come tuoi.

Toccando una rete si vede, giorno per giorno, ciò che è successo lì: Bluetooth e tracker, insieme
a chi è entrato e uscito dalla rete come nei [Movimenti](#movimenti). Ogni riga dice l'ultima volta
che l'ha sentito, che cos'è, per quanto tempo se più di un minuto e, nelle ultime ore, quanto tempo
fa («5 min fa»). **Solo tracker** e **Solo rete** filtrano. Va letto con queste avvertenze:

- L'app ascolta nelle sezioni Wi-Fi, Bluetooth, Tracker e Stanza, in «Localizza» e a ogni
  controllo; nel Controllo e nella Guida no. Ad app chiusa sente solo i tracker, e solo con il
  [controllo continuo](#controllo-continuo) acceso: una decina di secondi ogni 5-15 minuti.
- Dice quando ha sentito un apparecchio, non quando è arrivato o andato via. Un giorno vuoto vuol
  dire che non ascoltava, o che non ha sentito nessuno.
- Telefoni e molti tracker cambiano indirizzo circa ogni quarto d'ora: lo stesso apparecchio può
  avere più righe, e un tracker che cambia indirizzo fra un posto e l'altro non fa scattare
  «forse ti segue».
- La rete dice dov'era il telefono, non l'apparecchio.
- Si apre la scheda solo di ciò che c'è nell'ultimo controllo.

Lo storico resta sul telefono e dopo sette giorni si cancella da solo. **Cancella lo storico**
toglie subito Bluetooth e tracker di tutte le reti; chi è entrato e uscito dalla rete resta nei
Movimenti. **Cancella lo storico di questa rete**, dentro una rete, toglie tutto ciò che è stato
sentito lì, entrate e uscite comprese; i nomi che hai dato restano.

## Il radar e le onde

In cima a ogni sezione c'è un radar scuro, dal vivo. Al centro ci sei tu; la distanza dal centro è
la forza del segnale, sulle stesse quattro fasce delle parole: «a pochi passi», «nella stanza»,
«nei paraggi», «lontano» (nella grafica tecnica da -55, -70 e -85 dBm). Mai metri: la forza dipende
anche da muri, corpi e antenne.

- **Il radar dice quanto è vicino, non da che parte**: un telefono non sa da dove arriva un
  segnale finché non ti giri. Per questo non c'è bussola né lancetta che gira, solo un impulso che
  si allarga, e la posizione di un punto lungo il cerchio non vuol dire nulla: serve solo a non
  sovrapporre i punti e a lasciarli fermi mentre i segnali cambiano. La direzione si cerca in
  [Localizza](#localizza).
- **I dispositivi collegati al router il telefono non li sente**: Android sente solo il router.
  Stanno sul bordo, vuoti, «distanza non misurabile». Si avvicinano solo se l'app capisce che lo
  stesso apparecchio trasmette anche un suo segnale Bluetooth o Wi-Fi (stesso indirizzo salvo
  l'ultima cifra, o il suo indirizzo nel nome della rete). A volte l'abbinamento è solo
  **probabile** (un nome uguale e raro), e «Localizza» lo dice.
- **Colori**: rosso e ambra, da guardare; verde, tuo o conosciuto; grigio, il resto. Il colore non
  è mai da solo: il disegno porta anche un segno («!» o la spunta).
- **Onde**: nelle sezioni Wi-Fi (reti vicine) e Bluetooth due tasti nell'angolo passano dal radar
  alle onde: ogni segnale è una parabola, più alta quanto più è forte; nella grafica tecnica ogni
  rete sta sul suo canale, larga quanto la banda che occupa, con la scala in dBm.
- Il Bluetooth si aggiorna **dal vivo** (alcuni apparecchi si fanno sentire solo ogni paio di
  secondi); le reti Wi-Fi **ogni mezzo minuto circa**: è un limite di Android, che concede quattro
  ricerche ogni due minuti. Fa eccezione la rete a cui sei collegato, che si rilegge ogni 3 secondi
  circa.
- L'ascolto è uno solo per tutte le pagine e si ferma quando l'app non si vede.

### Posizioni

La scheda **Posizioni** del Controllo mostra dove era il telefono quando ha sentito ogni cosa.
L'app segna la posizione a ogni controllo, per la rete, per le cose trovate e per gli
apparecchi intorno, e dall'ascolto dal vivo al massimo una volta al minuto. Serve la posizione
accesa e una lettura degli ultimi cinque minuti: senza, non segna nulla.

- L'elenco mostra **50 cose per volta**: prima i tracker che ti seguono, dal più lontano, poi gli
  altri tracker, le cose da verificare, le reti dei controlli e gli altri apparecchi. Ogni riga
  dice in quante zone di circa un chilometro e quante volte l'ha segnato, e quando l'ultima.
- Toccando una cosa si vedono le sue posizioni, dalla più recente: quando, quanto è precisa
  (± metri, GPS o rete), quante volte l'ha sentita lì, le coordinate e **Copia le coordinate**.
- Una posizione è quella **del telefono**, non della cosa: la cosa era entro qualche decina di
  metri. Le cuffie del vicino sentite tutta la notte fanno una riga sola per giorno.
- Le posizioni si tengono fino a un anno. Per ora le coordinate non sono protette da impronta, e
  dall'app non si cancellano: arriverà nelle prossime versioni.

## Wi-Fi

Tre schede: **In rete**, **Reti vicine**, **Movimenti**.

### In rete

Ogni dispositivo collegato alla rete Wi-Fi compare con icona, nome comprensibile, produttore e
stato (in rete, uscito, sospetto, non identificato), prima quelli da guardare.

- **Nome**: lo ricava da ciò che il dispositivo dichiara da solo, cioè mDNS, UPnP, NetBIOS, il DNS
  del router e il titolo della pagina web. Se nessuna fonte risponde, usa la marca («Dispositivo
  Intel») o un'ipotesi dichiarata come tale («Forse un telefono»). Il nome lo sceglie chi ha
  installato l'apparecchio: aiuta a capire che cos'è, ma non cancella mai un sospetto.
- **Produttore**: dalle prime cifre dell'indirizzo MAC, con l'elenco pubblico IEEE che è dentro
  l'app. Nessuna richiesta esce dal telefono. Un MAC generato a caso (la privacy dei telefoni
  moderni) non ha produttore.
- **Controllo completo**: dura circa un minuto e interroga ogni dispositivo.
- **Aggiornamento rapido** («Aggiorna in 10 secondi»): dice chi c'è e chi se n'è andato e
  interroga solo i dispositivi nuovi.
- **Non li conosci ancora**: di solito telefoni e computer di altre persone. Quelli di cui non si
  capisce nulla sono mostrati come **non identificati**, non come innocui.

### «Lo conosco»

Su ogni dispositivo si può toccare **Lo conosco** e dargli un nome e un tipo. Da quel momento non
viene più segnalato («È normale» o «È mio, non segnalarlo più»; si torna indietro con «Ho cambiato
idea» o «Non lo conosco più»). Il censimento vale per **indirizzo MAC**: se un altro apparecchio
prende lo stesso IP, non eredita il nome né la fiducia. Un MAC generato a caso può cambiare: in
quel caso il dispositivo ricompare come nuovo. Il censimento resta in un file privato dell'app,
escluso dai backup: se disinstalli l'app, lo perdi.

Tutto ciò che è stato capito di un apparecchio resta nel censimento: se a un controllo successivo
una risposta si perde, una telecamera già riconosciuta resta tale.

### Aperto verso Internet

Nel controllo completo l'app chiede al router, con UPnP e **in sola lettura**, quali porte lascia
aperte verso Internet e verso quale apparecchio. È il router a dirlo: da Internet l'app non prova.

- Viene segnalato, anche se è tuo, ciò che può riprendere, ascoltare o custodire file, e ciò che
  non si riesce a riconoscere; su qualunque apparecchio, una porta che di solito serve a un video,
  a una pagina di amministrazione o a un comando a distanza. Le porte che aprono da sole console,
  chiamate e scambi di file sono solo elencate.
- Se il router sta a sua volta dietro un'altra rete, le aperture sono elencate senza avviso: da
  Internet di solito non ci si arriva.
- Se il router nasconde una parte dell'elenco, o non lo mostra, l'app lo dice: non sa se ci sono
  porte aperte.
- Se il router dichiara spento il filtro IPv6, un apparecchio con un indirizzo IPv6 pubblico si
  può raggiungere da Internet anche senza porte aperte, e l'app lo segnala.
- Oltre a trovare il router e leggerne la scheda, l'app può fargli solo quattro domande, tutte di
  lettura, e nessun comando: non è in grado di cambiarlo.
- Se il router tace, o se l'elenco è vuoto, **non vuol dire che da fuori nessuno possa guardare**.
  Molti router hanno la funzione spenta, le porte aperte a mano possono mancare, e molte telecamere
  si collegano da sole al servizio di chi le produce.

### Pagina di amministrazione

Se un dispositivo ha una pagina web di gestione, l'app la apre al suo interno, solo se la apri tu.
Le mini telecamere P2P di solito non ne hanno una: si comandano dall'app di chi le produce.

- L'app **non prova password**: se serve il login, lo scrivi tu. Entra solo se l'apparecchio è
  tuo o se te l'hanno data.
- La pagina può parlare **solo con quel dispositivo**: se rimanda a un sito esterno, l'app non lo
  apre. Serve che il telefono sia sullo stesso Wi-Fi.
- Gira in un **processo separato** dall'app. Quando la chiudi, cookie e cache vengono cancellati.

### Sospendi Internet, Blocca dal router, Togli dall'elenco

Nella scheda di ogni dispositivo della rete, sotto **Nella rete**.

- **Sospendi Internet**: l'apparecchio da quel router non esce più su Internet; di solito resta in
  rete.
- **Blocca dal router**: di solito il router non lo fa più entrare in rete; alcuni gli tolgono solo
  Internet, e i passi lo dicono.

Le fa il **router**, con la sua password e nella sua pagina: l'app non cambia nulla, né nel router
né nell'apparecchio. Ti dà l'indirizzo da cercare, pronto da copiare, e dove si tocca. Per una
ventina di marche e operatori (FRITZ!Box, TIM, Vodafone, Sky, WINDTRE, TP-Link, ASUS, NETGEAR e
altri) ha i passi con le parole delle loro pagine di aiuto; per gli altri, compresi quasi tutti i
router Fastweb, i passi che valgono quasi ovunque. Poi apre la pagina del router. Se il router non
è tuo, chiedi a chi ti ospita.

- Davanti a una telecamera **prima le prove**: chi la guarda può accorgersi che si è staccata.
- In tutti e due i casi l'apparecchio resta acceso, e se registra su una scheda di memoria continua.
- Un indirizzo inventato dall'apparecchio (succede con i telefoni) può cambiare: allora il blocco
  non vale più. L'app lo dice quando è così.
- Se il router lo tiene fuori dalla rete, il [ping](#ping) tace. Se gli toglie solo Internet, dal
  telefono non si vede: in rete continua a rispondere. Si torna indietro dallo stesso posto, nel
  router.

**Togli dall'elenco** riguarda solo l'app e vale per chi non è più in rete: cancella la sua storia
in questa rete e, se non è anche in un'altra, il nome che gli hai dato. Se torna, ricompare come
nuovo. Chi è in rete adesso non si toglie: ricomparirebbe al controllo dopo, e un sospetto ancora
collegato non deve sparire per un tocco.

### Il video di una telecamera tua

Per una telecamera **che hai dichiarato tua** (con «Lo conosco») compare **Mostra il video**.
Inserisci tu l'indirizzo RTSP e, se servono, nome utente e password; l'app mostra il flusso al suo
interno.

- Vale **solo** per una telecamera tua, nella rete a cui è collegato il telefono. Un indirizzo che
  porta su Internet viene rifiutato.
- L'app **non prova password e non aggira l'autenticazione**: usa ciò che scrivi, una volta. Se la
  telecamera rifiuta si ferma, e riprova solo se lo chiedi tu.
- L'indirizzo si può trovare in tre modi: per le marche più diffuse l'app propone il percorso
  consueto; «Trova l'indirizzo (ONVIF)» lo chiede alla telecamera, con le tue credenziali;
  altrimenti lo scrivi a mano.
- Se la telecamera **cambia indirizzo IP**, le credenziali la seguono: non vanno mai a chi ha preso
  il suo posto.
- Legge video **H.264 e H.265**, audio **AAC e G.711**. MJPEG no: in quel caso l'app offre di aprire
  il flusso in un altro lettore, e avvisa che riceverà le credenziali.
- L'audio parte spento. Il telefono di traverso, o l'apposito pulsante, mostra il video a schermo
  intero.
- Sopra il video c'è sempre scritto se è **in diretta, fermo o in pausa**. Se il collegamento cade
  dopo che il video si è visto, l'app riprova da sola per circa un minuto.
- Quando il video non parte, l'app dice perché: password, percorso, porta, formato, telecamera
  occupata o spenta.
- La password si salva cifrata, con una chiave che resta nel Keystore del telefono; se il Keystore
  del telefono è difettoso si salva in chiaro, sempre nella memoria privata dell'app. Tutto si
  cancella con «Dimentica questa telecamera» o con «Non lo conosco più».

### Reti vicine

Le reti Wi-Fi intorno, anche quelle a cui il telefono non è collegato, sul radar o come onde.
L'app riconosce le reti create da telecamere (dal nome o dal produttore dell'apparecchio che la
trasmette), le reti senza cifratura o con una cifratura ormai inutile, e le reti «trappola»: una
rete aperta con lo stesso nome di una protetta, o un apparecchio che si finge il router.

### Movimenti

Per ogni dispositivo l'app mostra quando è entrato e uscito dalla rete, quante volte, e una
striscia per ogni giorno; la scheda Movimenti mette insieme tutti i dispositivi. Va letto con
queste avvertenze:

- Il telefono **non riceve avvisi** quando un dispositivo entra o esce. Lo capisce confrontando un
  controllo con il precedente.
- Un'uscita vale solo dopo **due controlli a vuoto** e almeno 2 minuti, o dopo 20 minuti di
  silenzio.
- Ciò che succede mentre non si controlla (fra due controlli a più di 45 minuti l'uno dall'altro) è
  segnato come **«non controllavo»**. Non diventa mai presenza né assenza.
- I telefoni in risparmio energetico smettono di rispondere ogni tanto: escono e rientrano spesso
  anche se sono sempre lì.

Per uno storico vero serve il [controllo continuo](#controllo-continuo): con soli controlli fatti a
mano lo storico ha molti buchi. **Cancella lo storico** toglie entrate, uscite e dispositivi visti
in quella rete; i nomi che hai dato restano.

## Bluetooth

Gli apparecchi Bluetooth che non sono tracker (cuffie, orologi, telefoni, TV), sentiti dal vivo
mentre sono abbastanza vicini, prima quelli da guardare: chi ha un nome tipico di una telecamera o
si annuncia con il codice di un produttore di telecamere. È un indizio: il nome lo sceglie chi ha
installato l'apparecchio. Se sente un tracker, l'app rimanda alla sezione Tracker. Servono
Bluetooth acceso, posizione accesa e il permesso «Posizione»; con il Bluetooth spento l'app sente
solo le reti Wi-Fi.

In ogni gruppo il più vicino sta in cima. L'elenco si rimette in ordine ogni 4 secondi, ma resta
fermo mentre tocchi lo schermo e per 3 secondi dopo: così la riga non scappa da sotto il dito e
non apri la scheda di un altro apparecchio. Chi tace sbiadisce, scende in fondo e dopo un minuto
lascia l'elenco.

**Beacon**: piccoli trasmettitori fissi che ripetono un codice perché il telefono dei clienti
capisca dove si trova (negozi, musei, aeroporti, uffici, alberghi). Di solito servono solo a
questo: non sono fatti per registrare né per seguire chi passa. L'app riconosce iBeacon, AltBeacon ed Eddystone e lo scrive nella
riga: «fermo, non è un tracker». Se sente lo stesso beacon in posti diversi a distanza di tempo,
anche con un indirizzo diverso, lo mette fra quelli da guardare: un beacon che viaggia con te può
essere usato come tracker.

**I tuoi tentativi**: dopo **Accoppia**, **Chiedi all'apparecchio**, **Fallo suonare** o
**Telecomando** la riga dell'apparecchio porta un'etichetta. È grigia mentre ci prova, verde con
il bordo verde se è riuscito, rossa con il bordo rosso se non è riuscito, con il motivo: per
esempio «non ha risposto», «adesso non si sente», «ha detto di no», «chiede un accoppiamento».
L'app lo ricorda finché resta aperta, e non lo salva.

**Le sue funzioni**: nella scheda di un apparecchio Bluetooth segnato «È mio» che non sia un
tracker, ciò che sa fare sta in riquadri, uno per scopo, ognuno con lo stato di adesso:
**Telecomando**, **Avvisi**, **Trova il telefono** e, per un computer, una TV o un tablet
accoppiato, **Tastiera e mouse**. Ogni riquadro apre una pagina sua. Di un tracker tuo, come un
Tile, l'avviso resta nella scheda.

**Avvisami se resta indietro**: nella pagina «Avvisi» di un apparecchio accoppiato e segnato «È mio»
(cuffie, orologio, casse, auto) puoi chiedere un avviso quando si scollega dal telefono e non
torna entro pochi secondi: ti accorgi subito se lo hai lasciato al bar. Funziona anche ad app
chiusa e senza il controllo continuo. L'avviso arriva anche se lo spegni tu o lo metti nella
custodia; non arriva se spegni il Bluetooth del telefono. Non vale per i tracker, che non si
collegano al telefono.

**Avvisami se mi allontano**: lo stesso per ciò che non si accoppia, come un tuo Tile o un altro
tracker segnato «È mio». L'ascolto lo fa il chip Bluetooth, con un filtro sull'indirizzo di quel
solo apparecchio, anche ad app chiusa: il telefono si sveglia solo quando sparisce o ricompare,
quindi la batteria in più è poca. Sui telefoni il cui chip non sa dire «non lo sento più», le
letture arrivano a gruppi ogni mezzo minuto e un controllo ogni cinque minuti guarda chi tace:
costa un po' di più e l'avviso può tardare a schermo spento. La scheda dice quale dei due modi
usa questo telefono e quante volte oggi si è svegliato per questo. L'avviso arriva quando non lo
senti da circa un minuto, di solito a 10-30 metri; uno solo, finché non torni vicino. Ad app
chiusa serve la posizione concessa «sempre». Un tracker che cambia indirizzo (non un Tile, che
di solito lo tiene) dopo un po' non si riconosce più.

**Fai suonare il telefono dal suo tasto**: per un apparecchio Bluetooth a basso consumo segnato
«È mio» che non sia un tracker (un portachiavi, un telecomando): premi il suo tasto e il telefono
suona e vibra, anche in silenzioso, finché non tocchi «Ferma» nella notifica, apri l'app, premi
di nuovo il tasto, o al più per 30 secondi. Per il suono l'app alza al massimo il volume della sveglia e
poi lo rimette com'era; con «Non disturbare» a silenzio totale non suona. Funziona se
l'apparecchio offre «Trova il telefono» dello standard Bluetooth (Find Me). Molti portachiavi
economici invece mandano il tasto da una loro funzione, spesso 0xFFE1: dopo il primo collegamento
la sua pagina elenca le funzioni viste e scegli tu quella del tasto, come dicono le sue istruzioni;
l'app non la indovina. Per sentire il tasto il telefono resta collegato all'apparecchio: c'è una
notifica fissa finché almeno un apparecchio è scelto, e quando è lontano è il chip Bluetooth ad
aspettarlo, con poco consumo per il telefono; la pila dell'apparecchio invece dura meno che da
scollegato. Solo l'apparecchio scelto fa suonare il telefono, non uno qualunque collegato.
Dopo un riavvio del telefono riparte da solo.

La scheda di un apparecchio accoppiato dice anche se è **collegato al telefono adesso**, e
nell'elenco compare «accoppiato · collegato». Collegare o scollegare l'audio di cuffie e casse
dall'app non si può: Android lo lascia fare solo alle sue impostazioni, che si aprono con
**Collega o scollega nelle impostazioni**.

**Accoppiati con il telefono** elenca gli apparecchi che il telefono conosce già, anche
quando tacciono: da lì si comandano e si disaccoppiano.

**Bluetooth classico**: microspie audio, auricolari e apparecchi vecchi spesso non si annunciano, e
dal vivo non si sentono. **Cerca il Bluetooth classico** fa una ricerca attiva di circa 15 secondi,
solo quando la tocchi, perché intanto le altre ricerche rallentano. Ogni apparecchio trovato dice
che tipo dichiara di essere; chi si dichiara **microfono** o **videocamera**, o ha un nome da
telecamera, è da verificare ed entra nell'esito del Controllo per mezz'ora. Non ha «Localizza»: per
trovarlo rifai la ricerca in punti diversi e guarda dove il segnale è più forte. Il tipo lo scrive
l'apparecchio stesso: chi si nasconde può non dirlo.

Ogni apparecchio ha la sua [scheda](#la-scheda-di-ogni-cosa), con «Localizza», «Accoppia» o
«Disaccoppia», «Telecomando» se è accoppiato, e «Informazioni tecniche».

## Tracker

- **Cerca tracker adesso**: ascolta gli annunci Bluetooth di AirTag e accessori Dov'è, AirPods,
  Google Find Hub e tracker che seguono lo standard DULT, Samsung SmartTag, Tile, Chipolo,
  Pebblebee. Un tracker può restare in silenzio per qualche istante: se hai un dubbio, ripeti.
- **Chi potrebbe seguirti** sta in cima. Per capirlo cerca qui, poi spostati davvero, qualche
  centinaio di metri, e cerca di nuovo dopo almeno dieci minuti: se lo trova in tutti e due i
  posti, avvisa.
- **Come riconosce i posti**: dalle reti Wi-Fi visibili e, con la posizione accesa, dalla
  distanza. Se sente lo stesso tracker a più di 1,5 km dal primo posto, a distanza di almeno
  dieci minuti, avvisa che ti segue e dice quanto: «Sentito in 3 zone, la più lontana a 14 km dal
  primo posto». Così funziona anche in auto e a piedi. Contano solo le posizioni precise, entro
  300 m: quella data dalla rete sbaglia di chilometri. La posizione è quella del telefono quando
  ha sentito il tracker, non del tracker. Dove non ci sono né reti né GPS, per esempio in
  galleria, tocca **Sono in un altro posto**.
- I tracker cambiano identità: circa ogni 15 minuti se il proprietario è vicino, ogni 24 ore se è
  lontano. Con il tempo si riconoscono solo quelli lontani dal proprietario, che sono anche quelli
  usati per seguire qualcuno. «È mio» dura circa un giorno, poi il tuo tracker cambia indirizzo; un
  Tile di solito tiene lo stesso.
- Con il controllo continuo l'app cerca i tracker da sola ogni 15 minuti circa.
- L'elenco va dal più vicino e porta le etichette dei tuoi tentativi, come nella sezione
  [Bluetooth](#bluetooth).

### Leggi con l'NFC

Per un tracker trovato addosso o in borsa, o per un'etichetta adesiva sospetta. Si apre dalla
sezione Tracker o dalla scheda **Leggi con l'NFC** del Controllo, che c'è solo sui telefoni con
l'NFC e dice se è acceso (con **Impostazioni NFC** per spegnerlo, se non lo usi). Appoggia
l'oggetto al retro del telefono e tienilo fermo qualche secondo: funziona a pochi centimetri,
quindi non trova nulla di nascosto nella stanza.

- Finché la pagina è aperta il telefono non apre da solo ciò che l'etichetta chiede. L'app mostra
  il contenuto: indirizzi con i loro parametri, testi, il nome di una rete Wi-Fi (la password
  no), un'app che vorrebbe aprire. Non apre nulla e non scrive sull'etichetta.
- Un AirTag dà un indirizzo di Apple: secondo Apple la sua pagina mostra il numero di serie e le
  ultime quattro cifre del telefono di chi l'ha registrato. Fotografa la schermata: è una prova
  per Carabinieri o Polizia. Il formato esatto Apple non lo pubblica: l'app mostra l'indirizzo così
  com'è, senza interpretarlo.
- Molti tracker non hanno l'NFC; un'etichetta vuota o con un formato suo lo dice.
- Con un controllo della stanza aperto, **Aggiungi al controllo della stanza** la mette nel PDF.

### Far suonare un tracker

Un tracker trovato si può far suonare anche se non è tuo: è la funzione contro gli inseguimenti
che i produttori offrono a chiunque, senza account. L'app usa solo quella: si collega al tracker
via Bluetooth solo quando tocchi **Fallo suonare** e confermi. Nella scheda del tracker il
pulsante sta subito sotto «Localizza», quando il tracker lo permette.

| Tracker | Si può far suonare? |
|---|---|
| AirTag, accessori Apple Dov'è, AirPods | Sì, se il proprietario è lontano |
| Google Find Hub e gli altri che seguono lo standard DULT | Sì, se il proprietario è lontano; chi non lo dichiara può rifiutare |
| Il tuo Tile | Sì, [con la sua chiave](#il-tuo-tile) |
| Samsung SmartTag, Tile di altri, Chipolo con la sua app | No: solo il proprietario, o l'app del produttore |

Suona per mezzo minuto al massimo; alcuni non confermano mai, e allora conviene continuare ad
ascoltare. Di solito un tracker rifiuta se il proprietario è vicino o lo era da poco: riprova fra
mezz'ora. Il silenzio non prova nulla: l'altoparlante può essere stato coperto, rotto o scollegato.
Il suono lo sente anche chi ti sta intorno, compreso chi l'ha messo, e l'app lo ricorda prima di
avviarlo: se temi qualcuno, prima vai dove c'è altra gente.

#### Il tuo Tile

Un Tile obbedisce solo a chi ha la sua chiave: 24 caratteri che stanno nell'account con cui l'hai
attivato e che l'app Tile non mostra. Nella sua scheda tocca **È mio: ho la sua chiave** e scrivila
una volta sola: resta cifrata sul telefono, e da lì «Fallo suonare» e «Ferma» funzionano come per
gli altri. Quando suona è di certo il tuo, e l'app lo segna «È mio»; se invece dice che la chiave non
è la sua, quel Tile può essere di qualcun altro. «Dimentica la chiave» la cancella.

Sentinella non parla con i server di Tile, perciò la chiave la prendi tu, da un computer con un JDK
17 o successivo e una copia di questo repository:

```
java tools/ChiaveTile.java
```

Il programma chiede e-mail e password dell'account Tile, le manda solo ai server di Tile, stampa
nome e chiave di ogni Tile e non salva nulla. Da sapere prima di usarlo: quei server non hanno
un'interfaccia pubblica, e il programma usa la stessa delle librerie libere che fanno funzionare i
Tile in Home Assistant. Tile può cambiarla quando vuole, e nessuno l'ha ancora provato con un
account vero. Chi ha la chiave può far suonare quel Tile: trattala come una password.

Se sul telefono c'è anche l'app Tile può tenere occupato il Tile: se non risponde, forzane la
chiusura e riprova.

## Stanza

In questa sezione: **Cerca un obiettivo**, il **controllo guidato** con il suo stato, **Guarda da
vicino** (lente e foto per un particolare sospetto), il radar di ciò che trasmette abbastanza forte
da essere in questa stanza, i **microfoni Bluetooth**, i resoconti.

**Microfoni Bluetooth** elenca, dal più vicino, chi dichiara un microfono: cuffie con microfono,
vivavoce, microfoni, sentiti dal vivo o trovati dall'ultima ricerca del Bluetooth classico. Lo
dice l'apparecchio stesso: un indizio, non una prova, e chi registra di nascosto di solito non lo
dichiara. **Cerca anche quelli che non si annunciano** porta alla sezione Bluetooth, dove parte la
ricerca del Bluetooth classico.

### Cerca un obiettivo

Serve per le telecamere che in rete non si vedono: spente, con scheda di memoria, con una SIM. Un
obiettivo rimanda la luce verso chi la manda; la torcia sta accanto alla fotocamera, quindi un
obiettivo compare come un puntino brillante.

- Si sceglie la luce: **lampeggiante** (circa due lampi al secondo, solo a telefono fermo: distingue
  meglio i riflessi) o **fissa**. Chi soffre di epilessia fotosensibile, o non sopporta i lampi,
  sceglie la luce fissa; vale anche per chi è nella stanza con te. Con la luce fissa vengono
  segnate anche lampade e spie.
- Abbassa le luci: la torcia deve essere la luce più forte.
- Si usa **un oggetto alla volta, da mezzo metro**: si sta fermi tre secondi, poi ci si sposta di
  lato di una decina di centimetri. Un obiettivo piccolo rimanda la luce solo dentro un cono
  stretto: girare su sé stessi non serve.
- Finché il telefono si muove la torcia resta accesa. Quando si ferma lampeggia poche volte, e
  l'app confronta le immagini con e senza luce: così scarta lampade e spie, che brillano anche da
  sole.
- Ogni puntino segnato è **un riflesso da controllare**, non una telecamera: anche viti, vetri e
  plastiche lucide riflettono. Un obiettivo è piccolo, rotondo, liscio, di vetro scuro; il riflesso
  resta fermo e si spegne se ti allontani. Una vite ha un taglio o una croce. Su una superficie
  lucida il riflesso scivola mentre ti muovi.
- Un tondo ingrandisce quattro volte il primo riflesso fermo, preso dallo stesso fotogramma: si
  vede subito se è un vetrino rotondo o il taglio di una vite. **Guarda da vicino** ingrandisce,
  spiega le differenze e fotografa.
- **Può non vedere gli obiettivi più piccoli**, per esempio quelli nascosti in un caricabatterie, e
  quelli coperti, dietro un vetro scuro, girati altrove o in mezzo a tanti puntini chiari, come una
  stoffa a pallini. Nelle prove pubblicate, app e rilevatori di telecamere nascoste ne lasciano
  sfuggire molte ([UCL, SOUPS 2026](https://www.usenix.org/system/files/soups2026-polamarasetty.pdf),
  [EFF, 2026](https://www.eff.org/deeplinks/2026/12/we-tested-20-apps-claim-find-hidden-cameras-they-were-confusing-often-unreliable)).
  Aiuta a guardare meglio, non sostituisce gli occhi.
- Se la torcia si spegne da sola, il telefono è caldo o ha poca batteria.
- Le immagini restano sullo schermo. Si salvano solo le foto che scatti tu e le immagini che salvi
  con **Salva immagine** (il fotogramma con i cerchi numerati, sotto ogni punto ingrandito, la data
  e l'ora), e finiscono nel controllo guidato.
- Nella grafica tecnica, **Registra una prova** ripete il confronto e salva per al massimo cinque
  secondi i grigi della parte centrale dell'immagine (fino a 1280×960), con ciò che ne ha detto il
  motore e la tua risposta («c'è un obiettivo vero?»), in uno zip di al massimo 28 MB nella memoria
  dell'app; restano le ultime dieci. Può mostrare la stanza. Lascia il telefono solo se la condividi
  o la salvi in una cartella. Serve a migliorare il motore: come la si rifà girare su un computer è
  in [sviluppo](../sviluppo.md).

Senza torcia o fotocamera: al buio tieni una torcia accanto all'occhio, un obiettivo brilla come un
puntino. Al buio la fotocamera frontale può mostrare le luci violacee di alcune telecamere notturne.

### Controllo guidato

Accompagna nella stanza in dieci punti, con le prese e il soffitto fra i primi perché chi cerca da
solo spesso li salta. Per ogni punto dice che cosa guardare e perché; tu rispondi «Niente di
strano», «C'è qualcosa» o «Salta», con una nota e le foto che vuoi. Al punto della rete risponde il
telefono, con l'esito del suo controllo. Bastano circa dieci minuti.

- Alla fine, chiuso il controllo (da lì non si cambia più), c'è un **resoconto in PDF** da tenere o
  da mandare a chi ospita, alla piattaforma o alla polizia: che cosa è stato guardato, che cosa si è
  visto, che cosa è rimasto fuori. Contiene gli indizi sui soli apparecchi sospetti: gli altri
  possono essere di altre persone, e se ne dice solo il numero.
- Nel PDF ci sono copie ridotte delle foto. Sotto ognuna ci sono l'ora e l'impronta SHA-256
  dell'originale; gli originali, con lo stesso numero, si possono condividere a parte e valgono di
  più come prova.
- Al punto «Le tue cose, borse e auto», sui telefoni con l'NFC, c'è **Leggi con l'NFC**. Con un
  controllo aperto, ogni etichetta letta ha **Aggiungi al controllo della stanza**: va nel punto
  in cui sei e il PDF riporta ciò che conteneva, così com'era, con l'ora (vedi
  [Leggi con l'NFC](#leggi-con-lnfc)).
- Il resoconto **non dimostra** che nel posto non ci siano telecamere o microfoni, e lo dice.
- Foto e controlli stanno nella memoria privata dell'app, non nella galleria. Escono solo verso
  l'app che scegli per condividerli, o nella cartella che scegli per salvare il PDF.
- **Cancella** un controllo toglie dal telefono risposte, note, foto e PDF; ciò che hai già
  condiviso o salvato altrove resta dov'è.

## Localizza

Una pagina a tutto schermo per una cosa sola, costruita su un radar grande. Si apre dal pulsante
tondo accanto a ogni nome, da sotto il radar o dalla scheda.

Se il telefono sente il suo segnale (Bluetooth o rete Wi-Fi):

- **Avvicinati**: la cosa è un anello alla sua distanza («è su questo cerchio»), con il punto più
  forte raggiunto e l'andamento. Se cresce, vai nella direzione giusta. Un beep accelera e sale di
  tono, come un sensore di parcheggio, e si ferma se il segnale si perde.
- **Da che parte?**: ti giri piano su te stesso con il telefono sul petto. Il corpo fa da schermo a
  ciò che arriva da dietro, e sul radar compaiono uno spicchio e una freccia che seguono il
  telefono. Se è uguale da tutte le parti, forse sei a un passo dalla sorgente o ci sono troppi
  riflessi: spostati di qualche passo.

È una stima. Muri, mobili e riflessi la disturbano: ripeti la misura da due punti diversi. La
bussola non richiede permessi; se non risponde, disegna un otto nell'aria con il telefono, lontano
da oggetti di metallo.

Per una rete Wi-Fi il giro si fa **a tappe**: l'app dice quando fermarti e quando girarti, e fra
quanti secondi arriva la prossima misura. Sono quattro tappe, circa mezzo minuto, perché Android
concede quattro ricerche ogni due minuti; sei per la rete a cui il telefono è collegato, che si
legge ogni tre secondi.

Per avvicinarsi a una rete a cui il telefono **non** è collegato le ricerche si spendono dove ti
fermi: l'accelerometro (nessun permesso) capisce quando, dopo qualche passo, stai fermo per circa
un secondo e mezzo, e solo allora l'app misura. Ogni misura si confronta con quella di prima: sotto
i 4 dB è rumore («Come prima»), fra 4 e 8 dB è solo «forse», oltre è «più forte» o «più debole».
Con una sola ricerca per punto, a parità di distanza, le variazioni del segnale portano una
differenza di almeno 4 dB quasi una volta su due. C'è anche «Misura adesso»; senza accelerometro si
misura a tempo.

Per Bluetooth e rete collegata il livello è la **mediana** delle letture degli ultimi 3 secondi
(almeno tre), e «ti stai avvicinando» viene dalla **pendenza mediana** (Theil-Sen) su almeno
quattro letture: 4 dB lungo la finestra. Parole, radar e beep usano lo stesso livello. Sono scelti
su una simulazione (300 camminate da 90 s a 1 m/s verso e via dalla sorgente, fading di Rice K=3 dB
per ciascuno dei tre canali, ombra del corpo 6 dB): con annunci ogni 0,2-0,5 s il ritardo medio
scende da 3,7 a 1,1 s e il tempo in cui si dice la direzione sbagliata dal 29% al 6-12%; ogni
secondo da 3,4 a 1,7 s e dal 27% al 16%. Con letture ogni 2-3 s nessun metodo fa miracoli: la
pendenza aspetta più a lungo (circa 4 s) ma sbaglia molto meno (dal 22% al 7% per la rete
collegata). Per le parole sulla distanza il 5 GHz conta 6 dB in più: alla stessa distanza arriva
più debole del 2,4 GHz.

### Un dispositivo che il telefono non sente

Un dispositivo collegato al router si cerca **per esclusione**: mentre la pagina è aperta l'app gli
chiede di continuo, una domanda alla volta, se risponde ancora, e il radar pulsa a ogni risposta;
tu stacchi una spina alla volta, senza smontare nulla. Quando smette di rispondere l'app lo dice e
suona: era quella. Lo dice solo dopo due silenzi di fila, e solo se prima rispondeva; una risposta
incerta non conta (i telefoni in risparmio energetico saltano qualche risposta: aspetta un minuto e
riprova). Serve che il telefono sia collegato alla stessa rete, e non chiede nulla mentre un
controllo è in corso. Se nel frattempo compare un segnale proprio dell'apparecchio, propone di
seguire quello. Alla fine rimetti tutto com'era, salvo ciò che non ti convince.

## La scheda di ogni cosa

Toccando **qualunque** riga si apre la scheda di quella cosa: un dispositivo della rete, un
apparecchio Bluetooth, una rete, un tracker, sentito dal vivo o trovato da un controllo. Contiene,
per quanto si applica: **Localizza**; che cosa fare se è sospetto; **Accoppia** o **Disaccoppia**
(apparecchi Bluetooth che non sono tracker); [**Telecomando**](#telecomando); **Fallo suonare**
(tracker); le altre azioni («Lo conosco», pagina
di amministrazione, video, ricerca del suo obiettivo); per un dispositivo della rete il gruppo
**Nella rete** ([sospendi, blocca, togli](#sospendi-internet-blocca-dal-router-togli-dallelenco));
**Avvisami se ricompare** (per ciò che non hai segnato come tuo: ti avvisa quando torna vicino
dopo almeno mezz'ora di silenzio, mentre l'app ascolta o con il controllo continuo; un tracker o
un telefono che cambia indirizzo può sfuggire); infine **Dati tecnici**: informazioni tecniche, sempre, e per un dispositivo della rete ping, porte
e percorso. La scheda di una cosa sentita dal vivo resta aperta anche quando tace.

### Informazioni tecniche

Una pagina a sé, sempre al livello esperto qualunque aspetto tu abbia scelto: gruppi di nome e
valore in carattere a spaziatura fissa, selezionabili, con **Copia tutto** in cima. I valori che
cambiano, come il segnale, si aggiornano mentre la pagina è aperta. Nulla è nascosto perché
difficile; ogni valore che si spiega in tre parole ha la sua spiegazione («WPA2-PSK, chiave
condivisa»). Per la rete a cui è collegato il telefono ci sono anche velocità, indirizzi IPv4 e
IPv6, gateway, DNS, DHCP, MTU, standard Wi-Fi, portale di accesso, rete a consumo.

Per un apparecchio Bluetooth, **Chiedi all'apparecchio** si collega solo se lo tocchi tu, legge
soltanto i dati standard aperti a tutti (nome, aspetto, informazioni del dispositivo, livello della
batteria) e degli altri servizi elenca solo il nome; non legge altro (potrebbero essere dati di
salute di qualcuno), non scrive nulla, si ferma se l'apparecchio chiede un accoppiamento o una
password, e si scollega dopo pochi secondi, perché mentre è collegato il suo proprietario potrebbe
non riuscire a usarlo.

Se il router lascia passare verso quell'apparecchio chi arriva da Internet, qui ci sono anche le
porte, come le dichiara il router.

Nulla di tutto questo si salva sul telefono oltre a ciò che si salva già, e nulla esce se non lo
copi o lo condividi tu.

### Ping

Sulla scheda di un dispositivo della rete: una domanda al secondo, e sotto gli occhi se risponde,
in quanto tempo e com'è andato l'ultimo minuto (media, minimo, massimo, risposte su domande).

- Serve a capire **quale spina è la sua**: con **Beep** accendi un suono a ogni risposta e stacchi
  una spina alla volta senza guardare lo schermo. Quando tace tre volte di fila l'app dice che ha
  smesso, e che la spina è *probabilmente* quella: riattaccala e guarda se riprende.
- Chi non risponde mai **non è per forza spento**: molti apparecchi ignorano il ping di proposito, o
  dormono per risparmiare batteria.
- Il beep all'inizio è spento. Le domande restano nella rete locale e si fermano quando esci dalla
  pagina, o se il telefono cambia rete.

### Porte e protocolli

Sulla scheda di un dispositivo della rete: quali porte sono aperte e che cosa ci parla davvero,
mostrato man mano che arriva.

- Prima le porte note, circa cento: una ventina di secondi al massimo.
- Poi, solo se lo scegli tu, dopo un avviso, **tutte** (da 1 a 65535): fino a dieci minuti, e certi
  apparecchi economici possono bloccarsi. Se il tempo finisce, o lo fermi, l'elenco è incompleto e
  l'app lo dice. Fallo solo su un apparecchio tuo o del posto in cui stai.
- Per ogni porta aperta: numero, protocollo, come è stato riconosciuto («dalla risposta» o solo
  «dal numero»), versione o messaggio di presentazione, versione TLS e certificato.
- Per riconoscere un protocollo l'app fa solo domande innocue: aspetta che l'apparecchio parli per
  primo, chiede la pagina principale di un server web, saluta in TLS, chiede le opzioni RTSP, e per
  pochi servizi UDP fa la domanda pubblica che li descrive (DNS, NTP, mDNS, SSDP, nome NetBIOS,
  WS-Discovery, CoAP). Mai un accesso, nemmeno vuoto.

Sotto, **Che cosa puoi aprire**: per ogni porta trovata i pulsanti adatti, senza domande nuove.

- **Apri la pagina** e **Analizza HTTP** (o HTTPS) per una pagina web. L'analisi fa una sola
  richiesta e mostra stato, tempi, intestazioni, titolo e, in HTTPS, versione TLS, impronta
  SHA-256 e certificato, anche se autofirmato. Se la pagina rimanda altrove lo dice, ma non ci va.
  Funziona solo se il telefono è nella rete dell'apparecchio.
- **Guarda e usa lo schermo (VNC)**, solo per un apparecchio tuo segnato «Lo conosco», e solo nella
  rete in cui si trova: tocca per un clic, tieni premuto per il tasto destro, trascina per spostare,
  e una riga per scrivere. La password la scrivi tu, resta nella pagina e non si salva; se è
  sbagliata l'app si ferma. VNC non cifra: chi è nella rete può vedere lo schermo. Uscendo dalla
  pagina ci si scollega. Gli accessi di Apple e quelli cifrati non li conosce.
- **Desktop remoto, con un'altra app** per la porta 3389 di Windows: l'indirizzo passa a un'app di
  desktop remoto installata, senza utente né password; se non c'è, l'app lo copia. Su un computer
  non segnato come tuo prima chiede conferma.
- **Copia l'indirizzo** per tutto il resto (SSH, FTP, condivisioni e così via).

### Percorso

La strada dal telefono a un dispositivo della rete (come un traceroute): ogni passaggio con
indirizzo, tempo e, se l'app lo conosce, il nome che gli hai dato; e in parole che cosa vuol dire:
«È nella stessa rete: nessun altro apparecchio in mezzo», «C'è un altro router in mezzo», «Non
risponde: non si può dire». Funziona solo verso indirizzi della rete locale trovati dall'app,
**mai verso Internet**: l'app promette che nulla esce dalla rete locale.

### Accoppia

Per un apparecchio Bluetooth che non è un tracker, **Accoppia** chiede ad Android di accoppiarlo
con il telefono. Prima l'app spiega che cosa vuol dire; poi è Android a mostrare la sua finestra e a
chiedere gli eventuali codici. L'app non prova mai un codice, non accoppia da sola, non ripete la
richiesta, e non lo propone mai per un tracker.

**Disaccoppia** sta nello stesso posto, per ogni apparecchio già accoppiato, anche se adesso tace:
il telefono lo dimentica e non si collega più da solo. I pulsanti che hai fatto per lui restano. Se
anche l'apparecchio ricorda il telefono, toglilo pure da lì. Alcuni telefoni non lasciano
disaccoppiare alle app: allora la scheda porta con un tocco nelle impostazioni Bluetooth.

## Telecomando

Sta nella [scheda](#la-scheda-di-ogni-cosa) degli apparecchi che si possono comandare: quelli
**Bluetooth già accoppiati** con il telefono, e quelli della **rete di casa** che non sono router,
telefoni o telecamere. La prima volta l'app chiede se l'apparecchio è tuo, o se chi ne è proprietario
è d'accordo, e lo segna.

- Un tocco manda un comando, una volta sola. Nulla parte da solo, se non gli
  [orari](#a-orario) che metti tu, e nulla si ripete: se il
  collegamento cade mentre un comando parte, l'app dice che non sa se è arrivato.
- Dopo ogni tocco dice com'è andata: «Ricevuto» se l'apparecchio l'ha confermato, «Inviato» se è
  partito ma nessuno l'ha confermato, «Non è partito» se il collegamento non si è aperto.
- Un tocco che aspetta più di 5 secondi dietro a un altro non parte più.
- Il collegamento dura finché guardi la pagina, e si chiude quando la lasci.
- Tutto resta in casa: l'app parla solo con quell'apparecchio, mai con i server del produttore, e
  non prova mai una password.

### Apparecchi della rete

L'app cerca da sola come comandarlo; se l'apparecchio si comanda in più modi li propone tutti.

| Apparecchio | Che cosa si comanda | La prima volta |
|---|---|---|
| TV Samsung, dal 2016 | accensione, frecce, volume, canali, numeri, riproduzione | la TV chiede sullo schermo se accettare |
| TV LG con webOS | spegnimento, frecce, volume, canali, numeri, riproduzione | la TV chiede sullo schermo se accettare |
| TV e scatolette con Android TV o Google TV, di ogni marca | accensione, frecce, volume, canali, numeri, riproduzione | si scrive il codice che compare sullo schermo |
| TV TCL con il sistema di TCL, senza Android né Roku, e certe Thomson | spegnimento, frecce, ingresso, volume, canali, numeri | nulla |
| Roku, lettori e TV | frecce, riproduzione; delle TV anche accensione, volume, canali | nulla, se nelle sue impostazioni i comandi dalla rete sono accesi |
| TV Philips che non chiedono un codice | accensione, frecce, volume, canali, numeri, riproduzione | nulla |
| Yamaha MusicCast e Bose SoundTouch | accensione, volume, audio, riproduzione | nulla |
| Ricevitori Denon e Marantz | accensione, frecce, volume, audio, riproduzione | nulla |
| Interruttori, prese e luci Shelly, Tasmota e WLED, senza password | accendere e spegnere il primo canale | nulla; i Tasmota dalla versione 15.4.0.2 vogliono `SetOption128 1` |
| Chromecast, altoparlanti e TV con Google Cast | volume, e ciò che l'app in corso accetta | nulla |
| Stereo, altoparlanti, soundbar e TV con UPnP AV (DLNA), come Sonos | volume, audio, riproduzione | nulla |
| Climatizzatori Daikin con la scheda Wi-Fi che risponde in casa | accensione, gradi, modo, aria | nulla |
| Climatizzatori con il modulo Wi-Fi di Gree, anche di altre marche | accensione, gradi, modo, aria | nulla |
| Climatizzatori e luci con ECHONET Lite, come certe schede Mitsubishi Electric | accensione; dei climatizzatori anche gradi, modo, aria | la funzione va accesa nell'app del produttore |

**Le TV TCL** si comandano in uno di tre modi, secondo il loro sistema: quelle con Google TV o
Android TV come ogni TV con Android, quelle con Roku come i Roku, le altre con la riga TCL. Queste
ultime dalla rete si spengono soltanto: per accenderle c'è «Accendi dalla rete».

**Gli altri climatizzatori**, e molti apparecchi smart, prendono comandi solo dai server del
produttore. Sentinella non li usa, perché nulla deve uscire dal telefono: per quelli serve l'app del
produttore, e la pagina lo dice.

**Accendi dalla rete** manda il segnale che sveglia un apparecchio spento (Wake-on-LAN). Funziona solo
se l'apparecchio lo permette, di solito con una voce delle sue impostazioni.

### Accendere un computer (Wake-on-LAN)

Nella scheda di un apparecchio della rete segnato «Lo conosco» (non router, telefoni, telecamere o
baby monitor), con il telefono nel Wi-Fi di quella rete, **Accendi (Wake-on-LAN)** manda il
«pacchetto magico» che accende un computer spento: un messaggio a tutta la rete di casa con il suo
indirizzo MAC, uno per tocco. Il computer deve avere il Wake-on-LAN acceso nelle sue impostazioni
e, di solito, essere collegato con il cavo. Non risponde: se si è acceso lo vedi al controllo
successivo. Se il suo MAC è inventato dal sistema (indirizzo privato), da spento non lo ascolta, e
la scheda lo dice.

### Apparecchi Bluetooth

I **comandi già pronti** sono quelli uguali per ogni marca, e compaiono solo se l'apparecchio li
dichiara: farlo suonare o vibrare, mettergli l'ora del telefono. Per tutto il resto ci sono i tuoi
pulsanti.

Se il telefono suona la sua musica attraverso quell'apparecchio (casse, cuffie, autoradio), in cima
compaiono **brano prima, riproduci o pausa, brano dopo e volume**: vanno al lettore del telefono e
al volume della musica, non all'apparecchio, e funzionano anche se il telecomando non si collega.

Appena collegato, il telecomando legge da solo ciò che l'apparecchio dichiara secondo lo standard,
senza mandargli nulla:

- **Batteria, temperatura, umidità, pressione**, sotto il nome, e si aggiornano se l'apparecchio
  le manda da sé.
- **Quando lo lascio lontano**: Niente, Piano o Forte. È l'apparecchio stesso a suonare se il
  collegamento cade all'improvviso; acceso c'è il livello che ha adesso. Da qui resta collegato
  solo mentre guardi la pagina: per un avviso sul telefono c'è «Avvisami se mi allontano».
- **Cambia il nome dell'apparecchio**, se lo accetta: al massimo 20 lettere, scritte
  nell'apparecchio. Android può mostrare il nome vecchio finché non lo ritrova.
- Sotto ogni tuo pulsante, se la sua funzione si lascia leggere, **com'è adesso**: «È così adesso»
  se vale proprio il codice del pulsante.

Molti apparecchi economici, come certe strisce di luci, non si accoppiano affatto: per quelli
**Telecomando** compare nella scheda dopo che l'hai segnato «È mio». Se l'apparecchio cambia il
suo indirizzo, come fanno molti per non farsi seguire, la prossima volta non lo ritrovo.

### I tuoi pulsanti

Con **Nuovo pulsante** ne fai uno per ogni comando che l'apparecchio capisce.

- **Bluetooth**: scegli la funzione, fra quelle che accettano comandi, e scrivi il codice, in cifre
  esadecimali (`7E 00 04 01`) o come testo. Se la funzione si può leggere, **Leggi il valore di
  adesso** ti dice da dove partire.
- **Rete**: scegli come mandarlo (una pagina web, TCP o UDP), la porta, l'indirizzo della pagina. Va
  sempre e solo a quell'apparecchio.
- **Prova** lo manda subito, una volta, prima di salvarlo.

Il codice lo dà il produttore, nel manuale o sul suo sito, oppure chi ha già studiato quel modello:
l'app non può indovinarlo. Uno sbagliato può bloccare l'apparecchio; se muove, scalda o apre qualcosa,
provalo solo mentre lo guardi. Un codice scritto a metà non parte.

Con almeno due pulsanti compare **Nuova sequenza**: tocchi i pulsanti nell'ordine in cui devono
partire (al massimo 8), le dai un nome, e un tocco li manda tutti, uno dopo la risposta dell'altro
con una breve pausa. Se uno non arriva, o il collegamento cade, la sequenza si ferma e dice dove.
Una sequenza non ne contiene altre; se rinomini un pulsante, le sequenze lo seguono.

Nella scheda **Altro**, in fondo alla pagina, **Esporta i pulsanti in un file** mette i pulsanti e
le sequenze di quell'apparecchio in un file che scegli tu; i permessi dati dalle TV e le chiavi non ci
vanno. **Importa pulsanti da un file** li aggiunge in fondo, senza cancellare quelli che ci sono: un
nome già usato prende « (2)», un pulsante che non si legge si salta, e la pagina dice quanti ne ha
aggiunti e quanti saltati. I pulsanti di un altro apparecchio possono non funzionare con questo:
provali uno per uno.

Aprendo un pulsante o una sequenza già salvati trovi **Sulla schermata Home**: il telefono ti chiede
dove mettere la scorciatoia. Ogni tocco sulla scorciatoia apre il telecomando di quell'apparecchio e
manda quel pulsante una volta, appena l'apparecchio è pronto; se entro 20 secondi non lo è, non parte
e la pagina lo dice. Se nel frattempo hai cancellato o rinominato il pulsante, non parte nulla.

### A orario

Aprendo un pulsante o una sequenza già salvati trovi anche **A orario**: scegli **Nei giorni
scelti**, con i giorni della settimana, oppure **Una volta**, poi l'ora. Sotto il pulsante compare
quando partirà («ogni giorno alle 7:30»); dalla stessa finestra lo togli. Al massimo 10 orari in
tutto, per tutti gli apparecchi.

- All'ora giusta l'app si collega da sola, anche a telefono in tasca, e manda il pulsante o la
  sequenza con **un solo tentativo**: se non riesce non riprova. Ha al massimo 30 secondi.
- Un avviso dice com'è andata: «Mandato», «Non è partito» con il perché, «Non so se è arrivato» se
  il collegamento è caduto mentre partiva, o fin dove è arrivata una sequenza. Toccandolo si apre il
  telecomando.
- Un apparecchio della rete si comanda solo se in quel momento il telefono è nella sua rete.
- Se il telefono era spento all'ora giusta, o il telecomando era aperto, non parte nulla. Dopo un
  riavvio gli orari tornano da soli; una volta sola già passata si toglie.

I pulsanti restano sul telefono anche se disaccoppi l'apparecchio; se lo togli dall'elenco si
cancellano, insieme ai permessi che ti ha dato.

### Tastiera e mouse

Da Android 9 il telefono può fare da tastiera e mouse Bluetooth per un tuo computer, una TV o un
tablet. Si apre da **Tastiera e mouse** in fondo alla sezione Bluetooth, o dalla scheda di un
computer o di una TV accoppiati e segnati «È mio». Sotto Android 9 la pagina dice che non si può.

- Il telefono è una tastiera **solo mentre la pagina è aperta e la guardi**: appena la lasci, o
  passi a un'altra app, smette. Intanto tastiere e mouse Bluetooth collegati al telefono non
  funzionano: lo vuole Android.
- **Apparecchio**: scegli fra gli accoppiati che si dicono computer, TV, tablet o telefono, o che
  non dicono che cosa sono. Se non l'avevi segnato «È mio», te lo chiedo prima.
- **Collega a** prova a collegarsi. Se non ci riesce, di solito il computer non conosce ancora il
  telefono come tastiera: **Rendi visibile il telefono**, poi dal computer cerca un nuovo
  apparecchio Bluetooth e scegli il telefono (se era già accoppiato, toglilo e accoppialo di
  nuovo). Non tutti i sistemi lo accettano.
- **Mouse**: il dito sul riquadro muove il puntatore, un tocco breve è un clic, due dita fanno
  scorrere la pagina; sotto, clic sinistro e destro.
- **Tastiera**: scegli la disposizione dei tasti **del computer**, Italiana o Statunitense: il
  computer riceve tasti, non lettere, e li legge con la sua. Scrivi il testo e tocca **Scrivi sul
  computer**: parte un tasto per volta, al massimo 500 caratteri. Ciò che quella disposizione non
  ha (per esempio `~` nell'italiana, `£` nella statunitense, le maiuscole accentate) si salta, e
  dopo ti dico quanti.
- **Tasti**: Invio, Cancella, Tab, Esc e le quattro frecce.

Provato solo su PC: con computer, TV e tablet veri non l'ha ancora provato nessuno.

### Che cosa non si comanda mai

Telecamere, router, telefoni, baby monitor, apparecchi medici e acustici. L'app li riconosce da ciò
che dichiarano: se un apparecchio medico non lo dice, sta a te non usarlo da qui. Ai tracker si può
solo [chiedere il suono](#far-suonare-un-tracker). Di ogni altro apparecchio Bluetooth restano fuori
le funzioni che ne cambiano il programma: un errore lì lo romperebbe per sempre.

## Controllo continuo

Si attiva in **Controllo** (o in Impostazioni). Un servizio:

- controlla ogni rete Wi-Fi a cui il telefono si collega, anche senza Internet, e scarta i
  risultati se la rete cambia a metà;
- fa un **giro ogni 5-10 minuti**, anche a schermo spento: guarda chi è entrato e chi è uscito, e
  riempie lo storico (a telefono fermo Android allunga da solo l'intervallo fino a circa dieci
  minuti);
- fa un **controllo completo ogni 3 ore** della stessa rete;
- cerca i tracker Bluetooth ogni 15 minuti circa;
- con **Solo sospetti** avvisa con una notifica solo se trova qualcosa da guardare, e non ripete lo
  stesso avviso per 12 ore;
- con **Anche i nuovi** avvisa anche per ogni dispositivo mai visto prima in quella rete, salvo
  quelli che conosci, con una notifica a parte che si può silenziare da sola. Un telefono che cambia
  indirizzo può risultare nuovo più di una volta;
- riparte dopo il riavvio.

Servono il permesso «Posizione» con **Consenti sempre** (se non compare: Impostazioni,
Autorizzazioni, Posizione) e le notifiche accese; mentre è attivo resta una notifica fissa, perché
Android la richiede. Costa batteria. Alcuni telefoni chiudono le app in background: in quel caso
escludi Sentinella dal risparmio energetico, altrimenti lo storico avrà buchi. Nessun avviso non
vuol dire posto sicuro.

## Suoni

Per chi guarda la stanza e non lo schermo, l'app fa brevi beep: due note quando un controllo
avviato da te trova qualcosa da guardare (nessun suono se non c'è nulla: il silenzio non vuol dire
«tutto a posto»), un beep quando «Cerca un obiettivo» segna un riflesso nuovo, la guida di
«Localizza», e il suono di quando, per esclusione, l'apparecchio smette di rispondere.

- Sono accesi di norma; si spengono in Impostazioni o con l'altoparlante nelle pagine che li usano.
- Con il telefono in silenzioso o in vibrazione, e durante una chiamata, tacciono comunque.
- Il volume è quello di musica e video, e non fermano la musica.
- Un beep lo sente anche chi è vicino, o chi ascolta la stanza.
- Il suono delle notifiche, come quelle del controllo continuo, si cambia nelle impostazioni di
  Android.

## Impostazioni e lingua

In **Impostazioni**, in fondo alla barra laterale: Semplice o Tecnica, la lingua, i suoni, le
notifiche, il controllo continuo e il numero di versione.

L'app è in italiano e in inglese. Di norma segue la lingua del telefono (italiano per tutte le
lingue diverse dall'inglese); si sceglie fra **Sistema**, **Italiano** ed **English**, e la scelta
vale anche per esiti e notifiche. Gli indizi tecnici di un dispositivo già salvato restano nella
lingua in cui sono stati scritti fino al controllo completo successivo; titoli, spiegazioni e
consigli cambiano subito.

## Che cosa rileva

| Dove | Che cosa | Come |
|---|---|---|
| Rete Wi-Fi | Telecamere IP, registratori NVR/DVR, videocitofoni | ONVIF (WS-Discovery), RTSP, porte Dahua 37777 / XMeye 34567 / Hikvision 8000 / Reolink 9000, intestazioni e titoli delle pagine web, certificato HTTPS, UPnP, mDNS (anche telecamere HomeKit), servizio PSIA, produttore dal MAC (elenco IEEE, con molti produttori di telecamere) |
| Rete Wi-Fi | Mini telecamere spia P2P | protocollo PPPP/CS2 (UDP 32108), in broadcast e a ogni indirizzo |
| Rete Wi-Fi | Telefoni usati come telecamera | nomi e pagine di app come IP Webcam e DroidCam |
| Rete Wi-Fi | Apparecchi con microfono: altoparlanti smart, assistenti vocali, smart TV, Chromecast, baby monitor | Google Cast, Sonos, AirPlay, Amazon, UPnP MediaRenderer, nomi dichiarati |
| Rete Wi-Fi | Dispositivi smart di tipo non chiaro (Tuya, HomeKit, Matter, ESP, Raspberry Pi), robot aspirapolvere | porta 6668, mDNS, nomi, produttore dal MAC |
| Rete Wi-Fi | Apparecchi comandabili a distanza | Telnet, VNC, desktop remoto |
| Rete Wi-Fi | Possibile intercettazione del traffico | più indirizzi con lo stesso MAC del router |
| Rete Wi-Fi | La rete è cambiata: router diverso, o DNS diversi dalle altre volte | MAC del router e DNS confrontati con i controlli passati della stessa rete |
| Rete Wi-Fi | Rete senza cifratura; rete «gemella» con lo stesso nome ma senza protezione | elenco delle reti |
| Router | Apparecchi raggiungibili da Internet | porte dichiarate via UPnP, in sola lettura |
| Nella stanza | Riflessi che possono venire da un obiettivo | torcia e fotocamera |
| Nei paraggi | Reti Wi-Fi create da telecamere | nome della rete, produttore del punto di accesso |
| Bluetooth | AirTag e accessori Dov'è, AirPods, Google Find Hub, tracker DULT, Samsung SmartTag, Tile, Chipolo, Pebblebee | annunci Bluetooth LE |
| Bluetooth | Dispositivi con nome tipico di telecamere, o che si annunciano con il codice di un produttore di telecamere | nome e dati di produttore nell'annuncio |
| Bluetooth classico | Apparecchi che si dichiarano microfono o videocamera, o con nome da telecamera | ricerca attiva a richiesta, classe dichiarata |

Ogni dispositivo della rete finisce in elenco. Quelli di cui non si capisce nulla sono mostrati
come **non identificati**, non come innocui. Ogni segnalazione elenca gli indizi; una sola porta
aperta dà «da verificare», non «telecamera». Il nome con cui un apparecchio si presenta aiuta a
capire che cos'è, ma non cancella mai un sospetto.

L'app legge solo ciò che i dispositivi dichiarano da soli. Non prova password e non accede a nessun
apparecchio: la pagina di amministrazione si apre solo se la apri tu. Gli unici comandi che manda a
un apparecchio altrui sono far suonare un tracker (e smettere), quando tocchi tu il pulsante, e,
se lo chiedi tu, la richiesta di accoppiamento di Android.

## Che cosa non può rilevare

L'esito migliore è «Nessun sospetto trovato». Non significa che il posto sia sicuro.

- Telecamere e registratori spenti, o che registrano su scheda di memoria senza rete: in rete non
  compaiono. «Cerca un obiettivo» può trovarne il riflesso, ma non sempre.
- Apparecchi collegati con una SIM, a un'altra rete Wi-Fi o a una VLAN separata: come sopra.
- Dispositivi su reti che isolano i client (frequente in alberghi e locali): l'app lo dichiara come
  «controllo incompleto».
- Microfoni e registratori senza radio.
- Tracker vicini al proprietario nel tempo: cambiano indirizzo ogni 15 minuti circa. Si può
  seguire solo un tracker lontano dal proprietario, per circa 24 ore.
- Reti molto grandi (più di 1022 indirizzi): viene controllato solo il blocco del telefono, e
  l'esito lo dice.
- Con una VPN in modalità «blocca le connessioni senza VPN» la scansione può fallire.
- Il segnale dei dispositivi collegati al router: il telefono non può misurarlo. Sul radar stanno
  sul bordo, e «Localizza» li cerca per esclusione, a meno che lo stesso apparecchio trasmetta un
  suo segnale; l'abbinamento a volte è solo probabile.
- Da che parte arriva un segnale: il radar lo dice solo in «Localizza», dopo che ti sei girato.
- Ciò che accade quando nessun controllo è in corso: lo storico lo segna «non controllavo».

Per questo nell'app c'è sempre la sezione Stanza, e nella guida il capitolo
[Che cosa non vedo](guida.md#che-cosa-non-vedo).
