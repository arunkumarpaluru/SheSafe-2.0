package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeJourneyRegressionTest {
    @Test fun activeJourneyWithMatchingEtaCanNotify() {
        assertTrue(JourneyReminderGuard.isCurrent(true, 1_800_000L, 1_800_000L))
    }

    @Test fun replacedOrCancelledJourneyCannotNotify() {
        assertFalse(JourneyReminderGuard.isCurrent(false, 1_800_000L, 1_800_000L))
        assertFalse(JourneyReminderGuard.isCurrent(true, 1_900_000L, 1_800_000L))
    }

    @Test fun checkInOrDisabledOptInPreventsGuardianEscalation() {
        assertFalse(JourneyEscalationPolicy.shouldPrompt(false, 1_800_000L, 1_800_000L, true))
        assertFalse(JourneyEscalationPolicy.shouldPrompt(true, 1_800_000L, 1_800_000L, false))
    }

    @Test fun guardianEscalationRequiresCurrentJourneyAndExplicitOptIn() {
        assertTrue(JourneyEscalationPolicy.shouldPrompt(true, 1_800_000L, 1_800_000L, true))
        assertFalse(JourneyEscalationPolicy.shouldPrompt(true, 1_900_000L, 1_800_000L, true))
    }

    @Test fun reminderRecoveryRequiresActiveJourneyAndPositiveEta() {
        assertTrue(JourneyReminderRecoveryPolicy.shouldRestore(true, 1L))
        assertFalse(JourneyReminderRecoveryPolicy.shouldRestore(false, 1L))
        assertFalse(JourneyReminderRecoveryPolicy.shouldRestore(true, 0L))
    }
}
