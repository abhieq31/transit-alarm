package io.github.abhieq31.transitalarm.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import io.github.abhieq31.transitalarm.data.Alarm
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.data.TriggerType
import io.github.abhieq31.transitalarm.schedule.Scheduler
import io.github.abhieq31.transitalarm.service.AlarmPlayer
import io.github.abhieq31.transitalarm.service.TrackingService
import io.github.abhieq31.transitalarm.util.Format
import io.github.abhieq31.transitalarm.util.Permissions
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorScreen(
    existingAlarm: Alarm?,
    initialLat: Double,
    initialLon: Double,
    onBack: () -> Unit,
    onDelete: (Int) -> Unit,
) {
    val context = LocalContext.current
    val player = remember { AlarmPlayer(context) }
    var previewing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { player.stop() }
    }

    var label by rememberSaveable { mutableStateOf(existingAlarm?.label ?: "") }
    var lat by rememberSaveable { mutableDoubleStateOf(existingAlarm?.latitude ?: initialLat) }
    var lon by rememberSaveable { mutableDoubleStateOf(existingAlarm?.longitude ?: initialLon) }
    var placeName by rememberSaveable { mutableStateOf(existingAlarm?.placeName ?: "") }
    var radiusMeters by rememberSaveable { mutableIntStateOf(existingAlarm?.radiusMeters ?: 500) }
    var trigger by rememberSaveable { mutableStateOf(existingAlarm?.trigger ?: TriggerType.ARRIVE) }
    var ringtoneUri by rememberSaveable { mutableStateOf(existingAlarm?.ringtoneUri) }
    var ringtoneTitle by rememberSaveable { mutableStateOf(existingAlarm?.ringtoneTitle) }
    var vibrate by rememberSaveable { mutableStateOf(existingAlarm?.vibrate ?: true) }
    var gradualVolume by rememberSaveable { mutableStateOf(existingAlarm?.gradualVolume ?: false) }
    var snoozeMinutes by rememberSaveable { mutableIntStateOf(existingAlarm?.snoozeMinutes ?: 5) }
    var silenceAfterMinutes by rememberSaveable { mutableIntStateOf(existingAlarm?.silenceAfterMinutes ?: 10) }
    var scheduleEnabled by rememberSaveable { mutableStateOf(existingAlarm?.scheduleEnabled ?: false) }
    var repeatDays by rememberSaveable { mutableStateOf(existingAlarm?.repeatDays ?: (1..5).toSet()) }
    var startHour by rememberSaveable { mutableIntStateOf(existingAlarm?.startHour ?: 17) }
    var startMinute by rememberSaveable { mutableIntStateOf(existingAlarm?.startMinute ?: 0) }
    var giveUpMinutes by rememberSaveable { mutableIntStateOf(existingAlarm?.giveUpMinutes ?: 180) }

    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun currentDraft(id: Int = existingAlarm?.id ?: 0): Alarm = Alarm(
        id = id,
        label = label,
        latitude = lat,
        longitude = lon,
        placeName = placeName,
        radiusMeters = radiusMeters,
        trigger = trigger,
        ringtoneUri = ringtoneUri,
        ringtoneTitle = ringtoneTitle,
        vibrate = vibrate,
        gradualVolume = gradualVolume,
        snoozeMinutes = snoozeMinutes,
        silenceAfterMinutes = silenceAfterMinutes,
        scheduleEnabled = scheduleEnabled,
        repeatDays = repeatDays,
        startHour = startHour,
        startMinute = startMinute,
        giveUpMinutes = giveUpMinutes,
    ).sanitized()

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri = res.data?.let {
                IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            }
            if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
                ringtoneUri = null
                ringtoneTitle = null
            } else {
                ringtoneUri = uri.toString()
                ringtoneTitle = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "System tone"
            }
        }
    }

    val audioDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            ringtoneUri = uri.toString()
            ringtoneTitle = queryDisplayName(context, uri) ?: "Audio file"
        }
    }

    fun saveAlarm() {
        player.stop()
        previewing = false
        val id = existingAlarm?.id ?: AlarmRepository.newId()
        val saved = currentDraft(id)
        AlarmRepository.upsert(saved)
        Scheduler.schedule(context, saved)
        if (AlarmRepository.trip(saved.id) != null) {
            TrackingService.sendCommand(context, TrackingService.ACTION_REFRESH, saved.id, needsForeground = false)
        }
        onBack()
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = startHour,
            initialMinute = startMinute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Start watching at") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    startHour = timeState.hour
                    startMinute = timeState.minute
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteConfirm && existingAlarm != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete alarm?") },
            text = { Text("Remove \"${existingAlarm.displayName()}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    player.stop()
                    showDeleteConfirm = false
                    onDelete(existingAlarm.id)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existingAlarm == null) "New Transit Alarm" else "Edit Alarm") },
                navigationIcon = {
                    IconButton(onClick = {
                        player.stop()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (existingAlarm != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete alarm")
                        }
                    }
                    IconButton(onClick = ::saveAlarm) {
                        Icon(Icons.Default.Check, contentDescription = "Save alarm")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Alarm label") },
                placeholder = { Text("e.g. Home bus stop") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            SectionTitle("Location")
            MapPicker(
                latitude = lat,
                longitude = lon,
                radiusMeters = radiusMeters,
                onLocationSelected = { newLat, newLon, name ->
                    lat = newLat
                    lon = newLon
                    if (!name.isNullOrBlank()) placeName = name
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (placeName.isNotBlank()) {
                Text(
                    text = "Selected: $placeName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            SectionTitle("When to ring")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = trigger == TriggerType.ARRIVE,
                    onClick = { trigger = TriggerType.ARRIVE },
                    label = { Text("Approaching (Arrive)") },
                )
                FilterChip(
                    selected = trigger == TriggerType.DEPART,
                    onClick = { trigger = TriggerType.DEPART },
                    label = { Text("Leaving (Depart)") },
                )
            }
            Text(
                text = if (trigger == TriggerType.ARRIVE) {
                    "Rings as soon as your bus enters the circle around your stop."
                } else {
                    "Rings once you enter this area and then move outside the circle."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Trigger radius", style = MaterialTheme.typography.labelLarge)
                    Text(Format.distance(radiusMeters.toDouble()), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = radiusMeters.toFloat(),
                    onValueChange = { radiusMeters = ((it / 50f).roundToInt() * 50).coerceIn(Alarm.MIN_RADIUS, Alarm.MAX_RADIUS) },
                    valueRange = Alarm.MIN_RADIUS.toFloat()..Alarm.MAX_RADIUS.toFloat(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(150, 300, 500, 1000, 2000).forEach { preset ->
                        FilterChip(
                            selected = radiusMeters == preset,
                            onClick = { radiusMeters = preset },
                            label = { Text(Format.distance(preset.toDouble())) },
                        )
                    }
                }
            }

            HorizontalDivider()
            SectionTitle("Sound & alarm options")

            Text(
                text = "Tone: ${ringtoneTitle ?: "Default alarm sound"}",
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = {
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose alarm tone")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        putExtra(
                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                            ringtoneUri?.let { Uri.parse(it) } ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
                        )
                    }
                    ringtonePickerLauncher.launch(intent)
                }) {
                    Text("System tones")
                }

                OutlinedButton(onClick = { audioDocLauncher.launch(arrayOf("audio/*")) }) {
                    Text("Device audio file")
                }

                OutlinedButton(onClick = {
                    if (previewing) {
                        player.stop()
                        previewing = false
                    } else {
                        player.start(currentDraft(), previewOnly = true)
                        previewing = true
                    }
                }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text(if (previewing) " Stop" else " Preview")
                }
            }

            SwitchRow(
                title = "Vibrate",
                subtitle = "Vibrate continuously while ringing",
                checked = vibrate,
                onCheckedChange = { vibrate = it },
            )
            SwitchRow(
                title = "Gradual volume",
                subtitle = "Slowly ramp alarm volume up over 30 seconds",
                checked = gradualVolume,
                onCheckedChange = { gradualVolume = it },
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Snooze length", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 2 to "2 min", 5 to "5 min", 10 to "10 min", 15 to "15 min").forEach { (mins, text) ->
                        FilterChip(
                            selected = snoozeMinutes == mins,
                            onClick = { snoozeMinutes = mins },
                            label = { Text(text) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Auto-silence if missed", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 0 to "Never").forEach { (mins, text) ->
                        FilterChip(
                            selected = silenceAfterMinutes == mins,
                            onClick = { silenceAfterMinutes = mins },
                            label = { Text(text) },
                        )
                    }
                }
            }

            HorizontalDivider()
            SectionTitle("Daily repeat schedule")

            SwitchRow(
                title = "Auto-start on schedule",
                subtitle = "Automatically begin watching at your commute time",
                checked = scheduleEnabled,
                onCheckedChange = { scheduleEnabled = it },
            )

            if (scheduleEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Start watching at", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { showTimePicker = true }) {
                        Text(Format.clock(context, startHour, startMinute))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Repeat days", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu",
                            5 to "Fri", 6 to "Sat", 7 to "Sun",
                        ).forEach { (day, name) ->
                            val selected = day in repeatDays
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    repeatDays = if (selected) repeatDays - day else repeatDays + day
                                },
                                label = { Text(name) },
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = repeatDays == (1..7).toSet(),
                            onClick = { repeatDays = (1..7).toSet() },
                            label = { Text("Every day") },
                        )
                        FilterChip(
                            selected = repeatDays == (1..5).toSet(),
                            onClick = { repeatDays = (1..5).toSet() },
                            label = { Text("Weekdays") },
                        )
                        FilterChip(
                            selected = repeatDays == setOf(6, 7),
                            onClick = { repeatDays = setOf(6, 7) },
                            label = { Text("Weekends") },
                        )
                        FilterChip(
                            selected = repeatDays.isEmpty(),
                            onClick = { repeatDays = emptySet() },
                            label = { Text("Once") },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stop watching automatically if not reached within", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60 to "1 h", 120 to "2 h", 180 to "3 h", 240 to "4 h", 360 to "6 h").forEach { (mins, text) ->
                            FilterChip(
                                selected = giveUpMinutes == mins,
                                onClick = { giveUpMinutes = mins },
                                label = { Text(text) },
                            )
                        }
                    }
                }

                if (!Permissions.hasBackgroundLocation(context)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "At ${Format.clock(context, startHour, startMinute)}, Transit Alarm will send a 1-tap notification to start GPS. If you want it to start hands-free in your pocket, allow Location \"All the time\" in App Info.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(onClick = { openAppDetails(context) }) {
                                Text("Open App Info")
                            }
                        }
                    }
                }
            }

            Button(
                onClick = ::saveAlarm,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(if (existingAlarm == null) "Save alarm" else "Save changes")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) c.getString(idx) else null
        } else null
    }
}.getOrNull()
