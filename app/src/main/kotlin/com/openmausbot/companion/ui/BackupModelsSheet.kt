package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.ModelSelection
import kotlinx.coroutines.launch

/**
 * Bottom sheet for managing a bot's ordered backup model chain (`Bot.fallback`).
 *
 * Uses [ModelPickerModalSheet] for both adding new entries and editing an
 * existing slot's model or reasoning level.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupModelsSheet(
    bot: Bot,
    instances: List<Instance>,
    modelsLoaded: Boolean,
    isJa: Boolean,
    strings: AppStrings,
    onDismiss: () -> Unit,
) {
    val session = LocalCompanion.current.session
    val state by session.state.collectAsState()
    val scope = rememberCoroutineScope()
    val liveBot = state.bot(bot.id) ?: bot
    val chain = liveBot.fallback.orEmpty()
    val primary = liveBot.modelSelection

    var saving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    fun saveChain(nextChain: List<ModelSelection>) {
        if (saving) return
        saving = true
        errorMessage = null
        scope.launch {
            try {
                val updated = session.updateFallback(liveBot, nextChain)
                if (updated == null) {
                    errorMessage = session.actionError
                        ?: if (isJa) "予備の AI を保存できませんでした。" else "Couldn't save backup AIs."
                    session.actionError = null
                }
            } finally {
                saving = false
            }
        }
    }

    val addExcludedKeys = remember(primary, chain) {
        buildSet {
            if (primary.instanceId.isNotBlank() && primary.model.isNotBlank()) {
                add(ModelRules.fallbackKey(primary))
            }
            chain.forEach { add(ModelRules.fallbackKey(it)) }
        }
    }

    val hasAddableModels = remember(instances, addExcludedKeys, modelsLoaded) {
        modelsLoaded && ModelRules.filterInstanceModels(
            instances = instances,
            saved = ModelSelection(),
            query = "",
            excludedKeys = addExcludedKeys,
        ).isNotEmpty()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isJa) "予備の AI" else "Backup AIs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isJa) {
                        "障害や上限に達したとき、最大 ${ModelRules.MAX_FALLBACK_MODELS} 件を上から順に切り替えます。"
                    } else {
                        "Up to ${ModelRules.MAX_FALLBACK_MODELS} models tried in order when the primary model fails or hits a limit."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTint,
                )
            }

            errorMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            if (chain.isEmpty()) {
                Text(
                    text = if (isJa) "予備の AI は設定されていません" else "No backup AIs configured",
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryTint,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chain.forEachIndexed { index, entry ->
                        val inst = instances.firstOrNull { it.instanceId == entry.instanceId }
                        val providerName = inst?.let { ModelRules.instanceLabel(it, isJa) } ?: entry.instanceId
                        val reasoning = ModelRules.reasoningDisplayLabel(inst, entry, isJa)
                        val meta = listOfNotNull(
                            providerName.takeIf { it.isNotBlank() },
                            reasoning,
                        ).joinToString(" · ")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = secondaryTint,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.model,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { saveChain(ModelRules.moveFallback(chain, index, -1)) },
                                    enabled = !saving && index > 0,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowUp,
                                        contentDescription = if (isJa) "上へ移動" else "Move up",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { saveChain(ModelRules.moveFallback(chain, index, 1)) },
                                    enabled = !saving && index < chain.lastIndex,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowDown,
                                        contentDescription = if (isJa) "下へ移動" else "Move down",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { editingIndex = index },
                                    enabled = !saving && modelsLoaded,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = if (isJa) "モデル・推論を変更" else "Edit model or reasoning",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val nextChain = chain.toMutableList().apply { removeAt(index) }
                                        saveChain(nextChain)
                                    },
                                    enabled = !saving,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = if (isJa) "削除" else "Remove",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { adding = true },
                enabled = !saving && chain.size < ModelRules.MAX_FALLBACK_MODELS && hasAddableModels,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (isJa) "予備モデルを追加" else "Add backup model",
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }

    if (adding) {
        ModelPickerModalSheet(
            botBusy = false,
            savedSelection = ModelSelection(),
            instances = instances,
            modelsLoaded = modelsLoaded,
            isJa = isJa,
            strings = strings,
            title = if (isJa) "予備モデルを追加" else "Add backup model",
            showCurrentSummary = false,
            excludedKeys = addExcludedKeys,
            allowReasoningOnly = false,
            onSelect = { nextSelection, closeSheet ->
                if (closeSheet) adding = false
                if (ModelRules.canAddFallback(chain, primary, nextSelection)) {
                    saveChain(chain + nextSelection)
                }
            },
            onDismiss = { adding = false },
        )
    }

    val activeEditIndex = editingIndex?.takeIf { it in chain.indices }
    if (activeEditIndex != null) {
        val currentEntry = chain[activeEditIndex]
        val editExcludedKeys = remember(primary, chain, activeEditIndex) {
            buildSet {
                if (primary.instanceId.isNotBlank() && primary.model.isNotBlank()) {
                    add(ModelRules.fallbackKey(primary))
                }
                chain.forEachIndexed { idx, entry ->
                    if (idx != activeEditIndex) add(ModelRules.fallbackKey(entry))
                }
            }
        }
        ModelPickerModalSheet(
            botBusy = false,
            savedSelection = currentEntry,
            instances = instances,
            modelsLoaded = modelsLoaded,
            isJa = isJa,
            strings = strings,
            title = if (isJa) "予備モデル #${activeEditIndex + 1}" else "Backup model #${activeEditIndex + 1}",
            showCurrentSummary = true,
            excludedKeys = editExcludedKeys,
            allowReasoningOnly = true,
            onSelect = { nextSelection, closeSheet ->
                if (closeSheet) editingIndex = null
                if (nextSelection != currentEntry) {
                    val nextChain = chain.toMutableList().apply {
                        this[activeEditIndex] = nextSelection
                    }
                    saveChain(nextChain)
                }
            },
            onDismiss = { editingIndex = null },
        )
    }
}
