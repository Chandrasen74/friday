package com.friday.assistant.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ApiProviderPreset
import com.friday.assistant.data.ApiThinkingSupport
import com.friday.assistant.data.InferenceMode
import com.friday.assistant.ui.ChatUiState
import com.friday.assistant.ui.theme.CyanBorderGlow
import com.friday.assistant.ui.theme.LegacyOnPrimaryDark
import com.friday.assistant.ui.theme.ObsidianSurfaceElevated
import com.friday.assistant.ui.theme.ObsidianVoid
import com.friday.assistant.ui.theme.SpecularHighlightSubtle
import com.friday.assistant.ui.theme.StarkCyanPrimary
import com.friday.assistant.ui.theme.TextPrimary
import com.friday.assistant.ui.theme.TextSecondary
import com.friday.assistant.ui.theme.TelemetryAmber
import java.net.URI

private enum class ModelPickerScope { ALL, LOCAL, CLOUD }

private data class ModelPickerItem(
    val providerId: ApiProviderId?,
    val providerName: String,
    val providerHost: String,
    val modelId: String,
    val displayName: String,
    val isLocal: Boolean
)

private data class ModelPickerGroup(
    val key: String,
    val providerId: ApiProviderId?,
    val providerName: String,
    val providerHost: String,
    val logo: com.friday.assistant.data.ApiProviderLogo?,
    val requiresKey: Boolean,
    val hasKey: Boolean,
    val items: List<ModelPickerItem>
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ModelPickerSheet(
    state: ChatUiState,
    isGenerating: Boolean,
    sheetState: androidx.compose.material3.SheetState,
    onDismissRequest: () -> Unit,
    onSelectLocal: (String) -> Unit,
    onSelectModel: (ApiProviderId, String) -> Unit,
    onThinkingChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onAddKeyForProvider: (ApiProviderId) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(ModelPickerScope.ALL) }
    val focusManager = LocalFocusManager.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape screens are short (about 320dp tall), so a 92 percent cap plus
    // fixed chrome and a 112dp list minimum overflowed and clipped the
    // Settings/Add-key actions. In landscape use nearly the full height,
    // tighter chrome spacing, and a smaller list minimum.
    val maxSheetHeight = if (isLandscape) {
        (configuration.screenHeightDp * 0.98f).dp
    } else {
        minOf(400.dp, (configuration.screenHeightDp * 0.92f).dp)
    }
    val listMinHeight = if (isLandscape) 64.dp else 112.dp
    val chromeSpacer = if (isLandscape) 6.dp else 10.dp
    val localModelId = state.modelStatus.resolvedPath
        ?: state.modelPathInput.takeIf { it.isNotBlank() }
        ?: ""

    val groups = remember(state.apiConfig, state.inferenceMode, state.availableModels, localModelId, query, scope) {
        buildModelPickerGroups(state, localModelId, query, scope)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = ObsidianVoid
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Model and provider",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            if (isGenerating) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Changes apply to the next message",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryAmber
                )
            }
            Spacer(Modifier.height(chromeSpacer))
            ModelSearchField(
                query = query,
                onQueryChange = { query = it },
                focusManager = focusManager
            )
            Spacer(Modifier.height(chromeSpacer))
            ModelScopeRow(
                selected = scope,
                onSelected = { scope = it }
            )
            Spacer(Modifier.height(chromeSpacer))
            ThinkingControl(
                state = state,
                scope = scope,
                isGenerating = isGenerating,
                onThinkingChange = onThinkingChange
            )
            if (state.localModelLoadPendingPath != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Loading local model...",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryAmber
                )
            }
            state.localModelLoadMessage?.let { message ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryAmber
                )
            }
            Spacer(Modifier.height(if (isLandscape) 4.dp else 8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = listMinHeight, max = maxSheetHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianSurfaceElevated)
                        .border(1.dp, CyanBorderGlow, RoundedCornerShape(12.dp))
                        .clickable { onOpenSettings() }
                        .semantics(mergeDescendants = true) {
                            contentDescription = "Add API key or manage provider in Settings"
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Add API key or manage provider in Settings",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
                groups.forEach { group ->
                    ProviderGroupHeader(
                        group = group,
                        onAddKeyForProvider = onAddKeyForProvider
                    )
                    if (group.items.isEmpty()) {
                        Text(
                            text = if (group.providerId == ApiProviderId.CUSTOM) {
                                "No preset models. Set model in Settings"
                            } else {
                                "No models available for this provider"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        )
                    } else {
                        group.items.forEach { item ->
                            ModelPickerRow(
                                item = item,
                                selected = if (item.isLocal) {
                                    // Only a successfully loaded model is selected: the
                                    // resolved path must match, never just the typed
                                    // or persisted path input.
                                    state.inferenceMode == InferenceMode.LOCAL &&
                                        state.modelStatus.isReady &&
                                        !state.modelStatus.isLoading &&
                                        state.modelStatus.resolvedPath == item.modelId
                                } else {
                                    state.inferenceMode == InferenceMode.REMOTE_API &&
                                        state.apiConfig.providerId == item.providerId &&
                                        state.apiConfig.model == item.modelId
                                },
                                enabled = true,
                                localBackendLabel = if (state.useGpu) "OFFLINE · GPU" else "OFFLINE · CPU",
                                onClick = {
                                    if (item.isLocal) {
                                        onSelectLocal(item.modelId)
                                    } else if (item.providerId != null) {
                                        onSelectModel(item.providerId, item.modelId)
                                    }
                                }
                            )
                        }
                    }
                }
                if (state.apiConfig.providerId == ApiProviderId.CUSTOM && state.apiConfig.model.isNotBlank()) {
                    Text(
                        text = "Current custom model: ${state.apiConfig.model}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ModelSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focusManager: FocusManager
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianSurfaceElevated)
            .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(StarkCyanPrimary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Search models" }
        )
    }
}

@Composable
private fun ModelScopeRow(
    selected: ModelPickerScope,
    onSelected: (ModelPickerScope) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelPickerScope.entries.forEach { scope ->
            val isSelected = scope == selected
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isSelected) StarkCyanPrimary else ObsidianSurfaceElevated)
                    .border(
                        1.dp,
                        if (isSelected) CyanBorderGlow else SpecularHighlightSubtle,
                        RoundedCornerShape(999.dp)
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelected(scope) }
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = isSelected
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = LegacyOnPrimaryDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = when (scope) {
                        ModelPickerScope.ALL -> "All"
                        ModelPickerScope.LOCAL -> "Local"
                        ModelPickerScope.CLOUD -> "Cloud"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) LegacyOnPrimaryDark else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ThinkingControl(
    state: ChatUiState,
    scope: ModelPickerScope,
    isGenerating: Boolean,
    onThinkingChange: (Boolean) -> Unit
) {
    // Thinking is a cloud-only setting stored in the remote apiConfig. Never
    // show it for the Local scope or while the selected target is a local
    // model, otherwise it reads and writes cloud state that has no effect.
    if (scope == ModelPickerScope.LOCAL || state.inferenceMode != InferenceMode.REMOTE_API) {
        return
    }
    val support = state.selectedThinkingSupport
    val enabled = support != ApiThinkingSupport.NONE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianSurfaceElevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Thinking",
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Text(
                text = when {
                    support == ApiThinkingSupport.NONE -> "Not supported for this provider and model"
                    state.apiConfig.thinkingEnabled -> "Enabled for the next remote request"
                    else -> "Adds provider-native reasoning controls"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Switch(
            checked = state.apiConfig.thinkingEnabled,
            onCheckedChange = onThinkingChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "Thinking" }
        )
    }
}

@Composable
private fun ProviderGroupHeader(
    group: ModelPickerGroup,
    onAddKeyForProvider: (ApiProviderId) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(ObsidianVoid)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        group.logo?.let { logo ->
            ProviderLogo(logo = logo, size = 28.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.providerName,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary
            )
            if (group.providerHost.isNotBlank()) {
                Text(
                    text = group.providerHost,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (group.requiresKey && !group.hasKey) {
            Text(
                text = "Add key",
                style = MaterialTheme.typography.labelMedium,
                color = TelemetryAmber,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        group.providerId?.let { providerId -> onAddKeyForProvider(providerId) }
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Add API key for ${group.providerName}"
                        role = Role.Button
                    }
            )
        }
    }
}

@Composable
private fun ModelPickerRow(
    item: ModelPickerItem,
    selected: Boolean,
    enabled: Boolean,
    localBackendLabel: String,
    onClick: () -> Unit
) {
    val thinkingSupported = item.providerId?.let { providerId ->
        ApiProviderCatalog.thinkingSupport(
            providerId = providerId,
            baseUrl = ApiProviderCatalog.preset(providerId).baseUrl,
            model = item.modelId
        ) != ApiThinkingSupport.NONE
    } == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) StarkCyanPrimary.copy(alpha = 0.14f) else Color.Transparent)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.displayName}, ${item.modelId}, provider ${item.providerName}"
                role = Role.RadioButton
                this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = if (enabled) onClick else null,
            enabled = enabled
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.modelId,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (item.isLocal) {
            Text(
                text = localBackendLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryAmber,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        } else if (thinkingSupported) {
            Text(
                text = "Thinking",
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryAmber,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = StarkCyanPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun buildModelPickerGroups(
    state: ChatUiState,
    localModelId: String,
    query: String,
    scope: ModelPickerScope
): List<ModelPickerGroup> {
    val normalizedQuery = query.trim().lowercase()
    val groups = mutableListOf<ModelPickerGroup>()

    if (scope != ModelPickerScope.CLOUD) {
        val localPaths = (listOf(localModelId) + state.availableModels)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val localItems = localPaths.map { path ->
            ModelPickerItem(
                providerId = null,
                providerName = "Local model",
                providerHost = "On-device LiteRT-LM",
                modelId = path,
                displayName = path.substringAfterLast('/'),
                isLocal = true
            )
        }.filter { item ->
            normalizedQuery.isBlank() ||
                item.displayName.lowercase().contains(normalizedQuery) ||
                item.modelId.lowercase().contains(normalizedQuery) ||
                "local".contains(normalizedQuery) ||
                "offline".contains(normalizedQuery)
        }
        if (localItems.isNotEmpty()) {
            groups += ModelPickerGroup(
                key = "local",
                providerId = null,
                providerName = "Local On-Device",
                providerHost = "On-device LiteRT-LM",
                logo = null,
                requiresKey = false,
                hasKey = true,
                items = localItems
            )
        }
    }

    if (scope != ModelPickerScope.LOCAL) {
        ApiProviderCatalog.presets.forEach { preset ->
            val providerMatches = normalizedQuery.isBlank() ||
                preset.displayName.lowercase().contains(normalizedQuery) ||
                preset.baseUrl.lowercase().contains(normalizedQuery)
            val modelItems = preset.suggestedModels.map { modelId ->
                ModelPickerItem(
                    providerId = preset.id,
                    providerName = preset.displayName,
                    providerHost = hostFor(preset.baseUrl),
                    modelId = modelId,
                    displayName = ApiProviderCatalog.friendlyModelName(preset.id, modelId),
                    isLocal = false
                )
            }.filter { item ->
                normalizedQuery.isBlank() ||
                    providerMatches ||
                    item.displayName.lowercase().contains(normalizedQuery) ||
                    item.modelId.lowercase().contains(normalizedQuery)
            }
            val currentCustomModel = if (preset.id == ApiProviderId.CUSTOM) state.apiConfig.model.trim() else ""
            val customItem = if (currentCustomModel.isNotBlank()) {
                listOf(
                    ModelPickerItem(
                        providerId = preset.id,
                        providerName = preset.displayName,
                        providerHost = hostFor(state.apiConfig.baseUrl),
                        modelId = currentCustomModel,
                        displayName = ApiProviderCatalog.friendlyModelName(preset.id, currentCustomModel),
                        isLocal = false
                    )
                )
            } else {
                emptyList()
            }
            val allItems = customItem + modelItems
            val visibleItems = if (preset.id == ApiProviderId.CUSTOM) {
                allItems.filter { item ->
                    normalizedQuery.isBlank() ||
                        item.displayName.lowercase().contains(normalizedQuery) ||
                        item.modelId.lowercase().contains(normalizedQuery) ||
                        providerMatches
                }
            } else {
                modelItems
            }
            if (visibleItems.isNotEmpty() || (preset.id == ApiProviderId.CUSTOM && normalizedQuery.isBlank())) {
                groups += ModelPickerGroup(
                    key = preset.id.name,
                    providerId = preset.id,
                    providerName = preset.displayName,
                    providerHost = if (preset.id == ApiProviderId.CUSTOM) hostFor(state.apiConfig.baseUrl) else hostFor(preset.baseUrl),
                    logo = preset.logo,
                    requiresKey = preset.id != ApiProviderId.CUSTOM,
                    hasKey = state.apiConfig.providerId == preset.id && state.apiConfig.apiKey.isNotBlank(),
                    items = visibleItems
                )
            }
        }
    }
    return groups
}

private fun hostFor(url: String): String {
    if (url.isBlank()) return ""
    return runCatching { URI(url).host }.getOrNull().orEmpty()
}
