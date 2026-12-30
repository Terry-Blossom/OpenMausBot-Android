package com.openmausbot.companion.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

/**
 * The desktop's `handoffLine`: the state of a teammate hand-off a bot asked
 * for, carried on the peer request row it tracks (`message.handoff`).
 *
 * Wire shape (PC): `{ id, state, at, why?, forPerson?: { name, private? },
 * waitingOn?: { kind: "person"|"bot", name } }`. Every field has a default and
 * [CompanionJson] ignores unknown keys, so older, newer and partial shapes
 * never drop the enclosing message. [doneWhen] is not part of every desktop's
 * line but is accepted when present.
 */
@Serializable
data class HandoffForPerson(
    val name: String = "",
    /** `private` on the wire: the hand-off is for that person only. */
    @SerialName("private") val isPrivate: Boolean = false,
)

@Serializable
data class HandoffWaitingOn(
    val kind: String = "",
    val name: String = "",
) {
    val isBot: Boolean get() = kind.trim().equals("bot", ignoreCase = true)
    val isPerson: Boolean get() = kind.trim().equals("person", ignoreCase = true)
}

@Serializable(with = HandoffStateSerializer::class)
enum class HandoffState { CLAIMED, WORKING, WAITING, DONE, FAILED, UNKNOWN }

/** A future desktop state stays decodable and harmless rather than rejecting the message. */
object HandoffStateSerializer : KSerializer<HandoffState> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("HandoffState", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): HandoffState {
        val raw = if (decoder is JsonDecoder) {
            (decoder.decodeJsonElement() as? JsonPrimitive)?.takeIf { it.isString }?.content
        } else {
            runCatching { decoder.decodeString() }.getOrNull()
        }
        return fromWire(raw)
    }

    override fun serialize(encoder: Encoder, value: HandoffState) {
        encoder.encodeString(if (value == HandoffState.UNKNOWN) "unknown" else value.name.lowercase())
    }

    internal fun fromWire(raw: String?): HandoffState = when (raw?.trim()?.lowercase()) {
        "claimed" -> HandoffState.CLAIMED
        "working" -> HandoffState.WORKING
        "waiting" -> HandoffState.WAITING
        "done" -> HandoffState.DONE
        "failed" -> HandoffState.FAILED
        else -> HandoffState.UNKNOWN
    }
}

/** One `handoffLine` object as the computer puts it on a peer request message. */
@Serializable
data class HandoffStatus(
    val id: String = "",
    val state: HandoffState = HandoffState.UNKNOWN,
    val at: Double = 0.0,
    /** Why the hand-off failed, when it did. */
    val why: String? = null,
    val forPerson: HandoffForPerson? = null,
    val waitingOn: HandoffWaitingOn? = null,
    /** Done-when criteria, when the row or this line carries them. */
    val doneWhen: String? = null,
)

/** Claimed, working or waiting is still in flight; done, failed and unknown are settled. */
val HandoffState.isActive: Boolean
    get() = this == HandoffState.CLAIMED || this == HandoffState.WORKING || this == HandoffState.WAITING

/** The desktop's `chat.handoff.*`, `chat.handoffDoneWhen` and `chat.teammatesWorking` wording. */
object HandoffCopy {
    const val ARROW: String = "←→"

    fun teammatesWorking(isJa: Boolean): String = if (isJa) "チームメイトが作業中" else "Teammates working"
    fun claimed(isJa: Boolean): String = if (isJa) "引き受け済み" else "Claimed"
    fun working(isJa: Boolean): String = if (isJa) "作業中" else "Working"
    fun done(isJa: Boolean): String = if (isJa) "完了" else "Done"
    fun failed(isJa: Boolean): String = if (isJa) "失敗" else "Failed"
    fun failedWhy(why: String, isJa: Boolean): String = if (isJa) "失敗：$why" else "Failed: $why"
    fun waitingOnName(name: String, isJa: Boolean): String = if (isJa) "$name 待ち" else "Waiting on $name"
    fun waitingOnTeammate(isJa: Boolean): String = if (isJa) "チームメイト待ち" else "Waiting on a teammate"
    fun waitingOnYou(isJa: Boolean): String = if (isJa) "あなたの対応待ち" else "Waiting on you"
    fun requesting(isJa: Boolean): String = if (isJa) "依頼中…" else "Requesting…"
    fun workingEllipsis(isJa: Boolean): String = if (isJa) "作業中…" else "Working…"
    fun needsAttention(isJa: Boolean): String = if (isJa) "対応が必要" else "Needs attention"
    fun doneWhen(criteria: String, isJa: Boolean): String =
        if (isJa) "完了の条件：$criteria" else "Done when: $criteria"

