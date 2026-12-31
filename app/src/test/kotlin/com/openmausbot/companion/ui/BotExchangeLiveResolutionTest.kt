package com.openmausbot.companion.ui

import com.openmausbot.companion.core.BotExchange
import com.openmausbot.companion.core.BotExchangeEndpoint
import com.openmausbot.companion.core.BotExchangeState
import com.openmausbot.companion.core.JobGraph
import com.openmausbot.companion.core.JobNeedsInput
import com.openmausbot.companion.core.JobNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotExchangeLiveResolutionTest {

    private fun graph(
        childStatus: String,
        finishedAt: Double? = null,
        result: String? = null,
        outcome: String? = null,
        needsInput: List<JobNeedsInput> = emptyList(),
        question: String? = "Please check",
    ): JobGraph = JobGraph(
        threadId = "t-main",
        nodes = listOf(
            JobNode(
                id = "parent-1",
                botId = "asker-bot",
                botName = "Asker",
                threadId = "t-main",
                status = "running",
            ),
            JobNode(
                id = "ex-1",
                parentId = "parent-1",
                botId = "helper-bot",
                botName = "Helper",
                threadId = "t-helper",
                status = childStatus,
                outcome = outcome,
                question = question,
                createdAt = 100.0,
                finishedAt = finishedAt,
                result = result,
            ),
        ),
        needsInput = needsInput,
    )

    /** The snapshot captured when the popup opened while the exchange was still running. */
    private fun openedTarget(): BotExchangePopupTarget = BotExchangePopupTarget(
        exchangeId = "ex-1",
        askerName = "Asker",
        helperName = "Helper",
        askerBotId = "asker-bot",
        helperBotId = "helper-bot",
        helperThreadId = "t-helper",
        statusLabel = "Working…",
        needsAttention = false,
        state = BotExchangeState.WORKING,
        doneWhen = "Answer posted",
        exchange = BotExchange(
            id = "ex-1",
            asker = BotExchangeEndpoint(botId = "asker-bot", name = "Asker"),
            helper = BotExchangeEndpoint(botId = "helper-bot", name = "Helper"),
            threadId = "t-helper",
            state = BotExchangeState.WORKING,
            createdAt = 100.0,
            question = "Please check",
        ),
        fallbackQuestion = "Please check",
        fallbackAt = 100.0,
    )

    @Test
    fun `an exchange still working in the graph keeps the popup unsettled`() {
        val opened = openedTarget()
        val live = opened.resolveLiveExchange(graph("running"), fallbackAskerName = "Asker", isJa = false)

        assertEquals(BotExchangeState.WORKING, live.state)
        assertFalse(live.state?.isSettled == true)
        assertFalse(live.needsAttention)
        assertEquals("t-helper", live.helperThreadId)
        assertNotNull(live.statusLabel)
        assertEquals(100.0, live.exchange?.createdAt)
        assertEquals("Answer posted", live.doneWhen)
    }

    @Test
    fun `a job graph update to completed settles the same popup without reopening`() {
        val opened = openedTarget()

        // While running, the polling loop keeps going.
        val working = opened.resolveLiveExchange(graph("running"), fallbackAskerName = "Asker", isJa = false)
        assertFalse(working.state?.isSettled == true)

        // The next /job poll reports the helper finished: the same popup now resolves settled.
        val answered = opened.resolveLiveExchange(
            graph("completed", finishedAt = 200.0, result = "Checked"),
            fallbackAskerName = "Asker",
            isJa = false,
        )
        assertEquals(BotExchangeState.ANSWERED, answered.state)
        assertTrue(answered.state?.isSettled == true)
        assertEquals(200.0, answered.exchange?.finishedAt)
        assertEquals("Checked", answered.exchange?.result)
        assertFalse(answered.needsAttention)
        // The header label follows the live state instead of the frozen snapshot.
        assertEquals("Working…", opened.statusLabel)
        assertNull(answered.statusLabel)
        assertFalse(answered.statusLabel == opened.statusLabel)
    }

    @Test
    fun `a failed job graph node settles as FAILED and keeps the result`() {
        val opened = openedTarget()
        val failed = opened.resolveLiveExchange(
            graph("failed", finishedAt = 300.0, result = "Helper crashed", outcome = "error"),
            fallbackAskerName = "Asker",
            isJa = false,
        )
        assertEquals(BotExchangeState.FAILED, failed.state)
        assertTrue(failed.state?.isSettled == true)
        assertEquals(300.0, failed.exchange?.finishedAt)

        // A cancelled node whose outcome is stopped settles as STOPPED.
        val stopped = opened.resolveLiveExchange(
            graph("cancelled", finishedAt = 310.0, outcome = "stopped"),
            fallbackAskerName = "Asker",
            isJa = false,
        )
        assertEquals(BotExchangeState.STOPPED, stopped.state)
        assertTrue(stopped.state?.isSettled == true)
    }

    @Test
    fun `needs input becomes NEEDS_YOU and raises needsAttention live`() {
        val opened = openedTarget()
        val waiting = opened.resolveLiveExchange(
            graph("needs_input"),
            fallbackAskerName = "Asker",
            isJa = false,
        )
        assertEquals(BotExchangeState.NEEDS_YOU, waiting.state)
        assertTrue(waiting.needsAttention)
        assertFalse(waiting.state?.isSettled == true)
        // The question answered by the live graph is preferred for the fallback message.
        assertEquals("Please check", waiting.fallbackQuestion)

        val askedBack = opened.resolveLiveExchange(
            graph(
                "running",
                question = null,
                needsInput = listOf(
                    JobNeedsInput(
                        id = "ex-1",
                        botId = "helper-bot",
                        botName = "Helper",
                        threadId = "t-helper",
                        question = "Which account?",
                    ),
                ),
            ),
            fallbackAskerName = "Asker",
            isJa = false,
        )
        assertEquals(BotExchangeState.NEEDS_YOU, askedBack.state)
        assertTrue(askedBack.needsAttention)
        assertEquals("Which account?", askedBack.fallbackQuestion)
    }

    @Test
    fun `falls back to the captured target when the graph has no such exchange`() {
        val opened = openedTarget()
        assertEquals(opened, opened.resolveLiveExchange(null, fallbackAskerName = "Asker"))
        assertEquals(opened, opened.resolveLiveExchange(JobGraph(threadId = "t-main"), fallbackAskerName = "Asker"))

        // A graph reporting a different exchange does not overwrite this popup.
        val other = JobGraph(
            threadId = "t-main",
            nodes = listOf(
                JobNode(id = "ex-other", parentId = "parent-1", botId = "helper-2", botName = "Other", status = "completed"),
                JobNode(id = "parent-1", botId = "asker-bot", botName = "Asker", status = "running"),
            ),
        )
        assertEquals(opened, opened.resolveLiveExchange(other, fallbackAskerName = "Asker"))
    }

    @Test
    fun `a handoff-only popup without an exchange id is left untouched`() {
        val handoffOnly = BotExchangePopupTarget(
            exchangeId = null,
            askerName = "Asker",
            helperName = "Helper",
            state = BotExchangeState.WORKING,
            statusLabel = "Working…",
        )
        assertEquals(handoffOnly, handoffOnly.resolveLiveExchange(graph("completed"), fallbackAskerName = "Asker"))
    }

    @Test
    fun `resolved popup carries live bot thread and ids`() {
        val opened = openedTarget().copy(helperThreadId = "stale-thread", helperBotId = null, askerBotId = null)
        val live = opened.resolveLiveExchange(graph("running"), fallbackAskerName = "Asker", isJa = false)
        assertEquals("t-helper", live.helperThreadId)
        assertEquals("helper-bot", live.helperBotId)
        assertEquals("asker-bot", live.askerBotId)
        assertEquals("Asker", live.askerName)
        assertEquals("Helper", live.helperName)
    }
}
