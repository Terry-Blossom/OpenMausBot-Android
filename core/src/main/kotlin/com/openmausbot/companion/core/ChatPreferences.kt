package com.openmausbot.companion.core

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/** How much of a bot's working activity the transcript shows. */
enum class ActivityDetail(val wireValue: String, val label: String, val caption: String) {
    FULL("full", "Full", "Every step a bot takes."),
    REDUCED("reduced", "Reduced", "Steps fold into one line. Failures always show."),
    HIDDEN("hidden", "Hidden", "No activity, only messages."),
    ;

    fun localizedLabel(isJa: Boolean = false): String = if (!isJa) label else when (this) {
        FULL -> "詳細"
        REDUCED -> "シンプル"
        HIDDEN -> "オフ"
    }

    fun localizedCaption(isJa: Boolean = false): String = if (!isJa) caption else when (this) {
        FULL -> "すべてのツール呼び出しと作業ステップを表示します。"
        REDUCED -> "ステップを1行にまとめます。失敗は常に表示されます。"
        HIDDEN -> "アクティビティを非表示にし、メッセージのみ表示します。"
    }

    companion object {
        fun fromWire(value: String?): ActivityDetail =
            entries.firstOrNull { it.wireValue == value } ?: FULL
    }
}

/** One user-editable chip on the composer's quick-reply row. */
@Serializable
data class QuickReply(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val icon: String,
) {
    fun localizedLabel(isJa: Boolean = false): String = localizedTitle(isJa)

    fun localizedTitle(isJa: Boolean = false): String =
        if (!isJa) title else DEFAULT_TITLES_JA[id]?.takeIf { title == DEFAULT_TITLES_EN[id] } ?: title

    fun localizedPrompt(isJa: Boolean = false): String =
        if (!isJa) prompt else DEFAULT_PROMPTS_JA[id]?.takeIf { prompt == DEFAULT_PROMPTS_EN[id] } ?: prompt

    companion object {
        val DEFAULTS: List<QuickReply> = listOf(
            QuickReply("default.diff", "Show diff", "Show latest git diff", "diff"),
            QuickReply("default.tests", "Run tests", "Run all automated tests", "tests"),
            QuickReply("default.explain", "Explain steps", "Explain the changes in detail", "explain"),
            QuickReply("default.next", "What's next?", "What should we do next?", "next"),
        )

        private val DEFAULT_TITLES_EN: Map<String, String> = DEFAULTS.associate { it.id to it.title }
        private val DEFAULT_PROMPTS_EN: Map<String, String> = DEFAULTS.associate { it.id to it.prompt }
        private val DEFAULT_TITLES_JA: Map<String, String> = mapOf(
            "default.diff" to "差分を表示",
            "default.tests" to "テスト実行",
            "default.explain" to "手順を説明",
            "default.next" to "次は？",
        )
        private val DEFAULT_PROMPTS_JA: Map<String, String> = mapOf(
            "default.diff" to "最新の git diff を表示してください",
            "default.tests" to "すべての自動テストを実行してください",
            "default.explain" to "変更内容を詳しく説明してください",
            "default.next" to "次に何をすればよいですか？",
        )

        fun defaults(isJa: Boolean = false): List<QuickReply> =
            if (!isJa) DEFAULTS
            else DEFAULTS.map {
                it.copy(
                    title = DEFAULT_TITLES_JA.getValue(it.id),
                    prompt = DEFAULT_PROMPTS_JA.getValue(it.id),
                )
            }

        val ICON_CHOICES: List<String> = listOf(
            "next", "diff", "tests", "explain", "build", "bug", "document", "terminal",
            "send", "search", "history", "list",
        )

        fun encode(replies: List<QuickReply>): String =
            runCatching { CompanionJson.encodeToString(replies) }.getOrDefault("")

        /**
         * An empty or corrupt store falls back to defaults. An encoded empty list is a deliberate
         * choice and remains empty.
         */
        fun decode(json: String): List<QuickReply> {
            if (json.isEmpty()) return DEFAULTS
            val decoded = runCatching {
                CompanionJson.decodeFromString<List<QuickReply>>(json)
            }.getOrElse { return DEFAULTS }
            val ids = decoded.map { it.id.trim() }
            if (ids.any(String::isEmpty) || ids.toSet().size != ids.size) return DEFAULTS
            return decoded
        }
    }
}

