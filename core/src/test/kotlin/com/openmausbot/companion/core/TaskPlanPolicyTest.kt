package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.decodeFromString

class TaskPlanPolicyTest {
    private fun planMessage(
        id: String,
        input: String?,
        turnId: String? = "turn-1",
        name: String = "todowrite",
        ok: Boolean? = true,
    ) = Message(
        id = id,
        role = Message.Role.BOT,
        kind = Message.Kind.ACTIVITY,
        tool = ToolActivity(name = name, input = input, ok = ok),
        turnId = turnId,
    )

    private fun activity(id: String, name: String, turnId: String? = "turn-1", ok: Boolean? = true) = Message(
        id = id,
        role = Message.Role.BOT,
        kind = Message.Kind.ACTIVITY,
        tool = ToolActivity(name = name, ok = ok),
        turnId = turnId,
    )

    private fun user(id: String, text: String = "go") = Message(
        id = id,
        role = Message.Role.USER,
        kind = Message.Kind.TEXT,
        text = text,
    )

    @Test
    fun `planSteps parses the three checklist marks and ignores blank and shortened lines`() {
        assertEquals(
            listOf(
                PlanStep("Read the brief", PlanMark.DONE),
                PlanStep("Write the draft", PlanMark.DOING),
                PlanStep("Send it", PlanMark.TODO),
            ),
            planSteps("- [x] Read the brief\n- [~] Write the draft\n- [ ] Send it\n\n[… preview shortened]"),
        )
        assertNull(planSteps(null))
        assertNull(planSteps(""))
        assertNull(planSteps("   \n[… preview shortened]\n"))
        assertNull(planSteps("- [x] One\nnot a checklist line"))
        assertNull(planSteps("- [?] unknown mark"))
        assertNull(planSteps("- [x]One without the separator space"))
    }

    @Test
    fun `isPlanStep recognises todo tools case-insensitively and ACP plan lines with valid input`() {
        assertTrue(isPlanStep(planMessage("p1", "- [ ] One", name = "todowrite")))
        assertTrue(isPlanStep(planMessage("p2", "- [x] One", name = "Update_Plan")))
        assertTrue(isPlanStep(planMessage("p3", "- [~] One", name = "Plan: 2 of 3 done")))
        assertFalse(isPlanStep(planMessage("p4", null, name = "Plan: 2 of 3 done")))
        assertFalse(isPlanStep(planMessage("p5", "not a checklist", name = "Plan: 2 of 3 done")))
        assertFalse(isPlanStep(planMessage("p6", "- [ ] One", name = "Read")))
        assertFalse(isPlanStep(planMessage("p7", "- [ ] One").copy(kind = Message.Kind.TEXT)))
    }

    @Test
    fun `tool input decodes alongside the existing activity fields`() {
        val tool = CompanionJson.decodeFromString<ToolActivity>(
            """{"name":"todowrite","input":"- [x] One\n- [ ] Two","ok":true}""",
        )
        assertEquals("todowrite", tool.name)
        assertEquals("- [x] One\n- [ ] Two", tool.input)
        assertEquals(true, tool.ok)
        assertNull(CompanionJson.decodeFromString<ToolActivity>("""{"name":"Read","ok":true}""").input)
    }

    @Test
    fun `the latest plan step of a turn is its plan`() {
        val plans = taskPlans(
            listOf(
                planMessage("p1", "- [ ] One", turnId = "t1"),
                activity("a1", "Read", turnId = "t1"),
                planMessage("p2", "- [x] One\n- [ ] Two", turnId = "t1"),
            ),
        )
        assertEquals(1, plans.size)
        val plan = plans.single()
        assertEquals("p1", plan.anchorId)
        assertEquals(listOf("p1", "p2"), plan.ids)
        assertEquals(listOf(PlanStep("One", PlanMark.DONE), PlanStep("Two", PlanMark.TODO)), plan.steps)
        assertFalse(plan.failed)
        assertNull(plan.stopped)
    }

