package com.shesafe.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OfflineMbtilesPrivacyInstrumentedTest {
    @Test fun deleteRemovesImportedPackageAndInterruptedImportFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packageFile = File(context.filesDir, "offline-map.mbtiles")
        val interruptedFile = File(context.filesDir, "offline-map.mbtiles.importing")
        packageFile.writeBytes(byteArrayOf(1, 2, 3))
        interruptedFile.writeBytes(byteArrayOf(4, 5, 6))

        assertTrue(OfflineMbtilesStore.delete(context))
        assertFalse(packageFile.exists())
        assertFalse(interruptedFile.exists())
        assertTrue(OfflineMbtilesStore.delete(context))
    }
}
