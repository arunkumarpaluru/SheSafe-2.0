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
import androidx.compose.ui.res.stringResource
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
            phone = request.optString("phone").ifBlank { phone }
            requestLink = request.optString("shareUrl").takeIf { it.isNotBlank() }
            requestStatus = request.optString("status", "pending")
            requestExpiry = request.optLong("expiresAt", 0L)
            requestResponse = request.optString("response").takeIf { it.isNotBlank() && it != "null" }
        }
        val ack = currentEvent?.optJSONObject("guardianAcknowledgement")
        if (ack != null) {
            phone = ack.optString("phone")
            reply = ack.optString("reply")
            saved = if (ack.optString("source") == "guardian_link") context.getString(R.string.guardian_link_saved_date, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ack.optLong("recordedAt", 0L)))) else context.getString(R.string.guardian_manual_saved_date, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ack.optLong("recordedAt", 0L))))
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.guardian_response_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.guardian_response_intro),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.take(24); status = null },
                label = { Text(stringResource(R.string.guardian_phone_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.guardian_link_section), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.guardian_link_explanation), style = MaterialTheme.typography.bodySmall)
            val localizedRequestStatus = when (requestStatus) {
                "pending" -> stringResource(R.string.guardian_status_pending)
                "acknowledged" -> stringResource(R.string.guardian_status_acknowledged)
                "expired" -> stringResource(R.string.guardian_status_expired)
                else -> stringResource(R.string.guardian_status_unknown)
            }
            if (requestSessionId.isNullOrBlank()) {
                Button(
                    onClick = {
                        val event = findEvent()
                        val allowedPhones = event?.optJSONArray("contacts") ?: JSONArray()
                        val normalized = GuardianAcknowledgementPolicy.normalizePhone(phone)
                        val savedPhones = (0 until allowedPhones.length()).map { allowedPhones.optString(it) }
                        if (event == null) status = context.getString(R.string.guardian_event_missing)
                        else if (!GuardianAcknowledgementPolicy.isEventRecipient(phone, savedPhones)) status = context.getString(R.string.guardian_phone_not_saved)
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
                                        status = context.getString(R.string.guardian_link_created_message)
                                    } else status = context.getString(R.string.guardian_request_save_failed)
                                }.onFailure { status = context.getString(R.string.guardian_link_create_failed) }
                            }
                        }
                    },
                    enabled = phone.isNotBlank() && !requestBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (requestBusy) stringResource(R.string.guardian_busy_creating) else stringResource(R.string.guardian_create_link)) }
            } else {
                Text(stringResource(R.string.guardian_link_status, localizedRequestStatus), style = MaterialTheme.typography.bodyMedium)
                requestResponse?.let { Text(stringResource(R.string.guardian_response_label, it), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                if (requestExpiry > 0L) Text(stringResource(R.string.guardian_link_expiry, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(requestExpiry))), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = {
                        val eventRequest = findEvent()?.optJSONObject("guardianAcknowledgementRequest")
                        val recipient = eventRequest?.optString("phone").orEmpty()
                        val link = requestLink
                        if (recipient.isBlank() || link.isNullOrBlank()) status = context.getString(R.string.guardian_link_unavailable)
                        else {
                            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(recipient)))
                                .putExtra("sms_body", "Please acknowledge this SheSafe emergency alert: " + link)
                            runCatching { context.startActivity(intent); status = context.getString(R.string.guardian_sms_opened) }
                                .onFailure { status = context.getString(R.string.guardian_sms_open_failed) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !requestLink.isNullOrBlank()
                ) { Text(stringResource(R.string.guardian_review_sms)) }
                OutlinedButton(
                    onClick = {
                        val id = requestSessionId
                        if (id.isNullOrBlank()) status = context.getString(R.string.guardian_request_missing)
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
                                    if (!prefs.edit().putString("event_history", history.toString()).commit()) status = context.getString(R.string.guardian_history_update_failed)
                                    else status = if (remote.status == "acknowledged") context.getString(R.string.guardian_ack_link_received) else context.getString(R.string.guardian_status_refreshed)
                                }.onFailure { status = context.getString(R.string.guardian_refresh_failed) }
                            }
                        }
                    },
                    enabled = !requestBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (requestBusy) stringResource(R.string.guardian_busy_checking) else stringResource(R.string.guardian_refresh_status)) }
                if (requestStatus == "acknowledged" || requestStatus == "expired") {
                    OutlinedButton(
                        onClick = {
                            val oldSessionId = requestSessionId
                            if (!oldSessionId.isNullOrBlank()) {
                                val revoke = androidx.work.OneTimeWorkRequestBuilder<GuardianAcknowledgementRevocationWorker>()
                                    .setInputData(androidx.work.Data.Builder()
                                        .putString(GuardianAcknowledgementRevocationWorker.KEY_SESSION_ID, oldSessionId)
                                        .build())
                                    .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                                    .build()
                                androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                                    GuardianAcknowledgementRevocationWorker.workName(oldSessionId),
                                    androidx.work.ExistingWorkPolicy.KEEP,
                                    revoke
                                )
                            }
                            requestSessionId = null
                            requestLink = null
                            requestStatus = "none"
                            requestResponse = null
                            requestExpiry = 0L
                            status = context.getString(R.string.guardian_create_another_message)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.guardian_create_another)) }
                }
            }
            Text(stringResource(R.string.guardian_manual_note), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = reply,
                onValueChange = { reply = it.take(500); status = null },
                label = { Text(stringResource(R.string.guardian_manual_reply_label)) },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val event = findEvent()
                    val allowedPhones = event?.optJSONArray("contacts") ?: JSONArray()
                    val normalized = GuardianAcknowledgementPolicy.normalizePhone(phone)
                    val savedPhones = (0 until allowedPhones.length()).map { allowedPhones.optString(it) }
                    when {
                        event == null -> status = context.getString(R.string.guardian_event_missing)
                        !GuardianAcknowledgementPolicy.isEventRecipient(phone, savedPhones) -> status = context.getString(R.string.guardian_phone_not_saved)
                        !GuardianAcknowledgementPolicy.isValidReply(phone, reply, savedPhones) -> status = context.getString(R.string.guardian_reply_length_invalid)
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
                                saved = context.getString(R.string.guardian_manual_saved_message)
                                status = null
                            } else status = context.getString(R.string.guardian_response_save_failed)
                        }
                    }
                },
                enabled = phone.isNotBlank() && reply.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saved == null) stringResource(R.string.guardian_manual_save) else stringResource(R.string.guardian_manual_update)) }
            saved?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text(
                stringResource(R.string.guardian_link_disclaimer),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
