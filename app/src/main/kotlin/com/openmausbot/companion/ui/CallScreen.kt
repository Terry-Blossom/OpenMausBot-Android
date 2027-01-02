package com.openmausbot.companion.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.openmausbot.companion.OpenMausApp
import com.openmausbot.companion.R
import com.openmausbot.companion.audio.CallSpeaker
import com.openmausbot.companion.audio.GeminiLiveClient
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.lifecycle.CallForegroundService
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Call mode — the bot on the line, on the phone. The port of
 * `ios/App/CallView.swift`, and deliberately HALF-DUPLEX for the same reason:
 * the microphone is live only while the bot is not speaking. Interrupting is
 * a tap instead.
 *
 * Turn-taking is the silence endpointer in [com.openmausbot.companion.dictation.SpeechDictation.listenForTurn]:
 * the turn ends [CallRules.ENDPOINT_GAP_MILLIS] after the transcript last
 * changed. Waiting is narrated — every activity chip the harness phrases for
 * a voice is read as it lands — so an agent turn of tool calls sounds like
 * someone working rather than a dropped call. Approvals and questions are
 * announced, not answered by voice; answering them happens in the chat.
 */
@Composable
internal fun CallScreen(
    bot: Bot,
    minimized: Boolean = false,
    displayMode: CallDisplayMode = if (minimized) CallDisplayMode.BUBBLE else CallDisplayMode.FULL,
    bubbleOnRight: Boolean = true,
    bubbleYFraction: Float = CallOverlayPlacement.DEFAULT_Y_FRACTION,
    onChangeDisplayMode: ((CallDisplayMode) -> Unit)? = null,
    onUpdateBubblePosition: (onRight: Boolean, yFraction: Float) -> Unit = { _, _ -> },
    onMinimize: () -> Unit = {},
    onExpand: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    fun changeMode(mode: CallDisplayMode) {
        if (onChangeDisplayMode != null) {
            onChangeDisplayMode(mode)
        } else {
            when (mode) {
                CallDisplayMode.FULL -> onExpand()
                CallDisplayMode.COMPACT, CallDisplayMode.BUBBLE -> onMinimize()
            }
        }
    }
    val environment = LocalCompanion.current
    val session = environment.session
    val microphone = environment.dictation
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = remember { CallSpeaker(context) }
    val state by session.state.collectAsState()
    val current = state.bot(bot.id) ?: bot
    val messages = remember(state, current.threadId) { state.visibleTranscript(current.threadId) }
    val transcript by microphone.transcript.collectAsState()
    val microphoneError by microphone.error.collectAsState()
    val speaking by speaker.isSpeaking.collectAsState()

    var phase by remember { mutableStateOf(CallPhase.LISTENING) }
    var note by remember { mutableStateOf<String?>(null) }
    // Everything already on screen when the call starts has been read or
    // ignored — a call must not open by reciting the backlog.
    val spokenIds = remember { mutableSetOf<String>() }
    val announcedRequests = remember { mutableSetOf<String>() }
    var started by remember { mutableStateOf(false) }
    var sayGeneration by remember { mutableStateOf(0) }
    var speakerOn by remember { mutableStateOf(UiPreferences.callSpeakerOn.value) }
    val latestSpeakerOn by rememberUpdatedState(speakerOn)
    var micAllowed by remember { mutableStateOf(environment.permissions.recordAudioGranted()) }
    var micDenied by remember { mutableStateOf(false) }
    var callEnded by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableStateOf(0) }
    var liveClient by remember { mutableStateOf<GeminiLiveClient?>(null) }
    var liveCallId by remember { mutableStateOf<String?>(null) }
    var liveActive by remember { mutableStateOf(false) }
    var liveConnecting by remember { mutableStateOf(false) }
    var liveFailed by remember { mutableStateOf(false) }
    var liveMuted by remember { mutableStateOf(false) }
    var liveHeard by remember { mutableStateOf("") }
    var liveSaid by remember { mutableStateOf("") }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    fun applyAudioRoute(useSpeaker: Boolean) {
        val am = audioManager ?: return
        runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val action = CallAudioRules.routeAction(
                    availableTypes = devices.map { it.type },
                    currentType = am.communicationDevice?.type,
                    useSpeaker = useSpeaker,
                )
                when (action) {
                    is CallAudioRoute.SetDevice -> devices
                        .firstOrNull { it.type == action.type }
                        ?.let { target -> am.setCommunicationDevice(target) }
                    CallAudioRoute.ClearDevice -> am.clearCommunicationDevice()
                    CallAudioRoute.None -> Unit
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = useSpeaker
            }
        }
    }

    LaunchedEffect(callEnded) {
        while (!callEnded) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }

    LaunchedEffect(speakerOn) {
        applyAudioRoute(speakerOn)
    }

    DisposableEffect(current.id) {
        val prevMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        @Suppress("DEPRECATION")
        val prevSpeaker = audioManager?.isSpeakerphoneOn ?: false
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .build()
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
        val commListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AudioManager.OnCommunicationDeviceChangedListener {
                applyAudioRoute(latestSpeakerOn)
            }.also { listener ->
                runCatching {
                    audioManager?.addOnCommunicationDeviceChangedListener(context.mainExecutor, listener)
                }
            }
        } else {
            null
        }
        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    applyAudioRoute(latestSpeakerOn)
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        applyAudioRoute(latestSpeakerOn)
        onDispose {
            CallForegroundService.stop(context)
            runCatching { context.unregisterReceiver(noisyReceiver) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && commListener != null) {
                runCatching { audioManager?.removeOnCommunicationDeviceChangedListener(commListener) }
            }
            runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager?.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    audioManager?.isSpeakerphoneOn = prevSpeaker
                }
                audioManager?.mode = prevMode
            }
        }
    }

    fun listen() {
        phase = CallPhase.LISTENING
        note = null
        microphone.listenForTurn(CallRules.ENDPOINT_GAP_MILLIS) { heard ->
            val said = heard.trim()
            if (said.isEmpty()) {
                listen()
            } else {
                phase = CallPhase.SENDING
                scope.launch { session.send(said, Chat.BotChat(current)) }
            }
        }
    }

    val isJa = LocalCompanion.current.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    val strings = LocalAppStrings.current

    val latestIsJa by rememberUpdatedState(isJa)
    val onMicPermissionResult: (Boolean) -> Unit = remember {
        { granted: Boolean ->
            micAllowed = granted
            micDenied = !granted
            note = if (granted) null else CallRules.microphoneDeniedNote(latestIsJa)
        }
    }

    LaunchedEffect(Unit) {
        if (!environment.permissions.recordAudioGranted()) {
            note = CallRules.microphonePermissionNote(isJa)
            environment.mic.ensure(onMicPermissionResult)
        }
    }

    // A denied microphone is fixed in Settings, not by asking again. Re-read
    // the grant whenever this screen resumes — including the return from
    // Settings — so a late grant starts the call without reopening it.
    LifecycleResumeEffect(Unit) {
        if (environment.permissions.recordAudioGranted()) {
            val wasBlocked = !micAllowed || micDenied
            micAllowed = true
            micDenied = false
            if (wasBlocked) note = null
        }
        onPauseOrDispose {}
    }

    LaunchedEffect(micAllowed, current.id) {
        if (micAllowed && !callEnded) CallForegroundService.start(context, current.name)
    }

    /**
     * Speak with the microphone closed, then return whether this call is
     * still the one that asked (an interrupt or hang-up bumps the generation).
     */
    suspend fun say(text: String): Boolean {
        if (!CallRules.shouldRunTurnFallback(started, liveActive, liveConnecting, liveCallId != null, liveFailed)) {
            return false
        }
        sayGeneration += 1
        val mine = sayGeneration
        phase = CallPhase.SPEAKING
        microphone.stop()
        return try {
            val prepared = session.prepareSpeech(text, current.voice)
            if (!prepared.ready) {
                note = CallRules.noVoiceNote(current.name, isJa)
                return sayGeneration == mine
            }
            val clips = ArrayList<ByteArray>(prepared.utterances.size)
            for (utterance in prepared.utterances) {
                if (sayGeneration != mine) return false
                clips += session.speak(utterance, current.voice)
            }
            if (sayGeneration != mine) return false
            speaker.speak(clips) && sayGeneration == mine
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            note = error.message ?: if (isJa) "音声を再生できませんでした。" else "Couldn't speak that."
            sayGeneration == mine
        }
    }

    fun sayThenListen(text: String) {
        if (!CallRules.shouldRunTurnFallback(started, liveActive, liveConnecting, liveCallId != null, liveFailed)) {
            return
        }
        scope.launch {
            val stillMine = say(text)
            if (stillMine && phase == CallPhase.SPEAKING) listen()
        }
    }

    fun startTurnFallback() {
        liveConnecting = false
        if (current.busy == true) phase = CallPhase.WORKING else listen()
    }

    LaunchedEffect(micAllowed) {
        if (!micAllowed) return@LaunchedEffect
        if (started) return@LaunchedEffect
        started = true
        spokenIds += messages.map { it.id }
        liveConnecting = true
        phase = CallPhase.WORKING
        val liveCfg = session.configStatus()?.live
        val wantsGeminiLive = liveCfg?.provider == "gemini" || (liveCfg?.configured == true && liveCfg.provider == null)
        if (wantsGeminiLive || liveCfg == null) {
            val attempt = runCatching { session.startLiveSession(current.id, current.threadId) }
            val res = attempt.getOrNull()
            if (callEnded) {
                val appScope = (context.applicationContext as? OpenMausApp)?.appScope ?: scope
                res?.call?.callId?.let { id ->
                    appScope.launch(kotlinx.coroutines.Dispatchers.IO) { session.endLiveCall(id) }
                }
                liveConnecting = false
                return@LaunchedEffect
            }
            val gemini = res?.transport?.session
            if (res != null && res.transport.type == "gemini" && gemini != null) {
                liveCallId = res.call.callId
                liveActive = true
                liveConnecting = false
                note = CallRules.clearStaleNoVoiceNote(note, current.name, isJa)
                val client = GeminiLiveClient(
                    session = session,
                    liveSession = gemini,
                    relayToken = res.transport.relayToken,
                    onConnected = {
                        phase = CallPhase.LISTENING
                        note = CallRules.clearStaleNoVoiceNote(note, current.name, isJa)
                    },
                    onSpeakingChanged = { isSpeaking ->
                        phase = if (isSpeaking) CallPhase.SPEAKING else CallPhase.LISTENING
                        if (isSpeaking) {
                            note = CallRules.clearStaleNoVoiceNote(note, current.name, isJa)
                        }
                    },
                    onHeard = { text ->
                        liveHeard = text
                        liveSaid = ""
                    },
                    onSaid = { text ->
                        liveSaid = text
                    },
                    onNotice = { msg -> note = msg },
                    onEnded = { reason ->
                        liveActive = false
                        liveConnecting = false
                        liveClient = null
                        callEnded = true
                        if (reason != "ended") {
                            note = when (reason) {
                                "connection_lost" -> "通話の接続が切れました。"
                                "relay_unavailable" -> "サーバーとの接続が途切れました。"
                                "missing_session" -> "音声通話セッションを開始できませんでした。"
                                else -> "通話が終了しました。"
                            }
                        }
                    },
                )
                liveClient = client
                client.start()
                return@LaunchedEffect
            }
            res?.call?.callId?.let { id -> scope.launch { session.endLiveCall(id) } }
            liveConnecting = false
            if (wantsGeminiLive || attempt.isFailure) {
                // Never silently drop to fake STT+TTS when Gemini Live is configured or session start failed.
                liveFailed = true
                val err = attempt.exceptionOrNull()?.message
                note = err ?: if (isJa) "Gemini Live 通話の開始に失敗しました。" else "Failed to start Gemini Live call."
                return@LaunchedEffect
            }
        }
        startTurnFallback()
    }

    LaunchedEffect(messages, current.busy, isJa) {
        if (!CallRules.shouldRunTurnFallback(started, liveActive, liveConnecting, liveCallId != null, liveFailed)) {
            return@LaunchedEffect
        }
        val fresh = messages.filter { it.id !in spokenIds }
        spokenIds += fresh.map { it.id }
        val pendingCard = messages.lastOrNull { it.card?.isPending == true }
        when (val action = CallRules.react(
            name = current.name,
            fresh = fresh,
            pendingCard = pendingCard,
            announced = announcedRequests,
            phase = phase,
            busy = current.busy == true,
            speakerSpeaking = speaking,
            isJa = isJa,
        )) {
            is CallAction.Announce -> {
                pendingCard?.card?.requestId?.let { announcedRequests += it }
                sayThenListen(action.text)
            }
            is CallAction.SayReply -> sayThenListen(action.text)
            is CallAction.SayChip -> scope.launch {
                val stillMine = say(action.text)
                if (stillMine && phase == CallPhase.SPEAKING) phase = CallPhase.WORKING
            }
            CallAction.StopListeningAndWork -> {
                microphone.stop()
                phase = CallPhase.WORKING
            }
            CallAction.Listen -> listen()
            CallAction.None -> Unit
        }
    }

    LaunchedEffect(microphoneError) { microphoneError?.let { note = it } }

    fun endCallResources() {
        if (callEnded && liveClient == null && liveCallId == null) return
        callEnded = true
        sayGeneration += 1
        microphone.stop()
        speaker.stop()
        liveActive = false
        liveConnecting = false
        liveClient?.close()
        liveClient = null
        CallForegroundService.stop(context)
        val idToEnd = liveCallId
        liveCallId = null
        if (idToEnd != null) {
            // Must outlive the composable scope which is cancelled on dismiss!
            val appScope = (context.applicationContext as? OpenMausApp)?.appScope
            appScope?.launch(kotlinx.coroutines.Dispatchers.IO) {
                session.endLiveCall(idToEnd)
            }
        }
    }

    fun hangUp() {
        endCallResources()
        onDismiss()
    }

    LaunchedEffect(Unit) {
        CallForegroundService.endCallRequests.collect {
            hangUp()
        }
    }

    fun interrupt() {
        if (liveActive) {
            val next = !liveMuted
            liveMuted = next
            liveClient?.setMuted(next)
            return
        }
        if (phase != CallPhase.SPEAKING) return
        sayGeneration += 1
        speaker.stop()
        listen()
    }

    DisposableEffect(Unit) {
        onDispose {
            endCallResources()
            // Leaving before the system sheet is answered must not keep this
            // screen's callback (or its state) alive for a later result.
            environment.mic.cancel(onMicPermissionResult)
        }
    }

    val tint = Color(MausPalette.argb(current.color))
    val phaseLabel = when (phase) {
        CallPhase.LISTENING -> strings.callListening
        CallPhase.SPEAKING -> strings.callSpeaking
        CallPhase.SENDING -> strings.callSending
        CallPhase.WORKING -> if (liveActive) strings.callInProgress else CallRules.phaseText(phase, current.name, isJa)
    }
    val elapsedLabel = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    if (displayMode == CallDisplayMode.BUBBLE || displayMode == CallDisplayMode.COMPACT) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f),
        ) {
            val density = LocalDensity.current
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }
            val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val topSafePx = statusBarTopPx + with(density) { CallOverlayPlacement.TOP_SAFE_CLEARANCE_DP.dp.toPx() }
            val bottomSafePx = navBarBottomPx + with(density) { CallOverlayPlacement.BOTTOM_SAFE_CLEARANCE_DP.dp.toPx() }
            val edgeMarginPx = with(density) { CallOverlayPlacement.EDGE_MARGIN_DP.dp.toPx() }

            if (displayMode == CallDisplayMode.BUBBLE) {
                var bubbleWidthPx by remember { mutableStateOf(with(density) { 104.dp.toPx() }) }
                var bubbleHeightPx by remember { mutableStateOf(with(density) { 44.dp.toPx() }) }
                var isDragging by remember { mutableStateOf(false) }
                var dragX by remember { mutableStateOf(0f) }
                var dragY by remember { mutableStateOf(0f) }

                val maxXPx = (containerWidthPx - edgeMarginPx - bubbleWidthPx).coerceAtLeast(edgeMarginPx)
                val maxYPx = (containerHeightPx - bottomSafePx - bubbleHeightPx).coerceAtLeast(topSafePx)
                val restingX = if (bubbleOnRight) maxXPx else edgeMarginPx
                val restingY = CallOverlayPlacement.yOffsetFromFraction(bubbleYFraction, topSafePx, maxYPx)
                val displayX = if (isDragging) dragX.coerceIn(edgeMarginPx, maxXPx) else restingX
                val displayY = if (isDragging) CallOverlayPlacement.clampY(dragY, topSafePx, maxYPx) else restingY

                val latestRestingX by rememberUpdatedState(restingX)
                val latestRestingY by rememberUpdatedState(restingY)
                val latestMinX by rememberUpdatedState(edgeMarginPx)
                val latestMaxX by rememberUpdatedState(maxXPx)
                val latestMinY by rememberUpdatedState(topSafePx)
                val latestMaxY by rememberUpdatedState(maxYPx)
                val latestContainerWidth by rememberUpdatedState(containerWidthPx)
                val latestBubbleWidth by rememberUpdatedState(bubbleWidthPx)
                val latestOnUpdatePosition by rememberUpdatedState(onUpdateBubblePosition)

                val dotColor = if (liveActive && liveMuted) {
                    MaterialTheme.colorScheme.error
                } else {
                    AppColors.status.success
                }
                val bubbleDescription = if (isJa) {
                    "${current.name}、$phaseLabel、$elapsedLabel。タップして通話操作を表示"
                } else {
                    "${current.name}, $phaseLabel, $elapsedLabel. Tap to show call controls"
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.5.dp, AppColors.hairline),
                    modifier = Modifier
                        .offset { IntOffset(displayX.roundToInt(), displayY.roundToInt()) }
                        .onSizeChanged { size ->
                            bubbleWidthPx = size.width.toFloat()
                            bubbleHeightPx = size.height.toFloat()
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    dragX = latestRestingX
                                    dragY = latestRestingY
                                    isDragging = true
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragX = (dragX + dragAmount.x).coerceIn(latestMinX, latestMaxX)
                                    dragY = CallOverlayPlacement.clampY(
                                        rawY = dragY + dragAmount.y,
                                        minY = latestMinY,
                                        maxY = latestMaxY,
                                    )
                                },
                                onDragEnd = {
                                    val centerX = dragX + latestBubbleWidth / 2f
                                    val snapRight = CallOverlayPlacement.snapToRight(centerX, latestContainerWidth)
                                    val newFraction = CallOverlayPlacement.yFractionFromOffset(
                                        y = dragY,
                                        minY = latestMinY,
                                        maxY = latestMaxY,
                                    )
                                    isDragging = false
                                    latestOnUpdatePosition(snapRight, newFraction)
                                },
                                onDragCancel = { isDragging = false },
                            )
                        }
                        .clip(CircleShape)
                        .clickable { changeMode(CallDisplayMode.COMPACT) }
                        .semantics { contentDescription = bubbleDescription }
                        .testTag("call-bubble"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.size(28.dp)) {
                            BotAvatar(
                                bot = current,
                                size = 28.dp,
                                state = if (phase == CallPhase.SPEAKING) MausState.HAPPY else MausState.IDLE,
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.BottomEnd)
                                    .background(dotColor, CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                            )
                        }
                        Text(
                            text = elapsedLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                var compactHeightPx by remember { mutableStateOf(with(density) { 64.dp.toPx() }) }
                val compactMaxYPx = (containerHeightPx - bottomSafePx - compactHeightPx).coerceAtLeast(topSafePx)
                val compactY = CallOverlayPlacement.yOffsetFromFraction(bubbleYFraction, topSafePx, compactMaxYPx)

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 10.dp,
                    border = BorderStroke(0.5.dp, AppColors.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CallOverlayPlacement.EDGE_MARGIN_DP.dp)
                        .offset { IntOffset(0, compactY.roundToInt()) }
                        .onSizeChanged { size -> compactHeightPx = size.height.toFloat() }
                        .testTag("call-compact-card"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { changeMode(CallDisplayMode.FULL) }
                                .padding(vertical = 2.dp)
                                .testTag("call-expand-full"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BotAvatar(
                                bot = current,
                                size = 34.dp,
                                state = if (phase == CallPhase.SPEAKING) MausState.HAPPY else MausState.IDLE,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = current.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$phaseLabel · $elapsedLabel",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = secondaryTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TouchTarget(
                            onClick = { changeMode(CallDisplayMode.BUBBLE) },
                            size = 36.dp,
                            contentDescription = if (isJa) "最小化" else "Minimize",
                            modifier = Modifier.testTag("call-minimize-bubble"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(secondaryTint.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (liveActive) {
                            TouchTarget(
                                onClick = ::interrupt,
                                size = 36.dp,
                                contentDescription = if (liveMuted) strings.unmuteLabel else strings.muteLabel,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(
                                            if (liveMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
                                            else secondaryTint.copy(alpha = 0.16f),
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_mic),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        TouchTarget(
                            onClick = ::hangUp,
                            size = 36.dp,
                            contentDescription = strings.hangUp,
                            modifier = Modifier.testTag("call-hangup"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(MaterialTheme.colorScheme.error, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_call_end),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onError,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    BackHandler(enabled = displayMode == CallDisplayMode.FULL) { changeMode(CallDisplayMode.BUBBLE) }
    val pulse = rememberInfiniteTransition(label = "speaking")
    val breathe by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "breathe",
    )
    val (leftIcon, leftLabel, leftEnabled) = if (liveActive) {
        Triple(
            R.drawable.ic_mic,
            if (liveMuted) strings.unmuteLabel else strings.muteLabel,
            true,
        )
    } else {
        Triple(R.drawable.ic_pan_tool, strings.interruptAndSpeakLabel, phase == CallPhase.SPEAKING)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .background(MaterialTheme.colorScheme.surface)
            .background(tint.copy(alpha = 0.18f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .systemBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Start,
        ) {
            ChromeButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = strings.backLabel,
                onClick = { changeMode(CallDisplayMode.BUBBLE) },
                size = 40.dp,
            )
        }
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Spacer(Modifier.weight(1f))
            BotAvatar(
                bot = current,
                size = 160.dp,
                state = if (phase == CallPhase.SPEAKING) MausState.HAPPY else MausState.forChat(Chat.BotChat(current), messages.lastOrNull()),
                contentDescription = current.name,
                modifier = Modifier.graphicsLayer {
                    val scale = if (phase == CallPhase.SPEAKING) breathe else 1f
                    scaleX = scale
                    scaleY = scale
                },
            )
            Text(text = current.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = elapsedLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = secondaryTint,
            )
            Text(text = phaseLabel, style = MaterialTheme.typography.bodyLarge, color = secondaryTint)
                val displayTranscript = when {
                    liveActive && phase == CallPhase.SPEAKING && liveSaid.isNotEmpty() -> liveSaid
                    liveActive && liveHeard.isNotEmpty() -> liveHeard
                    !liveActive && transcript.isNotEmpty() && phase == CallPhase.LISTENING -> transcript
                    else -> ""
                }
                if (displayTranscript.isNotEmpty()) {
                    Text(
                        text = displayTranscript,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                }
                note?.let {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 28.dp),
                    ) {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppColors.status.warning,
                            textAlign = TextAlign.Center,
                        )
                        if (micDenied) {
                            Button(onClick = environment.openAppSettings) {
                                Text(if (strings.isJa) "設定を開く" else "Open Settings")
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    modifier = Modifier.padding(bottom = 36.dp),
                ) {
                    TouchTarget(
                        onClick = {
                            val next = !speakerOn
                            speakerOn = next
                            UiPreferences.setCallSpeakerOn(context, next)
                            applyAudioRoute(next)
                        },
                        size = 68.dp,
                        contentDescription = if (speakerOn) strings.speakerOnLabel else strings.earpieceLabel,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(
                                    if (speakerOn) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    else secondaryTint.copy(alpha = 0.18f),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (speakerOn) R.drawable.ic_volume_up else R.drawable.ic_volume_off,
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    TouchTarget(
                        onClick = ::interrupt,
                        enabled = leftEnabled,
                        size = 68.dp,
                        contentDescription = leftLabel,
                        modifier = Modifier.graphicsLayer { alpha = if (leftEnabled) 1f else 0.35f },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(secondaryTint.copy(alpha = 0.18f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(leftIcon),
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    TouchTarget(
                        onClick = ::hangUp,
                        size = 68.dp,
                        contentDescription = strings.hangUp,
                        modifier = Modifier.testTag("call-hangup"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(MaterialTheme.colorScheme.error, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_call_end),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onError,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
        }
    }
