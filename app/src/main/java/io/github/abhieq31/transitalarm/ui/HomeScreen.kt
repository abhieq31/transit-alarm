package io.github.abhieq31.transitalarm.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.Trip
import io.github.abhieq31.transitalarm.data.TripPhase
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.service.LiveInfo
import io.github.abhieq31.transitalarm.service.LiveStatus
import io.github.abhieq31.transitalarm.service.TrackingService
import io.github.abhieq31.transitalarm.util.Format
import io.github.abhieq31.transitalarm.util.Permissions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onCreateAlarm: () -> Unit,
    onEditAlarm: (Int) -> Unit,
    onToggleWatch: (Int, Boolean) -> Unit,
    onDeleteAlarm: (Int) -> Unit,
    onRequestForegroundPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val alarms by AlarmRepository.alarms.collectAsState()
    val trips by AlarmRepository.trips.collectAsState()
    val liveInfo by LiveStatus.info.collectAsState()
    val ringingId by LiveStatus.ringingAlarmId.collectAsState()
    val serviceLocationOff by LiveStatus.locationOff.collectAsState()

    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationEnabled = remember(resumeTick) { Permissions.isLocationEnabled(context) }
    val preciseOk = remember(resumeTick) { Permissions.hasPreciseLocation(context) }
    val notifOk = remember(resumeTick) { Permissions.hasNotifications(context) }
    val fullScreenOk = remember(resumeTick) { Permissions.canUseFullScreen(context) }
    val batteryOk = remember(resumeTick) { Permissions.isIgnoringBatteryOptimizations(context) }
    val setupNeedsAttention = !locationEnabled || !preciseOk || !notifOk || !fullScreenOk || !batteryOk

    var showReliability by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var batteryBannerDismissed by rememberSaveable { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Alarm?>(null) }

    if (showReliability) {
        ReliabilityDialog(
            onDismiss = { showReliability = false },
            onRequestForegroundPermissions = onRequestForegroundPermissions,
        )
    }

    if (showPrivacy) {
        PrivacyDialog(onDismiss = { showPrivacy = false })
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete alarm?") },
            text = { Text("Remove \"${candidate.displayName()}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    val id = candidate.id
                    deleteCandidate = null
                    onDeleteAlarm(id)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transit Alarm") },
                actions = {
                    IconButton(onClick = { showReliability = true }) {
                        if (setupNeedsAttention) {
                            BadgedBox(badge = { Badge() }) {
                                Icon(Icons.Default.Settings, contentDescription = "Reliability checklist")
                            }
                        } else {
                            Icon(Icons.Default.Settings, contentDescription = "Reliability checklist")
                        }
                    }
                    IconButton(onClick = { showPrivacy = true }) {
                        Icon(Icons.Default.Info, contentDescription = "Privacy and permissions")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateAlarm) {
                Icon(Icons.Default.Add, contentDescription = "New alarm")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (ringingId != null) {
                val ringingAlarm = alarms.firstOrNull { it.id == ringingId }
                BannerCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    title = "Alarm ringing: ${ringingAlarm?.displayName() ?: "Transit Alarm"}",
                    actionLabel = "Open",
                    onAction = { context.startActivity(RingingActivity.intent(context, ringingId!!)) },
                )
            }

            if (serviceLocationOff || !locationEnabled) {
                BannerCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    title = "Location is turned off. Turn it on so your alarm can trigger.",
                    actionLabel = "Turn on",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
            }

            if ((!batteryOk || !fullScreenOk) && !batteryBannerDismissed) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Make sure OxygenOS / Android doesn't kill your alarm while asleep",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showReliability = true }) { Text("Open setup") }
                            TextButton(onClick = { batteryBannerDismissed = true }) { Text("Dismiss") }
                        }
                    }
                }
            }

            if (alarms.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Default.Place,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Sleep safely on your commute",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            "Pin your bus stop on the map, pick your own alarm tune, and optionally set daily weekday times.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(onClick = onCreateAlarm) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create first alarm")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmCard(
                            alarm = alarm,
                            trip = trips[alarm.id],
                            info = liveInfo[alarm.id],
                            onClick = { onEditAlarm(alarm.id) },
                            onToggle = { enabled -> onToggleWatch(alarm.id, enabled) },
                            onTestRing = {
                                TrackingService.sendCommand(
                                    context,
                                    TrackingService.ACTION_TEST_RING,
                                    alarm.id,
                                    needsForeground = true,
                                )
                            },
                            onDelete = { deleteCandidate = alarm },
                        )
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    containerColor: androidx.compose.ui.graphics.Color,
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun AlarmCard(
    alarm: Alarm,
    trip: Trip?,
    info: LiveInfo?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTestRing: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val active = trip != null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alarm.displayName(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (alarm.label.isNotBlank() && alarm.placeName.isNotBlank()) {
                        Text(
                            text = alarm.placeName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Switch(
                    checked = active,
                    onCheckedChange = onToggle,
                )
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            onClick = { menuOpen = false; onClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("Test alarm") },
                            onClick = { menuOpen = false; onTestRing() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val triggerText = if (alarm.trigger == TriggerType.ARRIVE) {
                "Arrive · ${Format.distance(alarm.radiusMeters.toDouble())}"
            } else {
                "Depart · ${Format.distance(alarm.radiusMeters.toDouble())}"
            }
            val scheduleText = if (alarm.scheduleEnabled) {
                "${Format.days(alarm.repeatDays)} · ${Format.clock(context, alarm.startHour, alarm.startMinute)}"
            } else {
                "Manual"
            }
            val soundText = alarm.ringtoneTitle ?: "Default tone"

            Text(
                text = "$triggerText  •  $scheduleText  •  $soundText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (trip != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        val status = when (trip.phase) {
                            TripPhase.RINGING -> "Ringing!"
                            TripPhase.SNOOZED -> "Snoozed until ${Format.clock(context, trip.snoozeUntilMillis)}"
                            TripPhase.WATCHING -> Format.liveStatus(alarm, info, info?.lastFixMillis ?: 0L)
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
