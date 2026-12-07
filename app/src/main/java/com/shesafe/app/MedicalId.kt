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
    private const val PREFS = "medical_id_local"
    fun load(context: Context): MedicalProfile {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("profile", "{}") ?: "{}"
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
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("profile", value.toString()).apply()
    }
}
