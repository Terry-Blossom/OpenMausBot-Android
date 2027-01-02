package com.openmausbot.companion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.BotThreadGroup
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.ChatTarget
import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.forTask
import com.openmausbot.companion.core.isArchived
import com.openmausbot.companion.core.isClosed
import com.openmausbot.companion.core.isSnoozed
import com.openmausbot.companion.core.isWaitingOnTeammate
import com.openmausbot.companion.core.isWorking
import com.openmausbot.companion.core.target
import kotlinx.coroutines.launch

private const val THREAD_TAB_OPEN = 0
private const val THREAD_TAB_COMPLETED = 1

/**
 * Lightweight outlined folder glyph so section headers avoid emoji and do not
 * pull `material-icons-extended` into the app.
 */
private val FolderOutlineIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "FolderOutline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(4f, 20f)
            horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(8f)
            curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f)
            horizontalLineTo(12f)
            lineTo(10f, 4f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineTo(18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
            close()
        }
    }.build()
}

/**
 * Separate contexts for an agent or channel — the port of
 * `ios/App/TaskManagerView.swift`.
 *
 * A bottom sheet rather than a full screen, because tasks are conversation
 * navigation, not host configuration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskSheet(
    chat: Chat,
    onDismiss: () -> Unit,
    onSelectTask: (ChatTarget) -> Unit,
    onDeletedCurrent: () -> Unit = {},
    nowMillis: () -> Long = System::currentTimeMillis,
    onOpenProfile: (() -> Unit)? = null,
    allowSelectCurrent: Boolean = false,
) {
    val session = LocalCompanion.current.session
    val scope = rememberCoroutineScope()
    val state by session.state.collectAsState()
    val strings = LocalAppStrings.current
    val isJa = strings.isJa

    // The live record, so busy and the task list stay current as frames land.
    val current = remember(state, chat) {
        when (chat) {
            is Chat.BotChat -> state.bots.firstOrNull { it.id == chat.id }?.let {
                Chat.BotChat(it.forTask(chat.threadId) ?: it)
            }
            is Chat.RoomChat -> state.rooms.firstOrNull { it.id == chat.id }?.let(Chat::RoomChat)
        }
    }
    if (current == null) {
        // Deleted while the sheet was open.
        LaunchedEffect(chat.id) { onDismiss() }
        return
    }

    var renaming by remember { mutableStateOf<BotTask?>(null) }
    var title by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<BotTask?>(null) }
    // The thread, not the snapshot the bell was tapped on: resolved live
    // below, so a task that started working over SSE still gates the dialog.
    var pendingSnooze by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedTab by rememberSaveable(chat.id) { mutableStateOf(THREAD_TAB_OPEN) }

    fun failed() {
        error = session.actionError ?: if (isJa) {
            "このスレッドを更新できませんでした。もう一度お試しください。"
        } else {
            "Couldn't update this thread. Try again."
        }
        session.actionError = null
    }

    val createNewThread: () -> Unit = {
        saving = true
        error = null
        scope.launch {
            val created = createTask(session, current, null)
            saving = false
            if (created == null) failed() else {
                onSelectTask(created.target)
                onDismiss()
            }
        }
    }

    val split = when (current) {
        is Chat.BotChat -> TaskRules.splitBotThreads(current.bot, state.queuedThreadIds)
        is Chat.RoomChat -> TaskRules.SplitThreads(
            openGroups = listOf(BotThreadGroup(null, TaskRules.tasks(current))),
            completedTasks = emptyList(),
        )
    }
    val groups = split.openGroups
    val completedTasks = split.completedTasks
    val openCount = groups.sumOf { it.tasks.size }
    val workingGroups = groups.mapNotNull { group ->
        group.copy(tasks = group.tasks.filter(TaskRules::isWorking))
            .takeIf { it.tasks.isNotEmpty() }
    }
    val workingCount = workingGroups.sumOf { it.tasks.size }
    val unreadGroups = groups.mapNotNull { group ->
        group.copy(tasks = group.tasks.filter { !TaskRules.isWorking(it) && it.unread == true })
            .takeIf { it.tasks.isNotEmpty() }
    }
    val unreadCount = unreadGroups.sumOf { it.tasks.size }
    val doneGroups = groups.mapNotNull { group ->
        group.copy(tasks = group.tasks.filter { !TaskRules.isWorking(it) && it.unread != true })
            .takeIf { it.tasks.isNotEmpty() }
    }
    val doneCount = doneGroups.sumOf { it.tasks.size }

    LaunchedEffect(completedTasks.isEmpty()) {
        if (completedTasks.isEmpty()) selectedTab = THREAD_TAB_OPEN
    }
    val activeTab = if (completedTasks.isEmpty()) THREAD_TAB_OPEN else selectedTab

    val pinHandler: (BotTask) -> Unit = { task ->
        saving = true
        error = null
        scope.launch {
            val ok = pinTask(session, task, current, task.pinned != true)
            saving = false
            if (!ok) failed()
        }
    }

    val archiveHandler: (BotTask) -> Unit = { task ->
        saving = true
        error = null
        scope.launch {
            // A null clears the stamp — the server treats it as unarchive.
            val stamped = if (task.isArchived) null else System.currentTimeMillis().toDouble()
            val ok = archiveTask(session, task, current, stamped)
            saving = false
            if (!ok) failed()
        }
    }

    // A timed snooze can end while the sheet is open; the rows and the Stop
    // snoozing offer must notice without waiting for the next snapshot.
    val now = rememberSnoozeNow(groups.flatMap { it.tasks } + completedTasks)

    val dismissGate = remember {
        { value: SheetValue -> value != SheetValue.Hidden || !saving }
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = dismissGate,
    )

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .testTag("task-sheet"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ChatAvatar(chat = current, size = 36.dp, state = MausState.IDLE, animated = false)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = current.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = TaskRules.subtitle(current, isJa),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (workingCount > 0) {
                        Text(
                            text = if (isJa) "$workingCount 件稼働中" else "$workingCount active",
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryTint,
                            maxLines = 1,
                            modifier = Modifier.padding(end = 2.dp),
                        )
                    }
                    IconButton(
                        enabled = !saving && TaskRules.canCreate(current),
                        onClick = createNewThread,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = if (isJa) "新しいスレッド" else "New thread",
                            tint = if (!saving && TaskRules.canCreate(current)) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                secondaryTint.copy(alpha = 0.4f)
                            },
                        )
                    }
                    if (current is Chat.BotChat && onOpenProfile != null) {
                        IconButton(
                            enabled = !saving,
                            onClick = onOpenProfile,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = if (isJa) "プロフィール / ボット設定" else "Profile & settings",
                                tint = if (!saving) secondaryTint else secondaryTint.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            if (completedTasks.isNotEmpty()) {
                TaskSheetTabs(
                    openCount = openCount,
                    completedCount = completedTasks.size,
                    selectedTab = activeTab,
                    isJa = isJa,
                    onSelectTab = { selectedTab = it },
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 460.dp)
                    .testTag("task-sheet-list"),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
            ) {
                if (activeTab == THREAD_TAB_OPEN) {
                    if (openCount == 0) {
                        item(key = "empty-open-threads") {
                            Text(
                                text = if (isJa) "開いているスレッドはありません" else "No open threads",
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryTint,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp),
                            )
                        }
                    } else {
                        val openSections = if (workingCount > 0 || unreadCount > 0) {
                            buildList {
                                if (workingCount > 0) {
                                    add("working" to workingGroups)
                                }
                                if (unreadCount > 0) {
                                    add("unread" to unreadGroups)
                                }
                                if (doneCount > 0) {
                                    add("done" to doneGroups)
                                }
                            }
                        } else {
                            listOf("all" to groups)
                        }
                        openSections.forEachIndexed { sectionIndex, (sectionKey, sectionGroups) ->
                            val hasSectionHeader = sectionKey != "all"
                            if (sectionKey == "working") {
                                item(key = "section-header-working") {
                                    TaskSectionHeader(
                                        sectionKey = sectionKey,
                                        count = workingCount,
                                        isJa = isJa,
                                        topPadding = if (sectionIndex == 0) 12.dp else 16.dp,
                                    )
                                }
                            } else if (sectionKey == "unread") {
                                item(key = "section-header-unread") {
                                    TaskSectionHeader(
                                        sectionKey = sectionKey,
                                        count = unreadCount,
                                        isJa = isJa,
                                        topPadding = if (sectionIndex == 0) 12.dp else 16.dp,
                                    )
                                }
                            } else if (sectionKey == "done") {
                                item(key = "section-header-done") {
                                    TaskSectionHeader(
                                        sectionKey = sectionKey,
                                        count = doneCount,
                                        isJa = isJa,
                                        topPadding = if (sectionIndex == 0) 12.dp else 16.dp,
                                    )
                                }
                            }
                            sectionGroups.forEachIndexed { index, group ->
                                group.project?.let { project ->
                                    item(key = "group-$sectionKey-${group.id}") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    start = 20.dp,
                                                    end = 20.dp,
                                                    top = when {
                                                        index == 0 && !hasSectionHeader -> 12.dp
                                                        index == 0 -> 2.dp
                                                        else -> 12.dp
                                                    },
                                                    bottom = 4.dp,
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = FolderOutlineIcon,
                                                contentDescription = null,
                                                tint = secondaryTint,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = project.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = secondaryTint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                item(key = "task-section-card-$sectionKey-${group.id}") {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = when {
                                                    group.project == null && index == 0 && !hasSectionHeader -> 12.dp
                                                    group.project == null && index > 0 -> 10.dp
                                                    else -> 0.dp
                                                },
                                            )
                                            .testTag("task-section-card-$sectionKey-${group.id}"),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            group.tasks.forEachIndexed { rowIndex, task ->
                                                TaskRow(
                                                    task = task,
                                                    chat = current,
                                                    enabled = !saving,
                                                    now = now,
                                                    queued = task.threadId in state.queuedThreadIds,
                                                    allowSelectCurrent = allowSelectCurrent,
                                                    inCard = true,
                                                    onSwitch = {
                                                        saving = true
                                                        error = null
                                                        scope.launch {
                                                            val selected = switchTask(session, task, current)
                                                            saving = false
                                                            if (selected == null) failed() else {
                                                                onDismiss()
                                                                onSelectTask(selected.target)
                                                            }
                                                        }
                                                    },
                                                    onRename = {
                                                        title = task.title
                                                        error = null
                                                        renaming = task
                                                    },
                                                    onSnooze = if (current is Chat.BotChat) {
                                                        { error = null; pendingSnooze = task.threadId }
                                                    } else {
                                                        null
                                                    },
                                                    onDelete = { error = null; pendingDelete = task },
                                                    onArchive = (current as? Chat.BotChat)?.let { archiveHandler },
                                                    onPin = pinHandler,
                                                )
                                                if (rowIndex < group.tasks.lastIndex) {
                                                    HorizontalDivider(
                                                        modifier = Modifier.padding(horizontal = 16.dp),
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
                } else {
                    item(key = "task-section-card-completed") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                                .testTag("task-section-card-completed"),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                completedTasks.forEachIndexed { rowIndex, task ->
                                    TaskRow(
                                        task = task,
                                        chat = current,
                                        enabled = !saving,
                                        now = now,
                                        queued = task.threadId in state.queuedThreadIds,
                                        showCompletionBadge = true,
                                        allowSelectCurrent = allowSelectCurrent,
                                        inCard = true,
                                        onSwitch = {
                                            saving = true
                                            error = null
                                            scope.launch {
                                                val selected = switchTask(session, task, current)
                                                saving = false
                                                if (selected == null) failed() else {
                                                    onDismiss()
                                                    onSelectTask(selected.target)
                                                }
                                            }
                                        },
                                        onRename = {
                                            title = task.title
                                            error = null
                                            renaming = task
                                        },
                                        onSnooze = null,
                                        onDelete = { error = null; pendingDelete = task },
                                        onArchive = (current as? Chat.BotChat)?.let { archiveHandler },
                                        onPin = pinHandler,
                                    )
                                    if (rowIndex < completedTasks.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "new-thread-row") {
                    val canCreate = !saving && TaskRules.canCreate(current)
                    val rowTint = if (canCreate) secondaryTint else secondaryTint.copy(alpha = 0.4f)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = canCreate, role = Role.Button, onClick = createNewThread)
                                .defaultMinSize(minHeight = MIN_TOUCH_TARGET)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = rowTint,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.newThread,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = rowTint,
                            )
                        }
                    }
                }
            }
        }
    }

    renaming?.let { task ->
        TaskTitleDialog(
            heading = if (isJa) "スレッドの名前を変更" else "Rename thread",
            label = if (isJa) "タイトル" else "Title",
            title = title,
            onTitleChange = { title = it },
            confirmText = if (isJa) "保存" else "Save",
            // An empty rename is allowed: the server labels it the untitled task,
            // and iOS submits the field as typed.
            confirmEnabled = !saving && TaskDialogRules.renameEnabled(current, title),
            error = error,
            onConfirm = {
                val requested = TaskDialogRules.renameTitle(title)
                saving = true
                error = null
                scope.launch {
                    val renamed = renameTask(session, task, current, requested)
                    saving = false
                    if (renamed) renaming = null else failed()
                }
            },
            onCancel = { if (!saving) { renaming = null; error = null } },
        )
    }
    pendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { if (!saving) pendingDelete = null },
            title = { Text(if (isJa) "「${TaskRules.title(task, true)}」を削除しますか？" else "Delete ${TaskRules.title(task)}?") },
            text = {
                Text(
                    error ?: if (isJa) {
                        "この会話は削除されます。生成されたファイルは保持されます。"
                    } else {
                        "This conversation will be deleted. Generated files are kept."
                    },
                )
            },
            confirmButton = {
                TextButton(enabled = !saving && TaskRules.canDelete(task, current), onClick = {
                    if (!TaskRules.canDelete(task, current)) return@TextButton
                    saving = true
                    error = null
                    scope.launch {
                        val updated = deleteTask(session, task, current)
                        saving = false
                        if (updated == null) failed() else {
                            pendingDelete = null
                            if (task.threadId == chat.threadId) {
                                onDismiss()
                                if (chat is Chat.BotChat) onDeletedCurrent() else onSelectTask(updated.target)
                            }
                        }
                    }
                }) { Text(strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { pendingDelete = null; error = null }) { Text(strings.cancel) } },
        )
    }

    pendingSnooze?.let { threadId ->
        // Resolved from the live record, never the tapped snapshot: a task
        // that started working over SSE disables the actions, and one deleted
        // underneath closes the dialog.
        val task = snoozeTarget((current as? Chat.BotChat)?.bot, threadId) ?: return@let
        val working = TaskRules.isWorking(task)
        AlertDialog(
            onDismissRequest = { if (!saving) pendingSnooze = null },
            title = { Text(if (isJa) "「${TaskRules.title(task, true)}」をスヌーズ" else "Snooze ${TaskRules.title(task)}") },
            text = {
                Column {
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    if (working) {
                        Text(if (isJa) "スヌーズする前にこのスレッドを停止してください。" else "Stop this thread before snoozing it.", color = secondaryTint)
                    } else {
                        SnoozeRules.presets.forEach { preset ->
                            TextButton(
                                enabled = !saving,
                                onClick = {
                                    val bot = (current as? Chat.BotChat)?.bot ?: return@TextButton
                                    // Re-resolved at click time — the composition can be a frame
                                    // behind the update that started this thread working, and the
                                    // PATCH has no server-side working check to catch it.
                                    val live = snoozeTarget(bot, threadId) ?: return@TextButton
                                    if (TaskRules.isWorking(live)) return@TextButton
                                    saving = true
                                    error = null
                                    val until = preset.until(nowMillis())
                                    scope.launch {
                                        val snoozed = session.snoozeTask(live, bot, until)
                                        saving = false
                                        if (snoozed) pendingSnooze = null else failed()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(preset.localizedLabel(isJa)) }
                        }
                        if (task.isSnoozed(now)) {
                            TextButton(
                                enabled = !saving,
                                onClick = {
                                    val bot = (current as? Chat.BotChat)?.bot ?: return@TextButton
                                    val live = snoozeTarget(bot, threadId) ?: return@TextButton
                                    if (TaskRules.isWorking(live)) return@TextButton
                                    saving = true
                                    error = null
                                    scope.launch {
                                        val woken = session.snoozeTask(live, bot, null)
                                        saving = false
                                        if (woken) pendingSnooze = null else failed()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(SnoozeRules.stopSnoozing(isJa)) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !saving, onClick = { pendingSnooze = null; error = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

/**
 * The live task behind an open snooze dialog, resolved from the bot's current
 * task list rather than the snapshot the bell was tapped on. A deleted thread
 * resolves to nothing and closes the dialog; a routine run was never a row.
 */
