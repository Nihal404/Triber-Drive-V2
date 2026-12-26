# Triber Drive V2 — native lightweight Android launcher source

Approved V2 dark frosted-glass concept for Nihal's 2026 Renault Triber, 10-inch landscape head unit.
V1 is unchanged. V2 is a separate installable package ID (com.nihal.triberdrive.v2), so it does not overwrite V1.

## Build and verification status

- This repository contains source and assets. GitHub Actions builds the debug APK and uploads it as a downloadable artifact. The preparation workspace has no Android SDK, Android Gradle Plugin, Gradle executable or device/emulator. Android build/installation, actual APK size, frame timing, RAM use, vendor integrations and ignition behavior are unverified.
- For an optional local build, open the project in Android Studio using a JDK 17, SDK 35, and a Gradle distribution compatible with Android Gradle Plugin 8.7.3 (Gradle 8.9). Build debug. A Gradle wrapper is not included; generate it locally if desired. The target is API 34; provisional minimum API 23, but actual head-unit firmware must be inspected.
- With compatible installed Gradle from project root: `gradle :app:verifyDebugApkSize`. On Windows, use `gradle.bat :app:verifyDebugApkSize` if required. This assembles the debug APK and fails if its size is at or above 20,000,000 bytes. Release counterpart: `gradle :app:verifyReleaseApkSize` (release signing separate). Release build enables R8 and resource shrinking.
- Only install as a normal app on a parked, authorized device after verifying firmware and backups. Keep the original launcher installed/enabled and test recovery before selecting this one as default.
- The 20 MB target is for the built launcher APK, not the Android OS, Metrolist, YouTube, map app or fuel database. User data grows with logging. The launcher contains no streaming player, WebView, bundled map SDK, weather SDK, database ORM, advertising or analytics libraries. No Gradle runtime dependencies. Boot video and car illustration are the only substantial packaged assets.
- Java parser validation and pure-Java FuelMath tests were executed in preparation. Android type checking and instrumented tests remain pending.

## V2 interactions

### Approved visual layout
- Dark simulated glass cards, champagne-gold accents, same two-column layout and large touch controls. Clock and date are horizontal. Normalized 1920x1080 coordinate canvas scales to actual available landscape space.
- Optimized silver 2026 Triber artwork, sourced from generated design reference. Actual car color remained unspecified.
- Background glass material is precomposed once at 960x540 (2 MiB ARGB); record texture is separately cached at 368x368 (~0.52 MiB). No actual live blur.
- Vinyl is a separate clipped native view, 12 FPS in default low-power mode and 20 FPS in normal mode only during active playback. Main dashboard progress redraws once per media second; clock updates on minute boundaries, location/weather/metadata changes redraw on events. No frame loop while paused. Foreground media callbacks and GPS unsubscribe on pause. Foreground location update interval approximately 2 s if GPS exists. No background service for GPS, no continuous trip recording. Weather and database use separate workers; weather caches for 45 minutes with failure backoff.

### Real media controller
- Choose Auto, Metrolist, YouTube, YouTube Music; launcher launches installed players and controls exposed Android MediaSessions through optional notification-listener access. No Meta/YouTube API reverse engineering, no download, no bundled music, no ad bypass, no embedded music provider.
- Metrolist official release package com.metrolist.music; debug com.metrolist.music.debug. YouTube package com.google.android.youtube and YouTube Music com.google.android.apps.youtube.music. Installed and compatible apps must expose media sessions. Actual media source/play/pause/previous/next/seek and artwork availability depend on each app version.
- Tap source label for source and access settings; tap play when no session is present. Initially grant notification access (optional). Controller caches metadata and playback state, artwork resized to 160x160; does not store notification contents. No unauthorized background playback or forced autoplay.
- App drawer shows all visible installed launchable apps with native grid and lazy-loaded icons. Long-press Apps for launcher settings.

