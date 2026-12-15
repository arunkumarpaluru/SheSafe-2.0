package com.shesafe.app

import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCompanionPolicyTest {
    @Test fun selectsPresetReplyForCommonTravelScenarios() {
        assertTrue(VoiceCompanionPolicy.responseFor("I am alone").contains("well-lit public place"))
        assertTrue(VoiceCompanionPolicy.responseFor("My taxi is late").contains("driver match your booking"))
        assertTrue(VoiceCompanionPolicy.responseFor("I arrived home").contains("glad you checked in"))
        assertTrue(VoiceCompanionPolicy.responseFor("Please call my guardian").contains("primary contact"))
        assertTrue(VoiceCompanionPolicy.responseFor("I feel unsafe").contains("staffed, well-lit place"))
        assertTrue(VoiceCompanionPolicy.responseFor("I am safe").contains("Thank you"))
    }

    @Test fun negativeSafetyStatementsNeverReceiveReassuringSafeReply() {
        listOf("I am not safe", "I don't feel safe", "I am in danger", "Someone is following me", "Help me")
            .forEach { phrase ->
                val response = VoiceCompanionPolicy.responseFor(phrase)
                assertTrue("Expected urgent guidance for: $phrase", response.contains("SOS button"))
                assertTrue("Expected safe-place guidance for: $phrase", response.contains("well-lit place"))
            }
    }

    @Test fun phraseBoundaryNegationIsRecognizedAsUrgent() {
        assertTrue(VoiceCompanionPolicy.responseFor("This is not safe").contains("SOS button"))
        assertTrue(VoiceCompanionPolicy.responseFor("I don't feel safe").contains("SOS button"))
        assertTrue(VoiceCompanionPolicy.responseFor("I dont feel safe").contains("SOS button"))
        assertTrue(VoiceCompanionPolicy.responseFor("I do not feel safe").contains("SOS button"))
    }


    @Test fun broaderNegativeSafetyPhrasesReceiveUrgentGuidance() {
        listOf(
            "I am not feeling safe",
            "I do not feel safe",
            "I don't feel okay",
            "I do not feel okay",
            "I am not comfortable here",
            "I feel threatened"
        ).forEach { phrase ->
            assertTrue("Expected urgent guidance for: $phrase", VoiceCompanionPolicy.responseFor(phrase).contains("SOS button"))
        }
    }

    @Test fun unknownTopicPromptsUserToChooseGuidance() {
        assertTrue(VoiceCompanionPolicy.responseFor("Something else").contains("Choose a check-in topic"))
    }

    @Test fun emergencyTopicDoesNotClaimToHaveStartedAnAlert() {
        assertTrue(VoiceCompanionPolicy.responseFor("I need help").contains("SOS button"))
    }
}
