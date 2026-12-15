package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceVaultPolicyTest {
    @Test fun photoDimensionsAreBounded() {
        assertTrue(EvidenceVaultPolicy.isValidPhotoDimensions(1, 1))
        assertTrue(EvidenceVaultPolicy.isValidPhotoDimensions(4096, 4096))
        assertFalse(EvidenceVaultPolicy.isValidPhotoDimensions(0, 100))
        assertFalse(EvidenceVaultPolicy.isValidPhotoDimensions(4097, 100))
        assertFalse(EvidenceVaultPolicy.isValidPhotoDimensions(100, -1))
    }

    @Test fun photoAndAudioPayloadsHaveIndependentCaps() {
        assertTrue(EvidenceVaultPolicy.isValidPhotoBytes(EvidenceVaultPolicy.MAX_PHOTO_BYTES))
        assertFalse(EvidenceVaultPolicy.isValidPhotoBytes(EvidenceVaultPolicy.MAX_PHOTO_BYTES + 1))
        assertTrue(EvidenceVaultPolicy.isValidAudioBytes(EvidenceVaultPolicy.MAX_AUDIO_BYTES))
        assertFalse(EvidenceVaultPolicy.isValidAudioBytes(EvidenceVaultPolicy.MAX_AUDIO_BYTES + 1))
        assertFalse(EvidenceVaultPolicy.isValidAudioBytes(0))
    }

    @Test fun encryptedFileSizeRejectsTruncationAndOversizedPayloads() {
        assertFalse(EvidenceVaultPolicy.isValidEncryptedFileSize(0))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedFileSize(64))
        assertTrue(EvidenceVaultPolicy.isValidEncryptedFileSize(65))
        assertTrue(EvidenceVaultPolicy.isValidEncryptedFileSize(EvidenceVaultPolicy.MAX_ENCRYPTED_FILE_BYTES.toLong()))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedFileSize(EvidenceVaultPolicy.MAX_ENCRYPTED_FILE_BYTES.toLong() + 1))
    }

    @Test fun gcmIvLengthMustBeWithinSupportedBounds() {
        assertFalse(EvidenceVaultPolicy.isValidIvSize(0))
        assertFalse(EvidenceVaultPolicy.isValidIvSize(11))
        assertTrue(EvidenceVaultPolicy.isValidIvSize(12))
        assertTrue(EvidenceVaultPolicy.isValidIvSize(16))
        assertFalse(EvidenceVaultPolicy.isValidIvSize(17))
    }
}
