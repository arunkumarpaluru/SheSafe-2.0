package com.shesafe.app

import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppPinGateInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val prefs by lazy {
        SecureStorage.preferences(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    @Before
    fun clearPinState() {
        prefs.edit()
            .remove("emergency_pin_salt")
            .remove("emergency_pin_hash")
            .remove("duress_pin_salt")
            .remove("duress_pin_hash")
            .remove("pin_failed_attempts")
            .remove("pin_locked_until")
            .commit()
    }

    @After
    fun clearPinStateAfterTest() {
        prefs.edit()
            .remove("emergency_pin_salt")
            .remove("emergency_pin_hash")
            .remove("duress_pin_salt")
            .remove("duress_pin_hash")
            .remove("pin_failed_attempts")
            .remove("pin_locked_until")
            .commit()
    }

    private fun savePin(prefix: String, value: String) {
        val verifier = EmergencyPinSecurity.createVerifier(value.toCharArray())
        prefs.edit()
            .putString("${prefix}_pin_salt", Base64.encodeToString(verifier.salt, Base64.NO_WRAP))
            .putString("${prefix}_pin_hash", Base64.encodeToString(verifier.hash, Base64.NO_WRAP))
            .commit()
    }

    private fun showGate(duressCalls: AtomicInteger, emergencyCalls: AtomicInteger) {
        composeRule.setContent {
            AppPinGate(
                onDuressTriggered = { duressCalls.incrementAndGet() },
                onEmergency = { emergencyCalls.incrementAndGet() }
            ) {
                Text("Unlocked safety dashboard")
            }
        }
    }

    private fun enterPin(value: String) {
        composeRule.onNodeWithText("Emergency PIN").performTextInput(value)
        composeRule.onNodeWithText("Unlock SheSafe").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun regularPinUnlocksWithoutInvokingDuressAction() {
        savePin("emergency", "246810")
        savePin("duress", "135790")
        val duressCalls = AtomicInteger()
        val emergencyCalls = AtomicInteger()
        showGate(duressCalls, emergencyCalls)

        enterPin("246810")

        composeRule.onNodeWithText("Unlocked safety dashboard").assertIsDisplayed()
        assertEquals(0, duressCalls.get())
        assertEquals(0, emergencyCalls.get())
    }

    @Test
    fun duressPinUnlocksAndInvokesConfiguredSosCallbackOnce() {
        savePin("emergency", "246810")
        savePin("duress", "135790")
        val duressCalls = AtomicInteger()
        val emergencyCalls = AtomicInteger()
        showGate(duressCalls, emergencyCalls)

        enterPin("135790")

        composeRule.onNodeWithText("Unlocked safety dashboard").assertIsDisplayed()
        assertEquals(1, duressCalls.get())
        assertEquals(0, emergencyCalls.get())
    }

    @Test
    fun emergencyActionRemainsAvailableWithoutUnlocking() {
        savePin("emergency", "246810")
        val duressCalls = AtomicInteger()
        val emergencyCalls = AtomicInteger()
        showGate(duressCalls, emergencyCalls)

        composeRule.onNodeWithText("SheSafe is locked").assertIsDisplayed()
        composeRule.onNodeWithText("Emergency SOS without unlocking").performClick()

        composeRule.onNodeWithText("SheSafe is locked").assertIsDisplayed()
        assertEquals(0, duressCalls.get())
        assertEquals(1, emergencyCalls.get())
    }

    @Test
    fun lockoutBlocksBothRegularAndDuressPinCallbacks() {
        savePin("emergency", "246810")
        savePin("duress", "135790")
        val duressCalls = AtomicInteger()
        val emergencyCalls = AtomicInteger()
        showGate(duressCalls, emergencyCalls)

        repeat(5) {
            composeRule.onNodeWithText("Emergency PIN").performTextInput("000000")
            composeRule.onNodeWithText("Unlock SheSafe").performClick()
            composeRule.waitForIdle()
        }
        enterPin("135790")

        composeRule.onNodeWithText("SheSafe is locked").assertIsDisplayed()
        composeRule.onNodeWithText("PIN entry is locked", substring = true).assertIsDisplayed()
        assertEquals(0, duressCalls.get())
        assertEquals(0, emergencyCalls.get())
    }
}
