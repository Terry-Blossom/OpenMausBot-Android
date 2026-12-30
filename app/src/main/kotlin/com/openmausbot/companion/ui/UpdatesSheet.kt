package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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

internal enum class InboxSection { NEEDS_YOU, WORKING, RECENT }

internal fun classifyInboxSection(
    update: ChatUpdate,
    liveWorking: Boolean,
): InboxSection {
    val chatActivity = (update.chat as? Chat.BotChat)?.bot?.activity
    return when {
        update.card?.isPending == true || chatActivity == "waiting-on-you" -> InboxSection.NEEDS_YOU
        liveWorking -> InboxSection.WORKING
        update.kind == UpdateKind.NEEDS_YOU -> InboxSection.NEEDS_YOU
        else -> InboxSection.RECENT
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

private data class InboxRowModel(
    val update: ChatUpdate,
    val section: InboxSection,
    val liveBot: Bot?,
    val liveWorking: Boolean,
    val waitingOnTeammate: Boolean,
    val workingActivityLine: String?,
    val threadLabels: List<HomeThreadLabel>,
    val runningMore: Int,
)

/** Unified Inbox sheet grouping items into Needs you, Working, and Recent sections. */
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
    var inboxLoadError by remember { mutableStateOf(false) }
    var inboxReloadNonce by remember { mutableStateOf(0) }

    LaunchedEffect(inboxReloadNonce) {
        loadingInbox = true
        inboxLoadError = false
        val fetched = session.fetchInbox()
        if (fetched != null) {
            inboxView = fetched
        } else {
            inboxLoadError = true
        }
        loadingInbox = false
    }

    fun resolveChatForRow(row: com.openmausbot.companion.core.InboxRow): Chat? =
        row.botId?.let { bid ->
            val bot = state.bots.firstOrNull { it.id == bid && it.hidden != true } ?: return@let null
            val tid = row.threadId
            Chat.BotChat(if (tid != null) bot.forTask(tid) ?: bot else bot)
        } ?: row.threadId?.let { tid ->
            state.bots.firstOrNull { b ->
                b.hidden != true && (b.threadId == tid || b.tasks.orEmpty().any { it.threadId == tid })
            }
                ?.let { b -> Chat.BotChat(b.forTask(tid) ?: b) }
                ?: state.rooms.firstOrNull { it.threadId == tid }?.let { Chat.RoomChat(it) }
        }

    val updates = remember(state, isJa) { state.updates(state.pendingApprovals, isJa) }
    val summaries = remember(state, activityDetail, isJa) { state.chatSummaries(activityDetail, isJa) }

    val forYouItems = remember(updates, inboxView, state.bots, state.rooms, isJa) {
        val localNeedsYou = updates.filter { it.kind == UpdateKind.NEEDS_YOU }
        val seen = localNeedsYou.map { it.chat.conversationId }.toMutableSet()
        val serverForYou = inboxView?.rows.orEmpty()
            .filter { row ->
                row.done != true &&
                    (row.tab == "needs-you" || (row.tab == "info" && row.kind != "result"))
            }
            .sortedByDescending { it.at }
            .mapNotNull { row ->
                val chat = resolveChatForRow(row) ?: return@mapNotNull null
                if (!seen.add(chat.conversationId)) return@mapNotNull null
                ChatUpdate(
                    chat = chat,
                    kind = UpdateKind.NEEDS_YOU,
                    line = row.text?.takeIf { it.isNotBlank() }
                        ?: row.title?.takeIf { it.isNotBlank() }
                        ?: if (isJa) "要確認" else "Needs you",
                )
            }
        localNeedsYou + serverForYou
    }

    val forYouIds = remember(forYouItems) { forYouItems.map { it.chat.conversationId }.toSet() }

    val activityItems = remember(updates, inboxView, state.bots, state.rooms, forYouIds, isJa) {
        val localActivity = updates.filter {
            it.chat.conversationId !in forYouIds &&
                (it.kind == UpdateKind.WORKING || it.kind == UpdateKind.TO_REVIEW || it.chat.busy || it.chat.unread)
        }
        val seen = localActivity.map { it.chat.conversationId }.toMutableSet()
        val serverActivity = inboxView?.rows.orEmpty()
            .filter { row -> row.done != true && row.tab == "info" && row.kind == "result" }
            .sortedByDescending { it.at }
            .mapNotNull { row ->
                val chat = resolveChatForRow(row) ?: return@mapNotNull null
                if (chat.conversationId in forYouIds || !seen.add(chat.conversationId)) {
                    return@mapNotNull null
                }
                ChatUpdate(
                    chat = chat,
                    kind = UpdateKind.TO_REVIEW,
                    line = row.text?.takeIf { it.isNotBlank() }
                        ?: row.title?.takeIf { it.isNotBlank() }
                        ?: if (isJa) "最近の更新" else "Recent",
                )
            }
        localActivity + serverActivity
    }

    val readItems = remember(summaries, inboxView, state.bots, state.rooms, isJa) {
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
                        ?: "",
                )
            }
        val settledSummaries = summaries
            .filter {
                !it.chat.busy &&
                    !it.chat.unread &&
                    !(it.preview.isBlank() && !it.chat.unread) &&
                    seenIds.add(it.chat.conversationId)
            }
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
                    line = summary.preview,
                )
            }
        fromServerDone + settledSummaries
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
    val faces = remember(state, allItems) {
        allItems.associate { it.id to MausState.forChat(it.chat, state) }
    }
    val rowModels = remember(allItems, state, isJa) {
        allItems.map { update ->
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
            val workingActivityLine = if (liveWorking) {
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
            val threadLabelResult = if (liveBot != null) {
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
            InboxRowModel(
                update = update,
                section = classifyInboxSection(update, liveWorking),
                liveBot = liveBot,
                liveWorking = liveWorking,
                waitingOnTeammate = waitingOnTeammate,
                workingActivityLine = workingActivityLine,
                threadLabels = threadLabelResult.first,
                runningMore = threadLabelResult.second,
            )
        }
    }
    val sections = remember(rowModels) {
        listOf(InboxSection.NEEDS_YOU, InboxSection.WORKING, InboxSection.RECENT)
            .mapNotNull { section ->
                val entries = rowModels.filter { it.section == section }
                if (entries.isEmpty()) null else section to entries
            }
    }
    val activeCount = remember(rowModels) {
        rowModels.count { it.section == InboxSection.NEEDS_YOU || it.section == InboxSection.WORKING }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isJa) "受信ボックス" else "Inbox",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeCount > 0) {
                        Text(
                            text = if (isJa) "${activeCount} 件稼働中" else "$activeCount active",
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryTint,
                        )
                    }
                    if (loadingInbox) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            LazyColumn(
                modifier = Modifier.heightIn(min = 220.dp, max = 640.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                if (inboxLoadError && !loadingInbox) {
                    item(key = "inbox-load-error") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isJa) "最新の受信ボックスを読み込めませんでした" else "Couldn't refresh inbox",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { inboxReloadNonce += 1 }) {
                                Text(if (isJa) "再試行" else "Retry")
                            }
                        }
                    }
                }
                if (sections.isEmpty()) {
                    item(key = "empty-inbox") {
                        EmptyState(
                            title = if (isJa) "受信ボックス" else "Inbox",
                            description = strings.nothingNeedsYouLabel,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                } else {
                    sections.forEachIndexed { sectionIndex, (section, entries) ->
                        item(key = "section-header-${section.name}") {
                            InboxSectionHeader(
                                section = section,
                                count = entries.size,
                                isJa = isJa,
                                topPadding = if (sectionIndex == 0) 12.dp else 16.dp,
                            )
                        }
                        item(key = "section-card-${section.name}") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    entries.forEachIndexed { rowIndex, entry ->
                                        UpdateRow(
                                            update = entry.update,
                                            section = entry.section,
                                            face = faces[entry.update.id] ?: MausState.IDLE,
                                            isJa = isJa,
                                            isWorking = entry.liveWorking,
                                            waitingOnTeammate = entry.waitingOnTeammate,
                                            workingActivityLine = entry.workingActivityLine,
                                            threadLabels = entry.threadLabels,
                                            runningMore = entry.runningMore,
                                            onOpen = { onOpen(entry.update.chat) },
                                            onOpenTask = { task ->
                                                val liveBot = entry.liveBot
                                                if (liveBot != null) {
                                                    onOpen(Chat.BotChat(liveBot.forTask(task.threadId) ?: liveBot))
                                                } else {
                                                    onOpen(entry.update.chat)
                                                }
                                            },
                                        )
                                        if (rowIndex < entries.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 66.dp),
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxSectionHeader(
    section: InboxSection,
    count: Int,
    isJa: Boolean,
    topPadding: Dp,
) {
    val dotColor: Color? = when (section) {
        InboxSection.NEEDS_YOU -> AppColors.status.warning
        InboxSection.WORKING -> AppColors.status.success
        InboxSection.RECENT -> null
    }
    val textColor = when (section) {
        InboxSection.NEEDS_YOU -> AppColors.status.warning
        InboxSection.WORKING -> AppColors.status.success
        InboxSection.RECENT -> secondaryTint
    }
    val title = when (section) {
        InboxSection.NEEDS_YOU -> if (isJa) "要確認 ($count)" else "Needs you ($count)"
        InboxSection.WORKING -> if (isJa) "作業中 ($count)" else "Working ($count)"
        InboxSection.RECENT -> if (isJa) "最近の更新 ($count)" else "Recent ($count)"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateRow(
    update: ChatUpdate,
    section: InboxSection,
    face: MausState,
    isJa: Boolean,
    isWorking: Boolean,
    waitingOnTeammate: Boolean,
    workingActivityLine: String?,
    threadLabels: List<HomeThreadLabel>,
    runningMore: Int,
    onOpen: () -> Unit,
    onOpenTask: (BotTask) -> Unit,
) {
    val session = LocalCompanion.current.session
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var answering by remember(update.id) { mutableStateOf(false) }
    var answerError by remember(update.id) { mutableStateOf<String?>(null) }
    val card = update.card
    val hasExtraContent = threadLabels.isNotEmpty() || (section == InboxSection.NEEDS_YOU && card?.isPending == true)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (threadLabels.isNotEmpty()) 4.dp else 12.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (hasExtraContent) Alignment.Top else Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(38.dp)) {
                ChatAvatar(
                    chat = update.chat,
                    size = 38.dp,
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
                Text(
                    text = update.chat.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val showWorkingLine = section != InboxSection.NEEDS_YOU && isWorking && !workingActivityLine.isNullOrBlank()
                val subtitleText: String? = when {
                    showWorkingLine -> workingActivityLine
                    update.line.isNotBlank() -> update.line
                    update.chat.unread -> if (isJa) "未読のメッセージ" else "Unread message"
                    else -> null
                }
                if (subtitleText != null) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (showWorkingLine) AppColors.status.success else secondaryTint,
                        maxLines = if (section == InboxSection.NEEDS_YOU && !showWorkingLine) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (section == InboxSection.NEEDS_YOU && card != null && card.isPending) {
                    val isQuestionCard = update.message?.let(QuestionCardRules::drawsQuestionCard) == true ||
                        card.questions.isNotEmpty()
                    if (card.skillRequest != null) {
                        Text(
                            if (isJa) "チャットを開いて SKILL.md を確認" else "Open the chat to review SKILL.md",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else if (isQuestionCard) {
                        Text(
                            if (isJa) "チャットを開いて回答" else "Open chat to answer",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else {
                        // The answers are the card's own options, exactly as the chat
                        // screen draws them — never a choice invented here.
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            card.options.forEach { option ->
                                val refusal = ApprovalChoices.emphasis(option) == OptionEmphasis.SECONDARY
                                Button(
                                    onClick = {
                                        haptics.play(TactileAction.CHOOSE_APPROVAL)
                                        answering = true
                                        answerError = null
                                        scope.launch {
                                            val errorBefore = session.actionError
                                            val outcome = runCatching {
                                                if (session.connection.value == null) {
                                                    throw IllegalStateException(
                                                        if (isJa) "コンピューターがオフラインです。" else "This computer is offline.",
                                                    )
                                                }
                                                ApprovalAnswers.choose(
                                                    session = session,
                                                    chat = update.chat,
                                                    card = card,
                                                    choice = option,
                                                    messageId = update.message?.id,
                                                )
                                            }
                                            val sessionErr = session.actionError?.takeIf { it != errorBefore }
                                            val failureMsg = outcome.exceptionOrNull()?.message ?: sessionErr
                                            if (failureMsg != null) {
                                                answerError = failureMsg
                                                if (sessionErr != null) session.actionError = null
                                            }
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
                        answerError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .padding(top = if (hasExtraContent) 8.dp else 0.dp)
                    .width(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    section != InboxSection.NEEDS_YOU && isWorking -> CircularProgressIndicator(
                        modifier = Modifier
                            .size(14.dp)
                            .testTag("inbox-working-indicator"),
                        strokeWidth = 1.75.dp,
                        color = AppColors.status.success,
                    )
                    section == InboxSection.NEEDS_YOU && card?.isPending == true -> Unit
                    section == InboxSection.NEEDS_YOU -> Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = secondaryTint.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp),
                    )
                    update.chat.unread -> Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                            .testTag("inbox-unread-dot"),
                    )
                    else -> Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = secondaryTint.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp),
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
                indentStart = 58.dp,
                indentEnd = 12.dp,
                onOpenTask = onOpenTask,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}
