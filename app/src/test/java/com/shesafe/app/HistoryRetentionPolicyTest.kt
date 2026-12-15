package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRetentionPolicyTest {
    @Test
    fun acceptsOnlySupportedRetentionLimits() {
        assertEquals(10, HistoryRetentionPolicy.normalize(10))
        assertEquals(25, HistoryRetentionPolicy.normalize(25))
        assertEquals(50, HistoryRetentionPolicy.normalize(50))
        assertEquals(100, HistoryRetentionPolicy.normalize(100))
        assertEquals(100, HistoryRetentionPolicy.normalize(0))
        assertEquals(100, HistoryRetentionPolicy.normalize(500))
    }

    @Test
    fun removesOldestEntriesOnlyAboveConfiguredLimit() {
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(10, 10))
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(11, 10))
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(50, 50))
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(51, 50))
    }
    @Test fun negativeRetentionLimitUsesSafeDefault() {
        assertEquals(HistoryRetentionPolicy.DEFAULT_LIMIT, HistoryRetentionPolicy.normalize(-100))
    }

    @Test fun exactDefaultHistoryLimitDoesNotRemoveOldest() {
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(HistoryRetentionPolicy.DEFAULT_LIMIT, HistoryRetentionPolicy.DEFAULT_LIMIT))
    }

    @Test fun minimumRetentionRemovesOnlyWhenCountExceedsTen() {
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(10, 10))
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(11, 10))
    }

    @Test fun unsupportedIntermediateRetentionFallsBackToDefault() {
        assertEquals(HistoryRetentionPolicy.DEFAULT_LIMIT, HistoryRetentionPolicy.normalize(75))
    }

    @Test fun oversizedHistoryRetentionUsesDefaultLimit() {
        assertEquals(HistoryRetentionPolicy.DEFAULT_LIMIT, HistoryRetentionPolicy.normalize(Int.MAX_VALUE))
    }

}
