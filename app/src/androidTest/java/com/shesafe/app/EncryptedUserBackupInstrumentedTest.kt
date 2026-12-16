package com.shesafe.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedUserBackupInstrumentedTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun encryptedArchiveRestoresPreferencesAndRejectsWrongPassphrase() {
        val prefs = context.getSharedPreferences("safety_local_encrypted", Context.MODE_PRIVATE)
        prefs.edit().putString("backup_roundtrip_test", "original-value").commit()
        val archive = EncryptedUserBackup.create(context, "correct horse battery staple".toCharArray())
        assertFalse(archive.isEmpty())
        prefs.edit().putString("backup_roundtrip_test", "changed-value").commit()

        val wrongPassword = runCatching {
            EncryptedUserBackup.restore(context, archive, "incorrect passphrase".toCharArray())
        }
        assertTrue(wrongPassword.isFailure)
        assertEquals("changed-value", prefs.getString("backup_roundtrip_test", null))

        EncryptedUserBackup.restore(context, archive, "correct horse battery staple".toCharArray())
        assertEquals("original-value", prefs.getString("backup_roundtrip_test", null))
        archive.fill(0)
        prefs.edit().remove("backup_roundtrip_test").commit()
    }

    @Test fun rejectsTamperedArchiveWithoutApplyingPreferences() {
        val prefs = context.getSharedPreferences("safety_local_encrypted", Context.MODE_PRIVATE)
        prefs.edit().putString("backup_tamper_test", "current").commit()
        val archive = EncryptedUserBackup.create(context, "correct horse battery staple".toCharArray())
        archive[archive.lastIndex] = (archive.last().toInt() xor 1).toByte()

        val result = runCatching {
            EncryptedUserBackup.restore(context, archive, "correct horse battery staple".toCharArray())
        }
        assertTrue(result.isFailure)
        assertEquals("current", prefs.getString("backup_tamper_test", null))
        archive.fill(0)
        prefs.edit().remove("backup_tamper_test").commit()
    }

    @Test fun rejectsShortPassphrases() {
        val result = runCatching { EncryptedUserBackup.create(context, "too-short".toCharArray()) }
        assertTrue(result.isFailure)
    }
}
