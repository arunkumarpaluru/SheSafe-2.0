package com.shesafe.app

import android.content.Context
import org.json.JSONObject

data class MedicalProfile(
    val bloodGroup: String = "",
    val allergies: String = "",
    val conditions: String = "",
    val medications: String = "",
    val emergencyNote: String = ""
)

object MedicalIdStore {
    private const val PROFILE_KEY = "medical_profile"
    private const val LEGACY_PREFERENCES = "medical_id_local"
    private const val LEGACY_PROFILE_KEY = "profile"

    fun load(context: Context): MedicalProfile {
        val preferences = SecureStorage.preferences(context)
        migrateLegacyProfile(context, preferences)
        val raw = preferences.getString(PROFILE_KEY, "{}") ?: "{}"
        return try {
            val o = JSONObject(raw)
            MedicalProfile(
                o.optString("bloodGroup"), o.optString("allergies"),
                o.optString("conditions"), o.optString("medications"), o.optString("emergencyNote")
            )
        } catch (_: Exception) { MedicalProfile() }
    }

    private fun migrateLegacyProfile(
        context: Context,
        encryptedPreferences: android.content.SharedPreferences
    ) {
        val legacy = context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
        if (!legacy.contains(LEGACY_PROFILE_KEY)) return

        // Preserve the encrypted value if migration has already happened or a newer
        // profile was saved. Remove the old copy only after the encrypted state is durable.
        val legacyRaw = legacy.getString(LEGACY_PROFILE_KEY, null) ?: return
        if (!encryptedPreferences.contains(PROFILE_KEY)) {
            val copied = encryptedPreferences.edit().putString(PROFILE_KEY, legacyRaw).commit()
            if (!copied) return
        }
        legacy.edit().remove(LEGACY_PROFILE_KEY).commit()
    }

    fun save(context: Context, profile: MedicalProfile) {
        val value = JSONObject()
            .put("bloodGroup", profile.bloodGroup.take(24))
            .put("allergies", profile.allergies.take(500))
            .put("conditions", profile.conditions.take(500))
            .put("medications", profile.medications.take(500))
            .put("emergencyNote", profile.emergencyNote.take(500))
        SecureStorage.preferences(context).edit().putString(PROFILE_KEY, value.toString()).apply()
    }
}
