package com.shesafe.app

/** Pure retention ordering policy for encrypted evidence items. */
object EvidenceRetentionPolicy {
    fun filesToDelete(items: List<EvidenceVault.EvidenceItem>, limit: Int): List<EvidenceVault.EvidenceItem> {
        require(limit > 0)
        return items.sortedByDescending { it.capturedAt }
            .drop(limit)
    }
}
