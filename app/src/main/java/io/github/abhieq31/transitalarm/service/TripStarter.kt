package io.github.abhieq31.transitalarm.service

import android.content.Context
import android.util.Log
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.util.Permissions

/** Starts/resumes trip tracking, respecting Android's background-start rules. */
object TripStarter {
    private const val TAG = "TripStarter"

    /** Call only while the app UI is visible and location permission has been granted. */
    fun startFromForeground(context: Context, alarmId: Int): Boolean {
        if (!Permissions.hasPreciseLocation(context)) return false
        Notifications.cancelTapToStart(context, alarmId)
        return TrackingService.sendCommand(context, TrackingService.ACTION_ARM, alarmId, needsForeground = true)
    }

    /**
     * Called from a scheduled alarm. Android only allows a location service to start from
     * the background if "Allow all the time" location access was granted. Otherwise we post
     * a notification so a single tap starts it.
     */
    fun startFromBackground(context: Context, alarmId: Int) {
        val alarm = AlarmRepository.get(alarmId) ?: return
        if (canTrackInBackground(context)) {
            if (TrackingService.sendCommand(context, TrackingService.ACTION_ARM, alarmId, needsForeground = true)) return
            Log.w(TAG, "Background start refused, falling back to tap-to-start")
        }
        Notifications.tapToStart(
            context, alarm,
            "It's time to start watching for ${alarm.placeName.ifBlank { "your stop" }}. " +
                "Tap here so your alarm can ring when you get there.",
        )
    }

    /** After a reboot / app update, continue trips that were active. */
    fun resumeFromBackground(context: Context) {
        if (canTrackInBackground(context) &&
            TrackingService.sendCommand(context, TrackingService.ACTION_REFRESH, -1, needsForeground = true)
        ) return
        AlarmRepository.trips.value.keys.forEach { id ->
            val alarm = AlarmRepository.get(id) ?: return@forEach
            AlarmRepository.removeTrip(id)
            Notifications.tapToStart(context, alarm, "Your phone restarted. Tap to keep watching for ${alarm.displayName()}.")
        }
    }

    fun canTrackInBackground(context: Context) =
        Permissions.hasPreciseLocation(context) && Permissions.hasBackgroundLocation(context)
}
