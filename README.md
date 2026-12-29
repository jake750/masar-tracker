# Masar · مسار

A native Android run, ride and walk tracker with a Wear OS companion. Record with the phone in your pocket and the screen off; get honest distance, live pace, splits, elevation, a pace-coloured route map, personal records, weekly goals and friendly challenges. English and Arabic (full RTL), light and dark, metric and imperial.

![Masar: home, live recording, live map, run summary and the Arabic dark home](docs/screenshots/hero.png)

<table>
<tr>
<td><img src="docs/screenshots/onboarding.png" width="200" alt="Onboarding"></td>
<td><img src="docs/screenshots/charts.png" width="200" alt="Splits and charts"></td>
<td><img src="docs/screenshots/progress.png" width="200" alt="Progress and records"></td>
<td><img src="docs/screenshots/challenges.png" width="200" alt="Weekly challenge"></td>
</tr>
<tr>
<td align="center">Onboarding</td><td align="center">Splits &amp; charts</td><td align="center">Progress &amp; records</td><td align="center">Challenges</td>
</tr>
<tr>
<td><img src="docs/screenshots/activities-arabic-dark.png" width="200" alt="Activities in Arabic, dark"></td>
<td><img src="docs/screenshots/settings.png" width="200" alt="Settings"></td>
<td><img src="docs/screenshots/record-live.png" width="200" alt="Live stats"></td>
<td><img src="docs/screenshots/summary.png" width="200" alt="Run summary"></td>
</tr>
<tr>
<td align="center">Arabic, dark</td><td align="center">Settings</td><td align="center">Recording</td><td align="center">Summary</td>
</tr>
</table>

All screenshots come from the debug build on an Android 14 emulator, recording the built-in simulated route (a 5 km loop around Lac 1, Tunis) at 4–10× speed.

## What it does

- **Recording that survives real life.** Foreground location service, GPS smoothing, auto-pause at traffic lights, lock against pocket taps, hold-to-finish, spoken splits. If Android or an aggressive OEM task killer ends the process, the recording is restored from a Room checkpoint and continues; a session that was dead for hours is saved as it was, never silently dropped.
- **GPS maths you can trust.** A Kalman filter in a local metric projection, jump rejection, a zero-velocity update for standing still and an accuracy-aware step size. Tested on the JVM against a simulated noisy route with known ground truth, and against field scenarios from an independent review (multipath bursts, a 3-hour outage, tunnels, standing still).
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

## How it was verified

- **212 unit tests** (`./gradlew :core:tracking:test testDebugUnitTest`, run in CI on every push with ktlint and Android lint): GPS filtering against a noisy simulated route with a known length (where raw summing is far off), the review's field scenarios (re-seed after a multipath burst, a 3-hour outage, tunnels and stops in best efforts, stale heart rate), auto-pause, manual pause, splits, elevation hysteresis, process-death restore and the restore policy, out-of-order fixes, Room DAOs and the save transaction, personal records after a delete, the Health Connect queue, challenge links (including a compression bomb and malformed links), weeks across DST and time zones, route drawing across pauses and lost signal, starting with no fix or a late one, a phone without the fused provider, a simulator switch left on by an older version, the database update, and Compose UI tests (Robolectric) for the start screen without a signal, the permission flow, the live bar, whole digits in every frame and screen-reader labels.
- **On an Android 14 emulator**: onboarding and one-at-a-time permissions; a full simulated 5 km run (foreground service of type `location`, live notification, splits, map); pause, hold-to-finish, save, three new personal records; summary with splits, elevation, pace and heart-rate charts; GPX export through the share sheet (valid GPX 1.1 with per-point heart rate); history, progress, goals, challenge create and invite; settings; Arabic RTL and dark mode.
- **Process death**: the app process was killed (`kill -9`) in the middle of a recording; Android restarted the sticky service, the engine restored its checkpoint and the run continued and saved with consistent distance, time and pace.
- **After the independent review**, on the signed release build: `masar://record?start=1` opens the recorder without recording and the private start alias refuses outside callers; the Health Connect privacy screen; choosing "Approximate" location (this found a bug, now fixed with a test); Resume and Finish in the paused notification; panning the map and the "back to my position" button; the record screen at 2× font size; finishing stops the service with no restart.
- **After the first outside user's reports** (test fixes sent by hand): Start in airplane mode with a silent GPS, a first fix after a minute, a weak fix, a lost signal and a pause in the same run, location switched off, approximate-only and no permission, the network coming back during a run, and an update over 1.2.0 with a session in progress.
- **Not verified on a device**: real reception and the time to a first fix outdoors, a phone without Google services, the Wear OS app (built and compiled, no watch emulator on this machine) and the Health Connect write (the permission sheet opens with the right data types, but the system Health Connect app stopped responding on the overloaded emulator).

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

**Demo without walking around (debug builds only):** Settings → *Simulated GPS* records a realistic run around a 4.4 km loop in Tunis (noise, multipath jumps, a weak-signal stretch and a traffic-light stop), through the same engine as real GPS.

GitHub Actions builds and signs on every push to `main`: one phone APK per CPU (`arm64-v8a` fits almost every phone), a universal APK, the AAB for Play, and the Wear APK. Bumping `masar.versionName` in `gradle.properties` publishes a release. Signing keys live only in repository secrets (`scripts/setup-signing.ps1` creates and uploads them).

## Credits

Map data © OpenStreetMap contributors, tiles by OpenFreeMap, rendered with MapLibre. Fonts: IBM Plex Sans Arabic and Barlow Condensed (SIL Open Font License).
