package com.openmausbot.companion.ui

import android.view.KeyCharacterMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openmausbot.companion.R
import com.openmausbot.companion.core.AttachmentPolicy
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotExchange
import com.openmausbot.companion.core.BotExchangeState
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.ChatTarget
import com.openmausbot.companion.core.CompanionState
import com.openmausbot.companion.core.Dictation
import com.openmausbot.companion.core.DisplayedMessageAttachment
import com.openmausbot.companion.core.DownloadedFile
import com.openmausbot.companion.core.HandoffCopy
import com.openmausbot.companion.core.HandoffState
import com.openmausbot.companion.core.HandoffStatus
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.JobGraph
import com.openmausbot.companion.core.LocalMessageLink
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.ModelSelection
import com.openmausbot.companion.core.PendingMessageAttachment
import com.openmausbot.companion.core.QueuedSend
import com.openmausbot.companion.core.Sender
import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.TeammatePopupState
import com.openmausbot.companion.core.TeammateWorkingPolicy
import com.openmausbot.companion.core.ThreadRef
import com.openmausbot.companion.core.TranscriptRow
import com.openmausbot.companion.core.canonicalMainThreadId
import com.openmausbot.companion.core.exchanges
import com.openmausbot.companion.core.forTask
import com.openmausbot.companion.core.isPlanLive
import com.openmausbot.companion.core.localizedTitle
import com.openmausbot.companion.core.peerAskContent
import com.openmausbot.companion.core.planCard
import com.openmausbot.companion.core.scopeExchangeMessages
import com.openmausbot.companion.core.sidebarTabs
import com.openmausbot.companion.core.target
import com.openmausbot.companion.core.taskPlans
import com.openmausbot.companion.core.toHandoffStatus
import com.openmausbot.companion.core.toPopupState
import com.openmausbot.companion.core.transcriptRows
import com.openmausbot.companion.core.visibleTasks
import com.openmausbot.companion.core.waitingForTeammates
import com.openmausbot.companion.dictation.DictationErrorCode
import com.openmausbot.companion.sharing.TranscriptShareErrorCode
import com.openmausbot.companion.storage.AppLanguage
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One conversation: the transcript, the approval cards, and the composer — the
 * port of `ios/App/ChatView.swift`.
 *
 * The transcript is whatever the harness folded — settled text, tool chips,
 * option cards, screenshots. This renders those and nothing else; it does not
 * re-derive anything from provider events, because the server already did that
 * and having two folds is how two clients start disagreeing.
 *
 * The chrome floats: back and the bot's computer on a strip that fades into the
 * transcript, the bot's face and name over it, and the composer below. Everything
 * else scrolls underneath, which is what makes the conversation the screen.
 */
@Composable
fun ChatScreen(
    destination: Destination.Conversation,
    onResolved: (ChatTarget) -> Unit,
    onBack: () -> Unit,
    onOpenComputer: (String) -> Unit,
    onOpenOverview: (String) -> Unit,
    onOpenConnectedApps: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    /**
     * True while this conversation is still on the navigator stack (including
     * under Computer). Used on dispose to keep the in-memory draft across a
     * push and drop it after a pop that removed the chat.
     */
    retainsDraft: (chatId: String) -> Boolean = { false },
    /** An "Opened thread" chip pointing at another bot pushes that chat. */
    onOpenChat: (Chat) -> Unit = {},
    /**
     * True when the roster sits beside this chat pane. The header then drops
     * its back button: the roster is already the way to every other chat.
     */
    twoPane: Boolean = false,
) {
    val session = LocalCompanion.current.session
    val state by session.state.collectAsState()
    val showBackButton = ChatHeaderPolicy.shouldShowBackButton(twoPane = twoPane)

    // A notification tap at a cold start arrives before the fleet is hydrated,
    // and so does a navigation stack restored after the process was killed: wait
    // for it rather than concluding the chat is gone and bouncing back to the
    // roster, which would make the tap open nothing.
    // Resolving a chat only reads the fleet, the branch leaves and the cursor.
    // Keying on the whole state rebuilt a fresh Chat (and so re-composed every
    // visible bubble) for each streamed token that changed nothing about them.
    val resolution = remember(destination, state.bots, state.rooms, state.activeLeafIds, state.cursor) {
        ThreadResolution.resolve(state, destination)
    }
    when (resolution) {
        ThreadResolution.Result.Waiting -> OpeningThread(onBack, showBackButton)
        ThreadResolution.Result.Gone -> {
            val redirect = remember(state, destination) {
                ThreadResolution.goneRedirect(state, destination)
            }
            if (redirect != null) {
                LaunchedEffect(destination, redirect) { onResolved(redirect) }
            } else {
                LaunchedEffect(destination) { onBack() }
            }
        }
        // The live chat record, so busy/unread stay current as frames land.
        is ThreadResolution.Result.Open -> {
            // Resolve the owner without changing the task named by the destination.
            val resolved = (destination as? Destination.Thread)?.let { resolution.chat.target }
            LaunchedEffect(resolved) { if (resolved != null) onResolved(resolved) }
            LoadedChat(
                chat = resolution.chat,
                state = state,
                onBack = onBack,
                onOpenComputer = onOpenComputer,
                onOpenOverview = onOpenOverview,
                onOpenConnectedApps = onOpenConnectedApps,
                onOpenRoutines = onOpenRoutines,
                retainsDraft = retainsDraft,
                onSelectTask = onResolved,
                onOpenChat = onOpenChat,
                showBackButton = showBackButton,
            )
        }
    }
}