    /** `chat.handoff.waitingOn` / `waitingOnTeammate` / `waitingOnYou`. */
    fun waitingOnLabel(waitingOn: HandoffWaitingOn?, isJa: Boolean): String? {
        val waiting = waitingOn ?: return null
        val name = waiting.name.trim()
        return when {
            waiting.isBot -> if (name.isNotEmpty()) waitingOnName(name, isJa) else waitingOnTeammate(isJa)
            waiting.isPerson -> if (name.isNotEmpty()) waitingOnName(name, isJa) else waitingOnYou(isJa)
            name.isNotEmpty() -> waitingOnName(name, isJa)
            else -> waitingOnTeammate(isJa)
        }
    }

    /** The state word alone, with the waiting-on name interpolated. */
    fun stateLabel(handoff: HandoffStatus, isJa: Boolean): String? = when (handoff.state) {
        HandoffState.CLAIMED -> claimed(isJa)
        HandoffState.WORKING -> working(isJa)
        HandoffState.WAITING -> waitingOnLabel(handoff.waitingOn, isJa) ?: waitingOnTeammate(isJa)
        HandoffState.DONE -> done(isJa)
        HandoffState.FAILED -> failed(isJa)
        HandoffState.UNKNOWN -> null
    }

    /**
     * Compact status wording for the bottom `BotExchangeLine`-style popup pill:
     * `依頼中…` / `作業中…` / `対応が必要` / `{name} 待ち` (and matching English).
     * Settled states (`done`, `failed`, `unknown`) stay hidden.
     */
    fun exchangeStatusLabel(handoff: HandoffStatus, isJa: Boolean): String? = when (handoff.state) {
        HandoffState.CLAIMED -> requesting(isJa)
        HandoffState.WORKING -> workingEllipsis(isJa)
        HandoffState.WAITING -> {
            val waiting = handoff.waitingOn
            val name = waiting?.name?.trim().orEmpty()
            when {
                waiting?.isPerson == true && name.isEmpty() -> needsAttention(isJa)
                waiting != null -> waitingOnLabel(waiting, isJa)
                else -> waitingOnTeammate(isJa)
            }
        }
        HandoffState.DONE, HandoffState.FAILED, HandoffState.UNKNOWN -> null
    }

    /** `chat.handoff.for` / `forPrivate`: `{status} · for {name}`. */
    fun forPerson(status: String, name: String, isPrivate: Boolean, isJa: Boolean): String =
        if (isJa) {
            if (isPrivate) "$status · $name 宛て（非公開）" else "$status · $name 宛て"
        } else {
            if (isPrivate) "$status · for $name (private)" else "$status · for $name"
        }

    /**
     * The line shown on the peer request row in the transcript. A failed
     * hand-off carries its reason; a for-person hand-off adds who it serves.
     */
    fun transcriptBadge(handoff: HandoffStatus, isJa: Boolean): String? {
        val base = when (handoff.state) {
            HandoffState.FAILED -> handoff.why?.trim()?.takeIf { it.isNotEmpty() }?.let { failedWhy(it, isJa) }
                ?: failed(isJa)
            else -> stateLabel(handoff, isJa)
        } ?: return null
        val person = handoff.forPerson
        val name = person?.name?.trim().orEmpty()
        if (name.isEmpty()) return base
        return forPerson(base, name, person?.isPrivate == true, isJa)
    }
}

