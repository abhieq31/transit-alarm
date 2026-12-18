# Transit Alarm

A reliable, privacy-first, open-source location alarm for Android commuters. Sleep on your bus or train and wake up before your stop.

## Features

- **Arrive & Depart Triggers**: Ring when approaching a drop-off stop (including pass-through segment detection so a fast bus between fixes won't skip your stop) or after leaving a location (with 2-fix GPS jitter filtering).
- **Custom Alarm Tunes**: Pick any built-in system alarm tone or any audio file from your device via Android's document picker (no storage permissions needed), with live preview.
- **Full Alarm Controls**: Snooze (2–15 min or Off), volume-button snooze, vibration, gradual 30-second volume ramp, and auto-silence timeout.
- **Daily Repeat Schedule**: Auto-start watching at your commute time on selected weekdays, weekends, every day, or once — using a 1-tap reminder notification (zero background-location permission required) and automatic timeout if you didn't commute.
- **Lock-Screen Ready**: Rings on the Android `ALARM` audio stream (bypasses silent/vibrate mode) and pops up over the lock screen.
- **Fast OpenStreetMap & Offline Links**: DPI-scaled tiles with 7-day caching, expandable map view, HTTPS Nominatim search with LRU caching, and offline parsing of `lat, lon`, `geo:`, Google Maps, and OpenStreetMap links.
- **Hardened & Encrypted**: Saved places and schedules are encrypted at rest with Android Keystore AES-256-GCM; internal components are non-exported and protected against tapjacking overlays.
- **Built for Reliability**: Adaptive GPS/Fused/Network polling, partial wake lock while watching, reboot recovery, and a built-in checklist tailored for OxygenOS (OnePlus 12R) and Android 14/15.

## Install

1. Download the latest `TransitAlarm-v*.apk` from [GitHub Releases](https://github.com/abhieq31/transit-alarm/releases).
2. Open the APK on your phone and allow installation from your browser/file manager.
3. Open **Transit Alarm**, tap the **Settings (gear)** icon at the top-right, and verify the **Reliability checklist**.

## OnePlus 12R / OxygenOS Setup Guide

OnePlus OxygenOS uses aggressive battery optimization that can freeze background GPS services when the screen stays off. To make sure your alarm never fails while you sleep:

1. Tap the **Settings (gear)** icon inside **Transit Alarm**.
2. Tap **App Info** on the **OnePlus / Battery unrestricted** row.
3. Open **Battery usage** → turn on **Allow background activity** and **Allow auto-launch**.
4. Open **Lock-screen full-screen alarm** and ensure it is enabled (Android 14+).
5. *(Optional)* Open **Recents**, swipe down or tap `⋮` on Transit Alarm, and select **Lock** so "Clear all" won't close it during a trip.

## Permissions Explained

Transit Alarm asks **only** for **2 runtime permissions** (Foreground Location & Notifications) — it intentionally does **not** declare `ACCESS_BACKGROUND_LOCATION`, storage, media, or Play Services permissions (see [PRIVACY.md](PRIVACY.md)):

| Permission | Why it is needed | Prompted? |
|---|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Measure distance while you are actively watching a trip (`While using the app`) | Yes, when starting an alarm |
| `POST_NOTIFICATIONS` | Show ongoing distance/ETA notification, scheduled 1-tap reminders, and ringing controls | Yes (Android 13+) |
| `FOREGROUND_SERVICE` / `_LOCATION` / `_MEDIA_PLAYBACK` | Keep GPS tracking and alarm playback alive with screen off | Normal (no prompt) |
| `USE_FULL_SCREEN_INTENT` | Show Dismiss/Snooze over the lock screen | Settings toggle on Android 14+ |
| `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` | Fire snooze and daily reminder at the exact minute | No prompt (Android 13+ `USE_EXACT_ALARM`) |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `VIBRATE` | Restore schedules after reboot, keep CPU awake while tracking, vibrate | Normal (no prompt) |
| `INTERNET` | Load OpenStreetMap tiles and explicit Nominatim searches over HTTPS | Normal (no prompt) |

No background location, storage, media, contacts, camera, microphone, or Play Services permissions exist in the APK.

## Architecture

- `data/` — Immutable `Alarm` and `Trip` models with strict input/BiDi sanitization, Android Keystore AES-256-GCM encrypted atomic persistence (`EncryptedStore` + `AlarmRepository`), and allowlisted/cached HTTPS Nominatim search.
- `geo/` — Pure-Kotlin haversine & segment-distance math (`Geo`) and `TriggerEvaluator` with pass-through detection, departure hysteresis, and adaptive polling intervals.
- `schedule/` — `AlarmManager` scheduling (`Scheduler`, `ScheduleMath`, `AlarmReceiver`, `SystemEventReceiver`).
- `service/` — Foreground `TrackingService` with dynamic service types (`location` / `mediaPlayback`), `AlarmPlayer` with layered audio fallbacks, `TripStarter` (including in-process `PendingStart`), and `Notifications`.
- `ui/` — Jetpack Compose + Material 3 UI (`HomeScreen`, `AlarmEditorScreen`, `MapPicker`, `SetupDialogs`, `RingingActivity`, `StartTripActivity`).

## Build from Source

Requires JDK 17+ and Android SDK (API 35).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

For a signed release build:

```bash
TA_KEYSTORE_PATH=/path/to/keystore.jks \
TA_KEYSTORE_PASSWORD=... \
TA_KEY_ALIAS=... \
TA_KEY_PASSWORD=... \
./gradlew assembleRelease
```

## License

[MIT](LICENSE)
