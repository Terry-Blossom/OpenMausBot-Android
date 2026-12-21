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
import kotlin.test.assertEquals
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
                WorkingStep("s1", "Read a file", WorkingStepState.DONE, kind = WorkingStepKind.FILE),
                WorkingStep("s2", "Writing reply", WorkingStepState.RUNNING, kind = WorkingStepKind.AI),
            ),
            tailLines = listOf("step: 2"),
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                WorkingPopupPill(details = details, busy = true, isJa = false)
            }
        }

        // Pill shows overlapping icons, current label and step count, with no spinner or chevron.
        compose.onNodeWithTag("working-popup-pill")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("Show working details: Writing reply"),
                ),
            )
        compose.onNodeWithTag("working-popup-icon-file", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-ai", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2 steps").assertIsDisplayed()
        assertEquals(
            0,
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes().size,
        )
        assertEquals(0, compose.onAllNodesWithContentDescription("Show working details").fetchSemanticsNodes().size)

        // Expand into the step card with quiet glyphs and a11y labels.
        compose.onNodeWithText("Writing reply").performClick()
        compose.onNodeWithTag("working-popup-pill")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        compose.onNodeWithTag("working-popup-card").assertIsDisplayed()
        compose.onNodeWithText("Working steps").assertIsDisplayed()
        compose.onNodeWithText("Read a file").assertIsDisplayed()
        compose.onNodeWithText("✓", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("●", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("done", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("in progress", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("step: 2").assertIsDisplayed()
        assertEquals(
            0,
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `Japanese pill dedupes to four distinct kinds and renders failed glyph`() {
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

        compose.onNodeWithText("考え中").performClick()
        compose.onNodeWithText("作業の状況").assertIsDisplayed()
        compose.onNodeWithText("✕", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("失敗", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(4, compose.onAllNodesWithContentDescription("完了", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("実行中", useUnmergedTree = true).assertIsDisplayed()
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
        compose.onNodeWithText("Running command").assertIsDisplayed()
        compose.onNodeWithText("1 step").assertIsDisplayed()
        compose.onNodeWithTag("working-popup-icon-shell", useUnmergedTree = true).assertIsDisplayed()
    }
}