internal fun snoozeTarget(bot: Bot?, threadId: String): BotTask? =
    bot?.tasks.orEmpty().firstOrNull { it.threadId == threadId && it.routineRunId == null }

@Composable
private fun TaskSheetTabs(
    openCount: Int,
    completedCount: Int,
    selectedTab: Int,
    isJa: Boolean,
    onSelectTab: (Int) -> Unit,
) {
    val openLabel = if (isJa) "スレッド ($openCount)" else "Threads ($openCount)"
    val completedLabel = if (isJa) "アーカイブ ($completedCount)" else "Archived ($completedCount)"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TaskSheetTabPill(
            label = openLabel,
            selected = selectedTab == THREAD_TAB_OPEN,
            tag = "task-sheet-tab-open",
            onClick = { onSelectTab(THREAD_TAB_OPEN) },
            modifier = Modifier.weight(1f),
        )
        TaskSheetTabPill(
            label = completedLabel,
            selected = selectedTab == THREAD_TAB_COMPLETED,
            tag = "task-sheet-tab-completed",
            onClick = { onSelectTab(THREAD_TAB_COMPLETED) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TaskSheetTabPill(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                else Color.Transparent,
            )
            .testTag(tag)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else secondaryTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TaskSectionHeader(
    sectionKey: String,
    count: Int,
    isJa: Boolean,
    topPadding: Dp,
) {
    val dotColor: Color? = when (sectionKey) {
        "working" -> AppColors.status.success
        "unread" -> MaterialTheme.colorScheme.tertiary
        else -> null
    }
    val textColor = when (sectionKey) {
        "working" -> AppColors.status.success
        "unread" -> MaterialTheme.colorScheme.tertiary
        else -> secondaryTint
    }
    val title = when (sectionKey) {
        "working" -> if (isJa) "作業中 ($count)" else "Working ($count)"
        "unread" -> if (isJa) "未読 ($count)" else "Unread ($count)"
        else -> if (isJa) "作業完了 ($count)" else "Done ($count)"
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

@Composable
internal fun ThreadPopupRow(
    task: BotTask,
    selected: Boolean,
    now: Long,
    queued: Boolean,
    isJa: Boolean,
    rowTag: String,
    spinnerTag: String,
    interactionModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    showCompletionBadge: Boolean = false,
    inCard: Boolean = false,
) {
    val showWorkingSpinner = task.isWorking &&
        task.activity != "waiting-on-you" &&
        !task.isWaitingOnTeammate
    val rowShape = if (inCard) RoundedCornerShape(0.dp) else RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                else Color.Transparent,
            )
            .testTag(rowTag)
            .then(interactionModifier)
            .defaultMinSize(minHeight = MIN_TOUCH_TARGET)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BotThreadRow(
            task = task,
            selected = selected,
            modifier = Modifier.weight(1f),
            now = now,
            queued = queued,
            isJa = isJa,
            hideArchivedByline = showCompletionBadge,
            showWorkingInline = false,
        )

        if (showCompletionBadge) {
            val badgeLabel = when {
                task.isArchived -> if (isJa) "アーカイブ" else "Archived"
                task.isClosed -> if (isJa) "完了" else "Completed"
                else -> null
            }
            if (badgeLabel != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryTint,
                        maxLines = 1,
                    )
                }
            }
        }

        when {
            showWorkingSpinner -> Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(14.dp)
                        .testTag(spinnerTag),
                    strokeWidth = 1.75.dp,
                    color = AppColors.status.success,
                )
            }
            showCompletionBadge -> Unit
            task.unread == true -> Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                        .testTag("task-row-unread-dot.${task.threadId}"),
                )
            }
            else -> Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = secondaryTint.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRow(
    task: BotTask,
    chat: Chat,
    enabled: Boolean,
    now: Long,
    queued: Boolean,
    onSwitch: () -> Unit,
    onRename: () -> Unit,
    onSnooze: (() -> Unit)?,
    onDelete: () -> Unit,
    onArchive: ((BotTask) -> Unit)? = null,
    onPin: (BotTask) -> Unit,
    showCompletionBadge: Boolean = false,
    allowSelectCurrent: Boolean = false,
    inCard: Boolean = false,
) {
    val strings = LocalAppStrings.current
    val isJa = strings.isJa
    val haptic = LocalHapticFeedback.current
    val current = TaskRules.isCurrent(task, chat)
    val canSwitch = enabled && (
        if (allowSelectCurrent) {
            TaskRules.tasks(chat).any { it.threadId == task.threadId }
        } else {
            TaskRules.canSwitch(task, chat)
        }
    )
    val canRename = enabled && TaskRules.canRename(chat)
    val canSnooze = enabled && !TaskRules.isWorking(task)
    val canDelete = enabled && TaskRules.canDelete(task, chat)
    val canArchive = enabled && TaskRules.canArchive(task, chat)
    var menuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (inCard) Modifier else Modifier.padding(horizontal = 8.dp)),
    ) {
        ThreadPopupRow(
            task = task,
            // When opened from Home (allowSelectCurrent = true), no thread is open so no row should show a selected highlight.
            selected = current && !allowSelectCurrent,
            now = now,
            queued = queued,
            isJa = isJa,
            rowTag = "task-row.${task.threadId}",
            spinnerTag = "task-row-spinner.${task.threadId}",
            showCompletionBadge = showCompletionBadge,
            inCard = inCard,
            interactionModifier = Modifier.combinedClickable(
                enabled = enabled,
                onClick = { if (canSwitch) onSwitch() },
                onLongClickLabel = if (isJa) "操作を表示" else "Show options",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuExpanded = true
                },
            ),
        )

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(12.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            border = BorderStroke(Dp.Hairline, AppColors.status.hairline),
        ) {
                val pinLabel = if (task.pinned == true) {
                    if (isJa) "ピン留めを解除" else strings.unpin
                } else {
                    strings.pin
                }
                val pinIconTint = when {
                    !enabled -> secondaryTint.copy(alpha = 0.4f)
                    task.pinned == true -> MaterialTheme.colorScheme.primary
                    else -> secondaryTint
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = pinLabel,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else secondaryTint.copy(alpha = 0.4f),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = pinIconTint,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = enabled,
                    onClick = {
                        menuExpanded = false
                        onPin(task)
                    },
                )

                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${strings.rename}…",
                            color = if (canRename) MaterialTheme.colorScheme.onSurface else secondaryTint.copy(alpha = 0.4f),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = if (canRename) secondaryTint else secondaryTint.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = canRename,
                    onClick = {
                        menuExpanded = false
                        onRename()
                    },
                )

                if (onSnooze != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isJa) "スヌーズ…" else "Snooze…",
                                color = if (canSnooze) MaterialTheme.colorScheme.onSurface else secondaryTint.copy(alpha = 0.4f),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Notifications,
                                contentDescription = null,
                                tint = if (canSnooze) secondaryTint else secondaryTint.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        enabled = canSnooze,
                        onClick = {
                            menuExpanded = false
                            onSnooze()
                        },
                    )
                }

                if (onArchive != null) {
                    val archiveLabel = if (task.isArchived) {
                        if (isJa) "アーカイブ解除" else "Unarchive"
                    } else {
                        strings.archive
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = archiveLabel,
                                color = if (canArchive) MaterialTheme.colorScheme.onSurface else secondaryTint.copy(alpha = 0.4f),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (canArchive) secondaryTint else secondaryTint.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        enabled = canArchive,
                        onClick = {
                            menuExpanded = false
                            onArchive(task)
                        },
                    )
                }

                HorizontalDivider(
                    color = AppColors.status.hairline,
                    modifier = Modifier.padding(vertical = 4.dp),
                )

                val deleteTint = if (canDelete) {
                    MaterialTheme.colorScheme.error
                } else {
                    secondaryTint.copy(alpha = 0.4f)
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = strings.delete,
                            color = deleteTint,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = deleteTint,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = canDelete,
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    },
                )
        }
    }
}

