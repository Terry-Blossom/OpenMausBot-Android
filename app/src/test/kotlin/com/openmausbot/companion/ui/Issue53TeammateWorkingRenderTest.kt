package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.core.HandoffForPerson
import com.openmausbot.companion.core.HandoffState
import com.openmausbot.companion.core.HandoffStatus
import com.openmausbot.companion.core.HandoffWaitingOn
import com.openmausbot.companion.core.TeammatePopupState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Issue53TeammateWorkingRenderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `teammate hand-off pill shows the pair and expands into done-when details`() {
        val state = TeammatePopupState(
            requester = "Scout",
            target = "Nova",
            handoff = HandoffStatus(
                id = "h-1",
                state = HandoffState.WORKING,
                at = 1.0,
                doneWhen = "All tests pass",
            ),
            doneWhen = "All tests pass",
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                TeammateWorkingPill(state = state, isJa = false)
            }
        }
        compose.onNodeWithText("Scout ←→ Nova Working").assertIsDisplayed()
        compose.onNodeWithText("Scout ←→ Nova Working").performClick()
        compose.onNodeWithText("Teammate hand-off").assertIsDisplayed()
        compose.onNodeWithText("Done when: All tests pass").assertIsDisplayed()
        // Collapses back to the pill.
        compose.onNodeWithText("Scout ←→ Nova Working").performClick()
        compose.onNodeWithText("Teammate hand-off").assertDoesNotExist()
    }

    @Test
    fun `teammate pill uses the Japanese waiting-on wording and done-when expansion`() {
        val state = TeammatePopupState(
            requester = "Scout",
            target = "Nova",
            handoff = HandoffStatus(
                id = "h-2",
                state = HandoffState.WAITING,
                at = 2.0,
                waitingOn = HandoffWaitingOn(kind = "bot", name = "Kai"),
            ),
            doneWhen = "すべてのテストが通る",
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                TeammateWorkingPill(state = state, isJa = true)
            }
        }
        compose.onNodeWithText("Scout ←→ Nova Kai 待ち").assertIsDisplayed()
        compose.onNodeWithText("Scout ←→ Nova Kai 待ち").performClick()
        compose.onNodeWithText("チームメイトの作業").assertIsDisplayed()
        compose.onNodeWithText("完了の条件：すべてのテストが通る").assertIsDisplayed()
    }

    @Test
    fun `teammates working header chip uses the desktop wording in both languages`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Column {
                    TeammatesWorkingChip(isJa = true)
                    TeammatesWorkingChip(isJa = false)
                }
            }
        }
        compose.onNodeWithText("チームメイトが作業中").assertIsDisplayed()
        compose.onNodeWithText("Teammates working").assertIsDisplayed()
    }

    @Test
    fun `handoff badge renders the desktop state and for-person suffix`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Column {
                    HandoffStatusBadge(
                        handoff = HandoffStatus(
                            id = "h-3",
                            state = HandoffState.DONE,
                            at = 3.0,
                            forPerson = HandoffForPerson(name = "Nova", isPrivate = true),
                        ),
                        isJa = true,
                    )
                    HandoffStatusBadge(
                        handoff = HandoffStatus(
                            id = "h-4",
                            state = HandoffState.FAILED,
                            at = 4.0,
                            why = "timed out",
                        ),
                        isJa = false,
                    )
                }
            }
        }
        compose.onNodeWithText("完了 · Nova 宛て（非公開）").assertIsDisplayed()
        compose.onNodeWithText("Failed: timed out").assertIsDisplayed()
    }
}
