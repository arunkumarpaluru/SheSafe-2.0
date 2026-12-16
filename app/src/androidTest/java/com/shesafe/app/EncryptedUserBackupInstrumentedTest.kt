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
        val prefs = SecureStorage.preferences(context)
        prefs.edit().putString("contacts", "original-value").putString("remote_location_session_id", "original-device-session").commit()
        val archive = EncryptedUserBackup.create(context, "correct horse battery staple".toCharArray())
        assertFalse(archive.isEmpty())
        prefs.edit().putString("contacts", "changed-value").putString("remote_location_session_id", "keep-this-device-only").commit()

        val wrongPassword = runCatching {
            EncryptedUserBackup.restore(context, archive, "incorrect passphrase".toCharArray())
        }
        assertTrue(wrongPassword.isFailure)
        assertEquals("changed-value", prefs.getString("contacts", null))

        EncryptedUserBackup.restore(context, archive, "correct horse battery staple".toCharArray())
        assertEquals("original-value", prefs.getString("contacts", null))
        assertEquals("keep-this-device-only", prefs.getString("remote_location_session_id", null))
        archive.fill(0)
        prefs.edit().remove("contacts").remove("remote_location_session_id").commit()
    }

    @Test fun rejectsTamperedArchiveWithoutApplyingPreferences() {
        val prefs = SecureStorage.preferences(context)
        prefs.edit().putString("contacts", "before").putString("remote_location_session_id", "must-remain-local").commit()
        val archive = EncryptedUserBackup.create(context, "correct horse battery staple".toCharArray())
        archive[archive.lastIndex] = (archive.last().toInt() xor 1).toByte()

        val result = runCatching {
            EncryptedUserBackup.restore(context, archive, "correct horse battery staple".toCharArray())
        }
        assertTrue(result.isFailure)
        assertEquals("before", prefs.getString("contacts", null))
        assertEquals("must-remain-local", prefs.getString("remote_location_session_id", null))
        archive.fill(0)
        prefs.edit().remove("contacts").remove("remote_location_session_id").commit()
    }

    @Test fun rejectsShortPassphrases() {
        val result = runCatching { EncryptedUserBackup.create(context, "too-short".toCharArray()) }
        assertTrue(result.isFailure)
    }
}
