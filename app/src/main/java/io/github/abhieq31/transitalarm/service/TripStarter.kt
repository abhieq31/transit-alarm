package io.github.abhieq31.transitalarm.service

import android.content.Context
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.TripPhase
import io.github.abhieq31.transitalarm.util.Permissions

/** Starts/resumes trip tracking without requiring background location access. */
object TripStarter {

    /**
     * In-process handoff from non-exported [StartTripActivity] to [MainActivity],
     * eliminating untrusted exported Intent extras on the launcher activity.
     */
    object PendingStart {
        @Volatile
        private var alarmId: Int? = null

        fun set(id: Int) {
            alarmId = id
        }

        fun consume(): Int? {
            val id = alarmId
            alarmId = null
            return id
        }
    }

    /** Call only while the app UI is visible and location permission has been granted. */
    fun startFromForeground(context: Context, alarmId: Int): Boolean {
        if (!Permissions.hasPreciseLocation(context)) return false
        Notifications.cancelTapToStart(context, alarmId)
        return TrackingService.sendCommand(context, TrackingService.ACTION_ARM, alarmId, needsForeground = true)
    }

    /**
     * Called from a scheduled alarm. Because Transit Alarm deliberately never asks for
     * background location, scheduled starts post a high-priority 1-tap notification.
     */
    fun startFromBackground(context: Context, alarmId: Int) {
        val alarm = AlarmRepository.get(alarmId) ?: return
        Notifications.tapToStart(
            context,
            alarm,
            "Time for your commute — tap to start watching for ${alarm.placeName.ifBlank { "your stop" }}.",
        )
    }

    /**
     * After a reboot or app update, prompt with a 1-tap reminder for trips that were watching,
     * and immediately resume any ringing trip via mediaPlayback foreground service.
     */
    fun resumeFromBackground(context: Context) {
        val trips = AlarmRepository.trips.value.values.toList()
        trips.filter { it.phase == TripPhase.WATCHING }.forEach { trip ->
            val alarm = AlarmRepository.get(trip.alarmId)
            AlarmRepository.removeTrip(trip.alarmId)
            if (alarm != null) {
                Notifications.tapToStart(
                    context,
                    alarm,
                    "Your phone restarted. Tap to keep watching for ${alarm.displayName()}.",
                )
            }
        }
        if (trips.any { it.phase == TripPhase.RINGING }) {
            TrackingService.sendCommand(context, TrackingService.ACTION_REFRESH, -1, needsForeground = true)
        }
    }
}
