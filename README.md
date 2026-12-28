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


## Version 0.4.0

- Fixed Google Timeline coordinates with degree symbols.
- Interactive visit map with clustered markers and an optional GPS route layer.
- Parses Google frequent places, commute patterns and travel-mode affinity metadata.
- Shows recognized longer-trip memories in the summary.
- Keeps rawSignals (including Wi-Fi scan identifiers) out of the app.
- GPS traces are kept separate from activity distances to avoid double counting.

The map uses OpenStreetMap/CARTO tiles and Leaflet libraries over the internet. Place coordinates and route geometry are prepared locally from the imported export.


## Version 0.5.0

- Fixed the map HTML data injection so the JavaScript receives valid JSON (the previous build kept an extra backslash before the injected arrays).
- Added a visible map loading timeout, retry action and tile-provider fallback.
- Removed the optional marker-cluster plugin dependency; 313 unique visit markers are light enough for Leaflet's built-in feature group.
- Added explicit, user-triggered Google Place ID address resolution through Geocoding API v4.
- Resolved place addresses are cached locally. No place IDs are sent until the user saves an API key and starts the lookup.
