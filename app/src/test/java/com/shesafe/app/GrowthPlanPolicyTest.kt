package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrowthPlanPolicyTest {
    @Test fun everyFocusProducesItsOwnActionPlan() {
        val plans = GrowthFocus.values().map { GrowthPlanPolicy.createPlan(it, "") }
        assertEquals(GrowthFocus.values().size, plans.toSet().size)
        GrowthFocus.values().forEachIndexed { index, focus ->
            assertTrue(plans[index].contains("Today's focus: ${focus.label}"))
            assertTrue(plans[index].contains("Small action:"))
            assertTrue(plans[index].contains("Check-in:"))
        }
    }

    @Test fun blankReflectionIsNotIncluded() {
        val plan = GrowthPlanPolicy.createPlan(GrowthFocus.CONFIDENCE, "   ")
        assertFalse(plan.contains("Your reflection:"))
    }

    @Test fun reflectionIsTrimmedAndCappedAt180Characters() {
        val note = "  " + "x".repeat(220) + "  "
        val plan = GrowthPlanPolicy.createPlan(GrowthFocus.HABITS, note)
        val savedReflection = plan.substringAfter("Your reflection: ").substringBefore("\n\nTry this:")
        assertEquals(180, savedReflection.length)
        assertFalse(savedReflection.startsWith(" "))
    }

    @Test fun plansAreDeterministicAndOfflinePure() {
        val first = GrowthPlanPolicy.createPlan(GrowthFocus.CALM, "A small note")
        val second = GrowthPlanPolicy.createPlan(GrowthFocus.CALM, "A small note")
        assertEquals(first, second)
    }
}
