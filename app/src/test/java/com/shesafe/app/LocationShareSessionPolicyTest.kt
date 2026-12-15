package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationShareSessionPolicyTest {
    private val id = "550e8400-e29b-41d4-a716-446655440000"
    private val now = 1_800_000_000_000L


    @Test fun expiryParserRejectsStringAndFractionalNumbers() {
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123L) == 123L)
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123) == 123L)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(123.5) != null)
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123.0) == 123L)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis("123") != null)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Double.NaN) != null)
    }

    @Test fun acceptsHttpsUuidSessionWithinRequestedExpiry() {
        assertTrue(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share?id=abc", now + 3_600_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsMalformedSessionIdsAndNonHttpsUrls() {
        assertFalse(LocationShareSessionPolicy.isValid("bad", "https://shesafe.example/share", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "http://shesafe.example/share", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "javascript:alert(1)", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsHttpsUrlOutsideConfiguredFirebaseProject() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://attacker.example/share", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsUrlsWithCredentialsOrMissingHost() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://user:pass@shesafe.example/share", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https:///share", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsExpiredAndExcessivelyLongSessions() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 86_700_001L, now, 1440, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 60_000L, now, 4, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 60_000L, now, 1441, "shesafe.example"))
    }

    @Test fun rejectsInvalidClockAndFarFutureExpiry() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 60_000L, 0L, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 600_001L, now, 5, "shesafe.example"))
    }

    @Test fun acceptsConfiguredMaximumWithSmallServerClockSkew() {
        assertTrue(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share", now + 1445L * 60_000L, now, 1440, "shesafe.example"))
    }
}
