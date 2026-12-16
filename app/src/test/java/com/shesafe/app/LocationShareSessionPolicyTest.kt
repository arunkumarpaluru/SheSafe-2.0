package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationShareSessionPolicyTest {
    private val id = "550e8400-e29b-41d4-a716-446655440000"
    private val now = 1_800_000_000_000L
    private val token = "A".repeat(43)
    private val shareUrl = "https://shesafe.example/share.html#$token"



    @Test fun expiryValidationRejectsClockArithmeticOverflow() {
        val nearMax = Long.MAX_VALUE - 100L
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, Long.MAX_VALUE - 1L, nearMax, 5, "shesafe.example"))
    }


    @Test fun persistedSessionMetadataRequiresUuidAndFutureExpiry() {
        assertTrue(LocationShareSessionPolicy.hasUsableLocalMetadata(id, now + 1L, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata(null, now + 1L, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata("", now + 1L, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata("bad-id", now + 1L, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata(id, 0L, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata(id, now, now))
        assertFalse(LocationShareSessionPolicy.hasUsableLocalMetadata(id, now + 1L, 0L))
    }

    @Test fun expiryCheckFailsClosedForMissingClockAndBoundary() {
        assertFalse(LocationShareSessionPolicy.isExpired(now + 1L, now))
        assertTrue(LocationShareSessionPolicy.isExpired(now, now))
        assertTrue(LocationShareSessionPolicy.isExpired(now - 1L, now))
        assertTrue(LocationShareSessionPolicy.isExpired(0L, now))
        assertTrue(LocationShareSessionPolicy.isExpired(now + 1L, 0L))
    }

    @Test fun expiryParserRejectsStringAndFractionalNumbers() {
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123L) == 123L)
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123) == 123L)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(123.5) != null)
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(123.0) == 123L)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis("123") != null)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Double.NaN) != null)
    }

    @Test fun expiryParserRejectsNegativeNonFiniteAndOverflowingValues() {
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(-1L) != null)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Double.POSITIVE_INFINITY) != null)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Double.NEGATIVE_INFINITY) != null)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Long.MAX_VALUE.toString() + "0") != null)
    }

    @Test fun acceptsHttpsUuidSessionWithinRequestedExpiry() {
        assertTrue(LocationShareSessionPolicy.isValid(id, shareUrl, now + 3_600_000L, now, 60, "shesafe.example"))
    }

    @Test fun hostComparisonIsCaseInsensitive() {
        assertTrue(LocationShareSessionPolicy.isValid(id, "https://SHESAFE.EXAMPLE/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsMalformedSessionIdsAndNonHttpsUrls() {
        assertFalse(LocationShareSessionPolicy.isValid("bad", shareUrl, now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "http://shesafe.example/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "javascript:alert(1)", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsHttpsUrlOutsideConfiguredFirebaseProject() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://attacker.example/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
    }


    @Test fun rejectsWrongViewerPathMissingTokenAndQueryParameters() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/#$token", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share.html", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share.html?token=$token", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share.html#bad", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example:8443/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsLookalikeHostsAndEncodedViewerPaths() {
        assertFalse(LocationShareSessionPolicy.isValid(
            id, "https://shesafe.example.attacker/share.html#$token",
            now + 60_000L, now, 60, "shesafe.example"
        ))
        assertFalse(LocationShareSessionPolicy.isValid(
            id, "https://sub.shesafe.example/share.html#$token",
            now + 60_000L, now, 60, "shesafe.example"
        ))
        assertFalse(LocationShareSessionPolicy.isValid(
            id, "https://shesafe.example/%73hare.html#$token",
            now + 60_000L, now, 60, "shesafe.example"
        ))
    }

    @Test fun acceptsExplicitDefaultHttpsPort() {
        assertTrue(LocationShareSessionPolicy.isValid(
            id, "https://shesafe.example:443/share.html#$token",
            now + 60_000L, now, 60, "shesafe.example"
        ))
    }

    @Test fun rejectsUrlsWithCredentialsOrMissingHost() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://user:pass@shesafe.example/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https:///share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun rejectsExpiredAndExcessivelyLongSessions() {
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now + 86_700_001L, now, 1440, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now + 60_000L, now, 4, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now + 60_000L, now, 1441, "shesafe.example"))
    }

    @Test fun rejectsInvalidClockAndFarFutureExpiry() {
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now + 60_000L, 0L, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, now + 600_001L, now, 5, "shesafe.example"))
    }

    @Test fun acceptsConfiguredMaximumWithSmallServerClockSkew() {
        assertTrue(LocationShareSessionPolicy.isValid(id, shareUrl, now + 1445L * 60_000L, now, 1440, "shesafe.example"))
    }
}

