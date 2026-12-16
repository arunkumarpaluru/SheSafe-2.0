package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun LiveLocationSessionCard(contacts: List<EmergencyContact>) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var active by remember { mutableStateOf(prefs.getBoolean("location_session_active", false)) }
    var lastFix by remember { mutableLongStateOf(prefs.getLong("location_session_last_fix", 0L)) }
    var pointCount by remember { mutableIntStateOf(runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)) }
    var status by remember { mutableStateOf<String?>(null) }
    var selectedPhone by remember(contacts) { mutableStateOf(contacts.firstOrNull { it.primary }?.phone ?: contacts.firstOrNull()?.phone.orEmpty()) }
    var retention by remember { mutableIntStateOf(prefs.getInt("location_session_retention", 500).coerceIn(10, 500)) }
    var remoteConsent by remember { mutableStateOf(false) }
    var remoteActive by remember { mutableStateOf(prefs.getBoolean("remote_location_sharing_active", false)) }
    var remoteExpiresAt by remember { mutableLongStateOf(prefs.getLong("remote_location_share_expires_at", 0L)) }
    var shareUrl by remember { mutableStateOf(prefs.getString("remote_location_share_url", null)) }
    var creatingShare by remember { mutableStateOf(false) }
    var uploadAttempt by remember { mutableLongStateOf(prefs.getLong("remote_location_last_upload_attempt", 0L)) }
    var uploadSuccess by remember { mutableLongStateOf(prefs.getLong("remote_location_last_upload_success", 0L)) }
    var uploadFailed by remember { mutableStateOf(prefs.getBoolean("remote_location_last_upload_failed", false)) }
    var uploadError by remember { mutableStateOf(prefs.getString("remote_location_last_upload_error", null)) }
    var providerAvailable by remember { mutableStateOf(prefs.getBoolean("location_session_provider_available", true)) }

    fun expireRemoteSessionIfNeeded(): Boolean {
        val sessionId = prefs.getString("remote_location_session_id", null)
        val expiry = prefs.getLong("remote_location_share_expires_at", 0L)
        val hasStoredShare = prefs.getBoolean("remote_location_sharing_active", false) ||
            !sessionId.isNullOrBlank() ||
            !prefs.getString("remote_location_share_url", null).isNullOrBlank()
        if (!hasStoredShare) return false
        if (LocationShareSessionPolicy.hasUsableLocalMetadata(sessionId, expiry, System.currentTimeMillis())) {
            return false
        }

        // Missing or malformed expiry metadata must not leave an apparently active
        // link in the UI. Queue revocation whenever the session ID is still valid.
        val queued = sessionId?.let { GuardianShareRevocationScheduler.enqueue(context, it) } ?: false
        LocationSharingService.stop(context)
        val cleared = prefs.edit()
            .remove("remote_location_session_id")
            .remove("remote_location_share_url")
            .remove("remote_location_purpose")
            .remove("remote_location_share_expires_at")
            .putBoolean("remote_location_sharing_active", false)
            .commit()
        active = false
        remoteActive = false
        remoteExpiresAt = 0L
        shareUrl = null
        status = if (queued && cleared) {
            "Guardian share metadata was invalid or expired. Remote revocation cleanup is queued."
        } else {
            "Guardian share metadata was invalid or expired. Local sharing stopped; remote access remains subject to server-side expiry."
        }
        return true
    }

    fun remoteSessionAlreadyActive(): Boolean {
        expireRemoteSessionIfNeeded()
        return prefs.getBoolean("remote_location_sharing_active", false) &&
            !prefs.getString("remote_location_session_id", null).isNullOrBlank()
    }

    fun refresh() {
        val expired = expireRemoteSessionIfNeeded()
        active = if (expired) false else prefs.getBoolean("location_session_active", false)
        lastFix = prefs.getLong("location_session_last_fix", 0L)
        pointCount = runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)
        remoteActive = if (expired) false else prefs.getBoolean("remote_location_sharing_active", false)
        remoteExpiresAt = if (expired) 0L else prefs.getLong("remote_location_share_expires_at", 0L)
        shareUrl = if (expired) null else prefs.getString("remote_location_share_url", null)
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
                            val stored = prefs.edit()
                                .putString("remote_location_session_id", session.sessionId)
                                .putString("remote_location_share_url", session.shareUrl)
                                .putString("remote_location_purpose", "MANUAL")
                                .putLong("remote_location_share_expires_at", session.expiresAtMillis)
                                .putBoolean("remote_location_sharing_active", true)
                                .commit()
                            if (!stored) {
                                val queued = GuardianShareRevocationScheduler.enqueue(context, session.sessionId)
                                if (!queued) FirebaseLocationSharing.stopSession(session.sessionId)
                                status = "Could not save the session securely; remote revocation was requested and the link expires automatically."
                                return@onSuccess
                            }
                            shareUrl = session.shareUrl
                            remoteExpiresAt = session.expiresAtMillis
                            remoteActive = true
                            runCatching { LocationSharingService.start(context, session.sessionId, "MANUAL"); active = true }
                                .onSuccess { status = "Live sharing started. Send the guardian link using the SMS composer below." }
                                .onFailure {
                                    val queued = GuardianShareRevocationScheduler.enqueue(context, session.sessionId)
                                    if (!queued) FirebaseLocationSharing.stopSession(session.sessionId)
                                    prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                                        .remove("remote_location_purpose").remove("remote_location_share_expires_at")
                                        .putBoolean("remote_location_sharing_active", false).commit()
                                    remoteActive = false
                                    shareUrl = null
                                    status = "Could not start location service; remote revocation was requested."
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

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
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
                                        val stored = prefs.edit().putString("remote_location_session_id", session.sessionId)
                                            .putString("remote_location_share_url", session.shareUrl)
                                            .putString("remote_location_purpose", "MANUAL")
                                            .putLong("remote_location_share_expires_at", session.expiresAtMillis)
                                            .putBoolean("remote_location_sharing_active", true).commit()
                                        if (!stored) {
                                            val queued = GuardianShareRevocationScheduler.enqueue(context, session.sessionId)
                                            if (!queued) FirebaseLocationSharing.stopSession(session.sessionId)
                                            status = "Could not save the session securely; remote revocation was requested."
                                            return@onSuccess
                                        }
                                        shareUrl = session.shareUrl
                                        remoteExpiresAt = session.expiresAtMillis
                                        remoteActive = true
                                        runCatching { LocationSharingService.start(context, session.sessionId, "MANUAL"); active = true }
                                            .onSuccess { status = "Live sharing started. Review and send the guardian link below." }
                                            .onFailure {
                                                val queued = GuardianShareRevocationScheduler.enqueue(context, session.sessionId)
                                                if (!queued) FirebaseLocationSharing.stopSession(session.sessionId)
                                                prefs.edit().remove("remote_location_session_id")
                                                    .remove("remote_location_share_url").remove("remote_location_purpose")
                                                    .remove("remote_location_share_expires_at")
                                                    .putBoolean("remote_location_sharing_active", false).commit()
                                                remoteActive = false
                                                shareUrl = null
                                                remoteExpiresAt = 0L
                                                status = "Could not start location service; remote revocation was requested."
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
                if (remoteExpiresAt > 0L) Text("Guardian link expires: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(remoteExpiresAt)), style = MaterialTheme.typography.bodySmall)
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
                }, enabled = contacts.any { it.phone == selectedPhone } && !shareUrl.isNullOrBlank(), modifier = Modifier.fillMaxWidth()) { Text("Review guardian link SMS") }
                OutlinedButton(onClick = {
                    val id = prefs.getString("remote_location_session_id", null)
                    if (id.isNullOrBlank()) {
                        status = "No active remote session ID is stored."
                    } else {
                        val queued = GuardianShareRevocationScheduler.enqueue(context, id)
                        // Stop local collection immediately; the durable queue retries
                        // remote revocation until Firebase confirms the link is inactive.
                        LocationSharingService.stop(context)
                        val localCleared = prefs.edit()
                            .remove("remote_location_session_id")
                            .remove("remote_location_share_url")
                            .remove("remote_location_purpose")
                            .remove("remote_location_share_expires_at")
                            .putBoolean("remote_location_sharing_active", false)
                            .commit()
                        remoteActive = false
                        shareUrl = null
                        active = false
                        status = if (queued && localCleared) {
                            "Remote revocation queued. The guardian link will become inactive when the server confirms the stop, and it expires automatically."
                        } else {
                            "Stop requested. SheSafe will retry revocation where possible; the link still expires automatically."
                        }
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
                            if (FreshLocationPolicy.assessment(lat, lon, captured, System.currentTimeMillis(), false, Float.NaN) == null) {
                                status = "The latest saved location is stale or invalid. Start a fresh location session before sharing it."
                            } else {
                                val mapUrl = "https://maps.google.com/?q=$lat,$lon"
                                val body = "My SheSafe location snapshot (captured " + DateFormat.getDateTimeInstance().format(Date(captured)) + "): " + mapUrl + "\nThis is a point-in-time location, not continuous tracking."
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(selectedPhone))).putExtra("sms_body", body)
                                runCatching { context.startActivity(intent); status = "SMS composer opened. Review the recipient and location, then press Send." }
                                    .onFailure { status = "Could not open an SMS composer: " + (it.message ?: "unknown error") }
                            }
                        }
                    },
                    enabled = contacts.any { it.phone == selectedPhone } && pointCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Review location SMS") }
            } else Text("Add an emergency contact to enable reviewed location sharing.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = {
                    val remoteId = prefs.getString("remote_location_session_id", null)
                    if (!remoteId.isNullOrBlank() &&
                        !GuardianShareRevocationScheduler.enqueue(context, remoteId)) {
                        // Best-effort fallback if WorkManager cannot persist the revocation.
                        FirebaseLocationSharing.stopSession(remoteId)
                    }
                    LocationSharingService.stop(context)
                    prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                        .remove("remote_location_purpose").remove("remote_location_share_expires_at")
                        .putBoolean("remote_location_sharing_active", false)
                        .remove("location_session_points").remove("location_session_last_fix").putBoolean("location_session_active", false).commit()
                    active = false
                    lastFix = 0L
                    pointCount = 0
                    remoteActive = false
                    shareUrl = null
                    remoteExpiresAt = 0L
                    status = "Stored location history deleted from SheSafe. Remote link revocation was queued or attempted; links expire automatically."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Stop and delete location history") }
            if (lastFix > 0L) {
                Text(
                    "Last location fix: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastFix)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                if (remoteActive) "Remote location updates are enabled only because you opted in. Stop sharing to revoke the guardian link. Android may stop background services or location updates; check the viewer's timestamp."
                else "Local collection does not upload coordinates. Remote guardian sharing stays off unless you explicitly enable it above. Review the SMS recipient and message before sending.",
                color = if (remoteActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
