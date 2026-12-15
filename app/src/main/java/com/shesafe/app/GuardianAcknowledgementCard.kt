package com.shesafe.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/**
 * Lets the user manually record a guardian reply or view an opt-in incoming SMS match.
 * Neither path cryptographically authenticates the sender or verifies personal safety.
 */
@Composable
fun GuardianAcknowledgementCard(eventId: String) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var phone by remember(eventId) { mutableStateOf("") }
    var reply by remember(eventId) { mutableStateOf("") }
    var status by remember(eventId) { mutableStateOf<String?>(null) }
    var saved by remember(eventId) { mutableStateOf<String?>(null) }

    fun findEvent(): JSONObject? = synchronized(EmergencyEventHistoryStorage.lock) {
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return@synchronized null }
        for (index in 0 until history.length()) {
            val event = history.optJSONObject(index) ?: continue
            if (event.optString("eventId") == eventId) return@synchronized event
        }
        null
    }

    fun refreshSavedAcknowledgement() {
        val ack = findEvent()?.optJSONObject("guardianAcknowledgement")
        if (ack == null) {
            saved = null
            return
        }
        phone = ack.optString("phone")
        reply = ack.optString("reply")
        val recordedAt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(ack.optLong("recordedAt", 0L)))
        saved = if (ack.optString("source") == "incoming_sms") {
            "SMS reply received on $recordedAt. Sender number matched a saved contact; identity is not verified."
        } else {
            "Manually recorded on $recordedAt. Identity and message authenticity are not verified."
        }
    }

    LaunchedEffect(eventId) { refreshSavedAcknowledgement() }

    // A receiver may save an SMS while this screen is stopped. Refresh when the
    // activity returns so the event history card reflects the encrypted store.
    DisposableEffect(lifecycle, eventId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshSavedAcknowledgement()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Guardian response", style = MaterialTheme.typography.titleMedium)
            Text(
                "A guardian can reply by SMS with exactly: SAFE $eventId. If incoming SMS matching is enabled in Profile & settings, a matching reply is recorded automatically. You can also record a reply manually.",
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
                    synchronized(EmergencyEventHistoryStorage.lock) {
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
                            val history = try {
                                JSONArray(prefs.getString("event_history", "[]") ?: "[]")
                            } catch (_: Exception) {
                                status = "Could not read local event history. No changes were saved."
                                null
                            }
                            if (history != null) {
                                var eventIndex = -1
                                for (index in 0 until history.length()) {
                                    val candidate = history.optJSONObject(index) ?: continue
                                    if (candidate.optString("eventId") == eventId) {
                                        eventIndex = index
                                        break
                                    }
                                }
                                when {
                                    eventIndex < 0 -> status = "This event is no longer in local history."
                                    else -> {
                                        history.put(eventIndex, event)
                                        if (prefs.edit().putString("event_history", history.toString()).commit()) {
                                            SmartSosEscalation.cancelForAcknowledgement(context, eventId)
                                            saved = "Guardian response manually recorded. Identity and message authenticity are not verified."
                                            status = null
                                        } else status = "Could not save the guardian response."
                                    }
                                }
                            }
                        }
                    }
                    }
                },
                enabled = phone.isNotBlank() && reply.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saved == null) "Record guardian response" else "Update recorded response") }
            saved?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text(
                "SMS sender numbers can be spoofed. An incoming reply is only matched to the event ID and a saved contact number; it is not authenticated proof of identity or personal safety.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
