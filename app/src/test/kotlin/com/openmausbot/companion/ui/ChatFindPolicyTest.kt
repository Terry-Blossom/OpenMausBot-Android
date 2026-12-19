package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.SearchHit
import com.openmausbot.companion.core.TranscriptRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatFindPolicyTest {

    @Test
    fun `next and previous wrap around both ends and an empty list stays at zero`() {
        assertEquals(1, ChatFindPolicy.navigate(0, 3, 1))
        assertEquals(0, ChatFindPolicy.navigate(2, 3, 1))
        assertEquals(2, ChatFindPolicy.navigate(0, 3, -1))
        assertEquals(0, ChatFindPolicy.navigate(1, 1, 1))
        assertEquals(0, ChatFindPolicy.navigate(4, 0, 1))
        assertEquals(0, ChatFindPolicy.navigate(-3, 0, -1))
        // PC: `(index + delta + hits.length) % hits.length`, including big jumps.
        assertEquals(1, ChatFindPolicy.navigate(0, 5, 6))
        assertEquals(4, ChatFindPolicy.navigate(0, 5, -1))
    }

    @Test
    fun `status reports searching nothing found and M of N in both languages`() {
        assertEquals("Searching…", ChatFindPolicy.status("needle", loading = true, index = 0, count = 0, isJa = false))
        assertEquals("検索中…", ChatFindPolicy.status("needle", loading = true, index = 0, count = 0, isJa = true))
        assertEquals("", ChatFindPolicy.status("", loading = false, index = 0, count = 3, isJa = false))
        assertEquals("No results", ChatFindPolicy.status("needle", loading = false, index = 0, count = 0, isJa = false))
        assertEquals("結果なし", ChatFindPolicy.status("needle", loading = false, index = 0, count = 0, isJa = true))
        assertEquals("2 of 5", ChatFindPolicy.status("needle", loading = false, index = 1, count = 5, isJa = false))
        assertEquals("5件中2件目", ChatFindPolicy.status("needle", loading = false, index = 1, count = 5, isJa = true))
    }

    @Test
    fun `query is trimmed and empty whitespace drops hits`() {
        assertEquals("needle", ChatFindPolicy.queryFor("  needle \n"))
        assertEquals("", ChatFindPolicy.queryFor("   "))
    }

    @Test
    fun `only hits from the open conversation are kept`() {
        val hits = listOf(hit("t1", "m1"), hit("t2", "m2"), hit("t1", "m3"))
        assertEquals(listOf("m1", "m3"), ChatFindPolicy.hitsForThread(hits, "t1").map { it.messageId })
        assertTrue(ChatFindPolicy.hitsForThread(hits, "t9").isEmpty())
    }

    @Test
    fun `hit rows resolve inside folded runs and turns`() {
        val user = Message("m1", Message.Role.USER, Message.Kind.TEXT, 1.0, text = "one")
        val activityA = Message("m2", Message.Role.BOT, Message.Kind.ACTIVITY, 2.0)
        val activityB = Message("m3", Message.Role.BOT, Message.Kind.ACTIVITY, 3.0)
        val narration = Message("m4", Message.Role.BOT, Message.Kind.TEXT, 4.0, text = "thinking")
        val rows = listOf(
            TranscriptRow.Single(user),
            TranscriptRow.ActivityRun(listOf(activityA, activityB)),
            TranscriptRow.AssistantTurn("turn-1", listOf(narration), 500.0),
        )
        assertEquals(0, ChatFindPolicy.transcriptRowIndex(rows, "m1"))
        assertEquals(1, ChatFindPolicy.transcriptRowIndex(rows, "m2"))
        assertEquals(1, ChatFindPolicy.transcriptRowIndex(rows, "m3"))
        assertEquals(2, ChatFindPolicy.transcriptRowIndex(rows, "m4"))
        assertEquals(-1, ChatFindPolicy.transcriptRowIndex(rows, "missing"))
    }

    @Test
    fun `labels and placeholder follow the current language`() {
        assertEquals("Find in this conversation", ChatFindPolicy.placeholder(isJa = false))
        assertEquals("この会話内を検索", ChatFindPolicy.placeholder(isJa = true))
        assertEquals("Previous", ChatFindPolicy.previousLabel(isJa = false))
        assertEquals("前へ", ChatFindPolicy.previousLabel(isJa = true))
        assertEquals("Next", ChatFindPolicy.nextLabel(isJa = false))
        assertEquals("次へ", ChatFindPolicy.nextLabel(isJa = true))
        assertEquals("Close", ChatFindPolicy.closeLabel(isJa = false))
        assertEquals("閉じる", ChatFindPolicy.closeLabel(isJa = true))
        assertTrue(ChatFindPolicy.searchActionSubtitle(isJa = true).any { it.code > 127 })
    }

    private fun hit(threadId: String, messageId: String) = SearchHit(
        threadId = threadId,
        messageId = messageId,
        at = 1.0,
        role = Message.Role.USER,
        kind = Message.Kind.TEXT,
        snippet = "needle",
        matchStart = 0,
        matchLength = 6,
        name = "Scout",
        onActivePath = true,
    )
}
