package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrivacyDataDeletionPolicyTest {
    @Test fun deleteAllIncludesEveryKnownLegacySafetyStore() {
        assertEquals(
            listOf("safety_local", "medical_id_local", "safe_journey"),
            PrivacyDataDeletionPolicy.LEGACY_STORE_NAMES
        )
    }

    @Test fun onlyActiveWellFormedRemoteSessionsAreScheduledForRevocation() {
        val session = "123e4567-e89b-12d3-a456-426614174000"
        assertEquals(session, PrivacyDataDeletionPolicy.remoteSessionToRevoke(session, true))
        assertNull(PrivacyDataDeletionPolicy.remoteSessionToRevoke(session, false))
        assertNull(PrivacyDataDeletionPolicy.remoteSessionToRevoke(null, true))
        assertNull(PrivacyDataDeletionPolicy.remoteSessionToRevoke("not-a-session", true))
    }
}
