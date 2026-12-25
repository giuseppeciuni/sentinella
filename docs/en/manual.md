**English** · [Italiano](../it/manuale.md)

# Sentinella manual

Every page and function of the app, section by section. To install it, and for what to do if you
find something, start from the [README](../../README.md); the steps to follow with the app in your
hand are in the [guide](guide.md); how it is built and tested is in
[development](development.md).

## Contents

1. [How the app is laid out](#how-the-app-is-laid-out)
2. [Check](#check)
3. [The radar and the waves](#the-radar-and-the-waves)
4. [Wi-Fi](#wi-fi)
5. [Bluetooth](#bluetooth)
6. [Trackers](#trackers)
7. [Room](#room)
8. [Locate](#locate)
9. [The card of every thing](#the-card-of-every-thing)
10. [Remote control](#remote-control)
11. [Continuous check](#continuous-check)
12. [Sounds](#sounds)
13. [Settings and language](#settings-and-language)
14. [What it detects](#what-it-detects)
15. [What it cannot detect](#what-it-cannot-detect)

The permissions and why each is needed are in the README, under
[Permissions](../../README.md#permissions).

## How the app is laid out

The app has two views, switched with one tap (the icon at the top of every page, or Settings):

- **Simple**: big icons, few words, an outcome written the way a person would say it.
- **Technical**: IP and MAC addresses, ports, signal strength in dBm, channels.

A dark side bar, always on the left, leads to six sections, one per means of searching: **Check**,
**Wi-Fi**, **Bluetooth**, **Trackers**, **Room**, **Guide**; at the bottom, **Settings**. Each
section's icon carries the number of things to look at, red if something is suspicious, amber if
it is to be checked. The button at the top opens the bar wide, with full names, the network, the
continuous check and Simple/Technical. On narrow screens, or with very large text, the narrow bar
disappears and opens from the button at the top left. Every thing found belongs to one section
only, so the numbers never count the same thing twice.

Every row has a round **Locate** button on its right; tapping the row opens the
[card](#the-card-of-every-thing) of that thing.

The **Guide** holds the explanations and tutorials in eleven chapters, “If you find something” first;
the **?** at the top of every page opens the chapter for that page. The pages keep only the few
lines that, if removed, would mislead or put someone at risk: the outcome never says “safe”, a
camera comes with “Do not touch it: photograph it and cover it”, and the flashes come with their
warning.

## Check

At the top, the outcome in the engine's words and a small radar with what the last check saw;
below, a card for each section with its number and the first names; what could not be checked,
with how to fix it (Wi-Fi, Bluetooth, location, the “Location” permission); the
[history](#history) and the [continuous check](#continuous-check).

The best outcome is “Nothing suspicious found”, or “Nothing suspicious found, but the check is
incomplete” when something could not be looked at. It never means the place is safe.

When a check you started finds something to look at, the app plays two notes; if there is
nothing, it stays quiet (see [Sounds](#sounds)).

### History

The **History** card in Check shows who the app heard in the last seven days, split by Wi-Fi
network. Every network the phone has been on has a card: the last time you were there and how many
trackers, Bluetooth devices and network devices it heard. **No Wi-Fi**, at the bottom, gathers what
it heard while the phone was not on any network.

At the top, **“… may be following you”** appears for every tracker heard on two different
networks, for example at home and at a hotel: one that stays in one place usually belongs to
someone else, one that goes with you from place to place does not. It needs checking: it may
belong to someone travelling with you. “No Wi-Fi” does not count, nor do trackers you marked as
yours.

Tapping a network shows, day by day, what happened there: Bluetooth devices and trackers, together
with who joined and left the network as in [Activity](#activity). Each row gives the last time it
was heard, what it is, for how long if over a minute and, in the last hours, how long ago (“5 min
ago”). **Trackers only** and **Network only** filter. Read it with these caveats:

- The app listens in the Wi-Fi, Bluetooth, Trackers and Room sections, in “Locate” and at every
  check; not in Check or in the Guide. With the app closed it hears only trackers, and only with
  the [continuous check](#continuous-check) on: about ten seconds every 5-15 minutes.
- It says when it heard a device, not when the device arrived or left. An empty day means it was
  not listening, or heard no one.
- Phones and many trackers change address about every quarter of an hour: the same device can
  have several rows, and a tracker that changes address between places does not trigger “may be
  following you”.
- The network says where the phone was, not the device.
- Only what is in the last check opens its card.

The history stays on the phone and deletes itself after seven days. **Clear the history** removes
the Bluetooth devices and trackers of every network at once; who joined and left the network stays
in Activity. **Clear this network's history**, inside a network, removes everything heard there,
joins and leaves included; the names you gave stay.

## The radar and the waves

At the top of every section there is a dark, live radar. You are at the centre; the distance from
the centre is the strength of the signal, on the same four rings as the words: “a few steps
away”, “in the room”, “nearby”, “far away” (in the technical view from -55, -70 and -85 dBm).
Never metres: strength also depends on walls, bodies and antennas.

- **The radar tells how close, not which way**: a phone does not know where a signal comes from
  until you turn around. That is why there is no compass and no sweeping hand, only a widening
  pulse, and where a dot sits along its ring means nothing: it only keeps dots apart and still
  while signals change. The direction is found in [Locate](#locate).
- **The phone cannot hear devices connected to the router**: Android only hears the router. They
  sit hollow on the rim, “distance cannot be measured”. They move inwards only if the app works out
  that the same device also sends a Bluetooth or Wi-Fi signal of its own (the same address but for
  the last digit, or its address in the network name). Sometimes the match is only **probable**
  (an identical, rare name), and Locate says so.
- **Colours**: red and amber, to look at; green, yours or known; grey, the rest. Colour is never
  alone: the icon also carries a mark (“!” or a tick).
- **Waves**: in the Wi-Fi (nearby networks) and Bluetooth sections, two buttons in the corner
  switch from the radar to waves: each signal is a curve, taller the stronger it is; in the
  technical view each network sits on its channel, as wide as the band it uses, with a dBm scale.
- Bluetooth updates **live** (some devices only make themselves heard every couple of seconds);
  Wi-Fi networks **about every half minute**: Android allows four scans every two minutes. The
  network the phone is connected to is the exception, read again every 3 seconds or so.
- There is one listener for all pages, and it stops when the app is not on screen.

### Positions

The **Positions** card in Check shows where the phone was when it heard each thing. The app notes
the position at every check, for the network, for the things found and for the devices around,
and from live listening at most once a minute. Location must be on, with a reading from the last
five minutes: without one, nothing is noted.

- The list shows **50 things at a time**: first the trackers following you, the farthest first,
  then the other trackers, things to be checked, the networks of the checks and other devices.
  Each row says in how many areas of about a kilometre and how many times it was noted, and when
  last.
- Tapping a thing shows its positions, most recent first: when, how precise (± metres, GPS or
  network), how many times it was heard there, the coordinates and **Copy the coordinates**.
- A position is **the phone's**, not the thing's: the thing was within a few tens of metres. The
  neighbour's headphones heard all night make one row per day.
- Positions are kept up to one year. For now the coordinates are not protected by fingerprint,
  and they cannot be deleted from the app: that comes in the next versions.

## Wi-Fi

Three tabs: **Connected**, **Nearby**, **Activity**.

### Connected

Every device connected to the Wi-Fi network appears with an icon, a readable name, its maker and
its state (on the network, gone, suspicious, unidentified), those to look at first.

- **Name**: taken from what the device declares by itself, that is mDNS, UPnP, NetBIOS, the
  router's DNS and the title of its web page. If no source answers, the app uses the brand
  (“Intel device”) or a guess labelled as such (“Maybe a phone”). The name is chosen by whoever
  set the device up: it helps tell what it is, but it never removes a suspicion.
- **Maker**: from the first digits of the MAC address, using the public IEEE list built into the
  app. No request leaves the phone. A randomly generated MAC (the privacy feature of modern
  phones) has no maker.
- **Full check**: takes about a minute and asks every device.
- **Quick refresh** (“Refresh in 10 seconds”): tells who is there and who left, and asks only the
  new devices.
- **You do not know them yet**: usually other people's phones and computers. Devices the app
  cannot make sense of are shown as **unidentified**, not as harmless.

### “I know it”

On any device you can tap **I know it** and give it a name and a type. From then on it is no
longer reported (“It's normal” or “It's mine, stop reporting it”; undo with “I changed my mind”
or “I no longer know it”). This census goes by **MAC address**: if another device takes the same
IP, it inherits neither the name nor the trust. A random MAC may change: the device then shows up
as new. The census lives in a private file of the app, excluded from backups: if you uninstall
the app, it is gone.

Whatever was understood about a device stays in the census: if an answer is lost in a later check,
a camera already recognised stays a camera.

### Open to the Internet

During the full check the app asks the router, through UPnP and **read-only**, which ports it
leaves open to the Internet and towards which device. The router says so: the app does not try
from the Internet.

- It reports, even if it is yours, anything that can film, listen or store files, and anything it
  cannot recognise; on any device, a port usually used for video, an administration page or remote
  control. Ports that consoles, calls and file sharing open by themselves are only listed.
- If the router itself sits behind another network, openings are listed without a warning: they
  are usually not reachable from the Internet.
- If the router hides part of the list, or does not show it, the app says so: it does not know
  whether ports are open.
- If the router declares its IPv6 filter off, a device with a public IPv6 address can be reached
  from the Internet even with no open ports, and the app reports it.
- Besides finding the router and reading its description, the app can ask it only four questions,
  all of them reading, and no commands: it is unable to change it.
- If the router is silent, or the list is empty, **that does not mean nobody can watch from
  outside**. Many routers have the feature off, ports opened by hand may be missing, and many
  cameras connect by themselves to their maker's service.

### Administration page

If a device has a web management page, the app opens it inside itself, only when you open it.
Mini P2P cameras usually have none: they are run from their maker's app.

- The app **never tries passwords**: if a login is needed, you type it. Go in only if the device
  is yours or you were given access.
- The page can talk **only to that device**: if it redirects to an outside site, the app does not
  open it. The phone must be on the same Wi-Fi.
- It runs in a **separate process** from the app. When you close it, cookies and cache are
  deleted.

### Pause its Internet, Block from the router, Remove from the list

On the card of every device on the network, under **On the network**.

- **Pause its Internet**: the device no longer reaches the Internet through that router; it usually
  stays on the network.
- **Block from the router**: the router usually no longer lets it on the network; some only take its
  Internet away, and the steps say so.

The **router** does both, with its password and on its own page: the app changes nothing, neither
in the router nor in the device. It gives you the address to look for, ready to copy, and where to
tap. For some twenty brands and operators (FRITZ!Box, TIM, Vodafone, Sky, WINDTRE, TP-Link, ASUS,
NETGEAR and others) it has the steps in the words of their help pages; for the others, including
most Fastweb routers, the steps that work almost everywhere. Then it opens the router's page. If
the router is not yours, ask your host.

- With a camera, **evidence first**: whoever watches may notice it went offline.
- Either way the device stays on, and if it records on a memory card it goes on.
- An address made up by the device (phones do it) may change: then the block no longer works. The
  app says so when that is the case.
- If the router keeps it off the network, the [ping](#ping) goes quiet. If it only takes its Internet
  away, that cannot be seen from the phone: on the network it keeps answering. You undo it in the
  same place, in the router.

**Remove from the list** only concerns the app and is for what is no longer on the network: it
deletes its history on this network and, unless it is also on another one, the name you gave it. If
it comes back, it shows up as new. What is on the network now is not removed: it would come back at
the next check, and a suspicious device still connected must not vanish with a tap.

### Video from your own camera

For a camera **you have marked as yours** (with “I know it”), **Show the video** appears. You enter
the RTSP address and, if needed, user name and password; the app shows the stream inside itself.

- It works **only** for a camera of yours, on the network the phone is connected to. An address
  that leads to the Internet is refused.
- The app **does not try passwords or bypass authentication**: it uses what you type, once. If the
  camera refuses, it stops, and tries again only if you ask.
- There are three ways to find the address: for the most common brands the app suggests the usual
  path; “Find the address (ONVIF)” asks the camera, with your credentials; otherwise you type it.
- If the camera **changes IP address**, the credentials follow it: they never go to whoever took
  its place.
- It plays **H.264 and H.265** video and **AAC and G.711** audio. Not MJPEG: in that case the app
  offers to open the stream in another player, and warns that it will receive the credentials.
- Sound starts off. Turning the phone sideways, or the button, shows the video full screen.
- Above the video it always says whether it is **live, frozen or paused**. If the connection drops
  after the video was showing, the app retries by itself for about a minute.
- When the video does not start, the app says why: password, path, port, format, camera busy or
  off.
- The password is saved encrypted, with a key that stays in the phone's Keystore; if the phone's
  Keystore is faulty it is saved unencrypted, still in the app's private storage. Everything is
  deleted with “Forget this camera” or “I no longer know it”.

### Nearby

The Wi-Fi networks around you, including those the phone is not connected to, on the radar or as
waves. The app recognises networks created by cameras (by their name or by the maker of the device
broadcasting them), networks with no encryption or encryption that is now useless, and “trap”
networks: an open network with the same name as a protected one, or a device posing as the router.

### Activity

For every device the app shows when it joined and left the network, how many times, and a strip
for each day; the Activity tab puts all devices together. Read it with these caveats:

- The phone **gets no notice** when a device joins or leaves. It works it out by comparing one
  check with the previous one.
- A departure counts only after **two empty checks** and at least 2 minutes, or after 20 minutes
  of silence.
- Whatever happens while nobody is checking (between two checks more than 45 minutes apart) is
  marked **“I was not checking”**. It never becomes present or absent.
- Phones saving power stop answering now and then: they leave and come back often even though they
  never moved.

A real history needs the [continuous check](#continuous-check): with manual checks only, the
history has many gaps. **Clear the history** removes arrivals, departures and devices seen on that
network; the names you gave stay.

## Bluetooth

Bluetooth devices that are not trackers (headphones, watches, phones, TVs), heard live while they
are close enough, those to look at first: a typical camera name, or a camera maker's code in the
announcement. It is a clue: the name is chosen by whoever set the device up. If the app hears a
tracker, it points you to the Trackers section. It needs Bluetooth on, location on and the
“Location” permission; with Bluetooth off the app only hears Wi-Fi networks.

In each group the closest device is at the top. The list puts itself back in order every 4
seconds, but stays still while you touch the screen and for 3 seconds after: so a row does not
slip from under your finger and you do not open another device's page. A silent device fades,
moves to the bottom and leaves the list after a minute.

**Beacons**: small fixed transmitters that repeat a code so that customers' phones know where
they are (shops, museums, airports, offices, hotels). Usually that is all they do: they are not
made to record or to follow people. The app recognises iBeacon, AltBeacon and Eddystone and says so in the
row: “fixed, not a tracker”. If it hears the same beacon in different places some time apart, even
with a different address, it puts it among those to look at: a beacon travelling with you can be
used as a tracker.

**Your attempts**: after **Pair**, **Ask the device**, **Make it ring** or **Remote control**, the
device's row carries a label. It is grey while trying, green with a green border if it worked, red
with a red border if it did not, with the reason: for example “no answer”, “not heard right
now”, “it said no”, “it asks for pairing”. The app remembers it while it stays open, and does not
save it.

**What it can do**: on the card of a Bluetooth device marked “It's mine” that is not a tracker,
what it can do sits in tiles, one for each purpose, each with its current state: **Remote
control**, **Alerts**, **Find the phone** and, for a paired computer, TV or tablet, **Keyboard
and mouse**. Each tile opens its own page. For a tracker of yours, such as a Tile, the alert stays
on the card.

**Tell me if it gets left behind**: on the “Alerts” page of a device paired and marked “It's mine”
(headphones, watch, speakers, car) you can ask for a notice when it disconnects from the phone and
does not come back within a few seconds: you notice at once if you left it at the bar. It works
with the app closed and without the continuous check. The notice also comes if you turn the
device off or put it in its case; it does not come if you turn off the phone's Bluetooth. It does
not apply to trackers, which do not connect to the phone.

**Tell me if I walk away**: the same for things that do not pair, like a Tile of yours or another
tracker marked “It's mine”. The Bluetooth chip listens, with a filter on the address of that one
device, even with the app closed: the phone wakes up only when it disappears or reappears, so the
extra battery use is small. On phones whose chip cannot say “I no longer hear it”, readings come
in groups every half minute and a check every five minutes looks for what has gone quiet: it
costs a little more and the alert can be late with the screen off. The card says which of the two
ways this phone uses and how many times it woke up for this today. The alert comes when you have
not heard it for about a minute, usually at 10-30 metres; just one, until you are close again.
With the app closed, location must be allowed “all the time”. A tracker that changes address (not
a Tile, which usually keeps it) stops being recognised after a while.

**Ring the phone from its button**: for a Bluetooth low energy device marked “It's mine” that is
not a tracker (a key fob, a remote): press its button and the phone rings and vibrates, even when
silent, until you tap “Stop” in the notification, open the app, press the button again, or for 30 seconds
at most. To ring, the app turns the alarm volume to the maximum and then puts it back as it was;
with “Do not disturb” set to total silence it does not ring. It works if the device offers the
Bluetooth standard “Find Me”. Many cheap key fobs send the button from a function of their own
instead, often 0xFFE1: after the first connection its page lists the functions it saw and you
choose the button's one, as its instructions say; the app does not guess it. To hear the button
the phone stays connected to the device: there is a permanent notification while at least one
device is chosen, and when it is far away the Bluetooth chip waits for it, at little cost to the
phone; the device's battery, though, lasts less than when it is not connected. Only the chosen
device makes the phone ring, not just anything connected. After the phone restarts, it starts
again by itself.

The card of a paired device also says whether it is **connected to the phone now**, and the list
shows “paired · connected”. Connecting or disconnecting the audio of headphones and speakers from
the app is not possible: Android leaves that to its own settings, which open with **Connect or
disconnect in settings**.

**Paired with the phone** lists the devices the phone already knows, even when they
are silent: from there you control and unpair them.

**Classic Bluetooth**: audio bugs, earpieces and older devices often do not advertise, and are not
heard live. **Search classic Bluetooth** runs an active search of about 15 seconds, only when you
tap it, because meanwhile the other searches slow down. Every device found says what type it
declares; one that declares itself a **microphone** or a **video camera**, or has a camera-like
name, needs checking and enters the Check outcome for half an hour. It has no Locate: to find it,
repeat the search in different spots and see where the signal is strongest. The type is written by
the device itself: one that hides may not say it.

Every device has its [card](#the-card-of-every-thing), with Locate, Pair or Unpair, Remote control
if it is paired, and Technical information.

## Trackers

- **Search for trackers now**: listens for the Bluetooth announcements of AirTags and Find My
  accessories, AirPods, Google Find Hub and trackers following the DULT standard, Samsung
  SmartTag, Tile, Chipolo, Pebblebee. A tracker can stay silent for a moment: if in doubt, search
  again.
- **Trackers that might follow you** come first. To tell, search here, then really move, a few
  hundred metres, and search again after at least ten minutes: if the app finds it in both places,
  it warns you.
- **How it recognises places**: by the visible Wi-Fi networks and, with location on, by
  distance. If it hears the same tracker more than 1.5 km from the first place, at least ten
  minutes apart, it warns you that it is following you and says how far: “Heard in 3 areas, the
  farthest 14 km from the first place”. So it works in a car and on foot too. Only precise
  positions count, within 300 m: the one from the network is off by kilometres. The position is
  the phone's when it heard the tracker, not the tracker's. Where there are neither networks nor
  GPS, in a tunnel for example, tap **I am in another place**.
- Trackers change identity: about every 15 minutes when their owner is near, every 24 hours when
  far. Over time the app recognises only those away from their owner, which are also the ones used
  to follow someone. “It's mine” lasts about a day; then your tracker changes address. A Tile usually
  keeps the same one.
- With the continuous check the app searches for trackers on its own about every 15 minutes.
- The list goes from the closest and carries the labels of your attempts, as in the
  [Bluetooth](#bluetooth) section.

### Read with NFC

For a tracker found on you or in your bag, or for a suspicious sticker tag. It opens from the
Trackers section or from the **Read with NFC** card in Check, which appears only on phones with NFC
and says whether it is on (with **NFC settings** to turn it off, if you do not use it). Hold the
object to the back of the phone and keep it still for a few seconds: it works within a few
centimetres, so it does not find anything hidden in the room.

- While the page is open the phone does not open by itself what the tag asks for. The app shows
  the content: addresses with their parameters, texts, the name of a Wi-Fi network (not the
  password), an app it would like to open. It opens nothing and does not write on the tag.
- An AirTag gives an Apple address: according to Apple its page shows the serial number and the
  last four digits of the phone number of whoever registered it. Take a picture of the screen: it
  is evidence for the police. Apple does not publish the exact format: the app shows the address
  as it is, without interpreting it.
- Many trackers have no NFC; an empty tag, or one with a format of its own, says so.
- With a room check open, **Add to the room check** puts it in the PDF.

### Making a tracker ring

A tracker you found can be made to ring even if it is not yours: it is the anti-stalking feature
makers offer to everyone, with no account. The app uses only that: it connects to the tracker over
Bluetooth only when you tap **Make it ring** and confirm. On the tracker's page the button sits
right below “Locate”, when the tracker allows it.

| Tracker | Can it be made to ring? |
|---|---|
| AirTag, Apple Find My accessories, AirPods | Yes, if the owner is away |
| Google Find Hub and others following the DULT standard | Yes, if the owner is away; those that do not say may refuse |
| Your own Tile | Yes, [with its key](#your-own-tile) |
| Samsung SmartTag, someone else's Tile, Chipolo with its own app | No: only the owner, or the maker's app |

It rings for half a minute at most; some never confirm, so keep listening. A tracker usually
refuses if its owner is near or was until recently: try again in half an hour. Silence proves
nothing: the speaker may be covered, broken or disconnected. People around you hear the sound too,
including whoever planted it, and the app reminds you before it starts: if you fear someone, first
go where there are other people.

#### Your own Tile

A Tile obeys only whoever has its key: 24 characters that sit in the account you activated it with,
and that the Tile app does not show. On its card tap **It is mine: I have its key** and type it
once: it stays encrypted on the phone, and from then on “Make it ring” and “Stop” work as for the
others. When it rings it is certainly yours, and the app marks it “It's mine”; if instead it says
that is not its key, that Tile may be someone else's. “Forget the key” deletes it.

Sentinella does not talk to Tile's servers, so you get the key yourself, from a computer with a JDK
17 or later and a copy of this repository:

```
java tools/ChiaveTile.java
```

The program asks for the e-mail and password of the Tile account, sends them only to Tile's
servers, prints the name and key of every Tile and saves nothing. Its messages are in Italian.
Before you use it: those servers have no public interface, and the program uses the same one as the
open libraries that make Tiles work in Home Assistant. Tile can change it at any time, and nobody
has tried the program with a real account yet. Whoever has the key can make that Tile ring: treat it
like a password.

If the Tile app is on the phone too, it can keep the Tile busy: if it does not answer, force the app
to stop and try again.

## Room

This section has **Find a lens**, the **guided check** with its progress, **Look closely**
(magnifier and photo for a suspicious detail), the radar of what transmits strongly enough to be in
this room, the **Bluetooth microphones**, and the reports.

**Bluetooth microphones** lists, from the closest, what declares a microphone: headsets,
hands-free kits, microphones, heard live or found by the last classic Bluetooth search. The device
says so itself: a clue, not proof, and something recording in secret usually does not declare it.
**Also search for those that do not advertise** leads to the Bluetooth section, where the classic
Bluetooth search starts.

### Find a lens

For cameras that do not show up on the network: off, recording to a memory card, with a SIM. A
lens sends light back towards its source; the torch sits next to the camera, so a lens shows up as
a bright little dot.

- Choose the light: **Flashing light** (about two flashes a second, only while the phone is still:
  it tells glints apart better) or **Steady light**. People with photosensitive epilepsy, or who
  cannot bear flashes, choose steady light; this applies to whoever is in the room with you too.
  With steady light, lamps and indicator lights are marked as well.
- Dim the lights: the torch must be the brightest light.
- Work on **one object at a time, from half a metre**: hold still for three seconds, then move
  sideways by ten centimetres or so. A small lens sends light back only within a narrow cone:
  turning on the spot does not help.
- While the phone moves, the torch stays on. When it stops, the torch flashes a few times and the
  app compares the pictures with and without light: that rules out lamps and indicator lights,
  which shine by themselves.
- Every marked dot is **a glint to check**, not a camera: screws, glass and shiny plastic reflect
  too. A lens is small, round, smooth, dark glass; its glint stays put and goes out if you move
  away. A screw has a slot or a cross. On a shiny surface the glint slides as you move.
- A circle magnifies four times the first steady glint, taken from the same frame: you see at once
  whether it is round glass or the slot of a screw. **Look closely** magnifies, explains the
  differences and takes a photo.
- **It can miss the smallest lenses**, for example those hidden in a charger, and those covered,
  behind dark glass, facing away or among many bright dots, such as a polka-dot fabric. In
  published tests, hidden-camera apps and detectors miss many of them
  ([UCL, SOUPS 2026](https://www.usenix.org/system/files/soups2026-polamarasetty.pdf),
  [EFF, 2026](https://www.eff.org/deeplinks/2026/12/we-tested-20-apps-claim-find-hidden-cameras-they-were-confusing-often-unreliable)).
  It helps you look better; it does not replace your eyes.
- If the torch goes off by itself, the phone is hot or low on battery.
- Pictures stay on the screen. Only the photos you take and the pictures you keep with **Save
  picture** (the frame with numbered circles, each magnified spot below it, date and time) are
  saved, and they go into the guided check.
- In the technical view, **Record a trial** repeats the comparison and saves, for at most five
  seconds, the greyscale centre of the picture (up to 1280×960), with what the engine made of it
  and your answer (“is there a real lens?”), in a zip of at most 28 MB in the app's storage; the
  last ten are kept. It may show the room. It leaves the phone only if you share it or save it to a
  folder. It is used to improve the engine: how to replay it on a computer is in
  [development](development.md).

With no torch or camera: in the dark, hold a torch next to your eye; a lens shines like a dot. In
the dark the front camera may show the purplish lights of some night cameras.

### Guided check

Takes you through the room in ten stops, with sockets and the ceiling among the first because
people searching alone often skip them. For each stop it says what to look at and why; you answer
“Nothing strange”, “There is something” or “Skip”, with a note and any photos you like. At the
network stop the phone answers, with the outcome of its check. About ten minutes are enough.

- At the end, once the check is closed (after that it can no longer change), there is a **PDF
  report** to keep or send to your host, the platform or the police: what was looked at, what was
  seen, what was left out. It holds the clues about suspicious devices only: the others may belong
  to other people, and only their number is given.
- The PDF holds reduced copies of the photos. Under each are the time and the SHA-256 fingerprint
  of the original; the originals, with the same number, can be shared separately and are worth more
  as evidence.
- At the “Your things, bags and car” stop, on phones with NFC, there is **Read with NFC**.
  With a check open, every tag read has **Add to the room check**: it goes to the stop you are at
  and the PDF reports what it contained, as it was, with the time (see
  [Read with NFC](#read-with-nfc)).
- The report **does not prove** there are no cameras or microphones in the place, and it says so.
- Photos and checks stay in the app's private storage, not in the gallery. They leave only towards
  the app you choose to share them with, or the folder you choose to save the PDF in.
- **Delete** removes a check's answers, notes, photos and PDF from the phone; what you already
  shared or saved elsewhere stays where it is.

## Locate

A full-screen page for one thing, built around a large radar. It opens from the round button next
to every name, from under the radar or from the card.

If the phone can hear its signal (Bluetooth or a Wi-Fi network):

- **Get closer**: the thing is a ring at its distance (“it is on this circle”), with the strongest
  spot reached and the trend. If it grows, you are going the right way. A beep speeds up and rises
  in pitch, like a parking sensor, and stops if the signal is lost.
- **Which way?**: turn slowly on the spot with the phone against your chest. Your body shields what
  comes from behind, and a sector and an arrow following the phone appear on the radar. If it is
  the same on every side, you may be a step from the source or there are too many reflections:
  move a few steps.

It is an estimate. Walls, furniture and reflections disturb it: repeat the measurement from two
different spots. The compass needs no permission; if it does not respond, draw a figure of eight in
the air with the phone, away from metal objects.

For a Wi-Fi network the turn is done **in stops**: the app tells you when to stop and when to
turn, and how many seconds until the next reading. Four stops, about half a minute, because
Android allows four scans every two minutes; six for the network the phone is connected to, which
is read every three seconds.

To get closer to a network the phone is **not** connected to, scans are spent where you stop: the
accelerometer (no permission) notices when, after a few steps, you hold still for about a second
and a half, and only then does the app measure. Each reading is compared with the previous one:
under 4 dB it is noise (“Same as before”), between 4 and 8 dB only “maybe”, beyond that “stronger”
or “weaker”. With one scan per spot, at the same distance, signal fading alone brings a difference
of at least 4 dB almost one time in two. There is also “Measure now”; without an accelerometer it
measures on a timer.

For Bluetooth and the connected network the level is the **median** of the readings of the last 3
seconds (at least three), and “you are getting closer” comes from the **median slope** (Theil-Sen)
over at least four readings: 4 dB across the window. Words, radar and beep use the same level.
These were chosen on a simulation (300 walks of 90 s at 1 m/s towards and away from the source,
Rice fading K=3 dB on each of the three channels, 6 dB body shadow): with announcements every
0.2-0.5 s the average delay drops from 3.7 to 1.1 s and the time spent showing the wrong direction
from 29% to 6-12%; with one every second, from 3.4 to 1.7 s and from 27% to 16%. With readings
every 2-3 s no method works miracles: the slope waits longer (about 4 s) but is wrong much less
often (from 22% to 7% for the connected network). For the distance words, 5 GHz counts 6 dB more:
at the same distance it arrives weaker than 2.4 GHz.

### A device the phone cannot hear

A device connected to the router is found **by elimination**: while the page is open the app keeps
asking it, one question at a time, whether it still answers, and the radar pulses at each answer;
you unplug one thing at a time, without taking anything apart. When it stops answering the app
says so and plays a sound: that was the one. It says so only after two silences in a row, and only
if the device answered before; an uncertain answer does not count (phones saving power skip some
answers: wait a minute and try again). The phone must be on the same network, and nothing is asked
while a check is running. If a signal of the device's own turns up meanwhile, the app offers to
follow that. At the end, put everything back, except what does not convince you.

## The card of every thing

Tapping **any** row opens the card of that thing: a device on the network, a Bluetooth device, a
network, a tracker, heard live or found by a check. It holds, where they apply: **Locate**; what to
do if it is suspicious; **Pair** or **Unpair** (Bluetooth devices that are not trackers);
[**Remote control**](#remote-control); **Make it ring**
(trackers); the other actions (“I know it”, administration page, video, finding its lens); for a
device on the network the group **On the network**
([pause, block, remove](#pause-its-internet-block-from-the-router-remove-from-the-list));
**Tell me if it comes back** (for what you have not marked as yours: it tells you when it is
close again after at least half an hour of silence, while the app is listening or with the
continuous check; a tracker or a phone that changes address may slip past); and last
**Technical data**: technical information, always, and for a device on the network ping, ports and
route. The card of something heard live stays open even when it goes quiet.

### Technical information

A page of its own, always at expert level whichever view you chose: groups of names and values in
a fixed-width font, selectable, with **Copy all** at the top. Values that change, such as the
signal, update while the page is open. Nothing is hidden for being hard; every value that can be
explained in three words gets its explanation (“WPA2-PSK, shared key”). For the network the phone
is connected to there are also speed, IPv4 and IPv6 addresses, gateway, DNS, DHCP, MTU, Wi-Fi
standard, captive portal and metered connection.

For a Bluetooth device, **Ask the device** connects only when you tap it, reads only the standard
details open to everybody (name, appearance, device information, battery level) and lists other
services by name only; it reads nothing else (it might be someone's health data), writes nothing,
stops if the device asks for pairing or a password, and disconnects after a few seconds, because
while it is connected its owner may be unable to use it.

If the router lets connections from the Internet through to that device, the ports are here too, as
the router declares them.

None of this is saved on the phone beyond what is saved already, and nothing leaves it unless you
copy or share it.

### Ping

On the card of a device on the network: one question a second, and in front of you whether it
answers, how fast, and how the last minute went (average, minimum, maximum, answers over
questions).

- It helps you tell **which plug is its own**: with **Beep** every answer makes a sound, and you
  unplug one thing at a time without looking at the screen. When it misses three in a row the app
  says it stopped, and that the plug is *probably* that one: plug it back in and see whether it
  answers again.
- One that never answers **is not necessarily off**: many devices ignore ping on purpose, or sleep
  to save battery.
- The beep starts off. The questions stay on the local network and stop when you leave the page, or
  if the phone changes network.

### Ports and protocols

On the card of a device on the network: which ports are open and what really speaks there, shown
as it arrives.

- First the well-known ports, about a hundred: some twenty seconds at most.
- Then, only if you choose it, after a warning, **all of them** (1 to 65535): up to ten minutes, and
  some cheap devices may stall. If time runs out, or you stop it, the list is incomplete and the app
  says so. Do it only on a device of yours or of the place where you are staying.
- For each open port: number, protocol, how it was recognised (“from the answer” or only “from
  the number”), version or greeting, TLS version and certificate.
- To recognise a protocol the app asks only harmless questions: it waits for the device to speak
  first, asks a web server for its main page, says hello in TLS, asks for the RTSP options, and for
  a few UDP services asks the public question that describes them (DNS, NTP, mDNS, SSDP, NetBIOS
  name, WS-Discovery, CoAP). Never a login, not even an empty one.

Below, **What you can open**: for each port found, the right buttons, without new questions.

- **Open the page** and **Analyse HTTP** (or HTTPS) for a web page. The analysis makes a single
  request and shows status, times, headers, title and, in HTTPS, TLS version, SHA-256 fingerprint
  and certificate, even a self-signed one. If the page redirects elsewhere it says so, but does not
  go there. It works only if the phone is on the device's network.
- **See and use the screen (VNC)**, only for a device of yours marked “I know it”, and only on the
  network where it is: tap to click, hold for the right button, drag to move, and a line to type.
  You type the password, it stays on the page and is not saved; if it is wrong the app stops. VNC
  is not encrypted: anyone on the network can see the screen. Leaving the page disconnects. Apple's
  and encrypted access methods are not supported.
- **Remote desktop, with another app** for Windows port 3389: the address goes to an installed
  remote desktop app, without user or password; if there is none, the app copies it. On a computer
  not marked as yours it asks first.
- **Copy the address** for everything else (SSH, FTP, shares and so on).

### Route

The path from the phone to a device on the network (like a traceroute): each hop with its address,
time and, when the app knows it, the name you gave it; and in words what it means: “It is on the
same network: no other device in between”, “There is another router in between”, “It does not
answer: cannot tell”. It works only towards local network addresses found by the app, **never
towards the Internet**: the app promises that nothing leaves the local network.

### Pair

For a Bluetooth device that is not a tracker, **Pair** asks Android to pair it with the phone.
First the app explains what that means; then Android shows its own window and asks for any codes.
The app never tries a code, never pairs by itself, never repeats the request, and never offers it
for a tracker.

**Unpair** is in the same place, for every device already paired, even if it is silent now: the
phone forgets it and no longer connects by itself. The buttons you made for it stay. If the device
remembers the phone too, remove it there as well. Some phones do not let apps unpair: then the card
takes you to the Bluetooth settings with one tap.

## Remote control

It is on the [card](#the-card-of-every-thing) of the devices that can be controlled: the
**Bluetooth** ones **already paired** with the phone, and those on the **home network** that are not
routers, phones or cameras. The first time, the app asks whether the device is yours, or whether its
owner agrees, and marks it.

- One tap sends one command, once. Nothing leaves by itself, except the [timers](#on-a-timer)
  you set, and nothing is repeated: if the
  connection drops while a command is leaving, the app says it does not know whether it arrived.
- After every tap it says how it went: “Received” if the device confirmed it, “Sent” if it left but
  nothing confirmed it, “It was not sent” if the connection never opened.
- A tap that waits more than 5 seconds behind another one is no longer sent.
- The connection lasts while you look at the page, and closes when you leave it.
- Everything stays at home: the app talks only to that device, never to the maker's servers, and
  never tries a password.

### Devices on the network

The app finds out by itself how to control it; if the device can be controlled in several ways, it
offers them all.

| Device | What you control | The first time |
|---|---|---|
| Samsung TVs, from 2016 | power, arrows, volume, channels, digits, playback | the TV asks on its screen whether to accept |
| LG TVs with webOS | power off, arrows, volume, channels, digits, playback | the TV asks on its screen whether to accept |
| TVs and boxes with Android TV or Google TV, any maker | power, arrows, volume, channels, digits, playback | you type the code that appears on the screen |
| TCL TVs with TCL's own system, without Android or Roku, and some Thomson | power off, arrows, input, volume, channels, digits | nothing |
| Roku players and TVs | arrows, playback; on TVs also power, volume, channels | nothing, if control over the network is on in its settings |
| Philips TVs that do not ask for a code | power, arrows, volume, channels, digits, playback | nothing |
| Yamaha MusicCast and Bose SoundTouch | power, volume, mute, playback | nothing |
| Denon and Marantz receivers | power, arrows, volume, mute, playback | nothing |
| Shelly, Tasmota and WLED switches, plugs and lights, without a password | turn the first channel on and off | nothing; Tasmota from version 15.4.0.2 needs `SetOption128 1` |
| Chromecast, speakers and TVs with Google Cast | volume, and whatever the running app accepts | nothing |
| Stereos, speakers, soundbars and TVs with UPnP AV (DLNA), such as Sonos | volume, mute, playback | nothing |
| Daikin air conditioners whose Wi-Fi card answers at home | power, degrees, mode, fan | nothing |
| Air conditioners with Gree's Wi-Fi module, other makers included | power, degrees, mode, fan | nothing |
| Air conditioners and lights with ECHONET Lite, such as some Mitsubishi Electric cards | power; for air conditioners also degrees, mode, fan | the feature must be turned on in the maker's app |

**TCL TVs** are controlled in one of three ways, depending on their system: those with Google TV
or Android TV like any Android TV, those with Roku like Roku devices, the others through the TCL
row. Over the network these last ones can only be turned off: to turn them on there is “Turn on
over the network”.

**Other air conditioners**, and many smart devices, only take commands from their maker's servers.
Sentinella does not use those, because nothing must leave the phone: they need the maker's app, and
the page says so.

**Turn on over the network** sends the signal that wakes a device that is off (Wake-on-LAN). It only
works if the device allows it, usually with an entry in its settings.

### Turning on a computer (Wake-on-LAN)

On the card of a network device marked “I know it” (not routers, phones, cameras or baby
monitors), with the phone on that network's Wi-Fi, **Turn on (Wake-on-LAN)** sends the “magic
packet” that turns on a computer that is off: a message to the whole home network with its MAC
address, one per tap. The computer must have Wake-on-LAN enabled in its settings and, usually, be
connected by cable. It does not answer: if it turned on, you see it at the next check. If its MAC
is made up by the system (private address), it does not listen to it when off, and the card says
so.

### Bluetooth devices

The **ready-made commands** are the ones that are the same for every maker, and they appear only if
the device declares them: make it ring or buzz, set it to the phone's time. For everything else
there are your buttons.

If the phone is playing its music through that device (speakers, headphones, car radio), at the top
you get **previous track, play or pause, next track and volume**: they go to the phone's player and
music volume, not to the device, and they work even if the remote does not connect.

As soon as it is connected, the remote reads by itself what the device declares by the standard,
without sending it anything:

- **Battery, temperature, humidity, pressure**, under the name, updated if the device sends them
  by itself.
- **When I leave it behind**: Nothing, Soft or Loud. The device itself rings if the connection drops
  suddenly; the level it has now is lit. From here it stays connected only while you look at the
  page: for a warning on the phone there is “Tell me if I walk away”.
- **Rename the device**, if it accepts it: 20 letters at most, written into the device. Android may
  show the old name until it finds the device again.
- Under each of your buttons, if its function can be read, **how it is now**: “It is like this now”
  if it holds exactly the button's code.

Many cheap devices, such as some LED strips, do not pair at all: for those **Remote control**
appears on its card once you have marked it as yours. If the device changes its address, as many
do so as not to be followed, I will not find it next time.

### Your buttons

With **New button** you make one for each command the device understands.

- **Bluetooth**: pick the function, among those that accept commands, and type the code, in
  hexadecimal digits (`7E 00 04 01`) or as text. If the function can be read, **Read the current
  value** tells you where to start from.
- **Network**: pick how to send it (a web page, TCP or UDP), the port, the address of the page. It
  always goes to that device and nowhere else.
- **Try** sends it at once, one time, before you save it.

The code comes from the maker, in the manual or on its website, or from someone who already studied
that model: the app cannot guess it. A wrong one can lock the device up; if it moves, heats or opens
something, only try it while you are watching it. A half-typed code is not sent.

With at least two buttons you get **New sequence**: tap the buttons in the order they should go (8
at most), give it a name, and one tap sends them all, each after the answer to the one before, with
a short pause. If one does not arrive, or the connection drops, the sequence stops and says where.
A sequence does not contain other sequences; if you rename a button, the sequences follow it.

In the **More** card, at the bottom of the page, **Export the buttons to a file** puts that device's
buttons and sequences in a file you choose; permissions given by TVs and keys do not go in it.
**Import buttons from a file** adds them at the end, without deleting the ones you have: a name
already in use gets “ (2)”, a button that cannot be read is skipped, and the page says how many were
added and how many skipped. Buttons from another device may not work with this one: try them one by
one.

When you open a button or a sequence you have already saved you find **On the Home screen**: the
phone asks you where to put the shortcut. Each tap on the shortcut opens that device's remote and
sends that button once, as soon as the device is ready; if it is not ready within 20 seconds, nothing
is sent and the page says so. If you have deleted or renamed the button in the meantime, nothing is
sent.

### On a timer

When you open a button or a sequence you have already saved you also find **On a timer**: choose
**On the chosen days**, with the days of the week, or **Once**, then the time. Under the button you
see when it will go (“every day at 7:30”); you remove it from the same window. 10 timers at most in
all, for all devices.

- At the right time the app connects by itself, even with the phone in your pocket, and sends the
  button or the sequence with **one attempt only**: if it fails it does not try again. It has 30
  seconds at most.
- A notification says how it went: “Sent”, “Not sent” with the reason, “Not sure it arrived” if the
  connection dropped while it was leaving, or how far a sequence got. Tapping it opens the remote.
- A network device is only controlled if at that moment the phone is on its network.
- If the phone was off at the right time, or the remote was open, nothing is sent. After a restart
  the timers come back by themselves; a one-off timer already past is removed.

Your buttons stay on the phone even if you unpair the device; if you remove it from the list they are
deleted, together with the permissions it gave you.

### Keyboard and mouse

From Android 9 the phone can act as a Bluetooth keyboard and mouse for your computer, TV or
tablet. It opens from **Keyboard and mouse** at the bottom of the Bluetooth section, or from the
card of a paired computer or TV marked as yours. Below Android 9 the page says it is not possible.

- The phone is a keyboard **only while the page is open and you are looking at it**: as soon as
  you leave it, or switch to another app, it stops. Meanwhile Bluetooth keyboards and mice
  connected to the phone do not work: Android wants it so.
- **Device**: pick among the paired devices that say they are a computer, TV, tablet or phone, or
  that do not say what they are. If you had not marked it as yours, I ask you first.
- **Connect to** tries to connect. If it fails, usually the computer does not know the phone as a
  keyboard yet: **Make the phone visible**, then on the computer search for a new Bluetooth device
  and choose the phone (if it was already paired, remove it and pair again). Not every system
  accepts it.
- **Mouse**: your finger on the pad moves the pointer, a short tap is a click, two fingers scroll
  the page; below, left and right click.
- **Keyboard**: pick the keyboard layout **of the computer**, Italian or US: the computer receives
  keys, not letters, and reads them with its own layout. Type the text and tap **Type on the
  computer**: it goes one key at a time, 500 characters at most. What that layout does not have
  (for example `~` in the Italian one, `£` in the US one, accented capitals) is skipped, and
  afterwards I tell you how many.
- **Keys**: Enter, Backspace, Tab, Esc and the four arrows.

Tested only on a PC: nobody has tried it yet with a real computer, TV or tablet.

### What is never controlled

Cameras, routers, phones, baby monitors, medical and hearing devices. The app recognises them from
what they declare: if a medical device does not say so, it is up to you not to use it from here.
Trackers can only be [made to ring](#making-a-tracker-ring). On every other Bluetooth device the
functions that change its software are left out: a mistake there would break it for good.

## Continuous check

Turned on in **Check** (or from Settings). A service:

- checks every Wi-Fi network the phone connects to, even without Internet, and drops the results if
  the network changes halfway;
- makes **a round every 5-10 minutes**, even with the screen off: it looks at who joined and who
  left, and fills the history (with the phone still, Android stretches the interval by itself to
  about ten minutes);
- runs **a full check every 3 hours** on the same network;
- searches for Bluetooth trackers about every 15 minutes;
- with **Suspicious only**, sends a notification only when it finds something to look at, and does
  not repeat the same alert for 12 hours;
- with **New ones too**, also warns about every device never seen before on that network, except
  those you know, with a separate notification that can be silenced on its own. A phone that
  changes address may look new more than once;
- starts again after a reboot.

It needs the “Location” permission set to **Allow all the time** (if it does not show: Settings,
Permissions, Location) and notifications on; while it runs a fixed notification stays visible,
because Android requires it. It costs battery. Some phones close background apps: if so, exclude
Sentinella from battery saving, or the history will have gaps. No alert does not mean a safe place.

## Sounds

For people looking at the room rather than the screen, the app makes short beeps: two notes when a
check you started finds something to look at (no sound if there is nothing: silence does not mean
“all clear”), a beep when Find a lens marks a new glint, the guidance of Locate, and the sound when,
during elimination, the device stops answering.

- They are on by default; turn them off in Settings or with the speaker button on the pages that
  use them.
- With the phone on silent or vibrate, and during a call, they stay quiet anyway.
- The volume is the music and video volume, and they do not stop your music.
- People nearby hear a beep too, or whoever is listening to the room.
- The sound of notifications, such as those of the continuous check, is changed in Android's
  settings.

## Settings and language

In **Settings**, at the bottom of the side bar: Simple or Technical, language, sounds,
notifications, the continuous check and the version number.

The app is in English and Italian. By default it follows the phone's language (Italian for every
language other than English); you can choose **System**, **Italiano** or **English**, and the
choice applies to outcomes and notifications too. Technical clues of a device already saved stay in
the language they were written in until the next full check; titles, explanations and advice
change at once.

## What it detects

| Where | What | How |
|---|---|---|
| Wi-Fi network | IP cameras, NVR/DVR recorders, video doorbells | ONVIF (WS-Discovery), RTSP, Dahua 37777 / XMeye 34567 / Hikvision 8000 / Reolink 9000 ports, web page headers and titles, HTTPS certificate, UPnP, mDNS (HomeKit cameras too), PSIA service, maker from the MAC (IEEE list, with many camera makers) |
| Wi-Fi network | Mini P2P spy cameras | PPPP/CS2 protocol (UDP 32108), broadcast and to every address |
| Wi-Fi network | Phones used as cameras | names and pages of apps such as IP Webcam and DroidCam |
| Wi-Fi network | Devices with a microphone: smart speakers, voice assistants, smart TVs, Chromecast, baby monitors | Google Cast, Sonos, AirPlay, Amazon, UPnP MediaRenderer, declared names |
| Wi-Fi network | Smart devices of unclear kind (Tuya, HomeKit, Matter, ESP, Raspberry Pi), robot vacuums | port 6668, mDNS, names, maker from the MAC |
| Wi-Fi network | Remotely controllable devices | Telnet, VNC, remote desktop |
| Wi-Fi network | Possible traffic interception | several addresses with the router's MAC |
| Wi-Fi network | The network has changed: a different router, or DNS servers different from the other times | router MAC and DNS compared with past checks of the same network |
| Wi-Fi network | Unencrypted network; a “twin” network with the same name but no protection | list of networks |
| Router | Devices reachable from the Internet | ports declared through UPnP, read-only |
| In the room | Glints that may come from a lens | torch and camera |
| Nearby | Wi-Fi networks created by cameras | network name, maker of the access point |
| Bluetooth | AirTags and Find My accessories, AirPods, Google Find Hub, DULT trackers, Samsung SmartTag, Tile, Chipolo, Pebblebee | Bluetooth LE announcements |
| Bluetooth | Devices with a typical camera name, or announcing a camera maker's code | name and maker data in the announcement |
| Classic Bluetooth | Devices that declare themselves a microphone or a video camera, or have a camera-like name | active search on request, declared class |

Every device on the network ends up in the list. Those the app cannot make sense of are shown as
**unidentified**, not as harmless. Every report lists its clues; a single open port gives “to be
checked”, not “camera”. The name a device presents helps tell what it is, but never removes a
suspicion.

The app reads only what devices declare by themselves. It tries no passwords and gets into no
device: the administration page opens only if you open it. The only commands it sends to someone
else's device are making a tracker ring (and stop), when you tap the button, and, if you ask,
Android's pairing request.

## What it cannot detect

The best outcome is “Nothing suspicious found”. It does not mean the place is safe.

- Cameras and recorders that are off, or record to a memory card with no network: they do not show
  up on the network. Find a lens may catch their glint, but not always.
- Devices connected through a SIM, to another Wi-Fi network or to a separate VLAN: same as above.
- Devices on networks that isolate clients (common in hotels and venues): the app reports an
  “incomplete check”.
- Microphones and recorders with no radio.
- Trackers near their owner, over time: they change address about every 15 minutes. Only a tracker
  away from its owner can be followed, for about 24 hours.
- Very large networks (more than 1022 addresses): only the phone's own block is checked, and the
  outcome says so.
- With a VPN set to “block connections without VPN”, the network check may fail.
- The signal of devices connected to the router: the phone cannot measure it. On the radar they sit
  on the rim, and Locate finds them by elimination, unless the same device sends a signal of its
  own; the match is sometimes only probable.
- Which way a signal comes from: the radar says so only in Locate, after you have turned around.
- What happens when no check is running: the history marks it “I was not checking”.

That is why the app always has the Room section, and the guide the chapter
[What I cannot see](guide.md#what-i-cannot-see).