class LocationShareSessionPolicyAdditionalTests {
    private val id = "550e8400-e29b-41d4-a716-446655440000"
    private val now = 1_800_000_000_000L
    private val token = "A".repeat(43)
    private val shareUrl = "https://shesafe.example/share.html#$token"


    @Test fun expiryParserRejectsIntegralDoublesOutsideSafeIntegerRange() {
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(9_007_199_254_740_991.0) == 9_007_199_254_740_991L)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(9_007_199_254_740_992.0) != null)
    }

    @Test fun minimumSessionDurationHonorsExactMaximumClockSkew() {
        assertTrue(LocationShareSessionPolicy.isValid(
            id, shareUrl, now + 10L * 60_000L, now, 5, "shesafe.example"
        ))
        assertFalse(LocationShareSessionPolicy.isValid(
            id, shareUrl, now + 10L * 60_000L + 1L, now, 5, "shesafe.example"
        ))
    }

    @Test fun rejectsMissingOrWhitespaceExpectedHost() {
        assertFalse(LocationShareSessionPolicy.isValid(
            id, shareUrl, now + 60_000L, now, 60, ""
        ))
        assertFalse(LocationShareSessionPolicy.isValid(
            id, shareUrl, now + 60_000L, now, 60, "   "
        ))
    }
    @Test fun expiryParserPreservesExactLongValuesWithoutFloatingPointConversion() {
        assertTrue(LocationShareSessionPolicy.parseExpiryMillis(Long.MAX_VALUE) == Long.MAX_VALUE)
        assertFalse(LocationShareSessionPolicy.parseExpiryMillis(Long.MIN_VALUE) != null)
    }
    @Test fun acceptsHttpsSchemeRegardlessOfSchemeLetterCase() {
        assertTrue(LocationShareSessionPolicy.isValid(
            id, "HTTPS://shesafe.example/share.html#$token", now + 60_000L, now, 60, "shesafe.example"
        ))
    }

    @Test fun rejectsUserInfoAndNonDefaultPortsInGuardianShareUrl() {
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://user@shesafe.example/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example:8443/share.html#$token", now + 60_000L, now, 60, "shesafe.example"))
    }

    @Test fun requestedExpiryMaximumIncludesOnlyConfiguredFiveMinuteSkew() {
        val maximum = now + 24L * 60L * 60L * 1000L + 5L * 60L * 1000L
        assertTrue(LocationShareSessionPolicy.isValid(id, shareUrl, maximum, now, 1440, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, shareUrl, maximum + 1L, now, 1440, "shesafe.example"))
    }

    @Test fun shareTokenMustUseExactlyFortyThreeUrlSafeCharacters() {
        assertTrue(LocationShareSessionPolicy.isValid(id, shareUrl, now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share.html#" + "A".repeat(42), now + 60_000L, now, 60, "shesafe.example"))
        assertFalse(LocationShareSessionPolicy.isValid(id, "https://shesafe.example/share.html#" + "A".repeat(44), now + 60_000L, now, 60, "shesafe.example"))
    }

}
