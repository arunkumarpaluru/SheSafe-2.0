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


    @Test fun totalStorageQuotaRejectsNegativeAndOverflowingSizes() {
        assertTrue(EvidenceVaultPolicy.canStoreAdditionalBytes(0, 1))
        assertTrue(EvidenceVaultPolicy.canStoreAdditionalBytes(
            EvidenceVaultPolicy.MAX_TOTAL_STORAGE_BYTES - 1, 1
        ))
        assertFalse(EvidenceVaultPolicy.canStoreAdditionalBytes(-1, 1))
        assertFalse(EvidenceVaultPolicy.canStoreAdditionalBytes(0, 0))
        assertFalse(EvidenceVaultPolicy.canStoreAdditionalBytes(
            EvidenceVaultPolicy.MAX_TOTAL_STORAGE_BYTES, 1
        ))
        assertFalse(EvidenceVaultPolicy.canStoreAdditionalBytes(
            Long.MAX_VALUE, 1
        ))
    }


    @Test fun temporaryAudioCleanupMatchesOnlyBoundedAppOwnedNames() {
        assertTrue(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345_550e8400.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("other_audio_12345.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345.enc"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_" + "x".repeat(200) + ".m4a"))
    }

    @Test fun gcmIvLengthMustBeWithinSupportedBounds() {
        assertFalse(EvidenceVaultPolicy.isValidIvSize(0))
        assertFalse(EvidenceVaultPolicy.isValidIvSize(11))
        assertTrue(EvidenceVaultPolicy.isValidIvSize(12))
        assertTrue(EvidenceVaultPolicy.isValidIvSize(16))
        assertFalse(EvidenceVaultPolicy.isValidIvSize(17))
    }
    @Test fun temporaryAudioCleanupAcceptsOnlyTimestampBasedAppFilenames() {
        assertTrue(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_1234567890123456789.m4a"))
        assertTrue(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345_550e8400-e29b-41d4-a716-446655440000.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_interrupted.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345678901234567890.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345/other.m4a"))
    }

    @Test fun encryptedAudioNameRequiresTimestampAndVersionFourUuid() {
        assertTrue(EvidenceVaultPolicy.isEncryptedAudioFileName(
            "evidence_audio_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"
        ))
        assertFalse(EvidenceVaultPolicy.isEncryptedAudioFileName("evidence_photo_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"))
        assertFalse(EvidenceVaultPolicy.isEncryptedAudioFileName("evidence_audio_1760000000000_invalid.enc"))
        assertFalse(EvidenceVaultPolicy.isEncryptedAudioFileName("evidence_audio_1760000000000_550e8400-e29b-11d4-a716-446655440000.enc"))
    }

    @Test fun encryptedEvidenceNamesMustMatchGeneratedPhotoOrAudioPattern() {
        assertTrue(EvidenceVaultPolicy.isEncryptedEvidenceFileName(
            "evidence_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"
        ))
        assertTrue(EvidenceVaultPolicy.isEncryptedEvidenceFileName(
            "evidence_audio_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"
        ))
        assertFalse(EvidenceVaultPolicy.isEncryptedEvidenceFileName("evidence_backup.enc"))
        assertFalse(EvidenceVaultPolicy.isEncryptedEvidenceFileName("evidence_1760000000000_bad-id.enc"))
        assertFalse(EvidenceVaultPolicy.isEncryptedEvidenceFileName("evidence_audio_1760000000000_bad-id.enc"))
    }

    @Test fun encryptedPhotoAndAudioUseTheirOwnMaximumByteLimits() {
        val overhead = EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES.toLong()
        assertTrue(EvidenceVaultPolicy.isValidEncryptedPhotoFileSize(EvidenceVaultPolicy.MAX_PHOTO_BYTES.toLong() + overhead))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedPhotoFileSize(EvidenceVaultPolicy.MAX_PHOTO_BYTES.toLong() + overhead + 1L))
        assertTrue(EvidenceVaultPolicy.isValidEncryptedAudioFileSize(EvidenceVaultPolicy.MAX_AUDIO_BYTES.toLong() + overhead))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedAudioFileSize(EvidenceVaultPolicy.MAX_AUDIO_BYTES.toLong() + overhead + 1L))
    }

    @Test fun encryptedMediaSizesMustExceedEncryptionOverhead() {
        assertFalse(EvidenceVaultPolicy.isValidEncryptedPhotoFileSize(EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES.toLong()))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedAudioFileSize(EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES.toLong()))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedPhotoFileSize(0L))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedAudioFileSize(-1L))
    }

    @Test fun temporaryAudioCacheTimestampHasNineteenDigitUpperBound() {
        assertTrue(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_1234567890123456789.m4a"))
        assertFalse(EvidenceVaultPolicy.isTemporaryAudioFileName("evidence_audio_12345678901234567890.m4a"))
    }


    @Test fun encryptedEvidenceValidationUsesTheMatchingMediaLimit() {
        val overhead = EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES.toLong()
        val photo = "evidence_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"
        val audio = "evidence_audio_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc"

        assertTrue(EvidenceVaultPolicy.isValidEncryptedEvidenceFile(
            photo, EvidenceVaultPolicy.MAX_PHOTO_BYTES.toLong() + overhead
        ))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedEvidenceFile(
            photo, EvidenceVaultPolicy.MAX_PHOTO_BYTES.toLong() + overhead + 1L
        ))
        assertTrue(EvidenceVaultPolicy.isValidEncryptedEvidenceFile(
            audio, EvidenceVaultPolicy.MAX_AUDIO_BYTES.toLong() + overhead
        ))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedEvidenceFile(
            audio, EvidenceVaultPolicy.MAX_AUDIO_BYTES.toLong() + overhead + 1L
        ))
    }

    @Test fun encryptedEvidenceValidationRejectsUnknownNamesAndTruncatedFiles() {
        assertFalse(EvidenceVaultPolicy.isValidEncryptedEvidenceFile("evidence_backup.enc", 1024L))
        assertFalse(EvidenceVaultPolicy.isValidEncryptedEvidenceFile(
            "evidence_1760000000000_550e8400-e29b-41d4-a716-446655440000.enc",
            EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES.toLong()
        ))
    }

}