/** The transcript is on its way. Leaving is still possible while it is. */
@Composable
private fun OpeningThread(onBack: () -> Unit, showBackButton: Boolean) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (showBackButton) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackPill(unreadElsewhere = 0, onBack = onBack)
            }
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun LoadedChat(
    chat: Chat,
    state: CompanionState,
    onBack: () -> Unit,
    onOpenComputer: (String) -> Unit,
    onOpenOverview: (String) -> Unit,
    onOpenConnectedApps: () -> Unit,
    onOpenRoutines: () -> Unit,
    @Suppress("UNUSED_PARAMETER")
    retainsDraft: (chatId: String) -> Boolean,
    onSelectTask: (ChatTarget) -> Unit,
    onOpenChat: (Chat) -> Unit,
    showBackButton: Boolean,
) {
    // This screen's selected task, independent of the desktop's selection.
    val threadId = chat.threadId
    val chatId = chat.id
    val draftKey = chat.threadId
    val environment = LocalCompanion.current
    val session = environment.session
    val dictation = environment.dictation
    val chatDrafts = environment.chatDrafts
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var threadOpenJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(threadId) {
        onDispose { threadOpenJob?.cancel() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val roomChat = chat as? Chat.RoomChat
    val roomMembers = remember(roomChat?.room?.memberIds, state.bots) {
        roomChat?.room?.let { RosterLayout.memberBots(state, it) }.orEmpty()
    }
    val isDmRoom = roomChat?.room?.dm == true
    // DMs are one conversation, not a channel: no thread feed, no summary call.
    // `supportsTasks` is the same gate the slash commands and task sheet use.
    val supportsRoomTasks = roomChat?.let(RoomFeedPolicy::usesThreadFeed) == true
    var roomFeedOpen by rememberSaveable(roomChat?.room?.id ?: "") { mutableStateOf(supportsRoomTasks) }
    var roomSummaries by remember(roomChat?.room?.id) { mutableStateOf<List<com.openmausbot.companion.core.RoomThreadSummary>?>(null) }
    var roomSummariesLoading by remember(roomChat?.room?.id) { mutableStateOf(supportsRoomTasks) }
    LaunchedEffect(roomChat?.room?.id, roomChat?.room?.tasks?.size, roomFeedOpen, supportsRoomTasks) {
        val currentRoom = roomChat?.room ?: return@LaunchedEffect
        if (!supportsRoomTasks || !roomFeedOpen) return@LaunchedEffect
        roomSummariesLoading = true
        val fetched = session.fetchRoomThreadsSummary(currentRoom.id)
        if (fetched != null) {
            roomSummaries = fetched
        }
        roomSummariesLoading = false
    }
    val showRoomFeed = supportsRoomTasks && roomFeedOpen &&
        (roomSummaries != null || roomSummariesLoading)
    // Words this computer is holding until the running turn settles.
    val queuedSends = state.pendingQueued[threadId].orEmpty()
    val steeringInstanceIds by session.steeringInstanceIds.collectAsState()
    // Whether this bot's engine can take a message INTO the running turn.
    // Unknown reads as false, which is the promise that is always safe to
    // make: the message will be sent, just not necessarily right now.
    val steerTarget = (chat as? Chat.BotChat)?.bot
    val engineCanSteer = steerTarget?.modelSelection?.instanceId
        ?.let { it in steeringInstanceIds }
        ?: false
    // A Steer is in flight. Cleared when the queue drains or the turn ends,
    // whichever the engine gets to first — and after twenty seconds even if
    // neither frame ever arrives, because a control that spins for ever is
    // worse than one that admits it does not know.
    var steering by remember(threadId) { mutableStateOf(false) }
    LaunchedEffect(queuedSends.size, chat.busy) {
        if (queuedSends.isEmpty() || !chat.busy) steering = false
    }
    LaunchedEffect(steering) {
        if (steering) {
            delay(20_000)
            steering = false
        }
    }
    val steerNow: (() -> Unit)? = steerTarget?.let { target ->
        {
            haptics.play(HapticCue.SELECT)
            dictation.stop()
            steering = true
            scope.launch { session.interrupt(target) }
        }
    }
    var showingTasks by remember { mutableStateOf(false) }
    var creatingThread by remember(chatId) { mutableStateOf(false) }
    // Saveable: the profile form is a form, and a rotation must not throw away
    // what was typed into it — the sheet has to come back for that to matter.
    var showingProfile by rememberSaveable { mutableStateOf(false) }
    var pickingModelSheet by remember(threadId) { mutableStateOf(false) }
    var showingPlus by remember(threadId) { mutableStateOf(false) }
    var findOpen by remember(threadId) { mutableStateOf(false) }
    // Inline selection and the reply chip belong to this thread only.
    var selectingMessageId by remember(threadId) { mutableStateOf<String?>(null) }
    var replyTarget by remember(threadId) { mutableStateOf<ReplyTarget?>(null) }
    // The bot on the line. Not saveable: a call does not survive a rotation's
    // teardown of the audio session any better than a phone call would.
    val callController = LocalCallController.current
    val showingCall = callController?.activeBot != null
    val isJa = environment.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    val strings = LocalAppStrings.current
    val focusManager = LocalFocusManager.current
    val composerFocus = remember { FocusRequester() }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val attachmentDraft = remember(draftKey, chatDrafts) {
        chatDrafts.register(chatId, draftKey)
        chatDrafts.attachments(draftKey)
    }
    val attachments = attachmentDraft.items
    var preparingAttachments by attachmentDraft.preparing
    var sendingMessage by attachmentDraft.sending
    var attachmentError by attachmentDraft.error
    // A notification can change owners while the system picker is open.
    // Its result still belongs to the draft that launched it.
    var pickerDraft by remember { mutableStateOf(attachmentDraft) }
    // A bot-linked file on its way from the computer, and where it landed.
    var openingFileName by remember(threadId) { mutableStateOf<String?>(null) }
    var fileOpenError by remember(threadId) { mutableStateOf<String?>(null) }
    var filePreview by remember(threadId) { mutableStateOf<FilePreviewItem?>(null) }
    var previewingAttachmentId by remember(threadId) { mutableStateOf<String?>(null) }
    var fileDownloadJob by remember(threadId) { mutableStateOf<Job?>(null) }
    val filePreviews = remember(context) { FilePreviews(context) }
    DisposableEffect(filePreviews) {
        onDispose {
            fileDownloadJob?.cancel()
            filePreviews.clear()
        }
    }
    DisposableEffect(filePreviews, threadId) {
        onDispose {
            // LoadedChat follows the bot when its task changes. Invalidate the
            // old request and its published preview as one lifecycle step; a
            // late completion can no longer write into the next task's UI.
            filePreviews.invalidateCurrent()
            fileDownloadJob?.cancel()
        }
    }
    val canAddAttachment = AttachmentImportRules.canAdd(attachments.size, preparingAttachments, sendingMessage)

    suspend fun importInto(target: ChatDraftHolder.Attachments, count: Int, read: suspend (Int, Int) -> PendingMessageAttachment) {
        if (target.preparing.value || target.sending.value) return
        val existing = target.items.toList()
        if (count > AttachmentPolicy.MAXIMUM_ITEMS - existing.size) {
            target.error.value = AttachmentImportRules.tooMany(isJa)
            return
        }
        target.preparing.value = true
        target.error.value = null
        try {
            val imported = mutableListOf<PendingMessageAttachment>()
            for (index in 0 until count) {
                val remaining = AttachmentImportRules.remainingBytes(existing + imported)
                val candidate = withContext(Dispatchers.IO) { read(index, remaining) }
                AttachmentPolicy.validate(existing + imported + candidate)
                imported += candidate
            }
            target.items += imported
            haptics.play(HapticCue.SELECT)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            target.error.value = error.message
                ?: if (isJa) "この添付ファイルを追加できませんでした。" else "Couldn't add that attachment."
        } finally {
            target.preparing.value = false
        }
    }

    val pickPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(AttachmentPolicy.MAXIMUM_ITEMS),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val target = pickerDraft
        scope.launch {
            importInto(target, uris.size) { index, remaining ->
                AttachmentImport.readPhoto(context.contentResolver, uris[index], index, uris.size, remaining, isJa)
            }
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val target = pickerDraft
        scope.launch {
            importInto(target, uris.size) { index, remaining ->
                AttachmentImport.readDocument(context.contentResolver, uris[index], remaining, isJa)
            }
        }
    }

    /** Every computer-local attachment takes the authenticated message-file route. */
    fun openFile(
        path: String,
        message: Message,
        prepared: DownloadedFile? = null,
        preferredName: String? = null,
        cacheResult: Boolean = false,
    ) {
        val requestGeneration = filePreviews.beginRequest()
        val requestedThreadId = threadId
        fileDownloadJob?.cancel()
        fileOpenError = null
        previewingAttachmentId = null
        openingFileName = preferredName ?: prepared?.filename ?: FilePreviewRules.nameForOpening(path)
        fileDownloadJob = scope.launch {
            val fetched = prepared ?: session.downloadFile(
                requestedThreadId,
                message.id,
                path,
                cacheResult = cacheResult,
            )
            if (!filePreviews.isCurrent(requestGeneration)) return@launch
            openingFileName = null
            if (fetched == null) {
                fileOpenError = session.actionError
                    ?: if (isJa) "そのファイルを開けませんでした。もう一度お試しください。" else "Couldn't open that file. Try again."
                session.actionError = null
                return@launch
            }
            val item = try {
                // The tag's display name labels the card only. Materialising
                // and sharing must use the canonical Content-Disposition name
                // returned by the scoped download route.
                withContext(Dispatchers.IO) { filePreviews.store(fetched, requestGeneration) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Throwable) {
                if (!filePreviews.isCurrent(requestGeneration)) return@launch
                fileOpenError = if (isJa) {
                    "ダウンロードしたファイルをプレビューできませんでした。"
                } else {
                    "The downloaded file couldn't be previewed."
                }
                return@launch
            } ?: return@launch
            if (!filePreviews.isCurrent(requestGeneration)) return@launch
            filePreview = item
        }
    }

    // A tapped link in a bot reply: the web goes to the system, a desktop path
    // comes back through the computer, anything else is refused out loud.
    fun openLink(url: String, message: Message) {
        when (val target = LocalMessageLink.resolve(url)) {
            is LocalMessageLink.Web -> runCatching { uriHandler.openUri(target.url) }
                .onFailure {
                    fileOpenError = if (isJa) {
                        "このリンクはこのスマートフォンでは開けません。"
                    } else {
                        "This link can't be opened on this phone."
                    }
                }
            is LocalMessageLink.DesktopFile -> openFile(target.path, message)
            null -> fileOpenError = if (isJa) {
                "このリンクは安全に開けません。"
            } else {
                "This link can't be opened securely."
            }
        }
    }

    fun openAttachment(
        attachment: DisplayedMessageAttachment,
        message: Message,
        downloaded: DownloadedFile?,
    ) = openFile(
        attachment.path,
        message,
        downloaded,
        preferredName = attachment.name,
        cacheResult = true,
    )

    fun openScreenShot(message: Message, bytes: ByteArray) {
        val (mimeType, ext) = sniffImageMimeType(bytes)
        val downloaded = DownloadedFile(
            filename = "screenshot-${message.id.take(12)}.$ext",
            contentType = mimeType,
            data = bytes,
        )
        val requestGeneration = filePreviews.beginRequest()
        fileDownloadJob?.cancel()
        fileOpenError = null
        previewingAttachmentId = null
        openingFileName = null
        fileDownloadJob = scope.launch {
            val item = try {
                withContext(Dispatchers.IO) { filePreviews.store(downloaded, requestGeneration) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Throwable) {
                if (!filePreviews.isCurrent(requestGeneration)) return@launch
                fileOpenError = if (isJa) {
                    "スクリーンショットをプレビューできませんでした。"
                } else {
                    "The screenshot couldn't be previewed."
                }
                return@launch
            } ?: return@launch
            if (!filePreviews.isCurrent(requestGeneration)) return@launch
            filePreview = item
        }
    }

    fun openPendingAttachment(attachment: PendingMessageAttachment) {
        if (attachment.kind != PendingMessageAttachment.Kind.IMAGE) return
        val downloaded = DownloadedFile(
            filename = attachment.name,
            contentType = attachment.mime,
            data = attachment.data,
        )
        val requestGeneration = filePreviews.beginRequest()
        fileDownloadJob?.cancel()
        fileOpenError = null
        openingFileName = null
        previewingAttachmentId = attachment.id
        fileDownloadJob = scope.launch {
            val item = try {
                withContext(Dispatchers.IO) { filePreviews.store(downloaded, requestGeneration) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Throwable) {
                if (!filePreviews.isCurrent(requestGeneration)) return@launch
                previewingAttachmentId = null
                fileOpenError = if (isJa) {
                    "添付画像をプレビューできませんでした。"
                } else {
                    "The attached image couldn't be previewed."
                }
                return@launch
            } ?: run {
                if (filePreviews.isCurrent(requestGeneration)) previewingAttachmentId = null
                return@launch
            }
            if (!filePreviews.isCurrent(requestGeneration)) return@launch
            filePreview = item
        }
    }

    // A chip that opened a thread on this bot switches this screen in place,
    // the way a thread row does; one that opened a thread on a teammate pushes
    // that chat.
    fun openThread(ref: ThreadRef) {
        threadOpenJob?.cancel()
        threadOpenJob = scope.launch {
            val bot = session.openThread(ref) ?: return@launch
            if (bot.id == chatId) onSelectTask(ChatTarget.Bot(bot.id, bot.threadId)) else onOpenChat(Chat.BotChat(bot))
        }
    }
    val focusedMessageId by session.focusedMessageId.collectAsState()

    val dictationListening by dictation.isListening.collectAsState()
    val dictationStarting by dictation.isStarting.collectAsState()
    val dictationErrorRaw by dictation.error.collectAsState()
    val dictationErrorCode by dictation.errorCode.collectAsState()
    val dictationError = dictationErrorCode?.message(isJa)
        ?: dictationErrorRaw?.let { DictationErrorCode.localize(it, isJa) }
    val dictationLocked = dictationListening || dictationStarting

    // The transcript is built from four slices of the state, not from the
    // state itself: live text and runtime status change many times a second
    // and never alter the message list, the branch or a pending edit.
    val rawTranscript = remember(
        threadId,
        state.messages,
        state.activeLeafIds,
        state.pendingEdits,
        state.bots,
    ) { state.visibleTranscript(threadId) }
    val activityDetail by environment.chatPreferences.activityDetail.collectAsState()
    val quickReplies by environment.chatPreferences.quickReplies.collectAsState()
    val sendOnlyWithShiftEnter by environment.chatPreferences.sendOnlyWithShiftEnter.collectAsState()
    // The source transcript stays intact for approvals, mascot state and
    // pagination. Only the rendered rows fold activity according to the local
    // preference, so changing the choice never mutates server state.
    val planGroups = remember(rawTranscript) { taskPlans(rawTranscript) }
    val planAnchors = remember(planGroups) {
        planGroups.associateBy { it.anchorId }
    }
    // One plan card per plan sits at its first plan-step row; the later plan
    // updates that built it collapse into that one card.
    val hiddenPlanRowIds = remember(planGroups) {
        planGroups.flatMap { it.ids }.toSet() - planGroups.map { it.anchorId }.toSet()
    }
    val transcript = remember(rawTranscript, activityDetail, hiddenPlanRowIds) {
        transcriptRows(rawTranscript, activityDetail, keepPlanSteps = true)
            .filter { row -> row !is TranscriptRow.Single || row.message.id !in hiddenPlanRowIds }
    }
    // One pass for every bubble's edit branch and one for every row's tail.
    // Read from inside the lazy items, both used to be recomputed for each
    // visible row on each state change. Branches come from the whole stored
    // transcript, not the visible path: the versions not on that path are
    // exactly the ones the arrows exist to reach.
    val versionsByMessageId = remember(threadId, state.messages) {
        state.versionGroups(state.transcript(threadId))
    }
    val endsRuns = remember(transcript) {
        List(transcript.size) { index -> TranscriptLayout.endsRowRun(transcript, index) }
    }
    val distinctBotSenders = remember(transcript, chat) {
        transcript.mapNotNull { row ->
            val m = (row as? TranscriptRow.Single)?.message ?: return@mapNotNull null
            if (m.role != Message.Role.BOT) return@mapNotNull null
            if (m.kind == Message.Kind.ACTIVITY || (m.kind == Message.Kind.DIGEST && m.text.isNullOrBlank())) {
                return@mapNotNull null
            }
            m.from?.botId ?: (chat as? Chat.BotChat)?.bot?.id
        }.toSet()
    }
    val isMultiSpeaker = chat is Chat.RoomChat || distinctBotSenders.size > 1
    var expandedTurns by remember(threadId) { mutableStateOf(emptySet<String>()) }
    var revealedTurnMessageId by remember(threadId) { mutableStateOf<String?>(null) }
    val predictiveChips = remember(quickReplies) {
        quickReplies.map { PredictiveChip(title = it.title, prompt = it.prompt, icon = it.icon) }
    }
    val streaming = state.streaming[threadId]
    val reasoning = state.reasoning[threadId]
    // Stream, then reasoning, then the bare fact of being busy — the order in
    // `ChatView.swift`, and the reason it is a rule rather than three `if`s here.
    val tail = LiveTail.of(streaming = streaming, reasoning = reasoning, busy = chat.busy, detail = activityDetail)
    val liveText = streaming?.takeIf { tail == TranscriptTail.STREAM }
    val liveReasoning = reasoning?.takeIf { tail == TranscriptTail.REASONING }
    var busySince by remember(threadId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(chat.busy, threadId) {
        if (chat.busy) {
            if (busySince == null) busySince = System.currentTimeMillis()
        } else {
            busySince = null
        }
    }
    val workingDetails = remember(rawTranscript, state.threadStatuses[threadId], isJa) {
        WorkingSteps.build(rawTranscript, state.threadStatuses[threadId], maxSteps = 100, isJa = isJa)
    }
    // Issue #58 parity with PC Simple mode: idle `waitingForTeammates` folds
    // into the bottom-left `WorkingBubble`, while the bottom-center pill shows
    // concrete in-flight exchanges from `/api/threads/{id}/job` (falling back
    // to transcript hand-off lines when the job graph has none).
    val teammatesWorking = !chat.busy && chat.waitingForTeammates
    val transcriptPopup = remember(chat, rawTranscript) { TeammateWorkingPolicy.popup(chat, rawTranscript) }
    var jobGraph by remember(threadId) { mutableStateOf<JobGraph?>(null) }
    val activeExchange = remember(jobGraph, chat.name) {
        jobGraph?.exchanges(fallbackAskerName = chat.name)?.firstOrNull { !it.state.isSettled }
    }
    val teammatePopup = remember(activeExchange, transcriptPopup, chat, rawTranscript) {
        val chatBotId = (chat as? Chat.BotChat)?.bot?.id?.trim()?.takeIf { it.isNotEmpty() }
        val chatName = chat.name.trim().takeIf { it.isNotEmpty() }
        val base = activeExchange?.toPopupState() ?: transcriptPopup
        if (base != null) {
            val requesterBlank = base.requester.isNullOrBlank()
            val targetBlank = base.target.isNullOrBlank()
            val waitingOnPerson = base.handoff?.waitingOn?.isPerson == true
            val commPartner = if (targetBlank && !waitingOnPerson) {
                TeammateWorkingPolicy.latestCommPartner(
                    transcript = rawTranscript,
                    excludeBotId = chatBotId,
                    excludeName = chatName,
                )
            } else {
                null
            }
            base.copy(
                requester = base.requester?.takeIf { it.isNotBlank() } ?: chatName,
                requesterBotId = base.requesterBotId?.takeIf { it.isNotBlank() }
                    ?: if (requesterBlank) chatBotId else null,
                target = base.target?.takeIf { it.isNotBlank() }
                    ?: commPartner?.withName?.trim()?.takeIf { it.isNotEmpty() },
                targetBotId = base.targetBotId?.takeIf { it.isNotBlank() }
                    ?: if (targetBlank) commPartner?.withBotId?.trim()?.takeIf { it.isNotEmpty() } else null,
            )
        } else if (chat.waitingForTeammates) {
            val commPartner = TeammateWorkingPolicy.latestCommPartner(
                transcript = rawTranscript,
                excludeBotId = chatBotId,
                excludeName = chatName,
            )
            if (commPartner != null && chatName != null) {
                val withName = commPartner.withName.trim()
                val withBotId = commPartner.withBotId.trim().takeIf { it.isNotEmpty() }
                val latestAt = rawTranscript.lastOrNull()?.at ?: 0.0
                TeammatePopupState(
                    requester = chatName,
                    target = withName,
                    handoff = HandoffStatus(
                        id = commPartner.groupId.trim().ifEmpty { "comm-${withBotId ?: withName}" },
                        state = HandoffState.WORKING,
                        at = latestAt,
                    ),
                    generic = false,
                    requesterBotId = chatBotId,
                    targetBotId = withBotId,
                )
            } else {
                null
            }
        } else {
            null
        }
    }
    var openExchangePopup by remember(threadId) { mutableStateOf<BotExchangePopupTarget?>(null) }
    val liveExchangeTarget = remember(
        openExchangePopup,
        jobGraph,
        activeExchange,
        teammatePopup,
        rawTranscript,
        state.bots,
        chat,
        isJa,
    ) {
        openExchangePopup?.let { existing ->
            resolveExchangePopupTarget(
                chat = chat,
                bots = state.bots,
                jobGraph = jobGraph,
                activeExchange = activeExchange,
                teammatePopup = teammatePopup,
                rawTranscript = rawTranscript,
                isJa = isJa,
                existingTarget = existing,
            )
        }
    }
    var exchangeMessages by remember(liveExchangeTarget?.exchangeId, liveExchangeTarget?.helperThreadId) {
        mutableStateOf<List<Message>>(emptyList())
    }
    var exchangeLoading by remember(liveExchangeTarget?.exchangeId, liveExchangeTarget?.helperThreadId) {
        mutableStateOf(false)
    }
    var exchangeError by remember(liveExchangeTarget?.exchangeId, liveExchangeTarget?.helperThreadId) {
        mutableStateOf<String?>(null)
    }
    var exchangeRetryTick by remember(liveExchangeTarget?.exchangeId, liveExchangeTarget?.helperThreadId) {
        mutableIntStateOf(0)
    }
    val shouldPollJob = chat.busy ||
        chat.waitingForTeammates ||
        transcriptPopup != null ||
        activeExchange != null ||
        liveExchangeTarget != null
    LaunchedEffect(threadId, shouldPollJob) {
        val fetched = session.fetchThreadJob(threadId)
        if (fetched != null) jobGraph = fetched
        val fetchedActive = fetched?.exchanges(fallbackAskerName = chat.name)?.any { !it.state.isSettled } == true
        if (!shouldPollJob && !fetchedActive) return@LaunchedEffect
        while (true) {
            delay(3_000L)
            val next = session.fetchThreadJob(threadId)
            if (next != null) jobGraph = next
        }
    }
    val currentLiveExchangeTarget by rememberUpdatedState(liveExchangeTarget)
    val currentExchangeTranscript by rememberUpdatedState(rawTranscript)
    LaunchedEffect(liveExchangeTarget?.exchangeId, liveExchangeTarget?.helperThreadId, exchangeRetryTick) {
        val target = liveExchangeTarget ?: return@LaunchedEffect
        val helperTid = target.helperThreadId?.takeIf { it.isNotBlank() }
        if (helperTid == null) {
            exchangeLoading = false
            exchangeError = null
            exchangeMessages = buildFallbackExchangeMessages(currentLiveExchangeTarget ?: target, currentExchangeTranscript)
            return@LaunchedEffect
        }
        exchangeLoading = exchangeMessages.isEmpty()
        exchangeError = null
        while (true) {
            val activeTarget = currentLiveExchangeTarget ?: target
            val result = session.fetchExchangeMessages(helperTid, limit = 60)
            result.onSuccess { fetched ->
                val scoped = activeTarget.exchange?.let { scopeExchangeMessages(fetched, it) }
                    ?: fetched.takeLast(20)
                val displayable = scoped.filter(::isDisplayableExchangeMessage)
                val nonEmpty = if (displayable.isNotEmpty()) {
                    displayable
                } else {
                    fetched.filter(::isDisplayableExchangeMessage).takeLast(20)
                }
                exchangeMessages = if (nonEmpty.isNotEmpty()) {
                    nonEmpty
                } else {
                    buildFallbackExchangeMessages(activeTarget, currentExchangeTranscript)
                }
                exchangeError = null
            }.onFailure { err ->
                if (exchangeMessages.isEmpty()) {
                    val fallback = buildFallbackExchangeMessages(activeTarget, currentExchangeTranscript)
                    if (fallback.isNotEmpty()) {
                        exchangeMessages = fallback
                        exchangeError = null
                    } else {
                        exchangeError = err.message ?: "error"
                    }
                }
            }
            exchangeLoading = false
            if (activeTarget.state?.isSettled == true) break
            delay(3_000L)
        }
    }
    val openExchangeDialog: () -> Unit = {
        val target = resolveExchangePopupTarget(
            chat = chat,
            bots = state.bots,
            jobGraph = jobGraph,
            activeExchange = activeExchange,
            teammatePopup = teammatePopup,
            rawTranscript = rawTranscript,
            isJa = isJa,
        )
        if (target != null) {
            openExchangePopup = target
        }
    }
    val hasMore = state.hasMore[threadId] == true
    var loadingOlder by remember(threadId) { mutableStateOf(false) }
    var olderError by remember(threadId) { mutableStateOf<String?>(null) }
    // What stops the predictive chips from covering the one question on screen
    // that only a person can answer.
    val pendingApproval = remember(rawTranscript) {
        ComposerAccessories.hasPendingApproval(rawTranscript)
    }

    // One live composer per thread, including when an upload finishes after
    // switching away and back. Only typed text enters saved instance state;
    // dictation and attachments remain memory-only. Back clears this owner's
    // drafts, while a Computer push retains them.
    val chatPreferences = environment.chatPreferences
    val heldOnEntry = remember(draftKey, chatDrafts) { chatDrafts.get(draftKey) }
    val initialSaveable = remember(draftKey, chatDrafts, chatPreferences) {
        heldOnEntry?.typedSnapshot ?: chatPreferences.threadDraft(draftKey)
    }
    // Hoist the saver: building it inline in rememberSaveable reallocates the
    // Saver + both lambdas on every LoadedChat recomposition (partials included).
    val composerSaver = remember(draftKey, chatDrafts, chatPreferences) {
        ChatComposerDraft.saver(draftKey, chatDrafts) { typed ->
            chatPreferences.saveThreadDraft(draftKey, typed)
        }
    }
    val composer = rememberSaveable(draftKey, chatDrafts, saver = composerSaver) {
        chatDrafts.composer(
            draftKey,
            initialSaveable = initialSaveable,
            onTypedSnapshotChanged = { typed ->
                chatPreferences.saveThreadDraft(draftKey, typed)
            },
        )
    }
    val draft = composer.text
    // The command HUD opens from the button *or* from a draft that starts with a
    // slash — and typing anything else closes it again. iOS drives that from
    // `onChange(of: draft)`, which fires however the draft moved, so the rule
    // lives in the one funnel every draft change goes through rather than in the
    // text field's callback alone.
    //
    // Seeded from the restored draft rather than from `false`: coming back from
    // Computer, or from a process death, is a mount and not an edit, so nothing
    // would ever re-apply the rule to a `/dif` that is already in the field.
    // Closing the HUD by hand still sticks — the seed runs once per mount, and
    // `remember` does not re-run it.
    var hudOpen by remember(draftKey, chatDrafts) {
        mutableStateOf(SlashCommands.openOnEntry(composer.text))
    }
    val listState = rememberLazyListState()

    // Older history loads automatically near the top (firstVisibleItemIndex <= 3).
    // Single-flight per thread: the loadingOlder flag also suppresses duplicate
    // fetches while UpdatesSheet-driven state updates recompose this screen.
    fun triggerLoadOlder() {
        if (!hasMore || loadingOlder) return
        val anchorId = transcript.firstOrNull()?.id ?: return
        val anchorOffset = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == anchorId }?.offset ?: 0
        loadingOlder = true
        olderError = null
        scope.launch {
            try {
                val result = session.loadOlder(threadId, reportError = false)
                val added = result.getOrNull()
                if (added == null) {
                    olderError = result.exceptionOrNull()?.message ?: "読み込みに失敗しました"
                    return@launch
                }
                val freshRaw = session.state.value.visibleTranscript(threadId)
                val freshPlans = taskPlans(freshRaw)
                val freshHidden = freshPlans.flatMap { it.ids }.toSet() -
                    freshPlans.map { it.anchorId }.toSet()
                val freshRows = transcriptRows(freshRaw, activityDetail, keepPlanSteps = true)
                    .filter { row -> row !is TranscriptRow.Single || row.message.id !in freshHidden }
                val index = ChatFindPolicy.transcriptRowIndex(freshRows, anchorId)
                if (index <= 0) return@launch
                val freshDivider = UnreadDividerPolicy.dividerRow(
                    chat,
                    freshRows,
                    session.state.value.visibleTranscript(threadId),
                )
                val headerAfterLoad = if (session.state.value.hasMore[threadId] == true) 1 else 0
                listState.scrollToItem(
                    ChatTranscriptIndex.itemIndex(index, headerAfterLoad, 0, freshDivider),
                    anchorOffset,
                )
            } finally {
                loadingOlder = false
            }
        }
    }

    fun publishFrom(composerDraft: ChatComposerDraft) {
        hudOpen = SlashCommands.opensOnDraft(composerDraft.text)
    }

    // Bind dictation to this chat's lifecycle: leaving the screen (including
    // pushing Computer) and process background both stop capture.
    DisposableEffect(lifecycleOwner, threadId) {
        dictation.bind(lifecycleOwner)
        onDispose { dictation.unbind(lifecycleOwner) }
    }

    // Always join against the text frozen at capture start. A newer partial
    // then replaces the older partial instead of duplicating it. Skip the
    // first emission: StateFlow replays a sticky transcript from a prior
    // session, and applying that on open would clobber this chat's draft.
    // Merged text stays in the volatile draft / holder — never in the
    // saveable typed snapshot.
    LaunchedEffect(threadId, dictation) {
        var first = true
        dictation.transcript.collect { next ->
            if (first) {
                first = false
                return@collect
            }
            val merged = Dictation.draft(base = dictation.base, transcript = next)
            composer.onDictation(merged)
            publishFrom(composer)
        }
    }
    LaunchedEffect(dictationListening) {
        if (dictationListening) focusManager.clearFocus()
    }
    // Stop when computer / tasks / profile / plus open — matching ChatView.swift.
    LaunchedEffect(showingPlus) { if (showingPlus) dictation.stop() }
    LaunchedEffect(showingTasks) { if (showingTasks) dictation.stop() }
    LaunchedEffect(showingProfile) { if (showingProfile) dictation.stop() }
    LaunchedEffect(showingCall) { if (showingCall) dictation.stop() }
    LaunchedEffect(findOpen) { if (findOpen) dictation.stop() }

    val connection by session.connection.collectAsState()
    LaunchedEffect(chatId, threadId, connection?.id) {
        environment.chatPreferences.rememberThread(chat, connection?.id)
    }

    // Opening a chat is what marks it read, exactly as on the desktop — and a
    // message can arrive while it is already on screen, so this keys on the bit
    // rather than running once.
    LaunchedEffect(threadId, chat.unread) {
        if (chat.unread) session.markRead(chat)
    }
    // A non-resumable reconnect replaces the fleet snapshot and invalidates
    // history for nonactive threads. The open chat's ID has not changed, but
    // it must fetch its page again instead of waiting for the user to reopen it.
    LaunchedEffect(threadId, state.hasLoadedPage(threadId)) {
        session.loadThreadIfNeeded(threadId)
    }

    val headerCount = if (hasMore) 1 else 0
    // One slot at the bottom, whichever of the three is in it — iOS gives all of
    // them the same `.id(Self.liveBubbleId)` for the same reason: they replace
    // one another, they do not stack.
    val liveCount = if (tail == TranscriptTail.NONE && !teammatesWorking) 0 else 1
    val showDmEmptyHint = isDmRoom && !hasMore && transcript.isEmpty() && liveCount == 0
    val dmEmptyCount = if (showDmEmptyHint) 1 else 0
    val dividerRowIndex = remember(chat, transcript, rawTranscript) {
        UnreadDividerPolicy.dividerRow(chat, transcript, rawTranscript)
    }
    val itemCount = ChatTranscriptIndex.itemCount(
        transcriptSize = transcript.size,
        headerCount = headerCount,
        dmEmptyCount = dmEmptyCount,
        hasDivider = dividerRowIndex != null,
        liveCount = liveCount,
    )

    // A conversation grows from the bottom: opening a chat starts on the newest
    // message rather than the oldest.
    var settled by remember(threadId) { mutableStateOf(false) }
    var autoFollow by remember(threadId) { mutableStateOf(true) }
    var programmaticScroll by remember(threadId) { mutableStateOf(false) }
    var scrollToBottomTrigger by remember(threadId) { mutableIntStateOf(0) }

    suspend fun landOnTranscriptTarget(target: String): Boolean {
        val index = ChatFindPolicy.transcriptRowIndex(transcript, target)
        if (index < 0) return false
        val turn = transcript[index] as? TranscriptRow.AssistantTurn
        if (turn != null) expandedTurns = expandedTurns + turn.turnId
        listState.scrollToItem(
            ChatTranscriptIndex.itemIndex(
                transcriptIndex = index,
                headerCount = headerCount,
                dmEmptyCount = dmEmptyCount,
                dividerIndex = dividerRowIndex,
            ),
        )
        if (turn != null) {
            // The fold can span several screens. Its child brings the actual
            // search hit into view before retiring the pending focus.
            revealedTurnMessageId = target
        } else {
            session.consumeFocus(target)
        }
        settled = true
        return true
    }

    LaunchedEffect(threadId, itemCount) {
        if (settled || itemCount == 0) return@LaunchedEffect
        programmaticScroll = true
        try {
            listState.scrollToBottom(itemCount)
        } finally {
            programmaticScroll = false
        }
        settled = true
        autoFollow = true
    }
    LaunchedEffect(threadId, settled) {
        if (!settled) return@LaunchedEffect
        snapshotFlow {
            Triple(
                listState.canScrollForward,
                listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index,
                listState.layoutInfo.totalItemsCount,
            )
        }.collect { (canScrollForward, lastVisibleIndex, totalItemsCount) ->
            if (!programmaticScroll && totalItemsCount > 0) {
                autoFollow = ScrollFollowPolicy.shouldAutoFollowScroll(
                    canScrollForward = canScrollForward,
                    lastVisibleItemIndex = lastVisibleIndex,
                    totalItemsCount = totalItemsCount,
                )
            }
        }
    }
    LaunchedEffect(threadId, scrollToBottomTrigger) {
        if (scrollToBottomTrigger <= 0 || itemCount == 0) return@LaunchedEffect
        programmaticScroll = true
        try {
            listState.animateScrollToBottom(itemCount)
        } finally {
            programmaticScroll = false
        }
    }
    LaunchedEffect(threadId, transcript.lastOrNull()?.id) {
        if (!ScrollFollowPolicy.shouldScrollOnUpdate(settled, autoFollow, itemCount)) return@LaunchedEffect
        programmaticScroll = true
        try {
            listState.animateScrollToBottom(itemCount)
        } finally {
            programmaticScroll = false
        }
    }
    // Auto-load older history when scrolled near the top. Gated on settled so
    // the initial scroll-to-bottom on open does not trigger a spurious fetch.
    LaunchedEffect(threadId, hasMore, settled) {
        if (!settled) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, _) ->
                if (hasMore && settled && index <= 8) triggerLoadOlder()
            }
    }
    // Follow the live row: its arrival, its change of kind, and the text inside
    // it. Keyed on length rather than the string so this fires once per delta
    // batch, and without animation — animating every token turns a smooth stream
    // into a stutter. [tail] is a key of its own because the working row appears
    // with no text at all, and a row nobody scrolls to is a row nobody is told
    // about.
    LaunchedEffect(threadId, tail, teammatesWorking, liveText?.length ?: 0) {
        if (liveCount == 0 || !ScrollFollowPolicy.shouldScrollOnUpdate(settled, autoFollow, itemCount)) return@LaunchedEffect
        programmaticScroll = true
        try {
            listState.scrollToBottom(itemCount)
        } finally {
            programmaticScroll = false
        }
    }
    // Jumping to a search hit or notification in a room opens the thread directly.
    LaunchedEffect(focusedMessageId) {
        if (focusedMessageId != null) roomFeedOpen = false
    }
    // A search hit lands on its message.
    LaunchedEffect(focusedMessageId, transcript.size) {
        val target = focusedMessageId ?: return@LaunchedEffect
        landOnTranscriptTarget(target)
    }

    val bot = (chat as? Chat.BotChat)?.bot
    // The computer is bot-only; a non-DM room exposes task navigation when the
    // paired desktop supplied a task list. Both answers are constants.
    val commands = SlashCommands.forChat(chat, isJa)
    // One handler for the one door. The name pill stopped being the second when
    // it became the way into a bot's profile, so the + now carries every action
    // there is — including both export formats.
    val onAction: (ChatActionId) -> Unit = { action ->
        when (action) {
            ChatActionId.PHOTOS -> {
                pickerDraft = attachmentDraft
                pickPhotos.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
            ChatActionId.FILES -> {
                pickerDraft = attachmentDraft
                pickFiles.launch(arrayOf("*/*"))
            }
            ChatActionId.NEW_TASK -> if (!creatingThread && TaskRules.canCreate(chat)) {
                creatingThread = true
                scope.launch {
                    try {
                        val created = when (chat) {
                            is Chat.BotChat -> session.createTask(chat.bot, null)?.let(Chat::BotChat)
                            is Chat.RoomChat -> if (chat.supportsTasks) session.createTask(chat.room, null)
                                ?.let(Chat::RoomChat) else null
                        }
                        if (created == null) {
                            attachmentError = session.actionError
                                ?: if (isJa) "このスレッドを作成できませんでした。もう一度お試しください。" else "Couldn't create this thread. Try again."
                            session.actionError = null
                        } else onSelectTask(created.target)
                    } finally {
                        creatingThread = false
                    }
                }
            }
            ChatActionId.TASKS -> showingTasks = true
            ChatActionId.FIND -> {
                dictation.stop()
                focusManager.clearFocus()
                roomFeedOpen = false
                findOpen = true
            }
            ChatActionId.WATCH_COMPUTER -> {
                // iOS stops on showingComputer; Android leaves ChatScreen when
                // Computer is pushed, but stop here too so capture ends before
                // the navigation frame, not only on dispose.
                dictation.stop()
                if (bot != null) onOpenComputer(bot.id)
            }
            ChatActionId.SETTINGS -> if (bot != null) showingProfile = true
            ChatActionId.SHARE_MARKDOWN -> share(scope, environment, threadId, ShareFormat.MARKDOWN)
            ChatActionId.SHARE_JSON -> share(scope, environment, threadId, ShareFormat.JSON)
            ChatActionId.INTERRUPT -> if (bot != null) scope.launch { session.interrupt(bot) }
        }
        Unit
    }

    // A slash command that navigates clears the draft the way emptying the
    // field does — including its provenance, so a spoken word cannot outlive it.
    fun clearDraft() {
        composer.onTypedChange("")
        publishFrom(composer)
    }

    /**
     * The port of iOS `submit(_ explicitText:)`. A command or a chip sends its
     * own prompt and still clears the composer, exactly as the Swift does: the
     * `/dif` you had half-typed is what you were asking for, and leaving it
     * behind would send it again on the next tap of the send button.
     */
    fun beginReply(message: Message) {
        val text = MessageActions.copyableText(message) ?: return
        if (text.isBlank()) return
        replyTarget = ReplyTarget(message.id, ReplyQuote.snippet(text), rawText = text)
    }

    // Stable callbacks for every transcript row. A bound `::reference` is a new
    // object on each recomposition, and an unstable parameter makes a row
    // recompose even when its message did not change. Each wrapper is created
    // once and reads the current function through rememberUpdatedState.
    val openLinkHandler = rememberUpdatedState<(String, Message) -> Unit>(::openLink)
    val openAttachmentHandler = rememberUpdatedState<
        (DisplayedMessageAttachment, Message, DownloadedFile?) -> Unit
        >(::openAttachment)
    val openScreenShotHandler = rememberUpdatedState<(Message, ByteArray) -> Unit>(::openScreenShot)
    val openThreadHandler = rememberUpdatedState<(ThreadRef) -> Unit>(::openThread)
    val replyHandler = rememberUpdatedState<(Message) -> Unit>(::beginReply)
    val selectingHandler = rememberUpdatedState<(String?) -> Unit> { selectingMessageId = it }
    val onOpenLink: (String, Message) -> Unit = remember {
        { url, msg -> openLinkHandler.value(url, msg) }
    }
    val onOpenAttachment: (DisplayedMessageAttachment, Message, DownloadedFile?) -> Unit = remember {
        { attachment, msg, downloaded -> openAttachmentHandler.value(attachment, msg, downloaded) }
    }
    val onOpenScreenShot: (Message, ByteArray) -> Unit = remember {
        { msg, bytes -> openScreenShotHandler.value(msg, bytes) }
    }
    val onOpenThread: (ThreadRef) -> Unit = remember {
        { ref -> openThreadHandler.value(ref) }
    }
    val onReplyTo: (Message) -> Unit = remember {
        { msg -> replyHandler.value(msg) }
    }
    val onStartSelecting: (String) -> Unit = remember {
        { id -> selectingHandler.value(id) }
    }
    val onEndSelecting: () -> Unit = remember {
        { selectingHandler.value(null) }
    }

    fun submit(explicitText: String? = null) {
        // Cancels an in-flight permission prompt before it can open the
        // microphone after the message has already been sent.
        dictation.stop()
        val typed = (explicitText ?: draft).trim()
        val snippet = replyTarget?.snippet.orEmpty()
        val quotedTarget = replyTarget
        // An attachment-only send stays a file send: an empty body is not quoted.
        fun outgoingText(body: String): String =
            if (body.isEmpty()) body else ReplyQuote.outgoing(snippet, body)
        fun clearReplyIfSame() {
            if (replyTarget == quotedTarget) replyTarget = null
        }
        // With attachments waiting, the message is the attachments plus
        // whatever was typed; the draft is cleared only once they are sent.
        if (attachments.isNotEmpty()) {
            if (preparingAttachments || sendingMessage) return
            val outgoing = attachments.toList()
            val draftAtSend = draft
            val payload = outgoingText(typed)
            sendingMessage = true
            attachmentError = null
            showingPlus = false
            scope.launch {
                val sent = try {
                    session.send(payload, outgoing, chat)
                } finally {
                    sendingMessage = false
                }
                if (!sent) {
                    attachmentError = session.actionError
                        ?: if (isJa) "このメッセージを送信できませんでした。もう一度お試しください。" else "Couldn't send this message. Try again."
                    session.actionError = null
                    return@launch
                }
                clearReplyIfSame()
                // Compare with what was in the field at tap time, so a newer
                // edit made while uploading survives the clear.
                if (composer.text == draftAtSend) {
                    composer.onSend()
                    publishFrom(composer)
                }
                if (attachments.map { it.id } == outgoing.map { it.id }) attachments.clear()
                haptics.play(HapticCue.SEND)
            }
            return
        }
        if (typed.isEmpty() || sendingMessage) return
        val payload = outgoingText(typed)
        autoFollow = true
        scrollToBottomTrigger++
        composer.onSend()
        // Clearing the draft closes the HUD through the rule above, which is
        // how iOS's `showCommandHUD = false` on submit happens as well.
        publishFrom(composer)
        // Where iOS plays `SoundEffects.playSent()` and a medium impact. The
        // motor only: the sound there is an Apple system id with no counterpart
        // here, and the keyboard already owns that job on this platform.
        haptics.play(HapticCue.SEND)
        // Held until the send returns so a second tap (or a second Return)
        // cannot send the same words twice; the draft is already clear, and
        // this closes the race behind it.
        sendingMessage = true
        scope.launch {
            try {
                // Plain send reports failure only through actionError. A missing
                // client returns without one, so a non-Live session also keeps
                // the reply chip.
                val errorBefore = session.actionError
                session.send(payload, chat)
                val failed = session.actionError != errorBefore ||
                    session.status.value !is Session.Status.Live
                if (!failed) clearReplyIfSame()
            } finally {
                sendingMessage = false
            }
        }
    }

    fun selectCommand(command: SlashCommand) {
        // Null for a command that sends: `submit` below plays the send cue, and
        // two effects back to back on one gesture are one muddled buzz.
        CompanionHaptics.forCommand(command.effect)?.let { haptics.play(it) }
        when (val effect = command.effect) {
            SlashEffect.OpenComputer -> {
                // Stop before clearing, not after: a partial still in flight
                // would land on the draft this just emptied. iOS stops on
                // `showingComputer`; Android leaves ChatScreen when Computer is
                // pushed, so stop here too — before the navigation frame, not
                // only on dispose.
                dictation.stop()
                clearDraft()
                if (bot != null) onOpenComputer(bot.id)
            }

            SlashEffect.OpenTasks -> {
                dictation.stop()
                clearDraft()
                showingTasks = true
            }

            is SlashEffect.Send -> submit(effect.prompt)
        }
        hudOpen = false
    }

    /**
     * Closing takes back the `/` that opened the HUD and nothing else. Routed
     * around [publishFrom] when the draft did not change, because re-applying
     * the open rule to an unchanged `/dif` would reopen what was just closed.
     */
    fun closeHud() {
        val next = SlashCommands.draftAfterClose(draft)
        if (next != draft) {
            composer.onTypedChange(next)
            publishFrom(composer)
        }
        hudOpen = false
    }

    // Selection closes before the thread does. Drafts stay put either way.
    fun goBack() {
        if (selectingMessageId != null) {
            selectingMessageId = null
            return
        }
        if (supportsRoomTasks && !roomFeedOpen && roomSummaries != null) {
            roomFeedOpen = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = showingPlus) { showingPlus = false }
    // Back dismisses an open panel before it leaves the screen — the platform's
    // own gesture, applied to the HUD the way it already was to the + sheet.
    // Text selection is next, inside [goBack], still ahead of leaving the chat.
    BackHandler(enabled = !showingPlus && findOpen) { findOpen = false }
    BackHandler(enabled = !showingPlus && !findOpen && hudOpen) { closeHud() }
    BackHandler(enabled = !showingPlus && !findOpen && !hudOpen) { goBack() }

    val botTabs: List<BotTask> = remember(bot, threadId, state.queuedThreadIds) {
        if (bot == null) emptyList()
        else {
            val listed = bot.sidebarTabs(queuedThreadIds = state.queuedThreadIds)
            // A delegation run opens directly (from a notification) but never
            // lists: keep the open thread tabbed so the strip still names it.
            val withCurrent = if (listed.any { it.threadId == threadId }) listed
            else bot.tasks?.firstOrNull { it.threadId == threadId }?.let { listed + it } ?: listed
            withCurrent.ifEmpty {
                listOf(
                    BotTask(
                        threadId = bot.threadId,
                        title = strings.mainLabel,
                        createdAt = bot.createdAt,
                        busy = bot.busy,
                        unread = bot.unread,
                    ),
                )
            }
        }
    }

    fun switchToTab(targetThreadId: String) {
        if (bot == null || targetThreadId == threadId) return
        dictation.stop()
        val targetBot = bot.forTask(targetThreadId) ?: bot
        onSelectTask(Chat.BotChat(targetBot).target)
    }

    fun createNewTab() {
        if (bot == null || creatingThread) return
        creatingThread = true
        scope.launch {
            try {
                val updatedBot = session.createTask(bot, title = null)
                if (updatedBot != null) {
                    val newest = updatedBot.visibleTasks.maxByOrNull { it.createdAt }
                    val targetBot = newest?.let { updatedBot.forTask(it.threadId) } ?: updatedBot
                    onSelectTask(Chat.BotChat(targetBot).target)
                }
            } finally {
                creatingThread = false
            }
        }
    }

    /**
     * Closes one thread tab the desktop way: navigate to the neighbour first,
     * or create a fresh thread when this is the last one, and only then remove
     * the old thread. Deleting a current thread before moving left the
     * destination pointing at a gone thread and bounced the reader to Home.
     */
    fun closeTab(tab: BotTask) {
        val activeBot = bot ?: return
        if (creatingThread) return
        creatingThread = true
        scope.launch {
            try {
                if (tab.threadId == threadId) {
                    val neighbourId = ThreadTabPolicy.neighbourThreadId(botTabs, tab.threadId)
                    if (neighbourId != null) {
                        switchToTab(neighbourId)
                    } else {
                        val updated = session.createTask(activeBot, title = null)
                        val newest = updated
                            ?.sidebarTabs(queuedThreadIds = state.queuedThreadIds)
                            ?.maxByOrNull { it.createdAt }
                        if (updated == null || newest == null || newest.threadId == tab.threadId) {
                            attachmentError = session.actionError
                                ?: if (isJa) "新しいスレッドを作成できませんでした。" else "Couldn't create a new thread."
                            session.actionError = null
                            return@launch
                        }
                        val targetBot = updated.forTask(newest.threadId) ?: updated
                        onSelectTask(Chat.BotChat(targetBot).target)
                    }
                    kotlinx.coroutines.yield()
                }
                val deleted = session.deleteTask(tab, activeBot)
                if (deleted == null) {
                    // Some threads (the main one on older servers) cannot be
                    // deleted; archive instead so the tab still closes safely.
                    session.archiveTask(tab, activeBot, System.currentTimeMillis().toDouble())
                }
            } finally {
                creatingThread = false
            }
        }
    }

    /**
     * TaskSheet deletes the current thread itself before calling back. Pick the
     * surviving neighbour (or a freshly created thread) instead of popping to
     * the roster; only a missing bot or failed creation falls back to back.
     */
    fun redirectAfterDeletedCurrent() {
        val activeBot = bot
        if (activeBot == null) {
            onBack()
            return
        }
        val live = state.bot(activeBot.id) ?: activeBot
        val remaining = live.sidebarTabs(queuedThreadIds = state.queuedThreadIds)
            .filter { it.threadId != threadId }
        val preferred = ThreadTabPolicy.neighbourThreadId(botTabs, threadId)
            ?.let { id -> remaining.firstOrNull { it.threadId == id } }
            ?: remaining.firstOrNull()
        if (preferred != null) {
            val targetBot = live.forTask(preferred.threadId) ?: live
            onSelectTask(Chat.BotChat(targetBot).target)
            return
        }
        scope.launch {
            val updated = session.createTask(live, title = null)
            val newest = updated
                ?.sidebarTabs(queuedThreadIds = state.queuedThreadIds)
                ?.maxByOrNull { it.createdAt }
            val targetBot = if (updated != null && newest != null) {
                updated.forTask(newest.threadId) ?: updated
            } else {
                null
            }
            if (targetBot != null) onSelectTask(Chat.BotChat(targetBot).target) else onBack()
        }
    }

    fun insertStarter(prefix: String) {
        val next = ChatWelcomePolicy.starterDraft(
            current = composer.text,
            prefix = prefix,
            prefixes = ChatWelcomeCopy.starterPrefixes(isJa),
        )
        composer.onValueChange(next)
        publishFrom(composer)
        hudOpen = SlashCommands.openOnEntry(next.text)
        scope.launch { runCatching { composerFocus.requestFocus() } }
    }

    val welcomeBot = (chat as? Chat.BotChat)?.bot
    val showWelcome = welcomeBot != null && !showRoomFeed &&
        ChatWelcomePolicy.shouldShowWelcome(chat, rawTranscript, hasMore, queuedSends.size)
    val showEmptyRoom = roomChat != null && !showRoomFeed &&
        ChatWelcomePolicy.shouldShowEmptyRoom(chat, rawTranscript, hasMore, queuedSends.size)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val contentMaxWidth = ChatLayoutPolicy.contentMaxWidth(maxWidth, maxHeight)
        CompositionLocalProvider(LocalChatContentMaxWidth provides contentMaxWidth) {
        Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Tapping the transcript puts the keyboard away, the way
                    // it does on iOS. `detectTapGestures` and not `clickable`:
                    // the transcript is not a button, so it should not answer
                    // to TalkBack as one, and a tap a row has already taken —
                    // a link, a card button — never reaches this far.
                    .pointerInput(Unit) {
                        detectTapGestures { focusManager.clearFocus() }
                    },
            ) {
                if (showRoomFeed && roomChat != null) {
                    RoomFeedView(
                        room = roomChat.room,
                        bots = state.bots,
                        summaries = roomSummaries.orEmpty(),
                        loading = roomSummariesLoading,
                        onOpenThread = { tid ->
                            scope.launch {
                                roomChat.room.tasks?.firstOrNull { it.threadId == tid }?.let { task ->
                                    session.switchTask(task, roomChat.room)
                                }
                                onSelectTask(ChatTarget.Room(roomChat.room.id, tid))
                                roomFeedOpen = false
                            }
                        },
                        onCreateThreadAndSend = { text ->
                            scope.launch {
                                val previousIds = roomChat.room.tasks.orEmpty().map { it.threadId }.toSet()
                                val updatedRoom = session.createTask(roomChat.room, null)
                                val newTid = updatedRoom?.tasks.orEmpty()
                                    .firstOrNull { it.threadId !in previousIds }?.threadId
                                    ?: updatedRoom?.tasks.orEmpty().maxByOrNull { it.createdAt }?.threadId
                                    ?: updatedRoom?.threadId
                                if (updatedRoom != null && newTid != null) {
                                    val targetRoom = updatedRoom.copy(threadId = newTid)
                                    session.send(text, Chat.RoomChat(targetRoom))
                                    onSelectTask(ChatTarget.Room(updatedRoom.id, newTid))
                                    roomFeedOpen = false
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = contentMaxWidth)
                            .fillMaxSize(),
                    )
                } else if (showWelcome && welcomeBot != null) {
                    ChatWelcomeView(
                        chat = chat,
                        bot = welcomeBot,
                        isJa = isJa,
                        onStarter = ::insertStarter,
                        // Same clearance the transcript list keeps for the floating
                        // header + thread tab strip, plus a small breathing gap so
                        // the avatar and heading never sit under the tabs.
                        topPadding = TAB_HEADER_CLEARANCE + 16.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = contentMaxWidth)
                            .fillMaxSize(),
                    )
                } else if (showEmptyRoom) {
                    EmptyChatView(
                        chat = chat,
                        isJa = isJa,
                        topPadding = HEADER_CLEARANCE + 16.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = contentMaxWidth)
                            .fillMaxSize(),
                    )
                } else {
                CompositionLocalProvider(LocalScreenShotOpener provides onOpenScreenShot) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = contentMaxWidth)
                        .fillMaxSize()
                        .testTag("chat-transcript"),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        // Room for the floating face + browser tab strip when scrolled to the top.
                        top = (if (bot != null) TAB_HEADER_CLEARANCE else HEADER_CLEARANCE) +
                            if (findOpen) FIND_BAR_CLEARANCE else 0.dp,
                        bottom = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (hasMore) {
                        item(key = LOAD_EARLIER_KEY) {
                            OlderHistoryRow(
                                loading = loadingOlder,
                                error = olderError,
                                onRetry = { triggerLoadOlder() },
                            )
                        }
                    }

                    if (showDmEmptyHint) {
                        item(key = DM_EMPTY_KEY) {
                            DmRoomEmptyHint(
                                name = chat.displayName(isJa),
                                members = roomMembers,
                                isJa = isJa,
                            )
                        }
                    }

                    itemsIndexedKeyed(
                        messages = transcript,
                        dividerIndex = dividerRowIndex,
                        dividerKey = UNREAD_DIVIDER_KEY,
                        divider = { NewMessagesDivider(isJa = isJa) },
                    ) { index, message ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // A gap in time is worth marking; a timestamp on every
                            // message is just noise.
                            if (TranscriptLayout.startsNewRowStretch(transcript, index)) {
                                Text(
                                    text = RelativeStamp.separator(
                                        message.at,
                                        System.currentTimeMillis(),
                                        locale = Locale.getDefault(),
                                        isJa = isJa,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = secondaryTint,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                            when (message) {
                                is TranscriptRow.Single -> {
                                    val msg = message.message
                                    val plan = planAnchors[msg.id]
                                    if (plan != null) {
                                        val live = isPlanLive(plan, rawTranscript, chat.busy)
                                        val card = planCard(plan, live)
                                        if (card.total > 0 || live) {
                                            TaskPlanCardView(
                                                title = taskPlanTitle(chat.displayName(isJa), isJa),
                                                card = card,
                                                isJa = isJa,
                                            )
                                        }
                                    } else {
                                    val isVisibleNonActivity = msg.kind != Message.Kind.ACTIVITY &&
                                        !(msg.kind == Message.Kind.DIGEST && msg.text.isNullOrBlank())
                                    val currentSpeakerId = if (msg.role == Message.Role.BOT && isVisibleNonActivity) {
                                        msg.from?.botId ?: (chat as? Chat.BotChat)?.bot?.id
                                    } else null
                                    var prevSpeakerId: String? = null
                                    for (i in index - 1 downTo 0) {
                                        val prevRow = transcript[i]
                                        if (prevRow is TranscriptRow.ActivityRun) continue
                                        if (prevRow is TranscriptRow.Single) {
                                            val pm = prevRow.message
                                            if (pm.kind == Message.Kind.ACTIVITY ||
                                                (pm.kind == Message.Kind.DIGEST && pm.text.isNullOrBlank())
                                            ) {
                                                continue
                                            }
                                            prevSpeakerId = if (pm.role == Message.Role.BOT) {
                                                pm.from?.botId ?: (chat as? Chat.BotChat)?.bot?.id
                                            } else null
                                        }
                                        break
                                    }
                                    val isOtherBotInBotChat = chat is Chat.BotChat &&
                                        msg.from != null &&
                                        msg.from?.botId != chat.bot.id
                                    val showSenderHeader = msg.role == Message.Role.BOT &&
                                        isVisibleNonActivity &&
                                        (isOtherBotInBotChat || isMultiSpeaker) &&
                                        currentSpeakerId != prevSpeakerId
                                    MessageRow(
                                        chat = chat,
                                        message = msg,
                                        // One tail per run of bubbles from the same author,
                                        // not one per bubble.
                                        endsRun = endsRuns.getOrNull(index) ?: true,
                                        showSenderHeader = showSenderHeader,
                                        openLink = onOpenLink,
                                        openAttachment = onOpenAttachment,
                                        openThread = onOpenThread,
                                        openScreenShot = onOpenScreenShot,
                                        selectingMessageId = selectingMessageId,
                                        onStartSelecting = onStartSelecting,
                                        onEndSelecting = onEndSelecting,
                                        onReply = onReplyTo,
                                        versions = versionsByMessageId[msg.id].orEmpty(),
                                        bots = state.bots,
                                        pendingEdit = state.pendingEdits[threadId],
                                    )
                                    }
                                }
                                is TranscriptRow.ActivityRun -> ActivityRunChip(message.items, onOpenThread)
                                is TranscriptRow.AssistantTurn -> AssistantTurnChip(
                                    turn = message,
                                    chat = chat,
                                    expanded = message.turnId in expandedTurns,
                                    revealMessageId = revealedTurnMessageId,
                                    onRevealed = { target ->
                                        session.consumeFocus(target)
                                        if (revealedTurnMessageId == target) revealedTurnMessageId = null
                                    },
                                    onToggle = {
                                        expandedTurns = if (message.turnId in expandedTurns) expandedTurns - message.turnId
                                            else expandedTurns + message.turnId
                                    },
                                    openLink = onOpenLink,
                                    openAttachment = onOpenAttachment,
                                    openThread = onOpenThread,
                                    selectingMessageId = selectingMessageId,
                                    onStartSelecting = onStartSelecting,
                                    onEndSelecting = onEndSelecting,
                                    onReply = onReplyTo,
                                    versionsByMessageId = versionsByMessageId,
                                    bots = state.bots,
                                    pendingEdit = state.pendingEdits[threadId],
                                )
                            }
                        }
                    }

                    if (liveCount == 1) {
                        item(key = LIVE_BUBBLE_KEY) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (liveText != null || liveReasoning != null) {
                                    StreamingBubble(text = liveText, reasoning = liveReasoning)
                                }
                                // The bottom bot presence stays while busy, even
                                // when tokens or reasoning are already arriving,
                                // and also absorbs idle `waitingForTeammates`.
                                if (tail == TranscriptTail.WORKING || chat.busy || teammatesWorking) {
                                    val activeBot = (chat as? Chat.BotChat)?.bot
                                    val activeTaskTitle = activeBot?.tasks?.firstOrNull { it.threadId == chat.threadId }?.localizedTitle(isJa)
                                    WorkingBubble(
                                        name = chat.name,
                                        color = chat.color,
                                        chat = chat,
                                        activity = activeBot?.activity,
                                        waitingOnTeammate = teammatesWorking || activeBot?.waitingOnTeammate == true,
                                        teammatesWorking = teammatesWorking,
                                        runtimeStatus = state.threadStatuses[chat.threadId],
                                        threadTitle = activeTaskTitle,
                                        rawTranscript = rawTranscript,
                                        busySince = busySince,
                                        onTeammatesClick = if (activeExchange != null || teammatePopup != null) {
                                            openExchangeDialog
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                }
                }

                ChatHeader(
                    chat = chat,
                    face = remember(chat, rawTranscript) {
                        MausState.forChat(chat, rawTranscript.lastOrNull())
                    },
                    unreadElsewhere = remember(state.unreadCount, chat) {
                        (state.unreadCount - if (chat.unread) 1 else 0).coerceAtLeast(0)
                    },
                    onBack = { goBack() },
                    onOpenModelPicker = {
                        if (bot != null) {
                            dictation.stop()
                            focusManager.clearFocus()
                            pickingModelSheet = true
                        }
                    },
                    // Tapping the pill opens a bot's profile & settings (a room
                    // has no profile, so its pill opens the + sheet);
                    // long-pressing a bot's pill keeps its thread list one gesture away.
                    onOpenName = {
                        dictation.stop()
                        focusManager.clearFocus()
                        if (bot != null) showingProfile = true else showingPlus = true
                    },
                    onOpenTasks = {
                        if (bot != null) {
                            dictation.stop()
                            focusManager.clearFocus()
                            showingTasks = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = contentMaxWidth)
                        .testTag("chat-header"),
                    showBackButton = showBackButton,
                    roomMembers = roomMembers,
                )

                // Quiet while the stream is healthy; one tap to reconnect when
                // it is not. Sits under the floating header, over the transcript.
                // Teammates-working status lives in the bottom WorkingBubble to
                // match desktop Simple mode (Issue #58).
                ConnectionStatusBanner(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            top = (if (bot != null && botTabs.isNotEmpty()) 106.dp else 58.dp) +
                                if (findOpen) FIND_BAR_CLEARANCE else 0.dp,
                        )
                        .widthIn(max = contentMaxWidth)
                        .zIndex(1.5f)
                        .fillMaxWidth(),
                )

                if (findOpen && !showRoomFeed) {
                    ChatFindBar(
                        threadId = threadId,
                        onClose = {
                            findOpen = false
                            focusManager.clearFocus()
                        },
                        onHit = { hit ->
                            if (hit.threadId == threadId) {
                                scope.launch {
                                    if (!landOnTranscriptTarget(hit.messageId)) {
                                        session.open(hit)
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = if (bot != null && botTabs.isNotEmpty()) 101.dp else 55.dp)
                            .widthIn(max = contentMaxWidth)
                            .zIndex(3f),
                    )
                }

                if (bot != null && botTabs.isNotEmpty()) {
                    val mainThreadId = bot.canonicalMainThreadId()
                    BrowserTabStrip(
                        tabs = botTabs,
                        activeThreadId = threadId,
                        mainThreadId = mainThreadId,
                        creating = creatingThread,
                        onSelectTab = { switchToTab(it) },
                        onLongPressTab = {
                            dictation.stop()
                            focusManager.clearFocus()
                            showingTasks = true
                        },
                        onCloseTab = { tab -> closeTab(tab) },
                        onNewTab = ::createNewTab,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(2f)
                            .widthIn(max = contentMaxWidth)
                            .padding(top = 61.dp),
                    )
                }
            }

            if (!showRoomFeed) {
            // The stop behind the round action: the bot itself in a DM, the
            // working member in a room. Null where no turn can be stopped,
            // and the button keeps the send rules instead.
            val interruptTarget = bot
                ?: roomChat?.room?.busyBotId?.let { state.bot(it) }
            val onInterruptAction: (() -> Unit)? = interruptTarget?.let { target ->
                { scope.launch { session.interrupt(target) } }
            }
            // Show the step pill above the bottom-center exchange pill whenever
            // this chat is busy or an active hand-off already has steps/tail lines.
            val showWorkingPopup = WorkingPopupPolicy.shouldShow(chat.busy, workingDetails) ||
                (teammatePopup != null && (workingDetails.steps.isNotEmpty() || workingDetails.tailLines.isNotEmpty()))
            if (showWorkingPopup) {
                WorkingPopupPill(
                    details = workingDetails,
                    busy = chat.busy,
                    isJa = isJa,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(start = 12.dp, end = 4.dp, bottom = if (teammatePopup != null) 2.dp else 0.dp),
                )
            }
            // The bottom-center teammate exchange pill sits directly above the
            // composer for active hand-offs (PC `BotExchangeLine` parity).
            teammatePopup?.let { popup ->
                TeammateWorkingPill(
                    state = popup,
                    isJa = isJa,
                    bots = state.bots,
                    onClick = openExchangeDialog,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = contentMaxWidth)
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
            Composer(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = contentMaxWidth)
                    .testTag("chat-composer"),
                focusRequester = composerFocus,
                name = chat.name,
                isDmRoom = isDmRoom,
                isJa = isJa,
                draftValue = composer.value,
                accessory = ComposerAccessories.accessory(
                    hudOpen = hudOpen,
                    draft = draft,
                    busy = chat.busy,
                    pendingApproval = pendingApproval,
                    hasQuickReplies = predictiveChips.isNotEmpty(),
                    hasAttachments = attachments.isNotEmpty(),
                ),
                commands = commands,
                chips = predictiveChips,
                plusOpen = showingPlus,
                dictationListening = dictationListening,
                dictationLocked = dictationLocked,
                dictationError = dictationError,
                attachments = attachments,
                sending = sendingMessage,
                preparing = preparingAttachments,
                busy = chat.busy,
                engineCanSteer = engineCanSteer,
                queuedSends = queuedSends,
                steering = steering,
                onSteer = steerNow,
                onCancelQueued = { queued ->
                    scope.launch { session.cancelQueued(queued, chat) }
                },
                onEditQueued = { queued ->
                    // The computer drops it from the queue first; only a
                    // confirmed removal hands the words back, so a send that
                    // already joined the turn is never resent. The composer is
                    // this conversation's cached draft, so a thread switch
                    // mid-request still lands the words in the right place.
                    val target = composer
                    scope.launch {
                        if (session.cancelQueued(queued, chat)) {
                            target.onTypedChange(queued.editDraft(keeping = target.text))
                            publishFrom(target)
                        }
                    }
                },
                openingFileName = openingFileName,
                attachmentError = fileOpenError ?: attachmentError,
                onRemoveAttachment = { attachment ->
                    if (!preparingAttachments && !sendingMessage) {
                        if (previewingAttachmentId == attachment.id) {
                            previewingAttachmentId = null
                        }
                        attachments.removeAll { it.id == attachment.id }
                        attachmentError = null
                    }
                },
                onPreviewAttachment = ::openPendingAttachment,
                onDismissError = {
                    fileOpenError = null
                    attachmentError = null
                },
                onTogglePlus = {
                    // iOS drops the composer's focus before the sheet rises; a
                    // keyboard under it would leave the sheet nowhere to go.
                    dictation.stop()
                    if (!showingPlus) focusManager.clearFocus()
                    showingPlus = !showingPlus
                },
                onDraftValueChange = { next ->
                    if (dictationLocked) return@Composer
                    composer.onValueChange(next)
                    publishFrom(composer)
                },
                onToggleDictation = {
                    focusManager.clearFocus()
                    dictation.toggle(capturing = draft)
                },
                onSend = { submit() },
                onInterrupt = onInterruptAction,
                onVoice = if (bot != null) {
                    {
                        focusManager.clearFocus()
                        bot?.let { callController?.start(it) }
                    }
                } else {
                    null
                },
                onToggleHud = {
                    dictation.stop()
                    haptics.play(HapticCue.SELECT)
                    hudOpen = !hudOpen
                },
                // The button, not the back gesture — `closeHud` is also what the
                // BackHandler calls, and Android already gives back its own feel.
                onCloseHud = {
                    haptics.play(HapticCue.SELECT)
                    closeHud()
                },
                onSelectCommand = { selectCommand(it) },
                // A chip is the whole message, sent on the tap.
                onSelectChip = { submit(it.prompt) },
                shiftEnterOnly = sendOnlyWithShiftEnter,
                replyTarget = replyTarget,
                onDismissReply = { replyTarget = null },
                mentionCandidates = remember(roomChat, state.bots) {
                    roomChat?.let { MentionRules.mentionableBots(it.room, state.bots) }.orEmpty()
                },
            )
            }
        }

        if (!showRoomFeed &&
            ScrollFollowPolicy.shouldShowJumpToBottom(
                settled = settled,
                autoFollow = autoFollow,
                canScrollForward = listState.canScrollForward,
            ) &&
            !showingPlus
        ) {
            ChromeButton(
                icon = Icons.Filled.KeyboardArrowDown,
                contentDescription = if (strings.isJa) "一番下へ" else "Jump to latest",
                onClick = {
                    autoFollow = true
                    scrollToBottomTrigger++
                },
                modifier = Modifier
                    .align(JumpToBottomChrome.ALIGNMENT)
                    .padding(bottom = JumpToBottomChrome.BOTTOM_PADDING)
                    .zIndex(3f),
            )
        }

        val appStrings = LocalAppStrings.current
        PlusSheet(
            open = showingPlus,
            actions = remember(chat, pendingApproval, canAddAttachment, appStrings) {
                ChatActions.sheet(
                    chat = chat,
                    hasPendingApproval = pendingApproval,
                    canAddAttachment = canAddAttachment,
                    strings = appStrings,
                )
            },
            onDismiss = { showingPlus = false },
            onAction = {
                showingPlus = false
                onAction(it)
            },
        )
        }
        }
    }

    if (showingTasks) {
        if (chat.supportsTasks) TaskSheet(
            chat = chat,
            onDismiss = { showingTasks = false },
            onSelectTask = onSelectTask,
            onDeletedCurrent = { redirectAfterDeletedCurrent() },
            onOpenProfile = if (bot != null) {
                {
                    showingTasks = false
                    showingProfile = true
                }
            } else {
                null
            },
        )
    }

    if (showingProfile && bot != null) {
        AgentProfileSheet(
            bot = bot,
            onDismiss = { showingProfile = false },
            onOpenOverview = {
                onOpenOverview(it)
                showingProfile = false
            },
            onOpenComputer = {
                showingProfile = false
                onOpenComputer(it)
            },
            onOpenConnectedApps = {
                showingProfile = false
                onOpenConnectedApps()
            },
            onOpenRoutines = {
                showingProfile = false
                onOpenRoutines()
            },
            onShare = {
                share(scope, environment, threadId, ShareFormat.MARKDOWN)
            },
            onSelectThread = { target ->
                showingProfile = false
                onSelectTask(Chat.BotChat(target).target)
            },
        )
    }

    if (pickingModelSheet && bot != null) {
        ChatModelPickerSheet(
            bot = bot,
            onDismiss = { pickingModelSheet = false },
        )
    }

    liveExchangeTarget?.let { target ->
        BotExchangeDialog(
            askerName = target.askerName,
            helperName = target.helperName,
            bots = state.bots,
            askerBotId = target.askerBotId,
            helperBotId = target.helperBotId,
            statusLabel = target.statusLabel,
            needsAttention = target.needsAttention,
            state = target.state,
            doneWhen = target.doneWhen,
            messages = exchangeMessages,
            fallbackQuestion = target.fallbackQuestion,
            fallbackResult = target.fallbackResult,
            loading = exchangeLoading,
            error = exchangeError,
            isJa = isJa,
            onRetry = { exchangeRetryTick++ },
            onDismiss = { openExchangePopup = null },
        )
    }

    filePreview?.let { item ->
        val editingId = previewingAttachmentId
        // Each callback receives the viewer's latest item, so a shared or opened
        // image after in-place editing carries the edited file, MIME and name.
        val applyEdited: ((ByteArray, String) -> String?)? = if (editingId != null) {
            { bytes, mime ->
                when (
                    val decision = decideEditedAttachment(
                        attachments = attachmentDraft.items,
                        targetId = editingId,
                        fallbackFilename = item.filename,
                        editedBytes = bytes,
                        editedMime = mime,
                        isJa = isJa,
                    )
                ) {
                    is EditedAttachmentDecision.Rejected -> decision.message
                    is EditedAttachmentDecision.Accepted -> {
                        decision.attachment?.let { updated ->
                            if (decision.index in attachmentDraft.items.indices) {
                                attachmentDraft.items[decision.index] = updated
                            }
                        }
                        val normalizedMime = AttachmentPolicy.normalizedMime(mime)
                        val updatedName = decision.filename
                        val requestGeneration = filePreviews.beginRequest()
                        fileDownloadJob?.cancel()
                        fileDownloadJob = scope.launch {
                            val updatedItem = withContext(Dispatchers.IO) {
                                filePreviews.store(
                                    DownloadedFile(
                                        filename = updatedName,
                                        contentType = normalizedMime,
                                        data = bytes,
                                    ),
                                    requestGeneration,
                                )
                            }
                            if (updatedItem != null && filePreviews.isCurrent(requestGeneration)) {
                                filePreview = updatedItem
                            }
                        }
                        null
                    }
                }
            }
        } else {
            null
        }
        FilePreviewSheet(
            item = item,
            onDismiss = {
                filePreview = null
                previewingAttachmentId = null
                scope.launch(Dispatchers.IO) { filePreviews.dismiss(item) }
            },
            onShare = { currentItem -> filePreviews.share(currentItem, isJa) },
            onOpen = { currentItem -> filePreviews.openWithSystem(currentItem, isJa) },
            onApplyEdited = applyEdited,
        )
    }
}

private fun isGenericTeammateName(name: String?): Boolean {
    val trimmed = name?.trim().orEmpty()
    return trimmed.isEmpty() ||
        trimmed == "チームメイト" ||
        trimmed.equals("Teammate", ignoreCase = true)
}

private fun String?.takeNonGeneric(): String? =
    this?.trim()?.takeIf { !isGenericTeammateName(it) }

private fun isDisplayableExchangeMessage(message: Message): Boolean {
    if (message.kind == Message.Kind.ACTIVITY || message.kind == Message.Kind.COMPACTION) {
        return false
    }
    val body = message.peerAskContent?.body ?: message.text
    return !body.isNullOrBlank()
}

private fun buildFallbackExchangeMessages(
    target: BotExchangePopupTarget,
    rawTranscript: List<Message>,
): List<Message> {
    val transcriptMatches = rawTranscript.filter { msg ->
        if (!isDisplayableExchangeMessage(msg)) return@filter false
        val idMatch = !target.exchangeId.isNullOrBlank() && msg.handoff?.id == target.exchangeId
        val peer = msg.peerAskContent
        val peerMatch = peer != null && (
            target.exchangeId.isNullOrBlank() ||
                msg.handoff?.id == target.exchangeId ||
                (!target.askerBotId.isNullOrBlank() && peer.botId == target.askerBotId) ||
                (!target.helperBotId.isNullOrBlank() && peer.botId == target.helperBotId) ||
                peer.name.equals(target.askerName, ignoreCase = true) ||
                peer.name.equals(target.helperName, ignoreCase = true)
            )
        idMatch || peerMatch
    }
    if (transcriptMatches.isNotEmpty()) return transcriptMatches
    return buildList {
        target.fallbackQuestion?.trim()?.takeIf { it.isNotEmpty() }?.let { question ->
            add(
                Message(
                    id = "${target.exchangeId ?: "fallback"}-ask",
                    role = Message.Role.USER,
                    kind = Message.Kind.TEXT,
                    at = target.fallbackAt,
                    text = question,
                    from = Sender(
                        botId = target.askerBotId.orEmpty(),
                        name = target.askerName,
                    ),
                ),
            )
        }
        target.fallbackResult?.trim()?.takeIf { it.isNotEmpty() }?.let { result ->
            add(
                Message(
                    id = "${target.exchangeId ?: "fallback"}-result",
                    role = Message.Role.BOT,
                    kind = Message.Kind.TEXT,
                    at = target.exchange?.finishedAt ?: target.fallbackAt,
                    text = result,
                    from = Sender(
                        botId = target.helperBotId.orEmpty(),
                        name = target.helperName,
                    ),
                ),
            )
        }
    }
}

private fun resolveExchangePopupTarget(
    chat: Chat,
    bots: List<Bot>,
    jobGraph: JobGraph?,
    activeExchange: BotExchange?,
    teammatePopup: TeammatePopupState?,
    rawTranscript: List<Message>,
    isJa: Boolean,
    existingTarget: BotExchangePopupTarget? = null,
): BotExchangePopupTarget? {
    val allExchanges = jobGraph?.exchanges(fallbackAskerName = chat.name).orEmpty()
    val exchange = existingTarget?.exchangeId?.takeIf { it.isNotBlank() }?.let { id ->
        allExchanges.firstOrNull { it.id == id }
    } ?: activeExchange
    val popup = teammatePopup
    if (exchange == null && popup == null && existingTarget == null) return null

    val chatBotId = (chat as? Chat.BotChat)?.bot?.id?.trim()?.takeIf { it.isNotEmpty() }
    val chatName = chat.name.trim().takeIf { it.isNotEmpty() }
    val candidateExchangeId = exchange?.id?.takeIf { it.isNotBlank() }
        ?: popup?.handoff?.id?.takeIf { it.isNotBlank() }
        ?: existingTarget?.exchangeId?.takeIf { it.isNotBlank() }

    val nodeById = candidateExchangeId?.let { exId ->
        jobGraph?.nodes?.firstOrNull { it.id == exId }
    }
    val childNode = jobGraph?.nodes?.firstOrNull { node ->
        !node.parentId.isNullOrBlank() &&
            node.botId != chatBotId &&
            node.botName.isNotBlank()
    }
    val matchingNode = nodeById ?: childNode

    val commPartner = TeammateWorkingPolicy.latestCommPartner(
        transcript = rawTranscript,
        excludeBotId = chatBotId,
        excludeName = chatName,
    )

    val exchangeHelperName = exchange?.helper?.name.takeNonGeneric()
    val nodeHelperName = nodeById?.botName.takeNonGeneric() ?: childNode?.botName.takeNonGeneric()
    val popupHelperName = popup?.target.takeNonGeneric()
        ?: popup?.handoff?.waitingOn?.takeIf { it.isBot || it.kind.isBlank() }?.name.takeNonGeneric()
    val commHelperName = commPartner?.withName.takeNonGeneric()
    val existingHelperName = existingTarget?.helperName.takeNonGeneric()

    val initialHelperBotId = exchange?.helper?.botId?.trim()?.takeIf { it.isNotEmpty() }
        ?: nodeById?.botId?.trim()?.takeIf { it.isNotEmpty() }
        ?: childNode?.botId?.trim()?.takeIf { it.isNotEmpty() }
        ?: popup?.targetBotId?.trim()?.takeIf { it.isNotEmpty() }
        ?: commPartner?.withBotId?.trim()?.takeIf { it.isNotEmpty() }
        ?: existingTarget?.helperBotId?.trim()?.takeIf { it.isNotEmpty() }

    val resolvedHelperName = exchangeHelperName
        ?: nodeHelperName
        ?: popupHelperName
        ?: commHelperName
        ?: initialHelperBotId?.let { id -> bots.firstOrNull { it.id == id }?.name.takeNonGeneric() }
        ?: existingHelperName
        ?: if (isJa) "チームメイト" else "Teammate"

    val resolvedHelperBotId = initialHelperBotId
        ?: resolvedHelperName.takeNonGeneric()?.let { name ->
            bots.firstOrNull { it.name.trim().equals(name, ignoreCase = true) && it.id != chatBotId }?.id
        }

    val resolvedThreadId = exchange?.threadId?.trim()?.takeIf { it.isNotEmpty() }
        ?: nodeById?.threadId?.trim()?.takeIf { it.isNotEmpty() }
        ?: childNode?.threadId?.trim()?.takeIf { it.isNotEmpty() }
        ?: resolvedHelperBotId?.let { id ->
            bots.firstOrNull { it.id == id }?.threadId?.trim()?.takeIf { it.isNotEmpty() }
        }
        ?: resolvedHelperName.takeNonGeneric()?.let { name ->
            bots.firstOrNull { it.name.trim().equals(name, ignoreCase = true) && it.id != chatBotId }?.threadId?.trim()?.takeIf { it.isNotEmpty() }
        }
        ?: existingTarget?.helperThreadId?.trim()?.takeIf { it.isNotEmpty() }

    val askerName = exchange?.asker?.name.takeNonGeneric()
        ?: popup?.requester.takeNonGeneric()
        ?: existingTarget?.askerName.takeNonGeneric()
        ?: chatName
        ?: if (isJa) "エージェント" else "Agent"
    val askerBotId = exchange?.asker?.botId?.trim()?.takeIf { it.isNotEmpty() }
        ?: popup?.requesterBotId?.trim()?.takeIf { it.isNotEmpty() }
        ?: existingTarget?.askerBotId?.trim()?.takeIf { it.isNotEmpty() }
        ?: chatBotId

    val resolvedExchangeId = candidateExchangeId
        ?: matchingNode?.id?.takeIf { it.isNotBlank() }

    val handoffMessage = resolvedExchangeId?.let { hid ->
        rawTranscript.firstOrNull { it.handoff?.id == hid }
    } ?: TeammateWorkingPolicy.activeHandoffMessage(rawTranscript)

    val waitingOn = popup?.handoff?.waitingOn
    val waitingOnYou = popup?.handoff?.state == HandoffState.WAITING &&
        waitingOn?.isPerson == true &&
        waitingOn.name.isBlank()

    val resolvedState = exchange?.state
        ?: when (popup?.handoff?.state) {
            HandoffState.CLAIMED -> BotExchangeState.ASKING
            HandoffState.WORKING -> BotExchangeState.WORKING
            HandoffState.WAITING -> if (waitingOnYou) BotExchangeState.NEEDS_YOU else BotExchangeState.WORKING
            HandoffState.DONE -> BotExchangeState.ANSWERED
            HandoffState.FAILED -> BotExchangeState.FAILED
            else -> null
        }
        ?: existingTarget?.state

    val resolvedNeedsAttention = when {
        exchange != null -> exchange.state == BotExchangeState.NEEDS_YOU
        popup != null -> waitingOnYou
        else -> existingTarget?.needsAttention ?: false
    }

    val resolvedStatusLabel = when {
        exchange != null -> exchange.toPopupState().statusLabel(isJa)
            ?: HandoffCopy.stateLabel(exchange.toHandoffStatus(), isJa)
        popup != null -> popup.statusLabel(isJa)
        else -> existingTarget?.statusLabel
    }

    val resolvedDoneWhen = popup?.doneWhen?.trim()?.takeIf { it.isNotEmpty() }
        ?: handoffMessage?.handoff?.doneWhen?.trim()?.takeIf { it.isNotEmpty() }
        ?: handoffMessage?.doneWhen?.trim()?.takeIf { it.isNotEmpty() }
        ?: existingTarget?.doneWhen

    val resolvedFallbackQuestion = exchange?.question?.trim()?.takeIf { it.isNotEmpty() }
        ?: matchingNode?.question?.trim()?.takeIf { it.isNotEmpty() }
        ?: handoffMessage?.let { it.peerAskContent?.body ?: it.text }?.trim()?.takeIf { it.isNotEmpty() }
        ?: existingTarget?.fallbackQuestion

    val resolvedFallbackResult = exchange?.result?.trim()?.takeIf { it.isNotEmpty() }
        ?: matchingNode?.result?.trim()?.takeIf { it.isNotEmpty() }
        ?: existingTarget?.fallbackResult

    val resolvedFallbackAt = exchange?.createdAt?.takeIf { it > 0.0 }
        ?: matchingNode?.createdAt?.takeIf { it > 0.0 }
        ?: handoffMessage?.at?.takeIf { it > 0.0 }
        ?: existingTarget?.fallbackAt
        ?: 0.0

    return BotExchangePopupTarget(
        exchangeId = resolvedExchangeId,
        askerName = askerName,
        helperName = resolvedHelperName,
        askerBotId = askerBotId,
        helperBotId = resolvedHelperBotId,
        helperThreadId = resolvedThreadId,
        statusLabel = resolvedStatusLabel,
        needsAttention = resolvedNeedsAttention,
        state = resolvedState,
        doneWhen = resolvedDoneWhen,
        exchange = exchange ?: existingTarget?.exchange,
        fallbackQuestion = resolvedFallbackQuestion,
        fallbackResult = resolvedFallbackResult,
        fallbackAt = resolvedFallbackAt,
    )
}

private fun share(
    scope: kotlinx.coroutines.CoroutineScope,
    environment: CompanionEnvironment,
    threadId: String,
    format: ShareFormat,
) {
    scope.launch {
        val session = environment.session
        val exported = session.export(threadId, format.wire) ?: return@launch
        environment.shareTranscript(exported, format)?.let { message ->
            val isJa = environment.chatPreferences.language.value == AppLanguage.JA
            session.actionError = TranscriptShareErrorCode.localize(message, isJa)
        }
    }
}

private const val LOAD_EARLIER_KEY = "companion.loadEarlier"
private const val LIVE_BUBBLE_KEY = "companion.live"
private const val DM_EMPTY_KEY = "companion.dmEmpty"
private const val UNREAD_DIVIDER_KEY = "companion.unreadDivider"

/**
 * Inline affordance for automatic older-history loading: a subtle spinner
 * while fetching, an inline retry only on error, otherwise a quiet placeholder
 * that keeps the header slot stable. No manual load button by design.
 */
@Composable
private fun OlderHistoryRow(
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
) {
    val isJa = LocalAppStrings.current.isJa
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            error != null -> {
                TextButton(onClick = onRetry) {
                    Text(
                        if (isJa) "再試行" else "Retry",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            else -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(if (loading) 16.dp else 12.dp),
                        strokeWidth = 2.dp,
                    )
                    if (loading) {
                        Text(
                            if (isJa) "読み込み中…" else "Loading…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTint,
                        )
                    }
                }
            }
        }
    }
}

/** The PC's empty DM room: member faces, the room's name, and how to reply. */
@Composable
private fun DmRoomEmptyHint(
    name: String,
    members: List<Bot>,
    isJa: Boolean,
) {
    val preview = RoomHeaderPolicy.memberFacePreview(members)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (preview.shown.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                preview.shown.forEach { member ->
                    BotAvatar(bot = member, size = 44.dp, animated = false)
                }
            }
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = RoomCopy.emptyHint(isJa),
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 380.dp),
        )
    }
}

/**
 * The widest a chat column may grow for the current pane. 560dp in portrait,
 * the whole pane in landscape — the same value the chat header, transcript,
 * composer and bubbles read, so they all widen together.
 */
internal val LocalChatContentMaxWidth = staticCompositionLocalOf {
    ChatLayoutPolicy.PORTRAIT_CONTENT_MAX_WIDTH
}

/** `itemsIndexed` with the message id as the key — one call site, one helper. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedKeyed(
    messages: List<TranscriptRow>,
    dividerIndex: Int? = null,
    dividerKey: String = UNREAD_DIVIDER_KEY,
    divider: @Composable () -> Unit = {},
    content: @Composable (Int, TranscriptRow) -> Unit,
) {
    val split = dividerIndex?.takeIf { it in messages.indices }
    if (split == null) {
        items(
            count = messages.size,
            key = { messages[it].id },
            itemContent = { index -> content(index, messages[index]) },
        )
        return
    }
    items(
        count = split,
        key = { messages[it].id },
        itemContent = { index -> content(index, messages[index]) },
    )
    item(key = dividerKey) { divider() }
    items(
        count = messages.size - split,
        key = { messages[split + it].id },
        itemContent = { offset -> content(split + offset, messages[split + offset]) },
    )
}

// Clear of the floating row (6 dp + a 43 dp button + 15 dp), and the fade the
// transcript disappears into under it: ~90% of the page at the top, gone by
// 126 dp, as measured on the reference.
private val HEADER_CLEARANCE = 64.dp
private val TAB_HEADER_CLEARANCE = 110.dp
private val FIND_BAR_CLEARANCE = 62.dp
private val HEADER_FADE = 126.dp

/**
 * Floating header: a round back button, a pill with the bot's face, name and
 * thread, and a PC-style model selector pill on the right. All opaque, hairlined,
 * over a fade of the page; nothing blurs and nothing casts a shadow.
 */
@Composable
private fun ChatHeader(
    chat: Chat,
    face: MausState,
    unreadElsewhere: Int,
    onBack: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenName: () -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    roomMembers: List<Bot> = emptyList(),
) {
    val page = MaterialTheme.colorScheme.background
    val bot = (chat as? Chat.BotChat)?.bot
    Box(modifier = modifier.fillMaxWidth()) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(HEADER_FADE)
                .background(Brush.verticalGradient(listOf(page.copy(alpha = 0.92f), page.copy(alpha = 0f)))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBackButton) {
                BackPill(unreadElsewhere = unreadElsewhere, onBack = onBack)
                Spacer(Modifier.width(4.dp))
            }
            Box(modifier = Modifier.weight(1f)) {
                NamePill(
                    chat = chat,
                    face = face,
                    onOpen = onOpenName,
                    onLongClick = if (chat is Chat.BotChat) onOpenTasks else null,
                    members = roomMembers,
                )
            }
            if (chat is Chat.RoomChat && roomMembers.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                RoomMemberFaces(members = roomMembers)
            }
            if (bot != null) {
                Spacer(Modifier.width(4.dp))
                ModelPickerPill(bot = bot, onClick = onOpenModelPicker)
            }
        }
    }
}

/** Who is in this room: the PC's stacked faces, with `+N` past the first three. */
@Composable
private fun RoomMemberFaces(members: List<Bot>) {
    val preview = RoomHeaderPolicy.memberFacePreview(members)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.testTag("room-member-faces"),
    ) {
        preview.shown.forEach { member ->
            BotAvatar(bot = member, size = 20.dp, animated = false)
        }
        if (preview.overflow > 0) {
            Box(
                modifier = Modifier
                    .height(20.dp)
                    .defaultMinSize(minWidth = 20.dp)
                    .background(secondaryTint.copy(alpha = 0.12f), CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+${preview.overflow}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = secondaryTint,
                )
            }
        }
    }
}

