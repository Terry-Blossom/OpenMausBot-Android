package com.openmausbot.companion.ui

import com.openmausbot.companion.core.SearchHit
import com.openmausbot.companion.core.TranscriptRow

/**
 * Pure rules behind the in-conversation find bar (the port of PC
 * `ChatFindBar.tsx` / `use-message-search.ts`).
 */
object ChatFindPolicy {
    const val SEARCH_LIMIT: Int = 100
    const val DEBOUNCE_MILLIS: Long = 180L

    fun queryFor(raw: String): String = raw.trim()

    /** Next/previous step over the hits, wrapping at both ends like `(index + delta + n) % n`. */
    fun navigate(index: Int, count: Int, delta: Int): Int {
        if (count <= 0) return 0
        return ((index + delta) % count + count) % count
    }

    /** Defensive scope: older computers ignore `threadId` and answer with every thread's hits. */
    fun hitsForThread(hits: List<SearchHit>, threadId: String): List<SearchHit> =
        hits.filter { it.threadId == threadId }

    /** The status line beside the field: searching, nothing found, or M of N. */
    fun status(query: String, loading: Boolean, index: Int, count: Int, isJa: Boolean): String = when {
        loading -> if (isJa) "検索中…" else "Searching…"
        query.isEmpty() -> ""
        count <= 0 -> if (isJa) "結果なし" else "No results"
        else -> if (isJa) "${count}件中${index + 1}件目" else "${index + 1} of $count"
    }

    fun placeholder(isJa: Boolean): String =
        if (isJa) "この会話内を検索" else "Find in this conversation"

    fun previousLabel(isJa: Boolean): String = if (isJa) "前へ" else "Previous"

    fun nextLabel(isJa: Boolean): String = if (isJa) "次へ" else "Next"

    fun closeLabel(isJa: Boolean): String = if (isJa) "閉じる" else "Close"

    fun searchActionSubtitle(isJa: Boolean): String =
        if (isJa) "この会話のメッセージを検索" else "Search messages in this conversation"

    /** Which transcript row holds a hit; folded activity runs and turns can contain one. */
    fun transcriptRowIndex(rows: List<TranscriptRow>, messageId: String): Int =
        rows.indexOfFirst { row -> row.id == messageId || row.containsMessage(messageId) }
}
