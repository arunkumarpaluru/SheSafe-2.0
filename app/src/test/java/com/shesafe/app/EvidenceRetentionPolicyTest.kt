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
    fun doesNotDeleteWhenWithinLimit() {
        val items = listOf(EvidenceVault.EvidenceItem(File("evidence.enc"), 1L))
        assertEquals(emptyList<EvidenceVault.EvidenceItem>(), EvidenceRetentionPolicy.filesToDelete(items, 10))
    }
}
