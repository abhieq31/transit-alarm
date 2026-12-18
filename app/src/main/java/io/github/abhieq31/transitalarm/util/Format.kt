package io.github.abhieq31.transitalarm.util

import android.content.Context
import android.text.format.DateFormat
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.service.LiveInfo
import java.util.Date
import java.util.Locale

object Format {
    fun distance(meters: Double): String =
        if (meters < 1000) "${meters.toInt()} m" else String.format(Locale.getDefault(), "%.1f km", meters / 1000)

    fun duration(seconds: Long): String {
        val m = seconds / 60
        return when {
            seconds < 60 -> "<1 min"
            m < 60 -> "$m min"
            m % 60 == 0L -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }

    fun clock(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

    fun clock(context: Context, hour: Int, minute: Int): String {
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, hour)
            set(java.util.Calendar.MINUTE, minute)
        }
        return DateFormat.getTimeFormat(context).format(cal.time)
    }

    private val dayLetters = mapOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")

    fun days(days: Set<Int>): String = when (days) {
        emptySet<Int>() -> "Once"
        (1..7).toSet() -> "Every day"
        (1..5).toSet() -> "Weekdays"
        setOf(6, 7) -> "Weekends"
        else -> days.sorted().joinToString(", ") { dayLetters.getValue(it) }
    }

    fun liveStatus(alarm: Alarm, info: LiveInfo?, lastAnyFixMillis: Long): String {
        if (info?.distanceMeters == null) {
            return if (lastAnyFixMillis == 0L) "Getting your location…" else "Searching for GPS signal…"
        }
        val stale = System.currentTimeMillis() - info.lastFixMillis > 3 * 60_000
        val base = when (alarm.trigger) {
            TriggerType.ARRIVE -> {
                val togo = (info.distanceMeters - alarm.radiusMeters).coerceAtLeast(0.0)
                val eta = info.etaSeconds?.let { " · ~${duration(it)}" } ?: ""
                "${distance(togo)} until alarm$eta"
            }
            TriggerType.DEPART ->
                if (info.waitingToEnter) "Go to the place first (${distance(info.distanceMeters)} away), alarm rings when you leave"
                else "Inside zone · rings when you're ${distance(alarm.radiusMeters.toDouble())} away"
        }
        return if (stale) "$base (weak GPS)" else base
    }
}
