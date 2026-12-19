package com.openmausbot.companion.core

// A plan step's input is the whole checklist (`- [x]` done, `- [~]` in hand,
// `- [ ]` to do), so a turn's latest step is its plan. Port of desktop
// `src/lib/task-plan.ts`, with the cancelled/failed-turn rules from
// `shared/client-cancel.ts` and `packages/phone-protocol/src/failed-turn.ts`.

enum class PlanMark { DONE, DOING, TODO }

data class PlanStep(val text: String, val mark: PlanMark)

private const val PLAN_SHORTENED_MARKER = "[… preview shortened]"
private val PLAN_LINE = Regex("^- \\[([x~ ])\\] (.+)$")
private val PLAN_TOOLS: Set<String> = setOf("todowrite", "update_plan")
private val ACP_PLAN = Regex("^Plan: \\d+ of \\d+ done")

/** Parses a checklist tool input; null when any non-empty line is not a checklist line. */
fun planSteps(input: String?): List<PlanStep>? {
    val lines = (input ?: "").split('\n')
        .filter { it.isNotBlank() && it.trim() != PLAN_SHORTENED_MARKER }
    val steps = lines.mapNotNull { line ->
        val match = PLAN_LINE.matchEntire(line) ?: return@mapNotNull null
        val mark = when (match.groupValues[1]) {
            "x" -> PlanMark.DONE
            "~" -> PlanMark.DOING
            else -> PlanMark.TODO
        }
        PlanStep(match.groupValues[2], mark)
    }
    return if (steps.isNotEmpty() && steps.size == lines.size) steps else null
}

fun isPlanStep(message: Message): Boolean {
    val tool = if (message.kind == Message.Kind.ACTIVITY) message.tool else null
    if (tool == null) return false
    return tool.name.lowercase() in PLAN_TOOLS ||
        (ACP_PLAN.containsMatchIn(tool.name) && planSteps(tool.input) != null)
}

data class TaskPlan(
    val anchorId: String,
    val ids: List<String>,
    val steps: List<PlanStep>,
    val failed: Boolean,
    val stopped: Message? = null,
)

private const val FAILED_TURN_MARKER = "error:"
private const val STOPPED_TURN_PREFIX = "stopped:"

fun failedTurnCause(name: String): String? =
    if (name.startsWith(FAILED_TURN_MARKER)) name.removePrefix(FAILED_TURN_MARKER).trim() else null

private val HARNESS_PREFIX = Regex("^provider returned a(?: streaming)? completion error:\\s*", RegexOption.IGNORE_CASE)
private val CLIENT_CANCEL = listOf(
    Regex("^context\\s+canceled\\.?$", RegexOption.IGNORE_CASE),
    Regex("^(?:context\\s+canceled)?\\s*the\\s+request\\s+was\\s+cancell?ed\\s+by\\s+the\\s+client\\.?$", RegexOption.IGNORE_CASE),
    Regex("^(?:(?:the|this)\\s+)?operation\\s+was\\s+aborted\\.?$", RegexOption.IGNORE_CASE),
    Regex("^(?:the\\s+)?request\\s+was\\s+aborted\\.?$", RegexOption.IGNORE_CASE),
    Regex("^the\\s+user\\s+aborted\\s+a\\s+request\\.?$", RegexOption.IGNORE_CASE),
)

/** The abort sentence when [text] is only a client abort, including the harness wrapper around one. */
fun clientCancellation(text: String): String? {
    val body = HARNESS_PREFIX.replace(text.trim(), "").trim()
    return body.takeIf { it.isNotEmpty() && CLIENT_CANCEL.any { pattern -> pattern.matches(it) } }
}

private fun isStoppedTurnName(name: String): Boolean = name.startsWith(STOPPED_TURN_PREFIX)

/** A row the chat reads as a stop: the activity, a legacy abort bubble, or a row flagged cancelled. */
fun isCancelledTranscriptRow(message: Message): Boolean {
    if (message.role == Message.Role.USER) return false
    if (message.aborted == true || message.cancelled == true) return true
    return when (message.kind) {
        Message.Kind.TEXT -> message.attachments.isNullOrEmpty() &&
            clientCancellation(message.text.orEmpty()) != null
        Message.Kind.ACTIVITY -> message.tool?.let { tool ->
            isStoppedTurnName(tool.name) || clientCancellation(failedTurnCause(tool.name).orEmpty()) != null
        } == true
        else -> false
    }
}

