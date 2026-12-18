# Security Model

Transit Alarm minimizes attack surface and permissions so third-party apps or network attackers cannot spoof alarms or read your saved places.

## Hardening Measures

- **Minimal Permissions**: Declares only two runtime permissions (foreground location & notifications). `ACCESS_BACKGROUND_LOCATION`, storage, media, Wi-Fi state, and network-state permissions are completely absent.
- **Encrypted Storage at Rest**: Saved stops, schedules, and active trips are encrypted with **AES-256-GCM** (`TAENC1` envelope with AAD header binding) backed by a 256-bit `AndroidKeyStore` key (`EncryptedStore`) and written atomically.
- **Attack Surface Minimization**: Every `Service`, `BroadcastReceiver`, and secondary `Activity` (`TrackingService`, `AlarmReceiver`, `SystemEventReceiver`, `RingingActivity`, `StartTripActivity`) sets `android:exported="false"`. Only `MainActivity` (the launcher) is exported, and `MainActivity` accepts zero intent extras for triggering alarms (internal handoffs use in-process `TripStarter.PendingStart`).
- **Tapjacking Defense**: `MainActivity` and `RingingActivity` enable `filterTouchesWhenObscured = true` so overlay apps cannot hijack alarm toggles or dismissals.
- **Immutable PendingIntents**: Every `PendingIntent` created by the app uses `PendingIntent.FLAG_IMMUTABLE`.
- **HTTPS-Only Network Policy**: `network_security_config.xml` sets `cleartextTrafficPermitted="false"` and trusts only system certificate authorities (ignoring user-installed CAs). `PlaceSearch` restricts connections to `nominatim.openstreetmap.org`, disables HTTP redirects (also disabled on osmdroid tile downloads), verifies `application/json` Content-Type, enforces 10-second timeouts, and caps responses at 512 KiB.
- **Input & Log Hardening**: `Alarm.sanitized()` strips ISO control and Unicode BiDi override characters, clamps coordinates/radii/timeouts/text lengths, and allows ringtone URIs only from `content://` or `android.resource://` (rejecting `file://`, `http://`, whitespace, and `..` traversal). Diagnostic logs redact ringtone URIs to scheme only.
- **No Backup Leakage**: Cloud backup and device transfer are disabled (`allowBackup="false"`).
- **Reproducible / Clean Release Builds**: R8 code shrinking + resource shrinking enabled; Google-encrypted `dependenciesInfo` block excluded.

## Reporting a Vulnerability

If you discover a security issue, please open a private security advisory on GitHub or open an issue describing the reproduction steps without posting sensitive personal data.
