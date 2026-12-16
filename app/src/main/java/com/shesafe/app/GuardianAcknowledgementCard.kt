package com.shesafe.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/**
 * Supports one-time bearer-link acknowledgement plus a separate manual, unverified note.
 * A link response proves access to the private link, not legal identity or SIM ownership.
 */
@Composable
fun GuardianAcknowledgementCard(eventId: String) {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var phone by remember(eventId) { mutableStateOf("") }
    var reply by remember(eventId) { mutableStateOf("") }
    var status by remember(eventId) { mutableStateOf<String?>(null) }
    var saved by remember(eventId) { mutableStateOf<String?>(null) }
    var requestSessionId by remember(eventId) { mutableStateOf<String?>(null) }
    var requestLink by remember(eventId) { mutableStateOf<String?>(null) }
    var requestStatus by remember(eventId) { mutableStateOf("none") }
    var requestResponse by remember(eventId) { mutableStateOf<String?>(null) }
    var requestExpiry by remember(eventId) { mutableLongStateOf(0L) }
    var requestBusy by remember(eventId) { mutableStateOf(false) }

    fun findEvent(): JSONObject? {
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return null }
        for (index in 0 until history.length()) {
            val event = history.optJSONObject(index) ?: continue
            if (event.optString("eventId") == eventId) return event
        }
        return null
    }

    LaunchedEffect(eventId) {
        val currentEvent = findEvent()
        val request = currentEvent?.optJSONObject("guardianAcknowledgementRequest")
        if (request != null) {
            requestSessionId = request.optString("sessionId").takeIf { it.isNotBlank() }
            requestLink = request.optString("shareUrl").takeIf { it.isNotBlank() }
            requestStatus = request.optString("status", "pending")
            requestExpiry = request.optLong("expiresAt", 0L)
            requestResponse = request.optString("response").takeIf { it.isNotBlank() }
        }
        val ack = currentEvent?.optJSONObject("guardianAcknowledgement")
        if (ack != null) {
            phone = ack.optString("phone")
            reply = ack.optString("reply")
            saved = (if (ack.optString("source") == "guardian_link") "Guardian link response recorded on " else "Manual note recorded on ") + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ack.optLong("recordedAt", 0L)))
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Guardian response", style = MaterialTheme.typography.titleMedium)
            Text(
                "Request a one-time acknowledgement from a saved contact, or record a separate manual note.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.take(24); status = null },
                label = { Text("Guardian phone number (saved SOS contact)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("One-time guardian acknowledgement", style = MaterialTheme.typography.titleSmall)
            Text("Create a private link for a saved contact. The link expires after 12 hours and can be used once. This confirms link possession, not personal identity or phone ownership.", style = MaterialTheme.typography.bodySmall)
            if (requestSessionId.isNullOrBlank()) {
                Button(
                    onClick = {
                        val event = findEvent()
                        val allowedPhones = event?.optJSONArray("contacts") ?: JSONArray()
                        val normalized = GuardianAcknowledgementPolicy.normalizePhone(phone)
                        val savedPhones = (0 until allowedPhones.length()).map { allowedPhones.optString(it) }
                        if (event == null) status = "This event is no longer in local history."
                        else if (!GuardianAcknowledgementPolicy.isEventRecipient(phone, savedPhones)) status = "Enter a phone number saved for this SOS event."
                        else {
                            requestBusy = true
                            FirebaseGuardianAcknowledgement.create(context, eventId, normalized) { result ->
                                requestBusy = false
                                result.onSuccess { request ->
                                    val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                                    var updated = false
                                    for (index in 0 until history.length()) {
                                        val candidate = history.optJSONObject(index) ?: continue
                                        if (candidate.optString("eventId") == eventId) {
                                            candidate.put("guardianAcknowledgementRequest", JSONObject()
                                                .put("sessionId", request.sessionId)
                                                .put("shareUrl", request.shareUrl)
                                                .put("phone", normalized)
                                                .put("createdAt", System.currentTimeMillis())
                                                .put("expiresAt", request.expiresAtMillis)
                                                .put("status", "pending"))
                                            history.put(index, candidate)
                                            updated = true
                                            break
                                        }
                                    }
                                    if (updated && prefs.edit().putString("event_history", history.toString()).commit()) {
                                        requestSessionId = request.sessionId
                                        requestLink = request.shareUrl
                                        requestExpiry = request.expiresAtMillis
                                        requestStatus = "pending"
                                        requestResponse = null
                                        status = "One-time acknowledgement link created. Send it to the selected guardian."
                                    } else status = "Could not save the acknowledgement request locally."
                                }.onFailure { status = "Could not create acknowledgement link: " + (it.message ?: "Firebase unavailable") }
                            }
                        }
                    },
                    enabled = phone.isNotBlank() && !requestBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (requestBusy) "Creating link…" else "Create guardian acknowledgement link") }
            } else {
                Text("Link status: " + requestStatus.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium)
                requestResponse?.let { Text("Guardian response: " + it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                if (requestExpiry > 0L) Text("Link expires: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(requestExpiry)), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = {
                        val eventRequest = findEvent()?.optJSONObject("guardianAcknowledgementRequest")
                        val recipient = eventRequest?.optString("phone").orEmpty()
                        val link = requestLink
                        if (recipient.isBlank() || link.isNullOrBlank()) status = "The saved recipient or acknowledgement link is unavailable."
                        else {
                            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(recipient)))
                                .putExtra("sms_body", "Please acknowledge this SheSafe emergency alert: " + link)
                            runCatching { context.startActivity(intent); status = "SMS composer opened. Verify the recipient and send the one-time link." }
                                .onFailure { status = "Could not open SMS composer." }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !requestLink.isNullOrBlank()
                ) { Text("Review acknowledgement SMS") }
                OutlinedButton(
                    onClick = {
                        val id = requestSessionId
                        if (id.isNullOrBlank()) status = "No acknowledgement request is saved."
                        else {
                            requestBusy = true
                            FirebaseGuardianAcknowledgement.getStatus(context, id) { result ->
                                requestBusy = false
                                result.onSuccess { remote ->
                                    requestStatus = remote.status
                                    requestResponse = remote.response
                                    requestExpiry = remote.expiresAtMillis
                                    val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                                    for (index in 0 until history.length()) {
                                        val candidate = history.optJSONObject(index) ?: continue
                                        if (candidate.optString("eventId") == eventId) {
                                            val req = candidate.optJSONObject("guardianAcknowledgementRequest") ?: JSONObject()
                                            req.put("status", remote.status).put("response", remote.response ?: JSONObject.NULL)
                                            candidate.put("guardianAcknowledgementRequest", req)
                                            if (remote.status == "acknowledged") {
                                                candidate.put("guardianAcknowledgement", JSONObject()
                                                    .put("phone", req.optString("phone"))
                                                    .put("reply", remote.response ?: "Acknowledged")
                                                    .put("recordedAt", remote.acknowledgedAtMillis ?: System.currentTimeMillis())
                                                    .put("source", "guardian_link")
                                                    .put("verification", "link_possession"))
                                            }
                                            history.put(index, candidate)
                                            break
                                        }
                                    }
                                    if (!prefs.edit().putString("event_history", history.toString()).commit()) status = "Status refreshed, but local history could not be updated."
                                    else status = if (remote.status == "acknowledged") "Guardian link response received. The response proves link possession, not personal identity." else "Acknowledgement status refreshed."
                                }.onFailure { status = "Could not refresh acknowledgement: " + (it.message ?: "network unavailable") }
                            }
                        }
                    },
                    enabled = !requestBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (requestBusy) "Checking…" else "Refresh acknowledgement status") }
            }
            Text("Manual note (unverified)", style = MaterialTheme.typography.titleSmall)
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
            ) { Text(if (saved == null) "Save manual response note" else "Update manual response note") }
            saved?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Manual notes are unverified. A link acknowledgement confirms access to the private one-time link, not the person's identity or SIM.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
