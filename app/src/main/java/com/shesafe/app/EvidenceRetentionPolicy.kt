package com.shesafe.app

/** Pure retention ordering policy for encrypted evidence items. */
object EvidenceRetentionPolicy {
    fun filesToDelete(items: List<EvidenceVault.EvidenceItem>, limit: Int): List<EvidenceVault.EvidenceItem> {
        require(limit > 0)
        return items.sortedWith(
            compareByDescending<EvidenceVault.EvidenceItem> { it.capturedAt }
                .thenBy { it.file.name }
        ).drop(limit)
    }
}
