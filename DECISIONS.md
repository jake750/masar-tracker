# Decisions

Built autonomously; each choice below was made without a check-in, so the reasoning is written down.

## Toolchain
- **Gradle 8.14.3, AGP 8.13.2, Kotlin 2.2.20, KSP 2.2.20-2.0.4, Hilt 2.57.2, Compose BOM 2026.01.01.** Newer AGP 9 / Kotlin 2.3 exist, but these were already in the local Gradle cache and are a known-good combination. A weak laptop and an unattended build favour fewer moving parts over the newest numbers.
- **compileSdk/targetSdk 36, minSdk 26 (phone) and 30 (Wear).** 26 gives adaptive icons, notification channels and java.time without desugaring; 30 is the floor for current Wear Compose and Health Services.
- **Convention plugins in `build-logic`** so feature modules have three-line build files.

## Architecture
- Multi-module clean architecture: `core:model` (pure Kotlin), `core:tracking` (pure Kotlin, all the maths, unit-tested on the JVM), `core:data` (Room, DataStore, Health Connect, challenge links, GPX), `core:designsystem`, `core:map`, one module per feature, `app`, `wear`.
- **The tracking engine is pure Kotlin with no Android types.** It takes location samples and returns state, so the Kalman filter, auto-pause, splits and best efforts are tested with plain JUnit, and a simulated route drives the same code as real GPS.
- **The phone owns the recording, the watch mirrors it.** The watch has no GPS on many models and pairing two recorders creates merge problems. The watch starts/pauses/finishes the phone session and adds wrist heart rate; the phone publishes the live state as one Data Layer item.

