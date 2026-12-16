package com.shesafe.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PrivacyControlsInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun clearAllPersonalDataRemovesEncryptedRecordsLegacyStoresAndEvidence() {
        val prefs = SecureStorage.preferences(context)
        prefs.edit()
            .putString("contacts", "[]")
            .putString("event_history", "[]")
            .putString("medical_profile", "{\"name\":\"Test\"}")
            .putBoolean("journey_active", true)
            .putString("journey_destination", "Private destination")
            .putLong("journey_eta", 123456L)
            .putBoolean("location_session_active", true)
            .putString("location_session_points", "[{\"latitude\":1.0}]")
            .putLong("location_session_last_fix", 123456L)
            .putString("offline_emergency_resources", "[{\"name\":\"Private entry\"}]")
            .commit()

        context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
            .edit().putString("medical_name", "Test Person").commit()
        context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE)
            .edit().putString("destination", "Private destination").commit()

        assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(1, 2, 3, 4)))
        val interruptedAudio = File(context.cacheDir, "evidence_audio_interrupted.m4a")
        interruptedAudio.writeBytes(byteArrayOf(5, 6, 7))

        assertTrue(PrivacyControls.clearAllPersonalData(context))

        listOf(
            "contacts", "event_history", "medical_profile", "journey_active",
            "journey_destination", "journey_eta", "location_session_points",
            "location_session_last_fix", "offline_emergency_resources"
        ).forEach { key ->
            assertFalse("Expected $key to be cleared", prefs.contains(key))
        }
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertTrue(EvidenceVault.list(context).isEmpty())
        assertFalse(interruptedAudio.exists())
        assertTrue(context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE).all.isEmpty())
        assertTrue(context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE).all.isEmpty())
    }
}
