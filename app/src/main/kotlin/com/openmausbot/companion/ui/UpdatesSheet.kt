package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.InboxView
import com.openmausbot.companion.core.chatSummaries
import com.openmausbot.companion.core.forTask
import kotlinx.coroutines.launch

/**
 * The Updates pill and what it opens — the port of `UpdatesPill`/`MascotStack` in
 * `ios/App/ChatListView.swift:474-550` and of `ios/App/UpdatesSheet.swift`.
 *
 * Needs you first, with the answer right there — the phone exists so that a
 * stopped bot on the laptop can be un-stopped from wherever you are. Then what is
 * working, then what finished while you were not looking.
 */

/** The floating pill: who is doing what right now, at a glance. */
@Composable
internal fun UpdatesBar(updates: List<ChatUpdate>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val first = updates.firstOrNull()
    val stack = remember(updates) { updates.take(UpdatesSummary.MASCOTS).map { it.chat } }
    val isJa = LocalCompanion.current.chatPreferences.language.collectAsState().value ==
        com.openmausbot.companion.storage.AppLanguage.JA
    Row(
        modifier = modifier
            .chromeCapsule()
            .clip(CircleShape)
            .clickable(
                onClickLabel = if (isJa) "更新を開く" else "Open updates",
                role = Role.Button,
                onClick = onOpen,
            )
            .heightIn(min = 52.dp)
            .padding(start = if (first == null) 16.dp else 7.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (first != null) {
            MascotStack(chats = stack)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (first?.kind == UpdateKind.NEEDS_YOU) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = null,
                        tint = Color(MausPalette.argb(first.chat.color)),
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = UpdatesSummary.headline(updates, isJa),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (first == null) secondaryTint else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = UpdatesSummary.subline(updates, isJa),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            imageVector = Icons.Filled.KeyboardArrowUp,
            contentDescription = null,
            tint = secondaryTint,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Up to three mascots overlapping, the way a group of faces reads at a glance. */
@Composable
internal fun MascotStack(chats: List<Chat>, size: Dp = 28.dp, overlap: Dp = 12.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(-overlap)) {
        chats.forEach { chat ->
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(2.dp),
            ) {
                ChatAvatar(chat = chat, size = size, state = MausState.IDLE, animated = false)
            }
        }
    }
}

internal data class MergedInboxItems(
    val items: List<ChatUpdate>,
    val markableIds: Set<String>,
)

internal fun mergeInboxItems(
    forYouItems: List<ChatUpdate>,
    activityItems: List<ChatUpdate>,
    readItems: List<ChatUpdate>,
): MergedInboxItems {
    val seen = mutableSetOf<String>()
    val items = buildList {
        for (item in forYouItems) {
            if (seen.add(item.chat.conversationId)) add(item)
        }
        for (item in activityItems) {
            if (seen.add(item.chat.conversationId)) add(item)
        }
        for (item in readItems) {
            if (seen.add(item.chat.conversationId)) add(item)
        }
    }
    val markableIds = buildSet {
        for (item in forYouItems) add(item.chat.conversationId)
        for (item in activityItems) add(item.chat.conversationId)
    }
    return MergedInboxItems(items = items, markableIds = markableIds)
}

internal data class CollapsedInboxItems(
    val items: List<ChatUpdate>,
    val mergedItemsByPrimary: Map<String, List<ChatUpdate>>,
)

private fun inboxItemPriority(item: ChatUpdate): Int = when {
    item.kind == UpdateKind.NEEDS_YOU && item.card?.isPending == true -> 0
    item.kind == UpdateKind.NEEDS_YOU -> 1
    item.kind == UpdateKind.WORKING -> 2
    else -> 3
}

/**
 * Collapses multiple [Chat.BotChat] rows sharing the same `bot.id` into a single
 * row per bot while leaving [Chat.RoomChat] rows untouched. Winner priority:
 * (1) NEEDS_YOU with pending card > other NEEDS_YOU > WORKING > TO_REVIEW,
 * (2) main thread (`mainThreadIdByBot[botId]`), (3) earlier list order.
 */
internal fun collapseInboxItemsByBot(
    items: List<ChatUpdate>,
    mainThreadIdByBot: Map<String, String>,
): CollapsedInboxItems {
    val botCandidates = mutableMapOf<String, MutableList<ChatUpdate>>()
    val slots = mutableListOf<Any>()
    for (item in items) {
        val bc = item.chat as? Chat.BotChat
        if (bc == null) {
            slots += item
        } else {
            val existing = botCandidates[bc.bot.id]
            if (existing == null) {
                botCandidates[bc.bot.id] = mutableListOf(item)
                slots += bc.bot.id
            } else {
                existing += item
            }
        }
    }

    val mergedByPrimary = mutableMapOf<String, List<ChatUpdate>>()
    val collapsedItems = slots.map { slot ->
        if (slot is ChatUpdate) {
            slot
        } else {
            val botId = slot as String
            val candidates = botCandidates.getValue(botId)
            val mainThreadId = mainThreadIdByBot[botId]
            val winner = candidates.withIndex().minWith(
                compareBy<IndexedValue<ChatUpdate>>(
                    { inboxItemPriority(it.value) },
                    {
                        if (mainThreadId != null && it.value.chat.threadId == mainThreadId) 0 else 1
                    },
                    { it.index },
                ),
            ).value
            mergedByPrimary[winner.chat.conversationId] = candidates.toList()
            winner
        }
    }
    return CollapsedInboxItems(
        items = collapsedItems,
        mergedItemsByPrimary = mergedByPrimary,
    )
}

/** Unified Inbox sheet combining needs-you, activity, and read items in priority order. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdatesSheet(onOpen: (Chat) -> Unit, onDismiss: () -> Unit) {
    val environment = LocalCompanion.current
    val session = environment.session
    val state by session.state.collectAsState()
    val activityDetail by environment.chatPreferences.activityDetail.collectAsState()
    val language by environment.chatPreferences.language.collectAsState()
    val isJa = language == com.openmausbot.companion.storage.AppLanguage.JA
    val strings = LocalAppStrings.current
    var inboxView by remember { mutableStateOf<InboxView?>(null) }
    var loadingInbox by remember { mutableStateOf(true) }
    var markedReadIds by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        loadingInbox = true
        inboxView = session.fetchInbox()
        loadingInbox = false
    }

    fun resolveChatForRow(row: com.openmausbot.companion.core.InboxRow): Chat? =
        row.botId?.let { bid ->
            val bot = state.bots.firstOrNull { it.id == bid } ?: return@let null
            val tid = row.threadId
            Chat.BotChat(if (tid != null) bot.forTask(tid) ?: bot else bot)
        } ?: row.threadId?.let { tid ->
            state.bots.firstOrNull { b -> b.threadId == tid || b.tasks.orEmpty().any { it.threadId == tid } }
                ?.let { b -> Chat.BotChat(b.forTask(tid) ?: b) }
                ?: state.rooms.firstOrNull { it.threadId == tid }?.let { Chat.RoomChat(it) }
        }

    val updates = remember(state, isJa) { state.updates(state.pendingApprovals, isJa) }
    val summaries = remember(state, activityDetail, isJa) { state.chatSummaries(activityDetail, isJa) }
    val rowIdByConv = remember(inboxView, state.bots, state.rooms) {
        inboxView?.rows.orEmpty().mapNotNull { row ->
            val chat = resolveChatForRow(row) ?: return@mapNotNull null
            chat.conversationId to row.id
        }.toMap()
    }

    // Tab 0: あなた宛て (For you) — approvals, questions, waiting-on-you, mentions/direct messages
    val forYouItems = remember(updates, inboxView, state.bots, state.rooms, markedReadIds, isJa) {
        val localNeedsYou = updates.filter {
            it.kind == UpdateKind.NEEDS_YOU && it.chat.conversationId !in markedReadIds
        }
        val seen = localNeedsYou.map { it.chat.conversationId }.toMutableSet()
        val serverForYou = inboxView?.rows.orEmpty()
            .filter { row ->
                row.done != true &&
                    (row.tab == "needs-you" || (row.tab == "info" && row.kind != "result"))
            }
            .sortedByDescending { it.at }
            .mapNotNull { row ->
                val chat = resolveChatForRow(row) ?: return@mapNotNull null
                if (chat.conversationId in markedReadIds || !seen.add(chat.conversationId)) return@mapNotNull null
                ChatUpdate(
                    chat = chat,
                    kind = UpdateKind.NEEDS_YOU,
                    line = row.text?.takeIf { it.isNotBlank() }
                        ?: row.title?.takeIf { it.isNotBlank() }
                        ?: if (isJa) "あなた宛て" else "For you",
                )
            }
        localNeedsYou + serverForYou
    }

    val forYouIds = remember(forYouItems) { forYouItems.map { it.chat.conversationId }.toSet() }

    // Tab 1: アクティビティ (Activity) — working threads, unread replies/results
    val activityItems = remember(updates, inboxView, state.bots, state.rooms, forYouIds, markedReadIds, isJa) {
        val localActivity = updates.filter {
            it.chat.conversationId !in forYouIds &&
                it.chat.conversationId !in markedReadIds &&
                (it.kind == UpdateKind.WORKING || it.kind == UpdateKind.TO_REVIEW || it.chat.busy || it.chat.unread)
        }
        val seen = localActivity.map { it.chat.conversationId }.toMutableSet()
        val serverActivity = inboxView?.rows.orEmpty()
            .filter { row -> row.done != true && row.tab == "info" && row.kind == "result" }
            .sortedByDescending { it.at }
            .mapNotNull { row ->
                val chat = resolveChatForRow(row) ?: return@mapNotNull null
                if (chat.conversationId in forYouIds || chat.conversationId in markedReadIds || !seen.add(chat.conversationId)) {
                    return@mapNotNull null
                }
                ChatUpdate(
                    chat = chat,
                    kind = UpdateKind.TO_REVIEW,
                    line = row.text?.takeIf { it.isNotBlank() }
                        ?: row.title?.takeIf { it.isNotBlank() }
                        ?: if (isJa) "アクティビティ" else "Activity",
                )
            }
        localActivity + serverActivity
    }

    // Tab 2: 既読 (Read) — done inbox rows, items marked read, and settled non-busy chats
    val readItems = remember(updates, summaries, inboxView, state.bots, state.rooms, markedReadIds, isJa) {
        val readLabel = if (isJa) "既読" else "Read"
        val seenIds = mutableSetOf<String>()
        val fromServerDone = inboxView?.rows.orEmpty()
            .filter { it.done == true || it.tab == "done" }
            .sortedByDescending { it.at }
            .mapNotNull { row ->
                val chat = resolveChatForRow(row) ?: return@mapNotNull null
                if (!seenIds.add(chat.conversationId)) return@mapNotNull null
                ChatUpdate(
                    chat = chat,
                    kind = UpdateKind.TO_REVIEW,
                    line = row.text?.takeIf { it.isNotBlank() }
                        ?: row.title?.takeIf { it.isNotBlank() }
                        ?: readLabel,
                )
            }
        val fromMarked = updates
            .filter { it.chat.conversationId in markedReadIds && seenIds.add(it.chat.conversationId) }
            .map { it.copy(kind = UpdateKind.TO_REVIEW) }
        val settledSummaries = summaries
            .filter { !it.chat.busy && (!it.chat.unread || it.chat.conversationId in markedReadIds) && seenIds.add(it.chat.conversationId) }
            .sortedByDescending { summary ->
                if (summary.lastActivity > 0) summary.lastActivity
                else when (val c = summary.chat) {
                    is Chat.BotChat -> c.bot.tasks.orEmpty()
                        .firstOrNull { it.threadId == c.threadId }
                        ?.let { it.updatedAt ?: it.createdAt }
                        ?: c.bot.createdAt
                    is Chat.RoomChat -> c.room.createdAt
                }
            }
            .map { summary ->
                ChatUpdate(
                    chat = summary.chat,
                    kind = UpdateKind.TO_REVIEW,
                    line = summary.preview.ifBlank { readLabel },
                )
            }
        fromServerDone + fromMarked + settledSummaries
    }

    val merged = remember(forYouItems, activityItems, readItems) {
        mergeInboxItems(forYouItems, activityItems, readItems)
    }
    val mainThreadIdByBot = remember(state.bots) {
        state.bots.associate { it.id to it.threadId }
    }
    val collapsed = remember(merged, mainThreadIdByBot) {
        collapseInboxItemsByBot(merged.items, mainThreadIdByBot)
    }
    val allItems = collapsed.items
    val markableIds = merged.markableIds
    val collapsedByPrimary = collapsed.mergedItemsByPrimary
    val faces = remember(state, allItems) {
        allItems.associate { it.id to MausState.forChat(it.chat, state) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isJa) "受信ボックス" else "Inbox",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (loadingInbox) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.heightIn(min = 220.dp, max = 520.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            ) {
                if (allItems.isEmpty()) {
                    item(key = "empty-inbox") {
                        EmptyState(
                            title = if (isJa) "受信ボックス" else "Inbox",
                            description = strings.nothingNeedsYouLabel,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                } else {
                    items(allItems, key = { it.chat.conversationId }) { update ->
                        val liveBot = (update.chat as? Chat.BotChat)?.let { state.bot(it.bot.id) ?: it.bot }
                        val liveRoom = (update.chat as? Chat.RoomChat)?.let { roomChat ->
                            state.rooms.firstOrNull { it.id == roomChat.room.id } ?: roomChat.room
                        }
                        val liveWorking = update.kind == UpdateKind.WORKING ||
                            update.chat.busy ||
                            (liveRoom != null && liveRoom.busyBotId != null) ||
                            (liveBot != null && (
                                liveBot.busy == true ||
                                    liveBot.tasks.orEmpty().any {
                                        it.busy == true || it.activity == "working" || it.activity == "running"
                                    }
                                ))
                        val roomBusyBot = liveRoom?.busyBotId?.let { bid -> state.bot(bid) }
                        val waitingOnTeammate = (liveBot != null && (
                            liveBot.waitingOnTeammate == true ||
                                liveBot.waitingForTeammates == true ||
                                liveBot.tasks.orEmpty().any {
                                    it.waitingOnTeammate == true || it.waitingForTeammates == true
                                }
                            )) || (roomBusyBot != null && (
                            roomBusyBot.waitingOnTeammate == true || roomBusyBot.waitingForTeammates == true
                            ))
                        val runtimeStatus = state.threadStatuses[update.chat.threadId]
                            ?: liveBot?.tasks.orEmpty()
                                .firstOrNull {
                                    it.busy == true || it.activity == "working" || it.activity == "running"
                                }
                                ?.let { state.threadStatuses[it.threadId] }
                        val workingActivityLine = remember(
                            liveWorking,
                            liveBot?.activity,
                            roomBusyBot?.activity,
                            waitingOnTeammate,
                            runtimeStatus,
                            isJa,
                        ) {
                            if (liveWorking) {
                                WorkingSteps.formatLiveActivity(
                                    activity = liveBot?.activity ?: roomBusyBot?.activity,
                                    waitingOnTeammate = waitingOnTeammate,
                                    runtimeStatus = runtimeStatus,
                                    phraseIndex = 0,
                                    isJa = isJa,
                                )
                            } else {
                                null
                            }
                        }
                        val threadLabelResult = remember(liveBot, state.queuedThreadIds, isJa) {
                            if (liveBot != null) {
                                val extracted = HomeThreadLabels.extract(
                                    bot = liveBot,
                                    expanded = false,
                                    queuedThreadIds = state.queuedThreadIds,
                                    isJa = isJa,
                                )
                                val filtered = extracted.running
                                    .filter {
                                        it.status == HomeThreadStatus.WORKING ||
                                            it.status == HomeThreadStatus.WAITING ||
                                            it.status == HomeThreadStatus.TEAMMATE ||
                                            it.status == HomeThreadStatus.QUEUED
                                    }
                                    .filterNot {
                                        it.task.threadId == liveBot.threadId &&
                                            (it.title == "メイン" || it.title == "Main")
                                    }
                                filtered to (if (filtered.isNotEmpty()) extracted.runningMore else 0)
                            } else {
                                emptyList<HomeThreadLabel>() to 0
                            }
                        }
                        val collapsedItems = collapsedByPrimary[update.chat.conversationId] ?: listOf(update)
                        val markableCollapsed = collapsedItems.filter { it.chat.conversationId in markableIds }
                        val canMarkRead = markableCollapsed.isNotEmpty() &&
                            update.card?.isPending != true
                        UpdateRow(
                            update = update,
                            face = faces[update.id] ?: MausState.IDLE,
                            isJa = isJa,
                            isWorking = liveWorking,
                            waitingOnTeammate = waitingOnTeammate,
                            workingActivityLine = workingActivityLine,
                            threadLabels = threadLabelResult.first,
                            runningMore = threadLabelResult.second,
                            onOpen = { onOpen(update.chat) },
                            onOpenTask = { task ->
                                if (liveBot != null) {
                                    onOpen(Chat.BotChat(liveBot.forTask(task.threadId) ?: liveBot))
                                } else {
                                    onOpen(update.chat)
                                }
                            },
                            onMarkRead = if (canMarkRead) {
                                {
                                    val convIds = markableCollapsed.map { it.chat.conversationId }.toSet()
                                    markedReadIds = markedReadIds + convIds
                                    scope.launch {
                                        markableCollapsed.forEach { collapsedItem ->
                                            session.markRead(collapsedItem.chat)
                                            rowIdByConv[collapsedItem.chat.conversationId]?.let { rid ->
                                                session.markInboxDone(rid)?.let { updated -> inboxView = updated }
                                            }
                                        }
                                    }
                                }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateRow(
    update: ChatUpdate,
    face: MausState,
    isJa: Boolean,
    isWorking: Boolean,
    waitingOnTeammate: Boolean,
    workingActivityLine: String?,
    threadLabels: List<HomeThreadLabel>,
    runningMore: Int,
    onOpen: () -> Unit,
    onOpenTask: (BotTask) -> Unit,
    onMarkRead: (() -> Unit)? = null,
) {
    val session = LocalCompanion.current.session
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var answering by remember(update.id) { mutableStateOf(false) }
    val card = update.card

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = 10.dp,
                    bottom = if (threadLabels.isNotEmpty()) 4.dp else 10.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.size(40.dp)) {
                ChatAvatar(
                    chat = update.chat,
                    size = 40.dp,
                    state = face,
                    animated = face != MausState.IDLE,
                )
                if (waitingOnTeammate) {
                    BotStatusBadge(
                        status = BotVisualStatus.TEAMMATE,
                        size = 12.dp,
                        ringColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 1.dp, y = (-1).dp)
                            .testTag("teammate-wait-dot"),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(update.chat.name, style = MaterialTheme.typography.titleSmall)
                if (isWorking && !workingActivityLine.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BotStatusBadge(
                            status = BotVisualStatus.WORKING,
                            size = 8.dp,
                            modifier = Modifier.testTag("inbox-working-dot"),
                        )
                        Text(
                            text = workingActivityLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppColors.status.success,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = update.line.ifEmpty { " " },
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                        maxLines = if (update.kind == UpdateKind.NEEDS_YOU) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (update.kind == UpdateKind.NEEDS_YOU && card != null && card.isPending) {
                    val isQuestionCard = update.message?.let(QuestionCardRules::drawsQuestionCard) == true ||
                        card.questions.isNotEmpty()
                    if (card.skillRequest != null) {
                        Text(
                            if (isJa) "チャットを開いて SKILL.md を確認" else "Open the chat to review SKILL.md",
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryTint,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else if (isQuestionCard) {
                        Text(
                            if (isJa) "チャットを開いて回答" else "Open chat to answer",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else {
                        // The answers are the card's own options, exactly as the chat
                        // screen draws them — never a choice invented here.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            card.options.forEach { option ->
                                val refusal = ApprovalChoices.emphasis(option) == OptionEmphasis.SECONDARY
                                Button(
                                    onClick = {
                                        haptics.play(TactileAction.CHOOSE_APPROVAL)
                                        answering = true
                                        scope.launch {
                                            ApprovalAnswers.choose(
                                                session = session,
                                                chat = update.chat,
                                                card = card,
                                                choice = option,
                                                messageId = update.message?.id,
                                            )
                                            answering = false
                                        }
                                    },
                                    enabled = !answering,
                                    colors = if (refusal) {
                                        ButtonDefaults.filledTonalButtonColors()
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                ) {
                                    Text(option, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                if (onMarkRead != null) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onMarkRead)
                            .heightIn(min = 28.dp)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = if (isJa) "既読にする" else "Mark read",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            when {
                isWorking -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .size(16.dp)
                        .testTag("inbox-working-indicator"),
                    strokeWidth = 2.dp,
                    color = AppColors.status.success,
                )
                update.kind == UpdateKind.NEEDS_YOU -> Unit
                else -> Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 10.dp),
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(Color(MausPalette.argb(update.chat.color)), CircleShape),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = secondaryTint.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (threadLabels.isNotEmpty()) {
            HomeThreadLabelRows(
                labels = threadLabels,
                runningMore = runningMore,
                activeMore = 0,
                isJa = isJa,
                indentStart = 72.dp,
                onOpenTask = onOpenTask,
            )
        }
    }
}
