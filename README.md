# Around

What your phone can hear around it, and you cannot: the Bluetooth devices and Wi-Fi networks near you, and what they tell everybody about themselves, explained in plain sentences with the raw bytes below.

- **AirTags and other finders**, and whether their owner is near.
- **Who can be recognised again**: devices that say their name or never change their address.
- **Wi-Fi boxes**: protection, make and model, how many devices are connected.
- **Radar**, and **10 minutes of listening with the screen off**: played back moment by moment, with the way you walked, rough distances and what went along with you. Everything received is saved on the phone for your own analysis (`RawLog.kt` describes the format).
- **History**, if you switch it on: a scan of 30 seconds every 5 minutes in the background, and whole days to play and look back at.

It only listens. It has no internet permission, never connects to anything, and says what its findings do not prove. Kotlin and Compose, in the style of Windows Phone. Made for one phone (moto g55, Android 16) and not tested on others.

## Build

```
python3 tools/lists.py   # downloads the public lists of makers; without them no maker has a name
cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

It needs the Android SDK (`android/local.properties`) and a JDK: change `org.gradle.java.home` in `android/gradle.properties` to yours.

## Where the knowledge comes from

No code was copied from these projects, only facts about formats and ideas:

- [furiousMAC/continuity](https://github.com/furiousMAC/continuity): what Apple devices send.
- [AirGuard](https://github.com/seemoo-lab/AirGuard): how AirTags and other finders tell whether their owner is near.
- [MetaRadar](https://github.com/BLE-Research-Group/MetaRadar): telling devices that protect themselves from those that can be followed.
- [WiFiAnalyzer](https://github.com/VREMSoftwareDevelopment/WiFiAnalyzer), [OpenDroneID](https://github.com/opendroneid/receiver-android), and the IETF draft [Detecting Unwanted Location Trackers](https://datatracker.ietf.org/doc/draft-ietf-dult-accessory-protocol/).
- Numbers of companies and services: [Bluetooth SIG](https://www.bluetooth.com/specifications/assigned-numbers/). Makers of network cards: [IEEE](https://standards-oui.ieee.org/).

Font: Selawik (Microsoft). Licences in `android/app/src/main/assets/licenses`.
