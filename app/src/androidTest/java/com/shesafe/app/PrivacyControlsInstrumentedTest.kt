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
    @Test
    fun retiredFeatureDataIsPurgedDuringUpgrade() {
        val prefs = SecureStorage.preferences(context)
        prefs.edit()
            .putBoolean("journey_active", true)
            .putString("journey_destination", "Old destination")
            .putLong("journey_eta", 123456L)
            .putBoolean("journey_guardian_prompt_enabled", true)
            .putString("location_session_points", "[{\"latitude\":1.0}]")
            .putLong("location_session_last_fix", 123456L)
            .putBoolean("location_session_active", true)
            .putString("offline_emergency_resources", "[{}]")
            .putString("offline_emergency_number", "112")
            .commit()
        context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE)
            .edit().putString("destination", "Old destination").commit()
        context.getSharedPreferences("voice_companion", Context.MODE_PRIVATE)
            .edit().putString("language", "hi-IN").commit()

        PrivacyControls.removeRetiredFeatureData(context)

        assertFalse(prefs.contains("journey_active"))
        assertFalse(prefs.contains("journey_destination"))
        assertFalse(prefs.contains("journey_eta"))
        assertFalse(prefs.contains("journey_guardian_prompt_enabled"))
        assertFalse(prefs.contains("location_session_points"))
        assertFalse(prefs.contains("location_session_last_fix"))
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertFalse(prefs.contains("offline_emergency_resources"))
        assertFalse(prefs.contains("offline_emergency_number"))
        assertTrue(context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE).all.isEmpty())
        assertTrue(context.getSharedPreferences("voice_companion", Context.MODE_PRIVATE).all.isEmpty())
    }

}
