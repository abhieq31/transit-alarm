package io.github.abhieq31.transitalarm.data

import org.json.JSONArray
import org.json.JSONObject

/** Ring when you get close to the place, or when you move away from it. */
enum class TriggerType { ARRIVE, DEPART }

/** A saved location alarm. Immutable; edit with [copy]. */
data class Alarm(
    val id: Int,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val placeName: String,
    val radiusMeters: Int = 500,
    val trigger: TriggerType = TriggerType.ARRIVE,
    /** Content URI of the alarm sound; null means the phone's default alarm sound. */
    val ringtoneUri: String? = null,
    val ringtoneTitle: String? = null,
    val vibrate: Boolean = true,
    val gradualVolume: Boolean = false,
    /** Snooze length in minutes; 0 disables snooze. */
    val snoozeMinutes: Int = 5,
    /** Auto-silence ringing after this many minutes; 0 means keep ringing until dismissed. */
    val silenceAfterMinutes: Int = 10,
    /** When true the alarm starts watching automatically at [startHour]:[startMinute]. */
    val scheduleEnabled: Boolean = false,
    /** ISO days of week (1 = Monday … 7 = Sunday). Empty = start once at the next occurrence. */
    val repeatDays: Set<Int> = emptySet(),
    val startHour: Int = 17,
    val startMinute: Int = 0,
    /** Stop watching (to save battery) if not triggered within this many minutes. */
    val giveUpMinutes: Int = 180,
) {
    val isRepeating: Boolean get() = repeatDays.isNotEmpty()

    /** Clamp every field into a safe range so a corrupted file can never crash the service. */
    fun sanitized(): Alarm = copy(
        label = stripUnsafeChars(label).trim().take(MAX_TEXT),
        latitude = latitude.takeIf { it.isFinite() }?.coerceIn(-90.0, 90.0) ?: 0.0,
        longitude = longitude.takeIf { it.isFinite() }?.coerceIn(-180.0, 180.0) ?: 0.0,
        placeName = stripUnsafeChars(placeName).trim().take(MAX_TEXT),
        radiusMeters = radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS),
        ringtoneUri = ringtoneUri?.takeIf { uri ->
            uri.length <= MAX_URI_LENGTH &&
                !uri.contains("..") &&
                uri.none { it.isWhitespace() || Character.isISOControl(it) } &&
                (uri.startsWith("content://") || uri.startsWith("android.resource://"))
        },
        ringtoneTitle = ringtoneTitle?.let { stripUnsafeChars(it).trim().take(MAX_TEXT) }?.takeIf { it.isNotEmpty() },
        snoozeMinutes = snoozeMinutes.coerceIn(0, 60),
        silenceAfterMinutes = silenceAfterMinutes.coerceIn(0, 60),
        repeatDays = repeatDays.filter { it in 1..7 }.toSet(),
        startHour = startHour.coerceIn(0, 23),
        startMinute = startMinute.coerceIn(0, 59),
        giveUpMinutes = giveUpMinutes.coerceIn(15, 24 * 60),
    )

    fun displayName(): String = label.ifBlank { placeName.ifBlank { "Alarm" } }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("label", label)
        .put("lat", latitude)
        .put("lon", longitude)
        .put("place", placeName)
        .put("radius", radiusMeters)
        .put("trigger", trigger.name)
        .put("ringtoneUri", ringtoneUri ?: JSONObject.NULL)
        .put("ringtoneTitle", ringtoneTitle ?: JSONObject.NULL)
        .put("vibrate", vibrate)
        .put("gradual", gradualVolume)
        .put("snooze", snoozeMinutes)
        .put("silenceAfter", silenceAfterMinutes)
        .put("schedule", scheduleEnabled)
        .put("days", JSONArray(repeatDays.sorted()))
        .put("hour", startHour)
        .put("minute", startMinute)
        .put("giveUp", giveUpMinutes)

    companion object {
        const val MIN_RADIUS = 50
        const val MAX_RADIUS = 5000
        private const val MAX_TEXT = 200
        private const val MAX_URI_LENGTH = 1024

        fun fromJson(o: JSONObject): Alarm {
            val days = o.optJSONArray("days")?.let { arr -> (0 until arr.length()).map { arr.optInt(it) }.toSet() } ?: emptySet()
            return Alarm(
                id = o.getInt("id"),
                label = o.optString("label"),
                latitude = o.getDouble("lat"),
                longitude = o.getDouble("lon"),
                placeName = o.optString("place"),
                radiusMeters = o.optInt("radius", 500),
                trigger = runCatching { TriggerType.valueOf(o.optString("trigger")) }.getOrDefault(TriggerType.ARRIVE),
                ringtoneUri = o.optStringOrNull("ringtoneUri"),
                ringtoneTitle = o.optStringOrNull("ringtoneTitle"),
                vibrate = o.optBoolean("vibrate", true),
                gradualVolume = o.optBoolean("gradual", false),
                snoozeMinutes = o.optInt("snooze", 5),
                silenceAfterMinutes = o.optInt("silenceAfter", 10),
                scheduleEnabled = o.optBoolean("schedule", false),
                repeatDays = days,
                startHour = o.optInt("hour", 17),
                startMinute = o.optInt("minute", 0),
                giveUpMinutes = o.optInt("giveUp", 180),
            ).sanitized()
        }
    }
}

enum class TripPhase { WATCHING, RINGING, SNOOZED }

/** Runtime state of an alarm that is currently active. Persisted so it survives restarts. */
data class Trip(
    val alarmId: Int,
    val phase: TripPhase,
    val armedAtMillis: Long,
    /** For DEPART alarms: whether we have seen the user inside the zone yet. */
    val wasInside: Boolean = false,
    val snoozeUntilMillis: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("alarmId", alarmId)
        .put("phase", phase.name)
        .put("armedAt", armedAtMillis)
        .put("wasInside", wasInside)
        .put("snoozeUntil", snoozeUntilMillis)

    companion object {
        fun fromJson(o: JSONObject) = Trip(
            alarmId = o.getInt("alarmId"),
            phase = runCatching { TripPhase.valueOf(o.optString("phase")) }.getOrDefault(TripPhase.WATCHING),
            armedAtMillis = o.optLong("armedAt"),
            wasInside = o.optBoolean("wasInside"),
            snoozeUntilMillis = o.optLong("snoozeUntil"),
        )
    }
}

private fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun stripUnsafeChars(s: String): String = buildString(s.length) {
    for (ch in s) {
        if (Character.isISOControl(ch)) continue
        if (ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069' || ch == '\u200E' || ch == '\u200F') continue
        append(ch)
    }
}
