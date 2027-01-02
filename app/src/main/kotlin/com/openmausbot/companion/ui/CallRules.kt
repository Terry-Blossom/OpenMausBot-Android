package com.openmausbot.companion.ui

import android.media.AudioDeviceInfo
import com.openmausbot.companion.core.Message

/** What an audio-route update should do with the platform's communication device. */
sealed class CallAudioRoute {
    data class SetDevice(val type: Int) : CallAudioRoute()
    data object ClearDevice : CallAudioRoute()
    data object None : CallAudioRoute()
}

/**
 * Pure routing decisions for an active call. The change listener fires when
 * `setCommunicationDevice` lands, so choosing "already there" must produce
 * [CallAudioRoute.None] and leave the device alone.
 */
object CallAudioRules {
    val earpiecePreference: List<Int> = listOf(
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
    )

    fun routeAction(
        availableTypes: List<Int>,
        currentType: Int?,
        useSpeaker: Boolean,
    ): CallAudioRoute {
        val target = if (useSpeaker) {
            availableTypes.firstOrNull { it == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        } else {
            earpiecePreference.firstNotNullOfOrNull { preferred ->
                availableTypes.firstOrNull { it == preferred }
            }
        }
        return when {
            target != null && target != currentType -> CallAudioRoute.SetDevice(target)
            target == null && !useSpeaker && currentType != null -> CallAudioRoute.ClearDevice
            else -> CallAudioRoute.None
        }
    }
}

/** How the active call overlay is presented on screen. */
enum class CallDisplayMode { FULL, COMPACT, BUBBLE }

/**
 * Safe-area clamping and edge-snapping rules for the floating call bubble and
 * compact control card so neither overlaps top headers or bottom bars.
 */
object CallOverlayPlacement {
    const val DEFAULT_Y_FRACTION = 0.22f
    const val TOP_SAFE_CLEARANCE_DP = 68f
    const val BOTTOM_SAFE_CLEARANCE_DP = 92f
    const val EDGE_MARGIN_DP = 12f

    fun clampY(rawY: Float, minY: Float, maxY: Float): Float =
        if (maxY <= minY) minY else rawY.coerceIn(minY, maxY)

    fun snapToRight(centerX: Float, containerWidth: Float): Boolean =
        centerX >= containerWidth / 2f

    fun yFractionFromOffset(y: Float, minY: Float, maxY: Float): Float {
        val span = maxY - minY
        if (span <= 0f) return 0f
        return ((y - minY) / span).coerceIn(0f, 1f)
    }

    fun yOffsetFromFraction(fraction: Float, minY: Float, maxY: Float): Float {
        val span = maxY - minY
        if (span <= 0f) return minY
        return clampY(minY + span * fraction.coerceIn(0f, 1f), minY, maxY)
    }
}

/** Where a call is — `CallView.Phase` on iOS. */
enum class CallPhase { LISTENING, SENDING, WORKING, SPEAKING }

/** What the call does next, decided from what just changed. */
sealed class CallAction {
    /** A pending approval or question: announce it, then listen. */
    data class Announce(val text: String) : CallAction()

    /** A reply landed: read it, then listen. */
    data class SayReply(val text: String) : CallAction()

    /** An activity chip the harness phrased for a voice: read it, then keep working. */
    data class SayChip(val text: String) : CallAction()

    /** The bot went busy while the mic was open: close it and wait. */
    data object StopListeningAndWork : CallAction()

    /** The bot went idle with nothing to say: open the mic. */
    data object Listen : CallAction()

    data object None : CallAction()
}

/**
 * The call loop's decisions, with no audio in them — the rules half of
 * `ios/App/CallView.swift`.
 *
 * Half-duplex on purpose: the microphone is live only while the bot is not
 * speaking. A recognizer that hears even a little of the bot's own voice
 * sends it back as a message, and the two of them talk forever.
 */
object CallRules {
    /** The turn ends this long after the transcript last changed — the desktop's endpointer. */
    const val ENDPOINT_GAP_MILLIS: Long = 850L

