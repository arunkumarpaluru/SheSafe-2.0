package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

internal data class EmergencyDrillCheck(
    val label: String,
    val ready: Boolean,
    val required: Boolean,
    val detail: String
)

internal object EmergencyDrillPolicy {
    fun evaluate(
        contactCount: Int,
        primaryCount: Int,
        smsGranted: Boolean,
        callGranted: Boolean,
        locationGranted: Boolean,
        notificationsGranted: Boolean
    ): List<EmergencyDrillCheck> = listOf(
        EmergencyDrillCheck(
            "Emergency contacts",
            contactCount > 0,
            true,
            if (contactCount > 0) "$contactCount contact(s) saved" else "Add at least one trusted contact"
        ),
        EmergencyDrillCheck(
            "Primary contact",
            contactCount > 0 && primaryCount == 1,
            true,
            if (contactCount > 0 && primaryCount == 1) "Exactly one primary contact selected" else "Choose exactly one primary contact"
        ),
        EmergencyDrillCheck(
            "SOS communication",
            smsGranted || callGranted,
            true,
            when {
                smsGranted && callGranted -> "SMS and phone-call permissions granted"
                smsGranted -> "SMS available; phone-call permission not granted"
                callGranted -> "Phone calls available; SMS permission not granted"
                else -> "Grant SMS or phone-call permission in Android Settings"
            }
        ),
        EmergencyDrillCheck(
            "Location sharing",
            locationGranted,
            false,
            if (locationGranted) "Location permission granted" else "Optional: location will be omitted from the alert"
        ),
        EmergencyDrillCheck(
            "Notifications",
            notificationsGranted,
            false,
            if (notificationsGranted) "Notifications available" else "Optional: reminders and escalation notifications may be hidden"
        )
    )

    fun coreReady(checks: List<EmergencyDrillCheck>): Boolean =
        checks.filter { it.required }.all { it.ready }
}

@Composable
fun EmergencyDrillCard(contacts: List<EmergencyContact>) {
    val context = LocalContext.current
    var checks by remember { mutableStateOf<List<EmergencyDrillCheck>?>(null) }
    val runCheck = {
        val sms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val call = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val location = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val notifications = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        checks = EmergencyDrillPolicy.evaluate(
            contactCount = contacts.size,
            primaryCount = contacts.count { it.primary },
            smsGranted = sms,
            callGranted = call,
            locationGranted = location,
            notificationsGranted = notifications
        )
    }
    val current = checks
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("Emergency drill", style = MaterialTheme.typography.titleMedium)
            Text(
                "Run a local readiness check before you need SOS. This is a simulation only: it does not send SMS, place calls, access GPS, or notify contacts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = runCheck) { Text("Run safety check") }
            if (current != null) {
                val ready = EmergencyDrillPolicy.coreReady(current)
                Text(
                    if (ready) "Core SOS setup checks passed" else "Action needed before relying on SOS",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics {
                        contentDescription = if (ready) "Core SOS setup checks passed" else "Action needed before relying on SOS"
                    }
                )
                current.forEach { check ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (check.ready) "✓" else if (check.required) "!" else "○",
                            color = if (check.ready) MaterialTheme.colorScheme.primary else if (check.required) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(check.label, style = MaterialTheme.typography.bodyMedium)
                            Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!check.required) Text("Optional", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "A passed check cannot guarantee carrier delivery, device availability, or that a contact will respond. Test actual emergency actions only with consent and in a safe setting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
