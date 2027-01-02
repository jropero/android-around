# AGENTS.md

android-around shows what the user's phone can hear around it and people cannot: Bluetooth devices and Wi-Fi networks, and what they say about themselves. Kotlin, Compose, Metro look copied from the sibling project android-monitor (which looks inside the phone; this one looks out).

## Rules (decided by the user)
- Only for the user's moto g55 (Android 16): no compatibility code for others.
- The repo will be public, so that others can take ideas: no personal details, names of networks or devices, addresses, or raw recordings in it, in commit messages or in test data (all invented).
- **Never change the sibling project ping-metro, nor remove anything there**: its scanner stays. Only ideas are taken from it.
- Everything received publicly can be analysed: explained where the meaning is certain, and always shown raw.
- The user wants to see AirTags: their row is always on the first page, also with none.
- A scan saves all data of every source, to see movements and distances afterwards. No microphone and no active search have been added.
- A mode that listens for 10 minutes also with the screen off. Every scan is kept: a new one must never replace another (it did at first, and the user lost one).
- Walk mode: a switch on the first page; it listens all the time while the phone moves, rests when the user sits down (then only the history scans, if it is on), and goes on by itself. Buses and trains count as moving.
- All scans are kept until the app is removed (the user removed the limit of 8 weeks on 2027-01-02): never delete one by age.
- Historical data: a scan of 30 s every 5 minutes in the background, if switched on (the user chose it over listening all the time).
- Travelling in time through a scan, as in Ping: playing the last 10 minutes from the first page, and moving between days.
- The film of a scan is cinematic, clear, and on the full screen; it may use anything in the raw log. 10 minutes play in 2. It was a radar at first: "a lot happening in the outer circle, but nothing meaningful", as outdoors only 0 to 5 of 100 devices are clearly heard. Say things, do not show dots.
- While a scan plays, who is new and who is gone stands out at the top: two boxes with numbers, and below them a changing list with names large enough to read (`Film.passingsAt`; names inside the boxes were not readable). Heard for the first or last time in the scan, at most 2 lines per step, those with a name first. A phone that changes its address is both.
- The radar names every device, even if crowded, and lists them below, one line each, nearest first. A tap on a word of its legend shows only those, in the radar and the list; again, all. Squares are the boxes of the Wi-Fi network in use (`ownOf`; saved as `inUse` in scans since 2027-01-01, not known in older recordings): which devices have joined it cannot be heard, and the app does not ask the network. "Wi-Fi in use" (`UseScreen`) has one line per box, most used first, with only the lit circle of the traffic light (the whole one is on its page), and below it in small letters all else it tells (`Beacon`: channel, width, who shares it, speed, power, connected devices, protection, handover…: the user wants it complete); its page explains the words.
- Metro look, UI in English. As in Monitor: colours only from `Metro`, titles in `Metro.Head`, what stands out in `Metro.Strong`, no bold text.
- The hunt (as in Pokémon, playful but interesting as data): a collection of types of things, a report after each scan, and all time. Kept for good, with the place where each was found, until the user erases it. Nothing medical is in it, and going closer is never rewarded, so that nobody is pushed towards people or homes.
- Rare means that the device itself is rare in the world (a drone, an industrial sensor), not that this phone has not met it before. So its rarity is fixed by what it is, never counted from the scans.

## Proposed, and not objected to
- It only listens: never connects to a device or joins a network. The INTERNET permission is there only for the map of the collection (`PlacesMap`, MapLibre with OpenFreeMap, as in Ping), which the user asked for: use it for nothing else. The server sees which area is looked at. No map while names are hidden.
- Nothing is saved except the 10-minute scans, walks, the history and the collection.
- When a device changes its address it counts as a new one: the app does not guess that both are the same.
- No label is better than a wrong one. What a finding does not prove is said on its page (`Meaning.doubt`).

