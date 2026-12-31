package com.openmausbot.companion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotExchange
import com.openmausbot.companion.core.BotExchangeState
import com.openmausbot.companion.core.HandoffCopy
import com.openmausbot.companion.core.JobGraph
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.exchanges
import com.openmausbot.companion.core.peerAskContent
import com.openmausbot.companion.core.toPopupState
import java.util.Locale

internal data class BotExchangePopupTarget(
    val exchangeId: String? = null,
    val askerName: String,
    val helperName: String,
    val askerBotId: String? = null,
    val helperBotId: String? = null,
    val helperThreadId: String? = null,
    val statusLabel: String? = null,
    val needsAttention: Boolean = false,
    val state: BotExchangeState? = null,
    val doneWhen: String? = null,
    val exchange: BotExchange? = null,
    val fallbackQuestion: String? = null,
    val fallbackAt: Double = 0.0,
)

/**
 * Re-resolves a popup target against the latest job graph so the dialog header,
 * the message window and the polling stop condition follow the exchange as it
 * settles instead of freezing at the state captured when the popup opened.
 *
 * Falls back to the captured target when the graph has not reported the
 * exchange (or the popup came from a transcript hand-off with no exchange).
 */
internal fun BotExchangePopupTarget.resolveLiveExchange(
    jobGraph: JobGraph?,
    fallbackAskerName: String = askerName,
    isJa: Boolean = false,
): BotExchangePopupTarget {
    val id = exchangeId?.takeIf { it.isNotBlank() } ?: return this
    val live = jobGraph?.exchanges(fallbackAskerName = fallbackAskerName)
        ?.firstOrNull { it.id == id }
        ?: return this
    return copy(
        askerName = live.asker.name.ifBlank { askerName },
        helperName = live.helper.name.ifBlank { helperName },
        askerBotId = live.asker.botId ?: askerBotId,
        helperBotId = live.helper.botId ?: helperBotId,
        helperThreadId = live.threadId.takeIf { it.isNotBlank() } ?: helperThreadId,
        statusLabel = live.toPopupState().statusLabel(isJa),
        needsAttention = live.state == BotExchangeState.NEEDS_YOU,
        state = live.state,
        exchange = live,
        fallbackQuestion = live.question ?: fallbackQuestion,
        fallbackAt = live.createdAt,
    )
}

private data class ExchangeDisplayEntry(
    val id: String,
    val speakerBotId: String?,
    val speakerName: String,
    val isHelper: Boolean,
    val body: String,
    val at: Double,
)

