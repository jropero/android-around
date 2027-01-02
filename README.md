# Around

What your phone can hear around it, and you cannot: the Bluetooth devices and Wi-Fi networks near you, and what they tell everybody about themselves, explained in plain sentences with the raw bytes below.

<img src="docs/history.png" width="270" alt="A day of the history: a tile for each kind of device, and a bar for every five minutes. The data in the picture is invented.">

*A day of the history, with invented data.*

## What it shows

- **AirTags and other finders**, and whether their owner is near.
- **Who can be recognised again**: devices that say their name or never change their address.
- **Wi-Fi boxes**: protection, make and model, how many devices are connected, and a traffic light for how much of the time the channel is in use. A list of all of them, the most used first, with channel, width, how many others share it, possible speed and details of the protection.
- **Radar**: every device with its name, and a list of them, the nearest first. A tap on the legend shows only tags, things carried, other things or the unknown. The access points of the Wi-Fi network in use are squares.
- **Listening on a walk**, also with the screen off, in scans of 10 minutes. Afterwards each plays as a film of two minutes: how many of each kind were around, who came and who went, what was nearest, and what happened when. With the way you walked, and what went along with you.
- **Walks**: switch it on when you go out. It listens all the time while you move, rests when you sit down, and goes on by itself when you move again. Afterwards the whole walk plays as one film.
- **A hunt**, with its own section behind "hunting" (what was new on each walk, all findings, a map, statistics): a collection of almost 90 types of things, from common to legendary (a drone in flight, a forklift). With statistics of everything that was ever heard: kinds, makers, Wi-Fi, and the hours of the day. Each 10-minute scan gets a report with the rarest it heard, and what is new joins the collection, with the place where you heard it. How rare a type is was judged by hand.
- **History**, if you switch it on: a scan of 30 seconds every 5 minutes in the background, and whole days to play and look back at. From the first page the last 10 minutes can also be played from those short scans, one after another, with the clock skipping the gaps.

## Privacy

- It **only listens**: it never connects to a device and never joins a network.
- **Nothing that was heard leaves the phone.** The internet permission is there for one thing: the map in the collection. Its server (OpenFreeMap) sees which area you look at, and your IP address. There is no map while names are hidden.
- Everything it measures is saved: while the app is open, and on walks and in the history if you switch them on. That stays on the phone until you remove the app: it is not deleted by itself.
- The collection is kept until you erase it: types, totals and the places where your phone heard them, without names or addresses. It also keeps a small daily ledger of what the sensors and phone state said (screen, battery, network, location and Bluetooth state, light, movement: totals only).
- The scans hold names and addresses of other people's things, and most of them also your position. Treat them with care, and mind the law where you live. Names can be hidden, to show the screen to others.

It uses the Bluetooth and location permissions, because Android asks for them to scan. The history also asks for an exception from battery saving, to run on time, and for the location "all the time", to go on after a restart. Both can be refused.

## What it cannot do

- Distances are rough guesses from the signal, and a direction is never known.
- Phones change their address every few minutes, so one device can count several times.
- An AirTag with its owner near says almost nothing: those are only "probable".
- Android often gives only a part of the networks, and none without location switched on.
- Made for one phone (moto g55, Android 16) and not tested on others. The battery use of the history is not measured yet.

## Build

You need the Android SDK (its path in `android/local.properties`), a JDK (set `org.gradle.java.home` in `android/gradle.properties` to yours) and Python 3.

```
python3 tools/lists.py   # downloads the public lists of makers; without them no maker has a name
cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Kotlin and Compose, in the style of Windows Phone. `AGENTS.md` describes how the code is laid out, and the traps found on the way; `IDEAS.md` what is still to do.

## Your own analysis

Each scan also has a log of everything received; `RawLog.kt` describes its format. The commands are in the scripts:

- `tools/scans.py` counts what is in the logs, without names, addresses or positions.
- `tools/patterns.py` finds patterns in the devices from an export of the history and recordings: who repeats, how long addresses last, how often devices speak, and which makers, services and adverts are not explained yet. Its output has real names of what the phone heard, so keep it out of the repo; the export goes outside the repo and is deleted afterwards.
- `tools/together.py` puts the timelines of Around and Monitor side by side: the phone state, own network, sensors and devices Around heard when Monitor saw apps start, look up servers or use private data. Export commands are in its docstring; its output also stays out of the repo.
- `tools/disguise.py` makes copies with invented names, scrambled addresses and a moved route, for testing. `./gradlew assembleDemo` builds a second app for them, next to the real one. The copies still come from a real walk: do not publish them.

## Where the knowledge comes from

No code was copied from these projects, only facts about formats and ideas:

- [furiousMAC/continuity](https://github.com/furiousMAC/continuity): what Apple devices send.
- [AirGuard](https://github.com/seemoo-lab/AirGuard): how AirTags and other finders tell whether their owner is near.
- [MetaRadar](https://github.com/BLE-Research-Group/MetaRadar): telling devices that protect themselves from those that can be followed.
- [WiFiAnalyzer](https://github.com/VREMSoftwareDevelopment/WiFiAnalyzer), [OpenDroneID](https://github.com/opendroneid/receiver-android), and the IETF draft [Detecting Unwanted Location Trackers](https://datatracker.ietf.org/doc/draft-ietf-dult-accessory-protocol/).
- The map: [MapLibre](https://maplibre.org/), [OpenFreeMap](https://openfreemap.org/), data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.
- Numbers of companies and services: [Bluetooth SIG](https://www.bluetooth.com/specifications/assigned-numbers/). Makers of network cards: [IEEE](https://standards-oui.ieee.org/).

Font: Selawik (Microsoft). Licences in `android/app/src/main/assets/licenses`.

## Licence

[MIT](LICENSE). The font and the icons have their own licences, in `android/app/src/main/assets/licenses`.
