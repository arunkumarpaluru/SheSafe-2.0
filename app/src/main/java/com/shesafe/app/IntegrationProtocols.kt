package com.shesafe.app
import android.content.Intent
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.nio.charset.StandardCharsets
import java.util.UUID

class WearSosListenerService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != SOS_PATH) return
        val launch = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_SOS
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(launch) }
    }
    companion object {
        const val SOS_PATH = "/shesafe/sos"
        const val ACTION_TRIGGER_SOS = "com.shesafe.app.action.WEAR_SOS"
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
