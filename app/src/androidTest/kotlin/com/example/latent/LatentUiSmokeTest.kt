package com.example.latent

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class LatentUiSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launches_recordScreenVisible() {
        composeRule.onNodeWithText("Record").assertExists()
        composeRule.onNodeWithText("Compete").assertExists()
        composeRule.onNodeWithText("Feed").assertExists()
        composeRule.onNodeWithText("Track").assertExists()
    }
}