@Composable
internal fun ModelPickerPill(bot: Bot, onClick: () -> Unit) {
    val isJa = LocalCompanion.current.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    val modelName = ModelRules.shortModelLabel(bot.modelSelection.model).ifBlank {
        if (isJa) "モデル" else "Model"
    }
    Row(
        modifier = Modifier
            .height(CHROME_BUTTON)
            .chromeCapsule()
            .pressable(
                onClick = onClick,
                onClickLabel = if (isJa) "モデルを選択" else "Select model",
            )
            .padding(start = 8.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderBadge(
            provider = "${bot.modelSelection.instanceId} ${bot.modelSelection.model}",
            size = 16.dp,
        )
        Text(
            text = modelName,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 104.dp),
        )
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = secondaryTint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ChatModelPickerSheet(
    bot: Bot,
    onDismiss: () -> Unit,
) {
    val environment = LocalCompanion.current
    val session = environment.session
    val state by session.state.collectAsState()
    val instances by session.modelInstances.collectAsState()
    val modelsLoaded by session.modelInstancesLoaded.collectAsState()
    val planUsage by session.planUsage.collectAsState()
    val scope = rememberCoroutineScope()
    val isJa = environment.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    val strings = LocalAppStrings.current

    val liveBot = state.bot(bot.id)?.forTask(bot.threadId) ?: bot
    val savedSelection = liveBot.modelSelection

    LaunchedEffect(bot.id, bot.threadId) {
        launch { session.refreshModelInstances() }
        launch { session.refreshPlanUsage() }
    }

    ModelPickerModalSheet(
        botBusy = liveBot.busy,
        savedSelection = savedSelection,
        instances = instances,
        modelsLoaded = modelsLoaded,
        isJa = isJa,
        strings = strings,
        planUsage = planUsage,
        onSelect = { nextSelection, closeSheet ->
            scope.launch {
                session.updateModel(nextSelection, forBot = liveBot)
                if (closeSheet) onDismiss()
            }
        },
        onDismiss = onDismiss,
    )
}

/** Leaving: a round button, with what is unread everywhere else as a badge. */
@Composable
private fun BackPill(unreadElsewhere: Int, onBack: () -> Unit) {
    Box {
        ChromeButton(
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = LocalAppStrings.current.backLabel,
            onClick = onBack,
            size = CHROME_BUTTON,
            glyph = 26.dp,
        )
        if (unreadElsewhere > 0) {
            Text(
                text = "$unreadElsewhere",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.colorScheme.tertiary, CircleShape)
                    .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

/**
 * Who this is and which thread: the face, the name, the thread title. Tapping it
 * opens the bot's profile & settings (or, in a room, opens its options);
 * long-pressing a bot's pill opens its thread list.
 */
@Composable
private fun NamePill(
    chat: Chat,
    face: MausState,
    onOpen: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    members: List<Bot> = emptyList(),
) {
    val isJa = LocalCompanion.current.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    val displayName = chat.displayName(isJa)
    val tapLabel = if (chat is Chat.BotChat) {
        if (isJa) "$displayName の設定を開く" else "Open $displayName settings"
    } else {
        if (isJa) "$displayName のオプションを開く" else "Open $displayName options"
    }
    Row(
        modifier = Modifier
            .height(CHROME_BUTTON)
            .chromeCapsule()
            .testTag("chat-name-pill")
            .pressable(
                onClick = onOpen,
                onClickLabel = tapLabel,
                onLongClick = onLongClick,
            )
            .padding(start = 6.dp, end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatAvatar(
            chat = chat,
            size = 22.dp,
            state = face,
            animated = false,
            members = members,
        )
        val scaledFontSize = when {
            displayName.length >= 9 -> 11.sp
            displayName.length >= 7 -> 12.sp
            else -> 13.5.sp
        }
        val activeThreadTitle = (chat as? Chat.BotChat)?.let { botChat ->
            if (botChat.threadId != botChat.bot.threadId) {
                botChat.bot.tasks.orEmpty()
                    .firstOrNull { it.threadId == botChat.threadId }
                    ?.takeIf { it.title.isNotBlank() }
                    ?.localizedTitle(isJa)
            } else {
                null
            }
        }
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = scaledFontSize,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (activeThreadTitle != null) {
                Text(
                    text = activeThreadTitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = secondaryTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun BotTask.browserTabTitle(mainThreadId: String, strings: AppStrings): String =
    if (title.isBlank()) {
        if (threadId == mainThreadId) strings.mainLabel else strings.untitledLabel
    } else {
        localizedTitle(strings.isJa)
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserTabStrip(
    tabs: List<BotTask>,
    activeThreadId: String,
    mainThreadId: String,
    creating: Boolean,
    onSelectTab: (String) -> Unit,
    onLongPressTab: () -> Unit,
    onCloseTab: (BotTask) -> Unit,
    onNewTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabListState = rememberLazyListState()
    LaunchedEffect(activeThreadId, tabs) {
        val index = tabs.indexOfFirst { it.threadId == activeThreadId }
        if (index >= 0) {
            tabListState.animateScrollToItem(index)
        }
    }
    LazyRow(
        state = tabListState,
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .padding(horizontal = PAGE_MARGIN)
            .testTag("chat-tab-strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(tabs, key = { it.threadId }) { tab ->
            val isActive = tab.threadId == activeThreadId
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 1.08f else 1f,
                animationSpec = tween(140),
                label = "tab-scale",
            )
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh
                        else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
                    )
                    .border(
                        width = if (isActive) 1.dp else androidx.compose.ui.unit.Dp.Hairline,
                        color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else AppColors.hairline,
                        shape = RoundedCornerShape(10.dp),
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab.threadId) },
                            onLongClick = onLongPressTab,
                        )
                        .padding(
                            start = 10.dp,
                            end = 4.dp,
                            top = 6.dp,
                            bottom = 6.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val tabStatus = botVisualStatus(
                        busy = tab.busy == true,
                        unread = tab.unread == true && !isActive,
                    )
                    if (tabStatus != BotVisualStatus.IDLE) {
                        BotStatusBadge(status = tabStatus, size = 7.dp)
                    }
                    Text(
                        text = tab.browserTabTitle(mainThreadId, LocalAppStrings.current),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .height(22.dp)
                        .width(22.dp)
                        .clickable { onCloseTab(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (LocalAppStrings.current.isJa) "タブを閉じる" else "Close tab",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        item(key = "new-tab") {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f))
                    .border(androidx.compose.ui.unit.Dp.Hairline, AppColors.hairline, RoundedCornerShape(10.dp))
                    .clickable(enabled = !creating, onClick = onNewTab),
                contentAlignment = Alignment.Center,
            ) {
                if (creating) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = if (LocalAppStrings.current.isJa) "新しいタブ" else "New tab",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * What the composer's + opens: the things you can do here, each with a line
 * saying what it does. Rises above the composer; tapping anywhere else, the back
 * gesture, or the × the + became, puts it away.
 */
@Composable
private fun BoxScope.PlusSheet(
    open: Boolean,
    actions: List<ChatAction>,
    onDismiss: () -> Unit,
    onAction: (ChatActionId) -> Unit,
) {
    val closeLabel = LocalAppStrings.current.closeLabel
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(tween(PLUS_MILLIS)),
        exit = fadeOut(tween(PLUS_MILLIS)),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f))
                // The scrim is a dismissal, not a control: no ripple, and the
                // back gesture does the same thing for anyone not using touch.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onDismiss,
                )
                .semantics { contentDescription = closeLabel },
        )
    }

    AnimatedVisibility(
        visible = open,
        enter = slideInVertically(tween(PLUS_MILLIS)) { it / 2 } + fadeIn(tween(PLUS_MILLIS)),
        exit = slideOutVertically(tween(PLUS_MILLIS)) { it / 2 } + fadeOut(tween(PLUS_MILLIS)),
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 12.dp, end = 44.dp, bottom = 70.dp),
    ) {
        Column(
            modifier = Modifier
                .chromeSheet()
                .clip(RoundedCornerShape(PLUS_SHEET_RADIUS))
                .padding(vertical = 10.dp),
        ) {
            actions.forEach { action ->
                val tint = if (action.destructive) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val alpha = if (action.enabled) 1f else 0.45f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(
                            enabled = action.enabled,
                            role = Role.Button,
                            onClick = { onAction(action.id) },
                        )
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f * alpha),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ChatActionIcon(id = action.id, tint = tint.copy(alpha = alpha))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = action.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = tint.copy(alpha = alpha),
                        )
                        Text(
                            text = action.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTint.copy(alpha = alpha),
                        )
                    }
                }
            }
        }
    }
}

private const val PLUS_MILLIS = 280
private val PLUS_SHEET_RADIUS = 28.dp

/** The + becomes an ×. */
private const val PLUS_TURN_DEGREES = 45f

/** The reply the next send will quote, sitting directly above the field. */
@Composable
private fun ReplyTargetChip(target: ReplyTarget, onDismiss: () -> Unit) {
    val isJa = LocalAppStrings.current.isJa
    val previewSource = target.rawText.ifBlank { target.snippet }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reply-target-chip")
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isJa) "返信" else "Reply",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = markdownPreviewText(previewSource),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = if (isJa) "返信をやめる" else "Cancel reply",
            tint = secondaryTint,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss)
                .padding(8.dp)
                .size(18.dp),
        )
    }
}

