package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCompanionPolicyTest {
    @Test fun mapsPresetTopicsToLocalizedResources() {
        assertEquals(R.string.voice_response_alone, VoiceCompanionPolicy.responseResourceFor("I am alone"))
        assertEquals(R.string.voice_response_ride, VoiceCompanionPolicy.responseResourceFor("My taxi ride"))
        assertEquals(R.string.voice_response_home, VoiceCompanionPolicy.responseResourceFor("I arrived home"))
        assertEquals(R.string.voice_response_contact, VoiceCompanionPolicy.responseResourceFor("Please call my guardian"))
        assertEquals(R.string.voice_response_unsafe, VoiceCompanionPolicy.responseResourceFor("I feel unsafe"))
        assertEquals(R.string.voice_response_safe, VoiceCompanionPolicy.responseResourceFor("I am safe"))
        assertEquals(R.string.voice_response_default, VoiceCompanionPolicy.responseResourceFor("other"))
    }
}
