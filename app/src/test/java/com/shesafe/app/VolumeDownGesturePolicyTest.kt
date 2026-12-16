package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeDownGesturePolicyTest {
    @Test fun triggersOnFifthPressInsideFourSecondWindow() {
        var state = VolumeDownGesturePolicy.State(0L, 0, false)
        for (time in listOf(1_000L, 1_500L, 2_000L, 2_500L)) {
            state = VolumeDownGesturePolicy.recordPress(time, state.firstPressAt, state.pressCount, false)
            assertFalse(state.shouldTrigger)
        }
        state = VolumeDownGesturePolicy.recordPress(3_000L, state.firstPressAt, state.pressCount, false)
        assertTrue(state.shouldTrigger)
        assertEquals(0, state.pressCount)
        assertEquals(0L, state.firstPressAt)
    }


    @Test fun fifthPressAtExactWindowBoundaryTriggers() {
        var state = VolumeDownGesturePolicy.State(0L, 0, false)
        for (time in listOf(1_000L, 1_500L, 2_000L, 3_000L)) {
            state = VolumeDownGesturePolicy.recordPress(time, state.firstPressAt, state.pressCount, false)
        }
        state = VolumeDownGesturePolicy.recordPress(
            1_000L + VolumeDownGesturePolicy.WINDOW_MS,
            state.firstPressAt,
            state.pressCount,
            false
        )
        assertTrue(state.shouldTrigger)
    }

    @Test fun pressAfterWindowStartsANewSequence() {
        val state = VolumeDownGesturePolicy.recordPress(5_001L, 1_000L, 4, false)
        assertEquals(5_001L, state.firstPressAt)
        assertEquals(1, state.pressCount)
        assertFalse(state.shouldTrigger)
    }

    @Test fun clockRollbackStartsANewSequence() {
        val state = VolumeDownGesturePolicy.recordPress(900L, 1_000L, 4, false)
        assertEquals(900L, state.firstPressAt)
        assertEquals(1, state.pressCount)
        assertFalse(state.shouldTrigger)
    }

    @Test fun holdingVolumeUpClearsSingleButtonSequence() {
        val state = VolumeDownGesturePolicy.recordPress(2_000L, 1_000L, 3, true)
        assertEquals(0L, state.firstPressAt)
        assertEquals(0, state.pressCount)
        assertFalse(state.shouldTrigger)
    }

    @Test fun invalidClockOrCorruptCounterCannotTrigger() {
        assertFalse(VolumeDownGesturePolicy.recordPress(0L, 0L, 0, false).shouldTrigger)
        assertFalse(VolumeDownGesturePolicy.recordPress(2_000L, 1_000L, -1, false).shouldTrigger)
        assertFalse(VolumeDownGesturePolicy.recordPress(2_000L, -1L, 4, false).shouldTrigger)
        assertEquals(1, VolumeDownGesturePolicy.recordPress(2_000L, 1_000L, 0, false).pressCount)
        assertEquals(1, VolumeDownGesturePolicy.recordPress(2_000L, 0L, 4, false).pressCount)
    }

    @Test fun triggerResetsStateForNextGesture() {
        var state = VolumeDownGesturePolicy.State(0L, 0, false)
        repeat(5) { index ->
            state = VolumeDownGesturePolicy.recordPress(1_000L + index * 100L, state.firstPressAt, state.pressCount, false)
        }
        val next = VolumeDownGesturePolicy.recordPress(2_000L, state.firstPressAt, state.pressCount, false)
        assertEquals(2_000L, next.firstPressAt)
        assertEquals(1, next.pressCount)
        assertFalse(next.shouldTrigger)
    }    @Test fun extremeMonotonicTimesKeepGestureWindowArithmeticSafe() {
        val state = VolumeDownGesturePolicy.recordPress(
            Long.MAX_VALUE, Long.MAX_VALUE - VolumeDownGesturePolicy.WINDOW_MS, 4, false
        )
        assertTrue(state.shouldTrigger)
        val reset = VolumeDownGesturePolicy.recordPress(Long.MAX_VALUE, 1L, 4, false)
        assertEquals(Long.MAX_VALUE, reset.firstPressAt)
        assertEquals(1, reset.pressCount)
        assertFalse(reset.shouldTrigger)
    }

    @Test fun corruptPositiveTimestampWithOutOfRangePressCountRestartsSequence() {
        val state = VolumeDownGesturePolicy.recordPress(2_000L, 1_000L, 99, false)
        assertEquals(2_000L, state.firstPressAt)
        assertEquals(1, state.pressCount)
        assertFalse(state.shouldTrigger)
    }

}
