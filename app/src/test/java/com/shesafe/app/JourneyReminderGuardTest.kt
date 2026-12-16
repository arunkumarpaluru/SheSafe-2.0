package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyReminderGuardTest {
    @Test fun acceptsActiveJourneyWithMatchingEta() {
        assertTrue(JourneyReminderGuard.isCurrent(true, 123456L, 123456L))
    }

    @Test fun rejectsCancelledJourney() {
        assertFalse(JourneyReminderGuard.isCurrent(false, 123456L, 123456L))
    }

    @Test fun rejectsWorkerFromReplacedJourney() {
        assertFalse(JourneyReminderGuard.isCurrent(true, 222222L, 111111L))
    }

    @Test fun rejectsMissingOrInvalidScheduledEta() {
        assertFalse(JourneyReminderGuard.isCurrent(true, 0L, -1L))
    }

    @Test fun rejectsZeroEtaEvenWhenBothValuesMatch() {
        assertFalse(JourneyReminderGuard.isCurrent(true, 0L, 0L))
    }

    @Test fun rejectsNegativeScheduledEta() {
        assertFalse(JourneyReminderGuard.isCurrent(true, -10L, -10L))
    }

    @Test fun rejectsActiveJourneyWhenStoredEtaDiffersByOneMillisecond() {
        assertFalse(JourneyReminderGuard.isCurrent(true, 123456L, 123455L))
    }

    @Test fun acceptsPositiveEtaAtBoundary() {
        assertTrue(JourneyReminderGuard.isCurrent(true, 1L, 1L))
    }
}


class JourneyGuardianEscalationPolicyTest {
    @Test fun disabledGuardianEscalationNeverOffersSmsAction() {
        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(false, "+911234567890"))
    }

    @Test fun enabledGuardianEscalationRequiresPrimaryContact() {
        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, null))
        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, ""))
        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, "   "))\n        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, "+++"))\n        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, "123456"))\n        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, "abc1234567"))\n        assertFalse(JourneyGuardianEscalationPolicy.shouldOffer(true, "+1234567890123456"))
    }

    @Test fun enabledGuardianEscalationWithPrimaryContactOffersSmsAction() {
        assertTrue(JourneyGuardianEscalationPolicy.shouldOffer(true, "+911234567890"))
    }
}


class JourneyEscalationPolicyTest {
    @Test fun promptsOnlyWhenEnabledForCurrentActiveJourney() {
        assertTrue(JourneyEscalationPolicy.shouldPrompt(true, 123456L, 123456L, true))
    }

    @Test fun doesNotPromptWhenOptInWasDisabled() {
        assertFalse(JourneyEscalationPolicy.shouldPrompt(true, 123456L, 123456L, false))
    }

    @Test fun doesNotPromptAfterCheckIn() {
        assertFalse(JourneyEscalationPolicy.shouldPrompt(false, 123456L, 123456L, true))
    }

    @Test fun doesNotPromptForReplacedJourney() {
        assertFalse(JourneyEscalationPolicy.shouldPrompt(true, 222222L, 111111L, true))
    }
}


class JourneyReminderRecoveryPolicyTest {
    @Test fun restoresOnlyActiveJourneyWithPositiveEta() {
        assertTrue(JourneyReminderRecoveryPolicy.shouldRestore(true, 123456L))
    }
    @Test fun doesNotRestoreCancelledJourney() {
        assertFalse(JourneyReminderRecoveryPolicy.shouldRestore(false, 123456L))
    }
    @Test fun doesNotRestoreMissingOrInvalidEta() {
        assertFalse(JourneyReminderRecoveryPolicy.shouldRestore(true, 0L))
        assertFalse(JourneyReminderRecoveryPolicy.shouldRestore(true, -1L))
    }
}
