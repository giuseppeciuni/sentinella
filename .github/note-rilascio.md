**English** · [Italiano](#italiano)

Sentinella {{VERSIONE}} is an Android app for checking a place where you are staying, such as a
rented flat or a hotel room, for devices that could invade your privacy: cameras and other
devices on the Wi-Fi network, open ports on the router, Bluetooth trackers, and the reflection of
a camera lens under the torch. For every device found there is a card with all its technical
details; for those on the network also ping, open ports, the route to them, and the steps to pause
their Internet or block them from the router, which does it with its own password. Everything
stays on the phone: no account, no statistics, no server.

This is a trial version. It has been tried mostly on a PC, with simulated devices, and only in
part on one real phone. Please report problems through GitHub Issues.

**Install**: download `Sentinella.apk` from the Assets below (Android 8 or later, about 1 MB)
and follow the steps in
[Installation](https://github.com/giuseppeciuni/sentinella/blob/main/README.md#installation).
Google Play Protect will warn that the app was built for an older version of Android: that is
deliberate, because newer targets hide the hardware addresses of the devices on the network, and
the app could no longer recognise them. A version installed from a trial APK of the developer is
signed with another key: uninstall it first (its saved data are lost).

**Limits**: the best result is "Nothing suspicious found", which does not mean that there is nothing.
The app cannot see devices that are switched off, record to a memory card, use a SIM card or
another network, or microphones without a radio. It reads what devices declare about themselves
and never tries passwords. Use it only in places where you are staying and on your own devices;
laws differ from country to country.

**Check the file**

- SHA-256 of `Sentinella.apk`: `{{SHA256}}` (also in `Sentinella.apk.sha256`)
- SHA-256 of the signing certificate: `{{CERTIFICATO}}`

Every published version is signed with the same certificate. With the Android SDK:
`apksigner verify --print-certs Sentinella.apk` must show the same certificate digest
(lower case, without colons).

---

## Italiano

Sentinella {{VERSIONE}} è un'app Android per controllare il posto in cui ti trovi, come un
appartamento in affitto o una camera d'albergo, e cercare apparecchi che possono violare la tua
riservatezza: telecamere e altri dispositivi nella rete Wi-Fi, porte aperte dal router, tracker
Bluetooth, il riflesso di un obiettivo sotto la torcia. Ogni cosa trovata ha una scheda con tutti i
dati tecnici; per chi è nella rete anche ping, porte aperte, percorso, e i passi per sospendergli
Internet o bloccarlo dal router, che lo fa con la sua password. Tutto resta sul telefono: nessun
account, nessuna statistica, nessun server.

È una versione di prova. È stata provata soprattutto su un PC, con apparecchi simulati, e solo in
parte su un telefono vero. I problemi si segnalano nelle Issues di GitHub.

**Installazione**: scarica `Sentinella.apk` dagli Assets qui sotto (Android 8 o successivo, circa
1 MB) e segui i passi di
[Installazione](https://github.com/giuseppeciuni/sentinella/blob/main/README.it.md#installazione).
Google Play Protect avviserà che l'app è stata creata per una versione precedente di Android: è
voluto, perché con una versione più recente Android nasconde gli indirizzi degli apparecchi della
rete e l'app non potrebbe più riconoscerli. Una versione installata da un APK di prova dello
sviluppatore è firmata con un'altra chiave: va prima disinstallata (i suoi dati si perdono).

**Limiti**: l'esito migliore è «Nessun sospetto trovato», che non vuol dire che non ci sia nulla.
L'app non vede gli apparecchi spenti, quelli che registrano su una scheda di memoria, che usano
una SIM o un'altra rete, né i microfoni senza radio. Legge ciò che gli apparecchi dichiarano di sé
e non prova mai password. Usala solo nei posti in cui stai e sui tuoi apparecchi; le leggi
cambiano da paese a paese.

**Controlla il file**

- SHA-256 di `Sentinella.apk`: `{{SHA256}}` (anche in `Sentinella.apk.sha256`)
- SHA-256 del certificato di firma: `{{CERTIFICATO}}`

Ogni versione pubblicata è firmata con lo stesso certificato. Con l'SDK Android,
`apksigner verify --print-certs Sentinella.apk` deve mostrare la stessa impronta del certificato
(in minuscolo, senza i due punti).
