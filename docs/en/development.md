# Developing Sentinella

A short guide for contributors. The full technical notes, the project rules and the history of
mistakes are in Italian: [docs/sviluppo.md](../sviluppo.md) (technical choices, source files,
tests, keys), [AGENTS.md](../../AGENTS.md) (rules and commands), and
[mappa.md](../mappa.md), [trappole.md](../trappole.md), [ricette.md](../ricette.md),
[collaudo.md](../collaudo.md) in `docs/`. What the app does for its users is in the
[README](../../README.md).

## The rules that never change

The app observes and never attacks. It never tries or guesses a password, never jams a signal,
never changes a device or a setting that belongs to someone else (the only exceptions: four
read-only questions to the router; the ring that trackers offer to anyone; and, when the person
asks, reading what a Bluetooth device shows to everybody, or pairing it through Android's own
window). Pausing the Internet of a device or blocking it is done by the router, on its own page and
with its password, by the person: the app only gives the steps. It never says that a place is
"safe": the best result is "Nothing suspicious found". Nothing leaves the phone unless the person
shares it: no server, no statistics, no library that phones home.

Technically: plain Java 11 on the Android framework, with no libraries, no AndroidX, no Kotlin,
no XML layouts (pages are built in code). `targetSdk` stays 29 on purpose: from 30 Android hides
the hardware addresses of the other devices on the network. That is why the app is not on the
Play Store. The code style (no lambdas, no ternary operator, no diamond, lines of at most 100
characters) is checked by a tool; comments and commit messages are in Italian.

## How the code is divided

All sources are in one package, `app/src/main/java/com/ciunix/sentinella`.

- The **engine**: every class whose Javadoc ends with "Nessuna classe Android: tutto si collauda
  su un PC" ("no Android class: everything is tested on a PC"). It imports nothing from Android
  and receives a `Lang` to write its texts in Italian and English. Scanner, verdict, advice,
  router questions, RTSP client, reflection engine, guided room check, PDF, the guide.
- The **Android side**: activities, the background service, Bluetooth, camera and torch, pages
  and the radar views. Screen texts are in `res/values/strings.xml` (Italian) and
  `res/values-en/strings.xml` (English), with the same keys in the same order.

## Build

With Android Studio: open the folder, then **Build > Build APK(s)**. From the command line, with
Gradle 8.13, JDK 17 and Android SDK 35: `gradle assembleDebug`. The APK is in
`app/build/outputs/apk/debug/`. It is signed with `app/sentinella.keystore`, whose password is
public: such APKs are for testing only.

Published APKs are signed with a private key that only the owner has, by
`.github/workflows/release.yml` when the owner pushes a tag `v<versionName>`. `gradle
assembleRelease` refuses to run without that key.

## Checks

From the project folder, with a JDK 17 or 21 (on Linux, `. tools/strumenti.sh` downloads one into
a cache if it is missing):

```
java tools/Controlli.java
```

checks the project rules in a few seconds (both languages aligned, style, permissions, engine
without Android, links between documents). Run it before every commit.

The engine and its test suites need only a JDK:

```
SRC=app/src/main/java/com/ciunix/sentinella; OUT=$(mktemp -d)
javac --release 11 -Xlint:all -encoding UTF-8 -d $OUT \
  $(grep -l "Nessuna classe Android" $SRC/*.java) test/*.java
for f in test/*Test.java; do
  java -cp $OUT com.ciunix.sentinella.$(basename $f .java) || echo "$f FAILED"
done
```

`gradle -p lab test` opens the real screens on a simulated Android (Robolectric) and saves
pictures in `lab/build/schermate/`; see `lab/LEGGIMI.md`. No test here has a real camera,
torch or Bluetooth radio: say "tested on a PC only" when that is the truth.

GitHub Actions runs the same checks on every push.

## Contributing

Open an issue on GitHub first, describing what you would like to change. Texts that people read
always change in both languages. Until the owner chooses a licence, all rights are reserved.
