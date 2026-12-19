package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression for issue #55: the jump to latest control (and every other follow
 * path) must land on the true bottom of a tall last message, not pin its top to
 * the top of the viewport. Both follow paths are driven against a real
 * LazyColumn so the clamping and bottom content padding are LazyList's own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class ChatScrollBottomTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private val itemCount = 12
    private val lastHeight = 3000.dp
    private val bottomPadding = 12.dp

    @Test
    fun `animated jump to bottom lands on the bottom of a tall last item`() {
        assertLandsOnTrueBottom(animated = true)
    }

    @Test
    fun `instant follow to bottom lands on the bottom of a tall last item`() {
        assertLandsOnTrueBottom(animated = false)
    }

    private fun assertLandsOnTrueBottom(animated: Boolean) {
        lateinit var state: LazyListState
        lateinit var scope: CoroutineScope
        compose.setContent {
            state = rememberLazyListState()
            scope = rememberCoroutineScope()
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().testTag("list"),
                contentPadding = PaddingValues(top = 64.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(itemCount) { index ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (index == itemCount - 1) lastHeight else 80.dp),
                    )
                }
            }
        }
        compose.waitForIdle()
        assertTrue(state.canScrollForward, "fixture should start with room to scroll down")

        compose.runOnIdle {
            scope.launch {
                if (animated) state.animateScrollToBottom(itemCount)
                else state.scrollToBottom(itemCount)
            }
        }
        compose.waitUntil(5_000) { !state.canScrollForward }
        compose.waitForIdle()

        val info = compose.runOnIdle { state.layoutInfo }
        val last = info.visibleItemsInfo.last()
        assertEquals(itemCount - 1, last.index)
        assertTrue(info.afterContentPadding > 0, "fixture should carry bottom content padding")
        val expectedBottom = info.viewportEndOffset - info.afterContentPadding
        assertEquals(
            expectedBottom.toFloat(),
            (last.offset + last.size).toFloat(),
            absoluteTolerance = 1f,
            message = "last item bottom should sit on the bottom content padding, not its own top",
        )
        assertTrue(last.offset < 0, "tall last item should start above the viewport, was ${last.offset}")
    }
}
