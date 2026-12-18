package io.github.abhieq31.transitalarm.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.Trip
import io.github.abhieq31.transitalarm.data.TripPhase
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.geo.Fix
import io.github.abhieq31.transitalarm.geo.TriggerEvaluator
import io.github.abhieq31.transitalarm.schedule.Scheduler
import io.github.abhieq31.transitalarm.util.Format
import io.github.abhieq31.transitalarm.util.Permissions
import kotlin.math.abs

/**
 * The heart of the app. A foreground service (visible notification, so Android won't
 * kill it) that watches your location for every active trip, rings the alarm, and
 * handles snooze/dismiss. It runs only while a trip is active or ringing, and stops itself
 * during snooze or once dismissed.
 */
class TrackingService : Service(), LocationListener {

    private lateinit var locationManager: LocationManager
    private lateinit var player: AlarmPlayer
    private val handler = Handler(Looper.getMainLooper())
    private val evaluators = HashMap<Int, Pair<Alarm, TriggerEvaluator>>()
    private var playingId: Int? = null
    private var testRingAlarmId: Int? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentIntervalMs = -1L
    private var lastGpsFixElapsedMs = 0L
    private var lastFixMillis = 0L
    private var lastNotificationMs = 0L
    private var warnedLocationOff = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AlarmRepository.init(this)
        locationManager = getSystemService(LocationManager::class.java)
        player = AlarmPlayer(this)
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground(intent)) {
            handleStartFailure(intent)
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        val id = intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1
        when (intent?.action) {
            ACTION_ARM -> arm(id)
            ACTION_DISARM -> disarm(id)
            ACTION_DISMISS -> dismiss(id)
            ACTION_SNOOZE -> snooze(id)
            ACTION_SNOOZE_END -> snoozeEnd(id)
            ACTION_TEST_RING -> testRing(id)
        }
        sync()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        cleanup()
        super.onDestroy()
    }

    // ---- Commands ------------------------------------------------------------------

    private fun arm(id: Int) {
        if (AlarmRepository.get(id) == null || AlarmRepository.trip(id) != null) return
        Notifications.cancelSnoozed(this, id)
        AlarmRepository.setTrip(Trip(id, TripPhase.WATCHING, System.currentTimeMillis()))
    }

    private fun disarm(id: Int) {
        if (id == -1 || id == testRingAlarmId) testRingAlarmId = null
        val ids = if (id == -1) AlarmRepository.trips.value.keys.toList() else listOf(id)
        ids.forEach {
            AlarmRepository.removeTrip(it)
            Scheduler.cancelSnooze(this, it)
            Notifications.cancelSnoozed(this, it)
        }
    }

    private fun dismiss(id: Int) {
        if (id == -1) {
            testRingAlarmId = null
            disarm(-1)
            return
        }
        if (testRingAlarmId == id) {
            testRingAlarmId = null
            if (AlarmRepository.trip(id)?.phase != TripPhase.RINGING) return
        }
        disarm(id)
    }

    private fun snooze(id: Int) {
        if (testRingAlarmId == id) {
            testRingAlarmId = null
            if (AlarmRepository.trip(id)?.phase != TripPhase.RINGING) return
        }
        val alarm = AlarmRepository.get(id) ?: return
        val trip = AlarmRepository.trip(id) ?: return
        if (alarm.snoozeMinutes <= 0) {
            disarm(id)
            return
        }
        val until = System.currentTimeMillis() + alarm.snoozeMinutes * 60_000L
        AlarmRepository.setTrip(trip.copy(phase = TripPhase.SNOOZED, snoozeUntilMillis = until))
        Scheduler.scheduleSnooze(this, id, until)
    }

    private fun snoozeEnd(id: Int) {
        Notifications.cancelSnoozed(this, id)
        val trip = AlarmRepository.trip(id) ?: return
        if (trip.phase == TripPhase.SNOOZED) {
            AlarmRepository.setTrip(trip.copy(phase = TripPhase.RINGING, snoozeUntilMillis = 0))
        }
    }

    private fun testRing(id: Int) {
        if (AlarmRepository.get(id) == null) return
        if (playingId != null && playingId != id) stopRinging()
        testRingAlarmId = id
    }

    private fun trigger(id: Int) {
        val trip = AlarmRepository.trip(id) ?: return
        AlarmRepository.setTrip(trip.copy(phase = TripPhase.RINGING))
        LiveStatus.info.value = LiveStatus.info.value - id
    }

    // ---- State reconciliation --------------------------------------------------------

    /** Make the running service match the persisted trips. Safe to call any time. */
    private fun sync() {
        val now = System.currentTimeMillis()
        // A snooze whose alarm didn't fire (e.g. process was killed) rings now.
        AlarmRepository.trips.value.values
            .filter { it.phase == TripPhase.SNOOZED && it.snoozeUntilMillis + 5_000 < now }
            .forEach {
                Notifications.cancelSnoozed(this, it.alarmId)
                AlarmRepository.setTrip(it.copy(phase = TripPhase.RINGING, snoozeUntilMillis = 0))
            }

        val trips = AlarmRepository.trips.value
        var addedEvaluator = false

        // Evaluators for WATCHING trips.
        evaluators.keys.toList().forEach { id ->
            if (trips[id]?.phase != TripPhase.WATCHING) evaluators.remove(id)
        }
        trips.values.filter { it.phase == TripPhase.WATCHING }.forEach { trip ->
            val alarm = AlarmRepository.get(trip.alarmId)
            if (alarm == null) {
                AlarmRepository.removeTrip(trip.alarmId)
                return@forEach
            }
            val existing = evaluators[trip.alarmId]
            if (existing == null || !sameGeometry(existing.first, alarm)) {
                evaluators[trip.alarmId] = alarm to TriggerEvaluator(
                    alarm.latitude, alarm.longitude, alarm.radiusMeters, alarm.trigger, trip.wasInside,
                )
                currentIntervalMs = -1 // force a fresh location request
                if (existing == null) addedEvaluator = true
            } else if (existing.first != alarm) {
                evaluators[trip.alarmId] = alarm to existing.second
            }
        }
        LiveStatus.info.value = LiveStatus.info.value.filterKeys { it in evaluators }

        // Ringing (persisted ringing trips + optional in-memory test ring).
        val testId = testRingAlarmId?.takeIf { AlarmRepository.get(it) != null }
        if (testRingAlarmId != testId) testRingAlarmId = null
        val ringing = (trips.values.filter { it.phase == TripPhase.RINGING }.map { it.alarmId } + listOfNotNull(testId)).distinct()
        if (playingId != null && playingId !in ringing) stopRinging()
        if (playingId == null && ringing.isNotEmpty()) startRinging(ringing.first())

        val snoozedTrips = trips.values.filter { it.phase == TripPhase.SNOOZED }
        if (evaluators.isEmpty() && ringing.isEmpty()) {
            // If only snoozed trips remain, post a lightweight snooze notification and shut down
            // so we release GPS and WakeLock; AlarmManager.setAlarmClock will wake us up.
            snoozedTrips.forEach { trip ->
                AlarmRepository.get(trip.alarmId)?.let { alarm ->
                    Notifications.snoozed(this, alarm, trip.snoozeUntilMillis)
                }
            }
            shutdown()
            return
        }

        // While service is alive, active status is shown in the ongoing tracking notification.
        trips.keys.forEach { Notifications.cancelSnoozed(this, it) }

        acquireWakeLock()
        updateLocationRequests()
        if (addedEvaluator) seedLastKnownLocation()
        updateNotification(force = true)
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_MS)
    }

    private fun sameGeometry(a: Alarm, b: Alarm) =
        a.latitude == b.latitude && a.longitude == b.longitude &&
            a.radiusMeters == b.radiusMeters && a.trigger == b.trigger

    private val watchdog = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            AlarmRepository.trips.value.values.filter { it.phase == TripPhase.WATCHING }.forEach { trip ->
                val alarm = AlarmRepository.get(trip.alarmId) ?: return@forEach
                if (now - trip.armedAtMillis > alarm.giveUpMinutes * 60_000L) {
                    AlarmRepository.removeTrip(trip.alarmId)
                    Notifications.info(
                        this@TrackingService, alarm.id, "Stopped watching: ${alarm.displayName()}",
                        "Not triggered within ${Format.duration(alarm.giveUpMinutes * 60L)}, so tracking stopped to save battery.",
                    )
                }
            }
            val locOff = !Permissions.isLocationEnabled(this@TrackingService)
            LiveStatus.locationOff.value = locOff
            if (locOff && evaluators.isNotEmpty() && !warnedLocationOff) {
                warnedLocationOff = true
                Notifications.info(
                    this@TrackingService, 0, "Location is turned off",
                    "Transit Alarm can't tell where you are. Turn on location or your alarm will not ring.",
                )
            } else if (!locOff) {
                warnedLocationOff = false
            }
            sync()
        }
    }

    // ---- Location ----------------------------------------------------------------------

    private fun updateLocationRequests() {
        if (evaluators.isEmpty()) {
            if (currentIntervalMs != -1L) locationManager.removeUpdates(this)
            currentIntervalMs = -1L
            return
        }
        val live = LiveStatus.info.value
        val interval = evaluators.map { (id, pair) ->
            val d = live[id]?.distanceMeters ?: return@map INITIAL_INTERVAL_MS
            TriggerEvaluator.suggestedIntervalMillis(abs(d - pair.first.radiusMeters))
        }.minOrNull() ?: INITIAL_INTERVAL_MS

        if (currentIntervalMs > 0 && abs(interval - currentIntervalMs) < currentIntervalMs / 4) return
        currentIntervalMs = interval

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            handleRevokedLocation()
            return
        }

        try {
            locationManager.removeUpdates(this)
            val providers = locationManager.allProviders
            val candidates = buildList {
                add(LocationManager.GPS_PROVIDER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
            }
            for (p in candidates) {
                if (p in providers) {
                    locationManager.requestLocationUpdates(p, interval, 0f, this, Looper.getMainLooper())
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission was revoked", e)
            handleRevokedLocation()
        }
    }

    private fun seedLastKnownLocation() {
        if (evaluators.isEmpty()) return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nowNano = SystemClock.elapsedRealtimeNanos()
        val providers = buildList {
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in locationManager.allProviders }

        val best = providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.filter { loc ->
            val ageMs = (nowNano - loc.elapsedRealtimeNanos) / 1_000_000
            ageMs in 0..SEED_MAX_AGE_MS
        }.maxByOrNull { it.elapsedRealtimeNanos }

        if (best != null) {
            onLocationChanged(best)
        }
    }

    private fun handleRevokedLocation() {
        Notifications.info(this, 0, "Location permission removed", "Transit Alarm needs location access to ring at your stop.")
        disarm(-1)
        handler.post { sync() }
    }

    override fun onLocationChanged(location: Location) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val ageMs = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        if (ageMs > MAX_FIX_AGE_MS) return

        val gpsFresh = nowElapsed - lastGpsFixElapsedMs < PREFER_GPS_WINDOW_MS
        val isGps = location.provider == LocationManager.GPS_PROVIDER
        val isFused = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && location.provider == LocationManager.FUSED_PROVIDER
        when {
            isGps -> lastGpsFixElapsedMs = nowElapsed
            isFused -> {
                val accurateFused = location.hasAccuracy() && location.accuracy <= 35f
                if (gpsFresh && !accurateFused) return
            }
            else -> if (gpsFresh) return
        }

        val fix = Fix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
            timeMillis = System.currentTimeMillis(),
            speedMps = if (location.hasSpeed()) location.speed else null,
        )
        lastFixMillis = fix.timeMillis
        var anyTriggered = false
        val newInfo = LiveStatus.info.value.toMutableMap()
        for ((id, pair) in evaluators.toList()) {
            val (alarm, ev) = pair
            val wasInside = ev.wasInside
            val res = ev.onFix(fix)
            newInfo[id] = LiveInfo(
                distanceMeters = res.distanceMeters,
                etaSeconds = if (alarm.trigger == TriggerType.ARRIVE) {
                    TriggerEvaluator.etaSeconds(res.distanceMeters, alarm.radiusMeters, res.speedMps)
                } else null,
                accuracyMeters = fix.accuracyMeters,
                lastFixMillis = fix.timeMillis,
                waitingToEnter = res.waitingToEnter,
            )
            if (ev.wasInside != wasInside) {
                AlarmRepository.trip(id)?.let { AlarmRepository.setTrip(it.copy(wasInside = ev.wasInside)) }
            }
            if (res.triggered) {
                anyTriggered = true
                newInfo.remove(id)
                trigger(id)
            }
        }
        LiveStatus.info.value = newInfo
        if (anyTriggered) {
            sync()
        } else {
            updateLocationRequests()
            updateNotification(force = false)
        }
    }

    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit

    // ---- Ringing --------------------------------------------------------------------------

    private val silenceRunnable = Runnable {
        val id = playingId ?: return@Runnable
        val alarm = AlarmRepository.get(id)
        val wasRealTrip = AlarmRepository.trip(id)?.phase == TripPhase.RINGING
        if (testRingAlarmId == id) testRingAlarmId = null
        if (wasRealTrip) {
            disarm(id)
            if (alarm != null) {
                Notifications.info(
                    this,
                    alarm.id,
                    "Missed alarm: ${alarm.displayName()}",
                    "Silenced after ${alarm.silenceAfterMinutes} min.",
                )
            }
        }
        sync()
    }

    private fun startRinging(id: Int) {
        val alarm = AlarmRepository.get(id) ?: run {
            if (testRingAlarmId == id) testRingAlarmId = null
            AlarmRepository.removeTrip(id)
            return
        }
        player.start(alarm)
        playingId = id
        LiveStatus.ringingAlarmId.value = id
        handler.removeCallbacks(silenceRunnable)
        if (alarm.silenceAfterMinutes > 0) {
            handler.postDelayed(silenceRunnable, alarm.silenceAfterMinutes * 60_000L)
        }
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_RINGING, Notifications.ringing(this, alarm))
    }

    private fun stopRinging() {
        handler.removeCallbacks(silenceRunnable)
        player.stop()
        playingId = null
        LiveStatus.ringingAlarmId.value = null
        getSystemService(NotificationManager::class.java).cancel(Notifications.ID_RINGING)
    }

    // ---- Foreground / lifecycle --------------------------------------------------------

    private fun goForeground(intent: Intent?): Boolean = try {
        val trips = AlarmRepository.trips.value.values
        val hasWatching = intent?.action == ACTION_ARM || trips.any { it.phase == TripPhase.WATCHING }
        val hasRinging = intent?.action == ACTION_SNOOZE_END ||
            intent?.action == ACTION_TEST_RING ||
            trips.any { it.phase == TripPhase.RINGING } ||
            testRingAlarmId != null
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when {
                hasWatching && hasRinging ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                hasWatching -> ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
        } else 0
        ServiceCompat.startForeground(this, Notifications.ID_TRACKING, buildTrackingNotification(), type)
        true
    } catch (e: Exception) {
        Log.e(TAG, "Could not start in foreground", e)
        false
    }

    private fun handleStartFailure(intent: Intent?) {
        val id = intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1
        val alarm = AlarmRepository.get(id) ?: return
        when (intent?.action) {
            ACTION_ARM -> Notifications.tapToStart(this, alarm, "Android blocked starting in the background. Tap to start watching.")
            ACTION_SNOOZE_END -> Notifications.info(this, id, "Snooze over: ${alarm.displayName()}", "Time to wake up!")
        }
    }

    private fun updateNotification(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotificationMs < NOTIFICATION_THROTTLE_MS) return
        lastNotificationMs = now
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_TRACKING, buildTrackingNotification())
    }

    private fun buildTrackingNotification(): Notification {
        val trips = AlarmRepository.trips.value.values.toList()
        val live = LiveStatus.info.value
        val lines = trips.mapNotNull { trip ->
            val alarm = AlarmRepository.get(trip.alarmId) ?: return@mapNotNull null
            val status = when (trip.phase) {
                TripPhase.RINGING -> "Ringing!"
                TripPhase.SNOOZED -> "Snoozed until ${Format.clock(this, trip.snoozeUntilMillis)}"
                TripPhase.WATCHING -> Format.liveStatus(alarm, live[trip.alarmId], lastFixMillis)
            }
            if (trips.size == 1) status else "${alarm.displayName()}: $status"
        }
        val testAlarm = testRingAlarmId?.let { AlarmRepository.get(it) }
        val title = when {
            trips.size == 1 -> AlarmRepository.get(trips[0].alarmId)?.let { "Watching: ${it.displayName()}" } ?: "Transit Alarm"
            trips.isEmpty() && testAlarm != null -> "Test alarm: ${testAlarm.displayName()}"
            trips.isEmpty() -> "Transit Alarm"
            else -> "Watching ${trips.size} trips"
        }
        var text = lines.joinToString("\n").ifEmpty {
            if (testAlarm != null) "Ringing test alarm…" else "Starting…"
        }
        if (LiveStatus.locationOff.value && evaluators.isNotEmpty()) {
            text = "⚠ Location is off! Turn it on.\n$text"
        }
        val stopId = if (trips.size == 1) trips[0].alarmId else (testAlarm?.id ?: -1)
        return Notifications.tracking(this, title, text, stopId)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TransitAlarm:tracking")
            .apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_MAX_MS)
            }
    }

    private fun cleanup() {
        handler.removeCallbacksAndMessages(null)
        runCatching { locationManager.removeUpdates(this) }
        currentIntervalMs = -1
        testRingAlarmId = null
        stopRinging()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        LiveStatus.info.value = emptyMap()
    }

    private fun shutdown() {
        cleanup()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isRunning = false
        stopSelf()
    }

    companion object {
        private const val TAG = "TrackingService"
        const val ACTION_ARM = "arm"
        const val ACTION_DISARM = "disarm"
        const val ACTION_DISMISS = "dismiss"
        const val ACTION_SNOOZE = "snooze"
        const val ACTION_SNOOZE_END = "snooze_end"
        const val ACTION_TEST_RING = "test_ring"
        const val ACTION_REFRESH = "refresh"
        private const val EXTRA_ALARM_ID = "alarm_id"

        private const val INITIAL_INTERVAL_MS = 3_000L
        private const val MAX_FIX_AGE_MS = 120_000L
        private const val SEED_MAX_AGE_MS = 30_000L
        private const val PREFER_GPS_WINDOW_MS = 15_000L
        private const val WATCHDOG_MS = 30_000L
        private const val NOTIFICATION_THROTTLE_MS = 5_000L
        private const val WAKELOCK_MAX_MS = 24 * 60 * 60 * 1000L

        @Volatile
        var isRunning = false
            private set

        /**
         * Send a command to the service. If the service isn't running and the command
         * doesn't need it (e.g. dismiss), apply it directly instead of starting it.
         * Returns false if Android refused to start the service.
         */
        fun sendCommand(context: Context, action: String, alarmId: Int, needsForeground: Boolean = false): Boolean {
            val intent = Intent(context, TrackingService::class.java)
                .setAction(action)
                .putExtra(EXTRA_ALARM_ID, alarmId)
            return try {
                when {
                    isRunning -> context.startService(intent)
                    needsForeground -> ContextCompat.startForegroundService(context, intent)
                    else -> applyWithoutService(context, action, alarmId)
                }
                true
            } catch (e: Exception) {
                Log.e(TAG, "Could not deliver $action", e)
                false
            }
        }

        private fun applyWithoutService(context: Context, action: String, alarmId: Int) {
            when (action) {
                ACTION_DISARM, ACTION_DISMISS, ACTION_SNOOZE -> {
                    val ids = if (alarmId == -1) AlarmRepository.trips.value.keys.toList() else listOf(alarmId)
                    ids.forEach {
                        AlarmRepository.removeTrip(it)
                        Scheduler.cancelSnooze(context, it)
                        Notifications.cancelSnoozed(context, it)
                    }
                    context.getSystemService(NotificationManager::class.java).cancel(Notifications.ID_RINGING)
                    LiveStatus.ringingAlarmId.value = null
                }
            }
        }
    }
}
