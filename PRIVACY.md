# Privacy Policy

Transit Alarm is designed from the ground up to keep your location and commute schedule on your device.

## What stays on your device
- All saved alarms, coordinates, labels, schedules, and active trip state are stored in a private file (`alarms.json`) inside the app sandbox.
- Cloud backups and device-to-device backups are explicitly disabled (`android:allowBackup="false"` and `data_extraction_rules.xml`).
- **Zero telemetry**: there are no analytics SDKs, crash reporters, ad networks, Google Play Services, or accounts.

## Network connections
Transit Alarm connects to the internet **only** when you open the map picker or tap Search:
- `https://tile.openstreetmap.org/` — fetches public OpenStreetMap map tiles (cached inside app-private storage).
- `https://nominatim.openstreetmap.org/` — runs explicit place searches you submit or reverse-geocodes a point you tap on the map.

No background network requests are ever made while your alarm is watching your commute.

## Custom alarm audio
When you choose a sound from your device, Transit Alarm uses Android's Storage Access Framework (`OPEN_DOCUMENT`) to receive read access only to that single file URI. It never requests `READ_MEDIA_AUDIO` or `READ_EXTERNAL_STORAGE`.
