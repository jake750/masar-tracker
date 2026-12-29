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
- **Accuracy-aware minimum step** `max(sport.minStep, accuracy × 0.75)` (× 2 when the fix has no Doppler speed) before distance accumulates. GPS zig-zag adds about σ²/(2·step) per step, so the step grows when accuracy is poor.
- **Auto-pause** uses Doppler speed with hysteresis (pause below the sport's threshold after a delay, resume above a higher one) and stops moving time retroactively from when the slowdown began.
- **Elevation** is smoothed (EMA) with a hysteresis before it counts as gain; raw GPS altitude otherwise doubles the climb. Smoothing time and threshold (3 m or more) follow the vertical accuracy the receiver reports.
- Tests: unit tests on the route simulator's noisy loop (distance within a few percent of truth, stationary jitter removed, multipath jumps rejected, auto-pause triggers, splits interpolated, process-death restore).

## Reliability
- **Foreground service, type `location`**, a partial wake lock (2 h, re-armed hourly while recording), `START_STICKY`, and a Room checkpoint every few seconds. After process death the service (or the next app launch) restores the engine state from Room. A gap of up to 60 s is bridged when the implied speed is plausible; a longer one starts a new segment and adds no distance or time. A session silent for over 2 h is saved as it was instead of resumed.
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
- **Motion tokens** (springs: bounce 0.55/400, soft 0.82/300; exit 200 ms anticipate; new screens appear in 220 ms; press scale .94; 50 ms stagger, max 8) live in one file. Reduced motion follows the system animator scale, also when it changes while the app is open.
- **Icon:** one continuous route that runs out from a start dot, makes a lap and carries on. An earlier closed-loop version read as a "9" and was dropped. Volt on ink; monochrome themed icon included.

## Wear OS
- Same `applicationId` and signing key as the phone (required for the Data Layer).
- Heart rate from Health Services `MeasureClient`, sent to the phone in 5-second batches (one message instead of one per beat). Runs in a `health` foreground service with an Ongoing Activity so it continues with the screen off.
- Finish on the watch needs a second tap within 3 s (no accidental finishes from a sleeve).

## Release
- CI on GitHub Actions: unit tests, then signed release APKs for phone and Wear. The keystore lives only in repository secrets (base64), never in the repo. Without secrets CI falls back to debug signing so forks still build.
- Public repository; nothing published to any store.

## Found on the emulator (2026-12-17)
- **Time never runs backwards in the engine.** A restored session starts with an empty Kalman filter, so the filter's own out-of-order check had nothing to compare with. A sped-up simulation restarted its clock behind the checkpoint and rewound moving time (a "fastest 1 km in 0:00" record appeared). The engine now refuses any fix not newer than its last committed point, and the simulator resumes from the checkpoint time. Real GPS can deliver late batched fixes too, so the guard stays for both.
- **Numbers are laid out LTR with Western digits in Arabic.** Rolling digits sit in their own LTR row, and string templates take `%s` with Kotlin-formatted numbers, so "5.05" never flips or switches digit sets between screens.
- **Rolling numbers are clipped and short (220 ms, no overshoot)** (replaced on 2026-12-29, see the end). At a glance a number must never show two values at once; the bouncy overshoot stays on buttons and sheets.
- **String keys are unique per module.** Android merges resources by name, so two modules both defining `empty_title` silently showed the wrong text on one screen.

## Independent review fixes (2026-12-17)
An outside review drove the compiled engine with field scenarios (multipath bursts, a 3-hour outage, tunnels, standing still). Each tracking bug became a unit test in `FieldScenariosTest`, `RestorePolicyTest` or `BestEffortsAndPolicyTest` before it was fixed.

**Tracking**
- **A re-seed is counted once, and only as far as you could have gone.** After four rejected fixes the filter re-seeds; the jump now adds the shorter of the straight line and current speed × gap. A 600 m route with a multipath burst measured 1067 m; it now stays within 30 m.
- **An outage is a gap, not a long run.** Restoring closes the moving stretch at the checkpoint. The first fix after it is bridged only if it comes within 60 s and the implied speed is plausible; otherwise a new segment starts and the gap adds no distance and no moving time (a 3-hour outage used to add 3.3 km and 3 h 10 min).
- **Best efforts count moving time only.** A gap over 12 s counts only if the distance covered across it shows movement (≥ 0.5 m/s); a café stop or an auto-pause no longer makes a "fastest 5 km".
- **Sensors expire.** Heart rate and cadence older than 10 s read as absent, and heart rate is averaged only while recording, not while paused.
- **Standing still with Doppler speed stays under 10 m in 10 min** with auto-pause off (it was 49 m): stationary fixes no longer commit on the time rule. Known limit, logged rather than hidden: fixes with no Doppler speed at all (rare on phones, common in emulators) still drift, on average 18 m and at worst 77 m over 20 simulated 10-minute stops (it was 316 m on average).

**Recorder lifecycle**
- **Finish is idempotent.** A finishing flag is set synchronously, the tick loop and GPS are cancelled before saving, and a FINISHED state is never checkpointed, so the save transaction can't be undone by a late tick (the old race left a stuck notification and blocked the next start). A second Finish from watch and phone is ignored.
- **Nothing interrupted is dropped silently.** At start-up a recent unfinished checkpoint continues; one older than 2 h (or finished) is saved as it was at the checkpoint, or dropped if under 100 m, with a notification either way (`RestorePolicy`). A tap on Start while an interrupted run waits continues it instead of discarding it.
- **A monotonic session clock.** Fix and tick times come from `elapsedRealtimeNanos` mapped onto an epoch anchor taken at start; an NTP correction or a time-zone change can no longer rewind moving time or drop every fix after it.
- **Auto-start happens once per screen.** The widget/watch start request is consumed through `SavedStateHandle`, so Discard (or a too-short save) no longer starts a new recording by itself.
- **Notification follows the state:** Pause while recording or auto-paused; Resume + Finish while paused; a chronometer only while moving; reposted only when something visible changes (at most every 5 s) instead of every second.
- **Battery:** GPS is off during a manual pause; with the screen off and no spoken splits, fixes are batched (`setMaxUpdateDelayMillis`, up to 15 s); the wake lock is bounded to 2 h and re-armed hourly while recording instead of a fixed 6 h.
- **Saved titles are localised** ("جري صباحي", "Evening ride") from string resources.

**Security, privacy and data**
- **No silent GPS start from outside.** `masar://record` (with or without `?start=1`) only opens the recorder. The start-now extra is honoured only through a non-exported activity alias that the widget and the watch prompt use.
- **Challenge links are bounded:** at most 64 KB before and after decompression (a few hundred bytes can no longer inflate into megabytes) and at most 50 members.
- **Health Connect is honest:** simulated workouts are never written; every record has a client id `masar-<id>-<kind>` with a version, so a retried sync replaces instead of duplicating, and deleting a workout in Masar deletes its records there. `READ_EXERCISE` was dropped (it only fed a counter in Settings). The rationale link opens a real privacy screen, not the home screen.
- **Backups:** the workout database goes to the cloud only when the backup is end-to-end encrypted (`clientSideEncryption`, `disableIfNoEncryptionCapabilities`); a phone-to-phone transfer carries everything. An in-progress session restored from a backup is days old, so it is saved or dropped, never resumed.
- **"Approximate" location is a grant, not a refusal.** Found on the emulator during the review: the card treated it as "don't ask again" and sent people to settings. It now asks once more (Android shows its "change to precise" dialog) and opens settings only if that answer is approximate too.
- **Altitude is above sea level on Android 14+** (`AltitudeConverter`); GNSS altitude is height above the WGS84 ellipsoid, which differs from sea level by tens of metres. Older Android versions keep the ellipsoidal value (gain and loss are unaffected; only the absolute altitude is offset).

**Watch, widget, performance**
- **The watch follows the session, not its screen.** A `WearableListenerService` receives the phone's live DataItem and starts or stops heart-rate measuring with the watch screen off or the app closed; the heart-rate service also watches the session and stops on finish.
- **No urgent Data Layer write every second.** Status changes go out at once; numbers at most every 3 s and only while a Masar watch (`masar_watch` capability) is reachable.
- **Widget data is collected inside the Glance composition,** and a daily refresh just after midnight rolls the weekly total over (Glance widgets have no update period).
- **The live route reads only new points**: Room observes a `COUNT/MIN` query and the store appends what was inserted since, instead of re-reading the whole track on every fix.

**Accessibility and UX**
- Status changes (Recording → Auto-paused) are a polite live region; times read in words ("12 minutes, 34 seconds", ICU `MeasureFormat`); metrics are one node with their label.
- `onSurfaceFaint` is for icons and guides only and now meets 3:1 on every surface (light `#767E82`, dark `#7E878D`); text that used it moved to `onSurfaceMuted` (≥ 4.5:1).
- Display numerals grow with the font size up to 1.3×, and the hero distance shrinks to fit the width ("123.45" on a long ride no longer clips).
- The streak survives the start of a week until that week ends; external links (Play Store, dontkillmyapp) can't crash when nothing handles them; the follow map stops re-centring once you pan and offers a "back to my position" button; the route breaks at pauses and is coloured by ~240 pieces instead of a 24-stop gradient; the live bar shows the state in words and a chevron, not a pause glyph; approximate-only location gets its own explanation.

**Build and CI**
- Release APKs are split per CPU (arm64 18 MB, armeabi-v7a 14 MB, x86_64 18 MB, against 54 MB universal: MapLibre's native libraries are most of it) plus the universal APK; CI also builds the AAB (27 MB). All are signed with the release key (`CN=Masar`) from repository secrets.
- CI runs ktlint (the standalone CLI; rules in `.editorconfig`) and Android lint with a baseline for issues that predate it; new lint errors fail the build. The ktlint Gradle plugin was tried first and dropped: it pulls code generation for every variant into its task graph, which took over 40 minutes on the development laptop.

## Second full review (2026-12-23)

**Tracking**
- **On foot, Doppler speed limits the zig-zag.** GPS noise makes every step a little longer than it was, and on a walk that adds up. A step may now be at most 3 % longer than speed × time says, and is never cut below 88 % of itself, because some receivers report too low a speed at walking pace. Rides are left alone: their steps are long against the noise. In simulation (40 noisy sessions each, mean absolute error / worst): run at 1 s 2.4 / 4.0 % → 0.3 / 0.6 %; walk at 1 s 5.9 / 7.5 % → 0.1 / 0.4 %; walk at 3 s 10.7 / 12.5 % → 0.9 / 2.5 %; ride unchanged at 1.0 / 1.8 %. The simulated Doppler speed has no systematic error, so real walks will do worse than this; it has not been measured in the field.
- **Resuming counts from the moment of setting off,** not from the fix that confirmed it (seconds later when sampling is slow), but never from before the first fix after an outage.
- **The displayed speed is smoothed over time, not over fixes,** so it reacts as fast at 3 s sampling as at 1 s, and it is unknown after 20 s without a fix.
- **Held-back fixes are fetched** before a pause, before finishing and before the sampling changes: with the screen off the chip can hold up to 15 s of them.

**Data**
- **A friend's clock may be wrong.** "Newest wins" let a time in the future block every later update, so imported times are capped at now, and each import is one transaction.
- **Settings that cannot be read are retried;** the app opens with the defaults meanwhile and moves to the real ones when they arrive. A damaged file starts over.
- **Deleting a workout recomputes only the records it held.**
- **The first day of the week belongs to the region, not the language.** Choosing Arabic inside the app leaves a locale without a country, so the region comes from the phone.
- **Simulated workouts still count** towards records, goals and challenges: the demo exists to show those screens.

**Map**
- **When the online style cannot load, the route is drawn on a plain background** instead of not at all.

**Watch**
- **The watch received no live numbers during a run.** "Last asked" started at `Long.MIN_VALUE`, so "now minus last asked" overflowed and the watch was never looked for. The time is now null until the first question; a cancelled question is asked again.
- **Heart rate stops by itself** after 30 minutes without a word from the phone.

**Build and CI**
- **The build job can only read the repository;** a separate job, which runs no project code, publishes the release and tags the commit that was built. Downloads (Gradle, ktlint) are checked against a SHA-256.
- **Only English and Arabic resources are packaged,** and the bundle keeps both on every phone, or the language switch would have nothing to switch to.
- **Baseline profile written by hand** (all of Masar's own code). Its effect on start-up has not been measured: that needs a device.
- **MapLibre's keep rules were left alone.** They hold back shrinking, but a mistake there shows only on a device.

## First outside user (2026-12-29)

Six reports from the first person outside the project who recorded a walk with Masar, in another country and with a weak connection. Three could be reproduced on the emulator with version 1.2.0 (two screens drawn over each other, the late clock, the cut digits); the rest was traced in the code and its history.

**Starting a recording**
- **The clock starts with the tap on Start, not with the first fix.** Until now the engine waited for a fix of 40 m or better, so with airplane mode on and a silent GPS the screen stood at 0:00 with only a Cancel button. Now time runs at once, the screen says it is waiting for GPS, pause and finish work, and distance begins with the first good fix.
- **The time before the first fix counts in moving time, not in the average.** Nobody knows how far that stretch was, so it would make every pace look slower than it was. It is stored with the workout (`waitedMs`, database version 2) and named under the summary when it is 10 s or more.
- **Two sources, one stream.** Google's fused provider and the phone's own `GPS_PROVIDER` are listened to together; `ProviderChooser` uses the platform's fixes when the fused provider is silent or absent, and never mixes both, which would add zig-zag. A phone without Google services can record.
- **The search starts when the start screen opens** and goes on without a break through Start. A cold receiver without internet still needs minutes for its first fix (it has to receive the orbits from the satellites); the app can't shorten that, so it says so after 30 s.
- **After a restart the clock goes on at once.** Fixes from before the restart are refused: on the emulator an old position handed over by Android had put minutes on the clock that nobody ran.

**Where the map starts**
- **No made-up place, ever.** Up to 1.1.2 the start map fell back to the simulator's start in Tunis when no position was known. It now shows the last known position or the whole world.
- **The GPS simulator exists only in debug builds.** The switch used to stand in Settings for everyone, and settings travel with a backup. A release ignores a switch left on by an older version, closes a simulated session left behind instead of continuing it, and no intent can start one. In debug builds the pill is red and "Use real GPS" is one tap away; simulated workouts carry a badge in the list.
- **A locate button on the start map** with one state each for searching, found, no permission and location switched off. The last two lead to the permission or the system switch.
- **The map style is kept on the phone** and the map tries again by itself (after 5 s, then up to every minute), so streets appear when the network comes back. Without network the route is drawn on a plain ground.

**The gap in the route**
- **A gap in the line was a pause or an outage of more than a minute;** its distance was never counted, but nothing said so. A lost signal inside a stretch was drawn as if it had been walked, although only the straight line was known. Both are now thin dashed lines (`trackRuns`, `trackGaps`; lost means at least 20 s and 40 m between two fixes), and the summary says which kind is counted: the straight line across a lost signal, nothing across a pause. No distance is invented.

**Screens and numbers**
- **The old screen leaves before the new one enters.** Both used to be drawn over each other for most of the change, with the bottom bar on top. The old one now fades in 80 ms, together with its bar, and only then does the new one appear.
- **A digit is replaced, not rolled.** The clipped roll showed a cut digit for a few frames each second. The new digit is there whole from the first frame and only rises by 8 % of its height.
- **Messages about the signal have a place of their own,** so the numbers don't jump when one comes or goes.

**Known limits**
- Real reception, the time to a first fix and the platform provider on a phone without Google services have been tried only with test fixes on an emulator.
- Simulated workouts recorded with an older version stay in the history and in the totals; they can be deleted.
