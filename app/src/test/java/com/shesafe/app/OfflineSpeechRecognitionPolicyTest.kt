package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechRecognitionPolicyTest {
    @Test fun requiresAndroid31OrNewer() {
        assertFalse(OfflineSpeechRecognitionPolicy.isApiSupported(30))
        assertTrue(OfflineSpeechRecognitionPolicy.isApiSupported(31))
        assertTrue(OfflineSpeechRecognitionPolicy.isApiSupported(35))
    }

    @Test fun requiresPermissionAndAnOnDeviceRecognizer() {
        assertFalse(OfflineSpeechRecognitionPolicy.canStart(35, false, true))
        assertFalse(OfflineSpeechRecognitionPolicy.canStart(35, true, false))
        assertFalse(OfflineSpeechRecognitionPolicy.canStart(30, true, true))
        assertTrue(OfflineSpeechRecognitionPolicy.canStart(35, true, true))
    }
}
