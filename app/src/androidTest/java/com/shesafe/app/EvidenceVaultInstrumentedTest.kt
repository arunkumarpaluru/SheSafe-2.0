package com.shesafe.app

import android.content.Context
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EvidenceVaultInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun encryptedPhotoCanBeLoadedAndDeletedWithVaultReset() {
        EvidenceVault.clearAll(context)
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

        assertTrue(EvidenceVault.savePhoto(context, bitmap))
        val saved = EvidenceVault.list(context).firstOrNull()
        assertNotNull(saved)
        assertNotNull(EvidenceVault.loadPhoto(context, saved!!.file))

        assertTrue(EvidenceVault.clearAll(context))
        assertTrue(EvidenceVault.list(context).isEmpty())
        assertFalse(saved.file.exists())
    }

    @Test
    fun vaultResetRemovesInterruptedTemporaryAudio() {
        val temporary = File(context.cacheDir, "evidence_audio_interrupted.m4a")
        temporary.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(temporary.exists())

        assertTrue(EvidenceVault.clearAll(context))
        assertFalse(temporary.exists())
    }

    @Test
    fun photoLoaderRejectsFilesOutsideTheEvidenceVault() {
        val outside = File(context.cacheDir, "outside_evidence.enc")
        outside.writeBytes(byteArrayOf(12, 1, 2, 3))
        try {
            assertTrue(EvidenceVault.loadPhoto(context, outside) == null)
        } finally {
            outside.delete()
        }
    }
    @Test
    fun rapidEvidenceSavesUseDistinctFilesWithoutChangingCallerAudioBuffer() {
        EvidenceVault.clearAll(context)
        val original = byteArrayOf(3, 1, 4, 1, 5, 9)
        assertTrue(EvidenceVault.saveAudio(context, original))
        assertTrue(EvidenceVault.saveAudio(context, original))
        val saved = EvidenceVault.list(context).filter { it.file.name.startsWith("evidence_audio_") }
        assertTrue("Both rapid saves must be retained as separate files", saved.size >= 2)
        assertTrue(saved.map { it.file.name }.distinct().size >= 2)
        assertTrue("The caller-owned audio buffer must remain unchanged", original.contentEquals(byteArrayOf(3, 1, 4, 1, 5, 9)))
        assertTrue(EvidenceVault.clearAll(context))
    }

    @Test
    fun encryptedAudioCanBeLoadedAndDeleted() {
        EvidenceVault.clearAll(context)
        val original = byteArrayOf(0, 1, 2, 3, 4, 5, 10, 20, 30)

        assertTrue(EvidenceVault.saveAudio(context, original))
        val saved = EvidenceVault.list(context).firstOrNull { it.file.name.startsWith("evidence_audio_") }
        assertNotNull(saved)
        assertTrue(saved!!.file.readBytes().contentEquals(original).not())
        assertTrue(EvidenceVault.loadAudio(context, saved.file)!!.contentEquals(original))

        assertTrue(EvidenceVault.delete(context, saved.file))
        assertTrue(EvidenceVault.list(context).none { it.file == saved.file })
        assertFalse(saved.file.exists())
    }

    @Test
    fun photoLoaderRejectsEncryptedAudioItems() {
        EvidenceVault.clearAll(context)
        assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(7, 6, 5, 4)))
        val audio = EvidenceVault.list(context).first { it.file.name.startsWith("evidence_audio_") }

        assertTrue(EvidenceVault.loadPhoto(context, audio.file) == null)
        assertTrue(EvidenceVault.clearAll(context))
    }

    @Test
    fun audioLoaderRejectsFilesOutsideTheEvidenceVault() {
        val outside = File(context.cacheDir, "evidence_audio_outside.enc")
        outside.writeBytes(byteArrayOf(12, 1, 2, 3))
        try {
            assertTrue(EvidenceVault.loadAudio(context, outside) == null)
        } finally {
            outside.delete()
        }
    }

    @Test
    fun audioLoaderRejectsTruncatedEncryptedFile() {
        EvidenceVault.clearAll(context)
        assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(1, 2, 3, 4)))
        val saved = EvidenceVault.list(context).first { it.file.name.startsWith("evidence_audio_") }
        saved.file.writeBytes(byteArrayOf(12))

        assertTrue(EvidenceVault.loadAudio(context, saved.file) == null)
        assertTrue(EvidenceVault.clearAll(context))
    }

    @Test
    fun audioLoaderRejectsTamperedCiphertext() {
        EvidenceVault.clearAll(context)
        assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(9, 8, 7, 6, 5)))
        val saved = EvidenceVault.list(context).first { it.file.name.startsWith("evidence_audio_") }
        val tampered = saved.file.readBytes()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0x7f).toByte()
        saved.file.writeBytes(tampered)

        assertTrue(EvidenceVault.loadAudio(context, saved.file) == null)
    }

    @Test
    fun retentionKeepsNewestEncryptedEvidenceItems() {
        EvidenceVault.clearAll(context)
        repeat(11) { index ->
            assertTrue(EvidenceVault.saveAudio(context, byteArrayOf(index.toByte(), 2, 3)))
        }
        val saved = EvidenceVault.list(context)
        assertTrue(saved.size >= 11)
        saved.forEachIndexed { index, item ->
            assertTrue(item.file.setLastModified(1_700_000_000_000L + index * 1_000L))
        }
        val oldestFile = EvidenceVault.list(context).minBy { it.capturedAt }.file

        assertTrue(EvidenceVault.applyRetention(context, 10))
        val retained = EvidenceVault.list(context)
        assertTrue(retained.size <= 10)
        assertTrue(retained.none { it.file == oldestFile })
        assertTrue(EvidenceVault.clearAll(context))
    }

    @Test
    fun cleanupRemovesInterruptedPlaintextAudioAndIncompleteWrites() {
        val temporaryAudio = File(context.cacheDir, "evidence_audio_crash.m4a")
        temporaryAudio.writeBytes(byteArrayOf(1, 2, 3))
        val temporaryEncryptedWrite = File(
            context.noBackupFilesDir,
            "evidence_vault/interrupted.enc.tmp"
        )
        temporaryEncryptedWrite.parentFile?.mkdirs()
        temporaryEncryptedWrite.writeBytes(byteArrayOf(4, 5, 6))

        assertTrue(temporaryAudio.exists())
        assertTrue(temporaryEncryptedWrite.exists())
        assertTrue(EvidenceVault.cleanupTemporaryFiles(context))
        assertFalse(temporaryAudio.exists())
        assertFalse(temporaryEncryptedWrite.exists())
    }

}
