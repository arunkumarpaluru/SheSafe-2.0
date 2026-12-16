package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceVaultPolicyTest {
    @Test fun plaintextMustBeNonEmptyAndWithinMemoryBound() {
        assertFalse(EvidenceVaultPolicy.isAllowedPlaintextSize(0))
        assertTrue(EvidenceVaultPolicy.isAllowedPlaintextSize(1))
        assertTrue(EvidenceVaultPolicy.isAllowedPlaintextSize(EvidenceVaultPolicy.MAX_PLAINTEXT_BYTES))
        assertFalse(EvidenceVaultPolicy.isAllowedPlaintextSize(EvidenceVaultPolicy.MAX_PLAINTEXT_BYTES + 1))
    }

    @Test fun encryptedFileSizeIsValidatedBeforeReading() {
        assertFalse(EvidenceVaultPolicy.isAllowedEncryptedFileSize(0))
        assertFalse(EvidenceVaultPolicy.isAllowedEncryptedFileSize(28))
        assertTrue(EvidenceVaultPolicy.isAllowedEncryptedFileSize(29))
        assertTrue(EvidenceVaultPolicy.isAllowedEncryptedFileSize(EvidenceVaultPolicy.MAX_ENCRYPTED_BYTES))
        assertFalse(EvidenceVaultPolicy.isAllowedEncryptedFileSize(EvidenceVaultPolicy.MAX_ENCRYPTED_BYTES + 1))
    }
}