private class PlanBuilder(
    val anchorId: String,
    val ids: MutableList<String>,
    var steps: List<PlanStep>,
) {
    var failed: Boolean = false
    var stopped: Message? = null

    fun build(): TaskPlan = TaskPlan(anchorId, ids.toList(), steps, failed, stopped)
}

/** Rows without a turn id belong to the turn the person's last message began. */
fun taskPlans(messages: List<Message>): List<TaskPlan> {
    val plans = linkedMapOf<String, PlanBuilder>()
    var asked = 0
    var latest: PlanBuilder? = null
    var latestTurn: String? = null
    for (message in messages) {
        if (message.role == Message.Role.USER) {
            asked += 1
            latest = null
            continue
        }
        if (!isPlanStep(message)) {
            val turn = message.turnId?.takeIf { it.isNotEmpty() }
            if (turn != null && latestTurn != null && turn != latestTurn) latest = null
            if (latest != null && isCancelledTranscriptRow(message)) {
                latest.stopped = message
            } else if (latest != null && message.tool != null && failedTurnCause(message.tool.name) != null) {
                latest.failed = true
            }
            continue
        }
        val key = message.turnId ?: "after:$asked"
        val steps = planSteps(message.tool?.input).orEmpty()
        val plan = plans[key]
        latestTurn = message.turnId?.takeIf { it.isNotEmpty() }
        if (plan != null) {
            plan.ids += message.id
            plan.steps = steps
            latest = plan
        } else {
            val created = PlanBuilder(message.id, mutableListOf(message.id), steps)
            plans[key] = created
            latest = created
        }
    }
    return plans.values.map(PlanBuilder::build)
}

enum class PlanStepState { PENDING, RUNNING, COMPLETED, FAILED, STOPPED }

enum class PlanState { RUNNING, COMPLETED, FAILED, STOPPED }

enum class PlanProgress { DETERMINATE, INDETERMINATE, NONE }

data class PlanCardStep(val text: String, val state: PlanStepState)

data class PlanCard(
    val state: PlanState,
    val steps: List<PlanCardStep>,
    val done: Int,
    val total: Int,
    val progress: PlanProgress,
)

/** A turn that ended on its own is done, whatever its list left unchecked; only a stop or a failure says otherwise. */
fun planCard(plan: TaskPlan, live: Boolean): PlanCard {
    val total = plan.steps.size
    val done = plan.steps.count { it.mark == PlanMark.DONE }
    val ended: PlanState? = when {
        plan.failed -> PlanState.FAILED
        plan.stopped != null -> PlanState.STOPPED
        else -> null
    }
    val state = when {
        total > 0 && done == total -> PlanState.COMPLETED
        live -> PlanState.RUNNING
        else -> ended ?: PlanState.COMPLETED
    }
    val notRunning = when (ended) {
        PlanState.FAILED -> PlanStepState.FAILED
        PlanState.STOPPED -> PlanStepState.STOPPED
        else -> PlanStepState.PENDING
    }
    val steps = plan.steps.map { step ->
        val stepState = when (step.mark) {
            PlanMark.DONE -> PlanStepState.COMPLETED
            PlanMark.TODO -> PlanStepState.PENDING
            PlanMark.DOING -> if (live) PlanStepState.RUNNING else notRunning
        }
        PlanCardStep(step.text, stepState)
    }
    val progress = when {
        total > 0 -> PlanProgress.DETERMINATE
        live -> PlanProgress.INDETERMINATE
        else -> PlanProgress.NONE
    }
    return PlanCard(state, steps, done, total, progress)
}

/**
 * Android's snapshot has no desktop live-tool roster: a plan is live while its
 * thread is busy and the turn's latest plan update carries no outcome yet.
 */
fun isPlanLive(plan: TaskPlan, messages: List<Message>, busy: Boolean): Boolean {
    val latestId = plan.ids.lastOrNull() ?: return false
    val latest = messages.lastOrNull { it.id == latestId } ?: return false
    return busy && latest.tool?.ok == null
}
