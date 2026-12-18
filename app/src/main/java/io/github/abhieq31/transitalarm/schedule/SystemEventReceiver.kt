package io.github.abhieq31.transitalarm.schedule

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.TripPhase
import io.github.abhieq31.transitalarm.service.TripStarter

/** Restores schedules and active trips after reboot, app update, or a clock change. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val exactChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
            else -> if (!exactChanged) return
        }
        AlarmRepository.init(context)
        Scheduler.scheduleAll(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (AlarmRepository.trips.value.values.any { it.phase != TripPhase.SNOOZED }) {
                TripStarter.resumeFromBackground(context)
            }
        }
    }
}
