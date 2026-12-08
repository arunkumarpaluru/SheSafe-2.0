package com.shesafe.app

import java.util.Locale

/** Pure phrase classification and preset replies used by the voice companion. */
object VoiceCompanionPolicy {
    private fun normalize(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun isEmergencyPhrase(input: String): Boolean {
        val text = normalize(input)
        val helpPhrase = Regex("(?<![\\p{L}\\p{N}])help(\\s+me)?(?![\\p{L}\\p{N}])")
        val emergencyWord = Regex("(?<![\\p{L}\\p{N}])emergency(?![\\p{L}\\p{N}])")
        return helpPhrase.containsMatchIn(text) || emergencyWord.containsMatchIn(text)
    }

    fun responseFor(input: String): String {
        val text = normalize(input)
        return when {
            isEmergencyPhrase(text) ->
                "I heard your emergency request. I am starting your SheSafe emergency actions now."
            text.contains("alone") ->
                "If you feel unsafe, move toward a well-lit public place or trusted staff. Would you like to contact your trusted people?"
            text.contains("taxi") || text.contains("cab") || text.contains("ride") ->
                "Check that the vehicle and driver match your booking. Share your trip details with someone you trust and keep your phone accessible."
            text.contains("home") || text.contains("arrived") ->
                "I am glad you checked in. If you have reached a safe place, you can end this safety session."
            text.contains("call") || text.contains("guardian") || text.contains("contact") ->
                "You can use the SOS button to message all saved contacts and call your primary contact."
            text.contains("unsafe") || text.contains("scared") || text.contains("follow") ->
                "Move toward people and a staffed, well-lit place if possible. If there is immediate danger, say Help me or press the SOS button."
            text.contains("safe") ->
                "Thank you for telling me. Stay aware of your surroundings and let a trusted person know when you arrive."
            else ->
                "I am listening. Tell me whether you are walking, travelling, waiting for transport, or feeling unsafe. Say Help me for emergency assistance."
        }
    }
}
