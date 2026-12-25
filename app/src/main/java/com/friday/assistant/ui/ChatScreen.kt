package com.friday.assistant.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.ExperimentalComposeUiApi
import java.util.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.friday.assistant.R
import com.friday.assistant.agent.AgentAction
import com.friday.assistant.agent.AgentBridge
import com.friday.assistant.agent.AgentCommand
import com.friday.assistant.agent.AgentOnboardingPolicy
import com.friday.assistant.agent.AgentReadiness
import com.friday.assistant.agent.AgentSettingsStore
import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import com.friday.assistant.data.ChatSession
import com.friday.assistant.data.ChatTemplate
import com.friday.assistant.data.ConversationMatchField
import com.friday.assistant.data.ConversationSearchResult
import com.friday.assistant.data.InferenceMode
import com.friday.assistant.data.IncognitoPolicy
import com.friday.assistant.data.MemoryItem
import com.friday.assistant.data.ModelStatus
import com.friday.assistant.intents.QuickIntentParser
import com.friday.assistant.setup.StartupSetupStore
import com.friday.assistant.ui.theme.FridayDisplayFont
import com.friday.assistant.ui.screens.PreparingScreen
import com.friday.assistant.ui.screens.VoiceModeScreen
import com.friday.assistant.ui.screens.StartupSetupScreen
import com.friday.assistant.ui.screens.SettingsScreen
import com.friday.assistant.ui.screens.ActionButton
import com.friday.assistant.ui.telemetry.GenerationTelemetryCache
import com.friday.assistant.ui.telemetry.SavedGenerationMetrics
import com.friday.assistant.ui.theme.FridayHaptics
import com.friday.assistant.ui.theme.FridayMotion
import com.friday.assistant.ui.theme.ObsidianVoid
import com.friday.assistant.ui.components.TelemetryHeader
import com.friday.assistant.ui.components.TypingDots
import com.friday.assistant.ui.components.VoiceWaveform
import com.friday.assistant.ui.components.AgentTaskCard
import com.friday.assistant.ui.intro.LogoIntro
import com.friday.assistant.ui.theme.CyanBorderGlow
import com.friday.assistant.ui.theme.LegacyOnPrimaryDark
import com.friday.assistant.ui.theme.ObsidianBase
import com.friday.assistant.ui.components.ObsidianSurface
import com.friday.assistant.ui.components.TelemetryHudSheet
import com.friday.assistant.ui.components.ModelPickerSheet
import com.friday.assistant.ui.components.ProviderLogo
import com.friday.assistant.ui.components.plasmaStreamGlow
import com.friday.assistant.ui.theme.ObsidianSurface as ObsidianSurfaceColor
import com.friday.assistant.ui.theme.ObsidianSurfaceElevated
import com.friday.assistant.ui.theme.SpecularHighlightSubtle
import com.friday.assistant.ui.theme.StarkCyanDeep
import com.friday.assistant.ui.theme.StarkCyanMuted
import com.friday.assistant.ui.theme.StarkCyanPrimary
import com.friday.assistant.ui.theme.TelemetryCrimson
import com.friday.assistant.ui.theme.TelemetryAmber
import com.friday.assistant.ui.theme.TextPrimary
import com.friday.assistant.ui.theme.TextSecondary
import com.friday.assistant.ui.theme.TextTertiary
import com.friday.assistant.ui.theme.UserBubbleGradientBottom
import com.friday.assistant.ui.theme.UserBubbleGradientTop
import com.friday.assistant.ui.theme.rememberReducedMotion
import com.mikepenz.markdown.m3.Markdown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private sealed interface AppDestination {
    data object Preparing : AppDestination
    data object StartupSetup : AppDestination
    data object VoiceMode : AppDestination
    data object Chat : AppDestination
    data object Settings : AppDestination
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FridayApp(
    viewModel: ChatViewModel,
    wakeWordRequest: Boolean = false,
    onWakeWordRequestHandled: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val startupSetupContext = LocalContext.current
    val startupSetupStore = remember { StartupSetupStore(startupSetupContext) }
    var startupSetupDone by remember { mutableStateOf(startupSetupStore.isDone()) }
    val destination = when {
        state.bundledCopyProgress != null -> AppDestination.Preparing
        !startupSetupDone -> AppDestination.StartupSetup
        state.voiceModeOpen -> AppDestination.VoiceMode
        state.settingsOpen -> AppDestination.Settings
        else -> AppDestination.Chat
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    // Same durable store the chat surface writes to; cleared alongside the
    // chat-management actions so wiped history leaves no orphaned metrics.
    val telemetryCache = remember { GenerationTelemetryCache.getInstance(context) }
    // First-run agent guide state. Preference keys and the prompt decision live
    // in AgentSettingsStore and AgentOnboardingPolicy; this screen only reads
    // them and refreshes readiness when the app resumes (e.g. back from
    // Android Accessibility settings).
    val agentSettingsStore = remember { AgentSettingsStore(context) }
    var onboardingAcknowledged by remember { mutableStateOf(agentSettingsStore.onboardingAcknowledged()) }
    // Observed live so agent readiness follows service binds/unbinds while the
    // screen stays open, not only the value read on first composition/resume.
    val agentServiceConnected by AgentBridge.serviceConnected.collectAsStateWithLifecycle()
    var agentConfirmSensitive by remember { mutableStateOf(agentSettingsStore.confirmSensitiveActions()) }
    val onboardingLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(onboardingLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onboardingAcknowledged = agentSettingsStore.onboardingAcknowledged()
                agentConfirmSensitive = agentSettingsStore.confirmSensitiveActions()
            }
        }
        onboardingLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { onboardingLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun acknowledgeAgentOnboarding() {
        agentSettingsStore.setOnboardingAcknowledged(true)
        onboardingAcknowledged = true
    }
    fun openAccessibilitySettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure {
                Toast.makeText(context, "Could not open Accessibility settings", Toast.LENGTH_SHORT).show()
            }
    }
    val agentReadiness = AgentReadiness(
        accessibilityConnected = agentServiceConnected,
        agentEnabled = state.agentModeEnabled,
        modelReady = state.agentModelReady,
        confirmSensitiveActions = agentConfirmSensitive
    )
    val showAgentOnboarding = state.bundledCopyProgress == null &&
        startupSetupDone &&
        AgentOnboardingPolicy.shouldPrompt(onboardingAcknowledged, agentReadiness)

    var speechListening by remember { mutableStateOf(false) }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        speechListening = false
        if (state.voiceModeOpen) viewModel.openVoiceMode(false)
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spoken.isNotBlank()) {
                val existing = state.input.trimEnd()
                viewModel.onInputChange(if (existing.isBlank()) spoken else "$existing\n$spoken")
            }
        }
    }
    fun launchSpeechInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to F.R.I.D.A.Y")
            }
            speechListening = true
            speechLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            speechListening = false
            Toast.makeText(context, "Speech recognition not available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(wakeWordRequest, state.bundledCopyProgress, startupSetupDone) {
        if (wakeWordRequest && state.bundledCopyProgress == null && startupSetupDone) {
            onWakeWordRequestHandled()
            launchSpeechInput()
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // Cold-boot hero: ChatScreen mounts underneath from frame 1 (inference,
    // database and flows run in parallel); the intro overlays and docks.
    // Played once per process launch; skipped while the bundled copy runs.
    var introFinished by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    var topBarLogoCenter by remember { mutableStateOf(IntOffset.Zero) }
    LaunchedEffect(state.bundledCopyProgress) {
        if (state.bundledCopyProgress != null) introFinished = true
    }

    AnimatedContent(
        targetState = destination,
        transitionSpec = {
            when {
                initialState == AppDestination.Preparing -> {
                    (
                        fadeIn(tween(FridayMotion.Medium, easing = FridayMotion.Emphasized)) +
                            scaleIn(
                                initialScale = 0.96f,
                                animationSpec = tween(FridayMotion.Medium, easing = FridayMotion.Emphasized)
                            )
                        ).togetherWith(fadeOut(tween(220)))
                }
                targetState == AppDestination.Settings -> {
                    (
                        slideInHorizontally(tween(360, easing = FridayMotion.Emphasized)) { it / 4 } +
                            fadeIn(tween(320))
                        ).togetherWith(
                            slideOutHorizontally(tween(360, easing = FridayMotion.Emphasized)) { -it / 12 } +
                                fadeOut(tween(260)) +
                                scaleOut(targetScale = 0.98f, animationSpec = tween(360, easing = FridayMotion.Emphasized))
                        )
                }
                else -> {
                    (
                        slideInHorizontally(tween(360, easing = FridayMotion.Emphasized)) { -it / 12 } +
                            fadeIn(tween(320)) +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(360, easing = FridayMotion.Emphasized))
                        ).togetherWith(
                            slideOutHorizontally(tween(360, easing = FridayMotion.Emphasized)) { it / 4 } +
                                fadeOut(tween(260))
                        )
                }
            }
        },
        label = "fridayAppRouter"
    ) { dest ->
        when (dest) {
            AppDestination.Preparing -> {
                state.bundledCopyProgress?.let { progress ->
                    PreparingScreen(progress = progress)
                }
            }
            AppDestination.StartupSetup -> {
                StartupSetupScreen(
                    viewModel = viewModel,
                    onDone = {
                        startupSetupStore.setDone(true)
                        startupSetupDone = true
                    }
                )
            }
            AppDestination.Chat -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = true,
                        scrimColor = Color.Transparent,
                        drawerContent = {
                            ModalDrawerSheet(
                                modifier = Modifier
                                    .width(320.dp)
                                    .fillMaxHeight()
                                    .drawWithCache {
                                        val hairlineX = size.width - 0.5f
                                        val hairlineStart = Offset(hairlineX, 0f)
                                        val hairlineEnd = Offset(hairlineX, size.height)
                                        val hairlineStroke = 1.dp.toPx()
                                        onDrawBehind {
                                            // Right-edge specular hairline
                                            drawLine(
                                                color = SpecularHighlightSubtle,
                                                start = hairlineStart,
                                                end = hairlineEnd,
                                                strokeWidth = hairlineStroke
                                            )
                                        }
                                    },
                                drawerContainerColor = ObsidianBase,
                                drawerTonalElevation = 0.dp
                            ) {
                                DrawerContent(
                                    state = state,
                                    onNewSession = {
                                        viewModel.newSession()
                                        scope.launch { drawerState.close() }
                                    },
                                    onNewIncognitoSession = {
                                        state.activeSession
                                            ?.takeIf { it.incognito }
                                            ?.messages
                                            ?.forEach { telemetryCache.remove(it.id) }
                                        viewModel.newIncognitoSession()
                                        scope.launch { drawerState.close() }
                                    },
                                    onSelectSession = {
                                        viewModel.selectSession(it)
                                        scope.launch { drawerState.close() }
                                    },
                                    onDeleteSession = { id ->
                                        state.sessions
                                            .firstOrNull { it.id == id }
                                            ?.takeIf { it.incognito }
                                            ?.messages
                                            ?.forEach { telemetryCache.remove(it.id) }
                                        viewModel.deleteSession(id)
                                    },
                                    onOpenTemplates = {
                                        viewModel.openTemplates(true)
                                        scope.launch { drawerState.close() }
                                    },
                                    onOpenSettings = {
                                        viewModel.toggleSettings(true)
                                        scope.launch { drawerState.close() }
                                    },
                                    onSessionSearchChange = viewModel::setSessionSearchQuery,
                                    onClearSessionSearch = viewModel::clearSessionSearch
                                )
                            }
                        }
                    ) {
                        DrawerDepthBox(drawerState = drawerState) {
                            ChatScreen(
                                state = state,
                                onMenu = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    scope.launch { drawerState.open() }
                                },
                                onNew = { viewModel.newSession() },
                                onInputChange = viewModel::onInputChange,
                                onSend = {
                                    val trimmedInput = state.input.trim()
                                    val isAgentRequest = state.agentModeEnabled || AgentCommand.isCommand(trimmedInput) || trimmedInput.startsWith("/browser ")
                                    val isQuickIntent = !isAgentRequest && state.editingMessageId == null && QuickIntentParser.parse(trimmedInput) != null
                                    if (state.remoteApiKeyRequired && !isAgentRequest && !isQuickIntent) {
                                        Toast.makeText(
                                            context,
                                            "Add an API key for ${state.selectedApiProvider.displayName} in Settings before sending.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        viewModel.toggleSettings(true)
                                    } else {
                                        viewModel.sendMessage()
                                    }
                                },
                                onStop = viewModel::stopGeneration,
                                onRegenerate = viewModel::regenerateLastResponse,
                                onEditMessage = viewModel::startEditMessage,
                                onMic = { launchSpeechInput() },
                                onSpeakMessage = viewModel::speakMessage,
                                onLogoPositioned = { topBarLogoCenter = it },
                                onOpenSettings = { viewModel.toggleSettings(true) },
                                onSelectApiProvider = viewModel::selectApiProvider,
                                onSelectApiProviderModel = viewModel::selectApiProviderModel,
                                onAddKeyForProvider = viewModel::prepareAddKeyForProvider,
                                onPrepareRemoteSettings = viewModel::prepareRemoteSettings,
                                onSelectLocalMode = viewModel::selectLocalMode,
                                onSelectLocalModel = viewModel::selectLocalModel,
                                onApiThinkingChange = viewModel::onApiThinkingChange,
                                onCancelEdit = viewModel::cancelEdit,
                                onDiscardIncognito = viewModel::discardIncognitoSession,
                                onApplyTemplate = viewModel::applyTemplate,
                                onTemplateSearchChange = viewModel::setTemplateSearchQuery,
                                onCloseTemplates = { viewModel.openTemplates(false) },
                                onEditTemplate = viewModel::setEditingTemplate,
                                onNewTemplate = viewModel::openNewTemplateEditor,
                                onCreateTemplate = { title, body, description ->
                                    viewModel.createTemplate(title, body, description)
                                },
                                onUpdateTemplate = { id, title, body, description ->
                                    viewModel.updateTemplate(id, title, body, description)
                                },
                                onDeleteTemplate = viewModel::deleteTemplate,
                                onToggleAgentMode = { viewModel.setAgentMode(!state.agentModeEnabled) }
                            )
                        }
                    }
                    if (!introFinished) {
                        LogoIntro(
                            dockTarget = topBarLogoCenter,
                            reducedMotion = reducedMotion,
                            onFinish = { introFinished = true }
                        )
                    }
                }
            }
            AppDestination.VoiceMode -> {
                VoiceModeScreen(
                    state = state,
                    listening = speechListening,
                    onStartListening = { launchSpeechInput() },
                    onStopSpeaking = { viewModel.stopSpeaking() },
                    onClose = { viewModel.openVoiceMode(false) }
                )
            }
            AppDestination.Settings -> {
                SettingsScreen(
                    state = state,
                    onBack = { viewModel.toggleSettings(false) },
                    onOpenChatsStorage = { viewModel.openChatsStorage(true) },
                    onOpenPersonaMemory = { viewModel.openPersonaMemory(true) },
                    onOpenAgentSetup = { viewModel.openAgentSetup(true) },
                    onPathChange = viewModel::onModelPathChange,
                    onGpuChange = viewModel::onUseGpuChange,
                    onLoad = viewModel::loadModel,
                    onUnload = viewModel::unloadModel,
                    onInferenceModeChange = viewModel::onInferenceModeChange,
                    onApiBaseUrlChange = viewModel::onApiBaseUrlChange,
                    onApiKeyChange = viewModel::onApiKeyChange,
                    onApiModelChange = viewModel::onApiModelChange,
                    onApiProviderSelect = viewModel::selectApiProvider,
                    onApiThinkingChange = viewModel::onApiThinkingChange,
                    onSpeakRepliesChange = viewModel::onSpeakRepliesChange,
                    onTtsSpeechRateChange = viewModel::onTtsSpeechRateChange,
                    onTtsPitchChange = viewModel::onTtsPitchChange,
                    onTtsLanguageChange = viewModel::onTtsLanguageChange,
                    onPreviewTtsVoice = viewModel::previewTtsVoice,
                    onWakeWordChange = viewModel::setWakeWordEnabled,
                    onOpenVoiceMode = { viewModel.openVoiceMode(true) },
                    onOpenStartupSetup = { startupSetupDone = false },
                    onTestApi = viewModel::testApiEndpoint,
                    onRefreshModels = viewModel::refreshAvailableModels,
                    onBackPersona = { viewModel.openPersonaMemory(false) },
                    onBackChats = { viewModel.openChatsStorage(false) },
                    onBackAgent = { viewModel.closeAgentSetup() },
                    onClearCurrentChat = { onResult ->
                        val messageIds = state.activeSession?.messages?.map { it.id }.orEmpty()
                        viewModel.clearCurrentSession { succeeded ->
                            if (succeeded) {
                                messageIds.forEach(telemetryCache::remove)
                            }
                            onResult(succeeded)
                        }
                    },
                    onClearAllChats = { onResult ->
                        viewModel.clearAllChats { succeeded ->
                            if (succeeded) {
                                telemetryCache.clearAll()
                            }
                            onResult(succeeded)
                        }
                    },
                    onExportChats = viewModel::exportChatsJson,
                    onImportChats = viewModel::importChatsJson,
                    onRenameSession = viewModel::renameSession,
                    onPersonaPromptChange = viewModel::onPersonaPromptChange,
                    onResetPersonaPrompt = viewModel::resetPersonaPrompt,
                    onUseMemoriesChange = viewModel::onUseMemoriesChange,
                    onAddMemory = viewModel::addMemory,
                    onUpdateMemory = viewModel::updateMemory,
                    onDeleteMemory = viewModel::deleteMemory,
                    onClearMemories = viewModel::clearMemories,
                    onApproveMemory = viewModel::approveMemory,
                    onDiscardMemory = viewModel::discardMemory,
                    onApproveAllMemories = viewModel::approveAllMemories,
                    onExtractMemories = viewModel::extractMemoriesFromCurrentChat
                )
            }
        }
    }

    // Sensitive agent action awaiting approval. Hoisted to the app root so
    // the dialog shows over every destination (Chat, Settings, Preparing):
    // a pending confirmation must never be invisible while the user
    // navigates away. Dismissing the dialog denies the action, matching the
    // conservative default; the agent run stops on the failed step either
    // way the user answers. Resolution carries the request id, so a tap on
    // a stale dialog can never answer a newer request.
    state.agentConfirmation?.let { confirmation ->
        val needsTypedPayloadNote = confirmation.action is AgentAction.TypeText
        AlertDialog(
            onDismissRequest = { viewModel.resolveAgentConfirmation(confirmation.id, false) },
            title = { Text("Review agent action") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (confirmation.goal.isNotBlank()) {
                        Text(
                            text = "Task: ${confirmation.goal}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    Text(
                        text = confirmation.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    if (confirmation.explanation.isNotBlank()) {
                        Text(
                            text = confirmation.explanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    if (needsTypedPayloadNote) {
                        Text(
                            text = "The typed text is hidden here because it may be private.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    Text(
                        text = "Allow once runs only this action. Deny and stop cancels the task.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
            },
            confirmButton = {
                // contentDescription supplements (includes) the visible label
                // rather than replacing it, so TalkBack still announces
                // "Allow once" plus the consequence.
                TextButton(
                    onClick = { viewModel.resolveAgentConfirmation(confirmation.id, true) },
                    modifier = Modifier.semantics { contentDescription = "Allow once, run this action" }
                ) { Text("Allow once") }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.resolveAgentConfirmation(confirmation.id, false) },
                    modifier = Modifier.semantics { contentDescription = "Deny and stop, cancel this task" }
                ) { Text("Deny and stop") }
            }
        )
    }

    if (showAgentOnboarding) {
        AlertDialog(
            onDismissRequest = { acknowledgeAgentOnboarding() },
            title = { Text("Set up screen control") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Agent tasks can read the visible screen and tap or type in apps. " +
                            "Nothing is blocked: you can keep chatting and set this up later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    AgentReadinessRow(
                        label = "Accessibility service",
                        value = if (agentReadiness.accessibilityConnected) "Connected" else "Not connected",
                        ready = agentReadiness.accessibilityConnected
                    )
                    if (!agentReadiness.accessibilityConnected) {
                        TextButton(onClick = { openAccessibilitySettings() }) {
                            Text("Open Accessibility settings")
                        }
                    }
                    AgentReadinessRow(
                        label = "Agent switch",
                        value = if (agentReadiness.agentEnabled) "On" else "Off",
                        ready = agentReadiness.agentEnabled,
                        icon = Icons.Default.SmartToy
                    )
                    AgentReadinessRow(
                        label = "Model / provider",
                        value = if (agentReadiness.modelReady) "Ready" else "Not ready",
                        ready = agentReadiness.modelReady
                    )
                    if (!agentReadiness.modelReady) {
                        Text(
                            text = "Choose a working local model or remote provider in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    AgentReadinessRow(
                        label = "Sensitive actions",
                        value = if (agentReadiness.confirmSensitiveActions) "Ask first" else "Run without asking",
                        ready = agentReadiness.confirmSensitiveActions
                    )
                    Text(
                        text = "Type a goal after /agent, for example /agent open Settings and turn on Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    acknowledgeAgentOnboarding()
                    viewModel.toggleSettings(true)
                    viewModel.openAgentSetup(true)
                }) { Text("Review agent setup") }
            },
            dismissButton = {
                TextButton(onClick = { acknowledgeAgentOnboarding() }) { Text("Not now") }
            }
        )
    }
}

/**
 * One read-only readiness row in the first-run agent guide: a label on the
 * left and a colour-coded status on the right so the user can see exactly
 * which setup step is still missing.
 */
@Composable
private fun AgentReadinessRow(
    label: String,
    value: String,
    ready: Boolean,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = if (ready) StarkCyanPrimary else TelemetryAmber
        )
    }
}

