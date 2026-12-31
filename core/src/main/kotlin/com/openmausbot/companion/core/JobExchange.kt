package com.openmausbot.companion.core

import kotlinx.serialization.Serializable

private const val EXCHANGE_WINDOW_SLACK_MS = 2_000.0
private const val EXCHANGE_FALLBACK_LIMIT = 20

@Serializable
data class JobNode(
    val id: String = "",
    val parentId: String? = null,
    val groupId: String? = null,
    val botId: String = "",
    val botName: String = "",
    val threadId: String = "",
    val status: String = "",
    val outcome: String? = null,
    val outcomeDetail: String? = null,
    val question: String? = null,
    val mode: String? = null,
    val createdAt: Double = 0.0,
    val startedAt: Double? = null,
    val finishedAt: Double? = null,
    val result: String? = null,
)

@Serializable
data class JobNeedsInput(
    val id: String = "",
    val botId: String = "",
    val botName: String = "",
    val threadId: String = "",
    val question: String? = null,
)

@Serializable
data class JobGraph(
    val threadId: String = "",
    val scope: String? = null,
    val since: Double? = null,
    val version: String = "",
    val nodes: List<JobNode> = emptyList(),
    val needsInput: List<JobNeedsInput> = emptyList(),
)

enum class BotExchangeState {
    ASKING,
    WORKING,
    NEEDS_YOU,
    ANSWERED,
    STOPPED,
    EXPIRED,
    FAILED,
    ;

    val isSettled: Boolean
        get() = this == ANSWERED || this == STOPPED || this == EXPIRED || this == FAILED
}

data class BotExchangeEndpoint(
    val botId: String? = null,
    val name: String,
)

data class BotExchange(
    val id: String,
    val asker: BotExchangeEndpoint,
    val helper: BotExchangeEndpoint,
    val threadId: String,
    val state: BotExchangeState,
    val createdAt: Double,
    val finishedAt: Double? = null,
    val question: String? = null,
    val result: String? = null,
)

fun JobGraph.exchanges(fallbackAskerName: String = ""): List<BotExchange> {
    val byId = nodes.associateBy { it.id }
    val needsInputById = needsInput.associateBy { it.id }
    val needsInputIds = needsInputById.keys
    return nodes.mapNotNull { node ->
        val parentId = node.parentId
        if (parentId.isNullOrBlank()) return@mapNotNull null
        if (!node.groupId.isNullOrBlank()) return@mapNotNull null
        val parent = byId[parentId]
        if (parent?.botId == node.botId) return@mapNotNull null

        val state = when (node.status.trim().lowercase()) {
            "queued" -> BotExchangeState.ASKING
            "needs_input" -> BotExchangeState.NEEDS_YOU
            "running" -> if (node.id in needsInputIds) BotExchangeState.NEEDS_YOU else BotExchangeState.WORKING
            "waiting", "resume" -> BotExchangeState.WORKING
            "completed" -> BotExchangeState.ANSWERED
            "failed", "cancelled" -> when (node.outcome?.trim()?.lowercase()) {
                "expired" -> BotExchangeState.EXPIRED
                "stopped" -> BotExchangeState.STOPPED
                else -> BotExchangeState.FAILED
            }
            else -> BotExchangeState.WORKING
        }

        val askerName = parent?.botName?.takeIf { it.isNotBlank() } ?: fallbackAskerName
        BotExchange(
            id = node.id,
            asker = BotExchangeEndpoint(
                botId = parent?.botId?.takeIf { it.isNotBlank() },
                name = askerName,
            ),
            helper = BotExchangeEndpoint(
                botId = node.botId.takeIf { it.isNotBlank() },
                name = node.botName,
            ),
            threadId = node.threadId,
            state = state,
            createdAt = node.createdAt,
            finishedAt = node.finishedAt,
            question = node.question ?: needsInputById[node.id]?.question,
            result = node.result,
        )
    }.sortedWith(compareBy<BotExchange>({ it.state.isSettled }, { it.createdAt }))
}

fun BotExchange.toHandoffStatus(): HandoffStatus {
    val handoffState = when (state) {
        BotExchangeState.ASKING -> HandoffState.CLAIMED
        BotExchangeState.WORKING -> HandoffState.WORKING
        BotExchangeState.NEEDS_YOU -> HandoffState.WAITING
        BotExchangeState.ANSWERED -> HandoffState.DONE
        BotExchangeState.STOPPED, BotExchangeState.EXPIRED, BotExchangeState.FAILED -> HandoffState.FAILED
    }
    val why = when (state) {
        BotExchangeState.STOPPED -> "stopped"
        BotExchangeState.EXPIRED -> "expired"
        BotExchangeState.FAILED -> result?.takeIf { it.isNotBlank() }
        else -> null
    }
    return HandoffStatus(
        id = id,
        state = handoffState,
        at = finishedAt ?: createdAt,
        why = why,
        waitingOn = if (state == BotExchangeState.NEEDS_YOU) HandoffWaitingOn(kind = "person") else null,
    )
}

fun BotExchange.toPopupState(): TeammatePopupState = TeammatePopupState(
    requester = asker.name.takeIf { it.isNotBlank() },
    target = helper.name.takeIf { it.isNotBlank() },
    handoff = toHandoffStatus(),
    generic = false,
    requesterBotId = asker.botId,
    targetBotId = helper.botId,
)

private fun Message.hasDisplayableExchangeText(): Boolean {
    if (kind == Message.Kind.ACTIVITY || kind == Message.Kind.COMPACTION) return false
    val body = peerAskContent?.body ?: text
    return !body.isNullOrBlank()
}

fun scopeExchangeMessages(messages: List<Message>, exchange: BotExchange): List<Message> {
    val windowed = messages.filter { msg ->
        msg.at >= exchange.createdAt - EXCHANGE_WINDOW_SLACK_MS &&
            (exchange.finishedAt == null || msg.at <= exchange.finishedAt + EXCHANGE_WINDOW_SLACK_MS)
    }
    if (exchange.id.isNotEmpty()) {
        val matchIndex = messages.indexOfFirst { it.handoff?.id == exchange.id }
        if (matchIndex >= 0) {
            val scoped = mutableListOf(messages[matchIndex])
            for (index in (matchIndex + 1) until messages.size) {
                val msg = messages[index]
                if (msg.role == Message.Role.USER && msg.steered != true) break
                if (exchange.finishedAt != null && msg.at > exchange.finishedAt) break
                scoped += msg
            }
            if (scoped.any { it.hasDisplayableExchangeText() }) return scoped
            val windowedDisplayable = windowed.filter { it.hasDisplayableExchangeText() }
            if (windowedDisplayable.isNotEmpty()) return windowedDisplayable
            val allDisplayable = messages.filter { it.hasDisplayableExchangeText() }
            if (allDisplayable.isNotEmpty()) return allDisplayable.takeLast(EXCHANGE_FALLBACK_LIMIT)
            return scoped
        }
    }
    if (windowed.any { it.hasDisplayableExchangeText() }) return windowed
    val allDisplayable = messages.filter { it.hasDisplayableExchangeText() }
    if (allDisplayable.isNotEmpty()) return allDisplayable.takeLast(EXCHANGE_FALLBACK_LIMIT)
    return if (windowed.isNotEmpty()) windowed else messages.takeLast(EXCHANGE_FALLBACK_LIMIT)
}
