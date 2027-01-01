# Triber Drive V2 — Android launcher

Approved V2 dark frosted-glass concept for Nihal's 2026 Renault Triber, 10-inch landscape head unit.

## Triber Drive 2.4.1

[**Download Triber Drive v2.4.1 for Android**](https://github.com/Nihal404/Triber-Drive-V2/releases/download/v2.4.1/Triber_Drive_V2_v2.4.1.apk) · [Release notes](https://github.com/Nihal404/Triber-Drive-V2/releases/tag/v2.4.1) · [APK in the repository](downloads/Triber_Drive_V2_v2.4.1.apk)

The single full APK updates the matching signed 2.4.0 installation in place. Keep your existing data and factory launcher. Check the following while parked.

1. Hold **Apps → Startup video & welcome → Test animation + welcome**. The welcome begins from the first word during the completed logo. By default the logo forms around 2.15 seconds into the ribbon animation and the voice starts about 3.5 seconds later. The dashboard can appear before the recording finishes. Tap or press Back during the intro to skip it.
2. For an amplifier that wakes late, use **Welcome voice settings → Voice timing → Logo + 5.0 s**. Choose **At logo** for immediate playback once the logo forms. The app can wait up to three additional seconds for Android audio focus or an unmuted stream. A powered-down amplifier may be invisible to Android. Automatic cooldown starts when the recording completes.
3. Tap **Display**. Use the slider or the plus and minus buttons. When system control is enabled and the hardware ignores Android's brightness setting, choose **Dashboard dimmer**. This darkens only the launcher. **Reset** restores full launcher brightness.
4. Test **Volume −** and **Volume +** with music playing. Compare the on-screen Android level with what you hear. Hold **Apps → Volume controls** to select the output. **Player only · USB & welcome** changes the local player and greeting in 5% steps. It cannot adjust external apps or the stereo amplifier. Use the unit's physical controls for those if Android volume has no effect.

### Drive Music Lite

Open **Drive Music** on the dashboard while parked. This independent GPLv3 adaptation uses queue and foreground playback policies from Metrolist. See NOTICE for upstream files and revision. There is one APK.

- **Play files from USB or device** uses the Android file picker. Pick one or multiple audio files. The device must have a document provider that exposes the drive. Up to 200 tracks are stored as file references. The saved queue can be reopened while the drive is present and read permission is available. No audio is copied into the APK.
- **Saved queue** allows selecting a track. During local playback, tap Drive Music for shuffle, repeat and Stop. The foreground service owns playback. Back, the curtain and closing the picker leave playback running. Audio focus loss may pause playback. Stop, force stop, disconnecting storage or powering off can end it.
- **Metrolist · search & play** invokes the installed Metrolist client. **Browse library** connects to its Android media browser when the client permits it. Denied access, empty content and older releases may require opening Metrolist. Grant **Media source → Media access & track details** only if you want to trust this launcher to access sessions via notification access. The launcher does not read or save other notification contents.
- For external Metrolist, disable **Stop music on task clear** under Playback when available. Android Back inside another app is controlled by that app. If playback stops on Back, return via Home. Online music, login, and account state are handled by Metrolist. This APK includes no independent YouTube streaming client.
- The vinyl follows the local player directly. Other apps use Android media sessions when available. If track details are unavailable, Android's music-active signal can animate the record without identifying a track. This can include other media sounds. Test on the stereo with a familiar local file and a compatible music app.
- Rebuild with Gradle as described below. The operating copy should be signed by the owner for future installs. No private signing key is included.

### Startup and quick controls

This full APK uses `com.nihal.triberdrive.launcher` and its own signing key. It can coexist with the previous GitHub build. Fuel history and preferences stay in the original install. Keep that app and the factory launcher until testing is complete.

- Hold **Apps** and open **Startup video & welcome**. **Smooth ribbons** draws two paths directly on the Android canvas and starts the six-second base animation (extended logo hold when needed) at the first frame. Tapping skips the intro. The optional video uses 720p at 30 fps.
- As the default Home app, the launcher can play on fresh process launch and detected wake. A normal return from Maps skips the intro. Test on the actual firmware because a stereo can turn off its panel without reporting sleep to Android.
- **Welcome voice settings** lets you select either bundled offline Captain Nihal recording or your own audio. The automatic voice cooldown defaults to ten minutes. Use **Test animation + welcome** to bypass the cooldown for a preview.
- Use **Display → Enable sync** to grant system brightness control. The slider works locally without permission. Manual brightness requires confirmation if adaptive brightness is active.
- Volume buttons change Android media volume directly by default. Hold **Apps → Volume controls** for alternative modes or **Check device**. Verify that the vehicle amplifier tracks Android volume before relying on these controls.

## Dashboard controls

- **Bluetooth** and **Wi-Fi** show yellow when the Android adapter reports on. Direct switching depends on firmware. On stock Android, expect the compact Wi-Fi panel from Android 10, Nearby devices permission from Android 12, and a Bluetooth enable prompt or manual Quick Settings switch from Android 13. No full settings page opens from either tile. A vendor-only Bluetooth module may have no Android adapter.
- **Go home** asks Google Maps for driving navigation to the label Home. Verify the destination on the first trip. The launcher does not prompt for or read an address. Maps manages account, location and destination resolution.
- **Ambient** next to the clock shows time, date and available music information. Tap anywhere or press Back to return. The separate long-press screen curtain still supports a photo.
- **Apps** opens Essentials. Hidden apps is the other panel. Hold an icon to move it between panels. This changes the drawer layout only. Via Browser (mark.via.gp) appears in Essentials if installed. The launcher does not install software or change the default browser.
- **Media source** follows any compatible active session. Choose installed player sets a preferred app for opening music and breaks ties. Background playback depends on the player. The record uses elapsed frame time and has its own bounds below the text.
- Use YouTube while parked only. The launcher skips the extra confirmation, retains the detected-motion block and cannot control video after another app opens.

## Build and verification

- The project builds one APK. Development builds have separate debug keys.
- For an optional local build, open the project in Android Studio using a JDK 17, SDK 35, and a Gradle distribution compatible with Android Gradle Plugin 8.7.3 (Gradle 8.9). Build debug. A Gradle wrapper is not included; generate it locally if desired. The target is API 34; provisional minimum API 23, but actual head-unit firmware must be inspected.
- With compatible installed Gradle from project root: `gradle :app:verifyDebugApkSize`. On Windows, use `gradle.bat :app:verifyDebugApkSize` if required. This assembles the debug APK and fails if its size is at or above 20,000,000 bytes. Release counterpart: `gradle :app:verifyReleaseApkSize` (release signing separate). Release build enables R8 and resource shrinking.
- Only install as a normal app on a parked, authorized device after verifying firmware and backups. Keep the original launcher installed/enabled and test recovery before selecting this one as default.
- The 20 MB target is for the built launcher APK, not the Android OS, Metrolist, YouTube, map app or fuel database. User data grows with logging. The launcher contains no streaming player, WebView, bundled map SDK, weather SDK, database ORM, advertising or analytics libraries. No Gradle runtime dependencies. Boot video and car illustration are the only substantial packaged assets.
- Java parser validation and pure-Java FuelMath tests were executed in preparation. For manual tests use a disposable emulator and a parked device.

## V2 interactions

### Approved visual layout
- Dark simulated glass cards, champagne-gold accents, same two-column layout and large touch controls. Clock and date are horizontal. Normalized 1920x1080 coordinate canvas scales to actual available landscape space.
- Optimized silver 2026 Triber artwork, sourced from generated design reference. Actual car color remained unspecified.
- Background glass material is precomposed once at 960x540 (2 MiB ARGB); record texture is separately cached at 368x368 (~0.52 MiB). No actual live blur.
- Vinyl is a separate clipped native view, up to 20 FPS in default low-power mode and 30 FPS in normal mode only during active playback. Main dashboard progress redraws once per media second; clock updates on minute boundaries, location/weather/metadata changes redraw on events. No frame loop while paused. Foreground media callbacks and GPS unsubscribe on pause. Foreground location update interval approximately 2 s if GPS exists. No background service for GPS, no continuous trip recording. Weather and database use separate workers; weather caches for 45 minutes with failure backoff.

### Real media controller
- Choose Auto or an installed player. The launcher launches installed players and controls exposed Android MediaSessions through optional notification-listener access. No Meta/YouTube API reverse engineering, no download, no bundled music, no ad bypass, no embedded music provider.
- Metrolist official release package com.metrolist.music; debug com.metrolist.music.debug. YouTube package com.google.android.youtube and YouTube Music com.google.android.apps.youtube.music. Installed and compatible apps must expose media sessions. Actual media source/play/pause/previous/next/seek and artwork availability depend on each app version.
- Tap source label for source and access settings; tap play when no session is present. Basic play/pause/previous/next also work through system media keys without notification access, subject to the active player's support. Grant optional notification access for live metadata and seeking. Controller caches metadata and playback state, artwork resized to 160x160; does not store notification contents. No unauthorized background playback or forced autoplay.
- The two app panels use a native grid and lazy-loaded icons. Long-press Apps for launcher settings.

### Fuel & mileage
- Tap Fuel & mileage for options, or Log fill + and History. While safely parked, enter litres, INR amount, odometer km and whether tank was completely filled. An optional pump name can be entered.
- With foreground location permission and a recent ≤120 s fix of ≤200 m reported accuracy, latitude/longitude are saved automatically at Save. If no place was entered and system geocoding is available, an asynchronous reverse lookup may fill a nearby address. Android's geocoder may contact a network service. Coordinates are retained locally, except on user export or optional system address lookup. A missing fix doesn't prevent logging; history indicates missing location. Does not claim an exact petrol station without user confirmation.
- SQLite local storage; most recent 200 rows listed and every row exported. Record details show liters, rupees, odometer, full/partial status, place and optional coordinates; delete with confirmation and recalculation; open map if coordinates present. CSV export uses system document picker, and optional system share sheet. No automatic phone sync, no remote upload, no account.
- Full-to-full method: distance = latest full fill odometer minus previous full fill odometer; fuel consumed estimate = sum of all partial and final refill litres **after** the start full fill through the next full fill. Mileage = distance / litres; cost/km = sum of payments in that interval / distance. Assumes comparable full tank fills, all intervening refills recorded, correct odometer and no leaks/drains. Until two valid anchors, display —. Partial fill records do not erroneously estimate fuel burned or tank level. Last complete interval displayed.
- Fuel gauge is **last reported**, not live: manual estimate from the vehicle gauge, or recorded 100% when user marks a full refill. Tap Fuel for manual level/clear. Actual fuel sensor requires a validated read-only manufacturer/CAN/OBD adapter integration after hardware inspection, not implemented because vehicle interface is unknown.
- Odometer can be used even if GPS is unavailable. GPS speed is approximate, not a replacement for vehicle instruments.

### Weather / settings / boot experience
- Weather is opt-in: enable from tile or settings. Approximate lat/lon rounded to two decimal places sent over HTTPS to Open-Meteo only during foreground refresh; no background location sharing. Cached result refresh target 45 min; stale label when >2 hours. No fake weather/fuel/media data in actual app.
- Map/file/phone shortcuts use Android intents; OEM radio/Bluetooth/CAN integrations depend on specific firmware. Launcher-window brightness, music volume and mute.
- Startup animation and welcome voice each default to ON. Custom audio can be up to 5 MiB and 30 seconds. Automatic welcome cooldown defaults to 10 minutes, adjustable to 0/1/3/5/10/15/20/30/60 minutes; last completed automatic playback timestamp is persisted, monotonic time on the same identified boot and wall time across reboots. Explicit manual preview does not affect the automatic cooldown. This is not a verified ignition-linked customization; vendor boot/import and suspend/resume need hardware testing.
- Screen curtain: long-press clock or Display, or activate in launcher settings while parked. Black screen or user-selected photo, imported locally as a downsampled JPEG (max edge approximately 1280 pixels), fit center. Static in-app cover, tap or Back to close, closes when launcher pauses or GPS reports movement; no audio pause command, screen-off action or persistent overlay. Dashboard redraw and weather refresh stop while active. Background playback depends on the media app.
- Phone mirroring: launcher settings allow choosing and opening an installed compatible receiver app; likely receiver labels are prioritized, not guaranteed. Parked-use confirmation and known-motion check. No built-in wireless receiver or protected video bypass; hardware compatibility and receiver app support are required.
- YouTube is blocked when recent GPS indicates motion. App drawer/fuel editing blocked on known movement. GPS cannot establish that a stationary vehicle is safely parked, so use only when parked.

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
- tests/FuelMathTest.java and tests/WelcomeCooldownTest.java: pure Java tests for fuel accounting and welcome cooldown.
- Original V2 source archive contains the approved design and original boot video reference.
- handoff/inspect-device.ps1: read-only ADB audit.

## V2.1.1 dashboard touch correction

The v2.1.0 Appetize functional report observed correct rendering but no visible response to dashboard taps. A plausible shared cause was discovered: the native transparent controls were initially measured at 1 × 1 px and resized from the size-change callback during layout. This release now measures each control at its actual scaled size before placing it, and handles letterboxing and overlay placement explicitly. A subtle pressed state and debug-only `TriberTouch` messages help diagnose touch delivery and callback execution. These corrections preserve the canvas design.

Local pure-Java geometry regression checks passed for six viewport sizes; the Android build, manual emulator workflow and head-unit behavior still require verification. The build workflow now runs the geometry checks. For real virtual-device input, run the manual **Dashboard touch smoke (Android 11)** GitHub Actions workflow on this branch. It builds a test APK, boots a dedicated emulator, grants runtime permissions only on that disposable emulator, checks actual accessible bounds against the dashboard's intended coordinates, taps every one of the 24 dashboard controls, performs three long presses, checks debug callback routing and verifies predictable app-owned visible responses. This is a smoke test, not a full media/vehicle/network test or a guarantee of 1 GB performance. Alternatively use `python3 tests/smoke_dashboard.py --package <applicationId>` on a dedicated emulator with the APK installed and location permission enabled. Do not use it on a production device or while driving. To inspect just touch logs locally: `adb logcat -d -s TriberTouch:D '*:S'`.

## Direct APK releases

[GitHub Releases](https://github.com/Nihal404/Triber-Drive-V2/releases) hosts one installable APK per release. CI checks the matching signed package in downloads, validates its SHA-256, certificate, version, package ID, alignment and size, and compares the published APK with the original. Development builds without a matching signed APK are not published. Use a new version for each release.

## V2.1.2 button-action audit

In 2.1.2 all 25 dashboard tap targets and four long-press targets now have explicit actions and static coverage checks. Clock tap opens Date & time settings; long press still opens the parked screen curtain. Fuel logging opens immediately even if GPS permission is denied. The fuel location remains optional. GPS, weather, volume, media and unsupported system actions display state or useful feedback instead of silently returning. Selecting a file in the system picker opens it with a compatible app using a temporary read grant, while parked. Phone dialer and map actions have clear fallback messages. Track seeking uses actual media-session support. Without optional notification access, basic media keys are dispatched to the system's current player; the launcher cannot confirm playback or read live metadata without a compatible authorized session. A pressed action is instrumented in debug builds; no user-entered content is logged. Startup/voice previews provide success-request/error feedback and the animation can be dismissed with a tap.

Static source syntax and the dashboard contract check passed locally. The contract check matches every logical tap/long-press rectangle against the emulator smoke-test definitions; it does not prove real Android touch delivery or external effects. The manual emulator workflow tests bounds and callbacks on the current dashboard routes and validates app-owned dialogs where deterministic. For OS settings, volume, GPS, media, network and vendor integrations, real end effects require compatible services and a separate device/vehicle test. GitHub release remains a test prerelease until runtime validation. Do not remove the original launcher during testing.
