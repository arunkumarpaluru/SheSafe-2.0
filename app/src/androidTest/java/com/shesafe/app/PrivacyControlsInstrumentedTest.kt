package com.shesafe.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivacyControlsInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun clearAllPersonalDataRemovesPinCredentialsAndLocalSafetyRecords() {
        val prefs = SecureStorage.preferences(context)
        prefs.edit()
            .putString("contacts", "[]")
            .putString("event_history", "[]")
            .putString("emergency_pin_salt", "normal-salt")
            .putString("emergency_pin_hash", "normal-hash")
            .putString("duress_pin_salt", "duress-salt")
            .putString("duress_pin_hash", "duress-hash")
            .putInt("pin_failed_attempts", 5)
            .putLong("pin_locked_until", 123456L)
            .putInt("evidence_retention_limit", 25)
            .putString("offline_emergency_resources", "[{\"id\":\"test\"}]")
            .putBoolean("location_session_active", true)
            .putBoolean(SmartSosEscalation.KEY_ENABLED, true)
            .putString("location_session_points", "[]")
            .commit()
        context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
            .edit().putString("medical_name", "Test Person").commit()
        context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE)
            .edit().putString("destination", "Test Destination").commit()
        assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(1, 2, 3, 4)))

        assertTrue(PrivacyControls.clearAllPersonalData(context))

        listOf(
            "contacts", "event_history",
            "emergency_pin_salt", "emergency_pin_hash",
            "duress_pin_salt", "duress_pin_hash",
            "pin_failed_attempts", "pin_locked_until",
            "evidence_retention_limit", "offline_emergency_resources",
            "location_session_points", "location_session_last_fix"
        ).forEach { key -> assertFalse("Expected $key to be cleared", prefs.contains(key)) }
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertFalse(prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false))
        assertTrue(EvidenceVault.list(context).isEmpty())
        assertTrue(context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE).all.isEmpty())
        assertTrue(context.getSharedPreferences("safe_journey", Context.MODE_PRIVATE).all.isEmpty())
    }
    @Test
    fun clearAllPersonalDataRemovesJourneyAndLocationSessionMetadata() {
        val prefs = SecureStorage.preferences(context)
        prefs.edit()
            .putBoolean("journey_active", true)
            .putString("journey_destination", "Private destination")
            .putLong("journey_eta", 987654L)
            .putBoolean("journey_guardian_prompt_enabled", true)
            .putInt("history_retention_limit", 50)
            .putInt("location_session_retention", 100)
            .putLong("location_session_last_fix", 123456L)
            .putString("location_session_points", "[{\"latitude\":1}]")
            .putBoolean("location_session_active", true)
            .commit()

        assertTrue(PrivacyControls.clearAllPersonalData(context))

        listOf(
            "journey_active", "journey_destination", "journey_eta",
            "journey_guardian_prompt_enabled", "history_retention_limit",
            "location_session_retention", "location_session_last_fix",
            "location_session_points"
        ).forEach { key -> assertFalse("Expected $key to be cleared", prefs.contains(key)) }
        assertFalse(prefs.getBoolean("location_session_active", false))
    }

}