/** What the bottom teammate block shows; null means it stays hidden. */
data class TeammatePopupState(
    val requester: String? = null,
    val target: String? = null,
    val handoff: HandoffStatus? = null,
    val doneWhen: String? = null,
    /** True when the desktop's waiting-for-teammates flag alone puts the block up. */
    val generic: Boolean = false,
    val requesterBotId: String? = null,
    val targetBotId: String? = null,
) {
    /** True when both ends of the hand-off are known and distinct. */
    val hasPair: Boolean get() = pairLabel() != null

    /** `A ←→ B`, when both ends are known and different. */
    fun pairLabel(): String? {
        val a = requester?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val b = target?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (a.equals(b, ignoreCase = true)) return null
        return "$a ${HandoffCopy.ARROW} $b"
    }

    /** Status word for the bottom exchange pill (`依頼中…`, `作業中…`, `対応が必要`, `{name} 待ち`). */
    fun statusLabel(isJa: Boolean): String? {
        if (generic) return null
        return handoff?.let { HandoffCopy.exchangeStatusLabel(it, isJa) }
    }

    /** The pill's one-line label: `A ←→ B · 作業中…`, `Waiting on {name}`, or `Teammates working`. */
    fun headline(isJa: Boolean): String {
        val h = handoff
        if (h == null || generic) return HandoffCopy.teammatesWorking(isJa)
        val status = HandoffCopy.exchangeStatusLabel(h, isJa) ?: return HandoffCopy.teammatesWorking(isJa)
        val pair = pairLabel()
        if (pair != null) return "$pair · $status"
        return status
    }

    /** Lines shown when the pill is expanded: the full badge plus the done-when criteria. */
    fun details(isJa: Boolean): List<String> {
        if (generic) return emptyList()
        val h = handoff ?: return emptyList()
        val lines = mutableListOf<String>()
        HandoffCopy.transcriptBadge(h, isJa)?.let { lines += it }
        doneWhen?.trim()?.takeIf { it.isNotEmpty() }?.let { lines += HandoffCopy.doneWhen(it, isJa) }
        return lines.distinct()
    }

    fun hasDetails(isJa: Boolean): Boolean {
        if (generic || handoff == null) return false
        if (!doneWhen.isNullOrBlank()) return true
        if (handoff.state == HandoffState.FAILED && !handoff.why.isNullOrBlank()) return true
        if (!handoff.forPerson?.name.isNullOrBlank()) return true
        if (handoff.waitingOn != null && handoff.state != HandoffState.WAITING) return true
        return false
    }
}

/**
 * When and what the bottom teammate-to-teammate exchange pill shows.
 * Issue #58 aligns with PC Simple mode: idle `waitingForTeammates` without a
 * concrete active hand-off is merged into the bottom-left `WorkingBubble`
 * instead of rendering a header chip or a duplicate generic bottom pill.
 */
object TeammateWorkingPolicy {
    /** Header status chip was removed in Issue #58 (shown in `WorkingBubble` instead). */
    fun showsHeaderStatus(chat: Chat): Boolean = false

    /** The newest still-in-flight hand-off on the visible transcript, if any. */
    fun activeHandoffMessage(transcript: List<Message>): Message? {
        var best: IndexedValue<Message>? = null
        transcript.forEachIndexed { index, message ->
            if (message.handoff?.state?.isActive == true) {
                val current = best
                if (current == null || message.at > current.value.at ||
                    (message.at == current.value.at && index > current.index)
                ) {
                    best = IndexedValue(index, message)
                }
            }
        }
        return best?.value
    }

    fun activeHandoff(transcript: List<Message>): HandoffStatus? = activeHandoffMessage(transcript)?.handoff

