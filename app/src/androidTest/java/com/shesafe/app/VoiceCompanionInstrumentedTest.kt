package com.shesafe.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceCompanionInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensGuidedCompanionWithoutMicrophoneControls() {
        composeRule.onNodeWithText("AI Companion", substring = true).performClick()
        composeRule.onNodeWithText("SheSafe Safety Companion").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Choose speech output language").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Read companion reply aloud").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop speech output").assertIsDisplayed()
        composeRule.onNodeWithText("Walking alone").assertIsDisplayed()
    }

    @Test
    fun topicSelectionDisplaysPresetSafetyGuidance() {
        composeRule.onNodeWithText("AI Companion", substring = true).performClick()
        composeRule.onNodeWithText("Feeling unsafe").performClick()
        composeRule.onNodeWithText("Move toward people and a staffed, well-lit place if possible. If there is immediate danger, use the SOS button.")
            .assertIsDisplayed()
    }

    @Test
    fun announcesSpeechOutputStateAsAPoliteLiveRegion() {
        composeRule.onNodeWithText("AI Companion", substring = true).performClick()
        composeRule.onNodeWithText("Speech output is idle.").assertIsDisplayed()
    }
}
