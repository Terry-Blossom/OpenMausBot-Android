package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.TranscriptFile
import com.openmausbot.companion.core.TranscriptFileKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FilesScreenPolicyTest {
    private fun file(
        name: String = "report.md",
        conversation: String = "Scout",
        fromBot: Boolean = true,
        at: Double = 1_000.0,
    ) = TranscriptFile(
        key = "thread-1\u0000/Users/alice/$name",
        threadId = "thread-1",
        messageId = "message-1",
        path = "/Users/alice/$name",
        name = name,
        kind = TranscriptFileKind.DOCUMENT,
        at = at,
        conversation = conversation,
        fromBot = fromBot,
    )

    @Test
    fun `phase puts already loaded files first and keeps loading ahead of an empty state`() {
        assertEquals(FilesPhase.CONTENT, FilesScreenPolicy.phase(2, Session.Status.Offline("No route"), refreshing = false))
        assertEquals(FilesPhase.LOADING, FilesScreenPolicy.phase(0, Session.Status.Connecting, refreshing = false))
        assertEquals(FilesPhase.LOADING, FilesScreenPolicy.phase(0, Session.Status.Live, refreshing = true))
        assertEquals(FilesPhase.ERROR, FilesScreenPolicy.phase(0, Session.Status.Offline("No route"), refreshing = false))
        assertEquals(FilesPhase.ERROR, FilesScreenPolicy.phase(0, Session.Status.Unauthorized, refreshing = false))
        assertEquals(FilesPhase.ERROR, FilesScreenPolicy.phase(0, Session.Status.Unpaired, refreshing = false))
        assertEquals(FilesPhase.EMPTY, FilesScreenPolicy.phase(0, Session.Status.Live, refreshing = false))
    }

    @Test
    fun `offline notice only appears over files already on screen`() {
        assertNull(FilesScreenPolicy.offlineNotice(Session.Status.Live, isJa = false))
        assertNull(FilesScreenPolicy.offlineNotice(Session.Status.Connecting, isJa = false))
        assertEquals(
            "Offline. These files are from the last time this phone loaded the conversations.",
            FilesScreenPolicy.offlineNotice(Session.Status.Offline("No route"), isJa = false),
        )
        assertEquals(
            "このスマホのペアリングが解除されました。",
            FilesScreenPolicy.offlineNotice(Session.Status.Unauthorized, isJa = true),
        )
    }

    @Test
    fun `error message prefers the connection's own offline sentence`() {
        assertEquals("No route to the computer", FilesScreenPolicy.errorMessage(Session.Status.Offline("No route to the computer"), isJa = false))
        assertEquals("Couldn't reach the computer.", FilesScreenPolicy.errorMessage(Session.Status.Offline(""), isJa = false))
        assertEquals(
            "This phone was unpaired. Pair it again from Settings.",
            FilesScreenPolicy.errorMessage(Session.Status.Unauthorized, isJa = false),
        )
        assertEquals(
            "このスマホのペアリングが解除されました。設定から再ペアリングしてください。",
            FilesScreenPolicy.errorMessage(Session.Status.Unauthorized, isJa = true),
        )
    }

    @Test
    fun `a row's second line names the sender, conversation, known size and time`() {
        assertEquals(
            "From a bot · Scout · 2 KB · Today 10:00",
            FilesScreenPolicy.metaLine(file(), 2_048, "Today 10:00", isJa = false),
        )
        assertEquals(
            "From you · Scout",
            FilesScreenPolicy.metaLine(file(name = "notes.txt", fromBot = false), null, "", isJa = false),
        )
        assertEquals(
            "ボットのファイル · Scout · 2 KB",
            FilesScreenPolicy.metaLine(file(), 2_048, "", isJa = true),
        )
        assertEquals(
            "From a bot",
            FilesScreenPolicy.metaLine(file(conversation = ""), null, "", isJa = false),
        )
    }

    @Test
    fun `copy calls out that folder browsing is not offered by the computer's phone API`() {
        assertEquals(
            "Files from the conversations this phone has loaded. Folder browsing isn't offered by this computer's phone API.",
            FilesScreenPolicy.sourceNote(isJa = false),
        )
        assertEquals("No files yet", FilesScreenPolicy.emptyTitle(isJa = false))
        assertEquals("まだファイルがありません", FilesScreenPolicy.emptyTitle(isJa = true))
        assertEquals("Couldn't load files", FilesScreenPolicy.errorTitle(isJa = false))
        assertEquals("ファイルを読み込めませんでした", FilesScreenPolicy.errorTitle(isJa = true))
    }

    @Test
    fun `the Files destination survives a saved navigator round trip`() {
        val restored = CompanionNavigator.restoreForGeneration(
            CompanionNavigator.encodeWithBond(listOf(Destination.Roster, Destination.Files), bondGeneration = 4),
            expectedGeneration = 4,
        )
        assertEquals(listOf(Destination.Roster, Destination.Files), restored?.stack)
    }
}
