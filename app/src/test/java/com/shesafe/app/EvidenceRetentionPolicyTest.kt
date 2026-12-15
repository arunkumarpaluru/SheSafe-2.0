package com.shesafe.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class EvidenceRetentionPolicyTest {
    @Test
    fun retainsNewestItemsAndSelectsOldestForDeletion() {
        val items = (1L..5L).map { EvidenceVault.EvidenceItem(File("evidence_$it.enc"), it) }
        val deleted = EvidenceRetentionPolicy.filesToDelete(items, 3)
        assertEquals(listOf(2L, 1L), deleted.map { it.capturedAt })
    }

    @Test
    fun rejectsNonPositiveRetentionLimit() {
        val items = listOf(EvidenceVault.EvidenceItem(File("evidence.enc"), 1L))
        listOf(0, -1).forEach { limit ->
            try {
                EvidenceRetentionPolicy.filesToDelete(items, limit)
                throw AssertionError("Expected invalid retention limit to be rejected")
            } catch (_: IllegalArgumentException) {
                // Invalid retention settings must never silently delete all evidence.
            }
        }
    }

    @Test
    fun deletesAllItemsOlderThanZeroRetainedOnlyWhenPositiveLimitIsValid() {
        val items = (1L..3L).map { EvidenceVault.EvidenceItem(File("evidence_$it.enc"), it) }
        assertEquals(listOf(2L, 1L), EvidenceRetentionPolicy.filesToDelete(items, 1).map { it.capturedAt })
    }

    @Test
    fun doesNotDeleteWhenWithinLimit() {
        val items = listOf(EvidenceVault.EvidenceItem(File("evidence.enc"), 1L))
        assertEquals(emptyList<EvidenceVault.EvidenceItem>(), EvidenceRetentionPolicy.filesToDelete(items, 10))
    }
}
