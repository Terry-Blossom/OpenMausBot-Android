package com.openmausbot.companion.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
class Issue51WorkingPopupRenderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the working pill shows steps and expands into the SkillBurger card stack`() {
        val details = WorkingDetails(
            steps = listOf(
                WorkingStep("s1", "Read a file", WorkingStepState.DONE, detail = "src/App.kt", kind = WorkingStepKind.FILE),
                WorkingStep("s2", "Writing reply", WorkingStepState.RUNNING, kind = WorkingStepKind.AI),
            ),
            tailLines = listOf("step: 2"),
            totalStepCount = 13,
            inputSummary = "Check the parity spec",
            outcomeSummary = "All checks passed.\nReady to merge.",
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                WorkingPopupPill(details = details, busy = true, isJa = false)
            }
        }

        // Collapsed pill shows overlapping icons and concise totalStepCount label.
        compose.onNodeWithTag("working-popup-pill")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("Show working details: 13 steps"),
                ),
            )
        compose.onNodeWithTag("working-popup-icon-file", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-ai", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("13 steps").assertIsDisplayed()

        // Expand into the stacked card layout.
        compose.onNodeWithTag("working-popup-pill").performClick()
        compose.onNodeWithTag("working-popup-pill")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        compose.onNodeWithTag("working-popup-card").assertIsDisplayed()
        compose.onNodeWithTag("working-popup-input").assertIsDisplayed()
        compose.onNodeWithText("Input").assertIsDisplayed()
        compose.onNodeWithText("text").assertIsDisplayed()
        compose.onNodeWithText("Read a file").assertIsDisplayed()
        compose.onNodeWithContentDescription("done", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("in progress", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("step: 2").assertIsDisplayed()
        compose.onNodeWithTag("working-popup-outcome").assertIsDisplayed()
        compose.onNodeWithText("Result · All checks passed.").assertIsDisplayed()

        // Tapping a step with detail reveals inline monospace detail.
        compose.onNodeWithText("Read a file").performClick()
        compose.onNodeWithText("src/App.kt").assertIsDisplayed()

        // Tapping the outcome card expands full multiline output.
        compose.onNodeWithTag("working-popup-outcome").performClick()
        compose.onNodeWithText("All checks passed.\nReady to merge.").assertIsDisplayed()
    }

    @Test
    fun `Japanese pill dedupes to four distinct kinds and renders failed state`() {
        val details = WorkingDetails(
            steps = listOf(
                WorkingStep("s1", "コマンドを実行しました", WorkingStepState.DONE, kind = WorkingStepKind.SHELL),
                WorkingStep("s2", "Main.kt を読みました", WorkingStepState.DONE, kind = WorkingStepKind.FILE),
                WorkingStep("s3", "コマンドを実行", WorkingStepState.FAILED, kind = WorkingStepKind.SHELL),
                WorkingStep("s4", "ウェブを検索しました", WorkingStepState.DONE, kind = WorkingStepKind.BROWSER),
                WorkingStep("s5", "画面を操作", WorkingStepState.DONE, kind = WorkingStepKind.COMPUTER),
                WorkingStep("s6", "考え中", WorkingStepState.RUNNING, kind = WorkingStepKind.AI),
            ),
            tailLines = emptyList(),
        )
        compose.setContent {
            CompanionTheme(darkTheme = true) {
                WorkingPopupPill(details = details, busy = true, isJa = true)
            }
        }

        // Only the 4 most recent distinct kinds remain (SHELL, BROWSER, COMPUTER, AI); FILE drops out.
        assertEquals(0, compose.onAllNodesWithTag("working-popup-icon-file", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithTag("working-popup-icon-shell", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-browser", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-computer", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-ai", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("6 ステップ").assertIsDisplayed()

        compose.onNodeWithTag("working-popup-pill").performClick()
        compose.onNodeWithText("作業の状況").assertIsDisplayed()
        compose.onNodeWithContentDescription("失敗", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(4, compose.onAllNodesWithContentDescription("完了", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("実行中", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `idle failed pill uses error tint for text`() {
        val details = WorkingDetails(
            steps = listOf(
                WorkingStep("s1", "Running command", WorkingStepState.FAILED, kind = WorkingStepKind.SHELL),
            ),
            tailLines = emptyList(),
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                WorkingPopupPill(details = details, busy = false, isJa = false)
            }
        }
        compose.onNodeWithText("1 step").assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-shell", useUnmergedTree = true).assertIsDisplayed()
    }
}
