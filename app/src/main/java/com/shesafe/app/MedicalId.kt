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

internal object MedicalIdPolicy {
    fun normalize(profile: MedicalProfile): MedicalProfile = MedicalProfile(
        bloodGroup = profile.bloodGroup.trim().take(24),
        allergies = profile.allergies.trim().take(500),
        conditions = profile.conditions.trim().take(500),
        medications = profile.medications.trim().take(500),
        emergencyNote = profile.emergencyNote.trim().take(500)
    )
}

object MedicalIdStore {
    private const val PROFILE_KEY = "medical_profile"
    private const val INCLUDE_IN_SOS_KEY = "medical_id_include_in_sos"

    fun includeInSos(context: Context): Boolean =
        SecureStorage.preferences(context).getBoolean(INCLUDE_IN_SOS_KEY, false)

    fun setIncludeInSos(context: Context, enabled: Boolean) {
        SecureStorage.preferences(context).edit().putBoolean(INCLUDE_IN_SOS_KEY, enabled).apply()
    }

    fun load(context: Context): MedicalProfile {
        val raw = SecureStorage.preferences(context).getString(PROFILE_KEY, "{}") ?: "{}"
        return try {
            val o = JSONObject(raw)
            MedicalIdPolicy.normalize(
                MedicalProfile(
                    o.optString("bloodGroup"), o.optString("allergies"),
                    o.optString("conditions"), o.optString("medications"), o.optString("emergencyNote")
                )
            )
        } catch (_: Exception) { MedicalProfile() }
    }

    fun save(context: Context, profile: MedicalProfile) {
        val safe = MedicalIdPolicy.normalize(profile)
        val value = JSONObject()
            .put("bloodGroup", safe.bloodGroup)
            .put("allergies", safe.allergies)
            .put("conditions", safe.conditions)
            .put("medications", safe.medications)
            .put("emergencyNote", safe.emergencyNote)
        SecureStorage.preferences(context).edit().putString(PROFILE_KEY, value.toString()).apply()
    }
}
