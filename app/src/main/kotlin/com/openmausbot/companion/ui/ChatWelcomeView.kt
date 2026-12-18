package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Message

/** One starter card on the PC-style new-thread welcome screen. */
data class ChatWelcomeStarter(
    val id: String,
    val title: String,
    val subtitle: String,
    val prefix: String,
    val icon: ImageVector,
)

/** The desktop `ChatWelcome` copy, in both of the app's languages. */
object ChatWelcomeCopy {
    fun heading(isJa: Boolean): String =
        if (isJa) "何でもお手伝いします。" else "I can help you do anything."

    fun subtitle(name: String, isJa: Boolean): String =
        if (isJa) {
            "やりたいことを伝えてください。$name が準備を整えて取り組みます。"
        } else {
            "Just say what you need. $name sets itself up for the job."
        }

    fun emptyRoomSubtitle(isJa: Boolean): String =
        if (isJa) "メッセージを送って会話を始めましょう。" else "Send a message to start the conversation."

    fun starters(isJa: Boolean, computerAvailable: Boolean): List<ChatWelcomeStarter> = buildList {
        add(
            ChatWelcomeStarter(
                id = "research",
                title = if (isJa) "リサーチする" else "Research something",
                subtitle = if (isJa) "検索・比較・要約" else "Find, compare and summarize",
                prefix = if (isJa) "〜について調べて " else "Research ",
                icon = Icons.Filled.Search,
            ),
        )
        if (computerAvailable) {
            add(
                ChatWelcomeStarter(
                    id = "computer",
                    title = if (isJa) "パソコンで作業する" else "Work on my computer",
                    subtitle = if (isJa) "アプリを操作してタスクを完了" else "Use apps and complete tasks",
                    prefix = if (isJa) "パソコン上で、" else "On my computer, ",
                    icon = Icons.Filled.Build,
                ),
            )
        }
        add(
            ChatWelcomeStarter(
                id = "catchup",
                title = if (isJa) "最新状況をまとめる" else "Catch me up",
                subtitle = if (isJa) "メールや更新内容を確認" else "Review emails and updates",
                prefix = if (isJa) "最近の更新をまとめて " else "Catch me up on ",
                icon = Icons.Filled.Email,
            ),
        )
        add(
            ChatWelcomeStarter(
                id = "automate",
                title = if (isJa) "タスクを自動化する" else "Automate a task",
                subtitle = if (isJa) "定期的な作業を設定" else "Set up recurring work",
                prefix = if (isJa) "平日の毎朝、" else "Every weekday morning, ",
                icon = Icons.Filled.DateRange,
            ),
        )
    }

    fun starterPrefixes(isJa: Boolean): List<String> =
        starters(isJa = isJa, computerAvailable = true).map(ChatWelcomeStarter::prefix)
}

/**
 * When the new-thread welcome shows, and how a starter edits the draft.
 *
 * Mirrors the desktop `ChatWelcome` gate as far as the phone's wire model can
 * tell: a bot thread with no messages, idle, no waiting teammate, no older
 * pages and no held sends. The desktop's "seeded greeting only" case needs a
 * server-side seeded flag this client does not receive — a single ordinary bot
 * reply is real content and must stay visible. A room gets the plain empty
 * state instead; DMs already have their own empty hint.
 */
object ChatWelcomePolicy {
    fun shouldShowWelcome(
        chat: Chat,
        rawTranscript: List<Message>,
        hasMore: Boolean,
        queuedCount: Int,
    ): Boolean {
        val bot = (chat as? Chat.BotChat)?.bot ?: return false
        if (hasMore || queuedCount > 0) return false
        if (bot.busy == true || bot.waitingOnTeammate == true) return false
        return rawTranscript.isEmpty()
    }

    fun shouldShowEmptyRoom(
        chat: Chat,
        rawTranscript: List<Message>,
        hasMore: Boolean,
        queuedCount: Int,
    ): Boolean {
        val room = (chat as? Chat.RoomChat)?.room ?: return false
        if (room.dm == true) return false
        return rawTranscript.isEmpty() && !hasMore && queuedCount == 0 && !chat.busy
    }

    /**
     * Puts [prefix] at the head of the draft. A starter already at the head is
     * swapped for the new one (keeping whatever the person typed after it);
     * arbitrary text simply follows the prefix.
     */
    fun applyStarter(current: String, prefix: String, prefixes: List<String>): String {
        val existing = prefixes.firstOrNull { it.isNotEmpty() && current.startsWith(it) }
        return when {
            existing != null -> prefix + current.removePrefix(existing)
            current.isEmpty() -> prefix
            else -> prefix + current
        }
    }

    fun starterDraft(current: String, prefix: String, prefixes: List<String>): TextFieldValue {
        val text = applyStarter(current, prefix, prefixes)
        return TextFieldValue(text, selection = androidx.compose.ui.text.TextRange(text.length))
    }
}

private val WELCOME_CARD_RADIUS = 16.dp

@Composable
fun ChatWelcomeView(
    chat: Chat,
    bot: Bot,
    isJa: Boolean,
    onStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Space kept clear at the top for the floating chat header and thread tab
     * strip. The transcript list gets this through contentPadding; this view
     * replaces the list, so it must reserve the same clearance itself.
     */
    topPadding: Dp = 24.dp,
) {
    val computerAvailable = !bot.computer.isNullOrBlank() || !bot.cloudBackend.isNullOrBlank()
    val starters = remember(isJa, computerAvailable) {
        ChatWelcomeCopy.starters(isJa = isJa, computerAvailable = computerAvailable)
    }
    BoxWithConstraints(modifier = modifier) {
        val twoColumns = maxWidth >= 520.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 24.dp)
                .testTag("chat-welcome"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChatAvatar(
                chat = chat,
                size = 64.dp,
                state = MausState.IDLE,
                animated = false,
                modifier = Modifier.testTag("chat-welcome-avatar"),
            )
            Text(
                text = ChatWelcomeCopy.heading(isJa),
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("chat-welcome-heading"),
            )
            Text(
                text = ChatWelcomeCopy.subtitle(bot.name, isJa),
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryTint,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            if (twoColumns) {
                starters.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { starter ->
                            WelcomeStarterCard(
                                starter = starter,
                                onClick = { onStarter(starter.prefix) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                starters.forEach { starter ->
                    WelcomeStarterCard(
                        starter = starter,
                        onClick = { onStarter(starter.prefix) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStarterCard(
    starter: ChatWelcomeStarter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(WELCOME_CARD_RADIUS))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(Dp.Hairline, AppColors.hairline, RoundedCornerShape(WELCOME_CARD_RADIUS))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = starter.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = starter.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
            Text(
                text = starter.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = secondaryTint,
                maxLines = 2,
            )
        }
    }
}

/** The PC `ChatEmptyState`: the avatar, the name and one line, for an empty room. */
@Composable
fun EmptyChatView(
    chat: Chat,
    isJa: Boolean,
    modifier: Modifier = Modifier,
    topPadding: Dp = 32.dp,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = topPadding, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ChatAvatar(chat = chat, size = 64.dp, state = MausState.IDLE, animated = false)
        Spacer(Modifier.height(12.dp))
        Text(
            text = chat.displayName(isJa),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        val description = (chat as? Chat.BotChat)?.bot?.description.orEmpty().ifBlank {
            ChatWelcomeCopy.emptyRoomSubtitle(isJa)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
            textAlign = TextAlign.Center,
        )
    }
}
