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

object MedicalProfilePolicy {
    private val preservedJoinerCodePoints = setOf(0x200C, 0x200D)

    private fun truncateCodePoints(value: String, limit: Int): String {
        val codePoints = value.codePoints().limit(limit.toLong()).toArray()
        return String(codePoints, 0, codePoints.size)
    }

    private fun clean(value: String, limit: Int): String {
        val sanitized = buildString {
            value.codePoints().forEach { codePoint ->
                when {
                    Character.getType(codePoint) == Character.FORMAT.toInt() &&
                        codePoint !in preservedJoinerCodePoints -> Unit
                    Character.isISOControl(codePoint) && codePoint != '\n'.code && codePoint != '\t'.code -> append(' ')
                    else -> appendCodePoint(codePoint)
                }
            }
        }
        return truncateCodePoints(
            sanitized.replace(Regex("[ \\t]*\\n[ \\t]*"), "\\n").trim(),
            limit
        )
    }

    fun sanitize(profile: MedicalProfile): MedicalProfile = MedicalProfile(
        bloodGroup = clean(profile.bloodGroup, 24),
        allergies = clean(profile.allergies, 500),
        conditions = clean(profile.conditions, 500),
        medications = clean(profile.medications, 500),
        emergencyNote = clean(profile.emergencyNote, 500)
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
            MedicalProfilePolicy.sanitize(
                MedicalProfile(
                    o.optString("bloodGroup"), o.optString("allergies"),
                    o.optString("conditions"), o.optString("medications"), o.optString("emergencyNote")
                )
            )
        } catch (_: Exception) { MedicalProfile() }
    }
    fun save(context: Context, profile: MedicalProfile) {
        val safe = MedicalProfilePolicy.sanitize(profile)
        val value = JSONObject()
            .put("bloodGroup", safe.bloodGroup)
            .put("allergies", safe.allergies)
            .put("conditions", safe.conditions)
            .put("medications", safe.medications)
            .put("emergencyNote", safe.emergencyNote)
        SecureStorage.preferences(context).edit().putString(PROFILE_KEY, value.toString()).apply()
    }
}