/**
 * Scales and rounds the scaffold content behind the modal drawer while it
 * opens, with an ObsidianVoid depth scrim replacing the default drawer scrim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerDepthBox(
    drawerState: DrawerState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val drawerWidthPx = remember(density) { with(density) { 320.dp.toPx() } }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val raw = drawerState.currentOffset / drawerWidthPx
                val fraction = if (raw.isNaN()) 0f else raw.coerceIn(0f, 1f)
                scaleX = lerp(1f, 0.965f, fraction)
                scaleY = lerp(1f, 0.965f, fraction)
                shape = RoundedCornerShape(lerp(0f, 24f, fraction).dp)
                clip = true
            }
            .drawWithContent {
                drawContent()
                val raw = drawerState.currentOffset / drawerWidthPx
                val fraction = if (raw.isNaN()) 0f else raw.coerceIn(0f, 1f)
                if (fraction > 0.01f) {
                    drawRect(ObsidianVoid.copy(alpha = 0.55f * fraction))
                }
            }
    ) {
        content()
    }
}

@Composable
private fun DrawerContent(
    state: ChatUiState,
    onNewSession: () -> Unit,
    onNewIncognitoSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenSettings: () -> Unit,
    onSessionSearchChange: (String) -> Unit,
    onClearSessionSearch: () -> Unit
) {
    var sessionPendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val pending = sessionPendingDelete?.let { id -> state.sessions.firstOrNull { it.id == id } }
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { sessionPendingDelete = null },
            title = { Text("Delete chat?") },
            text = { Text("Delete \"${pending.title}\"? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    val id = pending.id
                    sessionPendingDelete = null
                    onDeleteSession(id)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { sessionPendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 320.dp)
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.friday_logo_blue),
                    contentDescription = "F.R.I.D.A.Y logo",
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "F.R.I.D.A.Y",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFamily = FridayDisplayFont),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onNewSession) {
                Icon(Icons.Default.Add, contentDescription = "New session", tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        Spacer(Modifier.height(8.dp))
        StatusPill(status = state.modelStatus)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onNewIncognitoSession() }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text("New incognito chat", color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(8.dp))

        Text(
            text = "Sessions",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
        OutlinedTextField(
            value = state.sessionSearchQuery,
            onValueChange = onSessionSearchChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search chats") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.sessionSearchQuery.isNotEmpty()) {
                    IconButton(onClick = onClearSessionSearch) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            }
        )
        Spacer(Modifier.height(8.dp))

        val visibleSessions = if (state.sessionSearchQuery.isBlank()) {
            state.sessions
        } else {
            state.sessionSearchResults.mapNotNull { result ->
                state.sessions.firstOrNull { it.id == result.sessionId }
            }
        }
        val searchResults = state.sessionSearchResults.associateBy { it.sessionId }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(visibleSessions, key = { it.id }) { session ->
                SessionRow(
                    session = session,
                    selected = session.id == state.activeSessionId,
                    searchResult = if (state.sessionSearchQuery.isBlank()) null else searchResults[session.id],
                    onSelect = { onSelectSession(session.id) },
                    onDelete = { sessionPendingDelete = session.id }
                )
            }
            if (state.sessionSearchQuery.isNotBlank() && visibleSessions.isEmpty()) {
                item {
                    Text(
                        text = "No matching chats",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenTemplates() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text("Chat templates", color = MaterialTheme.colorScheme.onSurface)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenSettings() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text("Settings", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun SessionRow(
    session: ChatSession,
    selected: Boolean,
    searchResult: ConversationSearchResult?,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) StarkCyanMuted else Color.Transparent)
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) StarkCyanPrimary else Color.Transparent)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
            )
            val detailText = when {
                searchResult != null && searchResult.matchedField == ConversationMatchField.MESSAGE ->
                    "${searchResult.matchCount} matches: ${searchResult.snippet}"
                searchResult != null -> "${searchResult.matchCount} matches"
                session.incognito -> "Incognito, not saved"
                else -> "${session.messages.size} messages"
            }
            Text(
                text = detailText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.DeleteOutline,
                contentDescription = "Delete session",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusPill(status: ModelStatus) {
    val color = when {
        status.isLoading -> MaterialTheme.colorScheme.secondary
        status.isReady -> MaterialTheme.colorScheme.primary
        status.lastError != null -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(
            text = status.statusText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private const val CHAT_LAYOUT_READY_TIMEOUT_MS = 5_000L
private const val MODEL_PICKER_IME_SETTLE_TIMEOUT_MS = 2_500L
private const val MODEL_PICKER_IME_POLL_INTERVAL_MS = 50L
private const val MODEL_PICKER_IME_FOCUS_RECOVERY_TIMEOUT_MS = 1_000L
private const val MODEL_PICKER_FOCUS_SETTLE_DELAY_MS = 120L

/**
 * Wait for the IME inset to reach exactly zero before presenting the model
 * picker. A timeout abandons the transition and leaves the picker closed,
 * which is safer than presenting a sheet over a keyboard inset that never
 * settled. The timeout callback restores keyboard or switch users to the
 * model chip so the activation is not silently lost.
 */
