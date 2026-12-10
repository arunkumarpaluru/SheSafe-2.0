package com.shesafe.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainAccessibilityInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun sosEntryPointHasAnExplicitAccessibleDescription() {
        composeRule.onNodeWithContentDescription(
            "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact."
        ).assertIsDisplayed()
    }

    @Test
    fun sosRequiresAnExplicitConfirmationBeforeStarting() {
        composeRule.onNodeWithContentDescription(
            "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact."
        ).performClick()

        composeRule.onNodeWithText("Send emergency alert?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()
        composeRule.onNodeWithText("Send now").assertIsDisplayed()
    }

    @Test
    fun permissionCenterOffersIndividualRequests() {
        composeRule.onNodeWithText("Profile").performClick()
        composeRule.onNodeWithText("Permission center").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Request").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Request feature permissions").fetchSemanticsNodes().isEmpty())
    }
    @Test
    fun emergencyActionStatusIsExposedAsALiveAnnouncement() {
        composeRule.onNodeWithContentDescription("Emergency action status")
            .assertIsDisplayed()
    }

    @Test
    fun dismissingCountdownWithBackAnnouncesThatNoAlertWasSent() {
        composeRule.activityRule.scenario.onActivity { activity ->
            SecureStorage.preferences(activity).edit().putInt("sos_countdown_seconds", 5).commit()
        }
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(
            "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact."
        ).performClick()
        composeRule.onNodeWithText("Start countdown").performClick()
        composeRule.onNodeWithText("SOS starts in 5 seconds").assertIsDisplayed()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SOS cancelled before sending. No alert was sent.")
            .assertIsDisplayed()
    }

    @Test
    fun trustedContactActionsHaveContactSpecificAccessibleLabels() {
        composeRule.onNodeWithText("SOS").performClick()
        composeRule.onNodeWithText("Contact name (max 60 characters)")
            .performTextInput("Asha")
        composeRule.onNodeWithText("Phone with country code")
            .performTextInput("+919876543210")
        composeRule.onNodeWithText("＋  Add trusted contact").performClick()

        composeRule.onNodeWithText("Contact name (max 60 characters)")
            .performTextInput("Mira")
        composeRule.onNodeWithText("Phone with country code")
            .performTextInput("+919876543211")
        composeRule.onNodeWithText("＋  Add trusted contact").performClick()

        composeRule.onNodeWithContentDescription("Asha, +919876543210")
            .assertIsDisplayed()
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Primary contact") }
        composeRule.onNodeWithContentDescription("Mira, +919876543211")
            .assertIsDisplayed()
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Not primary contact") }
        composeRule.onNodeWithContentDescription("Remove Asha from trusted contacts")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Make Mira primary contact")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithContentDescription("Asha, +919876543210")
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Not primary contact") }
        composeRule.onNodeWithContentDescription("Mira, +919876543211")
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Primary contact") }
        composeRule.onNodeWithContentDescription("Make Asha primary contact")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remove Mira from trusted contacts")
            .assertIsDisplayed()
    }

    @Test
    fun permissionCenterUsesDistinctAccessiblePermissionAndRequestLabels() {
        composeRule.onNodeWithText("Profile").performClick()
        composeRule.onNodeWithText("Permission center").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Camera permission")
            .assertIsDisplayed()
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] in listOf("Granted", "Not granted")) }
        composeRule.onNodeWithContentDescription("Precise location permission")
            .assertIsDisplayed()
            .also { assertTrue(it.fetchSemanticsNode().config[SemanticsProperties.StateDescription] in listOf("Granted", "Not granted")) }
    }

}
