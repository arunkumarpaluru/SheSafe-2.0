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
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

private data class LocationHistoryEntry(
    val latitude: Double,
    val longitude: Double,
    val capturedAt: Long
)

private fun readLocationHistory(raw: String?): List<LocationHistoryEntry> {
    val points = runCatching { org.json.JSONArray(raw ?: "[]") }.getOrDefault(org.json.JSONArray())
    return (0 until points.length()).mapNotNull { index ->
        val point = points.optJSONObject(index) ?: return@mapNotNull null
        val lat = point.optDouble("latitude", Double.NaN)
        val lon = point.optDouble("longitude", Double.NaN)
        val captured = point.optLong("capturedAt", 0L)
        if (!LocationHistoryPolicy.isValidCoordinate(lat, lon) || captured <= 0L) null
        else LocationHistoryEntry(lat, lon, captured)
    }
}

@Composable
fun LiveLocationSessionCard(contacts: List<EmergencyContact>) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var active by remember { mutableStateOf(prefs.getBoolean("location_session_active", false)) }
    var lastFix by remember { mutableLongStateOf(prefs.getLong("location_session_last_fix", 0L)) }
    var pointCount by remember { mutableIntStateOf(readLocationHistory(prefs.getString("location_session_points", "[]")).size) }
    var history by remember { mutableStateOf(readLocationHistory(prefs.getString("location_session_points", "[]")).takeLast(10).reversed()) }
    var status by remember { mutableStateOf<String?>(null) }
    val exportRouteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        if (uri == null) {
            status = "Route export cancelled."
        } else {
            val allPoints = readLocationHistory(prefs.getString("location_session_points", "[]"))
            val gpx = LocationHistoryExportPolicy.toGpx(allPoints.map { RouteExportPoint(it.latitude, it.longitude, it.capturedAt) })
            if (gpx == null) status = "No valid ordered route is available to export."
            else runCatching {
                val output = context.contentResolver.openOutputStream(uri) ?: error("Could not open the selected file.")
                output.use { it.write(gpx.toByteArray(Charsets.UTF_8)) }
                status = "Exported ${allPoints.size} saved GPS points as a GPX file. The file contains sensitive location history."
            }.onFailure { status = "Could not export route: " + (it.message ?: "file access failed") }
        }
    }
    var selectedPhone by remember { mutableStateOf(contacts.firstOrNull { it.primary }?.phone ?: contacts.firstOrNull()?.phone.orEmpty()) }
    var retention by remember { mutableIntStateOf(prefs.getInt("location_session_retention", 500).coerceIn(10, 500)) }
    var remoteConsent by remember { mutableStateOf(false) }
    var remoteActive by remember { mutableStateOf(prefs.getBoolean("remote_location_sharing_active", false)) }
    var shareUrl by remember { mutableStateOf(prefs.getString("remote_location_share_url", null)) }
    var creatingShare by remember { mutableStateOf(false) }
    var uploadAttempt by remember { mutableLongStateOf(prefs.getLong("remote_location_last_upload_attempt", 0L)) }
    var uploadSuccess by remember { mutableLongStateOf(prefs.getLong("remote_location_last_upload_success", 0L)) }
    var uploadFailed by remember { mutableStateOf(prefs.getBoolean("remote_location_last_upload_failed", false)) }
    var uploadError by remember { mutableStateOf(prefs.getString("remote_location_last_upload_error", null)) }
    var providerAvailable by remember { mutableStateOf(prefs.getBoolean("location_session_provider_available", true)) }

    fun remoteSessionAlreadyActive(): Boolean =
        prefs.getBoolean("remote_location_sharing_active", false) &&
            !prefs.getString("remote_location_session_id", null).isNullOrBlank()

    fun refresh() {
        active = prefs.getBoolean("location_session_active", false)
        lastFix = prefs.getLong("location_session_last_fix", 0L)
        val savedHistory = readLocationHistory(prefs.getString("location_session_points", "[]"))
        pointCount = savedHistory.size
        history = savedHistory.takeLast(10).reversed()
        remoteActive = prefs.getBoolean("remote_location_sharing_active", false)
        shareUrl = prefs.getString("remote_location_share_url", null)
        uploadAttempt = prefs.getLong("remote_location_last_upload_attempt", 0L)
        uploadSuccess = prefs.getLong("remote_location_last_upload_success", 0L)
        uploadFailed = prefs.getBoolean("remote_location_last_upload_failed", false)
        uploadError = prefs.getString("remote_location_last_upload_error", null)
        providerAvailable = prefs.getBoolean("location_session_provider_available", true)
    }

    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(5_000L)
        }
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
                if (remoteConsent) {
                    if (remoteSessionAlreadyActive()) {
                        status = "A guardian location session is already active. Stop it before starting another."
                        return@runCatching
                    }
                    status = "Creating a temporary guardian link…"
                    creatingShare = true
                    FirebaseLocationSharing.createSession(context, "MANUAL") { result ->
                        creatingShare = false
                        result.onSuccess { session ->
                            prefs.edit()
                                .putString("remote_location_session_id", session.sessionId)
                                .putString("remote_location_share_url", session.shareUrl)
                                .putString("remote_location_purpose", "MANUAL")
                                .putBoolean("remote_location_sharing_active", true)
                                .commit()
                            shareUrl = session.shareUrl
                            remoteActive = true
                            runCatching { LocationSharingService.start(context, session.sessionId, "MANUAL"); active = true }
                                .onSuccess { status = "Live sharing started. Send the guardian link using the SMS composer below." }
                                .onFailure {
                                    FirebaseLocationSharing.stopSession(session.sessionId)
                                    prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                                        .remove("remote_location_purpose").putBoolean("remote_location_sharing_active", false).commit()
                                    remoteActive = false
                                    status = "Could not start location service; remote link revoked."
                                }
                        }.onFailure { status = "Could not create remote share: " + (it.message ?: "Firebase unavailable") }
                    }
                } else {
                    LocationSharingService.start(context)
                    status = "Local location session requested. No location is uploaded."
                    active = true
                }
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
            Text(if (active) "Session status: Active" else "Session status: Stopped", color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Share live location with a guardian")
                    Text(if (contacts.isEmpty()) "Add at least one trusted contact before enabling guardian sharing. Off by default; the link is created only after you start the session." else "Off by default. When enabled, SheSafe creates a temporary private link and uploads the latest location while this foreground session runs. You choose and send the link yourself.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = remoteConsent, onCheckedChange = { remoteConsent = it }, enabled = !active && !creatingShare && contacts.isNotEmpty())
            }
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
                            if (remoteConsent) {
                                if (remoteSessionAlreadyActive()) {
                                    status = "A guardian location session is already active. Stop it before starting another."
                                    return@Button
                                }
                                creatingShare = true
                                status = "Creating a temporary guardian link…"
                                FirebaseLocationSharing.createSession(context, "MANUAL") { result ->
                                    creatingShare = false
                                    result.onSuccess { session ->
                                        prefs.edit().putString("remote_location_session_id", session.sessionId)
                                            .putString("remote_location_share_url", session.shareUrl)
                                            .putString("remote_location_purpose", "MANUAL")
                                            .putBoolean("remote_location_sharing_active", true).commit()
                                        shareUrl = session.shareUrl
                                        remoteActive = true
                                        runCatching { LocationSharingService.start(context, session.sessionId, "MANUAL"); active = true }
                                            .onSuccess { status = "Live sharing started. Review and send the guardian link below." }
                                            .onFailure {
                                                FirebaseLocationSharing.stopSession(session.sessionId)
                                                prefs.edit().remove("remote_location_session_id").putBoolean("remote_location_sharing_active", false).commit()
                                                remoteActive = false
                                                status = "Could not start location service; remote link revoked."
                                            }
                                    }.onFailure { status = "Could not create remote share: " + (it.message ?: "Firebase unavailable") }
                                }
                            } else {
                                runCatching { LocationSharingService.start(context); active = true; status = "Local location session requested. No location is uploaded." }
                                    .onFailure { status = "Could not start location session: " + (it.message ?: "unknown error") }
                            }
                        } else permissionLauncher.launch(missing.toTypedArray())
                    },
                    enabled = !active && !creatingShare
                ) { Text(if (creatingShare) "Starting…" else "Start session") }
                OutlinedButton(
                    onClick = {
                        LocationSharingService.stop(context)
                        active = false
                        remoteActive = false
                        shareUrl = null
                        status = "Location session stop requested. Any remote link is being revoked."
                        refresh()
                    },
                    enabled = active
                ) { Text("Stop session") }
                OutlinedButton(onClick = { refresh(); status = "Session status refreshed." }) { Text("Refresh") }
            }
            if (remoteActive && !shareUrl.isNullOrBlank()) {
                Text("Remote guardian sharing is enabled. Upload attempts occur approximately every 30 seconds while the foreground service and a location provider are running.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                if (!providerAvailable) Text("No permitted location provider is currently enabled. Turn on Location and check GPS/network permissions.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (uploadFailed) Text("Last guardian upload failed" + (uploadError?.let { " ($it)" } ?: "") + ". Check internet access and Firebase sign-in, then refresh.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else if (uploadSuccess > 0L) Text("Last guardian upload succeeded: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(uploadSuccess)), style = MaterialTheme.typography.bodySmall)
                else if (uploadAttempt > 0L) Text("Waiting for the first confirmed guardian upload.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    val recipient = selectedPhone.ifBlank { contacts.firstOrNull()?.phone.orEmpty() }
                    if (recipient.isBlank()) status = "Add a trusted contact before sending a guardian link."
                    else {
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(recipient)))
                            .putExtra("sms_body", "My temporary SheSafe live location link (expires automatically): " + shareUrl)
                        runCatching { context.startActivity(intent); status = "SMS composer opened. Verify the recipient and send the link yourself." }
                            .onFailure { status = "Could not open SMS composer: " + (it.message ?: "unknown error") }
                    }
                }, enabled = contacts.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Review guardian link SMS") }
                OutlinedButton(onClick = {
                    val id = prefs.getString("remote_location_session_id", null)
                    if (id.isNullOrBlank()) status = "No active remote session ID is stored."
                    else FirebaseLocationSharing.stopSession(id) { result ->
                        if (result.isSuccess) {
                            prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                                .putBoolean("remote_location_sharing_active", false).commit()
                            remoteActive = false; shareUrl = null
                            LocationSharingService.stop(context)
                            active = false
                            status = "Remote sharing stopped and guardian link revoked."
                        } else status = "Could not confirm remote revocation. Keep the app open and retry; the link will still expire automatically."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Stop remote sharing and revoke link") }
            }
            if (remoteActive && uploadAttempt > 0L) Text("Last upload attempt: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(uploadAttempt)), style = MaterialTheme.typography.bodySmall)
            Text("Stored points: $pointCount (maximum $retention)", style = MaterialTheme.typography.bodySmall)
            Text("Location history retention", style = MaterialTheme.typography.labelLarge)
            androidx.compose.material3.Slider(
                value = retention.toFloat(),
                onValueChange = { retention = it.toInt().coerceIn(10, 500) },
                valueRange = 10f..500f,
                onValueChangeFinished = {
                    prefs.edit().putInt("location_session_retention", retention).commit()
                    val points = runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")) }.getOrDefault(org.json.JSONArray())
                    while (points.length() > retention) points.remove(0)
                    prefs.edit().putString("location_session_points", points.toString()).commit()
                    refresh()
                }
            )
            Text("Keep the most recent $retention location points.", style = MaterialTheme.typography.bodySmall)
            Text("Recent route history", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = { exportRouteLauncher.launch("SheSafe-route-${System.currentTimeMillis()}.gpx") },
                enabled = pointCount > 0,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Export saved route as GPX") }
            Text("The newest ten valid fixes are shown below. Location history stays on this device unless you explicitly share it.", style = MaterialTheme.typography.bodySmall)
            if (history.isEmpty()) {
                Text("No valid route points have been recorded yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                val routePoints = history.reversed().map { OfflineRoutePoint(it.latitude, it.longitude) }
                OfflineRouteSketch(routePoints)
                OfflineMbtilesMapCard(routePoints)
                history.forEachIndexed { index, point ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(if (index == 0) "Latest point" else "Point ${history.size - index}", style = MaterialTheme.typography.labelLarge)
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(point.capturedAt)), style = MaterialTheme.typography.bodySmall)
                            Text(String.format(java.util.Locale.US, "%.5f, %.5f", point.latitude, point.longitude), style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = {
                            val uri = Uri.parse("https://maps.google.com/?q=${point.latitude},${point.longitude}")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                .onFailure { status = "Could not open a map for this saved point." }
                        }) { Text("Map") }
                    }
                }
                if (history.size >= 2) {
                    OutlinedButton(onClick = {
                        val ordered = history.reversed()
                        val origin = ordered.first()
                        val destination = ordered.last()
                        val waypoints = ordered.drop(1).dropLast(1).take(8).joinToString("|") { "${it.latitude},${it.longitude}" }
                        val route = buildString {
                            append("https://www.google.com/maps/dir/?api=1")
                            append("&origin=${origin.latitude},${origin.longitude}")
                            append("&destination=${destination.latitude},${destination.longitude}")
                            if (waypoints.isNotBlank()) append("&waypoints=${Uri.encode(waypoints)}")
                        }
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(route))) }
                            .onFailure { status = "Could not open the saved route in a maps app." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("View saved route in Maps") }
                }
            }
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
                            } else {
                                val mapUrl = "https://maps.google.com/?q=$lat,$lon"
                                val body = "My SheSafe location snapshot (captured " + DateFormat.getDateTimeInstance().format(Date(captured)) + "): " + mapUrl + "\nThis is a point-in-time location, not continuous tracking."
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(selectedPhone))).putExtra("sms_body", body)
                                runCatching { context.startActivity(intent); status = "SMS composer opened. Review the recipient and location, then press Send." }
                                    .onFailure { status = "Could not open an SMS composer: " + (it.message ?: "unknown error") }
                            }
                        }
                    },
                    enabled = selectedPhone.isNotBlank() && pointCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Review location SMS") }
            } else Text("Add an emergency contact to enable reviewed location sharing.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = {
                    val remoteId = prefs.getString("remote_location_session_id", null)
                    if (!remoteId.isNullOrBlank()) FirebaseLocationSharing.stopSession(remoteId)
                    LocationSharingService.stop(context)
                    prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                        .putBoolean("remote_location_sharing_active", false)
                        .remove("location_session_points").remove("location_session_last_fix").putBoolean("location_session_active", false).commit()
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
                if (remoteActive) "Remote location updates are enabled only because you opted in. Stop sharing to revoke the guardian link. Android may stop background services or location updates; check the viewer's timestamp."
                else "Local collection does not upload coordinates. Remote guardian sharing stays off unless you explicitly enable it above. Review the SMS recipient and message before sending.",
                color = if (remoteActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
