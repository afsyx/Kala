# Kala

<p><img src="docs/badges.svg" alt="Android 8.0+, Offline, AGPL-3.0-only"></p>

*[Türkçe](README.tr.md)*

<img src="docs/logo.svg" width="112" align="right" alt="Kala app icon">

**About 200 KB** for an offline Android prayer app with no ads, tracking, or Internet permission. Your data stays on your device.

Smaller than a photo. Kala covers **869 districts in Türkiye** (plus 130 linked districts) and **114 cities worldwide**. It includes GPS and time zone calculations, an astronomical Hijri calendar, a Qibla compass, 21 adaptive widget layouts, and support for **79 languages**.

**Compatible with published prayer calendars in Türkiye.**

<p align="center">
  <img src="docs/screenshots/Kala-1.0-01-istanbul.png" width="31%" alt="Prayer times in Beyoğlu, Istanbul">
  <img src="docs/screenshots/Kala-1.0-02-new-york.png" width="31%" alt="Qibla compass in New York">
  <img src="docs/screenshots/Kala-1.0-03-rome.png" width="31%" alt="Settings in Rome, Italy">
</p>

## Prayer time engine

Kala computes the Sun’s position once per day to determine sunrise and all five prayer times. Its offline catalog covers **1,113 locations**, with support for local time zones, daylight saving time, and high-latitude calculations. The Hijri calendar calculates the start of each month from lunar conjunction and crescent visibility.

## Features

- **79 languages** with right-to-left layouts.
- Qibla compass, monthly calendar, and Ramadan timetable.
- Custom sounds and reminders before or at each prayer time.
- Resizable widgets for prayer times and the countdown.

## Installation

Kala requires Android 8.0 or later. For a packaged release, download `Kala-1.0.apk` from [Releases](../../releases) and open it on your device.

### Build from Source

With JDK 17, Android SDK Platform 36, Python 3, and Node.js installed, set `ANDROID_HOME` to your SDK path.

```bash
./gradlew coreTest assembleDebug lintDebug
./gradlew assembleRelease
```

### APK Verification

GitHub Actions builds the signed APK from the tagged source. The [release page](../../releases) links to the exact source commit and build run. Compare the downloaded APK’s SHA-256 hash with `SHA256SUMS` to check that it matches the published file.

## Known Limitations

- Local calendars may use different calculation conventions. Hijri dates can vary with local observations.
- GPS locations outside the catalog use your device’s time zone. Qibla compass accuracy depends on the device’s sensors and nearby magnetic interference.

## Disclaimer & License

- **Independent software.** Kala is an independent open-source project with no affiliation, sponsorship, or endorsement from any religious institution, government authority, or platform provider.
- **Provided as is.** Kala is licensed under [GNU AGPL-3.0-only](LICENSE) and provided without express or implied warranty. See Sections 15 and 16 of the license.
