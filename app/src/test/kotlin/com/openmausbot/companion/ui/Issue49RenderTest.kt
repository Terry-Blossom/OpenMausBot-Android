package com.openmausbot.companion.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.TranscriptFile
import com.openmausbot.companion.core.TranscriptFileKind
import com.openmausbot.companion.storage.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Render-level checks for issue #49's switcher and simple Files view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Issue49RenderTest {
    @get:Rule
    val compose = createComposeRule()

    private val air = Connection(id = "air", name = "MacBook Air", host = "air.local", port = 8810)
    private val pro = Connection(id = "pro", name = "MacBook Pro", host = "pro.local", port = 8810)

    @Test
    fun `the home chip names the active computer and opens the switcher`() {
        val scene = WiringScene(language = AppLanguage.EN)
        var clicked = false
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    ComputerSwitcherChip(
                        connection = pro,
                        connections = listOf(pro, air),
                        status = Session.Status.Live,
                        onClick = { clicked = true },
                    )
                }
            }
        }
        compose.onNodeWithText("MacBook Pro").assertIsDisplayed()
        compose.onNodeWithText("MacBook Pro").performClick()
        assertTrue(clicked)
    }

    @Test
    fun `the chip is absent when there is no active computer`() {
        val scene = WiringScene(language = AppLanguage.EN)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    ComputerSwitcherChip(
                        connection = null,
                        connections = listOf(air, pro),
                        status = Session.Status.Unpaired,
                        onClick = {},
                    )
                }
            }
        }
        assertTrue(compose.onAllNodesWithText("MacBook Pro").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the switcher sheet marks the current computer and switches another in a tap`() {
        val entries = ComputerSwitcherPolicy.entries(listOf(air, pro), air.id, Session.Status.Live)
        var chosen: String? = null
        var dismissed = false
        var settings = false
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ComputerSwitcherSheetContent(
                    entries = entries,
                    switchingId = null,
                    error = null,
                    isJa = false,
                    onChoose = { chosen = it.id },
                    onDismiss = { dismissed = true },
                    onOpenSettings = { settings = true },
                )
            }
        }
        compose.onNodeWithText("Switch computer").assertIsDisplayed()
        compose.onNodeWithText("MacBook Air").assertIsDisplayed()
        compose.onNodeWithText("Current").assertIsDisplayed()
        compose.onNodeWithText("Connected").assertIsDisplayed()
        compose.onNodeWithText("MacBook Pro").assertIsDisplayed()
        compose.onNodeWithText("Saved on this phone").assertIsDisplayed()

        compose.onNodeWithText("MacBook Pro").performClick()
        assertEquals("pro", chosen)
        compose.onNodeWithText("Open Settings → Other computers").performClick()
        assertTrue(settings)

        compose.onNodeWithText("MacBook Air").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `the switcher sheet shows a switch failure in place`() {
        val entries = ComputerSwitcherPolicy.entries(listOf(air, pro), air.id, Session.Status.Live)
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ComputerSwitcherSheetContent(
                    entries = entries,
                    switchingId = null,
                    error = "Couldn't switch to MacBook Pro. Try again.",
                    isJa = false,
                    onChoose = {},
                    onDismiss = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithText("Couldn't switch to MacBook Pro. Try again.").assertIsDisplayed()
    }

    private fun file(
        key: String,
        name: String,
        fromBot: Boolean,
        conversation: String = "Scout",
    ) = TranscriptFile(
        key = key,
        threadId = "thread-1",
        messageId = "message-1",
        path = "/Users/alice/$name",
        name = name,
        kind = TranscriptFileKind.DOCUMENT,
        at = 0.0,
        conversation = conversation,
        fromBot = fromBot,
    )

    @Test
    fun `the files list renders names, sources and working preview download share actions`() {
        val files = listOf(
            file("k1", "report.md", fromBot = true),
            file("k2", "notes.txt", fromBot = false),
        )
        val strings = AppStrings.forLanguage(AppLanguage.EN)
        var previews = 0
        var downloads = 0
        var shares = 0
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                FilesScreenContent(
                    files = files,
                    phase = FilesPhase.CONTENT,
                    offlineNotice = null,
                    errorMessage = null,
                    refreshing = false,
                    sizes = mapOf("k1" to 2_048L),
                    busyKey = null,
                    notice = null,
                    isJa = false,
                    strings = strings,
                    onRefresh = {},
                    onPreview = { previews += 1 },
                    onDownload = { downloads += 1 },
                    onShare = { shares += 1 },
                    nowMillis = 0L,
                )
            }
        }
        assertTrue(
            compose.onAllNodesWithText("Files from the conversations this phone has loaded. Folder browsing isn't offered by this computer's phone API.")
                .fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(compose.onAllNodesWithText("report.md").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("From a bot · Scout · 2 KB").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("notes.txt").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("From you · Scout").fetchSemanticsNodes().isNotEmpty())

        compose.onNodeWithContentDescription("Download report.md").performClick()
        compose.onNodeWithContentDescription("Share report.md").performClick()
        compose.onNodeWithText("report.md").performClick()
        assertEquals(1, downloads)
        assertEquals(1, shares)
        assertEquals(1, previews)
    }

    @Test
    fun `the files screen renders its empty state and says folders are unavailable`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                FilesScreenContent(
                    files = emptyList(),
                    phase = FilesPhase.EMPTY,
                    offlineNotice = null,
                    errorMessage = null,
                    refreshing = false,
                    sizes = emptyMap(),
                    busyKey = null,
                    notice = null,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onRefresh = {},
                    onPreview = {},
                    onDownload = {},
                    onShare = {},
                    nowMillis = 0L,
                )
            }
        }
        compose.onNodeWithText("No files yet").assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText("When a bot attaches or generates a file, it appears here. Refresh loads the latest conversations.")
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun `the files screen renders an offline error with retry`() {
        var retried = false
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                FilesScreenContent(
                    files = emptyList(),
                    phase = FilesPhase.ERROR,
                    offlineNotice = null,
                    errorMessage = "No route to the computer",
                    refreshing = false,
                    sizes = emptyMap(),
                    busyKey = null,
                    notice = null,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onRefresh = { retried = true },
                    onPreview = {},
                    onDownload = {},
                    onShare = {},
                    nowMillis = 0L,
                )
            }
        }
        compose.onNodeWithText("Couldn't load files").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("No route to the computer").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Retry").performClick()
        assertTrue(retried)
    }
}
