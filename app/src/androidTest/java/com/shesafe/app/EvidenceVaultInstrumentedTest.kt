package com.shesafe.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EvidenceVaultInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun audioRoundTripIsEncryptedAndCanBeDeleted() {
        val before = EvidenceVault.list(context).map { it.file.canonicalPath }.toSet()
        val payload = "private evidence audio payload".toByteArray(Charsets.UTF_8)

        assertTrue(EvidenceVault.saveAudio(context, payload))
        val item = EvidenceVault.list(context).firstOrNull {
            it.file.name.startsWith("evidence_audio_") && it.file.canonicalPath !in before
        }
        assertNotNull(item)
        item!!
        val stored = item.file.readBytes()
        assertFalse(String(stored, Charsets.UTF_8).contains("private evidence audio payload"))
        stored.fill(0)

        val restored = EvidenceVault.loadAudio(context, item.file)
        assertNotNull(restored)
        assertTrue(payload.contentEquals(restored))
        restored!!.fill(0)
        payload.fill(0)

        assertTrue(EvidenceVault.delete(context, item.file))
        assertNull(EvidenceVault.loadAudio(context, item.file))
    }

    @Test
    fun photoRoundTripPreservesImageDimensionsAndCanBeDeleted() {
        val before = EvidenceVault.list(context).map { it.file.canonicalPath }.toSet()
        val bitmap = Bitmap.createBitmap(24, 16, Bitmap.Config.ARGB_8888)
        try {
            assertTrue(EvidenceVault.savePhoto(context, bitmap))
        } finally {
            bitmap.recycle()
        }
        val item = EvidenceVault.list(context).firstOrNull {
            it.file.name.startsWith("evidence_") &&
                !it.file.name.startsWith("evidence_audio_") &&
                it.file.canonicalPath !in before
        }
        assertNotNull(item)
        item!!
        val restored = EvidenceVault.loadPhoto(context, item.file)
        assertNotNull(restored)
        assertEquals(24, restored!!.width)
        assertEquals(16, restored.height)
        restored.recycle()
        assertTrue(EvidenceVault.delete(context, item.file))
    }

    @Test
    fun vaultRejectsFilesOutsidePrivateEvidenceDirectory() {
        val outside = File(context.cacheDir, "evidence_audio_outside.enc")
        outside.writeText("not encrypted evidence")
        try {
            assertNull(EvidenceVault.loadAudio(context, outside))
            assertFalse(EvidenceVault.delete(context, outside))
        } finally {
            outside.delete()
        }
    }

    @Test
    fun audioSizeLimitIsEnforcedBeforeEncryption() {
        val oversized = ByteArray(20 * 1024 * 1024 + 1)
        try {
            assertFalse(EvidenceVault.saveAudio(context, oversized))
        } finally {
            oversized.fill(0)
        }
    }
}
