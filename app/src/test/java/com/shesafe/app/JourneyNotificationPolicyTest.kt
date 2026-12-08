package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class JourneyNotificationPolicyTest {
    @Test fun successfulScheduleWithNotificationsEnabledConfirmsReminder() {
        assertEquals("Journey reminder scheduled.", JourneyNotificationPolicy.startMessage(true, true))
    }

    @Test fun successfulScheduleWithoutNotificationsExplainsInAppEta() {
        assertEquals(
            "Journey saved, but notifications are disabled. The ETA remains visible in SheSafe; enable notifications to receive a reminder.",
            JourneyNotificationPolicy.startMessage(true, false)
        )
    }

    @Test fun failedScheduleDoesNotClaimReminderWasSaved() {
        assertEquals(
            "Could not save or schedule the reminder. Please try again.",
            JourneyNotificationPolicy.startMessage(false, true)
        )
    }

    @Test fun failedScheduleTakesPriorityOverNotificationSetting() {
        assertEquals(
            "Could not save or schedule the reminder. Please try again.",
            JourneyNotificationPolicy.startMessage(false, false)
        )
    }
}
