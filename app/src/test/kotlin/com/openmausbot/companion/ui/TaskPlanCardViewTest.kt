package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.core.PlanCard
import com.openmausbot.companion.core.PlanCardStep
import com.openmausbot.companion.core.PlanProgress
import com.openmausbot.companion.core.PlanState
import com.openmausbot.companion.core.PlanStepState
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp-xhdpi")
class TaskPlanCardViewTest {
    @get:Rule
    val compose = createComposeRule()

    private fun card(
        state: PlanState,
        marks: List<PlanStepState>,
        progress: PlanProgress = PlanProgress.DETERMINATE,
        title: String = "Scout's plan",
        isJa: Boolean = false,
    ): PlanCard = PlanCard(
        state = state,
        steps = marks.mapIndexed { index, mark -> PlanCardStep("Step ${index + 1}", mark) },
        done = marks.count { it == PlanStepState.COMPLETED },
        total = marks.size,
        progress = progress,
    )

    private fun show(card: PlanCard, title: String = "Scout's plan", isJa: Boolean = false) {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    TaskPlanCardView(title = title, card = card, isJa = isJa)
                }
            }
        }
    }

    @Test
    fun `names where a running plan stands with its progress in words and a bar`() {
        show(card(PlanState.RUNNING, listOf(PlanStepState.COMPLETED, PlanStepState.RUNNING, PlanStepState.PENDING)))

        compose.onNodeWithText("Scout's plan").assertIsDisplayed()
        compose.onNodeWithText("Running").assertIsDisplayed()
        compose.onNodeWithText("1 of 3 steps completed").assertIsDisplayed()
        compose.onNodeWithText("33%").assertIsDisplayed()
        compose.onNodeWithText("Step 1").assertIsDisplayed()
        compose.onNodeWithText("Step 2").assertIsDisplayed()
        compose.onNodeWithText("Step 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Plan progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(1f, 0f..3f)))
        compose.onNodeWithContentDescription("Show every step").assertDoesNotExist()
    }

    @Test
    fun `says a step that did not finish in words not only by its mark`() {
        show(card(PlanState.STOPPED, listOf(PlanStepState.COMPLETED, PlanStepState.STOPPED, PlanStepState.PENDING)))
        compose.onNodeWithText("Stopped").assertIsDisplayed()
        compose.onNodeWithText("Not finished").assertIsDisplayed()
    }

    @Test
    fun `a failed plan keeps its failed chip and step words`() {
        show(card(PlanState.FAILED, listOf(PlanStepState.COMPLETED, PlanStepState.FAILED, PlanStepState.PENDING)))
        compose.onAllNodesWithText("Failed").assertCountEquals(2)
    }

    @Test
    fun `rests a finished plan as one line with its steps behind an expand button`() {
        show(card(PlanState.COMPLETED, listOf(PlanStepState.COMPLETED, PlanStepState.COMPLETED)))
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithText("2 of 2 steps").assertIsDisplayed()
        compose.onNodeWithText("Step 1").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show every step").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "collapsed"))

        compose.onNodeWithContentDescription("Show every step").performClick()
        compose.onNodeWithText("2 of 2 steps completed").assertIsDisplayed()
        compose.onNodeWithText("Step 1").assertIsDisplayed()
        compose.onNodeWithText("Step 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Show every step")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "expanded"))

        compose.onNodeWithContentDescription("Show every step").performClick()
        compose.onNodeWithText("Step 1").assertDoesNotExist()
    }

    @Test
    fun `shows a long plan's first steps and offers the rest`() {
        show(card(PlanState.RUNNING, List(12) { PlanStepState.PENDING }))
        compose.onAllNodesWithText("Step ", substring = true).assertCountEquals(8)
        compose.onNodeWithText("Show all 12 steps").assertIsDisplayed()
        compose.onNodeWithText("Step 9").assertDoesNotExist()

        compose.onNodeWithText("Show all 12 steps").performClick()
        compose.onAllNodesWithText("Step ", substring = true).assertCountEquals(12)
        compose.onNodeWithText("Step 12").assertIsDisplayed()
        compose.onNodeWithText("Show all 12 steps").assertDoesNotExist()
    }

    @Test
    fun `an indeterminate plan has a bar but no percentage or step count`() {
        show(card(PlanState.RUNNING, emptyList(), progress = PlanProgress.INDETERMINATE))
        compose.onNodeWithText("Running").assertIsDisplayed()
        compose.onNodeWithContentDescription("Plan progress").assertIsDisplayed()
        compose.onAllNodesWithText("steps completed").assertCountEquals(0)
    }

    @Test
    fun `Japanese copy matches the desktop strings`() {
        show(
            card(
                PlanState.RUNNING,
                listOf(PlanStepState.COMPLETED, PlanStepState.RUNNING, PlanStepState.PENDING),
            ),
            title = "Scout のプラン",
            isJa = true,
        )
        compose.onNodeWithText("Scout のプラン").assertIsDisplayed()
        compose.onNodeWithText("実行中").assertIsDisplayed()
        compose.onNodeWithText("3 ステップ中 1 完了").assertIsDisplayed()
        compose.onNodeWithText("33%").assertIsDisplayed()
        compose.onNodeWithContentDescription("プランの進捗").assertIsDisplayed()
    }

    @Test
    fun `copy helpers carry the verified Japanese and English labels`() {
        assertEquals("Scout のプラン", taskPlanTitle("Scout", true))
        assertEquals("Scout's plan", taskPlanTitle("Scout", false))
        assertEquals("実行中", taskPlanChipLabel(PlanState.RUNNING, true))
        assertEquals("Running", taskPlanChipLabel(PlanState.RUNNING, false))
        assertEquals("完了", taskPlanChipLabel(PlanState.COMPLETED, true))
        assertEquals("Done", taskPlanChipLabel(PlanState.COMPLETED, false))
        assertEquals("失敗", taskPlanChipLabel(PlanState.FAILED, true))
        assertEquals("Failed", taskPlanChipLabel(PlanState.FAILED, false))
        assertEquals("停止", taskPlanChipLabel(PlanState.STOPPED, true))
        assertEquals("Stopped", taskPlanChipLabel(PlanState.STOPPED, false))
        assertEquals("未着手", taskPlanStepLabel(PlanStepState.PENDING, true))
        assertEquals("To do", taskPlanStepLabel(PlanStepState.PENDING, false))
        assertEquals("進行中", taskPlanStepLabel(PlanStepState.RUNNING, true))
        assertEquals("In progress", taskPlanStepLabel(PlanStepState.RUNNING, false))
        assertEquals("完了", taskPlanStepLabel(PlanStepState.COMPLETED, true))
        assertEquals("Done", taskPlanStepLabel(PlanStepState.COMPLETED, false))
        assertEquals("失敗", taskPlanStepLabel(PlanStepState.FAILED, true))
        assertEquals("Failed", taskPlanStepLabel(PlanStepState.FAILED, false))
        assertEquals("未完了", taskPlanStepLabel(PlanStepState.STOPPED, true))
        assertEquals("Not finished", taskPlanStepLabel(PlanStepState.STOPPED, false))
        assertEquals("2 ステップ中 1", taskPlanCount(1, 2, true))
        assertEquals("1 of 2 steps", taskPlanCount(1, 2, false))
        assertEquals("2 ステップ中 1 完了", taskPlanCompleted(1, 2, true))
        assertEquals("1 of 2 steps completed", taskPlanCompleted(1, 2, false))
        assertEquals("12 ステップをすべて表示", taskPlanShowAll(12, true))
        assertEquals("Show all 12 steps", taskPlanShowAll(12, false))
        assertEquals("すべてのステップを表示", taskPlanShowStepsLabel(true))
        assertEquals("Show every step", taskPlanShowStepsLabel(false))
    }
}
