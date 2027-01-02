package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.permissions.CompanionPermissions
import com.openmausbot.companion.storage.AppLanguage
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the call screen offers once the microphone permission is refused.
 *
 * A denial is permanent until someone changes it in Settings, so the screen
 * must not stop at the warning: it has to put the way out directly under the
 * words, and it has to notice a grant made in Settings when the screen comes
 * back to the foreground. Both are read off the mounted composition — a
 * warning `Text` and a click that never reaches `openAppSettings` would look
 * fine in the source and leave the user stuck on a call that cannot start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
@OptIn(ExperimentalTestApi::class)
class CallScreenPermissionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        // The mascot animates forever; reduced motion lets the clock settle.
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private val scout = Bot(id = "scout", threadId = "t1", name = "Scout")

    private fun deniedMic(): MicPermissionController {
        lateinit var mic: MicPermissionController
        mic = MicPermissionController(isGranted = { false }, request = { mic.onResult(false) })
        return mic
    }

    @Test
    fun `a denied microphone shows Open Settings under the warning and opens app settings`() {
        var opened = 0
        val scene = WiringScene(
            permissions = CompanionPermissions(sdkInt = 34, granted = { false }),
            mic = deniedMic(),
            openAppSettings = { opened += 1 },
            language = AppLanguage.EN,
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    CallScreen(bot = scout, onDismiss = {})
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(CallRules.microphoneDeniedNote(isJa = false)).assertIsDisplayed()
        compose.onNodeWithText("Open Settings").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `granting the microphone in Settings clears the denial when the screen resumes`() {
        var granted = false
        lateinit var mic: MicPermissionController
        mic = MicPermissionController(isGranted = { granted }, request = { mic.onResult(false) })
        val scene = WiringScene(
            permissions = CompanionPermissions(sdkInt = 34, granted = { granted }),
            mic = mic,
            language = AppLanguage.EN,
        )
        val owner = TestLifecycleOwner()
        compose.setContent {
            CompositionLocalProvider(
                LocalCompanion provides scene.environment,
                LocalLifecycleOwner provides owner,
            ) {
                CompanionTheme(darkTheme = false) {
                    CallScreen(bot = scout, onDismiss = {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(CallRules.microphoneDeniedNote(isJa = false)).assertExists()
        compose.onNodeWithText("Open Settings").assertExists()

        // Returning from Settings: the OS now says granted, and the screen
        // pauses then resumes.
        granted = true
        owner.registry.currentState = Lifecycle.State.STARTED
        owner.registry.currentState = Lifecycle.State.RESUMED
        compose.waitForIdle()

        compose.onNodeWithText(CallRules.microphoneDeniedNote(isJa = false)).assertDoesNotExist()
        compose.onNodeWithText("Open Settings").assertDoesNotExist()
        // The call moved past the permission gate and tried to start.
        compose.onNodeWithText("Scout is working…").assertExists()
        compose.onNodeWithText(CallRules.noVoiceNote("Scout", isJa = false)).assertDoesNotExist()
    }

    @Test
    fun `bubble expands to compact card, minimizes back to bubble, and stays below header clearance`() {
        val scene = WiringScene(
            permissions = CompanionPermissions(sdkInt = 34, granted = { false }),
            mic = deniedMic(),
            language = AppLanguage.EN,
        )
        lateinit var controller: CallController
        compose.setContent {
            controller = remember { CallController().apply { start(scout); minimize() } }
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    CallScreen(
                        bot = scout,
                        displayMode = controller.displayMode,
                        bubbleOnRight = controller.bubbleOnRight,
                        bubbleYFraction = controller.bubbleYFraction,
                        onChangeDisplayMode = { mode ->
                            when (mode) {
                                CallDisplayMode.FULL -> controller.expand()
                                CallDisplayMode.COMPACT -> controller.showCompact()
                                CallDisplayMode.BUBBLE -> controller.showBubble()
                            }
                        },
                        onUpdateBubblePosition = controller::updateBubblePosition,
                        onDismiss = controller::end,
                    )
                }
            }
        }
        compose.waitForIdle()

        val bubbleNode = compose.onNodeWithTag("call-bubble").assertIsDisplayed()
        val bubbleTop = bubbleNode.getUnclippedBoundsInRoot().top
        assertTrue(
            bubbleTop >= CallOverlayPlacement.TOP_SAFE_CLEARANCE_DP.dp,
            "Expected bubble top ($bubbleTop) >= ${CallOverlayPlacement.TOP_SAFE_CLEARANCE_DP}.dp",
        )

        bubbleNode.performClick()
        compose.waitForIdle()
        val compactNode = compose.onNodeWithTag("call-compact-card").assertIsDisplayed()
        val compactTop = compactNode.getUnclippedBoundsInRoot().top
        assertTrue(
            compactTop >= CallOverlayPlacement.TOP_SAFE_CLEARANCE_DP.dp,
            "Expected compact card top ($compactTop) >= ${CallOverlayPlacement.TOP_SAFE_CLEARANCE_DP}.dp",
        )

        compose.onNodeWithTag("call-minimize-bubble").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("call-bubble").assertIsDisplayed()
        compose.onNodeWithTag("call-compact-card").assertDoesNotExist()

        compose.onNodeWithTag("call-bubble").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("call-expand-full").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("call-bubble").assertDoesNotExist()
        compose.onNodeWithTag("call-compact-card").assertDoesNotExist()
        compose.onNodeWithText("Scout").assertIsDisplayed()
    }

    @Test
    fun `starting a call never shows the stale no-voice warning while live start is pending or failed`() {
        val scene = WiringScene(
            permissions = CompanionPermissions(sdkInt = 34, granted = { true }),
            mic = MicPermissionController(isGranted = { true }, request = {}),
            language = AppLanguage.EN,
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    CallScreen(bot = scout, onDismiss = {})
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Scout is working…").assertExists()
        compose.onNodeWithText(CallRules.noVoiceNote("Scout", isJa = false)).assertDoesNotExist()
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry

        init {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }
}
