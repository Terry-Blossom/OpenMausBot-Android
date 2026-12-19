package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.StreamFrame
import com.openmausbot.companion.core.target
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regressions for issues #54 and #55 on the real chat screen: the jump to latest
 * button floats centred along the bottom, and pressing it reaches the true end
 * of a tall last message rather than stopping at that message's top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class ChatJumpToBottomTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private lateinit var server: MockWebServer
    private var scene: WiringScene? = null

    private val finalMarker = "ZZZ final bottom marker"
    private val longLastMessage =
        (1..80).joinToString("\n\n") { "Paragraph $it of the long final answer." } + "\n\n" + finalMarker

    private val transcript = listOf(
        Message("u1", Message.Role.USER, Message.Kind.TEXT, 1.0, text = "Walk me through the build."),
        Message("b1", Message.Role.BOT, Message.Kind.TEXT, 2.0, text = "Starting with the compiler."),
        Message("b2", Message.Role.BOT, Message.Kind.TEXT, 3.0, text = longLastMessage),
    )

    private val scout = bot(name = "Scout").copy(messages = transcript)

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/instances" -> json("""{"instances":[]}""")
                else -> json("""{"messages":[],"hasMore":false}""")
            }
        }
        server.start()
    }

    @After
    fun cleanup() {
        compose.runOnIdle { scene?.session?.disconnect() }
        server.shutdown()
    }

    @Test
    fun `jump to latest is centred and reaches the true bottom of a tall last message`() {
        val wiring = WiringScene(
            connection = Connection(
                id = "jump-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = server.port,
            ),
            fleet = Fleet(listOf(scout), emptyList()),
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "jump:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize()) {
                        ChatScreen(
                            destination = Destination.Chat(Chat.BotChat(scout).target),
                            onResolved = {},
                            onBack = {},
                            onOpenComputer = {},
                            onOpenOverview = {},
                        )
                    }
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("chat-transcript").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // Scrolled up through history: the control appears.
        compose.onNodeWithTag("chat-transcript").performScrollToIndex(0)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Jump to latest").fetchSemanticsNodes().isNotEmpty()
        }

        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithContentDescription("Jump to latest").fetchSemanticsNode().boundsInRoot
        assertTrue(
            abs(button.center.x - root.center.x) <= 1f,
            "jump button centre ${button.center.x} should be centred in the ${root.width} wide screen",
        )
        assertEquals(
            88f,
            root.bottom - button.bottom,
            absoluteTolerance = 1f,
            message = "jump button should keep its bottom clearance",
        )

        compose.onNodeWithContentDescription("Jump to latest").performClick()
        // With auto-follow reset on tap, the control only hides once the list
        // truly cannot scroll forward: the bottom of the tall last message.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Jump to latest").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(finalMarker).assertIsDisplayed()
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
