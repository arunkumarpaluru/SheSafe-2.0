package com.shesafe.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedicalIdInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun resetStores() {
        SecureStorage.preferences(context).edit().remove("medical_profile").commit()
        context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun legacyMedicalProfileMigratesToEncryptedStorageAndIsRemoved() {
        resetStores()
        val legacyJson = """{"bloodGroup":"O+","allergies":"Peanuts","conditions":"Asthma","medications":"Inhaler","emergencyNote":"Call family"}"""
        context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
            .edit().putString("profile", legacyJson).commit()

        val profile = MedicalIdStore.load(context)

        assertEquals("O+", profile.bloodGroup)
        assertEquals("Peanuts", profile.allergies)
        assertEquals("Asthma", profile.conditions)
        assertEquals("Inhaler", profile.medications)
        assertEquals("Call family", profile.emergencyNote)
        assertEquals(
            legacyJson,
            SecureStorage.preferences(context).getString("medical_profile", null)
        )
        assertFalse(
            context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
                .contains("profile")
        )
        resetStores()
    }

    @Test
    fun existingEncryptedMedicalProfileTakesPrecedenceOverLegacyCopy() {
        resetStores()
        val encryptedJson = """{"bloodGroup":"A+","allergies":"None","conditions":"","medications":"","emergencyNote":"Updated"}"""
        val legacyJson = """{"bloodGroup":"O-","allergies":"Old value"}"""
        SecureStorage.preferences(context).edit()
            .putString("medical_profile", encryptedJson).commit()
        context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
            .edit().putString("profile", legacyJson).commit()

        val profile = MedicalIdStore.load(context)

        assertEquals("A+", profile.bloodGroup)
        assertEquals("Updated", profile.emergencyNote)
        assertEquals(
            encryptedJson,
            SecureStorage.preferences(context).getString("medical_profile", null)
        )
        assertFalse(
            context.getSharedPreferences("medical_id_local", Context.MODE_PRIVATE)
                .contains("profile")
        )
        resetStores()
    }
}
