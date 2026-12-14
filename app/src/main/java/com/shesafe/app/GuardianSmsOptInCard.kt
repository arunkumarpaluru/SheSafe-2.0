package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

@Composable
fun GuardianSmsOptInCard() {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var enabled by remember {
        mutableStateOf(prefs.getBoolean(GuardianSmsAcknowledgementReceiver.KEY_ENABLED, false) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    var status by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enabled = granted
        val saved = prefs.edit().putBoolean(GuardianSmsAcknowledgementReceiver.KEY_ENABLED, granted).commit()
        status = when {
            !saved -> { enabled = false; "Could not save the setting. Incoming reply matching remains off." }
            granted -> "Incoming reply matching is on. Replies are matched only with an SOS event ID and saved contact number."
            else -> "SMS permission was denied. Incoming reply matching remains off."
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Guardian SMS acknowledgements", style = MaterialTheme.typography.titleMedium)
            Text("Optional. When enabled, SheSafe reads incoming SMS broadcasts to look for the exact reply format SAFE followed by the SOS event ID. It stores the sender number and receipt time, not the message body.", style = MaterialTheme.typography.bodySmall)
            Text("Android RECEIVE_SMS permission is required. Replies are not cryptographically authenticated; sender numbers can be spoofed. A matching reply is recorded as received, not proof that a person is safe.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(if (enabled) "Enabled" else "Off")
                Switch(
                    modifier = Modifier.semantics {
                        contentDescription = "Guardian SMS acknowledgement matching"
                        stateDescription = if (enabled) "On" else "Off"
                    },
                    checked = enabled,
                    onCheckedChange = { turnOn ->
                    status = null
                    if (!turnOn) {
                        val saved = prefs.edit().putBoolean(GuardianSmsAcknowledgementReceiver.KEY_ENABLED, false).commit()
                        enabled = false
                        status = if (saved) "Incoming reply matching disabled. You can also revoke SMS permission in Android settings." else "Could not save the setting."
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) {
                        val saved = prefs.edit().putBoolean(GuardianSmsAcknowledgementReceiver.KEY_ENABLED, true).commit()
                        enabled = saved
                        status = if (saved) "Incoming reply matching enabled." else "Could not save the setting."
                    } else permissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                })
            }
            Text("Ask a guardian to reply exactly: SAFE <SOS event ID>", style = MaterialTheme.typography.bodySmall)
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
