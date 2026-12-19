package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.R
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The compact Home-header identity and switcher chip. Tapping it opens
 * [ComputerSwitcherSheet], where one more tap switches the active computer —
 * the 2-tap path issue #49 asks for, without the desktop's vertical rail that
 * would crowd a phone.
 */
@Composable
internal fun ComputerSwitcherChip(
    connection: Connection?,
    connections: List<Connection>,
    status: Session.Status,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!ComputerSwitcherPolicy.visible(connection, connections)) return
    val isJa = LocalAppStrings.current.isJa
    val name = connection?.name?.trim().orEmpty().ifEmpty { connection?.displayAddress.orEmpty() }
    val switchLabel = if (isJa) "$name の接続先を切り替え" else "Switch computer (currently $name)"
    val state = ComputerSwitcherPolicy.stateFor(connection?.id.orEmpty(), connection?.id, status)
    Row(
        modifier = modifier
            .heightIn(min = CHROME_BUTTON)
            .widthIn(max = 112.dp)
            .chromeCapsule()
            .clip(CircleShape)
            .clickable(onClickLabel = switchLabel, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_display),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (state == SwitcherState.CONNECTING) {
            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
        } else {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputerSwitcherSheet(
    connections: List<Connection>,
    active: Connection?,
    status: Session.Status,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val session = LocalCompanion.current.session
    val isJa = LocalAppStrings.current.isJa
    val scope = rememberCoroutineScope()
    var switchingId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val entries = remember(connections, active?.id, status) {
        ComputerSwitcherPolicy.entries(connections, active?.id, status)
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun choose(entry: SwitcherComputer) {
        if (!ComputerSwitcherPolicy.canChoose(entry, switchingId) || switchingId != null) return
        switchingId = entry.id
        error = null
        session.actionError = null
        scope.launch {
            try {
                session.switchComputer(entry.id)
                val outcome = withTimeoutOrNull(ComputerSwitcherPolicy.SWITCH_TIMEOUT_MILLIS) {
                    combine(session.connection, session.actionErrorFlow) { connection, failure ->
                        connection to failure
                    }.first { (connection, failure) ->
                        connection?.id == entry.id || !failure.isNullOrBlank()
                    }
                }
                val connection = outcome?.first ?: session.connection.value
                val failure = outcome?.second ?: session.actionErrorFlow.value
                switchingId = null
                if (connection?.id == entry.id) {
                    onDismiss()
                } else {
                    val fallback = if (isJa) {
                        "${entry.name} に切り替えられませんでした。もう一度お試しください。"
                    } else {
                        "Couldn't switch to ${entry.name}. Try again."
                    }
                    error = failure?.takeIf { it.isNotBlank() } ?: fallback
                    if (!failure.isNullOrBlank()) session.actionError = null
                }
            } catch (cancelled: CancellationException) {
                switchingId = null
                throw cancelled
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (switchingId == null) onDismiss() },
        sheetState = sheetState,
    ) {
        ComputerSwitcherSheetContent(
            entries = entries,
            switchingId = switchingId,
            error = error,
            isJa = isJa,
            onChoose = ::choose,
            onDismiss = { if (switchingId == null) onDismiss() },
            onOpenSettings = {
                if (switchingId == null) {
                    onDismiss()
                    onOpenSettings()
                }
            },
        )
    }
}

/** The sheet body, separate from the modal so it can be rendered in tests. */
@Composable
internal fun ComputerSwitcherSheetContent(
    entries: List<SwitcherComputer>,
    switchingId: String?,
    error: String?,
    isJa: Boolean,
    onChoose: (SwitcherComputer) -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_display),
                contentDescription = null,
                tint = secondaryTint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = if (isJa) "接続先を切り替え" else "Switch computer",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Spacer(Modifier.height(6.dp))
        entries.forEach { entry ->
            val busy = switchingId == entry.id
            val canChoose = ComputerSwitcherPolicy.canChoose(entry, switchingId)
            val rowLabel = if (entry.active) {
                if (isJa) "${entry.name}（現在のコンピューター）" else "${entry.name} (current computer)"
            } else if (isJa) {
                "${entry.name} に切り替え"
            } else {
                "Switch to ${entry.name}"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (entry.active) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color.Transparent,
                    )
                    .clickable(
                        enabled = entry.active || canChoose,
                        role = Role.Button,
                        onClickLabel = rowLabel,
                        onClick = {
                            if (entry.active) onDismiss() else if (canChoose) onChoose(entry)
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(secondaryTint.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_display),
                        contentDescription = null,
                        tint = secondaryTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.active) {
                            Text(
                                text = if (isJa) "現在" else "Current",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = entry.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val dot = when (entry.state) {
                            SwitcherState.LIVE -> AppColors.status.success
                            SwitcherState.CONNECTING -> AppColors.status.warning
                            SwitcherState.OFFLINE, SwitcherState.NEEDS_PAIRING -> MaterialTheme.colorScheme.error
                            SwitcherState.NOT_CONNECTED, SwitcherState.SAVED -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(dot, CircleShape),
                        )
                        Text(
                            text = ComputerSwitcherPolicy.stateLabel(entry.state, isJa),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTint,
                        )
                    }
                }
                when {
                    busy -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    entry.active -> Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = if (isJa) "現在のコンピューター" else "Current computer",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    else -> Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        error?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        TextButton(
            onClick = onOpenSettings,
            enabled = switchingId == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(if (isJa) "設定の「他のコンピューター」を開く" else "Open Settings → Other computers")
        }
    }
}
