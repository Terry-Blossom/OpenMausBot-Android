package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.SearchHit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * The in-conversation find bar: search icon, field, status, previous/next and
 * close. Enter moves to the next hit, Shift+Enter to the previous one, Escape
 * closes; the software keyboard's Enter arrives as the Search IME action.
 */
@Composable
internal fun ChatFindBar(
    threadId: String,
    onClose: () -> Unit,
    onHit: (SearchHit) -> Unit,
    modifier: Modifier = Modifier,
    debounceMillis: Long = ChatFindPolicy.DEBOUNCE_MILLIS,
) {
    val session = LocalCompanion.current.session
    val isJa = LocalAppStrings.current.isJa
    var query by remember(threadId) { mutableStateOf("") }
    var hits by remember(threadId) { mutableStateOf<List<SearchHit>>(emptyList()) }
    var loading by remember(threadId) { mutableStateOf(false) }
    var index by remember(threadId) { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val trimmed = ChatFindPolicy.queryFor(query)

    LaunchedEffect(threadId, trimmed) {
        index = 0
        if (trimmed.isEmpty()) {
            hits = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        if (debounceMillis > 0) delay(debounceMillis)
        val found = session.search(trimmed, threadId = threadId, limit = ChatFindPolicy.SEARCH_LIMIT)
        // A newer keystroke cancelled this effect; never let a stale answer land.
        currentCoroutineContext().ensureActive()
        hits = ChatFindPolicy.hitsForThread(found, threadId)
        loading = false
        if (hits.isNotEmpty()) onHit(hits[0])
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun move(delta: Int) {
        if (loading || hits.isEmpty()) return
        val next = ChatFindPolicy.navigate(index, hits.size, delta)
        index = next
        hits.getOrNull(next)?.let(onHit)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
            .border(Dp.Hairline, AppColors.hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag("chat-find-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = secondaryTint,
            modifier = Modifier.size(16.dp).padding(start = 4.dp),
        )
        Box(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
            if (query.isEmpty()) {
                Text(
                    text = ChatFindPolicy.placeholder(isJa),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryTint,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { move(1) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .focusRequester(focusRequester)
                    .testTag("chat-find-input")
                    .semantics { contentDescription = ChatFindPolicy.placeholder(isJa) }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                move(if (event.isShiftPressed) -1 else 1)
                                true
                            }
                            Key.Escape -> {
                                onClose()
                                true
                            }
                            else -> false
                        }
                    },
            )
        }
        Text(
            text = ChatFindPolicy.status(trimmed, loading, index, hits.size, isJa),
            style = MaterialTheme.typography.labelMedium,
            color = secondaryTint,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 2.dp).testTag("chat-find-status"),
        )
        ChatFindButton(
            icon = Icons.Filled.KeyboardArrowUp,
            contentDescription = ChatFindPolicy.previousLabel(isJa),
            enabled = !loading && hits.isNotEmpty(),
            onClick = { move(-1) },
            tag = "chat-find-previous",
        )
        ChatFindButton(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = ChatFindPolicy.nextLabel(isJa),
            enabled = !loading && hits.isNotEmpty(),
            onClick = { move(1) },
            tag = "chat-find-next",
        )
        ChatFindButton(
            icon = Icons.Filled.Close,
            contentDescription = ChatFindPolicy.closeLabel(isJa),
            enabled = true,
            onClick = onClose,
            tag = "chat-find-close",
        )
    }
}

@Composable
private fun ChatFindButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val alpha = if (enabled) 1f else 0.35f
    Box(
        modifier = Modifier
            .size(44.dp)
            .pressable(onClick = onClick, enabled = enabled, role = Role.Button)
            .testTag(tag)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = secondaryTint.copy(alpha = alpha),
            modifier = Modifier.size(18.dp),
        )
    }
}
