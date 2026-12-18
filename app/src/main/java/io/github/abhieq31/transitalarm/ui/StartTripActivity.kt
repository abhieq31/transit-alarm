package io.github.abhieq31.transitalarm.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.service.TripStarter
import io.github.abhieq31.transitalarm.util.Permissions

/**
 * Non-exported trampoline launched from a 1-tap reminder notification.
 */
class StartTripActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmRepository.init(this)
        val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        val alarm = AlarmRepository.get(alarmId)
        if (alarm != null && Permissions.hasPreciseLocation(this) && TripStarter.startFromForeground(this, alarmId)) {
            Toast.makeText(this, "Watching: ${alarm.displayName()}", Toast.LENGTH_SHORT).show()
        } else if (alarm != null) {
            TripStarter.PendingStart.set(alarmId)
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
        finish()
    }

    companion object {
        private const val EXTRA_ALARM_ID = "alarm_id"

        fun intent(context: Context, alarmId: Int): Intent =
            Intent(context, StartTripActivity::class.java)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
