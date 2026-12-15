package com.shesafe.wear
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.wearable.Wearable
import java.util.UUID

class WearSosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var confirm by remember { mutableStateOf(false) }
                var status by remember { mutableStateOf("A connected phone is required. Confirm before sending SOS.") }
                Surface {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SheSafe", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { confirm = true }) { Text("SOS") }
                        Text(status, style = MaterialTheme.typography.bodySmall)
                        if (confirm) AlertDialog(
                            onDismissRequest = { confirm = false },
                            title = { Text("Send emergency SOS?") },
                            text = { Text("This asks your connected phone to start its normal SOS workflow. Permissions, carrier and phone availability still apply.") },
                            confirmButton = {
                                Button(onClick = {
                                    confirm = false
                                    status = "Sending request…"
                                    val eventId = UUID.randomUUID().toString()
                                    val payload = "SHESAFE1|SOS|$eventId|${System.currentTimeMillis()}".toByteArray(Charsets.UTF_8)
                                    Wearable.getNodeClient(this@WearSosActivity).connectedNodes
                                        .addOnSuccessListener { nodes ->
                                            if (nodes.isEmpty()) status = "No connected phone. Use the phone SOS control."
                                            else nodes.forEach { node ->
                                                Wearable.getMessageClient(this@WearSosActivity).sendMessage(node.id, "/shesafe/sos", payload)
                                                    .addOnSuccessListener { status = "SOS request delivered to phone. Check phone status." }
                                                    .addOnFailureListener { status = "Phone unavailable. Use the phone SOS control." }
                                            }
                                        }.addOnFailureListener { status = "Could not reach phone. Use phone SOS." }
                                }) { Text("Send SOS") }
                            },
                            dismissButton = { OutlinedButton(onClick = { confirm = false }) { Text("Cancel") } }
                        )
                    }
                }
            }
        }
    }
}
