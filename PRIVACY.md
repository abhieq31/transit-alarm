# Privacy Policy

Transit Alarm is designed from the ground up to keep your location and commute schedule private on your device.

## What stays on your device
- All saved alarms, coordinates, labels, schedules, and active trip state are encrypted at rest with an **Android Keystore AES-256-GCM** key and stored in a private file (`alarms.json`) inside the app sandbox.
- Cloud backups and device-to-device backups are explicitly disabled (`android:allowBackup="false"` and `data_extraction_rules.xml`).
- **Zero background location permission**: Transit Alarm does not declare `ACCESS_BACKGROUND_LOCATION`. GPS can never run in the background without your explicit foreground tap and visible ongoing notification.
- **Zero telemetry**: there are no analytics SDKs, crash reporters, ad networks, Google Play Services, or accounts.
- Log output redacts file URIs and never writes saved locations or labels.

## Network connections
Transit Alarm connects to the internet **only** when you open the map picker or tap Search:
- `https://tile.openstreetmap.org/` — fetches public OpenStreetMap map tiles (DPI-scaled and cached in private cache storage for 7 days; clearable anytime in Privacy & Security settings).
- `https://nominatim.openstreetmap.org/` — runs explicit place searches you submit or reverse-geocodes a point you tap on the map (strict HTTPS host allowlist, redirects disabled, JSON-only validation).

No background network requests are ever made while your alarm is watching your commute.

## Custom alarm audio
When you choose a sound from your device, Transit Alarm uses Android's Storage Access Framework (`OPEN_DOCUMENT`) to receive read access only to that single file URI. It never requests `READ_MEDIA_AUDIO` or `READ_EXTERNAL_STORAGE`.
