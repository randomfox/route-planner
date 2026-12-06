# Delivery Route Planner (Android)

Enter a start (depot), an end (or "return to start"), and a list of delivery addresses.
The app finds the visiting order with the lowest total drive time (or distance) and hands
the route to Google Maps for turn-by-turn navigation.

## Install

Download `RoutePlanner-v1.0.0.apk` from the [latest release](https://github.com/randomfox/route-planner/releases/latest),
open it on your phone and allow "Install unknown apps" for your browser/files app when asked.
Requires Android 8.0+.

## How it works

| Step | Implementation | File |
|---|---|---|
| Address → coordinates | Android built-in `Geocoder` (no API key). `lat, lng` input also accepted. | `geo/AddressGeocoder.kt` |
| Travel times between every pair | OSRM `table` API (real road network, asymmetric). Falls back to straight-line × 1.3 at 40 km/h if offline. | `routing/DistanceMatrix.kt` |
| Best order | Fixed start/end TSP path. **≤ 15 stops: Held-Karp, provably optimal.** More: nearest-neighbour + 2-opt + Or-opt local search. | `routing/RouteOptimizer.kt` |
| Navigation | Google Maps directions links, auto-split into parts of ≤ 9 waypoints; per-stop "Go" button. | `nav/MapsLinks.kt` |
| Scan a list | Take a photo (or pick one) of a printed/handwritten list; on-device ML Kit OCR reads it, a parser groups lines into addresses, and you review/edit before adding. | `scan/` |
| UI | Jetpack Compose, single screen; start/end remembered between launches; "Paste list" adds one stop per line. | `ui/` |

Supports up to 98 stops per route (100 points is the public OSRM table limit).

## Build

Open the folder in Android Studio (it will set up the Gradle wrapper and SDK), or with
Gradle 8.11+ and the Android SDK (platform 35) installed:

```bash
gradle wrapper && ./gradlew test assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

For a signed release build, create `keystore.properties` in the project root (git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=release
keyPassword=...
```

then run `./gradlew assembleRelease`.

## Before production use

- **OSRM demo server** (`router.project-osrm.org`) is for light/testing use only. Self-host OSRM
  (or implement `TravelMatrixProvider` with Google Routes / Mapbox / GraphHopper) and change the
  `OsrmMatrixProvider` base URL in `RouteViewModel`.
- APK size: the bundled ML Kit OCR model adds ~45 MB to the debug APK (all CPU types). For release,
  build an App Bundle (Play delivers one CPU type) or switch to the Play-services variant
  `com.google.android.gms:play-services-mlkit-text-recognition`, which downloads the model on first use.
- Times don't include service time at each stop, delivery time windows, or vehicle capacity.
  Those need a VRP solver (e.g. Google OR-Tools) rather than a TSP.

## License

MIT. See [LICENSE](LICENSE).
