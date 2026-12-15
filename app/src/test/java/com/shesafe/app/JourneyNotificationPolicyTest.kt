package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyNotificationPolicyTest {

    @Test fun readinessExplainsAppLevelNotificationDisablement() {
        assertEquals(
            "Notifications are disabled for SheSafe in system settings.",
            JourneyNotificationPolicy.readinessDetail(false, true, null)
        )
    }

    @Test fun readinessExplainsMissingRuntimePermission() {
        assertEquals(
            "Grant notification permission to receive journey reminders.",
            JourneyNotificationPolicy.readinessDetail(true, false, null)
        )
    }

    @Test fun readinessExplainsDisabledJourneyChannel() {
        assertEquals(
            "The Safe Journey notification channel is disabled.",
            JourneyNotificationPolicy.readinessDetail(true, true, 0)
        )
    }

    @Test fun readinessDoesNotGuaranteeDelivery() {
        assertTrue(
            JourneyNotificationPolicy.readinessDetail(true, true, 3).contains("may still delay delivery")
        )
    }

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

    @Test fun negativeChannelImportanceDoesNotClaimNotificationsAvailable() {
        assertFalse(JourneyNotificationPolicy.notificationsAvailable(true, true, -1))
    }

    @Test fun enabledChannelAllowsNotifications() {
        assertTrue(JourneyNotificationPolicy.notificationsAvailable(true, true, 3))
    }

    @Test fun notYetCreatedChannelUsesPlatformDefault() {
        assertTrue(JourneyNotificationPolicy.notificationsAvailable(true, true, null))
    }
}