/**
 * Bottom-sheet talk room popup showing the conversation between two agents
 * working together on a hand-off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotExchangeDialog(
    askerName: String,
    helperName: String,
    bots: List<Bot> = emptyList(),
    askerBotId: String? = null,
    helperBotId: String? = null,
    statusLabel: String? = null,
    needsAttention: Boolean = false,
    state: BotExchangeState? = null,
    doneWhen: String? = null,
    messages: List<Message> = emptyList(),
    loading: Boolean = false,
    error: String? = null,
    isJa: Boolean = LocalAppStrings.current.isJa,
    onRetry: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        BotExchangeDialogContent(
            askerName = askerName,
            helperName = helperName,
            bots = bots,
            askerBotId = askerBotId,
            helperBotId = helperBotId,
            statusLabel = statusLabel,
            needsAttention = needsAttention,
            state = state,
            doneWhen = doneWhen,
            messages = messages,
            loading = loading,
            error = error,
            isJa = isJa,
            onRetry = onRetry,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun BotExchangeDialogContent(
    askerName: String,
    helperName: String,
    bots: List<Bot> = emptyList(),
    askerBotId: String? = null,
    helperBotId: String? = null,
    statusLabel: String? = null,
    needsAttention: Boolean = false,
    state: BotExchangeState? = null,
    doneWhen: String? = null,
    messages: List<Message> = emptyList(),
    loading: Boolean = false,
    error: String? = null,
    isJa: Boolean = LocalAppStrings.current.isJa,
    onRetry: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val resolvedAskerName = askerName.trim().ifEmpty { if (isJa) "エージェント" else "Agent" }
    val resolvedHelperName = helperName.trim().ifEmpty { if (isJa) "チームメイト" else "Teammate" }
    val askerBot = remember(bots, askerBotId, resolvedAskerName) {
        resolveExchangeBot(bots, askerBotId, resolvedAskerName)
    }
    val helperBot = remember(bots, helperBotId, resolvedHelperName) {
        resolveExchangeBot(bots, helperBotId, resolvedHelperName)
    }

    val entries = remember(messages, resolvedAskerName, resolvedHelperName, askerBotId, helperBotId) {
        messages.mapNotNull { message ->
            if (message.kind == Message.Kind.ACTIVITY || message.kind == Message.Kind.COMPACTION) {
                return@mapNotNull null
            }
            val peer = message.peerAskContent
            val rawBody = (peer?.body ?: message.text)?.trim().orEmpty()
            if (rawBody.isEmpty()) return@mapNotNull null
            val isHelper = peer == null && message.role == Message.Role.BOT
            val speakerBotId = when {
                peer != null -> peer.botId.takeIf { it.isNotBlank() } ?: askerBotId
                isHelper -> message.from?.botId?.takeIf { it.isNotBlank() } ?: helperBotId
                else -> message.from?.botId?.takeIf { it.isNotBlank() } ?: askerBotId
            }
            val speakerName = when {
                peer != null -> peer.name.takeIf { it.isNotBlank() } ?: resolvedAskerName
                isHelper -> message.from?.name?.takeIf { it.isNotBlank() } ?: resolvedHelperName
                else -> message.from?.name?.takeIf { it.isNotBlank() } ?: resolvedAskerName
            }
            ExchangeDisplayEntry(
                id = message.id,
                speakerBotId = speakerBotId,
                speakerName = speakerName,
                isHelper = isHelper,
                body = rawBody,
                at = message.at,
            )
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.scrollToItem(entries.lastIndex)
        }
    }

    val dotColor = when {
        needsAttention || state == BotExchangeState.NEEDS_YOU -> AppColors.status.warning
        state == BotExchangeState.ANSWERED -> AppColors.status.success
        state == BotExchangeState.FAILED ||
            state == BotExchangeState.STOPPED ||
            state == BotExchangeState.EXPIRED -> MaterialTheme.colorScheme.error
        else -> AppColors.status.success
    }
    val statusText = statusLabel?.trim()?.takeIf { it.isNotEmpty() }
    val doneWhenText = doneWhen?.trim()?.takeIf { it.isNotEmpty() }
    val locale = if (isJa) Locale.JAPAN else Locale.getDefault()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.82f)
            .navigationBarsPadding()
            .testTag("bot-exchange-dialog"),
    ) {
        // Centered rounded pair pill header + close button on the right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 44.dp)
                    .testTag("bot-exchange-dialog-header"),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(Dp.Hairline, AppColors.status.hairline),
                shadowElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExchangeAvatar(
                        bot = askerBot,
                        name = resolvedAskerName,
                        size = 22.dp,
                        modifier = Modifier.testTag("bot-exchange-asker-avatar"),
                    )
                    Text(
                        text = resolvedAskerName,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 112.dp)
                            .testTag("bot-exchange-asker-name"),
                    )
                    Icon(
                        imageVector = ExchangeArrowsIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    ExchangeAvatar(
                        bot = helperBot,
                        name = resolvedHelperName,
                        size = 22.dp,
                        modifier = Modifier.testTag("bot-exchange-helper-avatar"),
                    )
                    Text(
                        text = resolvedHelperName,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 112.dp)
                            .testTag("bot-exchange-helper-name"),
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(40.dp)
                    .testTag("bot-exchange-dialog-close"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (isJa) "閉じる" else "Close",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (statusText != null || doneWhenText != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (statusText != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (needsAttention || state == BotExchangeState.NEEDS_YOU) {
                                AppColors.status.warning
                            } else {
                                secondaryTint
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (doneWhenText != null) {
                    Text(
                        text = HandoffCopy.doneWhen(doneWhenText, isJa),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = secondaryTint,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = AppColors.hairline)

        when {
            loading && entries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.status.success,
                        )
                        Text(
                            text = if (isJa) "会話を読み込み中…" else "Loading conversation…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTint,
                        )
                    }
                }
            }

            error != null && entries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (isJa) "会話を読み込めませんでした。" else "Couldn't load conversation.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = onRetry) {
                            Text(if (isJa) "再試行" else "Retry")
                        }
                    }
                }
            }

            entries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isJa) "まだメッセージはありません。" else "No messages yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (loading) {
                        item(key = "exchange.refreshing") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 1.5.dp,
                                )
                            }
                        }
                    }
                    itemsIndexed(
                        items = entries,
                        key = { index, item -> "${item.id}:$index" },
                    ) { index, entry ->
                        val prev = entries.getOrNull(index - 1)
                        val showHeader = prev == null ||
                            prev.isHelper != entry.isHelper ||
                            !prev.speakerName.equals(entry.speakerName, ignoreCase = true)
                        val speakerBot = remember(bots, entry.speakerBotId, entry.speakerName) {
                            resolveExchangeBot(bots, entry.speakerBotId, entry.speakerName)
                        }
                        val timeText = remember(entry.at, locale) {
                            if (entry.at > 0.0) {
                                RelativeStamp.time(entry.at, locale = locale)
                            } else {
                                ""
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (showHeader && index > 0) 6.dp else 0.dp),
                            horizontalAlignment = if (entry.isHelper) Alignment.End else Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (showHeader) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                ) {
                                    ExchangeAvatar(
                                        bot = speakerBot,
                                        name = entry.speakerName,
                                        size = 18.dp,
                                    )
                                    Text(
                                        text = entry.speakerName,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = speakerBot?.let { Color(MausPalette.argb(it.color)) }
                                            ?: secondaryTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = if (!entry.isHelper && showHeader) 6.dp else 16.dp,
                                    topEnd = if (entry.isHelper && showHeader) 6.dp else 16.dp,
                                    bottomStart = 16.dp,
                                    bottomEnd = 16.dp,
                                ),
                                color = if (entry.isHelper) {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                } else {
                                    AppColors.status.bubbleTheirs
                                },
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .then(
                                        if (entry.isHelper) {
                                            Modifier.border(
                                                Dp.Hairline,
                                                AppColors.status.hairline,
                                                RoundedCornerShape(
                                                    topStart = 16.dp,
                                                    topEnd = if (showHeader) 6.dp else 16.dp,
                                                    bottomStart = 16.dp,
                                                    bottomEnd = 16.dp,
                                                ),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = entry.body,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            lineHeight = 20.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (timeText.isNotEmpty()) {
                                        Text(
                                            text = timeText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                            ),
                                            color = secondaryTint,
                                            modifier = Modifier.align(Alignment.End),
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
