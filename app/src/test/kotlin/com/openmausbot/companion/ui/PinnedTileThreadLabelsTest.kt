package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.StreamFrame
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
 * Pinned tiles sit above Home and deliberately show no continuing-thread
 * buttons beneath them; normal rows keep the HomeThreadLabels behavior.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalTestApi::class)
class PinnedTileThreadLabelsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private lateinit var server: MockWebServer
    private var scene: WiringScene? = null

    private val pinned = bot(id = "pinned", name = "PinnedOne").copy(
        threadId = "pinned-main",
        pinned = true,
        tasks = listOf(
            BotTask(threadId = "pinned-main", title = "Pinned main", createdAt = 1.0),
            BotTask(threadId = "pinned-busy", title = "Pinned running thread", createdAt = 2.0, busy = true),
        ),
    )
    private val normal = bot(id = "normal", name = "NormalOne").copy(
        threadId = "normal-main",
        tasks = listOf(
            BotTask(threadId = "normal-main", title = "Normal main", createdAt = 1.0),
            BotTask(threadId = "normal-busy", title = "Normal running thread", createdAt = 2.0, busy = true),
        ),
    )

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/instances" -> json("""{"instances":[]}""")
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
    fun `pinned tile shows no running thread label while a normal row does`() {
        val wiring = WiringScene(
            connection = Connection(
                id = "pinned-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = server.port,
            ),
            fleet = Fleet(listOf(pinned, normal), emptyList()),
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "pinned:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }
        val navigator = CompanionNavigator()
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    val state by wiring.session.state.collectAsState()
                    if (state.bot(pinned.id) != null && state.bot(normal.id) != null) {
                        RosterScreen(navigator)
                    }
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            wiring.session.state.value.bot(normal.id) != null &&
                compose.onAllNodesWithText("Normal running thread").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithText("Normal running thread").assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText("Pinned running thread").fetchSemanticsNodes().isEmpty(),
            "pinned tiles must not show continuing-thread labels",
        )
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
