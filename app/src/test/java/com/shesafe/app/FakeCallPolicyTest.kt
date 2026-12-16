package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeCallPolicyTest {
    @Test fun delayIsBoundedToOneMinute() {
        assertEquals(0, FakeCallPolicy.normalizeDelaySeconds(-5))
        assertEquals(0, FakeCallPolicy.normalizeDelaySeconds(0))
        assertEquals(60, FakeCallPolicy.normalizeDelaySeconds(60))
        assertEquals(60, FakeCallPolicy.normalizeDelaySeconds(900))
    }

    @Test fun callerLabelIsTrimmedAndLimited() {
        assertEquals("Trusted contact", FakeCallPolicy.normalizeCallerName("  Trusted contact  "))
        assertEquals(40, FakeCallPolicy.normalizeCallerName("x".repeat(80)).length)
        assertTrue(FakeCallPolicy.normalizeCallerName("   ").isEmpty())
    }
}
