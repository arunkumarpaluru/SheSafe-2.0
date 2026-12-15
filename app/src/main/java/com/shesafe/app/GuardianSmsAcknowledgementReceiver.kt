package com.shesafe.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONObject

/**
 * Accepts only an explicit SAFE <SOS event UUID> reply from a saved recipient.
 * The sender number is a routing signal, not cryptographic identity verification.
 * Message bodies are not retained. An incoming match never cancels SOS follow-up.
 */
class GuardianSmsAcknowledgementReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        // A Keystore initialization failure must not crash Android's SMS broadcast delivery.
        val prefs = runCatching { SecureStorage.preferences(context) }.getOrNull() ?: return
        if (!prefs.getBoolean(KEY_ENABLED, false)) return
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.RECEIVE_SMS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED) return

        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent).toList() }.getOrDefault(emptyList())
        if (messages.isEmpty()) return
        synchronized(GuardianAcknowledgementStorage.lock) {
        val history = runCatching { JSONArray(prefs.getString("event_history", "[]") ?: "[]") }.getOrNull() ?: return
        var changed = false
        // Android exposes multipart SMS as ordered PDU segments. Reassemble by
        // sender before parsing so a valid SAFE command split across segments
        // is not silently discarded. Sender matching remains a separate gate.
        messages.filter { !it.originatingAddress.isNullOrBlank() }
            .groupBy { it.originatingAddress!! }
            .forEach { (sender, segments) ->
            val eventId = GuardianSmsAcknowledgementPolicy.parseMultipartEventId(
                segments.map { it.messageBody ?: "" }
            ) ?: return@forEach
            for (index in 0 until history.length()) {
                val event = history.optJSONObject(index) ?: continue
                if (event.optString("eventId") != eventId) continue
                val contacts = event.optJSONArray("contacts") ?: JSONArray()
                val savedPhones = (0 until contacts.length()).map { contacts.optString(it) }
                if (!GuardianSmsAcknowledgementPolicy.isSavedRecipient(sender, savedPhones)) break
                val existing = event.optJSONObject("guardianAcknowledgement")
                if (!GuardianSmsAcknowledgementPolicy.shouldRecordIncoming(existing?.optString("source"))) break
                event.put("guardianAcknowledgement", JSONObject()
                    .put("phone", GuardianAcknowledgementPolicy.normalizePhone(sender))
                    .put("recordedAt", System.currentTimeMillis())
                    .put("source", "incoming_sms")
                    .put("replyStatus", "received")
                    .put("verification", "sender_number_match_unverified"))
                history.put(index, event)
                changed = true
                break
            }
        }
        // Deliberately do not cancel Smart SOS escalation here. An SMS sender
        // number match is not authenticated and cannot establish that help arrived.
        if (changed) prefs.edit().putString("event_history", history.toString()).commit()
        }
    }

    companion object {
        const val KEY_ENABLED = "guardian_sms_acknowledgements_enabled"
    }
}
