**English** · [Italiano](README.it.md)

# Sentinella

Sentinella is an Android app for people sleeping somewhere that is not their own: a holiday
flat, a hotel room, a rented room. It helps you look for hidden cameras, microphones and trackers,
and it tells you plainly what it found and what it could not check.

**In a hurry?** [Install it](#installation) · [If you find something](#if-you-find-something) ·
[First check in five minutes](#first-check-in-five-minutes) ·
[What it cannot do](#what-it-cannot-do) · [Manual](docs/en/manual.md) · [Guide](docs/en/guide.md)

| Check | Wi-Fi | Locate | Guide |
|---|---|---|---|
| <img src="docs/immagini/en-check.png" width="190" alt="Check section: a warning that something suspicious was found, a small radar and the number of things to look at in the Wi-Fi section"> | <img src="docs/immagini/en-wifi.png" width="190" alt="Wi-Fi section: a radar with the devices on the network, a camera marked in red on the rim and the Locate button"> | <img src="docs/immagini/en-locate.png" width="190" alt="Locate page: a large radar with an arrow pointing to where the signal of a camera comes in stronger"> | <img src="docs/immagini/en-guide.png" width="190" alt="Guide section: the chapter list, with If you find something at the top in red"> |

<sub>Screens drawn on a computer with made-up devices and names, not taken on a real phone.</sub>

## What it does

The app looks at the Wi-Fi network the phone is connected to, its router, the Wi-Fi networks and
Bluetooth signals nearby; with the torch and the camera it helps you look for the glint of a lens;
it walks you through the room and writes a PDF report. And the devices that are yours, from the TV
to the air conditioner, it can control like a remote. Two views, **Simple** (big icons, few
words) and **Technical** (addresses, ports, signal strength, channels), and two languages, English
and Italian. A side bar leads to the sections; a number on each icon says how many things there
are to look at.

| Section | What you find there |
|---|---|
| **Check** | The outcome in plain words, a small radar, a card for each section, what could not be checked and how to fix it, the history of the Bluetooth devices and trackers heard in the last seven days, network by network, with the trackers heard on two networks at the top, the positions where the phone heard each thing (50 at a time, those following you first), the continuous check. |
| **Wi-Fi** | *Connected*: every device on the network, suspicious ones first, with its name, maker and clues; “I know it”; what the router leaves “Open to the Internet”. *Nearby*: the networks around you, on the radar or as waves. *Activity*: who joins and leaves the network. |
| **Bluetooth** | Devices announcing themselves over Bluetooth that are not trackers. Those to look at come first: a camera-like name, or a camera maker's code. |
| **Trackers** | “Search for trackers now”, trackers that might follow you on top (heard in different Wi-Fi places, or more than 1.5 km apart by GPS), “I am in another place”, “Make it ring” for those that allow it and, with its key, for your own Tile, “Read with NFC” for a tracker you found. |
| **Room** | “Find a lens” with torch and camera, the guided check in ten stops with its PDF, “Look closely”, a radar of what transmits strongly enough to be in this room. |
| **Guide** | Eleven chapters, “If you find something” first. The **?** at the top of each page opens the chapter for that page. |
| **Locate** | From any row: a large radar for one thing, to walk up to it; “Which way?” to find the direction by turning around; for devices the phone cannot hear, a search by unplugging one thing at a time. |
| **Every card** | Tap any row (network device, Bluetooth device, network, tracker) for its card: what it is, “Locate”, what to do. “Technical information” always gives every detail at expert level, with “Copy all”. For network devices, “Ping” (does it answer, how fast; with a beep that helps you find its plug), “Ports and protocols” (which ports are open and what speaks there) and “Route” (the path from the phone to it, inside the local network only); “Pause its Internet” and “Block from the router”, which the router does with its own password, with the steps to follow; “Remove from the list” for what has left. For a Bluetooth device that is not a tracker, “Pair”, through Android's own window, after a warning, and “Unpair”. |
| **Remote control** | From the card of a device that is yours. On the home network: Samsung, LG, Philips, TCL and Android TVs, Chromecast, Roku, stereos by Yamaha, Bose, Denon and with DLNA, air conditioners by Daikin, with Gree's module or with ECHONET Lite, Shelly and Tasmota switches. Over Bluetooth, for paired devices: the standard commands and the buttons you make yourself, with the maker's codes. Never through a maker's servers: almost all other air conditioners can only be controlled from their own app. |
| **Settings** | Simple or Technical, language, sounds, notifications, the continuous check, the version number. |

Every function in detail is in the [manual](docs/en/manual.md).

## What it cannot do

The best outcome is “Nothing suspicious found”. It never means the place is safe.

- Cameras and recorders that are **off** or record to a **memory card** do not show up on the
  network. “Find a lens” may catch their glint, but not always, and it can miss the smallest
  lenses, those covered or behind dark glass. Every glint is something to check, not a camera.
- Devices with a **SIM card**, on another Wi-Fi network or on a separate part of the network stay
  invisible. Many hotels isolate guests from each other: the outcome then says “incomplete check”.
- **Microphones and recorders with no radio** transmit nothing: no app can detect them.
- The radar tells **how close** a signal is, never in metres, and not which way it comes from.
- Trackers near their owner change identity every 15 minutes or so; some trackers can only be made
  to ring by their owner.
- It sees what happens while it is checking. The continuous check fills the gaps, not all of them.

That is why the app always asks you to look at the room too. The full list is in the manual and in
the Guide chapter [What I cannot see](docs/en/guide.md#what-i-cannot-see).

## Installation

Sentinella is not on the Play Store: you install the file yourself. The reason is in
[warnings you may see](#warnings-you-may-see).

### What you need

- An Android phone with **Android 8 or later**. About 1 MB of space. No account.
- For everything to work: Wi-Fi, Bluetooth, the phone's location turned on; a camera with a torch
  for “Find a lens”.

### Steps

1. On the phone, open the **[Releases page](https://github.com/giuseppeciuni/sentinella/releases)**.
   The newest version is at the top; it may be marked “Pre-release” while it is a trial.
2. Under **Assets**, tap **`Sentinella.apk`** to download it. You do not need a GitHub account.
   (Files under the *Actions* tab are visible only to people logged in to GitHub: everyone else
   gets a 404 page. Use Releases.)
3. Open the downloaded file, from the browser's notification or from *Downloads*.
4. If Android says the browser or the file manager is not allowed to install apps, tap
   **Settings**, turn on **Install unknown apps** for that app, and go back.
5. Tap **Install**, then **Open**. When the app asks for **Location**, allow it: the
   [permissions](#permissions) section says why.

### Warnings you may see

The exact wording and buttons change from phone to phone.

- **“This app was built for an older version of Android and does not include the latest privacy
  protections”** (Google Play Protect). Tap **OK** to go on. It is deliberate: Sentinella declares
  an older Android version (target 29) because, from the next one, Android hides the hardware
  addresses of the devices on the network, and the app could no longer recognise them. For the
  same reason it cannot be on the Play Store.
- **Play Protect may offer to send the app to Google for a scan.** It is up to you; either answer
  lets you install.
- **Unknown app warnings** from the browser or the file manager: see step 4.

### Brazil, Indonesia, Singapore and Thailand

Since 30 September 2026, in these four countries, certified Android phones install apps from
developers not verified by Google only in two ways. The developer of Sentinella is not verified yet.

- **Google's advanced flow**: turn on developer options, answer a short check that nobody is
  pressuring you, restart and unlock the phone, come back after a one-time wait of 24 hours, and
  confirm. After that the warning has an **Install anyway** button.
- **ADB** from a computer, which is exempt: `adb install Sentinella.apk`.

Google says it will extend this to the whole world in 2027, without a date. Elsewhere it does not
apply today. Sources: [developer verification](https://developer.android.com/developer-verification),
[its FAQ](https://developer.android.com/developer-verification/guides/faq),
[Play Protect warnings](https://developers.google.com/android/play-protect/warning-dev-guidance).

### Updating

Download the new `Sentinella.apk` from Releases and install it over the old one: names, history
and checks stay. If you installed one of the earlier trial files (for example `app-debug.apk`),
it was signed with another key and Android will refuse the update: uninstall it first. Its data are
lost.

### Removing

Uninstall it like any app (*Settings › Apps › Sentinella › Uninstall*). Everything it saved goes
with it, because it keeps its data only in its private storage and out of phone backups. PDFs and
pictures you saved to a folder of your choice stay there.

## First check in five minutes

1. Connect the phone to the place's **Wi-Fi**, the one you were given with its password.
2. Open Sentinella and tap the big round **Check** button. It takes about a minute: network,
   nearby networks and Bluetooth.
3. Read the outcome, then open what is under **To look at**, red first. Tap a row to see what it
   is, the clues and what to do. Mark your own things with **I know it**.
4. Go to **Trackers** and tap **Search for trackers now**. If in doubt, search again.
5. Go to **Room**, dim the lights and tap **Find a lens**. One object at a time, from half a metre:
   whatever faces the bed, the shower and where you get changed.

If you have ten more minutes, the **guided check** in *Room* takes you through ten stops and gives
you a PDF. Before going to sleep you can turn on the **continuous check** in *Check*.

## Permissions

| Permission | Why |
|---|---|
| Location (precise) | Android requires it to read Wi-Fi networks and Bluetooth signals. The app does not use GPS and does not record where you are. The phone's location must be on too. |
| Location “Allow all the time” (optional) | To search for trackers and read the network name with the app closed, for the continuous check. |
| Bluetooth | To hear trackers and nearby devices; to connect only when you ask: to make a tracker ring, to pair a device, to read its public details, to control one that is yours. |
| Wi-Fi and network | To know the current network and list the nearby ones. |
| Internet | To talk to the devices on the local network. No outside server. |
| Notifications | To warn you when the continuous check finds something. |
| Camera | To look for lens glints and take the photos of the guided check. Asked only there. |
| NFC | To read a tracker you found or a tag held to the phone, only from the “Read with NFC” page. Not asked: Android grants it by itself. Without NFC the page says so. |
| Vibration | To make the phone vibrate while it rings for “Ring the phone from its button”. Not asked: Android grants it at install. |
| Foreground service, start at boot, wake lock | The continuous check. |

The compass and the motion sensor used by *Locate* need no permission.

## Privacy

- No account, no statistics, no server. Nothing leaves the phone unless you share it yourself.
- The app talks only to the devices on the Wi-Fi network the phone is connected to, router
  included; “Route” never goes beyond it. It connects over Bluetooth only when you ask: to make a
  tracker ring, to pair a device through Android's window, to control one that is yours, or to read
  the few details any device shows to everybody (name, maker, battery).
- Camera images stay on the screen. Only the photos and pictures you choose to save are kept,
  in the app's private storage, not in the gallery, and out of phone backups.
- To the router it asks only reading questions, and it never tries passwords. It sends commands only
  to the devices you say are yours, one for each tap of yours, and only inside the home network.

Details in the Guide chapter [Your data](docs/en/guide.md#your-data).

## If you find something

Your safety first, then the evidence.

1. **In danger? Move away and call the emergency number:** **112** anywhere in Europe; elsewhere
   the local number.
2. **Afraid of someone close to you?** They may notice you are searching. Talk first to someone who
   can help. In Italy, **1522** (violence and stalking) is free and open at all hours.
3. **Do not touch it and do not take it apart:** the evidence is lost and you can get hurt.
4. **Photograph it as it is**, with the spot where it sits.
5. **Cover the lens** with a cloth or a sticker.
6. **Hidden camera?** Call 112 and leave everything as it is until help arrives.
7. **Tell your host** or the booking platform. The guided check's PDF can go with your message.

What to do for each kind of finding (microphone, tracker, a tracker following you, trap network,
device open to the Internet) is in the Guide chapter
[If you find something](docs/en/guide.md#if-you-find-something).

## Documents

- [Manual](docs/en/manual.md): every page and function in detail.
- [Guide](docs/en/guide.md): the guide inside the app, chapter by chapter.
- [Development](docs/en/development.md): how to build it and run the checks
  ([Italian, more detailed](docs/sviluppo.md)).
- Italian versions: [README](README.it.md), [manuale](docs/it/manuale.md),
  [guida](docs/it/guida.md).

## Lawful use and disclaimer

Use Sentinella only to check places where you are staying and devices of your own. It reads what
devices announce about themselves; it never tries passwords, never jams signals and never gets
into another device. Use the remote control only on devices of your own, or with their owner's
permission. Look for open ports, and above all for all of them, only on devices of your
own or of the place where you are staying. Laws on privacy, recording and radio differ from
country to country: you are responsible for how you use it. The app comes with no warranty: a
check can miss things and can raise false alarms. Product and company names belong to their
owners; Sentinella is not affiliated with any of them.

## State of the project

Version **3.2-prova**, a trial version. The engine is tested on a computer against fake devices,
routers and cameras; the screens are drawn and checked on a computer, without a real camera, torch
or Bluetooth. Earlier versions were tried in part on one real phone; this one only on a computer.

It has never been tried:
- on real routers, for “Open to the Internet” and for the steps of “Pause its Internet” and “Block
  from the router”, which come from the public pages of makers and operators;
- with real devices, for “Pair”, “Unpair”, “Ping” and “Remote control”, of any maker;
- with real trackers, for “Make it ring”, and with a real Tile;
- with many different phone cameras.

Problems and questions: [GitHub Issues](https://github.com/giuseppeciuni/sentinella/issues).

## Licence

No licence has been chosen yet. Until then all rights are reserved: you may read the code and
install the app for your own use, but not redistribute it.