internal suspend fun waitForZeroImeInset(
    currentImeInsetPx: () -> Int,
    timeoutMs: Long = MODEL_PICKER_IME_SETTLE_TIMEOUT_MS,
    pollIntervalMs: Long = MODEL_PICKER_IME_POLL_INTERVAL_MS,
    onTimeout: suspend () -> Unit = {}
): Boolean {
    val settled = withTimeoutOrNull(timeoutMs) {
        while (currentImeInsetPx() > 0) {
            delay(pollIntervalMs)
        }
        true
    } == true
    if (!settled) onTimeout()
    return settled
}

/**
 * Restore focus after the IME has actually stopped occupying the window. A
 * focus request made while the hide animation is still active can be cleared
 * by the IME when that animation completes.
 */
internal suspend fun restoreFocusAfterImeSettles(
    currentImeInsetPx: () -> Int,
    requestFocus: () -> Unit,
    timeoutMs: Long = MODEL_PICKER_IME_FOCUS_RECOVERY_TIMEOUT_MS,
    pollIntervalMs: Long = MODEL_PICKER_IME_POLL_INTERVAL_MS
) {
    withTimeoutOrNull(timeoutMs) {
        while (currentImeInsetPx() > 0) {
            delay(pollIntervalMs)
        }
        true
    }
    delay(MODEL_PICKER_FOCUS_SETTLE_DELAY_MS)
    requestFocus()
}

/**
 * Hide the picker sheet without converting coroutine cancellation into an
 * ordinary failure. Cancellation must stop the close flow so callbacks after
 * the hide cannot run on a cancelled scope.
 */
internal suspend fun hidePickerSheetSafely(hide: suspend () -> Unit) {
    try {
        hide()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        // The sheet may already be gone. The caller can still finish closing.
    }
}

private data class ChatViewportSnapshot(
    val isScrolling: Boolean,
    val isDragged: Boolean,
    val firstVisibleIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val isNearBottom: Boolean,
    val hasScrollableOverflow: Boolean,
    val viewportSize: IntSize,
    val programmaticScrollVersion: Long,
    val isProgrammaticScrollActive: Boolean,
    val userInputScrollVersion: Long,
    val contentRevision: ChatContentRevision
)

private data class ChatListLayoutSnapshot(
    val itemCount: Int,
    val viewportSize: IntSize,
    val visibleMessageIds: Set<String>
)

private fun chatBottomItemIndex(messageCount: Int): Int = messageCount + 1

internal data class ChatLatestMessageRevision(
    val id: String,
    val content: String
)

internal fun latestChatMessageRevision(messages: List<ChatMessage>): ChatLatestMessageRevision? {
    val latest = messages.lastOrNull() ?: return null
    return ChatLatestMessageRevision(id = latest.id, content = latest.content)
}

internal fun hasLatestChatMessageChanged(
    previous: ChatLatestMessageRevision?,
    current: ChatLatestMessageRevision?
): Boolean = previous != current

internal fun requiresChatSessionAnchor(
    initializedSessionId: String,
    currentSessionId: String,
    pendingAnchorSessionId: String?
): Boolean = initializedSessionId != currentSessionId || pendingAnchorSessionId != null

internal fun shouldFollowAfterConfigurationRestore(
    configurationRestoreVersion: Long,
    consumedConfigurationRestoreVersion: Long,
    contentChangedSinceRestore: Boolean
): Boolean = configurationRestoreVersion == consumedConfigurationRestoreVersion ||
    contentChangedSinceRestore

/**
 * Near-bottom test that stays correct for a last item taller than the
 * viewport. Index-only checks call the middle of one tall assistant reply
 * "near bottom" because its index is second to last, so streaming chunks
 * keep yanking the viewport back down while the user reads higher up.
 * The final spacer being visible is always near bottom. Otherwise a last
 * item no taller than the viewport keeps the old within-last-items meaning,
 * and a taller item counts only once its end is within one viewport below
 * the fold.
 */
internal fun isNearChatBottom(
    totalItemCount: Int,
    lastVisibleIndex: Int,
    lastVisibleItemOffset: Int,
    lastVisibleItemSize: Int,
    viewportHeight: Int
): Boolean {
    if (totalItemCount <= 0 || lastVisibleIndex < 0) return false
    if (lastVisibleIndex < totalItemCount - 2) return false
    if (lastVisibleIndex >= totalItemCount - 1) return true
    if (viewportHeight <= 0 || lastVisibleItemSize <= viewportHeight) return true
    val distanceBelowViewport = (lastVisibleItemOffset + lastVisibleItemSize) - viewportHeight
    return distanceBelowViewport <= viewportHeight
}

/**
 * A user scroll commits its follow intent when the gesture has ended and
 * any fling has settled. [hasUserScrollMovement] is true when the previous
 * snapshot was dragged or scrolling, which covers a slow drag released
 * without a fling: the finger pausing before lifting makes the previous
 * snapshot dragged but not scrolling, and requiring scrolling there used
 * to drop the intent update so the next stream chunk snapped back down.
 * A programmatic scroll during the gesture does not invalidate the commit,
 * because the settled position is read at commit time either way.
 */
internal fun shouldCommitUserScrollIntent(
    userScrollActive: Boolean,
    hasUserScrollMovement: Boolean,
    isDragged: Boolean,
    isScrollInProgress: Boolean
): Boolean = userScrollActive && hasUserScrollMovement && !isDragged && !isScrollInProgress

/**
 * Mouse-wheel, switch-access, and other non-drag scrolling do not set the
 * drag interaction flag. A nested user-input signal is tracked separately
 * from the list position so a concurrent layout change or programmatic follow
 * cannot erase a genuine user movement in the same sample. Position deltas
 * remain a fallback for input paths that do not dispatch nested scroll events.
 */
internal fun shouldArmUserScrollIntent(
    isDragged: Boolean,
    positionChanged: Boolean,
    isProgrammaticScroll: Boolean,
    layoutChanged: Boolean,
    hasUserInputSignal: Boolean = false
): Boolean = isDragged ||
    hasUserInputSignal ||
    (
        positionChanged &&
            !isProgrammaticScroll &&
            !layoutChanged
        )

/**
 * Only direct user input counts as the independent nested-scroll signal.
 * Fling and programmatic animation events use [NestedScrollSource.SideEffect]
 * and must not be mistaken for a fresh wheel, switch-access, or key scroll.
 */
internal fun isUserInputNestedScroll(
    source: NestedScrollSource,
    consumedY: Float
): Boolean = source == NestedScrollSource.UserInput && consumedY != 0f

/**
 * A user message is identified by both its stable id and its editable
 * revision. Sending creates a new id. Editing and resending keeps the id
 * but changes the content and timestamp. This lets own-send detection work
 * when the edited history has the same length or is shorter than before.
 */
internal data class ChatUserMessageRevision(
    val id: String,
    val content: String,
    val timestamp: Long
)

internal data class ChatMessageBaseline(
    val messageCount: Int,
    val latestUserMessage: ChatUserMessageRevision?
)

internal fun latestUserMessageRevision(messages: List<ChatMessage>): ChatUserMessageRevision? {
    val latest = messages.lastOrNull { it.role == ChatRole.USER } ?: return null
    return ChatUserMessageRevision(
        id = latest.id,
        content = latest.content,
        timestamp = latest.timestamp
    )
}

/**
 * Own-send detection deliberately ignores the message count. A canceled
 * follow animation can leave a stale count, while an edit can preserve or
 * truncate the count. Only the latest user message identity and revision
 * can distinguish those cases from assistant-only content growth.
 */
internal fun hasOwnSendSince(
    previous: ChatMessageBaseline,
    current: ChatMessageBaseline
): Boolean {
    val currentUser = current.latestUserMessage ?: return false
    val previousUser = previous.latestUserMessage ?: return true
    return currentUser != previousUser
}

internal data class ChatContentRevision(
    val messageCount: Int,
    val latestMessage: ChatLatestMessageRevision?,
    val latestUserMessage: ChatUserMessageRevision?
)

internal fun chatContentRevision(messages: List<ChatMessage>): ChatContentRevision =
    ChatContentRevision(
        messageCount = messages.size,
        latestMessage = latestChatMessageRevision(messages),
        latestUserMessage = latestUserMessageRevision(messages)
    )

internal fun shouldShowScrollToLatestButton(
    hasMessages: Boolean,
    listPositionReady: Boolean,
    isRestorePending: Boolean,
    isAwayFromBottom: Boolean,
    hasScrollableOverflow: Boolean,
    isModelPickerOpen: Boolean
): Boolean = hasMessages &&
    listPositionReady &&
    !isRestorePending &&
    isAwayFromBottom &&
    hasScrollableOverflow &&
    !isModelPickerOpen

/**
 * The latest-assistant-top anchor is only valid while landscape and the IME
 * are both active. Every other follow target is the final spacer, which is
 * the true bottom of the chat.
 */
internal fun chatFollowTargetIndex(
    messages: List<ChatMessage>,
    isLandscape: Boolean,
    imeVisible: Boolean
): Int = if (isLandscape && imeVisible) {
    chatLatestAssistantItemIndex(messages)
} else {
    chatBottomItemIndex(messages.size)
}

/**
 * The scroll-to-latest action always targets the final spacer. The
 * latest-assistant-top target is a streaming and IME-resize anchor, not the
 * true bottom requested by the user.
 */
internal fun chatScrollToLatestTargetIndex(messages: List<ChatMessage>): Int =
    chatBottomItemIndex(messages.size)

/**
 * Place the final spacer's top at the viewport's bottom edge. The spacer is
 * still the scroll target, but this negative offset keeps the end of the
 * latest message visible instead of replacing it with an empty spacer. It
 * also works when the landscape IME spacer is one viewport tall.
 */
internal fun chatBottomScrollOffset(viewportHeight: Int): Int =
    -viewportHeight.coerceAtLeast(0)

/**
 * User follow intent is anchored to the latest assistant top while landscape
 * and the IME are active. Geometric distance from the final spacer can still
 * report that position as far from the bottom when the reply is taller than
 * the viewport, but it is not a user request to leave the follow anchor.
 */
internal fun isUserAtFollowAnchor(
    isNearBottom: Boolean,
    firstVisibleIndex: Int,
    firstVisibleItemScrollOffset: Int,
    latestAssistantIndex: Int,
    isLandscape: Boolean,
    imeVisible: Boolean
): Boolean = isNearBottom || (
    isLandscape &&
        imeVisible &&
        firstVisibleIndex == latestAssistantIndex &&
        firstVisibleItemScrollOffset == 0
    )

internal fun shouldReanchorOnImeHide(
    savedWasNearBottom: Boolean,
    hasActiveUserScroll: Boolean,
    hasUserScrollIntentAwayFromBottom: Boolean
): Boolean = savedWasNearBottom &&
    !hasActiveUserScroll &&
    !hasUserScrollIntentAwayFromBottom

/**
 * Bottom target for configuration restoration after a resize. Near-bottom
 * restoration must land on the final spacer (the true bottom) except in the
 * landscape plus IME case, where the oversized final spacer exists to hoist
 * the latest assistant above the keyboard and aligning to that assistant is
 * the intended anchor. Aligning to the latest assistant in portrait puts
 * its top at the viewport top and leaves a blank area above the composer
 * whenever a height-only resize (for example an IME inset change reported
 * as a screen height change) is misread as a configuration change.
 */
internal fun chatRestoreBottomTargetIndex(
    messages: List<ChatMessage>,
    isLandscape: Boolean,
    imeVisible: Boolean
): Int = if (messages.isNotEmpty()) {
    chatFollowTargetIndex(messages, isLandscape, imeVisible)
} else {
    chatBottomItemIndex(messages.size)
}

private fun chatLatestAssistantItemIndex(messages: List<ChatMessage>): Int {
    val messagePosition = messages
        .indexOfLast { it.role == ChatRole.ASSISTANT }
        .takeIf { it >= 0 }
        ?: messages.lastIndex
    return messagePosition + 1
}

