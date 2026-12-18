# Security Model

Transit Alarm minimizes attack surface so third-party apps or network attackers cannot spoof alarms or access your saved places.

## Hardening Measures

- **Attack Surface Minimization**: Every `Service`, `BroadcastReceiver`, and secondary `Activity` (`TrackingService`, `AlarmReceiver`, `SystemEventReceiver`, `RingingActivity`, `StartTripActivity`) sets `android:exported="false"`. Only `MainActivity` (the launcher) is exported.
- **Immutable PendingIntents**: Every `PendingIntent` created by the app uses `PendingIntent.FLAG_IMMUTABLE`.
- **HTTPS-Only Network Policy**: `network_security_config.xml` sets `cleartextTrafficPermitted="false"` and trusts only system certificate authorities (ignoring user-installed CAs). `PlaceSearch` enforces `HttpsURLConnection`, disables redirects, sets 10-second timeouts, and bounds response size to 512 KiB.
- **Input & Storage Validation**: `Alarm.sanitized()` clamps coordinates, radii, timeouts, and string lengths, and allows ringtone URIs only from `content://` or `android.resource://` (rejecting `file://`, `http://`, `..` traversal, and oversized URIs).
- **Minimal Permissions**: Map tiles are cached in app-private storage so no storage, media, Wi-Fi state, or network-state permissions are requested or merged.
- **No Backup Leakage**: Cloud backup and device transfer are disabled (`allowBackup="false"`).
- **Reproducible / Clean Release Builds**: R8 code shrinking + resource shrinking enabled; Google-encrypted `dependenciesInfo` block excluded.

## Reporting a Vulnerability

If you discover a security issue, please open a private security advisory on GitHub or open an issue describing the reproduction steps without posting sensitive personal data.
