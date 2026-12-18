package io.github.abhieq31.transitalarm.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.ui.MainActivity
import java.time.ZonedDateTime

/** Wraps AlarmManager for "start watching at 17:30 on weekdays" and for snooze. */
object Scheduler {

    fun scheduleAll(context: Context) {
        AlarmRepository.alarms.value.forEach { schedule(context, it) }
        // Re-arm snoozes that were pending (e.g. after a reboot).
        AlarmRepository.trips.value.values
            .filter { it.snoozeUntilMillis > 0 }
            .forEach { scheduleSnooze(context, it.alarmId, it.snoozeUntilMillis) }
    }

    fun schedule(context: Context, alarm: Alarm) {
        val pi = startIntent(context, alarm.id)
        val am = context.getSystemService(AlarmManager::class.java)
        if (!alarm.scheduleEnabled) {
            am.cancel(pi)
            return
        }
        val at = ScheduleMath.nextStart(ZonedDateTime.now(), alarm.startHour, alarm.startMinute, alarm.repeatDays)
            .toInstant().toEpochMilli()
        if (canExact(am)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun nextStartMillis(alarm: Alarm): Long? =
        if (!alarm.scheduleEnabled) null
        else ScheduleMath.nextStart(ZonedDateTime.now(), alarm.startHour, alarm.startMinute, alarm.repeatDays)
            .toInstant().toEpochMilli()

    fun cancel(context: Context, alarmId: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(startIntent(context, alarmId))
        am.cancel(snoozeIntent(context, alarmId))
    }

    /** Snooze uses setAlarmClock: the most reliable alarm type, exempt from Doze. */
    fun scheduleSnooze(context: Context, alarmId: Int, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = snoozeIntent(context, alarmId)
        if (canExact(am)) {
            val show = PendingIntent.getActivity(
                context, alarmId, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    fun cancelSnooze(context: Context, alarmId: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(snoozeIntent(context, alarmId))
    }

    fun canExact(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    private fun startIntent(context: Context, alarmId: Int): PendingIntent =
        AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_START_WATCHING, alarmId, requestCode = alarmId * 8)

    private fun snoozeIntent(context: Context, alarmId: Int): PendingIntent =
        AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_SNOOZE_END, alarmId, requestCode = alarmId * 8 + 1)
}
