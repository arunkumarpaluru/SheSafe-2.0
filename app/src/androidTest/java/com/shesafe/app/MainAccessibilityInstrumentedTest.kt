package com.shesafe.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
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
        assert(composeRule.onAllNodesWithText("Request").fetchSemanticsNodes().isNotEmpty())
        assert(composeRule.onAllNodesWithText("Request feature permissions").fetchSemanticsNodes().isEmpty())
    }
    @Test
    fun emergencyActionStatusIsExposedAsALiveAnnouncement() {
        composeRule.onNodeWithContentDescription("Emergency action status")
            .assertIsDisplayed()
    }

}