private suspend fun awaitChatListLayout(
    listState: LazyListState,
    minimumItemCount: Int,
    previousViewportSize: IntSize? = null,
    expectedMessageIds: Set<String> = emptySet()
): Boolean {
    val ready = withTimeoutOrNull(CHAT_LAYOUT_READY_TIMEOUT_MS) {
        snapshotFlow {
            val layout = listState.layoutInfo
            ChatListLayoutSnapshot(
                itemCount = layout.totalItemsCount,
                viewportSize = layout.viewportSize,
                visibleMessageIds = layout.visibleItemsInfo
                    .mapNotNull { it.key as? String }
                    .toSet()
            )
        }.first { layout ->
            layout.itemCount >= minimumItemCount &&
                layout.viewportSize.width > 0 &&
                layout.viewportSize.height > 0 &&
                when {
                    expectedMessageIds.isNotEmpty() -> {
                        layout.visibleMessageIds.any { it in expectedMessageIds }
                    }
                    previousViewportSize != null -> {
                        layout.viewportSize != previousViewportSize
                    }
                    else -> true
                }
        }
        true
    }
    return ready == true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    state: ChatUiState,
    onMenu: () -> Unit,
    onNew: () -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit,
    onEditMessage: (String) -> Unit,
    onMic: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onLogoPositioned: (IntOffset) -> Unit,
    onOpenSettings: () -> Unit,
    onSelectApiProvider: (ApiProviderId) -> Unit,
    onSelectApiProviderModel: (ApiProviderId, String) -> Unit,
    onAddKeyForProvider: (ApiProviderId) -> Unit,
    onPrepareRemoteSettings: () -> Unit,
    onSelectLocalMode: () -> Unit,
    onSelectLocalModel: (String) -> Unit,
    onApiThinkingChange: (Boolean) -> Unit,
    onCancelEdit: () -> Unit,
    onDiscardIncognito: (String) -> Unit,
    onApplyTemplate: (String, Boolean) -> Boolean,
    onTemplateSearchChange: (String) -> Unit,
    onCloseTemplates: () -> Unit,
    onEditTemplate: (String?) -> Unit,
    onNewTemplate: () -> Unit,
    onCreateTemplate: (String, String, String) -> Boolean,
    onUpdateTemplate: (String, String, String, String) -> Boolean,
    onDeleteTemplate: (String) -> Boolean,
    onToggleAgentMode: () -> Unit
) {
    val session = state.activeSession
    val reducedMotion = rememberReducedMotion()
    val configuration = LocalConfiguration.current
    val currentOrientation = configuration.orientation
    val currentWidthDp = configuration.screenWidthDp
    val currentHeightDp = configuration.screenHeightDp
    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val isListDragged by listState.interactionSource.collectIsDraggedAsState()
    var userScrollActive by remember { mutableStateOf(false) }
    var isAwayFromBottom by remember { mutableStateOf(false) }
    var hasUserScrollIntentAwayFromBottom by remember { mutableStateOf(false) }
    var userInputScrollVersion by remember { mutableStateOf(0L) }
    var programmaticScrollVersion by remember { mutableStateOf(0L) }
    var programmaticScrollDepth by remember { mutableStateOf(0) }
    val userScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (isUserInputNestedScroll(source, consumed.y)) {
                    // This signal is independent of layout and programmatic
                    // scroll state. Arm the user intent immediately so a
                    // concurrent stream update cannot snap the list back.
                    userScrollActive = true
                    userInputScrollVersion += 1
                }
                return Offset.Zero
            }
        }
    }
    val scrollToLatestScope = rememberCoroutineScope()
    var restoredSessionId by remember { mutableStateOf<String?>(null) }
    var restoredSessionRevision by remember { mutableStateOf<ChatLatestMessageRevision?>(null) }
    var pendingSessionContentSuppression by remember { mutableStateOf(false) }
    var pendingScrollAnchor by remember { mutableStateOf(false) }
    var pendingAnchorSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingConfigurationRestore by remember { mutableStateOf(false) }
    var configurationRestoreVersion by remember { mutableStateOf(0L) }
    var consumedConfigurationRestoreVersion by remember { mutableStateOf(0L) }
    var configurationRestoredRevision by remember { mutableStateOf<ChatLatestMessageRevision?>(null) }
    var initializedSessionId by rememberSaveable { mutableStateOf("") }
    var savedListFirstVisibleIndex by rememberSaveable { mutableStateOf(0) }
    var savedWasNearBottom by rememberSaveable { mutableStateOf(false) }
    var savedViewportWidth by rememberSaveable { mutableStateOf(-1) }
    var savedViewportHeight by rememberSaveable { mutableStateOf(-1) }
    var savedOrientation by rememberSaveable { mutableStateOf(currentOrientation) }
    var savedWidthDp by rememberSaveable { mutableStateOf(currentWidthDp) }
    var savedHeightDp by rememberSaveable { mutableStateOf(currentHeightDp) }
    var listPositionReady by remember { mutableStateOf(false) }
    var composerFocused by remember { mutableStateOf(false) }

    fun beginProgrammaticScroll() {
        programmaticScrollVersion += 1
        programmaticScrollDepth += 1
    }

    fun endProgrammaticScroll() {
        programmaticScrollDepth = (programmaticScrollDepth - 1).coerceAtLeast(0)
    }

    suspend fun scrollProgrammatically(index: Int, scrollOffset: Int = 0) {
        beginProgrammaticScroll()
        try {
            listState.scrollToItem(index, scrollOffset)
        } finally {
            endProgrammaticScroll()
        }
    }

    suspend fun animateProgrammatically(index: Int, scrollOffset: Int = 0) {
        beginProgrammaticScroll()
        try {
            listState.animateScrollToItem(index, scrollOffset)
        } finally {
            endProgrammaticScroll()
        }
    }

    val density = LocalDensity.current
    val imeInsetPx = WindowInsets.ime.getBottom(density)
    val imeVisible = imeInsetPx > 0
    val currentImeVisible by rememberUpdatedState(imeVisible)
    val landscapeImeBottomSpacer = with(density) {
        listState.layoutInfo.viewportSize.height.toDp()
    }.coerceAtLeast(12.dp)
    val configurationDiffers = savedOrientation != currentOrientation ||
        savedWidthDp != currentWidthDp ||
        savedHeightDp != currentHeightDp
    val currentConfigurationDiffers by rememberUpdatedState(configurationDiffers)
    val isLandscape = currentOrientation == Configuration.ORIENTATION_LANDSCAPE
    val currentIsLandscape by rememberUpdatedState(isLandscape)
    val collapseHeaderForComposer = isLandscape && (composerFocused || imeVisible)
    val messages = session?.messages.orEmpty()
    val currentMessages by rememberUpdatedState(messages)
    val currentChatLayout = listState.layoutInfo
    val currentLastVisibleItem = currentChatLayout.visibleItemsInfo.lastOrNull()
    val isViewportAwayFromBottom = currentMessages.isNotEmpty() &&
        currentLastVisibleItem != null &&
        !isNearChatBottom(
            totalItemCount = currentChatLayout.totalItemsCount,
            lastVisibleIndex = currentLastVisibleItem.index,
            lastVisibleItemOffset = currentLastVisibleItem.offset,
            lastVisibleItemSize = currentLastVisibleItem.size,
            viewportHeight = currentChatLayout.viewportSize.height
        ) &&
        (listState.firstVisibleItemIndex > 0 ||
            currentLastVisibleItem.index < currentChatLayout.totalItemsCount - 1)
    val currentLatestUserRevision = latestUserMessageRevision(messages)
    val currentContentRevision = chatContentRevision(messages)
    val latestContentRevision by rememberUpdatedState(currentContentRevision)
    val currentChatSessionId = session?.id.orEmpty()
    val sessionAnchorRequired = requiresChatSessionAnchor(
        initializedSessionId = initializedSessionId,
        currentSessionId = currentChatSessionId,
        pendingAnchorSessionId = pendingAnchorSessionId
    )
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // Durable telemetry store: survives process death and cold boots, so
    // historical assistant bubbles keep their metrics footer after restart.
    val telemetryCache = remember(context) { GenerationTelemetryCache.getInstance(context) }
    val view = LocalView.current
    // Currently inspected generation for the Telemetry HUD sheet; null when
    // the modal is closed.
    var hudMetrics by remember { mutableStateOf<SavedGenerationMetrics?>(null) }
    var modelPickerOpen by rememberSaveable { mutableStateOf(false) }
    var modelPickerTransitioning by remember { mutableStateOf(false) }
    val modelSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modelPickerScope = rememberCoroutineScope()
    val modelKeyboardController = LocalSoftwareKeyboardController.current
    val chatFocusManager = LocalFocusManager.current
    val currentImeInsetPx by rememberUpdatedState(imeInsetPx)
    val modelChipFocusRequester = remember { FocusRequester() }
    fun requestModelChipFocus() {
        try {
            modelChipFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // The chip may not be attached while the screen is leaving.
        }
    }
    fun openModelPicker() {
        if (modelPickerOpen || modelPickerTransitioning) return
        modelPickerTransitioning = true
        // Clear the composer text focus before the sheet opens. Leaving it
        // focused makes the IME dismissal race the sheet presentation (and
        // a height-only resize can be misread as a configuration change),
        // which jumps the viewport and leaves inset residue behind. Wait
        // for the IME inset to settle at zero, bounded, before opening.
        chatFocusManager.clearFocus()
        composerFocused = false
        modelKeyboardController?.hide()
        modelPickerScope.launch {
            try {
                // Do not present the sheet over a live keyboard inset. A slow
                // dismissal can take longer than the old 700 ms window, so
                // wait for the actual inset to reach zero. If it never
                // settles, restore focus to the model chip so the activation
                // is not silently lost.
                val insetSettled = waitForZeroImeInset(
                    currentImeInsetPx = { currentImeInsetPx },
                    onTimeout = {
                        restoreFocusAfterImeSettles(
                            currentImeInsetPx = { currentImeInsetPx },
                            requestFocus = { requestModelChipFocus() }
                        )
                    }
                )
                if (!insetSettled) return@launch
                modelPickerOpen = true
            } finally {
                modelPickerTransitioning = false
            }
        }
    }
    // Local model chosen in the picker whose load has not settled yet. The
    // picker stays open while it loads and closes only on a matching loaded
    // model; on failure it stays open showing the failure message.
    var pendingLocalPickerSelection by remember { mutableStateOf<String?>(null) }
    fun closeModelPicker() {
        if (!modelPickerOpen || modelPickerTransitioning) return
        modelPickerTransitioning = true
        pendingLocalPickerSelection = null
        modelPickerScope.launch {
            try {
                hidePickerSheetSafely { modelSheetState.hide() }
                modelPickerOpen = false
            } finally {
                modelPickerTransitioning = false
            }
            // Requesting focus immediately can be ignored while the sheet is
            // being removed. Wait for removal to settle first, and only
            // restore chip focus if the picker stayed closed meanwhile.
            delay(120)
            if (!modelPickerOpen) {
                requestModelChipFocus()
            }
        }
    }
    fun openGenericSettingsFromPicker() {
        if (modelPickerTransitioning) return
        modelPickerTransitioning = true
        // Switch to Remote mode first so Settings opens on its Remote section
        // instead of the Local section when entered from Local mode.
        onPrepareRemoteSettings()
        pendingLocalPickerSelection = null
        modelPickerScope.launch {
            try {
                hidePickerSheetSafely { modelSheetState.hide() }
                modelPickerOpen = false
            } finally {
                modelPickerTransitioning = false
            }
            onOpenSettings()
        }
    }
    fun openProviderSettingsFromPicker(providerId: ApiProviderId) {
        if (modelPickerTransitioning) return
        modelPickerTransitioning = true
        // Select this provider and switch to Remote mode first (credential
        // clearing rules apply inside the ViewModel), so Settings opens on
        // the Remote section for exactly this provider.
        onAddKeyForProvider(providerId)
        pendingLocalPickerSelection = null
        modelPickerScope.launch {
            try {
                hidePickerSheetSafely { modelSheetState.hide() }
                modelPickerOpen = false
            } finally {
                modelPickerTransitioning = false
            }
            onOpenSettings()
        }
    }
    LaunchedEffect(pendingLocalPickerSelection, state.modelStatus, state.localModelLoadMessage) {
        val pending = pendingLocalPickerSelection ?: return@LaunchedEffect
        when {
            state.modelStatus.isReady && !state.modelStatus.isLoading &&
                state.modelStatus.resolvedPath == pending -> closeModelPicker()
            state.localModelLoadMessage != null -> pendingLocalPickerSelection = null
        }
    }
    var messageBaseline by remember(session?.id) {
        mutableStateOf(
            ChatMessageBaseline(
                messageCount = messages.size,
                latestUserMessage = currentLatestUserRevision
            )
        )
    }

    // Per-message generation telemetry: captured the moment an assistant
    // message finishes streaming, and mirrored into GenerationTelemetryCache
    // so restored history keeps its footer across cold boots. Greetings and
    // restored history never stream while mounted, so they never re-capture.
    val generationFootprints = remember(session?.id) {
        mutableStateMapOf<String, SavedGenerationMetrics>()
    }

    LaunchedEffect(session?.id, currentOrientation, currentWidthDp, currentHeightDp) {
        val sessionId = session?.id.orEmpty()
        if (sessionAnchorRequired) {
            // A session anchor owns the list until its final-spacer scroll is
            // committed. Do not record this session as initialized before the
            // cancellable wait and scroll, or a configuration change could
            // restart the effect in the wrong branch. The explicit pending
            // target also distinguishes returning to an already initialized
            // session while another session's anchor is still pending.
            pendingAnchorSessionId = sessionId
            pendingScrollAnchor = true
            pendingConfigurationRestore = false
            consumedConfigurationRestoreVersion = configurationRestoreVersion
            configurationRestoredRevision = null
            pendingSessionContentSuppression = true
            userScrollActive = false
            awaitChatListLayout(
                listState = listState,
                minimumItemCount = currentMessages.size + 2,
                expectedMessageIds = currentMessages.mapTo(mutableSetOf()) { it.id }
            )
            val anchorMessages = currentMessages
            scrollProgrammatically(chatBottomItemIndex(anchorMessages.size))
            savedWasNearBottom = true
            hasUserScrollIntentAwayFromBottom = false
            initializedSessionId = sessionId
            restoredSessionId = sessionId
            restoredSessionRevision = latestChatMessageRevision(anchorMessages)
        } else {
            // Activity recreation restores initializedSessionId with
            // rememberSaveable, but the non-saveable baseline is recreated.
            // Reinitialize it so later content updates can still follow.
            if (restoredSessionId != sessionId) {
                restoredSessionId = sessionId
                restoredSessionRevision = latestChatMessageRevision(currentMessages)
                pendingSessionContentSuppression = false
            }
            pendingScrollAnchor = true
            if (configurationDiffers) {
                userScrollActive = false
                // Keep the configuration anchor authoritative until its scroll
                // is committed. The follow effects must not consume messages
                // while this one-shot restoration owns the position.
                pendingConfigurationRestore = true
                configurationRestoreVersion += 1
                // The saved near-bottom state and first visible item come from the
                // pre-configuration layout. Restore exactly one policy: follow the
                // latest assistant when the user was at the bottom, otherwise keep
                // their first visible item.
                if (currentMessages.isNotEmpty()) {
                    val restoreWasNearBottom = savedWasNearBottom
                    val previousViewportSize = if (
                        savedViewportWidth >= 0 && savedViewportHeight >= 0
                    ) {
                        IntSize(savedViewportWidth, savedViewportHeight)
                    } else {
                        null
                    }
                    awaitChatListLayout(
                        listState = listState,
                        minimumItemCount = currentMessages.size + 2,
                        previousViewportSize = previousViewportSize
                    )
                    val anchorMessages = currentMessages
                    configurationRestoredRevision = latestChatMessageRevision(anchorMessages)
                    val maxRestorableIndex = chatBottomItemIndex(anchorMessages.size)
                    if (restoreWasNearBottom) {
                        val targetIndex = chatRestoreBottomTargetIndex(
                            messages = anchorMessages,
                            isLandscape = isLandscape,
                            imeVisible = imeVisible
                        )
                        scrollProgrammatically(targetIndex)
                    } else {
                        val restoreIndex = savedListFirstVisibleIndex.coerceIn(0, maxRestorableIndex)
                        scrollProgrammatically(restoreIndex)
                    }
                    savedWasNearBottom = restoreWasNearBottom
                    hasUserScrollIntentAwayFromBottom = !restoreWasNearBottom
                }
            } else {
                pendingConfigurationRestore = true
                configurationRestoreVersion += 1
                if (session != null) {
                    awaitChatListLayout(
                        listState = listState,
                        minimumItemCount = currentMessages.size + 2
                    )
                    val anchorMessages = currentMessages
                    configurationRestoredRevision = latestChatMessageRevision(anchorMessages)
                    val maxRestorableIndex = if (anchorMessages.isEmpty()) {
                        0
                    } else {
                        chatBottomItemIndex(anchorMessages.size)
                    }
                    val restoreIndex = savedListFirstVisibleIndex.coerceIn(0, maxRestorableIndex)
                    scrollProgrammatically(restoreIndex)
                }
            }
        }
        pendingConfigurationRestore = false
        pendingScrollAnchor = false
        pendingAnchorSessionId = null
        listPositionReady = true
        val anchoredLayout = listState.layoutInfo
        val anchoredLastVisible = anchoredLayout.visibleItemsInfo.lastOrNull()
        isAwayFromBottom = currentMessages.isNotEmpty() &&
            anchoredLastVisible != null &&
            !isNearChatBottom(
                totalItemCount = anchoredLayout.totalItemsCount,
                lastVisibleIndex = anchoredLastVisible.index,
                lastVisibleItemOffset = anchoredLastVisible.offset,
                lastVisibleItemSize = anchoredLastVisible.size,
                viewportHeight = anchoredLayout.viewportSize.height
            ) &&
            (listState.firstVisibleItemIndex > 0 ||
                anchoredLastVisible.index < anchoredLayout.totalItemsCount - 1)
        hasUserScrollIntentAwayFromBottom = !savedWasNearBottom
        savedListFirstVisibleIndex = listState.firstVisibleItemIndex
        savedViewportWidth = listState.layoutInfo.viewportSize.width
        savedViewportHeight = listState.layoutInfo.viewportSize.height
        savedOrientation = currentOrientation
        savedWidthDp = currentWidthDp
        savedHeightDp = currentHeightDp
        messageBaseline = ChatMessageBaseline(
            messageCount = currentMessages.size,
            latestUserMessage = latestUserMessageRevision(currentMessages)
        )
    }

    LaunchedEffect(listState, currentOrientation, currentWidthDp, currentHeightDp) {
        var wasScrolling = false
        var wasDragged = false
        var previousFirstVisibleIndex = listState.firstVisibleItemIndex
        var previousFirstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset
        var previousViewportSize = listState.layoutInfo.viewportSize
        var previousContentRevision = latestContentRevision
        var observedProgrammaticScrollVersion = programmaticScrollVersion
        var observedUserInputScrollVersion = userInputScrollVersion
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisibleItem = layout.visibleItemsInfo.lastOrNull()
            val lastVisibleIndex = lastVisibleItem?.index ?: -1
            val totalItemCount = layout.totalItemsCount
            val firstVisibleIndex = listState.firstVisibleItemIndex
            ChatViewportSnapshot(
                isScrolling = listState.isScrollInProgress,
                isDragged = isListDragged,
                firstVisibleIndex = firstVisibleIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                isNearBottom = isNearChatBottom(
                    totalItemCount = totalItemCount,
                    lastVisibleIndex = lastVisibleIndex,
                    lastVisibleItemOffset = lastVisibleItem?.offset ?: 0,
                    lastVisibleItemSize = lastVisibleItem?.size ?: 0,
                    viewportHeight = layout.viewportSize.height
                ),
                hasScrollableOverflow = totalItemCount > 0 &&
                    (firstVisibleIndex > 0 || lastVisibleIndex < totalItemCount - 1),
                viewportSize = layout.viewportSize,
                programmaticScrollVersion = programmaticScrollVersion,
                isProgrammaticScrollActive = programmaticScrollDepth > 0,
                userInputScrollVersion = userInputScrollVersion,
                contentRevision = latestContentRevision
            )
        }
            .distinctUntilChanged()
            .collect { viewportSnapshot ->
                val positionChanged =
                    viewportSnapshot.firstVisibleIndex != previousFirstVisibleIndex ||
                        viewportSnapshot.firstVisibleItemScrollOffset != previousFirstVisibleItemScrollOffset
                val programmaticVersionChanged =
                    viewportSnapshot.programmaticScrollVersion != observedProgrammaticScrollVersion
                observedProgrammaticScrollVersion = viewportSnapshot.programmaticScrollVersion
                val hasUserInputSignal =
                    viewportSnapshot.userInputScrollVersion != observedUserInputScrollVersion
                observedUserInputScrollVersion = viewportSnapshot.userInputScrollVersion
                val isProgrammaticScroll =
                    viewportSnapshot.isProgrammaticScrollActive || programmaticVersionChanged
                val layoutChanged =
                    viewportSnapshot.contentRevision != previousContentRevision ||
                        viewportSnapshot.viewportSize != previousViewportSize

                if (
                    shouldArmUserScrollIntent(
                        isDragged = viewportSnapshot.isDragged,
                        positionChanged = positionChanged,
                        isProgrammaticScroll = isProgrammaticScroll,
                        layoutChanged = layoutChanged,
                        hasUserInputSignal = hasUserInputSignal
                    )
                ) {
                    userScrollActive = true
                }
                if (listPositionReady && !currentConfigurationDiffers && !pendingScrollAnchor) {
                    savedListFirstVisibleIndex = viewportSnapshot.firstVisibleIndex
                    savedViewportWidth = viewportSnapshot.viewportSize.width
                    savedViewportHeight = viewportSnapshot.viewportSize.height
                    // Update the follow-latest intent only after an actual user
                    // scroll settles. Dragged, scrolling, and changed-offset
                    // snapshots all count as movement. This covers wheel and
                    // accessibility scrolling, which never set the dragged
                    // flag. Settlement reads the settled position, so a
                    // programmatic scroll mid-gesture cannot stale it.
                    val userAtFollowAnchor = isUserAtFollowAnchor(
                        isNearBottom = viewportSnapshot.isNearBottom,
                        firstVisibleIndex = viewportSnapshot.firstVisibleIndex,
                        firstVisibleItemScrollOffset = viewportSnapshot.firstVisibleItemScrollOffset,
                        latestAssistantIndex = chatLatestAssistantItemIndex(currentMessages),
                        isLandscape = currentIsLandscape,
                        imeVisible = currentImeVisible
                    )
                    val genuineUserSettlement = shouldCommitUserScrollIntent(
                        userScrollActive = userScrollActive,
                        hasUserScrollMovement = wasDragged ||
                            wasScrolling ||
                            positionChanged ||
                            hasUserInputSignal,
                        isDragged = viewportSnapshot.isDragged,
                        isScrollInProgress = viewportSnapshot.isScrolling
                    )
                    if (genuineUserSettlement) {
                        savedWasNearBottom = userAtFollowAnchor
                        hasUserScrollIntentAwayFromBottom = !userAtFollowAnchor &&
                            viewportSnapshot.hasScrollableOverflow
                        userScrollActive = false
                    } else if (
                        !viewportSnapshot.isDragged &&
                        !viewportSnapshot.isScrolling &&
                        !hasUserInputSignal &&
                        !positionChanged
                    ) {
                        // An input attempt at an edge may not move the list.
                        // Do not leave follow suspended forever in that case.
                        userScrollActive = false
                    }
                    if (!viewportSnapshot.isDragged && !viewportSnapshot.isScrolling) {
                        // This is geometric state for the jump button. User
                        // intent is tracked separately above so a landscape IME
                        // alignment cannot masquerade as a user scroll away.
                        isAwayFromBottom = !viewportSnapshot.isNearBottom &&
                            viewportSnapshot.hasScrollableOverflow
                    }
                }
                previousFirstVisibleIndex = viewportSnapshot.firstVisibleIndex
                previousFirstVisibleItemScrollOffset = viewportSnapshot.firstVisibleItemScrollOffset
                previousViewportSize = viewportSnapshot.viewportSize
                previousContentRevision = viewportSnapshot.contentRevision
                wasScrolling = viewportSnapshot.isScrolling
                wasDragged = viewportSnapshot.isDragged
            }
    }

    LaunchedEffect(
        messages.size,
        currentLatestUserRevision,
        imeVisible,
        isLandscape,
        configurationRestoreVersion,
        pendingScrollAnchor,
        pendingConfigurationRestore,
        listPositionReady,
        currentConfigurationDiffers,
        savedWasNearBottom,
        userScrollActive,
        isListDragged,
        session?.id,
        initializedSessionId,
        restoredSessionId,
        pendingAnchorSessionId,
        sessionAnchorRequired
    ) {
        val currentBaseline = ChatMessageBaseline(
            messageCount = currentMessages.size,
            latestUserMessage = latestUserMessageRevision(currentMessages)
        )
        if (currentBaseline == messageBaseline) {
            return@LaunchedEffect
        }
        if (currentBaseline.messageCount == 0) {
            messageBaseline = currentBaseline
            return@LaunchedEffect
        }
        val forceFollowOwnMessage = hasOwnSendSince(
            previous = messageBaseline,
            current = currentBaseline
        )
        if (
            pendingScrollAnchor ||
            sessionAnchorRequired ||
            !listPositionReady ||
            currentConfigurationDiffers ||
            pendingConfigurationRestore ||
            restoredSessionId != session?.id.orEmpty() ||
            (!forceFollowOwnMessage && !savedWasNearBottom) ||
            (!forceFollowOwnMessage && userScrollActive) ||
            (!forceFollowOwnMessage && isListDragged)
        ) {
            // Keep the message revision pending. The effect is keyed by every
            // gate above, so it retries when an anchor or gesture settles.
            return@LaunchedEffect
        }
        val targetIndex = chatFollowTargetIndex(
            messages = currentMessages,
            isLandscape = isLandscape,
            imeVisible = imeVisible
        )
        if (forceFollowOwnMessage) savedWasNearBottom = true
        isAwayFromBottom = false
        hasUserScrollIntentAwayFromBottom = false
        // Commit the baseline before starting the animation. A second content
        // revision can cancel this animation, and a stale count must never
        // turn that cancellation into a later false own-send follow.
        messageBaseline = currentBaseline
        animateProgrammatically(targetIndex)
    }

    LaunchedEffect(
        session?.id,
        messages.lastOrNull()?.id,
        messages.lastOrNull()?.content,
        messages.lastOrNull()?.isStreaming,
        isLandscape,
        pendingScrollAnchor,
        pendingConfigurationRestore,
        listPositionReady,
        configurationDiffers,
        configurationRestoreVersion,
        savedWasNearBottom,
        userScrollActive,
        isListDragged,
        initializedSessionId,
        restoredSessionId,
        pendingAnchorSessionId,
        sessionAnchorRequired
    ) {
        val currentSessionId = session?.id.orEmpty()
        if (restoredSessionId != currentSessionId) {
            // The session restoration has not established its anchor yet.
            return@LaunchedEffect
        }
        // Configuration restoration exclusively owns the first post-change
        // position. Do not let this follow effect race it with a different
        // bottom target.
        if (
            pendingScrollAnchor ||
            sessionAnchorRequired ||
            !listPositionReady ||
            currentConfigurationDiffers ||
            pendingConfigurationRestore
        ) {
            return@LaunchedEffect
        }
        val contentChangedSinceConfigurationRestore = hasLatestChatMessageChanged(
            previous = configurationRestoredRevision,
            current = latestChatMessageRevision(messages)
        )
        if (!shouldFollowAfterConfigurationRestore(
                configurationRestoreVersion = configurationRestoreVersion,
                consumedConfigurationRestoreVersion = consumedConfigurationRestoreVersion,
                contentChangedSinceRestore = contentChangedSinceConfigurationRestore
            )
        ) {
            consumedConfigurationRestoreVersion = configurationRestoreVersion
            return@LaunchedEffect
        }
        consumedConfigurationRestoreVersion = configurationRestoreVersion
        if (pendingSessionContentSuppression) {
            val contentChangedSinceRestore = hasLatestChatMessageChanged(
                previous = restoredSessionRevision,
                current = latestChatMessageRevision(messages)
            )
            if (!contentChangedSinceRestore) {
                // This is the session-switch emission itself. Keep the guard
                // armed for the first genuine content update.
                return@LaunchedEffect
            }
            // Suppress the first real content update after the session switch.
            // The final-spacer anchor remains authoritative.
            pendingSessionContentSuppression = false
            return@LaunchedEffect
        }
        if (userScrollActive || isListDragged) return@LaunchedEffect
        if (currentMessages.isNotEmpty() && savedWasNearBottom) {
            // imeVisible is deliberately not a key of this effect: an inset
            // flip alone must not scroll. The landscape IME effect below owns
            // viewport resize alignment, and the next real content revision
            // re-reads the current inset for its target.
            val targetIndex = chatFollowTargetIndex(
                messages = currentMessages,
                isLandscape = isLandscape,
                imeVisible = imeVisible
            )
            isAwayFromBottom = false
            hasUserScrollIntentAwayFromBottom = false
            scrollProgrammatically(targetIndex)
        }
    }

    LaunchedEffect(
        imeVisible,
        listPositionReady,
        isLandscape,
        pendingScrollAnchor,
        pendingConfigurationRestore,
        currentConfigurationDiffers,
        sessionAnchorRequired,
        restoredSessionId,
        savedWasNearBottom,
        userScrollActive,
        isListDragged
    ) {
        if (!listPositionReady || !isLandscape || !imeVisible) {
            return@LaunchedEffect
        }
        if (
            pendingScrollAnchor ||
            pendingConfigurationRestore ||
            currentConfigurationDiffers ||
            sessionAnchorRequired ||
            restoredSessionId != session?.id.orEmpty()
        ) {
            return@LaunchedEffect
        }
        if (!savedWasNearBottom || currentMessages.isEmpty()) return@LaunchedEffect
        if (userScrollActive || isListDragged) return@LaunchedEffect

        isAwayFromBottom = false
        scrollProgrammatically(chatLatestAssistantItemIndex(currentMessages))
    }

    LaunchedEffect(
        imeVisible,
        listPositionReady,
        pendingScrollAnchor,
        pendingConfigurationRestore,
        currentConfigurationDiffers,
        sessionAnchorRequired,
        restoredSessionId,
        savedWasNearBottom,
        userScrollActive,
        isListDragged,
        hasUserScrollIntentAwayFromBottom
    ) {
        if (imeVisible || !listPositionReady) return@LaunchedEffect
        if (
            pendingScrollAnchor ||
            pendingConfigurationRestore ||
            currentConfigurationDiffers ||
            sessionAnchorRequired ||
            restoredSessionId != session?.id.orEmpty()
        ) {
            return@LaunchedEffect
        }
        if (currentMessages.isEmpty()) return@LaunchedEffect
        if (
            !shouldReanchorOnImeHide(
                savedWasNearBottom = savedWasNearBottom,
                hasActiveUserScroll = userScrollActive || isListDragged,
                hasUserScrollIntentAwayFromBottom = hasUserScrollIntentAwayFromBottom
            )
        ) {
            return@LaunchedEffect
        }

        isAwayFromBottom = false
        hasUserScrollIntentAwayFromBottom = false
        scrollProgrammatically(chatBottomItemIndex(currentMessages.size))
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!collapseHeaderForComposer) {
                TelemetryHeader(
                    sessionTitle = session?.title?.takeIf { it.isNotBlank() } ?: "New session",
                    onMenu = onMenu,
                    onNew = onNew,
                    onRegenerate = if (session != null) onRegenerate else null,
                    regenerateEnabled = !state.isGenerating && !state.isMemoryBusy,
                    onLogoPositioned = onLogoPositioned
                )
            }
        },
        bottomBar = {
            Column {
                session?.takeIf { it.incognito }?.let { incognitoSession ->
                    IncognitoBanner(
                        onDiscard = {
                            incognitoSession.messages.forEach { message ->
                                telemetryCache.remove(message.id)
                                generationFootprints.remove(message.id)
                            }
                            onDiscardIncognito(incognitoSession.id)
                        }
                    )
                }
                state.agentTaskState?.takeIf { it.status != com.friday.assistant.agent.AgentRunStatus.IDLE }?.let { agentState ->
                    com.friday.assistant.ui.components.AgentTaskCard(
                        goal = agentState.goal,
                        status = agentState.status,
                        steps = agentState.steps,
                        message = agentState.message,
                        stoppedByUser = agentState.stoppedByUser,
                        onCancel = { onStop() },
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                ComposerBar(
                    state = state,
                    value = state.input,
                    isGenerating = state.isGenerating,
                    isLandscape = isLandscape,
                    isEditing = state.editingMessageId != null,
                    onValueChange = onInputChange,
                    onSend = onSend,
                    onStop = onStop,
                    onMic = onMic,
                    onFocusedChange = { focused ->
                        composerFocused = focused
                    },
                    onOpenModelPicker = { openModelPicker() },
                    onOpenSettings = onOpenSettings,
                    onCancelEdit = onCancelEdit,
                    onToggleAgentMode = onToggleAgentMode,
                    modelChipFocusRequester = modelChipFocusRequester
                )
            }
        }
    ) { padding ->
        if (session == null) {
            val prompts = listOf(
                "Draft a professional email reply",
                "Explain a complex topic simply",
                "Brainstorm weekend project ideas",
                "Help me plan my day"
            )
            val emptyStateModeText = if (state.inferenceMode == InferenceMode.REMOTE_API) {
                "REMOTE // ${state.selectedApiProvider.displayName.uppercase(Locale.US)} // ${ApiProviderCatalog.friendlyModelName(state.apiConfig.providerId, state.apiConfig.model).uppercase(Locale.US)}"
            } else {
                "LOCAL // ${(state.modelStatus.resolvedPath ?: state.modelPathInput).substringAfterLast('/').ifBlank { "LITERT-LM" }.uppercase(Locale.US)}"
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = if (isLandscape) 12.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(if (isLandscape) 4.dp else 8.dp))
                // Ambient breathing core
                Box(modifier = Modifier.size(if (isLandscape) 72.dp else 96.dp), contentAlignment = Alignment.Center) {
                    BreathingAura(modifier = Modifier.matchParentSize(), reducedMotion = reducedMotion)
                    Image(
                        painter = painterResource(id = R.drawable.friday_logo_blue),
                        contentDescription = "F.R.I.D.A.Y logo",
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.size(if (isLandscape) 48.dp else 64.dp)
                    )
                }
                Spacer(Modifier.height(if (isLandscape) 10.dp else 20.dp))
                Text(
                    text = "F.R.I.D.A.Y",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FridayDisplayFont),
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = emptyStateModeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(if (isLandscape) 12.dp else 28.dp))
                prompts.forEachIndexed { index, prompt ->
                    PromptCard(
                        text = prompt,
                        index = index,
                        reducedMotion = reducedMotion,
                        onSubmit = {
                            onInputChange(prompt)
                            val trimmedPrompt = prompt.trim()
                            val isAgentRequest = state.agentModeEnabled || AgentCommand.isCommand(trimmedPrompt) || trimmedPrompt.startsWith("/browser ")
                            val isQuickIntent = !isAgentRequest && state.editingMessageId == null && QuickIntentParser.parse(trimmedPrompt) != null
                            if (state.inferenceMode == InferenceMode.REMOTE_API && state.remoteApiKeyRequired && !isAgentRequest && !isQuickIntent) {
                                Toast.makeText(context, "Add an API key for ${state.selectedApiProvider.displayName} in Settings before sending.", Toast.LENGTH_LONG).show()
                            } else {
                                onSend()
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(8.dp))
                ActionButton(text = "Create new chat", primary = true, enabled = true, onClick = onNew)
            }
        } else {
            val seenMessageIds = rememberSaveable { mutableStateOf(setOf<String>()) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .nestedScroll(userScrollConnection)
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Spacer(Modifier.height(8.dp)) }
                items(messages, key = { it.id }) { msg ->
                    val isNewMessage = remember(msg.id) { msg.id !in seenMessageIds.value }
                    if (isNewMessage) {
                        SideEffect { seenMessageIds.value = seenMessageIds.value + msg.id }
                    }
                    // Capture the VM's last-generation metrics on the
                    // streaming -> done flip of a mounted assistant message.
                    val prevStreaming = remember(msg.id) { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(msg.id, msg.isStreaming) {
                        val was = prevStreaming.value
                        prevStreaming.value = msg.isStreaming
                        if (was == true && !msg.isStreaming) {
                            val m = state.metrics
                            if (
                                msg.role == ChatRole.ASSISTANT &&
                                !msg.isError &&
                                msg.content.isNotBlank() &&
                                (m.tokensPerSec != null || m.totalMs != null)
                            ) {
                                val backendLabel = when {
                                    state.inferenceMode == InferenceMode.REMOTE_API -> "REMOTE API"
                                    state.useGpu -> "LOCAL // GPU"
                                    else -> "LOCAL // CPU"
                                }
                                val saved = SavedGenerationMetrics(
                                    tokensPerSecond = (m.tokensPerSec ?: 0.0).toFloat(),
                                    durationMs = m.totalMs ?: 0L,
                                    modelName = m.modelName.ifBlank {
                                        state.modelStatus.resolvedPath?.substringAfterLast('/') ?: ""
                                    },
                                    backendLabel = backendLabel,
                                    estimatedTokens = m.estimatedTokens.coerceAtLeast(1)
                                )
                                if (IncognitoPolicy.allowsTelemetry(session)) {
                                    generationFootprints[msg.id] = saved
                                    telemetryCache.put(msg.id, saved)
                                }
                                // Tactile lock-in the exact frame the footer
                                // becomes available.
                                FridayHaptics.tickConfirm(view, reducedMotion)
                            }
                        }
                    }
                    // Restored history resolves its footer from the durable
                    // cache; freshly finished generations come from the map.
                    val cachedFootprint = remember(msg.id) { telemetryCache.get(msg.id) }
                    MessageRow(
                        // Placement animation during a restoration jump (or a
                        // picker open/close transition) makes bubbles animate
                        // between the old and restored positions and overlap
                        // as ghosts. Keep normal entrance placement elsewhere.
                        modifier = if (
                            pendingScrollAnchor || pendingConfigurationRestore ||
                                modelPickerTransitioning || modelPickerOpen
                        ) {
                            Modifier
                        } else {
                            Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = FridayMotion.SnappyPlacement,
                                fadeOutSpec = tween(FridayMotion.Quick)
                            )
                        },
                        message = msg,
                        enterAnimation = isNewMessage,
                        showTyping = state.isGenerating && msg.isStreaming && msg.content.isBlank(),
                        footprint = generationFootprints[msg.id] ?: cachedFootprint,
                        onCopy = {
                            clipboard.setText(AnnotatedString(msg.content))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        },
                        onEdit = if (msg.role == ChatRole.USER && !state.isGenerating) { { onEditMessage(msg.id); Toast.makeText(context, "Editing message", Toast.LENGTH_SHORT).show() } } else null,
                        onSpeak = if (msg.role == ChatRole.ASSISTANT && !msg.isError && !msg.isStreaming && msg.content.isNotBlank()) { { onSpeakMessage(msg.id) } } else null,
                        speaking = state.speakingMessageId == msg.id,
                        onOpenHud = {
                            hudMetrics = it
                            FridayHaptics.tickLight(view, reducedMotion)
                        }
                    )
                }
                item {
                    Spacer(
                        Modifier.height(
                            if (isLandscape && imeVisible) landscapeImeBottomSpacer else 12.dp
                        )
                    )
                }
            }
            AnimatedVisibility(
                visible = shouldShowScrollToLatestButton(
                    hasMessages = messages.isNotEmpty(),
                    listPositionReady = listPositionReady,
                    isRestorePending = pendingScrollAnchor || pendingConfigurationRestore,
                    isAwayFromBottom = isAwayFromBottom || isViewportAwayFromBottom,
                    hasScrollableOverflow = listState.canScrollForward || listState.canScrollBackward,
                    isModelPickerOpen = modelPickerOpen
                ),
                enter = if (reducedMotion) {
                    fadeIn()
                } else {
                    fadeIn(tween(FridayMotion.Quick, easing = FridayMotion.Emphasized)) +
                        slideInVertically(tween(FridayMotion.Short, easing = FridayMotion.Emphasized)) { it / 2 }
                },
                exit = if (reducedMotion) {
                    fadeOut()
                } else {
                    fadeOut(tween(FridayMotion.Quick)) +
                        slideOutVertically(tween(FridayMotion.Quick)) { it / 2 }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 12.dp)
            ) {
                IconButton(
                    onClick = {
                        savedWasNearBottom = true
                        isAwayFromBottom = false
                        hasUserScrollIntentAwayFromBottom = false
                        userScrollActive = false
                        scrollToLatestScope.launch {
                            val targetIndex = chatScrollToLatestTargetIndex(currentMessages)
                            val scrollOffset = chatBottomScrollOffset(
                                listState.layoutInfo.viewportSize.height
                            )
                            if (reducedMotion) {
                                scrollProgrammatically(targetIndex, scrollOffset)
                            } else {
                                animateProgrammatically(targetIndex, scrollOffset)
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            ObsidianSurfaceElevated.copy(alpha = 0.94f),
                            RoundedCornerShape(14.dp)
                        )
                        .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(14.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = "Scroll to latest",
                        tint = TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            }
        }
    }
    if (state.templatesOpen) {
        ChatTemplatesDialog(
            templates = state.filteredChatTemplates,
            allTemplates = state.chatTemplates,
            searchQuery = state.templateSearchQuery,
            editorOpen = state.templateEditorOpen,
            editingTemplateId = state.editingTemplateId,
            message = listOfNotNull(state.templateMessage, state.templatePersistenceError)
                .joinToString("\n")
                .ifBlank { null },
            onSearchChange = onTemplateSearchChange,
            onClose = onCloseTemplates,
            onUse = onApplyTemplate,
            onEdit = onEditTemplate,
            onNew = onNewTemplate,
            onCreate = onCreateTemplate,
            onUpdate = onUpdateTemplate,
            onDelete = onDeleteTemplate
        )
    }
    hudMetrics?.let { metrics ->
        TelemetryHudSheet(
            metrics = metrics,
            onDismiss = { hudMetrics = null },
            onOpenSettings = {
                hudMetrics = null
                onOpenSettings()
            }
        )
    }
    if (modelPickerOpen) {
        ModelPickerSheet(
            state = state,
            isGenerating = state.isGenerating,
            sheetState = modelSheetState,
            onDismissRequest = { closeModelPicker() },
            onSelectLocal = { path ->
                // Keep the picker open while the model loads; the effect
                // above closes it once this exact model is loaded, or leaves
                // it open showing the failure message.
                pendingLocalPickerSelection = path
                onSelectLocalModel(path)
            },
            onSelectModel = { providerId, model ->
                onSelectApiProviderModel(providerId, model)
                closeModelPicker()
            },
            onThinkingChange = onApiThinkingChange,
            onOpenSettings = { openGenericSettingsFromPicker() },
            onAddKeyForProvider = { providerId -> openProviderSettingsFromPicker(providerId) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    modifier: Modifier = Modifier,
    message: ChatMessage,
    enterAnimation: Boolean = false,
    showTyping: Boolean = false,
    footprint: SavedGenerationMetrics? = null,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onSpeak: (() -> Unit)? = null,
    speaking: Boolean = false,
    onOpenHud: (SavedGenerationMetrics) -> Unit = {}
) {
    val isUser = message.role == ChatRole.USER
    val reducedMotion = rememberReducedMotion()

    // Mount entrance: user bubbles slide up 12dp + fade (240ms); assistant
    // messages fade only (220ms, no vertical jitter). Driven from a single
    // Animatable read inside graphicsLayer; never re-triggered while
    // streaming state flips because the item keeps its identity.
    val entrance = remember { Animatable(if (enterAnimation && !reducedMotion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (enterAnimation && !reducedMotion && entrance.value < 1f) {
            entrance.animateTo(
                1f,
                tween(durationMillis = if (isUser) 240 else 220, easing = FridayMotion.Emphasized)
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .graphicsLayer {
                alpha = entrance.value
                if (isUser) {
                    translationY = (1f - entrance.value) * 12.dp.toPx()
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            if (!isUser) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp, end = 8.dp)
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianSurfaceElevated)
                        .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.SmartToy,
                        contentDescription = null,
                        tint = StarkCyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            val bubbleShape = if (isUser) {
                RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            } else {
                RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            }
            val bubbleContent: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        // Loading/blank states (typing-dots frame, restored
                        // empty placeholder, empty model output) must never
                        // collapse into a flat capsule: hold a stable
                        // intrinsic minimum height from frame 1 so the
                        // header and indicator keep their breathing room.
                        .then(if (!isUser) Modifier.defaultMinSize(minHeight = 56.dp) else Modifier)
                        .clip(bubbleShape)
                        .then(
                            when {
                                isUser -> Modifier.background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(UserBubbleGradientTop, UserBubbleGradientBottom)
                                    ),
                                    shape = bubbleShape
                                )
                                message.isError -> Modifier.background(
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                    shape = bubbleShape
                                )
                                else -> Modifier.background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(ObsidianSurfaceElevated, ObsidianSurfaceColor)
                                    ),
                                    shape = bubbleShape
                                )
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = when {
                                isUser -> CyanBorderGlow
                                message.isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                                else -> SpecularHighlightSubtle
                            },
                            shape = bubbleShape
                        )
                        .combinedClickable(onClick = { if (isUser) onEdit?.invoke() }, onLongClick = onCopy)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (!isUser) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "F.R.I.D.A.Y",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFamily = FridayDisplayFont),
                                color = StarkCyanPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (message.content.isNotBlank() && !message.isStreaming) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(14.dp).clickable { onCopy() }
                                )
                                if (onSpeak != null) {
                                    Spacer(Modifier.width(8.dp))
                                    SpeakIndicator(
                                        speaking = speaking,
                                        reducedMotion = reducedMotion,
                                        onSpeak = onSpeak
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    } else if (onEdit != null) {
                        Text(
                            text = "Tap to edit and resend, long press to copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    AnimatedContent(
                        targetState = showTyping,
                        transitionSpec = {
                            fadeIn(tween(FridayMotion.Quick)).togetherWith(fadeOut(tween(FridayMotion.Micro)))
                        },
                        label = "assistantTyping"
                    ) { typing ->
                        if (typing) {
                            // Predictable padded bounding box: the dots float
                            // centered in a stable container so the bubble
                            // holds its architectural resting size from the
                            // very first frame, then AnimatedContent's size
                            // transform eases it into the text height.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .wrapContentHeight(Alignment.CenterVertically)
                            ) {
                                TypingDots()
                            }
                        } else if (!isUser && !message.isError && message.content.isNotBlank() && !message.isStreaming) {
                            Markdown(
                                content = message.content,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(
                                text = message.content,
                                color = if (message.isError) MaterialTheme.colorScheme.error else TextPrimary,
                                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontFamily = if (!isUser && (message.content.contains("```") || message.content.contains("\n    "))) FontFamily.Monospace else FontFamily.Default)
                            )
                        }
                    }
                    if (message.isStreaming && message.content.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Streaming...", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }
            }
            if (isUser) {
                bubbleContent()
            } else {
                Box(
                    modifier = Modifier.plasmaStreamGlow(message.isStreaming, bubbleShape, reducedMotion)
                ) {
                    bubbleContent()
                }
            }
        }
        // Post-generation micro-telemetry: only after the assistant stream
        // completes, never mid-stream, with a gentle fade + expand entrance.
        val showMetrics = !isUser && !message.isStreaming && !message.isError &&
            message.content.isNotBlank() && footprint != null
        AnimatedVisibility(
            visible = showMetrics,
            enter = fadeIn(tween(240)) + expandVertically(tween(220)),
            modifier = Modifier.padding(start = 40.dp, top = 5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { footprint?.let(onOpenHud) }
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(StarkCyanPrimary.copy(alpha = 0.7f))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = formatFootprint(footprint),
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.8.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = TextTertiary
                )
                // Trailing chevron hints the pill opens the diagnostics sheet.
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "›",
                    style = TextStyle(fontSize = 12.sp),
                    color = TextTertiary
                )
            }
        }
    }
}

@Composable
private fun SpeakIndicator(
    speaking: Boolean,
    reducedMotion: Boolean,
    onSpeak: () -> Unit
) {
    val halo = rememberInfiniteTransition(label = "speakHalo")
    val haloPhase by halo.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing)
        ),
        label = "speakHaloPhase"
    )
    Box(
        modifier = Modifier
            .size(18.dp)
            .graphicsLayer {
                val pulse = if (speaking && !reducedMotion) lerp(1f, 1.08f, haloPhase) else 1f
                scaleX = pulse
                scaleY = pulse
            }
            .clickable { onSpeak() }
            .semantics {
                contentDescription = if (speaking) "Stop speaking" else "Speak"
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = speaking,
            transitionSpec = {
                (
                    fadeIn(tween(FridayMotion.Quick)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(FridayMotion.Quick))
                    ).togetherWith(
                    fadeOut(tween(FridayMotion.Micro)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(FridayMotion.Micro))
                )
            },
            label = "speakIndicator"
        ) { active ->
            if (active) {
                VoiceWaveform(barCount = 4, barWidth = 2.dp, maxHeight = 12.dp)
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/** Formats the captured post-generation telemetry: tok/s and total time. */
private fun formatFootprint(footprint: SavedGenerationMetrics?): String {
    if (footprint == null) return ""
    val speed = if (footprint.tokensPerSecond > 0f) {
        String.format(Locale.US, "%.1f tok/s", footprint.tokensPerSecond)
    } else {
        null
    }
    val duration = footprint.durationMs.takeIf { it > 0 }?.let { ms ->
        if (ms < 1000) "${ms}ms" else String.format(Locale.US, "%.2fs", ms / 1000.0)
    }
    return listOfNotNull(speed, duration).joinToString("  •  ")
}

private fun formatDiagnostics(d: DiagnosticsInfo): String = buildString {
    appendLine("Device: ${d.device}")
    appendLine("OS: ${d.androidVersion}")
    appendLine("ABI: ${d.abi}")
    appendLine("App: v${d.appVersion}")
    appendLine("Mode: ${d.inferenceMode}")
    appendLine("Provider: ${d.providerName.ifBlank { "(none)" }}")
    appendLine("Model: ${d.modelFile.ifBlank { "(none)" }}")
    appendLine("Thinking: ${if (d.thinkingEnabled) "enabled" else "off"}")
    d.modelLoadMs?.let { appendLine("Last model load: $it ms") }
    d.lastGenerationMs?.let { appendLine("Last generation: $it ms") }
    d.lastGenerationError?.let { appendLine("Last error: $it") }
    d.lastPersistenceError?.let { appendLine("Last persistence error: $it") }
    appendLine("Sessions: ${d.sessionCount} (${d.messageCount} messages)")
    appendLine("TTS: ${if (d.ttsReady) "ready" else "unavailable"}")
}

@Composable
private fun IncognitoBanner(onDiscard: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Incognito chat",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDiscard) { Text("Discard") }
        }
        Text(
            text = "Not saved on this device. F.R.I.D.A.Y. memories are off. Remote API mode still sends content to your configured remote provider.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChatTemplatesDialog(
    templates: List<ChatTemplate>,
    allTemplates: List<ChatTemplate>,
    searchQuery: String,
    editorOpen: Boolean,
    editingTemplateId: String?,
    message: String?,
    onSearchChange: (String) -> Unit,
    onClose: () -> Unit,
    onUse: (String, Boolean) -> Boolean,
    onEdit: (String?) -> Unit,
    onNew: () -> Unit,
    onCreate: (String, String, String) -> Boolean,
    onUpdate: (String, String, String, String) -> Boolean,
    onDelete: (String) -> Boolean
) {
    var pendingReplaceTemplateId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteTemplateId by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Chat templates") },
        text = {
            Column {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search templates") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear template search")
                            }
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                message?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (templates.isEmpty()) {
                    Text(
                        text = "No matching templates",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(templates, key = { it.id }) { template ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Text(
                                    text = template.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (template.description.isNotBlank()) {
                                    Text(
                                        text = template.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = {
                                        if (!onUse(template.id, false)) pendingReplaceTemplateId = template.id
                                    }) { Text("Use") }
                                    if (template.builtIn) {
                                        Text(
                                            text = "Built-in",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        TextButton(onClick = { onEdit(template.id) }) { Text("Edit") }
                                        IconButton(onClick = { pendingDeleteTemplateId = template.id }) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Delete template",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onNew) { Text("New template") }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Close") }
        }
    )

    pendingReplaceTemplateId?.let { templateId ->
        AlertDialog(
            onDismissRequest = { pendingReplaceTemplateId = null },
            title = { Text("Replace current draft?") },
            text = { Text("Applying this template will replace the draft currently in the composer. Nothing is sent automatically.") },
            confirmButton = {
                TextButton(onClick = {
                    onUse(templateId, true)
                    pendingReplaceTemplateId = null
                }) { Text("Replace") }
            },
            dismissButton = {
                TextButton(onClick = { pendingReplaceTemplateId = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteTemplateId?.let { templateId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTemplateId = null },
            title = { Text("Delete template?") },
            text = { Text("Delete this custom template? Built-in templates are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(templateId)
                    pendingDeleteTemplateId = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTemplateId = null }) { Text("Cancel") }
            }
        )
    }

    if (editorOpen) {
        val editingTemplate = allTemplates.firstOrNull { it.id == editingTemplateId }
        TemplateEditorDialog(
            template = editingTemplate,
            onDismiss = { onEdit(null) },
            onCreate = onCreate,
            onUpdate = onUpdate
        )
    }
}

@Composable
private fun TemplateEditorDialog(
    template: ChatTemplate?,
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Boolean,
    onUpdate: (String, String, String, String) -> Boolean
) {
    var title by remember(template?.id) { mutableStateOf(template?.title.orEmpty()) }
    var body by remember(template?.id) { mutableStateOf(template?.body.orEmpty()) }
    var description by remember(template?.id) { mutableStateOf(template?.description.orEmpty()) }
    var validationMessage by remember(template?.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (template == null) "New template" else "Edit template") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Title") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                    label = { Text("Prompt body") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Description") }
                )
                validationMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val saved = if (template == null) {
                    onCreate(title, body, description)
                } else {
                    onUpdate(template.id, title, body, description)
                }
                if (!saved) validationMessage = "Enter a title and body."
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ComposerContextBar(
    state: ChatUiState,
    focusRequester: FocusRequester,
    onOpenPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleAgentMode: () -> Unit,
    isGenerating: Boolean
) {
    val remote = state.inferenceMode == InferenceMode.REMOTE_API
    val provider = state.selectedApiProvider
    val rawModel = if (remote) {
        state.apiConfig.model.ifBlank { "(provider default)" }
    } else {
        state.modelStatus.resolvedPath ?: state.modelPathInput.ifBlank { "Local model" }
    }
    val displayModel = if (remote) {
        ApiProviderCatalog.friendlyModelName(state.apiConfig.providerId, state.apiConfig.model)
    } else {
        rawModel.substringAfterLast('/').ifBlank { "Local model" }
    }
    val providerName = if (remote) provider.displayName else "On-device"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .widthIn(max = 180.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(ObsidianSurfaceElevated)
                .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(999.dp))
                // FocusRequester must precede the explicit focus target,
                // otherwise requestFocus() can be ignored.
                .focusRequester(focusRequester)
                .focusable()
                .clickable { onOpenPicker() }
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Model $rawModel, provider $providerName"
                    role = Role.Button
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (remote) {
                ProviderLogo(logo = provider.logo, size = 24.dp)
            } else {
                Image(
                    painter = painterResource(R.drawable.friday_logo_blue),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = displayModel,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        if (remote && state.remoteApiKeyRequired) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(TelemetryAmber.copy(alpha = 0.12f))
                    .border(1.dp, TelemetryAmber.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .clickable { onOpenSettings() }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "No API key for $providerName. Open Settings."
                        role = Role.Button
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = TelemetryAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "No key",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryAmber,
                    maxLines = 1
                )
            }
        }
        if (remote && state.selectedThinkingSupport != com.friday.assistant.data.ApiThinkingSupport.NONE && state.apiConfig.thinkingEnabled) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(TelemetryAmber.copy(alpha = 0.10f))
                    .border(1.dp, TelemetryAmber.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics { contentDescription = "Thinking enabled" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Thinking on",
                    style = MaterialTheme.typography.labelMedium,
                    color = TelemetryAmber,
                    maxLines = 1
                )
            }
        }
        // Agent mode chip
        val agentChipEnabled = !isGenerating
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (state.agentModeEnabled)
                        StarkCyanPrimary.copy(alpha = if (agentChipEnabled) 0.12f else 0.06f)
                    else
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (agentChipEnabled) 1f else 0.5f)
                )
                .border(
                    1.dp,
                    if (state.agentModeEnabled)
                        CyanBorderGlow.copy(alpha = if (agentChipEnabled) 1f else 0.5f)
                    else
                        SpecularHighlightSubtle.copy(alpha = if (agentChipEnabled) 1f else 0.5f),
                    RoundedCornerShape(999.dp)
                )
                .clickable(enabled = agentChipEnabled) { onToggleAgentMode() }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = if (state.agentModeEnabled) "Agent on, tap to disable" else "Agent off, tap to enable"
                    role = Role.Button
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.SmartToy,
                contentDescription = null,
                tint = if (state.agentModeEnabled)
                    StarkCyanPrimary.copy(alpha = if (agentChipEnabled) 1f else 0.5f)
                else
                    TextSecondary.copy(alpha = if (agentChipEnabled) 1f else 0.5f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (state.agentModeEnabled) "Agent on" else "Agent off",
                style = MaterialTheme.typography.labelMedium,
                color = if (state.agentModeEnabled)
                    StarkCyanPrimary.copy(alpha = if (agentChipEnabled) 1f else 0.5f)
                else
                    TextSecondary.copy(alpha = if (agentChipEnabled) 1f else 0.5f),
                maxLines = 1
            )
        }
        if (state.nextMessageConfigPending) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(StarkCyanPrimary.copy(alpha = 0.12f))
                    .border(1.dp, CyanBorderGlow, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics { contentDescription = "Model changes apply to the next message" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Next message",
                    style = MaterialTheme.typography.labelMedium,
                    color = StarkCyanPrimary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ComposerBar(
    state: ChatUiState,
    value: String,
    isGenerating: Boolean,
    isLandscape: Boolean,
    isEditing: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMic: () -> Unit,
    onFocusedChange: (Boolean) -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onCancelEdit: () -> Unit,
    onToggleAgentMode: () -> Unit,
    modelChipFocusRequester: FocusRequester
) {
    var focused by remember { mutableStateOf(false) }
    val composerShape = RoundedCornerShape(26.dp)
    // Obsidian glass capsule chrome: crisp 1.2dp hairline that ignites cyan
    // on focus plus a soft 2dp outer halo, both tweened over 180ms.
    val borderColor by animateColorAsState(
        targetValue = if (focused) StarkCyanPrimary.copy(alpha = 0.65f) else SpecularHighlightSubtle,
        animationSpec = tween(durationMillis = 180),
        label = "composerBorder"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (focused) 0.28f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "composerHalo"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ComposerContextBar(
            state = state,
            focusRequester = modelChipFocusRequester,
            onOpenPicker = onOpenModelPicker,
            onOpenSettings = onOpenSettings,
            onToggleAgentMode = onToggleAgentMode,
            isGenerating = isGenerating
        )
        state.localModelLoadMessage?.takeIf { it.isNotBlank() }?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .animateContentSize(FridayMotion.SnappySize)
                    .drawBehind {
                        if (haloAlpha > 0.01f) {
                            val outset = 2.dp.toPx()
                            drawRoundRect(
                                color = StarkCyanPrimary.copy(alpha = haloAlpha),
                                topLeft = Offset(-outset, -outset),
                                size = Size(size.width + outset * 2f, size.height + outset * 2f),
                                cornerRadius = CornerRadius(26.dp.toPx() + outset)
                            )
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .clip(composerShape)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0xFF1A1A23), Color(0xFF131319))
                            ),
                            shape = composerShape
                        )
                        .drawWithCache {
                            // Top inner sheen, strictly inside the clipped capsule.
                            val sheen = Brush.radialGradient(
                                colors = listOf(Color(0x14FFFFFF), Color.Transparent),
                                center = Offset(size.width / 2f, 0f),
                                radius = maxOf(size.width, size.height) * 0.9f
                            )
                            onDrawBehind {
                                drawRect(brush = sheen, size = Size(size.width, size.height * 0.5f))
                            }
                        }
                        .border(width = 1.2.dp, color = borderColor, shape = composerShape)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (isEditing) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 8.dp, top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Editing message",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StarkCyanPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancelEdit,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancel", color = TextSecondary)
                                }
                            }
                        }
                        if (value.isBlank()) {
                            Text(
                                text = when {
                                    isGenerating -> "Generating..."
                                    isEditing -> "Edit your message..."
                                    else -> "Message F.R.I.D.A.Y..."
                                },
                                color = TextTertiary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            enabled = !isGenerating,
                            textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp),
                            cursorBrush = SolidColor(StarkCyanPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged {
                                    focused = it.isFocused
                                    onFocusedChange(it.isFocused)
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            maxLines = if (isLandscape) 2 else 6
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            ComposerActionButton(
                isGenerating = isGenerating,
                canSend = value.isNotBlank(),
                onSend = onSend,
                onStop = onStop,
                onMic = onMic
            )
        }
    }
}

private enum class ComposerAction { MIC, SEND, STOP }

/**
 * Kinetic composer action: one 48dp tactile target whose pill morphs between
 * Mic (empty input), Send (gradient cyan pill, dark icon) and Stop (crimson
 * glass pill, stop square) via AnimatedContent, with 0.90f press compression.
 */
@Composable
private fun ComposerActionButton(
    isGenerating: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMic: () -> Unit
) {
    val action = when {
        isGenerating -> ComposerAction.STOP
        canSend -> ComposerAction.SEND
        else -> ComposerAction.MIC
    }
    val enabled = when (action) {
        ComposerAction.STOP -> true
        ComposerAction.SEND -> canSend
        ComposerAction.MIC -> true
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = FridayMotion.Snappy,
        label = "composerActionPress"
    )

    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics {
                contentDescription = when (action) {
                    ComposerAction.STOP -> "Stop generating"
                    ComposerAction.SEND -> "Send message"
                    ComposerAction.MIC -> "Voice input"
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) {
                when (action) {
                    ComposerAction.STOP -> onStop()
                    ComposerAction.SEND -> onSend()
                    ComposerAction.MIC -> onMic()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = action,
            transitionSpec = {
                (
                    scaleIn(initialScale = 0.78f, animationSpec = tween(FridayMotion.Quick)) +
                        fadeIn(tween(FridayMotion.Quick))
                    ).togetherWith(
                    scaleOut(targetScale = 0.78f, animationSpec = tween(FridayMotion.Micro)) +
                        fadeOut(tween(FridayMotion.Micro))
                )
            },
            label = "composerAction"
        ) { target ->
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        when (target) {
                            ComposerAction.SEND -> Modifier.background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(StarkCyanPrimary, StarkCyanDeep)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )
                            ComposerAction.STOP -> Modifier
                                .background(TelemetryCrimson.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                .border(1.dp, TelemetryCrimson.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                            ComposerAction.MIC -> Modifier
                                .background(ObsidianSurfaceElevated, RoundedCornerShape(14.dp))
                                .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(14.dp))
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (target) {
                    ComposerAction.SEND -> Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = LegacyOnPrimaryDark,
                        modifier = Modifier.size(20.dp)
                    )
                    ComposerAction.STOP -> Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(TelemetryCrimson)
                    )
                    ComposerAction.MIC -> Icon(
                        Icons.Default.Mic,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Ultra-slow breathing radial aura behind the empty-state emblem
 * (scale 1.0 <-> 1.03, alpha 0.12 <-> 0.24, 3400ms OpticalEase). Static under
 * reduced motion; animated values read only inside graphicsLayer/draw.
 */
@Composable
private fun BreathingAura(modifier: Modifier = Modifier, reducedMotion: Boolean) {
    val transition = rememberInfiniteTransition(label = "breathingAura")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FridayMotion.OpticalEase),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "auraScale"
    )
    val alpha by transition.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FridayMotion.OpticalEase),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "auraAlpha"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                if (reducedMotion) {
                    scaleX = 1f
                    scaleY = 1f
                    this.alpha = 0.16f
                } else {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
            }
            .drawWithCache {
                val aura = Brush.radialGradient(
                    colors = listOf(
                        StarkCyanPrimary.copy(alpha = 0.20f),
                        Color.Transparent
                    ),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.minDimension / 2f
                )
                onDrawBehind { drawCircle(brush = aura) }
            }
    )
}

/**
 * Starter prompt card: 55ms staggered rise-in, cyan border flash on press
 * before submitting the prompt.
 */
@Composable
private fun PromptCard(
    text: String,
    index: Int,
    reducedMotion: Boolean,
    onSubmit: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (reducedMotion) {
            visible = true
        } else {
            delay(index * 55L)
            visible = true
        }
    }
    var flashed by remember { mutableStateOf(false) }
    val view = LocalView.current
    LaunchedEffect(flashed) {
        if (flashed) {
            delay(120)
            onSubmit()
        }
    }
    val entrance by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FridayMotion.Emphasized),
        label = "promptCardEntrance"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance
                translationY = (1f - entrance) * 14.dp.toPx()
            }
    ) {
        ObsidianSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            isHighlighted = flashed,
            onClick = {
                if (!flashed) {
                    FridayHaptics.tickLight(view, reducedMotion)
                    flashed = true
                }
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    tint = StarkCyanPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
            }
        }
    }
}
