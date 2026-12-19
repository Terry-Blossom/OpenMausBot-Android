package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.APIError
import com.openmausbot.companion.core.EmailDraftCardData
import com.openmausbot.companion.core.EmailDraftEdit
import com.openmausbot.companion.core.splitAddresses
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val GMAIL_DRAFTS_URL = "https://mail.google.com/mail/#drafts"

internal data class EmailDraftFields(
    val to: String,
    val cc: String,
    val bcc: String,
    val subject: String,
    val body: String,
)

/** The draft as the card shows it: what an edit starts from. */
internal fun emailDraftFields(card: EmailDraftCardData): EmailDraftFields = EmailDraftFields(
    to = card.to.joinToString(", "),
    cc = card.cc.joinToString(", "),
    bcc = card.bcc.joinToString(", "),
    subject = card.subject,
    body = card.body,
)

/** The draft as the card showed it when editing started: Save sends both and the server checks the base. */
internal fun emailDraftBase(card: EmailDraftCardData): EmailDraftEdit = EmailDraftEdit(
    to = card.to,
    cc = card.cc,
    bcc = card.bcc,
    subject = card.subject,
    body = card.body,
)

internal fun emailDraftEdit(fields: EmailDraftFields): EmailDraftEdit = EmailDraftEdit(
    to = splitAddresses(fields.to),
    cc = splitAddresses(fields.cc),
    bcc = splitAddresses(fields.bcc),
    subject = fields.subject,
    body = fields.body,
)

internal fun emailDraftError(failure: Throwable, isJa: Boolean): String =
    failure.message?.takeIf { it.isNotBlank() }
        ?: if (isJa) "下書きを更新できませんでした" else "Could not update the draft"

private val HTML_COMMENT = Regex("(?is)<!--.*?-->")
private val HTML_HEAD = Regex("(?is)<head\\b[^>]*>.*?</head>")
private val HTML_SCRIPT = Regex("(?is)<script\\b[^>]*>.*?</script>")
private val HTML_STYLE = Regex("(?is)<style\\b[^>]*>.*?</style>")
private val HTML_TAG = Regex("(?is)<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9:-]*)([^>]*)>")
private val HTML_ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")
private val HTML_WHITESPACE = Regex("[\\s\\u00A0]+")
private val HTML_SPACE_AROUND_NEWLINE = Regex(" *\\n *")
private val HTML_MANY_NEWLINES = Regex("\\n{3,}")
private val HTML_BLOCK_TAGS = setOf(
    "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "table", "ul", "ol",
)

/** The text an HTML body shows: what a reader sees, never its markup, with its line and paragraph breaks. */
internal fun draftBodyText(card: EmailDraftCardData): String =
    if (!card.html) card.body else htmlBodyText(card.body)

internal fun htmlBodyText(html: String): String {
    val source = HTML_COMMENT.replace(html, "")
        .let { HTML_HEAD.replace(it, "") }
        .let { HTML_SCRIPT.replace(it, "") }
        .let { HTML_STYLE.replace(it, "") }
    val out = StringBuilder()
    var index = 0
    var preDepth = 0

    fun appendText(raw: String) {
        val decoded = decodeHtmlEntities(raw)
        if (preDepth > 0) out.append(decoded) else out.append(HTML_WHITESPACE.replace(decoded, " "))
    }

    for (match in HTML_TAG.findAll(source)) {
        if (match.range.first > index) appendText(source.substring(index, match.range.first))
        val closing = match.groupValues[1] == "/"
        val name = match.groupValues[2].lowercase()
        val selfClosing = match.groupValues[3].trimEnd().endsWith("/")
        when {
            name == "br" -> out.append('\n')
            name == "li" || name == "tr" -> if (closing) out.append('\n')
            name in HTML_BLOCK_TAGS -> {
                out.append("\n\n")
                if (name == "pre") {
                    if (closing) preDepth = (preDepth - 1).coerceAtLeast(0)
                    else if (!selfClosing) preDepth += 1
                }
            }
        }
        index = match.range.last + 1
    }
    if (index < source.length) appendText(source.substring(index))

    return out.toString()
        .replace(HTML_SPACE_AROUND_NEWLINE, "\n")
        .replace(HTML_MANY_NEWLINES, "\n\n")
        .trim()
}

private fun decodeHtmlEntities(text: String): String = HTML_ENTITY.replace(text) { match ->
    val code = match.groupValues[1]
    when {
        code.startsWith("#x", ignoreCase = true) ->
            code.drop(2).toIntOrNull(16)?.let(::htmlCodePoint) ?: match.value
        code.startsWith("#") ->
            code.drop(1).toIntOrNull()?.let(::htmlCodePoint) ?: match.value
        else -> when (code.lowercase()) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> "\u00A0"
            "mdash" -> "—"
            "ndash" -> "–"
            "hellip" -> "…"
            "copy" -> "©"
            "reg" -> "®"
            "trade" -> "™"
            else -> match.value
        }
    }
}

private fun htmlCodePoint(codePoint: Int): String? =
    if (Character.isValidCodePoint(codePoint) && codePoint !in 0xD800..0xDFFF) {
        String(Character.toChars(codePoint))
    } else {
        null
    }

internal data class EmailDraftEditing(val fields: EmailDraftFields, val base: EmailDraftEdit)

/**
 * A Gmail draft a bot saved, matching the desktop `EmailDraftCard`: the person
 * reads it, edits and saves it, presses Send, or opens it in Gmail. Sent cards
 * fold to one line and only show what was sent.
 */
