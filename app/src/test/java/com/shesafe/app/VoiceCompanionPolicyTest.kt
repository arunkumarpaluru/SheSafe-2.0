package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCompanionPolicyTest {
    @Test fun recognizesEmergencyPhrasesIgnoringCaseAndWhitespace() {
        listOf("help", "HELP", " help me ", "I need help me now", "emergency", "This is an emergency")
            .forEach { assertEquals("Expected emergency phrase: $it", true, VoiceCompanionPolicy.isEmergencyPhrase(it)) }
    }

    @Test fun recognizesEmergencyPhrasesWithPunctuationAndRepeatedWhitespace() {
        listOf("HELP!", "Help me, please!", "  help   me!! ", "Emergency!!!", "I need help me, now.")
            .forEach { assertEquals("Expected emergency phrase: $it", true, VoiceCompanionPolicy.isEmergencyPhrase(it)) }
    }

    @Test fun requiresHelpAndEmergencyAsCompleteWords() {
        listOf("unhelp me", "helpme", "emergencying", "nonemergency")
            .forEach { assertEquals("Unexpected emergency phrase: $it", false, VoiceCompanionPolicy.isEmergencyPhrase(it)) }
    }

    @Test fun doesNotMatchEmergencyWordsInsideUnrelatedWords() {
        listOf("helpful", "helpfulness", "emergencies", "I am safe at home")
            .forEach { assertEquals("Unexpected emergency phrase: $it", false, VoiceCompanionPolicy.isEmergencyPhrase(it)) }
    }

    @Test fun doesNotTreatOrdinarySafetyCheckInAsEmergency() {
        listOf("I am safe", "I am alone", "I arrived home", "Please call my guardian")
            .forEach { assertEquals("Unexpected emergency phrase: $it", false, VoiceCompanionPolicy.isEmergencyPhrase(it)) }
    }

    @Test fun emergencyReplyIsStable() {
        assertEquals(
            "I heard your emergency request. I am starting your SheSafe emergency actions now.",
            VoiceCompanionPolicy.responseFor("HELP ME")
        )
    }

    @Test fun selectsPresetReplyForCommonTravelScenarios() {
        assertEquals(true, VoiceCompanionPolicy.responseFor("I am alone").contains("well-lit public place"))
        assertEquals(true, VoiceCompanionPolicy.responseFor("My taxi is late").contains("driver match your booking"))
        assertEquals(true, VoiceCompanionPolicy.responseFor("I arrived home").contains("glad you checked in"))
        assertEquals(true, VoiceCompanionPolicy.responseFor("Please call my guardian").contains("primary contact"))
        assertEquals(true, VoiceCompanionPolicy.responseFor("I feel unsafe").contains("staffed, well-lit place"))
        assertEquals(true, VoiceCompanionPolicy.responseFor("I am safe").contains("Thank you"))
    }

    @Test fun emergencyPhraseDetectionIsNotCaseOrWhitespaceSensitiveAcrossSentences() {
        listOf("HELP ME NOW", "please   HELP", "There is an EMERGENCY").forEach {
            assertTrue(it, VoiceCompanionPolicy.isEmergencyPhrase(it))
        }
    }

    @Test fun unknownPhraseUsesNeutralPrompt() {
        assertEquals(true, VoiceCompanionPolicy.responseFor("What is the weather?").startsWith("I am listening."))
    }
}
