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

    @Test fun negatedSafeStatementsReceiveSafetyGuidance() {
        assertTrue(VoiceCompanionPolicy.responseFor("I am not safe").contains("staffed, well-lit place"))
        assertTrue(VoiceCompanionPolicy.responseFor("I don't feel safe").contains("staffed, well-lit place"))
    }

    @Test fun urgentSafetyLanguageTakesPriorityOverTravelTopics() {
        assertTrue(VoiceCompanionPolicy.responseFor("I feel unsafe at home").contains("staffed, well-lit place"))
        assertTrue(VoiceCompanionPolicy.responseFor("I am scared in a taxi").contains("staffed, well-lit place"))
    }

    @Test fun unknownTopicPromptsUserToChooseGuidance() {
        assertTrue(VoiceCompanionPolicy.responseFor("Something else").contains("Choose a check-in topic"))
    }

    @Test fun emergencyTopicDoesNotClaimToHaveStartedAnAlert() {
        assertTrue(VoiceCompanionPolicy.responseFor("I need help").contains("SOS button"))
    }
}