/** A quiet progress line above the field — `ProgressView` plus a caption on iOS. */
@Composable
private fun ComposerStatusLine(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = secondaryTint, maxLines = 1)
    }
}

/**
 * The glyph beside an action. Decorative: the row's own text is the label, and
 * TalkBack reading the icon too would say everything twice.
 */
@Composable
private fun ChatActionIcon(id: ChatActionId, tint: Color) {
    val modifier = Modifier.size(22.dp)
    when (id) {
        ChatActionId.PHOTOS ->
            Icon(painterResource(R.drawable.ic_photo), null, tint = tint, modifier = modifier)
        ChatActionId.FILES ->
            Icon(painterResource(R.drawable.ic_attach_file), null, tint = tint, modifier = modifier)
        ChatActionId.FIND ->
            Icon(Icons.Filled.Search, null, tint = tint, modifier = modifier)
        ChatActionId.NEW_TASK ->
            Icon(Icons.Filled.Add, null, tint = tint, modifier = modifier)
        ChatActionId.TASKS ->
            Icon(Icons.AutoMirrored.Filled.List, null, tint = tint, modifier = modifier)
        ChatActionId.WATCH_COMPUTER ->
            Icon(painterResource(R.drawable.ic_display), null, tint = tint, modifier = modifier)
        ChatActionId.SETTINGS ->
            Icon(Icons.Filled.Settings, null, tint = tint, modifier = modifier)
        ChatActionId.SHARE_MARKDOWN, ChatActionId.SHARE_JSON ->
            Icon(Icons.Filled.Share, null, tint = tint, modifier = modifier)
        ChatActionId.INTERRUPT ->
            Icon(Icons.Filled.Close, null, tint = tint, modifier = modifier)
    }
}

