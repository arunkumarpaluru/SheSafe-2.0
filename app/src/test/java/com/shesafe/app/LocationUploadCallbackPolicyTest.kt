package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationUploadCallbackPolicyTest {
    private val sessionA = "550e8400-e29b-41d4-a716-446655440000"
    private val sessionB = "550e8400-e29b-41d4-a716-446655440001"

    @Test fun acceptsCallbackForCurrentSession() {
        assertTrue(LocationUploadCallbackPolicy.isCurrentSession(sessionA, sessionA))
    }

    @Test fun rejectsLateCallbackForReplacedSession() {
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession(sessionB, sessionA))
    }

    @Test fun rejectsMissingOrMalformedCurrentSession() {
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession(null, sessionA))
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession("", sessionA))
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession("bad-id", sessionA))
    }

    @Test fun rejectsMalformedCallbackSession() {
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession(sessionA, "bad-id"))
    }
}

class LocationUploadCallbackPolicyAdditionalTests {
    private val sessionA = "550e8400-e29b-41d4-a716-446655440000"


    @Test fun acceptsCallbackWhenUuidDiffersOnlyByHexLetterCase() {
        assertTrue(LocationUploadCallbackPolicy.isCurrentSession(sessionA.uppercase(), sessionA))
        assertTrue(LocationUploadCallbackPolicy.isCurrentSession(sessionA, sessionA.uppercase()))
    }

    @Test fun rejectsMalformedCallbackEvenWhenCurrentSessionIsValid() {
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession(sessionA, "550e8400-e29b-11d4-a716-446655440000"))
        assertFalse(LocationUploadCallbackPolicy.isCurrentSession(sessionA, "../locationSessions/session"))
    }

}