/** A transcript item: one message, consecutive activity, or completed narration. */
sealed interface TranscriptRow {
    val head: Message
    val id: String
    val at: Double get() = head.at
    val endAt: Double
    val role: Message.Role get() = head.role
    val kind: Message.Kind get() = head.kind
    val senderName: String? get() = head.from?.name

    /** Search and pagination anchors can land inside a folded row. */
    fun containsMessage(messageId: String): Boolean = when (this) {
        is Single -> message.id == messageId
        is ActivityRun -> items.any { it.id == messageId }
        is AssistantTurn -> items.any { it.id == messageId }
    }

    data class Single(val message: Message) : TranscriptRow {
        override val head: Message get() = message
        override val id: String get() = message.id
        override val endAt: Double get() = message.at
    }

    data class ActivityRun(val items: List<Message>) : TranscriptRow {
        init {
            require(items.isNotEmpty()) { "An activity run must contain at least one message." }
        }

        override val head: Message get() = items.first()
        override val id: String get() = "run.${head.id}"
        override val endAt: Double get() = items.last().at
        val running: Boolean get() = items.any { it.tool?.ok == null }
    }

    data class AssistantTurn(val turnId: String, val items: List<Message>, val elapsed: Double) : TranscriptRow {
        init {
            require(items.isNotEmpty()) { "A turn fold must contain narration." }
        }

        override val head: Message get() = items.first()
        override val id: String get() = "turn.$turnId"
        override val endAt: Double get() = items.last().at
        val label: String get() = label(isJa = false)

        fun label(isJa: Boolean): String {
            if (elapsed < 1_000) return if (isJa) "作業完了" else "Worked"
            val seconds = (elapsed / 1_000).toLong()
            val duration = if (isJa) {
                if (seconds < 60) "${seconds}秒" else "${seconds / 60}分${(seconds % 60)}秒"
            } else {
                if (seconds < 60) "${seconds}s"
                else "${seconds / 60}m ${(seconds % 60).toString().padStart(2, '0')}s"
            }
            return if (isJa) "${duration}作業" else "Worked for $duration"
        }
    }
}

/**
 * The one line a roster row shows under a chat's name.
 *
 * Folded by the same rule as the transcript, and for the same reason: a reader who has turned
 * activity off has said they do not want to see tool calls, and the roster is where they see the
 * most of them — one per chat, on the screen they spend the most time on. Reading the preview off
 * the raw last message made "Hidden" mean "hidden in one place".
 */
fun rosterPreview(
    messages: List<Message>,
    detail: ActivityDetail,
    isJa: Boolean = false,
): String =
    when (val last = transcriptRows(messages, detail).lastOrNull()) {
        null -> ""
        is TranscriptRow.Single -> previewText(last.message, isJa)
        is TranscriptRow.ActivityRun -> if (isJa) {
            if (last.running) "${last.items.size} ステップ実行中" else "${last.items.size} ステップ実行"
        } else {
            "${if (last.running) "Running" else "Ran"} ${last.items.size} steps"
        }
        is TranscriptRow.AssistantTurn -> last.label(isJa)
    }

/** What a single message reads as in a roster row. */
internal fun previewText(message: Message, isJa: Boolean = false): String = when (message.kind) {
    Message.Kind.TEXT -> message.webhookContent?.task ?: message.text.orEmpty()
    // a pending card's question is the preview; the roster row already says
    // "waiting on you" beside it
    Message.Kind.OPTIONS -> {
        val card = message.card
        when {
            card == null -> ""
            card.isPending && card.requestId != null && card.subtitle.isNotEmpty() -> card.subtitle
            else -> card.title
        }
    }
    Message.Kind.ACTIVITY -> message.tool?.name.orEmpty()
    Message.Kind.SCREEN -> if (isJa) "スクリーンショット" else "Screenshot"
    Message.Kind.DIGEST -> ""
    Message.Kind.COMPACTION -> message.compaction?.chipText ?: message.text.orEmpty()
    Message.Kind.WIDGET -> message.widget?.parsedRoot?.title?.takeIf { it.isNotBlank() }
        ?: message.text?.takeIf { it.isNotBlank() }
        ?: if (isJa) "インタラクティブカード" else "Interactive card"
    Message.Kind.SECRET -> message.secret?.label?.takeIf { it.isNotBlank() }
        ?: message.text?.takeIf { it.isNotBlank() }
        ?: if (isJa) "認証情報の入力" else "Credential request"
    Message.Kind.UNKNOWN -> message.text.orEmpty()
}

