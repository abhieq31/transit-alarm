package io.github.abhieq31.transitalarm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.abhieq31.transitalarm.R
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.schedule.AlarmReceiver
import io.github.abhieq31.transitalarm.ui.MainActivity
import io.github.abhieq31.transitalarm.ui.RingingActivity
import io.github.abhieq31.transitalarm.ui.StartTripActivity
import io.github.abhieq31.transitalarm.util.Format
import io.github.abhieq31.transitalarm.util.Permissions

object Notifications {
    const val CHANNEL_TRACKING = "tracking"
    const val CHANNEL_RINGING = "ringing"
    const val CHANNEL_INFO = "info"

    const val ID_TRACKING = 1
    const val ID_RINGING = 2
    private const val ID_INFO_BASE = 1000
    const val ID_SNOOZED_BASE = 2000
    private const val ID_TAP_TO_START_BASE = 100_000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_TRACKING, "Watching your trip", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Transit Alarm is tracking your location to a stop."
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_RINGING, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "The alarm itself. Sound is played by the app on the alarm volume."
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CHANNEL_INFO, "Reminders & warnings", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Tap-to-start reminders, location turned off, etc."
                },
            ),
        )
    }

    private fun mainIntent(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun tracking(context: Context, title: String, text: String, stopAlarmId: Int): Notification =
        NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(mainIntent(context))
            .addAction(
                0, "Stop",
                AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_STOP_WATCHING, stopAlarmId, requestCode = 900_001),
            )
            .build()

    fun ringing(context: Context, alarm: Alarm): Notification {
        val full = PendingIntent.getActivity(
            context, alarm.id,
            RingingActivity.intent(context, alarm.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = when (alarm.trigger) {
            TriggerType.ARRIVE -> "You're near ${alarm.placeName.ifBlank { "your stop" }}"
            TriggerType.DEPART -> "You've left ${alarm.placeName.ifBlank { "the place" }}"
        }
        return NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alarm.displayName())
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .apply {
                if (alarm.snoozeMinutes > 0) {
                    addAction(0, "Snooze ${alarm.snoozeMinutes} min",
                        AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_SNOOZE, alarm.id, requestCode = alarm.id * 8 + 2))
                }
            }
            .addAction(0, "Dismiss",
                AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_DISMISS, alarm.id, requestCode = alarm.id * 8 + 3))
            .build()
    }

    fun snoozed(context: Context, alarm: Alarm, untilMillis: Long) {
        if (!Permissions.hasNotifications(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Snoozed: ${alarm.displayName()}")
            .setContentText("Ringing again at ${Format.clock(context, untilMillis)}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(mainIntent(context))
            .addAction(
                0, "Dismiss",
                AlarmReceiver.broadcast(context, AlarmReceiver.ACTION_DISMISS, alarm.id, requestCode = alarm.id * 8 + 4),
            )
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID_SNOOZED_BASE + alarm.id, n)
    }

    fun cancelSnoozed(context: Context, alarmId: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_SNOOZED_BASE + alarmId)
    }

    fun info(context: Context, alarmId: Int, title: String, text: String) {
        if (!Permissions.hasNotifications(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_INFO)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(mainIntent(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID_INFO_BASE + alarmId, n)
    }

    /** Used when Android won't let us start tracking from the background: ask for one tap. */
    fun tapToStart(context: Context, alarm: Alarm, reason: String) {
        if (!Permissions.hasNotifications(context)) return
        val pi = PendingIntent.getActivity(
            context, ID_TAP_TO_START_BASE + alarm.id,
            StartTripActivity.intent(context, alarm.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_INFO)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Tap to start: ${alarm.displayName()}")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .addAction(0, "Start watching", pi)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID_TAP_TO_START_BASE + alarm.id, n)
    }

    fun cancelTapToStart(context: Context, alarmId: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_TAP_TO_START_BASE + alarmId)
    }
}
