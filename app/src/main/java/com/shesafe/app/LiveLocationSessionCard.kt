package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

@Composable
fun LiveLocationSessionCard() {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var active by remember { mutableStateOf(prefs.getBoolean("location_session_active", false)) }
    var lastFix by remember { mutableLongStateOf(prefs.getLong("location_session_last_fix", 0L)) }
    var pointCount by remember { mutableIntStateOf(runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)) }
    var status by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        active = prefs.getBoolean("location_session_active", false)
        lastFix = prefs.getLong("location_session_last_fix", 0L)
        pointCount = runCatching { org.json.JSONArray(prefs.getString("location_session_points", "[]")).length() }.getOrDefault(0)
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
                status = "Location session requested. Android will show an ongoing notification."
                active = true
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
                            runCatching { LocationSharingService.start(context); active = true; status = "Location session requested." }
                                .onFailure { status = "Could not start location session: " + (it.message ?: "unknown error") }
                        } else permissionLauncher.launch(missing.toTypedArray())
                    },
                    enabled = !active
                ) { Text("Start session") }
                OutlinedButton(
                    onClick = {
                        LocationSharingService.stop(context)
                        active = false
                        status = "Location session stop requested."
                        refresh()
                    },
                    enabled = active
                ) { Text("Stop session") }
                OutlinedButton(onClick = { refresh(); status = "Session status refreshed." }) { Text("Refresh") }
            }
            Text("Stored points: $pointCount (maximum 500)", style = MaterialTheme.typography.bodySmall)
            if (lastFix > 0L) {
                Text(
                    "Last location fix: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastFix)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Privacy limitation: this is a local location session, not external live sharing. No coordinates are sent to guardians, contacts or a server. Stop the session when finished; clearing app data removes this history.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
