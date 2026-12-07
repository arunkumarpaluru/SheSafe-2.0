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
