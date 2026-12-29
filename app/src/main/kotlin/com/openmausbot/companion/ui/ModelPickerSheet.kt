package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.ModelSelection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerModalSheet(
    botBusy: Boolean?,
    savedSelection: ModelSelection,
    instances: List<Instance>,
    modelsLoaded: Boolean,
    isJa: Boolean,
    strings: AppStrings,
    onSelect: (nextSelection: ModelSelection, closeSheet: Boolean) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
    showCurrentSummary: Boolean = true,
    excludedKeys: Set<String> = emptySet(),
    allowReasoningOnly: Boolean = true,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            ModelPickerBody(
                botBusy = botBusy,
                savedSelection = savedSelection,
                instances = instances,
                modelsLoaded = modelsLoaded,
                isJa = isJa,
                strings = strings,
                onSelect = onSelect,
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                title = title,
                showCurrentSummary = showCurrentSummary,
                excludedKeys = excludedKeys,
                allowReasoningOnly = allowReasoningOnly,
            )
        }
    }
}

@Composable
fun ModelPickerBody(
    botBusy: Boolean?,
    savedSelection: ModelSelection,
    instances: List<Instance>,
    modelsLoaded: Boolean,
    isJa: Boolean,
    strings: AppStrings,
    onSelect: (nextSelection: ModelSelection, closeSheet: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    showCurrentSummary: Boolean = true,
    excludedKeys: Set<String> = emptySet(),
    allowReasoningOnly: Boolean = true,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val hasCurrentModel = savedSelection.model.isNotBlank()
    val currentInstance = instances.firstOrNull { it.instanceId == savedSelection.instanceId }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Fixed header: title, current model summary, search field, status note, and reasoning chips never scroll away.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title ?: strings.modelLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }

        if (showCurrentSummary && hasCurrentModel) {
            val providerText = currentInstance?.let { ModelRules.instanceLabel(it, isJa) }
                ?: savedSelection.instanceId.takeIf { it.isNotBlank() }
            val reasoningText = ModelRules.reasoningDisplayLabel(currentInstance, savedSelection, isJa)
            val metaText = listOfNotNull(providerText, reasoningText).joinToString(" · ")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("model-picker-current-summary")
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (isJa) "現在" else "Current",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTint,
                )
                Text(
                    text = savedSelection.model,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            placeholder = {
                Text(
                    text = if (isJa) "プロバイダ・モデルを検索" else "Search providers or models",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = if (isJa) "クリア" else "Clear",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        if (!modelsLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        } else {
            val modelNote = if (hasCurrentModel) {
                ModelRules.note(botBusy, currentInstance, isJa)
            } else {
                null
            }
            modelNote?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryTint,
                )
            }

            val reasoningChoices = if (hasCurrentModel && allowReasoningOnly) {
                ModelRules.reasoningChoices(currentInstance, savedSelection, isJa)
            } else {
                emptyList()
            }
            if (reasoningChoices.isNotEmpty()) {
                Text(
                    text = strings.reasoningLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryTint,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    reasoningChoices.forEach { choice ->
                        val selected = if (choice.value == null) {
                            savedSelection.effort.isNullOrEmpty() && savedSelection.variant.isNullOrEmpty()
                        } else if (choice.isVariant) {
                            savedSelection.variant == choice.value
                        } else {
                            savedSelection.effort == choice.value
                        }
                        val nextSelection = if (choice.isVariant) {
                            savedSelection.copy(effort = null, variant = choice.value)
                        } else {
                            savedSelection.copy(effort = choice.value, variant = null)
                        }
                        val canSend = ModelRules.canApply(
                            loaded = modelsLoaded,
                            botBusy = botBusy,
                            instance = currentInstance,
                            draft = nextSelection,
                            saved = savedSelection,
                        )
                        val enabled = canSend || selected
                        Box(
                            modifier = Modifier
                                .testTag("reasoning-option-${choice.value ?: "default"}")
                                .alpha(if (enabled) 1f else 0.45f)
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .clickable(enabled = enabled) {
                                    if (!canSend) return@clickable
                                    onSelect(nextSelection, false)
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = choice.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val baseChoices = ModelRules.instanceChoices(instances, savedSelection)
            if (baseChoices.isEmpty()) {
                Text(
                    text = ModelRules.noneAvailable(isJa),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryTint,
                    modifier = Modifier.padding(bottom = 28.dp),
                )
            } else {
                val filtered = ModelRules.filterInstanceModels(instances, savedSelection, query, excludedKeys)
                if (filtered.isEmpty()) {
                    val emptyMessage = if (query.isNotBlank()) {
                        if (isJa) "該当するモデルがありません" else "No matching models"
                    } else {
                        if (isJa) "追加できるモデルがありません" else "No models available to add"
                    }
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                        modifier = Modifier.padding(top = 12.dp, bottom = 28.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .testTag("model-picker-list"),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        filtered.forEach { (inst, models) ->
                            item(key = "header-${inst.instanceId}") {
                                Text(
                                    text = ModelRules.instanceLabel(inst, isJa),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = secondaryTint,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                )
                            }
                            items(
                                items = models,
                                key = { choice -> "model-${inst.instanceId}-${choice.id}" },
                            ) { choice ->
                                val isSelected = hasCurrentModel &&
                                    savedSelection.instanceId == inst.instanceId &&
                                    savedSelection.model == choice.id
                                val nextSelection = ModelRules.selectionForModel(inst, choice.id, savedSelection)
                                val canSend = ModelRules.canApply(
                                    loaded = modelsLoaded,
                                    botBusy = botBusy,
                                    instance = inst,
                                    draft = nextSelection,
                                    saved = savedSelection,
                                )
                                val rowEnabled = canSend || isSelected
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = MIN_TOUCH_TARGET)
                                        .alpha(if (rowEnabled) 1f else 0.45f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                                            else Color.Transparent,
                                        )
                                        .clickable(enabled = rowEnabled) {
                                            if (!canSend) {
                                                onDismiss()
                                                return@clickable
                                            }
                                            onSelect(nextSelection, true)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = choice.id,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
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
