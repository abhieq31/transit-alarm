package io.github.abhieq31.transitalarm.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.abhieq31.transitalarm.data.PlaceSearch
import io.github.abhieq31.transitalarm.util.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ReliabilityDialog(
    onDismiss: () -> Unit,
    onRequestForegroundPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val checks = remember(refreshTick) {
        CheckSnapshot(
            locationEnabled = Permissions.isLocationEnabled(context),
            preciseLocation = Permissions.hasPreciseLocation(context),
            notifications = Permissions.hasNotifications(context),
            fullScreen = Permissions.canUseFullScreen(context),
            exactAlarms = Permissions.canExactAlarms(context),
            batteryUnrestricted = Permissions.isIgnoringBatteryOptimizations(context),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reliability checklist") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Phone makers like OnePlus (OxygenOS) aggressively pause background apps. Check these items so you never sleep past your stop:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ChecklistItem(
                    title = "Location services",
                    detail = if (checks.locationEnabled) "GPS & network location are on." else "Phone location is turned off.",
                    ok = checks.locationEnabled,
                    actionLabel = "Turn on",
                    onAction = { openSettings(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                )

                ChecklistItem(
                    title = "Precise location (While using)",
                    detail = if (checks.preciseLocation) "Granted so Transit Alarm knows when you reach your stop." else "Required to track distance during your trip.",
                    ok = checks.preciseLocation,
                    actionLabel = "Allow",
                    onAction = onRequestForegroundPermissions,
                )

                ChecklistItem(
                    title = "Notifications",
                    detail = if (checks.notifications) "Granted for ongoing trip status & ringing alerts." else "Required to show the active trip & ringing screen.",
                    ok = checks.notifications,
                    actionLabel = "Allow",
                    onAction = {
                        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        openSettings(context, i, fallbackAppDetails = true)
                    },
                )

                ChecklistItem(
                    title = "Lock-screen full-screen alarm",
                    detail = if (checks.fullScreen) "Allowed to wake and ring over the lock screen." else "Needed on Android 14+ to pop up over your lock screen.",
                    ok = checks.fullScreen,
                    actionLabel = "Enable",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            openSettings(
                                context,
                                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                                    .setData(Uri.fromParts("package", context.packageName, null)),
                                fallbackAppDetails = true,
                            )
                        }
                    },
                )

                ChecklistItem(
                    title = "Exact alarms (snooze & schedule)",
                    detail = if (checks.exactAlarms) "Allowed to trigger snooze and daily start on time." else "Enable so snooze and daily schedules aren't delayed.",
                    ok = checks.exactAlarms,
                    actionLabel = "Allow",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            openSettings(
                                context,
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(Uri.fromParts("package", context.packageName, null)),
                                fallbackAppDetails = true,
                            )
                        }
                    },
                )

                ChecklistItem(
                    title = "OnePlus / Battery unrestricted",
                    detail = if (checks.batteryUnrestricted) {
                        "Unrestricted battery activity is enabled."
                    } else {
                        "Tap App Info → Battery usage → enable 'Allow background activity' & 'Allow auto-launch'. You can also lock Transit Alarm in Recents."
                    },
                    ok = checks.batteryUnrestricted,
                    actionLabel = "App Info",
                    onAction = { openAppDetails(context) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
fun PrivacyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheCleared by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Privacy & Security") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Transit Alarm is open-source, minimal-permission, and built to stay completely on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Bullet("No accounts, no ads, no analytics, no Google Play Services.")
                Bullet("Zero background-location permission: Android enforces that GPS can never start behind your back.")
                Bullet("Your saved stops and schedules are encrypted at rest using Android Keystore AES-256-GCM and excluded from cloud backups and device transfers.")
                Bullet("Network access uses strict HTTPS-only host allowlisting (OpenStreetMap tiles and explicit Nominatim search) with redirects disabled and system CAs only.")
                Bullet("Audio files you pick use Android's Storage Access picker — the app never requests storage or media permissions.")
                Bullet("All internal receivers, services, and secondary screens are non-exported and protected against tapjacking overlays.")
                Spacer(Modifier.height(4.dp))
                Text("Permissions used", style = MaterialTheme.typography.titleSmall)
                Bullet("Location (While using the app): measures distance only while a trip is actively watched.")
                Bullet("Notifications & Full-screen intent: shows ongoing trip status and rings over the lock screen.")
                Bullet("Exact alarms, Wake lock & Boot completed: triggers snooze/daily 1-tap reminders on time and recovers active trips after reboot.")
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = {
                        PlaceSearch.clearCache()
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                File(context.cacheDir, "osmdroid-tiles").deleteRecursively()
                                File(context.filesDir, "osmdroid").deleteRecursively()
                            }
                            cacheCleared = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (cacheCleared) "Map cache cleared" else "Clear map tile cache")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun Bullet(text: String) {
    Text("• $text", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ChecklistItem(
    title: String,
    detail: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ok) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Icon(
                    imageVector = if (ok) Icons.Default.Check else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(6.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(2.dp))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!ok) {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

private data class CheckSnapshot(
    val locationEnabled: Boolean,
    val preciseLocation: Boolean,
    val notifications: Boolean,
    val fullScreen: Boolean,
    val exactAlarms: Boolean,
    val batteryUnrestricted: Boolean,
)

fun openAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openSettings(context: Context, intent: Intent, fallbackAppDetails: Boolean = false) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(intent) }.isFailure && fallbackAppDetails) {
        openAppDetails(context)
    }
}