/**
 * Rows the harness writes about a turn rather than in it: tool chips and, since
 * Phase 0, the digest and compaction receipts. Hidden together, because a reader
 * who turned activity off does not want the summary of exactly those calls either.
 * Port of `isActivityReceipt` in `ChatPreferences.swift`.
 */
fun isActivityReceipt(message: Message): Boolean = when (message.kind) {
    Message.Kind.ACTIVITY, Message.Kind.DIGEST, Message.Kind.COMPACTION -> true
    Message.Kind.OPTIONS -> message.card?.let { it.isPermission && !it.isPending } == true
    else -> false
}

/**
 * Fold a transcript to the selected activity detail. Failed steps are never folded in reduced
 * mode; hidden mode intentionally removes all activity, including failures.
 *
 * [keepPlanSteps] keeps plan-step tool rows as [TranscriptRow.Single] in every mode: the chat
 * screen turns their anchor into the dedicated plan card (a plan stays visible even when tool
 * activity is hidden, like the desktop's dedicated card).
 */
fun transcriptRows(
    messages: List<Message>,
    detail: ActivityDetail,
    keepPlanSteps: Boolean = false,
): List<TranscriptRow> {
    // Only a server completion marker makes narration foldable. Legacy and
    // unfinished turns stay visible, matching desktop and iOS.
    val narration = mutableMapOf<String, MutableList<Message>>()
    val startedAt = mutableMapOf<String, Double>()
    var lastUserAt: Double? = null
    val folds = mutableMapOf<String, TranscriptRow.AssistantTurn>()
    val hiddenIds = mutableSetOf<String>()
    for (message in messages) {
        if (message.role == Message.Role.USER) lastUserAt = message.at
        val turnId = message.turnId?.takeIf { it.isNotEmpty() } ?: continue
        if (message.role != Message.Role.BOT || message.kind != Message.Kind.TEXT) continue
        if (message.turnTerminal == true) {
            val items = narration.remove(turnId)?.takeIf { it.isNotEmpty() } ?: continue
            folds[items.first().id] = TranscriptRow.AssistantTurn(
                turnId, items.toList(), (message.at - (startedAt[turnId] ?: items.first().at)).coerceAtLeast(0.0),
            )
            hiddenIds.addAll(items.map { it.id })
        } else {
            if (turnId !in narration) startedAt[turnId] = lastUserAt ?: message.at
            narration.getOrPut(turnId) { mutableListOf() }.add(message)
        }
    }
    return buildList {
        val run = mutableListOf<Message>()
        fun flush() {
            when (run.size) {
                0 -> Unit
                1 -> add(TranscriptRow.Single(run.single()))
                else -> add(TranscriptRow.ActivityRun(run.toList()))
            }
            run.clear()
        }

        messages.forEach { message ->
            if (message.kind == Message.Kind.DIGEST) return@forEach
            val planStep = keepPlanSteps && isPlanStep(message)
            val turn = folds[message.id]
            if (turn != null) {
                flush()
                add(turn)
            } else if (
                message.id in hiddenIds ||
                (detail == ActivityDetail.HIDDEN && isActivityReceipt(message) && !planStep)
            ) {
                // The reversible turn fold owns narration; Hidden owns tools.
            } else if (planStep || detail != ActivityDetail.REDUCED || message.kind != Message.Kind.ACTIVITY) {
                flush()
                add(TranscriptRow.Single(message))
            } else if (message.tool?.ok == false) {
                flush()
                add(TranscriptRow.Single(message))
            } else {
                run += message
            }
        }
        flush()
    }
}