    @Test
    fun `plans group per turn and rows without a turn id follow the user message count`() {
        val perTurn = taskPlans(
            listOf(
                user("u1"),
                planMessage("p1", "- [ ] One", turnId = "t1"),
                activity("a1", "Read", turnId = "t1"),
                planMessage("p2", "- [x] One\n- [ ] Two", turnId = "t2"),
                planMessage("p3", "- [x] One\n- [x] Two", turnId = "t2"),
            ),
        )
        assertEquals(listOf("p1", "p2"), perTurn.map { it.anchorId })
        assertEquals(listOf("p2", "p3"), perTurn.last().ids)
        assertEquals(2, perTurn.last().steps.size)

        val untagged = taskPlans(
            listOf(
                user("u1"),
                planMessage("a1", "- [ ] One", turnId = null),
                planMessage("a2", "- [~] One", turnId = null),
                user("u2"),
                planMessage("b1", "- [x] One\n- [ ] Two", turnId = null),
            ),
        )
        assertEquals(listOf("a1", "b1"), untagged.map { it.anchorId })
        assertEquals(listOf("a1", "a2"), untagged.first().ids)
        assertEquals(PlanMark.DOING, untagged.first().steps.single().mark)
    }

    @Test
    fun `a failed turn marks its latest plan failed only in the same turn`() {
        val failed = taskPlans(
            listOf(
                planMessage("p1", "- [x] One\n- [~] Two\n- [ ] Three", turnId = "t1"),
                activity("e1", "error: provider down", turnId = "t1", ok = false),
            ),
        ).single()
        assertTrue(failed.failed)
        assertNull(failed.stopped)
        val card = planCard(failed, live = false)
        assertEquals(PlanState.FAILED, card.state)
        assertEquals(
            listOf(PlanStepState.COMPLETED, PlanStepState.FAILED, PlanStepState.PENDING),
            card.steps.map { it.state },
        )
        assertEquals(PlanProgress.DETERMINATE, card.progress)
        assertEquals(1, card.done)
        assertEquals(3, card.total)

        val otherTurn = taskPlans(
            listOf(
                planMessage("p1", "- [x] One\n- [~] Two", turnId = "t1"),
                activity("e2", "error: provider down", turnId = "t2", ok = false),
            ),
        ).single()
        assertFalse(otherTurn.failed)

        val afterUser = taskPlans(
            listOf(
                planMessage("p1", "- [x] One\n- [~] Two", turnId = "t1"),
                user("u1"),
                activity("e3", "error: provider down", turnId = "t1", ok = false),
            ),
        ).single()
        assertFalse(afterUser.failed)
    }

    @Test
    fun `a stopped turn marks its latest plan stopped and leaves in-hand steps not finished`() {
        val stopped = taskPlans(
            listOf(
                planMessage("p1", "- [x] One\n- [~] Two\n- [ ] Three", turnId = "t1"),
                activity("s1", "stopped: You stopped this.", turnId = "t1"),
            ),
        ).single()
        assertEquals("s1", stopped.stopped?.id)
        assertFalse(stopped.failed)
        val card = planCard(stopped, live = false)
        assertEquals(PlanState.STOPPED, card.state)
        assertEquals(
            listOf(PlanStepState.COMPLETED, PlanStepState.STOPPED, PlanStepState.PENDING),
            card.steps.map { it.state },
        )

        val cancelledText = taskPlans(
            listOf(
                planMessage("p1", "- [x] One\n- [~] Two", turnId = "t1"),
                Message(
                    id = "c1",
                    role = Message.Role.BOT,
                    kind = Message.Kind.TEXT,
                    text = "The request was cancelled by the client.",
                    turnId = "t1",
                ),
            ),
        ).single()
        assertEquals("c1", cancelledText.stopped?.id)
        assertEquals(PlanState.STOPPED, planCard(cancelledText, live = false).state)
    }

