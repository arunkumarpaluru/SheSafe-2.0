package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReadinessPolicyTest {
    @Test fun criticalBatteryAtZeroIsReported() {
        assertEquals("0% · Critical", BatteryReadinessPolicy.assess(0).label)
    }

    @Test fun criticalThresholdIncludesFifteenPercent() {
        assertEquals("15% · Critical", BatteryReadinessPolicy.assess(15).label)
    }

    @Test fun lowThresholdIncludesThirtyPercent() {
        assertEquals("30% · Low", BatteryReadinessPolicy.assess(30).label)
    }

    @Test fun batteryThresholdsRemainStableImmediatelyAroundBoundaries() {
        assertEquals("14% · Critical", BatteryReadinessPolicy.assess(14).label)
        assertEquals("16% · Low", BatteryReadinessPolicy.assess(16).label)
        assertEquals("29% · Low", BatteryReadinessPolicy.assess(29).label)
        assertEquals("31%", BatteryReadinessPolicy.assess(31).label)
    }

    @Test fun aboveLowThresholdIsNormal() {
        assertEquals("31%", BatteryReadinessPolicy.assess(31).label)
    }

    @Test fun fullBatteryIsValid() {
        assertEquals("100%", BatteryReadinessPolicy.assess(100).label)
    }

    @Test fun negativeAndroidSentinelIsUnknownNotZero() {
        assertEquals("Unknown", BatteryReadinessPolicy.assess(Int.MIN_VALUE).label)
    }

    @Test fun overRangeValueIsUnknown() {
        assertEquals("Unknown", BatteryReadinessPolicy.assess(101).label)
    }

    @Test fun powerSaverActiveWarnsAboutBackgroundWork() {
        assertEquals("Active", PowerSaverReadinessPolicy.assess(true).label)
    }

    @Test fun powerSaverOffIsInformational() {
        assertEquals("Off", PowerSaverReadinessPolicy.assess(false).label)
    }
}

class LowBatteryAlertPolicyTest {
    @Test fun lowBatteryBroadcastRequiresExplicitOptIn() {
        assertTrue(LowBatteryAlertPolicy.shouldNotify(true, android.content.Intent.ACTION_BATTERY_LOW))
        assertFalse(LowBatteryAlertPolicy.shouldNotify(false, android.content.Intent.ACTION_BATTERY_LOW))
    }

    @Test fun unrelatedBroadcastNeverShowsWarning() {
        assertFalse(LowBatteryAlertPolicy.shouldNotify(true, android.content.Intent.ACTION_BATTERY_OKAY))
        assertFalse(LowBatteryAlertPolicy.shouldNotify(true, "com.example.UNRELATED"))
    }

    @Test fun batteryOkayClearsExistingWarning() {
        assertTrue(LowBatteryAlertPolicy.shouldClear(android.content.Intent.ACTION_BATTERY_OKAY))
        assertFalse(LowBatteryAlertPolicy.shouldClear(android.content.Intent.ACTION_BATTERY_LOW))
    }
}

class BatteryReadinessPolicyAdditionalTests {
    @Test fun readinessDetailsDoNotPromiseBackgroundReliability() {
        assertTrue(BatteryReadinessPolicy.assess(15).detail.contains("critically low"))
        assertTrue(PowerSaverReadinessPolicy.assess(true).detail.contains("may defer background reminders"))
        assertTrue(BatteryReadinessPolicy.assess(100).detail.contains("reported by Android"))
    }

    @Test fun lowBatteryLabelsChangeAtDocumentedPercentageBoundaries() {
        assertEquals("15% · Critical", BatteryReadinessPolicy.assess(15).label)
        assertEquals("16% · Low", BatteryReadinessPolicy.assess(16).label)
        assertEquals("30% · Low", BatteryReadinessPolicy.assess(30).label)
        assertEquals("31%", BatteryReadinessPolicy.assess(31).label)
    }

}
