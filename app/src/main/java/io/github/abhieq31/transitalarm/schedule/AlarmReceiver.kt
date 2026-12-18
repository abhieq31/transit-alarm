package io.github.abhieq31.transitalarm.schedule

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.service.TrackingService
import io.github.abhieq31.transitalarm.service.TripStarter

/**
 * Receives our own (explicit, non-exported) broadcasts from AlarmManager and from
 * notification buttons. Other apps cannot send to it.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        AlarmRepository.init(context)
        val id = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        when (intent.action) {
            ACTION_START_WATCHING -> {
                val alarm = AlarmRepository.get(id) ?: return
                if (!alarm.scheduleEnabled) return
                if (!alarm.isRepeating) {
                    // A one-off scheduled start: turn the schedule off after it fires.
                    AlarmRepository.upsert(alarm.copy(scheduleEnabled = false))
                } else {
                    Scheduler.schedule(context, alarm)
                }
                if (AlarmRepository.trip(id) == null) TripStarter.startFromBackground(context, id)
            }
            ACTION_SNOOZE_END -> TrackingService.sendCommand(context, TrackingService.ACTION_SNOOZE_END, id, needsForeground = true)
            ACTION_DISMISS -> TrackingService.sendCommand(context, TrackingService.ACTION_DISMISS, id)
            ACTION_SNOOZE -> TrackingService.sendCommand(context, TrackingService.ACTION_SNOOZE, id)
            ACTION_STOP_WATCHING -> TrackingService.sendCommand(context, TrackingService.ACTION_DISARM, id)
        }
    }

    companion object {
        const val ACTION_START_WATCHING = "io.github.abhieq31.transitalarm.START_WATCHING"
        const val ACTION_SNOOZE_END = "io.github.abhieq31.transitalarm.SNOOZE_END"
        const val ACTION_DISMISS = "io.github.abhieq31.transitalarm.DISMISS"
        const val ACTION_SNOOZE = "io.github.abhieq31.transitalarm.SNOOZE"
        const val ACTION_STOP_WATCHING = "io.github.abhieq31.transitalarm.STOP_WATCHING"
        const val EXTRA_ALARM_ID = "alarm_id"

        fun broadcast(context: Context, action: String, alarmId: Int, requestCode: Int): PendingIntent {
            val intent = Intent(context, AlarmReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_ALARM_ID, alarmId)
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
