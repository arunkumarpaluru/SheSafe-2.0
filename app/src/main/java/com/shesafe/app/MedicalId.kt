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
            MedicalProfile(
                o.optString("bloodGroup"), o.optString("allergies"),
                o.optString("conditions"), o.optString("medications"), o.optString("emergencyNote")
            )
        } catch (_: Exception) { MedicalProfile() }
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