    @Test
    fun `planCard reports running completed failed and stopped states and progress`() {
        val running = TaskPlan(
            anchorId = "p1",
            ids = listOf("p1"),
            steps = listOf(
                PlanStep("One", PlanMark.DONE),
                PlanStep("Two", PlanMark.DOING),
                PlanStep("Three", PlanMark.TODO),
            ),
            failed = false,
        )
        val liveCard = planCard(running, live = true)
        assertEquals(PlanState.RUNNING, liveCard.state)
        assertEquals(
            listOf(PlanStepState.COMPLETED, PlanStepState.RUNNING, PlanStepState.PENDING),
            liveCard.steps.map { it.state },
        )
        assertEquals(1, liveCard.done)
        assertEquals(3, liveCard.total)
        assertEquals(PlanProgress.DETERMINATE, liveCard.progress)

        val completedLive = planCard(running.copy(steps = running.steps.filter { it.mark == PlanMark.DONE }), live = true)
        assertEquals(PlanState.COMPLETED, completedLive.state)
        assertEquals(PlanProgress.DETERMINATE, completedLive.progress)

        // A turn that ended on its own is done, whatever its list left unchecked.
        val endedOnItsOwn = planCard(running, live = false)
        assertEquals(PlanState.COMPLETED, endedOnItsOwn.state)
        assertEquals(
            listOf(PlanStepState.COMPLETED, PlanStepState.PENDING, PlanStepState.PENDING),
            endedOnItsOwn.steps.map { it.state },
        )

        val failed = planCard(running.copy(failed = true), live = false)
        assertEquals(PlanState.FAILED, failed.state)
        assertEquals(PlanStepState.FAILED, failed.steps[1].state)

        val stopped = planCard(running.copy(stopped = user("s")), live = false)
        assertEquals(PlanState.STOPPED, stopped.state)
        assertEquals(PlanStepState.STOPPED, stopped.steps[1].state)

        val empty = running.copy(steps = emptyList())
        val indeterminate = planCard(empty, live = true)
        assertEquals(PlanState.RUNNING, indeterminate.state)
        assertEquals(PlanProgress.INDETERMINATE, indeterminate.progress)
        assertEquals(0, indeterminate.total)
        val noProgress = planCard(empty, live = false)
        assertEquals(PlanState.COMPLETED, noProgress.state)
        assertEquals(PlanProgress.NONE, noProgress.progress)
    }

    @Test
    fun `a plan is live only while its thread is busy and its latest update has no outcome`() {
        val running = planMessage("p1", "- [ ] One", ok = null)
        val plan = taskPlans(listOf(running)).single()
        assertTrue(isPlanLive(plan, listOf(running), busy = true))
        assertFalse(isPlanLive(plan, listOf(running), busy = false))

        val finished = planMessage("p1", "- [ ] One", ok = true)
        assertFalse(isPlanLive(taskPlans(listOf(finished)).single(), listOf(finished), busy = true))
    }

    @Test
    fun `keepPlanSteps keeps a plan row single in every activity mode`() {
        val messages = listOf(activity("a1", "Read"), planMessage("p1", "- [x] One"))
        ActivityDetail.entries.forEach { detail ->
            val rows = transcriptRows(messages, detail, keepPlanSteps = true)
            assertTrue(
                rows.any { it is TranscriptRow.Single && it.message.id == "p1" },
                "plan row missing for $detail",
            )
        }
        // Default behaviour is unchanged: hidden drops activity, reduced folds it.
        assertTrue(
            transcriptRows(messages, ActivityDetail.HIDDEN)
                .none { it is TranscriptRow.Single && it.message.id == "p1" },
        )
        assertTrue(
            transcriptRows(messages, ActivityDetail.REDUCED)
                .none { it is TranscriptRow.Single && it.message.id == "p1" },
        )
    }
}
