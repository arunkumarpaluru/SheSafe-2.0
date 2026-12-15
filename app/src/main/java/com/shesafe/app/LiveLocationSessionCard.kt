package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

@Composable
fun LiveLocationSessionCard(contacts: List<EmergencyContact>) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember { mutableStateOf(prefs.getBoolean("location_session_active", false)) }
    var startPending by remember { mutableStateOf(false) }
    var lastFix by remember { mutableLongStateOf(prefs.getLong("location_session_last_fix", 0L)) }
    var pointCount by remember { mutableIntStateOf(runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)) }
    var status by remember { mutableStateOf<String?>(null) }
    var selectedPhone by remember { mutableStateOf(contacts.firstOrNull { it.primary }?.phone ?: contacts.firstOrNull()?.phone.orEmpty()) }
    val selectedContact = contacts.firstOrNull { it.phone == selectedPhone }
    var retention by remember { mutableIntStateOf(prefs.getInt("location_session_retention", 500).coerceIn(10, 500)) }

    // A contact can be removed or have its number changed while this screen is
    // open. Never leave a stale recipient selected for location disclosure.
    LaunchedEffect(contacts) {
        if (contacts.none { it.phone == selectedPhone }) {
            selectedPhone = contacts.firstOrNull { it.primary }?.phone
                ?: contacts.firstOrNull()?.phone.orEmpty()
        }
    }

    fun refresh() {
        active = prefs.getBoolean("location_session_active", false)
        lastFix = prefs.getLong("location_session_last_fix", 0L)
        pointCount = runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)
        startPending = false
    }

    // Reconcile the screen with foreground-service changes when returning from
    // Android settings, the notification shade, or another activity.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locationGranted =
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val notificationGranted = Build.VERSION.SDK_INT < 33 ||
            grants[Manifest.permission.POST_NOTIFICATIONS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (locationGranted && notificationGranted) {
            runCatching {
                LocationSharingService.start(context)
                startPending = true
                status = "Location session start requested. Refresh to verify that Android started it."
            }.onFailure { status = "Could not start location session: " + (it.message ?: "unknown error") }
        } else {
            status = "Location and notification permissions are needed to start a visible session."
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Live location session", style = MaterialTheme.typography.titleLarge)
            Text(
                "Start and stop location collection yourself. While active, Android displays an ongoing notification with a Stop action. Up to 500 recent points are kept in encrypted app storage.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                if (active) "Session status: Active" else if (startPending) "Session status: Start requested; verification pending" else "Session status: Stopped",
                modifier = Modifier.semantics {
                    contentDescription = "Live location session status"
                    stateDescription = if (active) "Active" else if (startPending) "Start requested; verification pending" else "Stopped"
                    liveRegion = LiveRegionMode.Polite
                },
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val missing = mutableListOf<String>()
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                            missing += Manifest.permission.ACCESS_FINE_LOCATION
                        }
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            missing += Manifest.permission.POST_NOTIFICATIONS
                        }
                        if (missing.isEmpty()) {
                            runCatching { LocationSharingService.start(context); startPending = true; status = "Location session start requested. Refresh to verify that Android started it." }
                                .onFailure { status = "Could not start location session: " + (it.message ?: "unknown error") }
                        } else permissionLauncher.launch(missing.toTypedArray())
                    },
                    enabled = !active && !startPending
                ) { Text("Start session", modifier = Modifier.semantics { contentDescription = "Start live location session" }) }
                OutlinedButton(
                    onClick = {
                        // Persist the stopped state synchronously before asking
                        // Android to stop the service. This prevents a location
                        // callback racing the stop request from appending another point,
                        // and avoids immediately refreshing stale "active" state.
                        LocationSessionStorage.deactivate(context)
                        active = false
                        startPending = false
                        LocationSharingService.stop(context)
                        status = "Location session stopped. Stored history is unchanged."
                    },
                    enabled = active || startPending
                ) { Text("Stop session", modifier = Modifier.semantics { contentDescription = "Stop live location session" }) }
                OutlinedButton(onClick = { refresh(); status = "Session status refreshed." }) { Text("Refresh") }
            }
            Text("Stored points: $pointCount (maximum $retention)", style = MaterialTheme.typography.bodySmall)
            Text("Location history retention", style = MaterialTheme.typography.labelLarge)
            androidx.compose.material3.Slider(
                value = retention.toFloat(),
                onValueChange = { retention = it.toInt().coerceIn(10, 500) },
                valueRange = 10f..500f,
                onValueChangeFinished = {
                    if (LocationSessionStorage.updateRetention(context, retention)) {
                        refresh()
                        status = "Location history retention updated."
                    } else {
                        retention = prefs.getInt("location_session_retention", 500).coerceIn(10, 500)
                        status = "Could not update retention because saved location history could not be read. Existing history was preserved."
                    }
                }
            )
            Text("Keep the most recent $retention location points.", style = MaterialTheme.typography.bodySmall)
            if (contacts.isNotEmpty()) {
                Text("Share a location snapshot", style = MaterialTheme.typography.titleMedium)
                Text("Choose a saved emergency contact. SheSafe opens your SMS app with a map link for review; you must press Send.", style = MaterialTheme.typography.bodySmall)
                contacts.forEach { contact ->
                    OutlinedButton(onClick = { selectedPhone = contact.phone }, modifier = Modifier.fillMaxWidth()) {
                        Text((if (selectedPhone == contact.phone) "✓ " else "") + contact.name + " (" + contact.phone + ")")
                    }
                }
                Button(
                    onClick = {
                        val points = runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")) }.getOrDefault(org.json.JSONArray())
                        val latest = points.optJSONObject(points.length() - 1)
                        if (latest == null) status = "No saved location point is available to share."
                        else {
                            val lat = latest.optDouble("latitude", Double.NaN)
                            val lon = latest.optDouble("longitude", Double.NaN)
                            val captured = latest.optLong("capturedAt", 0L)
                            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0 || captured <= 0L) {
                                status = "The latest location point is invalid and was not shared."
                            } else if (!LocationSnapshotPolicy.isShareable(captured, System.currentTimeMillis())) {
                                status = "The latest location is older than five minutes or has an invalid timestamp. Start a location session to capture a fresh point before sharing."
                            } else {
                                val mapUrl = "https://maps.google.com/?q=$lat,$lon"
                                val body = "My SheSafe location snapshot (captured " + DateFormat.getDateTimeInstance().format(Date(captured)) + "): " + mapUrl + "\nThis is a point-in-time location, not continuous tracking."
                                val recipient = contacts.firstOrNull { it.phone == selectedPhone }
                                if (recipient == null) {
                                    status = "The selected contact is no longer saved. Choose a current trusted contact before sharing."
                                    return@Button
                                }
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(recipient.phone))).putExtra("sms_body", body)
                                runCatching { context.startActivity(intent); status = "SMS composer opened. Review the recipient and location, then press Send." }
                                    .onFailure { status = "Could not open an SMS composer: " + (it.message ?: "unknown error") }
                            }
                        }
                    },
                    enabled = selectedContact != null && pointCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Review location SMS") }
            } else Text("Add an emergency contact to enable reviewed location sharing.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = {
                    LocationSharingService.stop(context)
                    LocationSessionStorage.clear(context)
                    active = false
                    lastFix = 0L
                    pointCount = 0
                    status = "Stored location history deleted from SheSafe."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Stop and delete location history") }
            if (lastFix > 0L) {
                Text(
                    "Last location fix: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastFix)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Sharing is manual and point-in-time only. No coordinates are uploaded and there is no automatic background transmission. Review the SMS recipient and message before sending.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
