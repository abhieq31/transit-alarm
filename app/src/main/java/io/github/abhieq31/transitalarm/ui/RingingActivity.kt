package io.github.abhieq31.transitalarm.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.TripPhase
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.service.LiveStatus
import io.github.abhieq31.transitalarm.service.TrackingService
import io.github.abhieq31.transitalarm.util.Format
import kotlinx.coroutines.delay

class RingingActivity : ComponentActivity() {
    private var alarmId: Int = -1
    private var canSnooze: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true
        AlarmRepository.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        if (alarmId == -1) {
            finish()
            return
        }

        setContent {
            TransitAlarmTheme {
                val ringingId by LiveStatus.ringingAlarmId.collectAsState()
                val trips by AlarmRepository.trips.collectAsState()
                val alarms by AlarmRepository.alarms.collectAsState()
                val alarm = alarms.firstOrNull { it.id == alarmId }
                val isTest = trips[alarmId]?.phase != TripPhase.RINGING
                canSnooze = !isTest && (alarm?.snoozeMinutes ?: 0) > 0

                var seenRinging by remember { mutableStateOf(false) }
                if (ringingId == alarmId) seenRinging = true

                LaunchedEffect(ringingId, trips) {
                    if (alarm == null) {
                        finish()
                    } else if ((seenRinging && ringingId != alarmId) || (!TrackingService.isRunning && trips[alarmId]?.phase != TripPhase.RINGING)) {
                        finish()
                    }
                }

                var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        nowMillis = System.currentTimeMillis()
                        delay(5_000L)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF00362F), Color(0xFF0A1413)),
                            ),
                        )
                        .safeDrawingPadding()
                        .padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(24.dp))
                            if (isTest) {
                                Surface(
                                    color = Color(0xFF4DB6AC).copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(20.dp),
                                ) {
                                    Text(
                                        text = "TEST ALARM",
                                        color = Color(0xFF80CBC4),
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                            Text(
                                text = Format.clock(this@RingingActivity, nowMillis),
                                color = Color.White,
                                fontSize = 56.sp,
                                fontWeight = FontWeight.Light,
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = RoundedCornerShape(32.dp),
                                color = Color(0xFF00695C),
                                modifier = Modifier.size(72.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Notifications,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            Text(
                                text = alarm?.displayName() ?: "Transit Alarm",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            val subtitle = when (alarm?.trigger) {
                                TriggerType.DEPART -> "You've left ${alarm.placeName.ifBlank { "the zone" }}"
                                else -> "Approaching ${alarm?.placeName?.ifBlank { "your stop" } ?: "your stop"}"
                            }
                            Text(
                                text = subtitle,
                                color = Color(0xFFB2DFDB),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (canSnooze && alarm != null) {
                                OutlinedButton(
                                    onClick = ::doSnooze,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(58.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                ) {
                                    Text(
                                        "Snooze ${alarm.snoozeMinutes} min",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                            }
                            Button(
                                onClick = ::doDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF4DB6AC),
                                    contentColor = Color(0xFF00251F),
                                ),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Dismiss",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            if (canSnooze) {
                                Text(
                                    text = "Press a volume button to snooze",
                                    color = Color(0xFF80CBC4),
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        if (nextId != -1) alarmId = nextId
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            event.repeatCount == 0
        ) {
            if (canSnooze) doSnooze() else doDismiss()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun doSnooze() {
        TrackingService.sendCommand(this, TrackingService.ACTION_SNOOZE, alarmId)
        finish()
    }

    private fun doDismiss() {
        TrackingService.sendCommand(this, TrackingService.ACTION_DISMISS, alarmId)
        finish()
    }

    companion object {
        private const val EXTRA_ALARM_ID = "alarm_id"

        fun intent(context: Context, alarmId: Int): Intent =
            Intent(context, RingingActivity::class.java)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