    /**
     * Finds the newest `comm` chip naming a bot other than this chat's bot,
     * checking [preferredMessage] first and then scanning from the newest
     * non-steered user message forward in reverse order.
     */
    fun latestCommPartner(
        transcript: List<Message>,
        excludeBotId: String? = null,
        excludeName: String? = null,
        preferredMessage: Message? = null,
    ): CommChip? {
        fun matching(comm: CommChip?): CommChip? {
            comm ?: return null
            val withId = comm.withBotId.trim().takeIf { it.isNotEmpty() }
            val withName = comm.withName.trim().takeIf { it.isNotEmpty() } ?: return null
            val sameId = withId != null && !excludeBotId.isNullOrBlank() && withId == excludeBotId.trim()
            val sameName = withId == null && !excludeName.isNullOrBlank() &&
                withName.equals(excludeName.trim(), ignoreCase = true)
            return if (sameId || sameName) null else comm
        }
        matching(preferredMessage?.comm)?.let { return it }
        val lastUserIndex = transcript.indexOfLast { msg ->
            msg.role == Message.Role.USER && msg.kind == Message.Kind.TEXT && msg.steered != true
        }
        val searchFrom = if (lastUserIndex >= 0) transcript.subList(lastUserIndex, transcript.size) else transcript
        return searchFrom.asReversed().firstNotNullOfOrNull { matching(it.comm) }
    }

    /**
     * The bottom exchange pill's model, or null when it should stay hidden.
     * Shows only while a concrete hand-off on the transcript is still active
     * (`claimed`, `working`, or `waiting`). Idle `waitingForTeammates` alone
     * returns null so it stays exclusively in the bottom-left `WorkingBubble`.
     */
    fun popup(chat: Chat, transcript: List<Message>): TeammatePopupState? {
        val message = activeHandoffMessage(transcript)
        val handoff = message?.handoff ?: return null
        val bot = (chat as? Chat.BotChat)?.bot
        val chatBotId = bot?.id?.trim()?.takeIf { it.isNotEmpty() }
        val chatName = bot?.name?.trim()?.takeIf { it.isNotEmpty() }
        val peer = message.peerAskContent
        val peerName = peer?.name?.trim()?.takeIf { it.isNotEmpty() }
        val peerBotId = peer?.botId?.trim()?.takeIf { it.isNotEmpty() }
        val fromName = message.from?.name?.trim()?.takeIf { it.isNotEmpty() }
        val fromBotId = message.from?.botId?.trim()?.takeIf { it.isNotEmpty() }
        val waitingOn = handoff.waitingOn
        val waitingBot = waitingOn?.takeIf { waitingOn.name.isNotBlank() && (waitingOn.isBot || waitingOn.kind.isBlank()) }
            ?.name?.trim()?.takeIf { it.isNotEmpty() }
        val waitingOnPerson = waitingOn?.isPerson == true
        val commPartner = if (peerName == null && !waitingOnPerson) {
            latestCommPartner(
                transcript = transcript,
                excludeBotId = chatBotId,
                excludeName = chatName,
                preferredMessage = message,
            )
        } else {
            null
        }
        val commTargetName = commPartner?.withName?.trim()?.takeIf { it.isNotEmpty() }
        val commTargetBotId = commPartner?.withBotId?.trim()?.takeIf { it.isNotEmpty() }
        val requester = peerName ?: fromName ?: if (message.role == Message.Role.BOT) chatName else null
        val requesterBotId = when {
            peerName != null -> peerBotId
            fromName != null -> fromBotId
            message.role == Message.Role.BOT -> chatBotId
            else -> null
        }
        val target = when {
            // An incoming peer request: the requester is the peer and this chat's bot is working on it.
            peerName != null -> chatName
            // An outgoing row: keep the waited-on bot even in WAITING so both avatars and names stay visible.
            waitingBot != null -> waitingBot
            // Fallback to the newest comm chip in the current turn naming a different bot.
            commTargetName != null -> commTargetName
            else -> null
        }
        val targetBotId = when {
            peerName != null -> chatBotId
            waitingBot != null -> commPartner
                ?.takeIf { it.withName.trim().equals(waitingBot, ignoreCase = true) }
                ?.withBotId?.trim()?.takeIf { it.isNotEmpty() }
            commTargetName != null -> commTargetBotId
            else -> null
        }
        val doneWhen = handoff.doneWhen?.trim()?.takeIf { it.isNotEmpty() }
            ?: message.doneWhen?.trim()?.takeIf { it.isNotEmpty() }
        return TeammatePopupState(
            requester = requester,
            target = target,
            handoff = handoff,
            doneWhen = doneWhen,
            generic = false,
            requesterBotId = requesterBotId,
            targetBotId = targetBotId,
        )
    }
}
