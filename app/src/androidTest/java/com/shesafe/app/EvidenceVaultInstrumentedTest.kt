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
}