    fun phaseText(phase: CallPhase, name: String, isJa: Boolean = false): String = when (phase) {
        CallPhase.LISTENING -> if (isJa) "聴いています…" else "Listening…"
        CallPhase.SENDING -> if (isJa) "送信中…" else "Sending…"
        CallPhase.WORKING -> if (isJa) "$name が作業中…" else "$name is working…"
        CallPhase.SPEAKING -> if (isJa) "応答中…" else "Speaking"
    }

    fun noVoiceNote(name: String, isJa: Boolean = false): String =
        if (isJa) "$name の音声を有効にするにはパソコン側の設定を確認してください。"
        else "Set up voice on your computer to hear $name."

    fun shouldRunTurnFallback(
        started: Boolean,
        liveActive: Boolean,
        liveConnecting: Boolean,
        hasLiveCallId: Boolean,
        liveFailed: Boolean = false,
    ): Boolean = started && !liveActive && !liveConnecting && !hasLiveCallId && !liveFailed

    fun clearStaleNoVoiceNote(currentNote: String?, name: String, isJa: Boolean): String? {
        if (currentNote == null) return null
        return if (currentNote == noVoiceNote(name, isJa) || currentNote == noVoiceNote(name, !isJa)) {
            null
        } else {
            currentNote
        }
    }

    fun microphonePermissionNote(isJa: Boolean = false): String =
        if (isJa) "音声通話を始めるにはマイクの権限が必要です。"
        else "Microphone permission is needed to start a voice call."

    fun microphoneDeniedNote(isJa: Boolean = false): String =
        if (isJa) "マイクの権限が許可されていないため、通話を開始できません。"
        else "Microphone permission was denied, so the call cannot start."

    /**
     * Approvals and questions are announced, not answered by voice: saying
     * "yes" to a permission is not the kind of thing to infer from a sentence
     * that happened to contain the word.
     */
    fun announcement(name: String, isPermission: Boolean, isJa: Boolean = false): String =
        if (isJa) {
            if (isPermission) {
                "$name が許可を求めています。チャットを開いて回答してください。"
            } else {
                "$name から質問があります。チャットを開いて回答してください。"
            }
        } else {
            "$name ${if (isPermission) "is asking for permission" else "has a question"}. Open the chat to answer it."
        }

    /**
     * `react()` in the Swift. [fresh] are the messages that arrived since the
     * last look; [pendingCard] the newest unanswered card; [announced] the
     * request ids already spoken.
     */
    fun react(
        name: String,
        fresh: List<Message>,
        pendingCard: Message?,
        announced: Set<String>,
        phase: CallPhase,
        busy: Boolean,
        speakerSpeaking: Boolean,
        isJa: Boolean = false,
    ): CallAction {
        val request = pendingCard?.card?.requestId
        if (pendingCard != null && request != null && request !in announced && phase != CallPhase.SPEAKING) {
            return CallAction.Announce(announcement(name, pendingCard.card?.tool != null, isJa))
        }
        val reply = fresh.lastOrNull {
            it.role == Message.Role.BOT && it.kind == Message.Kind.TEXT && !it.text.isNullOrBlank()
        }
        if (reply != null) return CallAction.SayReply(reply.text.orEmpty())
        val chip = fresh.lastOrNull { it.kind == Message.Kind.ACTIVITY && it.tool?.spoken != null }
        if (chip != null && phase == CallPhase.WORKING) return CallAction.SayChip(chip.tool?.spoken.orEmpty())
        if (busy) {
            return if (phase == CallPhase.LISTENING || phase == CallPhase.SENDING) {
                CallAction.StopListeningAndWork
            } else {
                CallAction.None
            }
        }
        if ((phase == CallPhase.WORKING || phase == CallPhase.SENDING) && !speakerSpeaking) return CallAction.Listen
        return CallAction.None
    }
}
