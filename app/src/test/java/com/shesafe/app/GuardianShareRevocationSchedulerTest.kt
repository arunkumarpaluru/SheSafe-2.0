package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianShareRevocationSchedulerTest {
    @Test fun acceptsOnlyUuidVersionFourSessionIdentifiers() {
        assertTrue(GuardianShareRevocationScheduler.isValidSessionId("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(GuardianShareRevocationScheduler.isValidSessionId("550E8400-E29B-41D4-A716-446655440000"))
        assertFalse(GuardianShareRevocationScheduler.isValidSessionId("550e8400-e29b-11d4-a716-446655440000"))
        assertFalse(GuardianShareRevocationScheduler.isValidSessionId("../locationSessions/session"))
        assertFalse(GuardianShareRevocationScheduler.isValidSessionId("not-a-uuid"))
        assertFalse(GuardianShareRevocationScheduler.isValidSessionId(""))
    }
    @Test fun workNameCanonicalizesUuidCaseToPreventDuplicateScheduledJobs() {
        val id = "550e8400-e29b-41d4-a716-446655440000"
        assertEquals(
            GuardianShareRevocationWorker.workName(id),
            GuardianShareRevocationWorker.workName(id.uppercase())
        )
    }

}
