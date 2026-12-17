# Masar · مسار

A native Android run, ride and walk tracker with a Wear OS companion. Record with the phone in your pocket and the screen off; get honest distance, live pace, splits, elevation, a pace-coloured route map, personal records, weekly goals and friendly challenges. English and Arabic (full RTL), light and dark, metric and imperial.

<!-- SCREENSHOTS -->

## What it does

- **Recording that survives real life.** Foreground location service, GPS smoothing, auto-pause at traffic lights, lock against pocket taps, hold-to-finish, spoken splits. If Android or an aggressive OEM task killer ends the process, the recording is restored from a Room checkpoint and continues.
- **GPS maths you can trust.** A Kalman filter in a local metric projection, jump rejection, a zero-velocity update for standing still and an accuracy-aware step size. Covered by 33 JVM unit tests against a simulated noisy route with known ground truth.
- **History and progress.** Month-grouped history with route thumbnails, a detail screen with a pace-gradient map, split bars and elevation / pace / heart-rate charts with scrubbing, week/month/year totals and personal records (fastest 1 km, 5 km, 10 km, half, longest, biggest climb…) found inside every activity.
- **Weekly goal and challenges.** A goal ring on the home screen; friendly weekly challenges shared as links, with no accounts and no server.
- **Health Connect.** Each workout is written with route, distance, climb, calories and heart rate; heart rate is read back for workouts recorded without a sensor.
- **Home-screen widget** (Glance): weekly progress and a one-tap start, turning into a live card with pause/resume while recording.
- **Wear OS app.** Start a run, ride or walk from the watch, see live distance, time, pace and heart rate, pause and finish. Heart rate comes from the watch's sensor through Health Services and streams to the phone.
- **GPX export** for any activity.

## Architecture

```mermaid
flowchart LR
  subgraph Watch[Wear OS app]
    WUI[Compose for Wear UI] --> Link[PhoneLink<br/>Data Layer]
    HR[HeartRateService<br/>Health Services] --> Link
  end
  subgraph Phone[Phone app]
    UI[Feature modules<br/>Compose + M3] --> VM[ViewModels]
    VM --> Data[core:data<br/>Room · DataStore · Health Connect]
    VM --> Ctrl[TrackingController]
    Ctrl --> Svc[TrackingService<br/>foreground · location]
    Svc --> Engine[core:tracking<br/>pure Kotlin engine]
    Svc --> Data
    Svc --> Bus[LiveSessionBus]
    Bus --> UI
    Bus --> Widget[Glance widget]
    Bus --> Pub[WearPublisher]
  end
  Link -- commands, heart rate --> Listener[PhoneListenerService] --> Ctrl
  Pub -- live session DataItem --> Link
```

| Module | Role |
|---|---|
| `core:model` | Plain Kotlin models shared by phone and watch (workouts, live session, Wear protocol) |
| `core:tracking` | The tracking engine: Kalman filter, auto-pause, splits, elevation, best efforts, polyline, GPX, route simulator. No Android types, fully unit-tested |
| `core:data` | Room database, DataStore settings, active-session checkpoints, Health Connect, challenge links, GPX export |
| `core:designsystem` | Theme, type, motion tokens, components, Canvas charts |
| `core:map` | MapLibre route map with pace gradient, route thumbnails |
| `feature:*` | onboarding, record, activities, progress, challenges, settings |
| `app` | Navigation shell, widget, Wear bridge, Hilt application |
| `wear` | Wear OS app |

Stack: Kotlin 2.2, Jetpack Compose with Material 3 and a custom theme, Hilt, Room, DataStore, Coroutines/Flow, WorkManager, Fused Location Provider, Glance, Health Connect, Wear Compose, Health Services, Data Layer API, MapLibre with OpenFreeMap tiles, kotlinx.serialization.

## Key decisions

Short version; the reasoning for each is in [DECISIONS.md](DECISIONS.md).

- The phone owns the recording and the watch mirrors it, so there is one source of truth and nothing to merge.
- The tracking engine is pure Kotlin, so the hard part is tested on the JVM in milliseconds and a simulated route drives exactly the same code as real GPS.
- No background-location permission: a foreground service with "while in use" location is enough.
- Challenges are local-first share links: no accounts, no server, no other people's data stored anywhere.
- MapLibre with OpenFreeMap: no API key, no billing.

## Build and run

Requirements: JDK 17 and the Android SDK (platform 36).

```bash
./gradlew :core:tracking:test testDebugUnitTest   # tracking maths + Android unit tests
./gradlew :app:installDebug          # phone app
./gradlew :wear:installDebug         # Wear OS app (same applicationId)
```

**Demo without walking around:** Settings → *Simulated GPS* records a realistic run around a 4.4 km loop in Tunis (noise, multipath jumps, a weak-signal stretch and a traffic-light stop), through the same engine as real GPS.

Release APKs for phone and watch are built and signed by GitHub Actions on every push to `main`; bumping `masar.versionName` in `gradle.properties` publishes a release. Signing keys live only in repository secrets (`scripts/setup-signing.ps1` creates and uploads them).

## Credits

Map data © OpenStreetMap contributors, tiles by OpenFreeMap, rendered with MapLibre. Fonts: IBM Plex Sans Arabic and Barlow Condensed (SIL Open Font License).