## Layout (`android/app/src/main/java/uk/co/ekult/around/`)
- Plain Kotlin, unit-tested: `Advert` (blocks of an advert, kinds of address), `Decoder` (`Kind`, `Meaning`: what a device is, from all its adverts; `RANK` decides which part wins), `Names` (numbers to makers), `Network` (`Point` is one access point, `Router` probably one box; protection, WPS model, connected devices), `Sight` (`Heard` + meaning; `Disguise`), `Recording` (as received, so a better decoder can read it again).
- `Scanner`: one scan for whoever needs it (`use`: the screen, the service). Results arrive on the main thread. `Around` is what the pages show, for now and for a recording alike. A scan marks the access point the phone is connected to (`inUse` in `Point`, saved in the snapshot) and writes an `o` line for it in the raw log; `Wifi` reads results 4 s after asking (and again at 35 s), so the 30 s history scans get them too, and it still knows the own network when Android gives no list at all.
- `Moment` (plain Kotlin, unit-tested): a recording as it was in one step of 10 s (`Around.at`).
- `Film` (plain Kotlin, unit-tested): a whole recording to be played. `Raw` takes the levels (every 2 s) and the pace from the raw log; who is there in a step is the same as in `Around.at`. Captions (`KeyMoment`) are at least 6 steps apart, to be readable. `FilmTiles` draws a tile for each `Group` of kinds, `TimeScreen` is the player without Android's bars, `MomentScreen` the lists of the moment where it was stopped. `Recent.kt` (plain Kotlin, unit-tested) joins the short scans of the last 10 minutes into one film for the home page: they play one after another and the clock jumps over the gaps; `TimeScreen` takes its clock and title from it.
- `ListenService`: the 10 minutes. Foreground service, wake lock, notification at the end. Saves every minute two files in `files/recordings/`: `<start>-<length>-<devices>.json` (what the pages need: per device the strongest level in each step of 10 s) and `<start>.log.gz` (`RawLog`: everything received, each time, format in its comment; the film reads it).
- A walk (also `ListenService`) is a chain of usual 10-minute scans, so that film, pages and collection need nothing new; the next one begins before the last is saved. `Walk.kt`: `walks.json` says which scans belong together (`Walks`). `Motion` (plain Kotlin, unit-tested): moving or not, by the speed of GPS and by shaking; its limits were checked against the real scans (longest tram stop 50 s, rest after 3 min). At rest the service stays but the phone may sleep: the significant motion sensor wakes it, `isGoing` must confirm it (shaking first, GPS only after 20 s). The short scans use no GPS then but repeat the last position (`p` line, as Ping does). It ends by itself after 3 hours of rest or at 15 % battery. Cut off by Android, it goes on (`goOn`, or the sticky start). `WalkScreen` has the switch and the page; the film goes on with the next scan (`onEnd`).
- `HistoryService`: the short scans. Stays in the foreground, woken by an exact alarm (`Wake`); gives way to a 10-minute scan. Every 15 minutes (`gpsForShort` in `Snap.kt`) its scan also asks GPS and the satellite sky; always in 10-minute scans. `History` keeps them in `files/history/`; the numbers of a scan are in the name of its file (`Snap`, in the order of `Group`: **do not reorder or add groups** without reading the old names). `Day` (plain Kotlin, unit-tested) and `HistoryScreen` show a day; the list of a scan is the same page as for a 10-minute one.
- No scans from 0:00 to 7:00 until 7 January 2027 (`PAUSE_UNTIL`): Ping compares its battery use then.
- `Species` (plain Kotlin, unit-tested): the list of types with their `Grade`, judged by hand, and the rules (`signs`): one sign is "seen", two are "caught"; the number of a company counts one, a registered service two, a name only confirms. Every scan counts. **After changing the list or the rules, raise `RULES`**: the scans still there are then read again. Never change an `id`. `Collection` keeps one `Haul` per 10-minute scan in `files/collection.json`; everything else (`Album`) is worked out from them. `Report` (plain Kotlin) tells the facts of a scan, `HuntScreen` has the pages; a type shows all details of the chosen scan, as long as that scan is kept. The short scans are added up by day (`DayTally`), as one by one they would be too many to keep for good.
- `Stats` (plain Kotlin, unit-tested): what was heard, only counted (`Tally`, never names or addresses). `StatsScreens` shows it: the user wants all data turned into information that is understood, so each page says first in a sentence what its graph shows. Each graph has one measure and one colour. Google gets only words of the app's own list, the name of a company, or a model without serial number (`modelIn`), and the exact words are shown first.
- `Senses`: during a scan also GPS (on the short ones only every 15 minutes; every 10-minute scan has it; none while a walk rests), satellites, mobile network cells, magnetic field, acceleration and turn (every 200 ms), light, and the phone state (screen, battery, charging, network, location, Bluetooth, Wi-Fi; every 10 s; `x` line of `RawLog`). `Context.kt` (plain Kotlin, unit-tested) reads those lines and adds up a `Ledger` of totals for good, in `DayTally` and `Haul`, so that the raw logs need not be read again; existing days without one are filled from their logs the first time the collection is filled.
- `Route` (plain Kotlin, unit-tested): metres walked, `wentAlong`, rough distances, `trendOf`. `RouteView`: the way without a map, hidden when names are hidden.
- `HomeScreen`: the first page and the way between pages, a list of texts such as `kind LOST` or `device <address>`. With `recorded <start>` in it, everything is about that recording. `DeviceScreens`, `WifiScreen`, `RadarScreen`, `SettingsScreen`.
- `Metro`, `Accent`, `Theme`, `Ui`: from Monitor.
- `tools/scans.py` tells what raw logs contain, in totals only. Copy the logs outside of the repo and delete them afterwards.
- `tools/patterns.py` finds patterns in the devices (devices, rhythm, signals, unexplained), and `tools/together.py` joins Around's scans with an export of android-monitor (events, starts, servers) by time. Their output has real names, apps and servers: keep it out of the repo.
- `tools/disguise.py` makes disguised copies of scans with all their data, for testing (the user asked for it). They are in `recording-test/`, ignored by git, and in a second app on the phone, "Around demo" (`./gradlew assembleDemo`, `uk.co.ekult.around.demo`). Test there; the real scans are only ever read.
- `tools/lists.py` makes `companies.txt`, `services.txt` and `oui.txt` in the assets. They are not in git (the terms of the Bluetooth SIG do not grant passing them on): run it after cloning.

