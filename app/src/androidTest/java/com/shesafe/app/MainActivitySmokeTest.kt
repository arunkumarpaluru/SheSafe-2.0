package com.shesafe.app

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-level smoke test: verifies the launcher activity can be created
 * without requiring SMS, location, notification, or camera permissions.
 */
@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {
    @Test
    fun launcherActivityStartsWithoutSensitivePermissions() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals("com.shesafe.app", activity.packageName)
                assertNotNull(activity.window.decorView.rootView)
                assertEquals(false, activity.isFinishing)
            }
        }
    }
}
