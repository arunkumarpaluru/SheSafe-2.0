package com.shesafe.app

import android.content.Intent
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.nio.charset.StandardCharsets
import java.util.UUID

class WearSosListenerService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != SOS_PATH) return
        val eventId = WearSosMessagePolicy.acceptedEventId(
            payload = messageEvent.data,
            nowMillis = System.currentTimeMillis(),
            seenEventIds = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getStringSet(KEY_SEEN_EVENTS, emptySet())
                .orEmpty()
        ) ?: return

        // Persist replay protection before launching the emergency workflow.
        val preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        synchronized(WearSosListenerService::class.java) {
            val seen = preferences.getStringSet(KEY_SEEN_EVENTS, emptySet()).orEmpty().toMutableSet()
            if (eventId in seen) return
            seen.add(eventId)
            while (seen.size > MAX_SEEN_EVENTS) seen.remove(seen.first())
            if (!preferences.edit().putStringSet(KEY_SEEN_EVENTS, seen).commit()) return
        }

        val launch = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_SOS
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(launch) }
    }

    companion object {
        const val SOS_PATH = "/shesafe/sos"
        const val ACTION_TRIGGER_SOS = "com.shesafe.app.action.WEAR_SOS"
        private const val PREFS_NAME = "wear_sos_replay_protection"
        private const val KEY_SEEN_EVENTS = "seen_event_ids"
        private const val MAX_SEEN_EVENTS = 64
    }
}

/** Validates message shape, age and event identity; it does not authenticate a watch or its wearer. */
object WearSosMessagePolicy {
    private const val MAX_AGE_MILLIS = 120_000L
    private const val MAX_FUTURE_SKEW_MILLIS = 30_000L

    fun acceptedEventId(payload: ByteArray, nowMillis: Long, seenEventIds: Set<String>): String? {
        if (payload.isEmpty() || payload.size > 160 || nowMillis <= 0L) return null
        val message = runCatching { String(payload, StandardCharsets.UTF_8) }.getOrNull() ?: return null
        val parts = message.split('|')
        if (parts.size != 4 || parts[0] != "SHESAFE1" || parts[1] != "SOS") return null
        val eventId = parts[2]
        if (runCatching { UUID.fromString(eventId) }.isFailure) return null
        val timestamp = parts[3].toLongOrNull() ?: return null
        if (timestamp <= 0L || timestamp > nowMillis + MAX_FUTURE_SKEW_MILLIS) return null
        if (nowMillis - timestamp > MAX_AGE_MILLIS) return null
        if (eventId in seenEventIds) return null
        return eventId
    }

    fun packet(eventId: String, timestampMillis: Long): ByteArray {
        require(runCatching { UUID.fromString(eventId) }.isSuccess)
        require(timestampMillis > 0L)
        return "SHESAFE1|SOS|$eventId|$timestampMillis".toByteArray(StandardCharsets.UTF_8)
    }
}

/** Accessory firmware must implement this exact GATT profile; generic BLE devices are never sent SOS. */
object BluetoothSosProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("7b7e0001-7a2d-4f6b-9d3c-5a4e53484553")
    val SOS_CHARACTERISTIC_UUID: UUID = UUID.fromString("7b7e0002-7a2d-4f6b-9d3c-5a4e53484553")
    fun packet(eventId: String, timestampMillis: Long): ByteArray {
        require(eventId.matches(Regex("[0-9a-fA-F-]{16,64}")))
        require(timestampMillis > 0L)
        return "SHESAFE1|SOS|$eventId|$timestampMillis".toByteArray(StandardCharsets.UTF_8)
    }
}
