package com.openmausbot.companion.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Issue51WorkingPopupRenderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the working pill shows steps and expands into the step card`() {
        val details = WorkingDetails(
            steps = listOf(
                WorkingStep("s1", "Reading file", WorkingStepState.DONE),
                WorkingStep("s2", "Writing reply", WorkingStepState.RUNNING),
            ),
            tailLines = listOf("step: 2"),
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                WorkingPopupPill(details = details, busy = true, isJa = false)
            }
        }
        compose.onNodeWithText("2 steps").assertIsDisplayed()
        compose.onNodeWithText("Writing reply").performClick()
        compose.onNodeWithText("Working steps").assertIsDisplayed()
        compose.onNodeWithText("Reading file").assertIsDisplayed()
    }
}