@Composable
fun EmailDraftCardView(
    messageId: String,
    card: EmailDraftCardData,
    threadId: String?,
    isJa: Boolean,
    onSend: suspend () -> Result<Unit>,
    onSave: suspend (EmailDraftEdit, EmailDraftEdit) -> Result<Unit>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewOnly: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val live = !viewOnly && !threadId.isNullOrEmpty() && !card.isSent
    // A card sent meanwhile (the bot sent it) drops what was being edited: it only shows what was sent.
    var editing by remember(messageId, card.sentAt) { mutableStateOf<EmailDraftEditing?>(null) }
    var expanded by remember(messageId, card.sentAt) { mutableStateOf(false) }
    var saving by remember(messageId) { mutableStateOf(false) }
    var error by remember(messageId) { mutableStateOf<String?>(null) }

    fun pressSend() {
        if (saving) return
        saving = true
        error = null
        scope.launch {
            val result = try {
                onSend()
            } catch (cancelled: CancellationException) {
                saving = false
                throw cancelled
            } catch (failure: Throwable) {
                Result.failure(failure)
            }
            saving = false
            result.onFailure { failure -> error = emailDraftError(failure, isJa) }
        }
    }

    fun pressSave(current: EmailDraftEditing) {
        if (saving) return
        saving = true
        error = null
        val draft = emailDraftEdit(current.fields)
        scope.launch {
            val result = try {
                onSave(current.base, draft)
            } catch (cancelled: CancellationException) {
                saving = false
                throw cancelled
            } catch (failure: Throwable) {
                Result.failure(failure)
            }
            saving = false
            result.onSuccess {
                editing = null
            }.onFailure { failure ->
                error = emailDraftError(failure, isJa)
                // Changed in Gmail meanwhile: the card now shows that version, so an edit based on the older one is dropped.
                if (failure is APIError.Status && failure.serverErrorKey == "serverError.emailDraft.changed") {
                    editing = null
                }
            }
        }
    }

    val title = if (isJa) "Gmail の下書き" else "Gmail draft"
    val sentTitle = if (isJa) "Gmail から送信済み" else "Sent from Gmail"
    val recipient = card.to.joinToString(", ").ifBlank { if (isJa) "宛先はまだありません" else "No recipient yet" }
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (card.isSent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) {
                            if (isJa) "展開済み" else "expanded"
                        } else {
                            if (isJa) "折りたたみ済み" else "collapsed"
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Email,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = sentTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = recipient,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = secondaryTint,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (expanded) 180f else 0f),
                )
            }
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = secondaryTint,
            )
        }

        val currentEditing = editing
        if (currentEditing != null && live) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DraftField(
                    label = if (isJa) "宛先" else "To",
                    value = currentEditing.fields.to,
                    onChange = { value -> editing = currentEditing.copy(fields = currentEditing.fields.copy(to = value)) },
                    enabled = !saving,
                    keyboardType = KeyboardType.Email,
                )
                DraftField(
                    label = "Cc",
                    value = currentEditing.fields.cc,
                    onChange = { value -> editing = currentEditing.copy(fields = currentEditing.fields.copy(cc = value)) },
                    enabled = !saving,
                    keyboardType = KeyboardType.Email,
                )
                DraftField(
                    label = "Bcc",
                    value = currentEditing.fields.bcc,
                    onChange = { value -> editing = currentEditing.copy(fields = currentEditing.fields.copy(bcc = value)) },
                    enabled = !saving,
                    keyboardType = KeyboardType.Email,
                )
                DraftField(
                    label = if (isJa) "件名" else "Subject",
                    value = currentEditing.fields.subject,
                    onChange = { value -> editing = currentEditing.copy(fields = currentEditing.fields.copy(subject = value)) },
                    enabled = !saving,
                )
                DraftField(
                    label = if (isJa) "本文" else "Message",
                    value = currentEditing.fields.body,
                    onChange = { value -> editing = currentEditing.copy(fields = currentEditing.fields.copy(body = value)) },
                    enabled = !saving,
                    multiline = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { pressSave(currentEditing) }, enabled = !saving) {
                        Text(if (saving) (if (isJa) "保存中…" else "Saving…") else (if (isJa) "保存" else "Save"))
                    }
                    OutlinedButton(
                        onClick = {
                            editing = null
                            error = null
                        },
                        enabled = !saving,
                    ) {
                        Text(if (isJa) "キャンセル" else "Cancel")
                    }
                }
            }
        } else if (card.isSent && !expanded) {
            // A sent copy rests as the one-line header until reopened.
        } else {
            DraftLine(if (isJa) "宛先" else "To", recipient)
            if (card.cc.isNotEmpty()) DraftLine("Cc", card.cc.joinToString(", "))
            if (card.bcc.isNotEmpty()) DraftLine("Bcc", card.bcc.joinToString(", "))
            DraftLine(
                if (isJa) "件名" else "Subject",
                card.subject.ifBlank { if (isJa) "(件名なし)" else "(no subject)" },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = draftBodyText(card),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!card.isSent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (live && !card.html) {
                        Button(
                            onClick = { pressSend() },
                            enabled = !saving,
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.5.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                if (saving) (if (isJa) "送信中…" else "Sending…")
                                else (if (isJa) "送信" else "Send"),
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                error = null
                                editing = EmailDraftEditing(emailDraftFields(card), emailDraftBase(card))
                            },
                            enabled = !saving,
                        ) {
                            Text(if (isJa) "編集" else "Edit")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val url = card.url?.trim()?.takeIf { it.isNotEmpty() } ?: GMAIL_DRAFTS_URL
                            onOpenUrl(url)
                        },
                    ) {
                        Text(if (isJa) "Gmail で開く" else "Open in Gmail")
                    }
                }
            }
        }

        if (!card.isSent && error != null) {
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun DraftLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = secondaryTint,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DraftField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    multiline: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = !multiline,
        minLines = if (multiline) 6 else 1,
        maxLines = if (multiline) 12 else 1,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
}
