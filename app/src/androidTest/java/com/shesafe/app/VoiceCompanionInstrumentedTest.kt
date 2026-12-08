package com.shesafe.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
    fun opensVoiceCompanionAndExposesAccessibleControls() {
        composeRule.onNodeWithContentDescription("AI Companion. Voice check-in").performClick()
        composeRule.onNodeWithText("SheSafe Voice Companion").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Choose voice language").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Start voice check-in").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Read companion reply aloud").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop voice recognition and speech output").assertIsDisplayed()
    }

    @Test
    fun languageSelectorContainsConfiguredLanguageOptions() {
        composeRule.onNodeWithContentDescription("AI Companion. Voice check-in").performClick()
        composeRule.onNodeWithContentDescription("Choose voice language").performClick()
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithText("Hindi").assertIsDisplayed()
        composeRule.onNodeWithText("Telugu").assertIsDisplayed()
        composeRule.onNodeWithText("Tamil").assertIsDisplayed()
    }
    @Test
    fun announcesSpeechOutputStateAsAPoliteLiveRegion() {
        composeRule.onNodeWithContentDescription("AI Companion. Voice check-in").performClick()
        composeRule.onNodeWithText("Speech output is idle.").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        )
    }

}
