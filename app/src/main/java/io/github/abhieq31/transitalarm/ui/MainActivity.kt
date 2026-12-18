package io.github.abhieq31.transitalarm.ui

import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.schedule.Scheduler
import io.github.abhieq31.transitalarm.service.LiveStatus
import io.github.abhieq31.transitalarm.service.TrackingService
import io.github.abhieq31.transitalarm.service.TripStarter
import io.github.abhieq31.transitalarm.util.Permissions

sealed interface ScreenRoute {
    data object Home : ScreenRoute
    data class Editor(val alarmId: Int?, val initialLat: Double, val initialLon: Double) : ScreenRoute
}

class MainActivity : ComponentActivity() {
    private var pendingStartAlarmId: Int? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val pending = pendingStartAlarmId
        pendingStartAlarmId = null
        if (Permissions.hasPreciseLocation(this)) {
            if (!Permissions.hasNotifications(this)) {
                Toast.makeText(
                    this,
                    "Tip: allow Notifications in Reliability setup so you can see and dismiss alarms.",
                    Toast.LENGTH_LONG,
                ).show()
            }
            if (pending != null) {
                startWatchingAlarm(pending)
            }
        } else {
            Toast.makeText(
                this,
                "Precise location permission is needed to detect when you reach your stop.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmRepository.init(this)
        Scheduler.scheduleAll(this)
        enableEdgeToEdge()
        handleStartIntent(intent)

        setContent {
            TransitAlarmTheme {
                val alarms by AlarmRepository.alarms.collectAsState()
                val ringingId by LiveStatus.ringingAlarmId.collectAsState()
                var route by remember { mutableStateOf<ScreenRoute>(ScreenRoute.Home) }

                LaunchedEffect(ringingId) {
                    val id = ringingId ?: return@LaunchedEffect
                    startActivity(RingingActivity.intent(this@MainActivity, id))
                }

                when (val r = route) {
                    ScreenRoute.Home -> {
                        HomeScreen(
                            onCreateAlarm = {
                                val (lat, lon) = bestInitialCoordinates()
                                route = ScreenRoute.Editor(null, lat, lon)
                            },
                            onEditAlarm = { id ->
                                val alarm = alarms.firstOrNull { it.id == id }
                                route = ScreenRoute.Editor(
                                    id,
                                    alarm?.latitude ?: DEFAULT_LAT,
                                    alarm?.longitude ?: DEFAULT_LON,
                                )
                            },
                            onToggleWatch = { id, enable ->
                                if (enable) {
                                    startWatchingAlarm(id)
                                } else {
                                    TrackingService.sendCommand(this, TrackingService.ACTION_DISARM, id)
                                }
                            },
                            onDeleteAlarm = { id ->
                                TrackingService.sendCommand(this, TrackingService.ACTION_DISARM, id)
                                Scheduler.cancel(this, id)
                                AlarmRepository.delete(id)
                            },
                            onRequestForegroundPermissions = {
                                permissionLauncher.launch(Permissions.foregroundRuntimePermissions())
                            },
                        )
                    }

                    is ScreenRoute.Editor -> {
                        BackHandler { route = ScreenRoute.Home }
                        val existing = r.alarmId?.let { id -> alarms.firstOrNull { it.id == id } }
                        AlarmEditorScreen(
                            existingAlarm = existing,
                            initialLat = r.initialLat,
                            initialLon = r.initialLon,
                            onBack = { route = ScreenRoute.Home },
                            onDelete = { id ->
                                TrackingService.sendCommand(this, TrackingService.ACTION_DISARM, id)
                                Scheduler.cancel(this, id)
                                AlarmRepository.delete(id)
                                route = ScreenRoute.Home
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStartIntent(intent)
    }

    private fun handleStartIntent(intent: Intent?) {
        val id = intent?.getIntExtra(EXTRA_START_ALARM_ID, -1) ?: -1
        if (id != -1) {
            intent?.removeExtra(EXTRA_START_ALARM_ID)
            startWatchingAlarm(id)
        }
    }

    private fun startWatchingAlarm(alarmId: Int) {
        if (AlarmRepository.get(alarmId) == null) return
        if (!Permissions.hasPreciseLocation(this) || !Permissions.hasNotifications(this)) {
            pendingStartAlarmId = alarmId
            permissionLauncher.launch(Permissions.foregroundRuntimePermissions())
            return
        }
        if (!TripStarter.startFromForeground(this, alarmId)) {
            Toast.makeText(this, "Could not start tracking service.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bestInitialCoordinates(): Pair<Double, Double> {
        if (androidx.core.app.ActivityCompat.checkSelfPermission(
                this,
                android.Manifest.permission.ACCESS_FINE_LOCATION,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return DEFAULT_LAT to DEFAULT_LON
        }
        val lm = getSystemService(LocationManager::class.java)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in lm.allProviders }
        val loc: Location? = providers.mapNotNull { p ->
            try {
                lm.getLastKnownLocation(p)
            } catch (_: SecurityException) {
                null
            }
        }.maxByOrNull { it.time }
        return if (loc != null) loc.latitude to loc.longitude else DEFAULT_LAT to DEFAULT_LON
    }

    companion object {
        const val EXTRA_START_ALARM_ID = "start_alarm_id"
        private const val DEFAULT_LAT = 12.9716
        private const val DEFAULT_LON = 77.5946
    }
}
