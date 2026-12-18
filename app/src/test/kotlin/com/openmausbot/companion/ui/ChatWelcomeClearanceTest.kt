package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.StreamFrame
import com.openmausbot.companion.core.target
import kotlin.test.Test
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The new-thread welcome replaces the transcript list, so it has to reserve
 * the same top clearance the list gets for the floating header and thread tab
 * strip. Otherwise the avatar and heading render underneath the tabs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalTestApi::class)
class ChatWelcomeClearanceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private lateinit var server: MockWebServer
    private var scene: WiringScene? = null

    private val scout = bot(id = "scout", name = "Scout", title = "Research").copy(
        threadId = "t-scout",
        color = "green",
        tasks = listOf(
            BotTask(threadId = "t-scout", title = "Main", createdAt = 1.0),
            BotTask(threadId = "t-other", title = "Other", createdAt = 2.0),
        ),
    )

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/instances" -> json("""{"instances":[]}""")
                request.path?.startsWith("/api/threads/") == true ->
                    json("""{"messages":[],"hasMore":false}""")
                else -> MockResponse().setResponseCode(404)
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
    fun `welcome avatar and heading sit below the thread tab strip`() {
        val wiring = WiringScene(
            connection = Connection(
                id = "welcome-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = server.port,
            ),
            fleet = Fleet(listOf(scout), emptyList()),
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "welcome:1", resumed = false), seq = 1))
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
        compose.waitUntil(5_000) { wiring.session.state.value.bot(scout.id) != null }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("chat-welcome-heading", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        val strip = compose.onNodeWithTag("chat-tab-strip").fetchSemanticsNode().boundsInRoot
        val avatar = compose.onNodeWithTag("chat-welcome-avatar", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val heading = compose.onNodeWithTag("chat-welcome-heading", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            avatar.top >= strip.bottom,
            "avatar top ${avatar.top} must clear the tab strip bottom ${strip.bottom}",
        )
        assertTrue(
            heading.top >= strip.bottom,
            "heading top ${heading.top} must clear the tab strip bottom ${strip.bottom}",
        )
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
