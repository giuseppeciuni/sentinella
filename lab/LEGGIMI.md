# Laboratorio

Prove dell'app intera su un PC, senza telefono e senza Android SDK: le pagine vere, disegnate
da Android 14 dentro [Robolectric](https://robolectric.org), e i cicli di vita di fotocamera,
video, Bluetooth e controllo continuo, guidati a mano. Il laboratorio compila i sorgenti e le
risorse di `../app` così come sono e salva le schermate come PNG.

Non fa parte del build dell'APK: ha un suo `settings.gradle` e il `settings.gradle` del progetto
non lo nomina. Il codice delle prove non segue le regole di stile dell'app (può usare lambda);
`tools/Controlli.java` non lo controlla.

## Avvio

Serve un JDK 17 o 21 e Gradle 8.13 (se mancano, `. tools/strumenti.sh` li procura). Dalla
cartella del progetto:

```
gradle -p lab test
```

La prima volta scarica da Maven Central e da Google qualche centinaio di MB (Robolectric, le
librerie di Android 14 e 15, aapt2); poi bastano `--offline` e qualche minuto. Alla fine scrive
`Prove: N, superate N, fallite 0`.

Una classe sola, oppure una prova sola:

```
gradle -p lab test --tests '*.Room'
gradle -p lab test --tests '*.Room.pdf'
```

Su GitHub il job `schermate` di `.github/workflows/apk.yml` fa lo stesso e allega le schermate
all'esecuzione (artefatto `schermate`, tenuto 7 giorni). Se fallisce, l'APK viene prodotto lo
stesso.

## Guardare le schermate

Le immagini finiscono in `lab/build/schermate/`, mai in git: un PNG per pagina, con il nome
dato nella prova (`Shot.take(activity, "z1-check-tutta", true)`; `true` allunga l'immagine fino a
contenere tutta la pagina). Si aprono con qualunque visore. Lì c'è anche il PDF di un
resoconto vero (`63-resoconto.pdf`). Se una prova fallisce, il perché è in
`lab/build/reports/tests/test/index.html`.

## Le classi

- `Aiuti`: prepara il telefono finto (permessi, posizione e Bluetooth accesi, animazioni
  istantanee) e trova nella pagina un testo, un pulsante per la sua descrizione, un campo.
- `Fake`: dati finti costruiti con il motore vero (due giorni di controlli, reti, Bluetooth) e
  accesso ai campi privati.
- `FakeLens`, `FakeYuv`: una fotocamera finta che registra ogni richiesta.
- `FotoFinte`: quattro foto da 8 megapixel disegnate alla prima richiesta.
- `Shot`: salva la schermata.
- Le altre sono prove, una classe per argomento; il commento in cima dice che cosa proteggono.
  Sono poche di proposito (100, regola del proprietario): una prova nuova solo per un
  comportamento che, rotto, farebbe male. La tabella è in `docs/collaudo.md`.
- `Shot.take` misura la prima `ScrollView` che trova: nel guscio la pagina deve venire prima
  della barra laterale, che ha la sua (`docs/trappole.md`, Sezioni e guscio).

Una prova nuova va in `src/test/java/com/ciunix/sentinella/`, con le stesse annotazioni delle
altre (`@RunWith(RobolectricTestRunner.class)`, `@Config(sdk = 34, qualifiers = ...)`,
`@GraphicsMode(GraphicsMode.Mode.NATIVE)`) e `Aiuti.prepara()` prima di aprire una pagina.

## Limiti

- Niente fotocamera, torcia, microfono, Bluetooth vero, Wi-Fi vero: i loro richiami si chiamano
  a mano (vedi `FakeLens`, `RingLab`, `LettoreVideo`). Una prova verde dice che l'app reagisce
  bene a ciò che il test simula, non che un telefono si comporti così.
- Il tempo è fermo: `SystemClock` avanza solo quando la prova lo fa avanzare, e i lavori in
  attesa sul thread principale partono solo con `ShadowLooper.idleMainLooper()`.
- Il disegno è quello di Android 14 su PC: caratteri e misure possono differire di poco da un
  telefono. Le schermate servono a vedere la pagina, non a misurarla al pixel.
- Solo Android 14. Per provare il comportamento di un Android più vecchio la prova fa credere
  al codice di esserci, cambiando `Build.VERSION.SDK_INT` (vedi `LensLife.androidOtto`).