### Fuel & mileage
- Tap Fuel & mileage for options, or Log fill + and History. While safely parked, enter litres, INR amount, odometer km and whether tank was completely filled. An optional pump name can be entered.
- With foreground location permission and a recent ≤120 s fix of ≤200 m reported accuracy, latitude/longitude are saved automatically at Save. If no place was entered and system geocoding is available, an asynchronous reverse lookup may fill a nearby address. Android's geocoder may contact a network service. Coordinates are retained locally, except on user export or optional system address lookup. A missing fix doesn't prevent logging; history indicates missing location. Does not claim an exact petrol station without user confirmation.
- SQLite local storage; most recent 200 rows listed and every row exported. Record details show liters, rupees, odometer, full/partial status, place and optional coordinates; delete with confirmation and recalculation; open map if coordinates present. CSV export uses system document picker, and optional system share sheet. No automatic phone sync, no remote upload, no account.
- Full-to-full method: distance = latest full fill odometer minus previous full fill odometer; fuel consumed estimate = sum of all partial and final refill litres **after** the start full fill through the next full fill. Mileage = distance / litres; cost/km = sum of payments in that interval / distance. Assumes comparable full tank fills, all intervening refills recorded, correct odometer and no leaks/drains. Until two valid anchors, display —. Partial fill records do not erroneously estimate fuel burned or tank level. Last complete interval displayed.
- Fuel gauge is **last reported**, not live: manual estimate from the vehicle gauge, or recorded 100% when user marks a full refill. Tap Fuel for manual level/clear. Actual fuel sensor requires a validated read-only manufacturer/CAN/OBD adapter integration after hardware inspection, not implemented because vehicle interface is unknown.
- Odometer can be used even if GPS is unavailable. GPS speed is approximate, not a replacement for vehicle instruments.

### Weather / settings / boot experience
- Weather is opt-in: enable from tile or settings. Approximate lat/lon rounded to two decimal places sent over HTTPS to Open-Meteo only during foreground refresh; no background location sharing. Cached result refresh target 45 min; stale label when >2 hours. No fake weather/fuel/media data in actual app.
- Home shortcut uses a locally stored destination; tap to set, long-press to edit. Map/file/phone shortcuts use Android intents; OEM radio/Bluetooth/CAN integrations depend on specific firmware. Wi-Fi/Bluetooth tiles open native settings; no restricted toggle bypass. Launcher-window brightness, music volume and mute.
- Optional in-launcher boot video (existing 6-second silent MP4, 77 KiB) at first process start and preview in settings. Default OFF; no firmware changes. Optional device offline English text-to-speech with both shortlisted Captain Nihal phrases, default OFF. Device must have an installed offline English TTS voice. This is not a verified ignition-linked customization; vendor boot/import and suspend/resume need hardware testing.
- YouTube opens only after a parked-use reminder and is blocked when recent GPS indicates motion; no video safety lockout bypass. App drawer/fuel editing blocked on known movement. GPS cannot establish that a stationary vehicle is safely parked, so use only when parked.

## Head unit onboarding
- Run handoff/inspect-device.ps1 as read-only inventory while parked with one authorized ADB device. Review outputs before sharing.
- Record baseline RAM, CPU, startup latency, screen size/density, package names and existing home resolver. Verify vendor MCU, CAN, reverse camera, steering controls, radio/amplifier/audio and sleep/wake.
- Test the V2 APK as a regular app first; verify normal stock Settings and stock launcher recovery. Set default Home only after testing.
- No automated debloat included. Review individual optional packages and undo plan. Never disable core OEM/vehicle/safety services, CAN gateway, reverse-camera or MCU functions. No root, no protected partition modification.
- Measure actual PSS/RSS and frame timing in idle and navigation/music mixed use on the 1GB device. No promise of lag-free operation; CPU/GPU and firmware are unknown. Debug then release shrink/size verification.

## References
- Metrolist project installation documentation: https://github.com/MetrolistGroup/Metrolist/blob/main/docs/install/android.md
- Android MediaSessionManager: https://developer.android.com/reference/android/media/session/MediaSessionManager
- Open-Meteo forecast API: https://open-meteo.com/en/docs

## Contents
- app/src/main and Gradle scripts: native code/resources.
- tests/FuelMathTest.java: pure Java test for full-to-full logic and validation.
- Original V2 source archive contains the approved design and original boot video reference.
- handoff/inspect-device.ps1: read-only ADB audit.
