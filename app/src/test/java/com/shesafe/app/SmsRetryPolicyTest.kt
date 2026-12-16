package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsRetryPolicyTest {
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

    @Test fun submissionFailureRetryRejectsInvalidSegmentCounts() {
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(-1, 0, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(256, 0, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(Int.MAX_VALUE, 0, 2))
    }

    @Test fun schedulesAnotherBoundedAttemptWhenSubmissionIsRejected() {
        assertEquals(true, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(1, 1, 2))
        assertEquals(true, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(2, 0, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(1, 2, 2))
        assertEquals(false, SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(0, 1, 2))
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

    @Test fun callbackUpdatesAreIdempotentWithinAnAttempt() {
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("Pending", -1, 0))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 0, 0))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("FAILED", 0, 0))
    }

    @Test fun newerRetryCallbackCanSupersedeOlderPartStatus() {
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("FAILED", 0, 1))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 1, 0))
    }

    @Test fun callbackPolicyRejectsCorruptStoredAttemptState() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("Pending", -2, 0))
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("Pending", -1, 0))
    }

    @Test fun callbackPolicyRejectsNegativeAttempt() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("Pending", -1, -1))
    }

    @Test fun callbackPolicyRejectsUnknownStoredStatusEvenForNewerAttempt() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("UNKNOWN", 0, 1))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("", -1, 0))
    }

    @Test fun callbackPolicyRejectsTerminalStatusWithoutAStoredAttempt() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", -1, 0))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("FAILED", -1, 0))
    }

    @Test fun callbackPolicyAllowsKnownTerminalStateToBeSupersededByRetry() {
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("FAILED", 0, 1))
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("OK", 0, 1))
    }

    @Test fun allSuccessfulSegmentsProduceNoRetryTargets() {
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("OK")))
    }
}

class SmsRetryPolicyAdditionalTests {

    @Test fun callbackIdentityAcceptsMaximumMultipartCountAndRejectsBeyondIt() {
        assertEquals(true, SmsRetryPolicy.isValidCallback(254, 255, 0, 0, 255))
        assertEquals(false, SmsRetryPolicy.isValidCallback(255, 256, 0, 0, 256))
    }

    @Test fun rejectsStatusListsAboveTheMaximumMultipartCount() {
        assertNull(SmsRetryPolicy.failedSegments(List(256) { "FAILED" }))
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(List(255) { "OK" }))
    }

    @Test fun duplicateTerminalCallbackForSameAttemptCannotOverwriteStatus() {
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("OK", 1, 1))
        assertEquals(false, SmsRetryPolicy.shouldApplyCallback("FAILED", 1, 1))
        assertEquals(true, SmsRetryPolicy.shouldApplyCallback("OK", 1, 2))
    }

    @Test fun retryAllowanceStopsExactlyAtConfiguredMaximum() {
        assertEquals(true, SmsRetryPolicy.retryAllowed(0, 2))
        assertEquals(true, SmsRetryPolicy.retryAllowed(1, 2))
        assertEquals(false, SmsRetryPolicy.retryAllowed(2, 2))
        assertEquals(false, SmsRetryPolicy.retryAllowed(0, 0))
    }

    @Test fun callbackWaitExpiresAtMaximumWorkManagerAttempt() {
        assertEquals(false, SmsRetryPolicy.callbackWaitExpired(2, 3))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(3, 3))
        assertEquals(true, SmsRetryPolicy.callbackWaitExpired(0, 0))
    }

}