private suspend fun createTask(session: Session, chat: Chat, title: String?): Chat? =
    when (chat) {
        is Chat.BotChat -> session.createTask(chat.bot, title)?.let(Chat::BotChat)
        is Chat.RoomChat -> session.createTask(chat.room, title)?.let(Chat::RoomChat)
    }

private suspend fun switchTask(session: Session, task: BotTask, chat: Chat): Chat? =
    when (chat) {
        is Chat.BotChat -> session.state.value.bots.firstOrNull { it.id == chat.id }
            ?.forTask(task.threadId)?.let(Chat::BotChat)
        is Chat.RoomChat -> session.switchTask(task, chat.room)?.let(Chat::RoomChat)
    }

private suspend fun renameTask(
    session: Session,
    task: BotTask,
    chat: Chat,
    title: String,
): Boolean =
    when (chat) {
        is Chat.BotChat -> session.renameTask(task, chat.bot, title)
        is Chat.RoomChat -> session.renameTask(task, chat.room, title)
    }

private suspend fun deleteTask(session: Session, task: BotTask, chat: Chat): Chat? =
    when (chat) {
        is Chat.BotChat -> session.deleteTask(task, chat.bot)?.let(Chat::BotChat)
        is Chat.RoomChat -> session.deleteTask(task, chat.room)?.let(Chat::RoomChat)
    }

private suspend fun pinTask(session: Session, task: BotTask, chat: Chat, pinned: Boolean): Boolean =
    session.pinTask(task, chat, pinned)

private suspend fun archiveTask(session: Session, task: BotTask, chat: Chat, archivedAt: Double?): Boolean =
    when (chat) {
        is Chat.BotChat -> session.archiveTask(task, chat.bot, archivedAt)
        is Chat.RoomChat -> false
    }

@Composable
private fun TaskTitleDialog(
    heading: String,
    label: String,
    title: String,
    onTitleChange: (String) -> Unit,
    confirmText: String,
    confirmEnabled: Boolean,
    error: String? = null,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(heading) },
        text = {
            Column {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(LocalAppStrings.current.cancel) } },
    )
}
