package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class JourneyReminderStatusPolicyTest {
    @Test fun inactiveJourneyIsInactiveRegardlessOfEta() {
        assertEquals(JourneyReminderStatusPolicy.Status.INACTIVE, JourneyReminderStatusPolicy.assess(false, 5000L, 1000L))
    }

    @Test fun futureEtaIsScheduled() {
        assertEquals(JourneyReminderStatusPolicy.Status.SCHEDULED, JourneyReminderStatusPolicy.assess(true, 2000L, 1000L))
    }

    @Test fun etaEqualToNowIsDue() {
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, 1000L, 1000L))
    }

    @Test fun pastEtaIsDue() {
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, 999L, 1000L))
    }

    @Test fun missingEtaIsDueRatherThanSilentlyScheduled() {
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, 0L, 1000L))
    }

    @Test fun invalidCurrentClockDoesNotShowReminderAsScheduled() {
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, 5000L, 0L))
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, 5000L, -1L))
    }

    @Test fun negativeEtaIsDue() {
        assertEquals(JourneyReminderStatusPolicy.Status.DUE, JourneyReminderStatusPolicy.assess(true, -1L, 1000L))
    }
}
