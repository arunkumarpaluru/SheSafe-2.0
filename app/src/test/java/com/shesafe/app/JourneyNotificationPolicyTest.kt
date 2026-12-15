package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun notificationsRequireAppSetting() {
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(false, true, null))
    }

    @Test fun notificationsRequireRuntimePermission() {
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(true, false, null))
    }

    @Test fun disabledChannelBlocksNotificationClaim() {
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(true, true, 0))
    }

    @Test fun enabledChannelAllowsNotifications() {
        assertTrue(JourneyNotificationPolicy.notificationsAvailable(true, true, 3))
    }

    @Test fun notYetCreatedChannelUsesPlatformDefault() {
        assertTrue(JourneyNotificationPolicy.notificationsAvailable(true, true, null))
    }
    @Test fun notificationAvailabilityRequiresAppPermissionAndEnabledChannel() {
        assertTrue(JourneyNotificationPolicy.notificationsAvailable(true, true, 1))
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(false, true, 1))
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(true, false, 1))
    }

    @Test fun scheduleFailureNeverClaimsNotificationsAreAvailable() {
        assertEquals("Could not save or schedule the reminder. Please try again.", JourneyNotificationPolicy.startMessage(false, true))
    }

}
