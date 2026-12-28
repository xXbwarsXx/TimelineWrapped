# TimelineWrapped

A privacy-first Android app that turns a Google Maps Timeline JSON export into weekly, monthly and yearly travel summaries.

## First version

- Import the official Android Google Maps Timeline JSON export.
- Parse large exports incrementally without loading the complete JSON document into memory.
- Keep the original export in app-private storage on the device.
- Show weekly, monthly and yearly distance, activity, visit and transport summaries.
- Generate a simple text summary that can be shared from Android.

## Importing your data

On Android, open **Settings → Location → Location services → Timeline → Export Timeline data**, save the `Timeline.json` file, then open TimelineWrapped and import it.

The export is processed locally. TimelineWrapped does not upload location history to a server.

## Build

Open this project in Android Studio (Giraffe or newer), or run `gradle assembleDebug` with JDK 17 and Android SDK Platform 35 installed.

GitHub Actions builds a debug APK on every push to `main` and uploads it as an artifact.

## Roadmap

- [x] Local JSON import and parsing
- [x] Weekly, monthly and yearly summaries
- [x] Animated dark Material 3 dashboard
- [x] GitHub Actions debug APK build
- [ ] More detailed route maps and shareable image cards
- [ ] Optional sign-in / direct sync only if Google provides a supported Timeline access mechanism


## Version 0.3.0

- Separate interactive map tab with OpenStreetMap/CARTO map tiles.
- Tap visited-place markers to see place names and visit counts.
- Interactive weekly, monthly and yearly activity chart.
- Adaptive launcher icon.
- Stable debug signing key for upgrade-compatible debug APK builds.

**Debug signing note:** the repository contains a public, non-production debug key so successive CI APKs can update each other. Do not use this key for production releases.
