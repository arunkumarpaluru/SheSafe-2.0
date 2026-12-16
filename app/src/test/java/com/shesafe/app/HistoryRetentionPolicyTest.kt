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
    fun invalidNegativeHistoryCountNeverRequestsDeletion() {
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(-1, 10))
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(0, 10))
    }

    @Test
    fun retentionNormalizationFailsBackToDefaultForIntegerExtremes() {
        assertEquals(100, HistoryRetentionPolicy.normalize(Int.MIN_VALUE))
        assertEquals(100, HistoryRetentionPolicy.normalize(Int.MAX_VALUE))
        assertEquals(100, HistoryRetentionPolicy.normalize(-10))
    }

    @Test
    fun largestHistoryCountStillRequestsRemovalWhenAboveLimit() {
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(Int.MAX_VALUE, 100))
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun removesOldestEntriesOnlyAboveConfiguredLimit() {
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(10, 10))
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(11, 10))
        assertFalse(HistoryRetentionPolicy.shouldRemoveOldest(50, 50))
        assertTrue(HistoryRetentionPolicy.shouldRemoveOldest(51, 50))
    }
}
