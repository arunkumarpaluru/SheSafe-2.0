package com.shesafe.app

import java.util.Locale

/** Preset, user-selected safety check-in topics and replies. No speech recognition is used. */
object VoiceCompanionPolicy {
    private fun normalize(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\bdon t\\b"), "dont")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun responseFor(input: String): String {
        val text = normalize(input)
        return when {
            text.startsWith("not safe") || text.contains(" not safe") ||
                text.contains("dont feel safe") ||
                text.contains("do not feel safe") ||
                text.contains("not feeling safe") ||
                text.contains("not feel safe") ||
                text.contains("dont feel okay") ||
                text.contains("do not feel okay") ||
                text.contains("not okay") ||
                text.contains("not ok") ||
                text.contains("not comfortable") ||
                text.contains("threatened") ||
                text.contains("in danger") ||
                text.contains("being followed") || text.contains("help me") ->
                "Move toward people and a staffed, well-lit place if possible. If there is immediate danger, use the SOS button."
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