## GPS processing
- **2-axis constant-velocity Kalman filter** in a local east/north metre projection, with measurement noise from the reported accuracy.
- **Jump rejection:** a fix is dropped when its innovation fails a χ² test (2 dof, 99.9 %, 13.82) *and* the implied speed is above the sport's maximum. After four consecutive rejections the filter re-seeds (the first fix after a tunnel is usually right and the old state wrong).
- **Zero-velocity update** when the GNSS Doppler speed is under 0.3 m/s: stops the drift "spider web" at traffic lights.
- **Doppler-along-heading velocity updates were tried and removed**: they added ~3 % distance on corners.
- **Accuracy-aware minimum step** `max(sport.minStep, accuracy × 0.75)` before distance accumulates. GPS zig-zag adds about σ²/(2·step) per step, so the step grows when accuracy is poor.
- **Auto-pause** uses Doppler speed with hysteresis (pause below the sport's threshold after a delay, resume above a higher one) and stops moving time retroactively from when the slowdown began.
- **Elevation** is smoothed (EMA) with a 3 m hysteresis before it counts as gain; raw GPS altitude otherwise doubles the climb.
- Tests: 33 unit tests on the route simulator's noisy loop (distance within a few percent of truth, stationary jitter removed, multipath jumps rejected, auto-pause triggers, splits interpolated, process-death restore).

## Reliability
- **Foreground service, type `location`**, a partial wake lock capped at 6 h, `START_STICKY`, and a Room checkpoint every few seconds. After process death the service (or the next app launch) restores the engine state from Room and bridges the gap, counting the gap distance only when it is physically plausible.
- **Battery-aware sampling:** 1 s for rides, 1–3 s on foot depending on the GPS mode and battery saver; slower when auto-paused.
- **Android 12+ refuses background foreground-service starts** (e.g. a watch command while the app is closed). The controller catches it and posts a one-tap "start on phone" notification instead of failing silently.
- **OEM killers:** the settings screen links to dontkillmyapp.com and asks for the battery-optimisation exemption, explaining why.

## Permissions
- Asked **in context, one at a time**, when the user first taps Start (also offered at the end of onboarding): precise location (required), notifications, activity recognition (cadence), battery exemption (optional). Each card says what breaks without it. Permanently denied → a direct link to app settings instead of a dead button.
- **No background-location permission**: the foreground service makes "while in use" enough, which is both simpler and what Play policy prefers.

## Maps
- **MapLibre + OpenFreeMap** (`tiles.openfreemap.org/styles/liberty` and `/dark`). No API key, no billing account, OSM data with attribution in Settings. Google Maps would need a key and billing; Mapbox needs a token.

## Challenges ("friends")
- **Local-first share links instead of a backend.** A challenge is a small JSON payload (gzip + base64url) in a `masar://challenge/…` link; progress updates are `masar://progress/…` links. The friend taps the link, the app imports it, and each side's own value is always recomputed from local workouts. No account, no server to keep alive, no personal data stored by anyone. The cost: progress updates are manual (send a link) instead of live. A free backend (Supabase/Firebase) would need account creation, which wasn't possible unattended, and a portfolio app shouldn't hold other people's data without a privacy policy.

## Health Connect
- Writes each finished workout (exercise session with route, distance, elevation, active calories, heart rate). Reads heart rate to fill workouts recorded without a sensor. Runs in a WorkManager job so a slow provider never blocks saving.

## Design
- Research pass (Strava, Nike Run Club, Apple Fitness, Komoot): one huge number while recording, lock against pocket taps, hold-to-finish, post-run summary that celebrates records, history grouped by month, weekly goal ring.
- **Palette:** ink `#0E1113` / paper `#F6F5F0` with a single "volt" accent `#D4FF3A`. Chart colours per metric (distance, pace, elevation, heart) were checked with the dataviz validator for both themes; labels are always present so colour is never the only cue.
- **Type:** IBM Plex Sans Arabic for UI (one family for Latin and Arabic) and Barlow Condensed for numbers (tabular, narrow, readable at a glance). Both OFL.
- **Western digits in Arabic too**: running numbers (pace 5:12, 10.42 km) are read at a glance and Western digits are what Tunisian and most Gulf users see on every sports watch.
- **Motion tokens** (springs: bounce 0.55/400, soft 0.82/300; exit 200 ms anticipate; press scale .94; 50 ms stagger, max 8) live in one file. Reduced motion follows the system animator scale.
- **Icon:** one continuous route that runs out from a start dot, makes a lap and carries on. An earlier closed-loop version read as a "9" and was dropped. Volt on ink; monochrome themed icon included.

## Wear OS
- Same `applicationId` and signing key as the phone (required for the Data Layer).
- Heart rate from Health Services `MeasureClient`, sent to the phone in 5-second batches (one message instead of one per beat). Runs in a `health` foreground service with an Ongoing Activity so it continues with the screen off.
- Finish on the watch needs a second tap within 3 s (no accidental finishes from a sleeve).

## Release
- CI on GitHub Actions: unit tests, then signed release APKs for phone and Wear. The keystore lives only in repository secrets (base64), never in the repo. Without secrets CI falls back to debug signing so forks still build.
- Private repository; nothing published to any store.

## Found on the emulator (2026-12-17)
- **Time never runs backwards in the engine.** A restored session starts with an empty Kalman filter, so the filter's own out-of-order check had nothing to compare with. A sped-up simulation restarted its clock behind the checkpoint and rewound moving time (a "fastest 1 km in 0:00" record appeared). The engine now refuses any fix not newer than its last committed point, and the simulator resumes from the checkpoint time. Real GPS can deliver late batched fixes too, so the guard stays for both.
- **Numbers are laid out LTR with Western digits in Arabic.** Rolling digits sit in their own LTR row, and string templates take `%s` with Kotlin-formatted numbers, so "5.05" never flips or switches digit sets between screens.
- **Rolling numbers are clipped and short (220 ms, no overshoot).** At a glance a number must never show two values at once; the bouncy overshoot stays on buttons and sheets.
- **String keys are unique per module.** Android merges resources by name, so two modules both defining `empty_title` silently showed the wrong text on one screen.
