package com.shesafe.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/**
 * Lets the user manually record a reply they have received from a guardian.
 * It deliberately does not claim to read, authenticate or verify incoming SMS.
 */
@Composable
fun GuardianAcknowledgementCard(eventId: String) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var phone by remember(eventId) { mutableStateOf("") }
    var reply by remember(eventId) { mutableStateOf("") }
    var status by remember(eventId) { mutableStateOf<String?>(null) }
    var saved by remember(eventId) { mutableStateOf<String?>(null) }

    fun findEvent(): JSONObject? {
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return null }
        for (index in 0 until history.length()) {
            val event = history.optJSONObject(index) ?: continue
            if (event.optString("eventId") == eventId) return event
        }
        return null
    }

    LaunchedEffect(eventId) {
        val ack = findEvent()?.optJSONObject("guardianAcknowledgement")
        if (ack != null) {
            phone = ack.optString("phone")
            reply = ack.optString("reply")
            saved = "Manually recorded on " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ack.optLong("recordedAt", 0L)))
        }
    }

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Guardian response", style = MaterialTheme.typography.titleMedium)
            Text(
                "If a guardian replies by SMS or another channel, record the response here and associate it with this SOS event.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.take(24); status = null },
                label = { Text("Guardian phone number") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = reply,
                onValueChange = { reply = it.take(500); status = null },
                label = { Text("Reply received (up to 500 characters)") },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val event = findEvent()
                    val allowedPhones = event?.optJSONArray("contacts") ?: JSONArray()
                    val normalized = GuardianAcknowledgementPolicy.normalizePhone(phone)
                    val savedPhones = (0 until allowedPhones.length()).map { allowedPhones.optString(it) }
                    when {
                        event == null -> status = "This event is no longer in local history."
                        !GuardianAcknowledgementPolicy.isEventRecipient(phone, savedPhones) -> status = "Enter a phone number saved for this SOS event."
                        !GuardianAcknowledgementPolicy.isValidReply(phone, reply, savedPhones) -> status = "Enter a reply of 1–500 characters before recording it."
                        else -> {
                            event.put(
                                "guardianAcknowledgement",
                                JSONObject()
                                    .put("phone", normalized)
                                    .put("reply", reply.trim())
                                    .put("recordedAt", System.currentTimeMillis())
                                    .put("source", "user_entered")
                                    .put("verification", "unverified")
                            )
                            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                            for (index in 0 until history.length()) {
                                val candidate = history.optJSONObject(index) ?: continue
                                if (candidate.optString("eventId") == eventId) {
                                    history.put(index, event)
                                    break
                                }
                            }
                            if (prefs.edit().putString("event_history", history.toString()).commit()) {
                                saved = "Guardian response manually recorded. Identity and message authenticity are not verified."
                                status = null
                            } else status = "Could not save the guardian response."
                        }
                    }
                },
                enabled = phone.isNotBlank() && reply.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saved == null) "Record guardian response" else "Update recorded response") }
            saved?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            status?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text(
                "This is a manual record only. SheSafe does not currently receive or authenticate incoming guardian SMS, and this entry is not proof that the named person sent the reply.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
