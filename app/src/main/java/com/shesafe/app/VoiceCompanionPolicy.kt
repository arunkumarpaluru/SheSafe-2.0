package com.shesafe.app

import java.util.Locale

/** Preset, user-selected safety check-in topics and replies. No speech recognition is used. */
object VoiceCompanionPolicy {
    private fun normalize(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun responseResourceFor(input: String): Int {
        val text = normalize(input)
        return when {
            text.contains("alone") -> R.string.voice_response_alone
            text.contains("taxi") || text.contains("cab") || text.contains("ride") -> R.string.voice_response_ride
            text.contains("home") || text.contains("arrived") -> R.string.voice_response_home
            text.contains("call") || text.contains("guardian") || text.contains("contact") -> R.string.voice_response_contact
            text.contains("unsafe") || text.contains("scared") || text.contains("follow") -> R.string.voice_response_unsafe
            text.contains("safe") -> R.string.voice_response_safe
            else -> R.string.voice_response_default
        }
    }

    fun responseFor(input: String): String {
        val text = normalize(input)
        return when {
            text.contains("alone") ->
                "If you feel unsafe, move toward a well-lit public place or trusted staff. Would you like to contact your trusted people?"
            text.contains("taxi") || text.contains("cab") || text.contains("ride") ->
                "Check that the vehicle and driver match your booking. Share your trip details with someone you trust and keep your phone accessible."
            text.contains("home") || text.contains("arrived") ->
                "I am glad you checked in. If you have reached a safe place, you can end this safety session."
            text.contains("call") || text.contains("guardian") || text.contains("contact") ->
                "You can use the SOS button to message all saved contacts and call your primary contact."
            text.contains("unsafe") || text.contains("scared") || text.contains("follow") ->
                "Move toward people and a staffed, well-lit place if possible. If there is immediate danger, use the SOS button."
            text.contains("safe") ->
                "Thank you for telling me. Stay aware of your surroundings and let a trusted person know when you arrive."
            else ->
                "Choose a check-in topic above. If you need immediate help, use the SOS button."
        }
    }
}