## Traps
- **The user may be using the phone.** Before every tap, screen dump or screenshot from the PC, check that Around is in front (`dumpsys window | grep mCurrentFocus`), and stop if not: a dump reads whatever is on the screen.
- Android's Wi-Fi lists are often only a part, and can leave out even the network in use. The live page keeps what was heard in the last 90 s and adds the network in use (`ownPoint`); a recording is saved as received and `Point.recentAt` fills the gaps.
- A box often has another name on each band: its row says all of them.
- The g55 has no 6 GHz Wi-Fi: those networks can never be heard.
- `uiautomator dump` does not work while the film plays (it waits for the screen to rest): tap by position.
- **Before a screenshot from the PC**, hide the names: `adb shell am start -n uk.co.ekult.around/.MainActivity --ez hide true`. It can only hide; showing them again is in the menu. Never open an unhidden page from the PC, nor print a recording.
- Apple's Find My (type 12): 2 bytes long means that the owner was near lately, 25 bytes that it is away. Bits 4 and 5 of the state: 1 AirTag, 2 other tags, 3 AirPods, 0 Apple device (from AirGuard, for the long form). In the short form they are only taken as "probably".
- Finders use "static" addresses but change them: `changesAnyway`. Do not call them recognisable.
- Logitech's devices give the number of IBM (0x0003) as their company: their service 0xFE61 tells the truth (`LOGITECH`).
- Beacons of Eddystone's type 0x30 seem to change their "static" address with each message: a few look like hundreds. Never count addresses as devices.
- A company number alone is weak evidence: many that are heard once belong to nobody, or to another company.
- The activity code of iPhones (type 10: "screen on", "driving"…, research of 2019) is shown as a number only: in our own scans its 16 values were about equally frequent, so it seems scrambled.
- Company 0x0000 (Ericsson on paper) is what careless makers leave there: ignored.
- Being heard at places far apart does not mean that it went along: a strong sender standing still is heard 100 m before and after it (8 false ones in the first walk). It must be heard strongly at both.
- With the screen off Android gives nothing to a Bluetooth scan without filters: a recording asks for every type of block (`ALL_BLOCKS`); only messages without any block are lost. The oldest scans asked for 8 types only.
- Android turns down Bluetooth scans that run long: the scanner starts again every 6 min. More than 5 starts in 30 s are refused.
- Android allows 4 Wi-Fi scans in 2 min on screen or with a foreground service: hence every 35 s.
- Location must be on in the phone, and "precise" for the app, or Android gives no networks.
- The moto's battery manager stops apps now and then (seen with Ping): a recording is therefore saved every minute.
- `Router` is a guess: neighbouring addresses. Two boxes of the same kind can be taken for one, and boxes with unrelated addresses for two.
- "Connected devices" is what the access point says (BSS load), added up over its networks.
- Blocks of Wi-Fi with number 255 are kept as 256 + their second number (`EXTENDED`); scans until 1 January 2027 lost it, so those do not know linked bands, and may give less speed.
- The sending power of an access point is often filled with 0: only 1 to 36 dBm counts. Metres worked out from it were nonsense ("100 to 3162 m" for a router at home): not shown.

## Commands
- `cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- `adb logcat -s Around`: start and end of a recording, only with totals.