/** A round + and a pill with the send button inside it. */
@Composable
private fun Composer(
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    name: String,
    isDmRoom: Boolean = false,
    isJa: Boolean = false,
    draftValue: TextFieldValue,
    accessory: ComposerAccessory,
    commands: List<SlashCommand>,
    plusOpen: Boolean,
    dictationListening: Boolean,
    dictationLocked: Boolean,
    dictationError: String?,
    onTogglePlus: () -> Unit,
    onDraftValueChange: (TextFieldValue) -> Unit,
    onToggleDictation: () -> Unit,
    onSend: () -> Unit,
    /** The voice button while the field is empty; null where the chat has no voice. */
    onVoice: (() -> Unit)?,
    onToggleHud: () -> Unit,
    onCloseHud: () -> Unit,
    onSelectCommand: (SlashCommand) -> Unit,
    chips: List<PredictiveChip>,
    onSelectChip: (PredictiveChip) -> Unit,
    attachments: List<PendingMessageAttachment>,
    sending: Boolean,
    preparing: Boolean,
    busy: Boolean,
    engineCanSteer: Boolean,
    queuedSends: List<QueuedSend>,
    steering: Boolean,
    onSteer: (() -> Unit)?,
    onCancelQueued: (QueuedSend) -> Unit,
    onEditQueued: (QueuedSend) -> Unit,
    openingFileName: String?,
    attachmentError: String?,
    onRemoveAttachment: (PendingMessageAttachment) -> Unit,
    onPreviewAttachment: (PendingMessageAttachment) -> Unit = {},
    onDismissError: () -> Unit,
    shiftEnterOnly: Boolean = false,
    /** Stop the running turn. Null where no turn can be stopped: the round
     * action then keeps the send rules instead of becoming an interrupt. */
    onInterrupt: (() -> Unit)? = null,
    replyTarget: ReplyTarget? = null,
    onDismissReply: () -> Unit = {},
    mentionCandidates: List<Bot> = emptyList(),
) {
    val draft = draftValue.text
    val activeMention = remember(draftValue, mentionCandidates) {
        if (mentionCandidates.isEmpty() || !draftValue.selection.collapsed) null
        else MentionRules.activeQuery(draftValue.text, draftValue.selection.start)
    }
    val matchingMentions = remember(activeMention, mentionCandidates) {
        activeMention?.let { MentionRules.filterBots(mentionCandidates, it.query) }.orEmpty()
    }
    // Sendable input takes precedence over busy (steering or queuing on the
    // server); interrupt only shows when empty & busy & stoppable.
    val canSend = AttachmentImportRules.canSend(draft, attachments.size, preparing, sending)
    val interrupt = !canSend && busy && onInterrupt != null
    val inFlight = preparing || sending
    // Held as the state rather than unwrapped with `by`: read inside the layer
    // block, the turn is a new frame, not a new composition of the composer.
    val turn = animateFloatAsState(
        targetValue = if (plusOpen) PLUS_TURN_DEGREES else 0f,
        animationSpec = tween(PLUS_MILLIS),
        label = "plus",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dictationError != null) {
            Text(
                text = dictationError,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        // What is in flight, in the order iOS stacks them: the send or the
        // import, then a file on its way, then whatever went wrong.
        if (inFlight) {
            ComposerStatusLine(
                if (preparing) {
                    if (isJa) "添付ファイルを準備中…" else "Preparing attachments…"
                } else {
                    if (isJa) "送信中…" else "Sending…"
                },
            )
        }
        if (openingFileName != null) {
            ComposerStatusLine(
                if (isJa) "${openingFileName} を開いています…" else "Opening $openingFileName…",
            )
        }
        if (attachmentError != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppColors.status.warningContainer, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = AppColors.status.onWarningContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(text = attachmentError, style = MaterialTheme.typography.bodyMedium, color = AppColors.status.onWarningContainer, modifier = Modifier.weight(1f))
                Text(
                    text = if (isJa) "閉じる" else "Dismiss",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppColors.status.onWarningContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onDismissError)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        // Everything the computer is holding, stacked straight above the chat
        // bar in the order it was sent.
        queuedSends.forEach { queued ->
            QueuedSendRow(
                send = queued,
                onSteer = onSteer,
                steering = steering,
                onEdit = { onEditQueued(queued) },
                onCancel = { onCancelQueued(queued) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEach { attachment ->
                    PendingAttachmentChip(
                        attachment = attachment,
                        enabled = !inFlight,
                        onRemove = { onRemoveAttachment(attachment) },
                        onPreview = if (attachment.kind == PendingMessageAttachment.Kind.IMAGE) {
                            { onPreviewAttachment(attachment) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        if (activeMention != null && matchingMentions.isNotEmpty()) {
            MentionPickerHud(
                bots = matchingMentions,
                onSelect = { selectedBot ->
                    val botName = selectedBot.name.ifBlank { selectedBot.id }
                    onDraftValueChange(MentionRules.insertMention(draftValue, activeMention, botName))
                },
            )
        }
        // One or the other, never both: the HUD is what the composer is doing
        // right now, and a row of send-immediately chips under it would be a
        // second thing to tap by accident.
        when (accessory) {
            ComposerAccessory.HUD -> CommandSkillHud(
                commands = commands,
                draft = draft,
                onSelect = onSelectCommand,
                onClose = onCloseHud,
            )

            ComposerAccessory.CHIPS -> PredictiveChipsRow(chips = chips, onSelect = onSelectChip)

            ComposerAccessory.NONE -> Unit
        }
        replyTarget?.let { target ->
            ReplyTargetChip(target = target, onDismiss = onDismissReply)
        }
        // The reference's composer: one pill with everything inside it — a round
        // + on the raised grey, the field, the mic, and one white round action
        // that is voice while the field is empty and send once there is
        // something to send. Corners stay at half the one-line height as the
        // draft grows, so five lines do not become a giant pill.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .chromeSheet(cornerRadius = COMPOSER_HEIGHT / 2)
                .heightIn(min = COMPOSER_HEIGHT)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            TouchTarget(
                onClick = onTogglePlus,
                modifier = Modifier.focusProperties { canFocus = false },
                size = COMPOSER_HEIGHT,
                contentDescription = if (plusOpen) {
                    if (isJa) "閉じる" else "Close"
                } else {
                    if (isJa) "その他" else "More"
                },
            ) {
                Box(
                    modifier = Modifier
                        .size(COMPOSER_GLYPH_TILE)
                        .background(
                            if (plusOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = if (plusOpen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = turn.value },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp, top = 12.dp, bottom = 12.dp),
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = ComposerPromise.placeholder(
                            name = name,
                            busy = busy,
                            engineCanSteer = engineCanSteer,
                            sending = sending,
                            listening = dictationListening,
                            isDmRoom = isDmRoom,
                            isJa = isJa,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = draftValue,
                    onValueChange = onDraftValueChange,
                    // Partials rebuild from a frozen base; prevent competing
                    // edits without dimming the text.
                    readOnly = dictationLocked,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    // The software keyboard's Return breaks the line, like
                    // Messages; the round action is the one send. A hardware
                    // Return still sends and Shift+Return breaks the line. Some
                    // soft keyboards deliver their Return as a key event too, so
                    // the rule also asks where it came from.
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                        )
                        // Arrow keys move the cursor, never the focus: the +,
                        // mic and round action beside the field stay touchable
                        // (and TalkBack-reachable), but a DPAD Left/Right/Up/
                        // Down must not pull the cursor out of the draft.
                        // Tab still moves on — these only trap directions.
                        .focusProperties {
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            val isReturnKey = event.key == Key.Enter || event.key == Key.NumPadEnter
                            val keyDown = event.type == KeyEventType.KeyDown
                            val shift = event.isShiftPressed
                            val sends = ComposerReturn.sends(
                                isReturnKey = isReturnKey,
                                keyDown = keyDown,
                                shift = shift,
                                fromSoftwareKeyboard =
                                    event.nativeKeyEvent.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD,
                                shiftEnterOnly = shiftEnterOnly,
                            )
                            if (sends) {
                                onSend()
                                return@onPreviewKeyEvent true
                            }
                            if (ComposerReturn.insertsNewline(
                                    isReturnKey = isReturnKey,
                                    keyDown = keyDown,
                                    shift = shift,
                                    shiftEnterOnly = shiftEnterOnly,
                                )
                            ) {
                                val (updatedText, cursor) = ComposerReturn.insertNewline(
                                    text = draftValue.text,
                                    selectionStart = draftValue.selection.start,
                                    selectionEnd = draftValue.selection.end,
                                )
                                onDraftValueChange(
                                    draftValue.copy(
                                        text = updatedText,
                                        selection = TextRange(cursor),
                                    ),
                                )
                                return@onPreviewKeyEvent true
                            }
                            false
                        },
                )
            }

            TouchTarget(
                onClick = onToggleDictation,
                modifier = Modifier.focusProperties { canFocus = false },
                size = COMPOSER_HEIGHT,
                contentDescription = if (dictationListening) {
                    if (isJa) "音声入力を停止" else "Stop dictation"
                } else {
                    if (isJa) "音声入力を開始" else "Start dictation"
                },
            ) {
                Box(
                    modifier = Modifier
                        .size(COMPOSER_GLYPH_TILE)
                        .then(
                            if (dictationListening) {
                                Modifier.background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_mic),
                        contentDescription = null,
                        tint = if (dictationListening) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            // The stop while a turn runs (where it can be stopped); otherwise
            // voice while there is nothing to send (where the chat has a
            // voice), send otherwise. Always the one white circle.
            val voice = !interrupt && !canSend && onVoice != null
            TouchTarget(
                onClick = {
                    when {
                        interrupt -> onInterrupt?.invoke()
                        voice -> onVoice?.invoke()
                        else -> onSend()
                    }
                },
                modifier = Modifier.focusProperties { canFocus = false },
                enabled = interrupt || voice || canSend,
                size = COMPOSER_HEIGHT,
            ) {
                Box(
                    modifier = Modifier
                        .size(COMPOSER_GLYPH_TILE)
                        .background(
                            if (interrupt || voice || canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            },
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (interrupt) {
                        // The stop square, drawn: the core icon set carries
                        // no stop glyph and `-extended` is deliberately
                        // unused, so this one box is the whole icon.
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(2.5.dp))
                                .background(MaterialTheme.colorScheme.onPrimary)
                                .semantics {
                                    contentDescription = if (isJa) "中断" else "Interrupt"
                                },
                        )
                    } else if (voice) {
                        Icon(
                            painter = painterResource(R.drawable.ic_voice_wave),
                            contentDescription = if (isJa) "$name と話す" else "Talk to $name",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isJa) "送信" else "Send",
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The pill is one 48 dp line; the round glyph tiles inside it are 31 dp. */
private val COMPOSER_HEIGHT = 48.dp
private val COMPOSER_GLYPH_TILE = 31.dp
