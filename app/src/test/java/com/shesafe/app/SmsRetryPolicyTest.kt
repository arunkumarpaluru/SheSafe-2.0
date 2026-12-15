package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsRetryPolicyTest {
    @Test fun retryEventIdMustBeCanonicalUuid() {
        assertEquals(true, SmsRetryPolicy.isValidEventId("123e4567-e89b-12d3-a456-426614174000"))
        assertEquals(false, SmsRetryPolicy.isValidEventId(null))
        assertEquals(false, SmsRetryPolicy.isValidEventId(""))
        assertEquals(false, SmsRetryPolicy.isValidEventId("not-a-uuid"))
        assertEquals(false, SmsRetryPolicy.isValidEventId("123E4567-E89B-12D3-A456-426614174000"))
    }

    @Test fun retryInputRequiresValidEventAndNonblankPhone() {
        assertEquals(true, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "+1 (555) 123-4567"))
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("bad-id", "+15551234567"))
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", ""))
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "555;DROP"))
    }

    @Test fun callbackWaitExpiresAtConfiguredAttemptLimit() {
        assertEquals(false, SmsRetryPolicy.callbackWaitExpired(2, 3))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(3, 3))
    }

    @Test fun nonPositiveCallbackWaitLimitExpiresImmediately() {
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(0, 0))
    }

    @Test fun allowsRetryOnlyBelowConfiguredLimit() {
        assertEquals(true, SmsRetryPolicy.retryAllowed(0, 2))
        assertEquals(true, SmsRetryPolicy.retryAllowed(1, 2))
        assertEquals(false, SmsRetryPolicy.retryAllowed(2, 2))
    }

    @Test fun rejectsNegativeRetryCountAndNonPositiveLimit() {
        assertEquals(false, SmsRetryPolicy.retryAllowed(-1, 2))
        assertEquals(false, SmsRetryPolicy.retryAllowed(0, 0))
        assertEquals(false, SmsRetryPolicy.retryAllowed(0, -1))
    }

    @Test fun schedulesAnotherBoundedAttemptWhenSubmissionIsRejected() {
        assertEquals(true, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(1, 1, 2))
        assertEquals(true, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(2, 0, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(1, 2, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(0, 1, 2))
    }

    @Test fun retriesOnlyFailedSendCallbacksWithinRetryLimit() {
        assertEquals(true, SmsRetryPolicy.shouldRetryAfterCallback(false, false, 0, 2))
        assertEquals(true, SmsRetryPolicy.shouldRetryAfterCallback(false, false, 1, 2))
        assertEquals(false, SmsRetryPolicy.shouldRetryAfterCallback(false, false, 2, 2))
    }

    @Test fun deliveryReceiptFailureNeverResendsSms() {
        assertEquals(false, SmsRetryPolicy.shouldRetryAfterCallback(true, false, 0, 2))
    }

    @Test fun successfulSendCallbackNeverSchedulesRetry() {
        assertEquals(false, SmsRetryPolicy.shouldRetryAfterCallback(false, true, 0, 2))
    }

    @Test fun waitsUntilEverySegmentHasReported() {
        assertNull(SmsRetryPolicy.failedSegments(listOf("FAILED", "Pending", "OK")))
    }

    @Test fun waitsWhenCallbackStateIsUnknown() {
        assertNull(SmsRetryPolicy.failedSegments(listOf("OK", "UNKNOWN")))
    }

    @Test fun retriesOnlyFailedSegments() {
        assertEquals(listOf(1, 3), SmsRetryPolicy.failedSegments(listOf("OK", "FAILED", "OK", "FAILED")))
    }

    @Test fun returnsEmptyListWhenNoSegmentsFailed() {
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("OK", "OK")))
    }

    @Test fun rejectsEmptyStatusList() {
        assertNull(SmsRetryPolicy.failedSegments(emptyList()))
    }

    @Test fun negativeAttemptCountDoesNotExpirePositiveLimit() {
        assertEquals(false, SmsRetryPolicy.callbackWaitExpired(-1, 2))
    }

    @Test fun failedSegmentIndexesPreserveOriginalOrderAndDuplicates() {
        assertEquals(listOf(0, 2), SmsRetryPolicy.failedSegments(listOf("FAILED", "OK", "FAILED")))
    }

    @Test fun rejectsBlankAndCaseMismatchedCallbackStates() {
        assertNull(SmsRetryPolicy.failedSegments(listOf("OK", "")))
        assertNull(SmsRetryPolicy.failedSegments(listOf("ok", "FAILED")))
    }

    @Test fun callbackIdentityRejectsInvalidPartIndexesAndCounts() {
        assertEquals(false, SmsRetryPolicy.isValidCallback(-1, 2, 0))
        assertEquals(false, SmsRetryPolicy.isValidCallback(2, 2, 0))
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 0, 0))
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 256, 0))
    }

    @Test fun callbackIdentityRejectsNegativeAndStaleAttempts() {
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 1, -1))
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 1, 0, 1))
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 1, 1, 1))
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 1, 2, 1))
    }

    @Test fun callbackRejectsPartCountThatDoesNotMatchStoredMessage() {
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 2, 0, 0, 3))
        assertEquals(true, SmsRetryPolicy.isValidCallback(1, 2, 0, 0, 2))
    }

    @Test fun delayedEarlierDeliveryReceiptIsStillAcceptedAfterSmsRetryStarts() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 1, 0, 1, 1))
    }

    @Test fun callbackIdentityAcceptsValidFirstAndRetrySegments() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 3, 0))
        assertEquals(true, SmsRetryPolicy.isValidCallback(2, 3, 1, 1))
        assertEquals(false, SmsRetryPolicy.isValidCallback(2, 3, 2, 1))
    }

    @Test fun initialSendAndDeliveryCallbacksUseAttemptZero() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 1, 0, 0))
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 1, 0))
    }

    @Test fun callbackWaitExpiresOnlyAtOrBeyondTheConfiguredLimit() {
        assertEquals(false, SmsRetryPolicy.callbackWaitExpired(0, 3))
        assertEquals(false, SmsRetryPolicy.callbackWaitExpired(2, 3))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(3, 3))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(4, 3))
    }

    @Test fun callbackWaitLimitMustBePositive() {
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(0, 0))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(0, -1))
    }

    @Test fun callbackUpdatesAreIdempotentWithinAnAttempt() {
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("Pending", -1, 0))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 0, 0))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("FAILED", 0, 0))
    }

    @Test fun newerRetryCallbackCanSupersedeOlderPartStatus() {
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("FAILED", 0, 1))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 1, 0))
    }

    @Test fun callbackPolicyRejectsNegativeAttempt() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("Pending", -1, -1))
    }

    @Test fun allSuccessfulSegmentsProduceNoRetryTargets() {
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("OK")))
    }
    @Test fun callbackAttemptOrderingRejectsStaleAndDuplicateResults() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("FAILED", 2, 1))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 2, 2))
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("FAILED", 1, 2))
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("Pending", 2, 2))
    }

    @Test fun callbackValidationRejectsInvalidIndexesAndMismatchedPartCounts() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(0, 2, 1, 1, 2))
        assertEquals(false, SmsRetryPolicy.isValidCallback(-1, 2, 1, 1, 2))
        assertEquals(false, SmsRetryPolicy.isValidCallback(2, 2, 1, 1, 2))
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 2, 1, 1, 3))
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 2, -1, 1, 2))
    }

    @Test fun allSuccessfulSegmentsProduceNoRetryCandidates() {
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("OK")))
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("OK", "OK", "OK")))
    }
    @Test fun retryPhoneAcceptsExactlyThirtyTwoCharacters() {
        assertEquals(true, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "1".repeat(32)))
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "1".repeat(33)))
    }

    @Test fun retryInputAcceptsCommonInternationalFormatting() {
        assertEquals(true, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "+91 (98765) 43210"))
    }

    @Test fun callbackAcceptsLastIndexOfMaximumPartCount() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(254, 255, 0))
    }

    @Test fun firstRetryIsAllowedWhenOneSlotRemains() {
        assertEquals(true, SmsRetryPolicy.retryAllowed(0, 1))
        assertEquals(false, SmsRetryPolicy.retryAllowed(1, 1))
    }

    @Test fun retryPhoneRejectsUnsupportedPunctuation() {
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "+91/9876543210"))
        assertEquals(false, SmsRetryPolicy.isValidRetryInput("123e4567-e89b-12d3-a456-426614174000", "98765,43210"))
    }

    @Test fun callbackRejectsExpectedPartCountAboveMaximum() {
        assertEquals(false, SmsRetryPolicy.isValidCallback(0, 1, 0, 0, 256))
    }

}
