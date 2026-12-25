package com.friday.assistant.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.friday.assistant.agent.AgentAction
import com.friday.assistant.agent.AgentBridge
import com.friday.assistant.agent.AgentCapturePolicy
import com.friday.assistant.agent.AgentCommand
import com.friday.assistant.agent.AgentConfirmationFlow
import com.friday.assistant.agent.AgentConfirmationGate
import com.friday.assistant.agent.AgentConfirmationOutcome
import com.friday.assistant.agent.AgentConfirmationRegistry
import com.friday.assistant.agent.AgentConfirmationRequest
import com.friday.assistant.agent.AgentController
import com.friday.assistant.agent.AgentPresentation
import com.friday.assistant.agent.AgentSettingsStore
import com.friday.assistant.agent.AgentUiState
import com.friday.assistant.agent.AgentRunStatus
import com.friday.assistant.agent.FridayAgentPlannerFactory
import com.friday.assistant.agent.PromptAgentPlanner
import com.friday.assistant.agent.ScreenSummary
import com.friday.assistant.agent.ScreenSummaryFormatter
import com.friday.assistant.ai.ApiInferenceService
import com.friday.assistant.browser.BrowserActionExecutor
import com.friday.assistant.browser.BrowserAgentEvent
import com.friday.assistant.browser.BrowserAgentRunner
import com.friday.assistant.browser.PromptBrowserPlanner
import com.friday.assistant.browser.WebViewBrowserExecutor
import com.friday.assistant.browser.BrowserAction
import com.friday.assistant.ai.CredentialBinding
import com.friday.assistant.ai.EndpointSecurity
import com.friday.assistant.ai.LiteRtLmService
import com.friday.assistant.ai.RemoteErrorPolicy
import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ApiProviderPreset
import com.friday.assistant.data.ApiThinkingSupport
import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import com.friday.assistant.data.ChatSession
import com.friday.assistant.data.ChatStore
import com.friday.assistant.data.ChatTemplate
import com.friday.assistant.data.ChatTemplateComposer
import com.friday.assistant.data.ChatTemplateDefaults
import com.friday.assistant.data.ChatTemplateFactory
import com.friday.assistant.data.ChatTemplateLimits
import com.friday.assistant.data.ChatTemplateSearch
import com.friday.assistant.data.ChatTemplateStore
import com.friday.assistant.data.ConversationSearch
import com.friday.assistant.data.ConversationSearchResult
import com.friday.assistant.data.GenerationInterruptionPolicy
import com.friday.assistant.data.StreamingProgressPersistenceGate
import com.friday.assistant.data.GenerationMetrics
import com.friday.assistant.data.InferenceMode
import com.friday.assistant.data.IncognitoPolicy
import com.friday.assistant.data.LocalModelLoadGate
import com.friday.assistant.data.localLoadRefusalMessage
import com.friday.assistant.data.LocalPersistencePolicy
import com.friday.assistant.data.MemoryContext
import com.friday.assistant.data.MemoryItem
import com.friday.assistant.data.MemorySnapshot
import com.friday.assistant.data.MemoryStore
import com.friday.assistant.data.ModelStatus
import com.friday.assistant.data.PersonaConfig
import com.friday.assistant.data.shouldBlockLocalSend
import com.friday.assistant.intents.QuickIntent
import com.friday.assistant.intents.QuickIntentParser
import com.friday.assistant.intents.QuickIntentReplies
import com.friday.assistant.speech.TtsPreferences
import com.friday.assistant.speech.TtsPreferencesStore
import com.friday.assistant.speech.TtsService
import com.friday.assistant.wake.WakeWordController
import com.friday.assistant.wake.WakeWordSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicLong

private const val HTTPS_ENDPOINT_REQUIRED_MESSAGE =
    "Endpoint URL must use https:// (for example https://api.example.com/v1). Cleartext http:// is not allowed."
private const val STREAMING_CHAT_PERSIST_INTERVAL_MS = 250L
private const val LOCAL_MODEL_LOADING_SEND_MESSAGE =
    "Local model is still loading. Wait for it to finish before sending."
private const val LOCAL_MODEL_UNLOADING_SEND_MESSAGE =
    "Local model is unloading. Wait for it to finish before sending."
private const val LOCAL_MODEL_UNLOAD_FAILED_MESSAGE =
    "Could not unload the local model. Stop any active generation and try again."
private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

// A stuck confirmation dialog must never hang an agent run forever: after
// this long the pending request times out (the step fails with the gate's
// timeout message) and the run stops. Injected into AgentConfirmationFlow,
// which owns the timeout/cancel/supersede lifecycle.
private const val AGENT_CONFIRMATION_TIMEOUT_MS = 120_000L

// Screen handoff for /agent. The composer is cleared in the same state update
// that starts the run, but Compose recomposes asynchronously; the short settle
// delay gives it a head start, then captureReadyScreen polls until the draft is
// no longer in an editable field (up to the timeout) instead of trusting the
// clock alone.
private const val AGENT_PRE_CAPTURE_SETTLE_MS = 700L
private const val AGENT_SCREEN_READY_TIMEOUT_MS = 1_500L
private const val AGENT_SCREEN_READY_POLL_MS = 100L

private const val AGENT_USAGE_MESSAGE =
    "Add a goal after /agent, for example:\n" +
        "/agent open Settings and turn on Wi-Fi\n\n" +
        "If the agent is off, enable it in Settings > Agent setup. " +
        "Sensitive actions ask for approval before they run."

private const val AGENT_OWN_SCREEN_NOTE =
    "Note: the captured screen is F.R.I.D.A.Y. itself, not another app. " +
        "If the task targets another app, it is not open yet.\n"

data class DiagnosticsInfo(
    val device: String = "",
    val androidVersion: String = "",
    val abi: String = "",
    val appVersion: String = "",
    val inferenceMode: String = "",
    val modelFile: String = "",
    val providerName: String = "",
    val thinkingEnabled: Boolean = false,
    val modelLoadMs: Long? = null,
    val lastGenerationMs: Long? = null,
    val lastGenerationError: String? = null,
    val lastPersistenceError: String? = null,
    val sessionCount: Int = 0,
    val messageCount: Int = 0,
    val ttsReady: Boolean = false
)

data class ChatUiState(
    val sessions: List<ChatSession> = emptyList(),
    val activeSessionId: String = "",
    val input: String = "",
    val isGenerating: Boolean = false,
    val modelStatus: ModelStatus = ModelStatus(),
    val modelPathInput: String = "",
    val useGpu: Boolean = false,
    val settingsOpen: Boolean = false,
    val chatsStorageOpen: Boolean = false,
    val personaMemoryOpen: Boolean = false,
    val agentModeEnabled: Boolean = false,
    val agentSetupOpen: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val agentTaskState: AgentUiState? = null,
    val agentConfirmation: AgentConfirmationRequest? = null,
    val inferenceMode: InferenceMode = InferenceMode.LOCAL,
    val apiConfig: ApiEndpointConfig = ApiEndpointConfig(),
    val metrics: GenerationMetrics = GenerationMetrics(),
    val lastGenerationError: String? = null,
    val lastPersistenceError: String? = null,
    val editingMessageId: String? = null,
    val nextMessageConfigPending: Boolean = false,
    val availableModels: List<String> = emptyList(),
    val apiTestMessage: String? = null,
    val personaConfig: PersonaConfig = PersonaConfig(),
    val memories: List<MemoryItem> = emptyList(),
    val pendingMemories: List<MemoryItem> = emptyList(),
    val memoryBusyMessage: String? = null,
    val isMemoryBusy: Boolean = false,
    val speakReplies: Boolean = false,
    val ttsPreferences: TtsPreferences = TtsPreferences(),
    val speakingMessageId: String? = null,
    val voiceModeOpen: Boolean = false,
    val ttsMessage: String? = null,
    val diagnostics: DiagnosticsInfo = DiagnosticsInfo(),
    val bundledCopyProgress: LiteRtLmService.BundledCopyProgress? = null,
    val sessionSearchQuery: String = "",
    val chatTemplates: List<ChatTemplate> = ChatTemplateDefaults.builtIns,
    val templateSearchQuery: String = "",
    val templatesOpen: Boolean = false,
    val templateEditorOpen: Boolean = false,
    val editingTemplateId: String? = null,
    val selectedTemplateId: String? = null,
    val templateMessage: String? = null,
    val templatePersistenceError: String? = null,
    val localModelLoadPendingPath: String? = null,
    val localModelLoadMessage: String? = null
) {
    val activeSession: ChatSession?
        get() = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()

    val selectedApiProvider: ApiProviderPreset
        get() = ApiProviderCatalog.preset(apiConfig.providerId)

    val selectedThinkingSupport: ApiThinkingSupport
        get() = ApiProviderCatalog.thinkingSupport(
            providerId = apiConfig.providerId,
            baseUrl = apiConfig.baseUrl,
            model = apiConfig.model
        )

    val remoteApiKeyRequired: Boolean
        get() = inferenceMode == InferenceMode.REMOTE_API &&
            apiConfig.providerId != ApiProviderId.CUSTOM &&
            apiConfig.apiKey.isBlank()

    /**
     * True when the currently selected inference mode has a usable model or
     * provider. Used only for readiness guidance (onboarding/setup); it never
     * blocks chat or auto-enables anything.
     */
    val agentModelReady: Boolean
        get() = when (inferenceMode) {
            InferenceMode.REMOTE_API ->
                apiConfig.isConfigured &&
                    (apiConfig.providerId == ApiProviderId.CUSTOM || apiConfig.apiKey.isNotBlank())
            InferenceMode.LOCAL -> modelStatus.isReady
        }

    val sessionSearchResults: List<ConversationSearchResult>
        get() = ConversationSearch.searchConversations(sessions, sessionSearchQuery)

    val filteredChatTemplates: List<ChatTemplate>
        get() = ChatTemplateSearch.filter(chatTemplates, templateSearchQuery)
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private val chatPersistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val appPrefs = application.applicationContext.getSharedPreferences("friday_prefs", Application.MODE_PRIVATE)
    private val localService = LiteRtLmService(application.applicationContext)
    private val apiService = ApiInferenceService(application.applicationContext)
    private val chatStore = ChatStore(application.applicationContext)
    private val chatTemplateStore = ChatTemplateStore(application.applicationContext)
    private val memoryStore = MemoryStore(application.applicationContext)
    private val ttsPreferencesStore = TtsPreferencesStore(application.applicationContext)
    private val initialTtsPreferences = ttsPreferencesStore.load()
    private val tts = TtsService(application.applicationContext, initialTtsPreferences)
    private val agentSettingsStore = AgentSettingsStore(application.applicationContext)
    private val wakeWordStore = WakeWordSettingsStore(application.applicationContext)
    private var generationJob: Job? = null
    private val localModelLoadGate = LocalModelLoadGate()
    private var localModelLoadJob: Job? = null
    private var pendingAgentGoal: String? = null
    private var pendingBrowserGoal: String? = null
    private var activeAgentController: AgentController? = null
    private var activeWebViewBrowserExecutor: WebViewBrowserExecutor? = null
    // Identity-guarded single slot for the pending sensitive-action
    // confirmation. Each request has a unique id; only the request owning
    // the slot can be resolved, so stale taps and double resolves are no-ops.
    // Denied on cancel paths.
    private val agentConfirmationRegistry = AgentConfirmationRegistry()
    // Timeout/cancel/supersede lifecycle on top of the registry: publishes
    // the dialog request, awaits the answer under AGENT_CONFIRMATION_TIMEOUT_MS
    // and clears the slot on every exit path. Unit-tested with virtual time
    // (see AgentConfirmationFlowTest).
    private val agentConfirmationFlow = AgentConfirmationFlow(
        registry = agentConfirmationRegistry,
        timeoutMs = AGENT_CONFIRMATION_TIMEOUT_MS
    )
    private val generationId = AtomicLong(0L)
    @Volatile private var activeGenerationId: Long = 0L
    private val generationErrorLock = Any()
    @Volatile private var lastGenerationError: String? = null
    @Volatile private var lastGenerationErrorSessionId: String? = null
    private val persistenceErrorLock = Any()
    @Volatile private var lastPersistenceError: String? = null
    @Volatile private var lastGenerationMs: Long? = null
    @Volatile private var lastModelLoadMs: Long? = null
    @Volatile private var speakingMessageId: String? = null

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val chatPersistenceCoordinator = chatStore.persistenceCoordinator
    @Volatile private var chatStatePersistencePoint: Long? = null
    private var chatPersistJob: Job? = null
    private val streamingPersistStateLock = Any()
    private var streamingChatPersistJob: Job? = null
    private var streamingChatPersistWorkerId = 0L
    private var streamingChatPersistStopping = false
    private val streamingChatPersistGate =
        StreamingProgressPersistenceGate(minimumIntervalMs = STREAMING_CHAT_PERSIST_INTERVAL_MS)

    init {
        val savedApi = apiService.loadConfig()
        val savedMode = runCatching { InferenceMode.valueOf(appPrefs.getString("inference_mode", InferenceMode.LOCAL.name) ?: InferenceMode.LOCAL.name) }
            .getOrDefault(InferenceMode.LOCAL)
        val savedPathPref = appPrefs.getString("model_path", "") ?: ""
        val savedUseGpu = appPrefs.getBoolean("use_gpu", false)
        val savedSpeakReplies = appPrefs.getBoolean("speak_replies", false)
        val savedTtsPreferences = initialTtsPreferences
        val loadedChat = chatStore.load()
        chatStatePersistencePoint = loadedChat.persistencePoint
        val savedSessions = loadedChat.sessions
        val savedActiveId = loadedChat.activeSessionId
        val memorySnapshot = memoryStore.load()
        val customTemplates = runCatching { chatTemplateStore.loadCustomTemplates() }.getOrDefault(emptyList())
        val sessions = if (savedSessions.isNotEmpty()) {
            savedSessions.map { s -> s.copy(messages = s.messages.map { it.copy(isStreaming = false) }) }
        } else {
            emptyList()
        }
        val activeId = sessions.firstOrNull { it.id == savedActiveId }?.id ?: sessions.firstOrNull()?.id.orEmpty()
        Log.i("FRIDAY", "VM: init mode=${savedMode.name} speakReplies=$savedSpeakReplies sessions=${sessions.size}")
        _uiState.value = ChatUiState(
            sessions = sessions,
            activeSessionId = activeId,
            modelStatus = ModelStatus(statusText = "Preparing bundled model..."),
            apiConfig = savedApi,
            inferenceMode = savedMode,
            modelPathInput = savedPathPref,
            useGpu = savedUseGpu,
            personaConfig = memorySnapshot.persona,
            memories = memorySnapshot.memories,
            pendingMemories = memorySnapshot.pending,
            speakReplies = savedSpeakReplies,
            ttsPreferences = savedTtsPreferences,
            chatTemplates = ChatTemplateDefaults.builtIns + customTemplates,
            agentModeEnabled = agentSettingsStore.isEnabled(),
            wakeWordEnabled = wakeWordStore.isEnabled()
        )
        WakeWordController.apply(getApplication<Application>().applicationContext, wakeWordStore.isEnabled())
        pushDiagnostics()
        if (loadedChat.requiresPersistence) {
            persistChats()
        }
        tts.onSpeakingChanged = { speaking -> if (!speaking) setSpeakingMessage(null) }
        // The startup load is a normal gated local load: it begins a gate
        // request before the long bundled-model preparation and is tracked
        // in localModelLoadJob, so a picker, Settings, remote, or unload
        // selection can supersede it. A superseded startup publishes no
        // path, status, or engine result over the newer selection.
        val startupRequestId = localModelLoadGate.begin()
        val startupJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val appContext = getApplication<Application>().applicationContext
            var copyComplete = false
            var discovered = ""
            var copyErrorMessage: String? = null
            var copyStatusMessage: String = LiteRtLmService.BUNDLED_PREPARATION_FAILURE_MESSAGE
            try {
                discovered = LiteRtLmService.discoverDefaultModelPath(appContext) { progress ->
                    if (!copyComplete && localModelLoadGate.isCurrent(startupRequestId)) {
                        _uiState.update {
                            it.copy(
                                bundledCopyProgress = progress,
                                modelStatus = ModelStatus(statusText = "Preparing bundled models...")
                            )
                        }
                    }
                }.orEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Only safe, pre-built BundledModelPreparationException messages
                // reach the UI; arbitrary exception text falls back to generic.
                copyErrorMessage = LiteRtLmService.bundledCopyErrorMessage(e)
                copyStatusMessage = LiteRtLmService.bundledCopyStatusMessage(e)
                Log.e("FRIDAY", "MODEL: bundled copy failed for startup: ${LiteRtLmService.safeFailureType(e)}")
            } finally {
                copyComplete = true
                // Always clear the startup-owned progress flag so the
                // Preparing destination exits even when this startup was
                // superseded and cancelled during the copy.
                _uiState.update { it.copy(bundledCopyProgress = null) }
            }

            refreshAvailableModels()
            if (!localModelLoadGate.isCurrent(startupRequestId)) return@launch

            val chosen = savedPathPref.ifBlank { discovered }
            _uiState.update { it.copy(modelPathInput = chosen) }

            if (copyErrorMessage != null) {
                if (!localModelLoadGate.isCurrent(startupRequestId)) return@launch
                localModelLoadGate.clearIfCurrent(startupRequestId)
                _uiState.update {
                    it.copy(
                        modelStatus = ModelStatus(
                            statusText = copyStatusMessage,
                            lastError = copyErrorMessage
                        )
                    )
                }
                pushDiagnostics()
                return@launch
            }

            val chosenFile = if (chosen.isNotBlank()) java.io.File(chosen) else null
            if (chosen.isBlank() || chosenFile == null || !chosenFile.exists() || !chosenFile.isFile || chosenFile.length() <= 0L) {
                if (!localModelLoadGate.isCurrent(startupRequestId)) return@launch
                localModelLoadGate.clearIfCurrent(startupRequestId)
                _uiState.update {
                    it.copy(
                        modelStatus = ModelStatus(
                            statusText = "No local model loaded",
                            lastError = if (chosen.isNotBlank()) "Bundled model is missing or incomplete. Restart the app to retry preparation." else null
                        )
                    )
                }
                pushDiagnostics()
                return@launch
            }

            if (!localModelLoadGate.isCurrent(startupRequestId)) return@launch
            _uiState.update { it.copy(modelStatus = localService.currentStatus(configuredPath = chosen, loading = true)) }
            val t0 = System.currentTimeMillis()
            val result = localService.loadModel(chosen, savedUseGpu)
            lastModelLoadMs = System.currentTimeMillis() - t0
            Log.i(
                "FRIDAY",
                "MODEL: startup load ${result.fold(onSuccess = { "ok" }, onFailure = { "failed: ${it.javaClass.simpleName}" })} in $lastModelLoadMs ms (${chosen.substringAfterLast('/')})"
            )
            if (!localModelLoadGate.isCurrent(startupRequestId)) return@launch
            localModelLoadGate.clearIfCurrent(startupRequestId)
            _uiState.update { state ->
                state.copy(
                    modelStatus = result.getOrElse {
                        localService.currentStatus(configuredPath = chosen, error = "Failed to load model")
                    }
                )
            }
            pushDiagnostics()
        }
        localModelLoadJob = startupJob
        startupJob.start()
    }

    fun onInputChange(value: String) { _uiState.update { it.copy(input = value) } }

    fun setSessionSearchQuery(value: String) {
        _uiState.update {
            it.copy(sessionSearchQuery = value.trim().take(ConversationSearch.MAX_QUERY_LENGTH))
        }
    }

    fun clearSessionSearch() {
        _uiState.update { it.copy(sessionSearchQuery = "") }
    }

    fun setTemplateSearchQuery(value: String) {
        _uiState.update {
            it.copy(templateSearchQuery = value.trim().take(ChatTemplateLimits.MAX_SEARCH_QUERY_LENGTH))
        }
    }

    fun openTemplates(open: Boolean) {
        _uiState.update {
            it.copy(
                templatesOpen = open,
                templateEditorOpen = if (open) it.templateEditorOpen else false,
                editingTemplateId = if (open) it.editingTemplateId else null,
                templateMessage = null
            )
        }
    }

    fun setEditingTemplate(id: String?) {
        _uiState.update {
            it.copy(
                templateEditorOpen = id != null,
                editingTemplateId = id,
                templateMessage = null
            )
        }
    }

    fun openNewTemplateEditor() {
        _uiState.update {
            it.copy(
                templateEditorOpen = true,
                editingTemplateId = null,
                templateMessage = null
            )
        }
    }

    fun createTemplate(title: String, body: String, description: String = ""): Boolean {
        val template = ChatTemplateFactory.create(title = title, body = body, description = description) ?: run {
            _uiState.update { it.copy(templateMessage = "Template title and body are required.") }
            return false
        }
        _uiState.update {
            it.copy(
                chatTemplates = it.chatTemplates + template,
                templateEditorOpen = false,
                editingTemplateId = null,
                selectedTemplateId = template.id,
                templateMessage = "Template created."
            )
        }
        persistTemplates()
        return true
    }

    fun updateTemplate(id: String, title: String, body: String, description: String = ""): Boolean {
        val existing = _uiState.value.chatTemplates.firstOrNull { it.id == id } ?: return false
        val updated = ChatTemplateFactory.update(
            existing = existing,
            title = title,
            body = body,
            description = description
        ) ?: run {
            _uiState.update { it.copy(templateMessage = "Template title and body are required.") }
            return false
        }
        _uiState.update {
            it.copy(
                chatTemplates = it.chatTemplates.map { template -> if (template.id == id) updated else template },
                templateEditorOpen = false,
                editingTemplateId = null,
                selectedTemplateId = id,
                templateMessage = "Template updated."
            )
        }
        persistTemplates()
        return true
    }

    fun deleteTemplate(id: String): Boolean {
        val existing = _uiState.value.chatTemplates.firstOrNull { it.id == id } ?: return false
        if (existing.builtIn) return false
        _uiState.update {
            it.copy(
                chatTemplates = it.chatTemplates.filterNot { template -> template.id == id },
                templateEditorOpen = if (it.editingTemplateId == id) false else it.templateEditorOpen,
                editingTemplateId = if (it.editingTemplateId == id) null else it.editingTemplateId,
                selectedTemplateId = if (it.selectedTemplateId == id) null else it.selectedTemplateId,
                templateMessage = "Template deleted."
            )
        }
        persistTemplates()
        return true
    }

    fun applyTemplate(id: String, replaceExisting: Boolean): Boolean {
        val template = _uiState.value.chatTemplates.firstOrNull { it.id == id } ?: return false
        val application = ChatTemplateComposer.apply(
            currentDraft = _uiState.value.input,
            body = template.body,
            replaceExisting = replaceExisting
        )
        if (!application.applied) return false
        _uiState.update {
            it.copy(
                input = application.draft,
                selectedTemplateId = id,
                templatesOpen = false,
                templateEditorOpen = false,
                editingTemplateId = null,
                templateMessage = null
            )
        }
        return true
    }

    fun toggleSettings(open: Boolean) {
        _uiState.update { state ->
            val next = state.copy(
                settingsOpen = open,
                chatsStorageOpen = if (open) state.chatsStorageOpen else false,
                personaMemoryOpen = if (open) state.personaMemoryOpen else false,
                agentSetupOpen = if (open) state.agentSetupOpen else false
            )
            // When closing settings, re-sync agentModeEnabled to avoid stale chip
            if (!open) next.copy(agentModeEnabled = agentSettingsStore.isEnabled()) else next
        }
        if (open) pushDiagnostics()
    }
    fun openChatsStorage(open: Boolean) { _uiState.update { it.copy(chatsStorageOpen = open, personaMemoryOpen = false, settingsOpen = if (open) true else it.settingsOpen) } }
    fun openPersonaMemory(open: Boolean) { _uiState.update { it.copy(personaMemoryOpen = open, chatsStorageOpen = false, settingsOpen = if (open) true else it.settingsOpen) } }
    fun openAgentSetup(open: Boolean) { _uiState.update { it.copy(agentSetupOpen = open, settingsOpen = if (open) true else it.settingsOpen) } }
    fun closeAgentSetup() {
        _uiState.update { it.copy(agentSetupOpen = false, agentModeEnabled = agentSettingsStore.isEnabled()) }
    }
    fun setAgentMode(enabled: Boolean) {
        if (_uiState.value.isGenerating) return
        agentSettingsStore.setEnabled(enabled)
        _uiState.update { it.copy(agentModeEnabled = enabled) }
    }

    fun openVoiceMode(open: Boolean) {
        _uiState.update { it.copy(voiceModeOpen = open) }
    }

    fun stopSpeaking() {
        tts.stop()
        setSpeakingMessage(null)
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        wakeWordStore.setEnabled(enabled)
        _uiState.update { it.copy(wakeWordEnabled = enabled) }
        WakeWordController.apply(getApplication<Application>().applicationContext, enabled)
        Log.i("FRIDAY", "WAKE: enabled=$enabled")
    }

    // Supersedes any pending local load: cancels its job and invalidates its
    // generation so a stale completion is ignored entirely. Returns true when
    // a load was pending, in which case callers must also clear the loading
    // status truthfully, because the superseded load may already have closed
    // the previously loaded engine and will not publish a status of its own.
    private fun supersedePendingLocalLoad(): Boolean {
        val wasPending = localModelLoadGate.hasPending()
        val job = localModelLoadJob
        localModelLoadJob = null
        job?.cancel()
        if (wasPending) {
            localModelLoadGate.invalidate()
        }
        // Cancelling the ViewModel job cannot stop a blocking native
        // Engine.initialize, so also supersede the load intent inside the
        // service. A superseded load then closes and discards its
        // initialized engine instead of assigning it behind this newer
        // selection. A completed job reference left in localModelLoadJob
        // makes this a harmless intent bump when nothing was pending.
        if (wasPending || job != null) {
            localService.invalidatePendingLoad()
        }
        return wasPending
    }

    private fun noLocalModelLoadedStatus(configuredPath: String): ModelStatus =
        ModelStatus(
            configuredPath = configuredPath,
            statusText = "No local model loaded"
        )

    private fun isLocalLoadSendBlocked(state: ChatUiState = _uiState.value): Boolean =
        shouldBlockLocalSend(
            inferenceMode = state.inferenceMode,
            hasPendingLoad = localModelLoadGate.hasPending(),
            pendingPath = state.localModelLoadPendingPath,
            modelIsLoading = state.modelStatus.isLoading
        )

    // Truthful blocked-send wording for the pending local operation: an
    // unload reports unloading, every other pending load reports loading.
    private fun localBusySendMessage(state: ChatUiState = _uiState.value): String =
        if (state.modelStatus.statusText.startsWith("Unloading model")) {
            LOCAL_MODEL_UNLOADING_SEND_MESSAGE
        } else {
            LOCAL_MODEL_LOADING_SEND_MESSAGE
        }

    fun onInferenceModeChange(mode: InferenceMode) {
        // An explicit mode change supersedes any pending local load.
        val supersededPendingLoad = supersedePendingLocalLoad()
        _uiState.update {
            it.copy(
                inferenceMode = mode,
                localModelLoadPendingPath = null,
                localModelLoadMessage = null,
                modelStatus = if (supersededPendingLoad) {
                    noLocalModelLoadedStatus(it.modelPathInput)
                } else {
                    it.modelStatus
                }
            )
        }
        appPrefs.edit().putString("inference_mode", mode.name).apply()
        pushDiagnostics()
    }

    fun selectLocalMode() {
        val supersededPendingLoad = supersedePendingLocalLoad()
        _uiState.update {
            it.copy(
                inferenceMode = InferenceMode.LOCAL,
                localModelLoadPendingPath = null,
                localModelLoadMessage = null,
                modelStatus = if (supersededPendingLoad) {
                    noLocalModelLoadedStatus(it.modelPathInput)
                } else {
                    it.modelStatus
                },
                nextMessageConfigPending = it.nextMessageConfigPending || it.isGenerating
            )
        }
        appPrefs.edit().putString("inference_mode", InferenceMode.LOCAL.name).apply()
        pushDiagnostics()
    }

    fun selectLocalModel(path: String) {
        val normalized = path.trim()
        if (normalized.isBlank()) {
            selectLocalMode()
            return
        }
        val state = _uiState.value
        // Never swap the loaded model while it is generating a reply or
        // extracting memories: the load would close the engine in use.
        // Leave the current selection untouched and say so clearly, before
        // superseding anything or taking the already-loaded fast path.
        localLoadRefusalMessage(
            isGenerating = state.isGenerating,
            isMemoryBusy = state.isMemoryBusy
        )?.let { refusal ->
            _uiState.update {
                it.copy(localModelLoadMessage = refusal)
            }
            return
        }
        if (state.localModelLoadPendingPath == normalized && localModelLoadGate.hasPending()) {
            _uiState.update {
                it.copy(localModelLoadMessage = "A local model is already loading.")
            }
            return
        }
        // A newer local selection for a different path supersedes any pending
        // load. Its job is cancelled and its generation invalidated, so the
        // stale completion below is ignored entirely even if it names the
        // same path that is selected again later.
        supersedePendingLocalLoad()
        val previousPath = state.modelPathInput
        val previousResolvedPath = state.modelStatus.resolvedPath
        val previousMode = state.inferenceMode
        // Fast path: the requested model is already the loaded one. Only the
        // mode and persisted path need to catch up; no reload is required.
        if (state.modelStatus.isReady && !state.modelStatus.isLoading && previousResolvedPath == normalized) {
            _uiState.update {
                it.copy(
                    modelPathInput = normalized,
                    inferenceMode = InferenceMode.LOCAL,
                    localModelLoadPendingPath = null,
                    localModelLoadMessage = null,
                    nextMessageConfigPending = it.nextMessageConfigPending || it.isGenerating
                )
            }
            appPrefs.edit()
                .putString("model_path", normalized)
                .putString("inference_mode", InferenceMode.LOCAL.name)
                .apply()
            pushDiagnostics()
            return
        }
        // Load through the same path as Settings "Load model". The previous
        // selection (path, mode, persisted prefs) is left untouched until the
        // load succeeds, so a failure cannot mark an unloaded model selected.
        // This request gets a unique generation id. Only the latest generation
        // may publish below, regardless of path equality.
        val requestId = localModelLoadGate.begin()
        _uiState.update {
            it.copy(localModelLoadPendingPath = normalized, localModelLoadMessage = null)
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val result = loadLocalModelPath(normalized)
            // A newer intent (remote provider, mode change, Settings load, or a
            // newer local selection) invalidates this generation and cancels
            // this job. A stale completion is ignored entirely: no persist, no
            // restore, and no modelStatus overwrite of the newer selection.
            if (!localModelLoadGate.isCurrent(requestId)) return@launch
            if (result.isSuccess) {
                val status = result.getOrThrow()
                val resolved = status.resolvedPath ?: normalized
                localModelLoadGate.clearIfCurrent(requestId)
                _uiState.update {
                    it.copy(
                        modelPathInput = resolved,
                        inferenceMode = InferenceMode.LOCAL,
                        localModelLoadPendingPath = null,
                        localModelLoadMessage = null,
                        modelStatus = status.copy(configuredPath = resolved),
                        nextMessageConfigPending = it.nextMessageConfigPending || it.isGenerating
                    )
                }
                appPrefs.edit()
                    .putString("model_path", resolved)
                    .putString("inference_mode", InferenceMode.LOCAL.name)
                    .apply()
            } else {
                // The failed load closed the previous engine. Best effort:
                // reload the previously loaded model so the kept selection is
                // also the loaded one. If that is not possible, truthfully
                // report that no model is loaded instead of selecting the new one.
                var restored: ModelStatus? = null
                if (!previousResolvedPath.isNullOrBlank() && previousResolvedPath != normalized &&
                    java.io.File(previousResolvedPath).exists() &&
                    localModelLoadGate.isCurrent(requestId)
                ) {
                    val restoreResult = loadLocalModelPath(previousResolvedPath)
                    if (restoreResult.isSuccess && localModelLoadGate.isCurrent(requestId)) {
                        restored = restoreResult.getOrThrow()
                    }
                }
                // Re-check after the restore load: a newer selection made
                // while restoring wins and must not be overwritten here. A
                // failed load never restores over a newer successful load.
                if (!localModelLoadGate.isCurrent(requestId)) return@launch
                localModelLoadGate.clearIfCurrent(requestId)
                _uiState.update {
                    it.copy(
                        modelPathInput = previousPath,
                        inferenceMode = previousMode,
                        localModelLoadPendingPath = null,
                        localModelLoadMessage = "Failed to load model. The new model was not selected.",
                        modelStatus = restored?.copy(configuredPath = previousPath)
                            ?: localService.currentStatus(
                                configuredPath = previousPath,
                                error = "Failed to load model"
                            )
                    )
                }
            }
            pushDiagnostics()
        }
        localModelLoadJob = job
        job.start()
    }

    /**
     * Picker "Add key" for [providerId]: select that preset and switch to
     * Remote mode (applying the credential clearing rules for the new origin)
     * without opening Settings yet, so the caller can hide the picker first
     * and then open Settings already showing the Remote section for the
     * chosen provider.
     */
    fun prepareAddKeyForProvider(providerId: ApiProviderId) {
        selectApiProvider(providerId)
    }

    /**
     * Generic picker Settings entry: switch to Remote mode (keeping the
     * current provider and endpoint) without opening Settings yet, so the
     * caller can hide the picker first and then open Settings already
     * showing the Remote section.
     */
    fun prepareRemoteSettings() {
        val supersededPendingLoad = supersedePendingLocalLoad()
        _uiState.update {
            it.copy(
                inferenceMode = InferenceMode.REMOTE_API,
                localModelLoadPendingPath = null,
                localModelLoadMessage = null,
                modelStatus = if (supersededPendingLoad) {
                    noLocalModelLoadedStatus(it.modelPathInput)
                } else {
                    it.modelStatus
                }
            )
        }
        appPrefs.edit().putString("inference_mode", InferenceMode.REMOTE_API.name).apply()
        pushDiagnostics()
    }

    fun selectApiProvider(providerId: ApiProviderId) {
        val current = _uiState.value.apiConfig
        if (providerId == ApiProviderId.CUSTOM) {
            val next = clampThinking(current.copy(providerId = ApiProviderId.CUSTOM))
            updateApi(
                transform = { next },
                inferenceMode = InferenceMode.REMOTE_API
            )
            appPrefs.edit().putString("inference_mode", InferenceMode.REMOTE_API.name).apply()
            pushDiagnostics()
            return
        }

        val preset = ApiProviderCatalog.preset(providerId)
        val change = CredentialBinding.onEndpointChanged(
            currentKey = current.apiKey,
            currentBoundOrigin = current.apiKeyOrigin,
            newUrl = preset.baseUrl
        )
        updateApi(
            transform = {
                clampThinking(
                    it.copy(
                        baseUrl = preset.baseUrl,
                        model = preset.defaultModel,
                        providerId = preset.id,
                        apiKey = change.apiKey,
                        apiKeyOrigin = change.apiKeyOrigin
                    )
                )
            },
            inferenceMode = InferenceMode.REMOTE_API
        )
        appPrefs.edit().putString("inference_mode", InferenceMode.REMOTE_API.name).apply()
        change.message?.let { message ->
            _uiState.update { it.copy(apiTestMessage = message) }
        }
        pushDiagnostics()
    }

    fun selectApiProviderModel(providerId: ApiProviderId, model: String) {
        val current = _uiState.value.apiConfig
        if (providerId == ApiProviderId.CUSTOM) {
            val next = clampThinking(current.copy(providerId = ApiProviderId.CUSTOM, model = model.trim()))
            updateApi(
                transform = { next },
                inferenceMode = InferenceMode.REMOTE_API
            )
            appPrefs.edit().putString("inference_mode", InferenceMode.REMOTE_API.name).apply()
            pushDiagnostics()
            return
        }

        val preset = ApiProviderCatalog.preset(providerId)
        val change = CredentialBinding.onEndpointChanged(
            currentKey = current.apiKey,
            currentBoundOrigin = current.apiKeyOrigin,
            newUrl = preset.baseUrl
        )
        updateApi(
            transform = {
                clampThinking(
                    it.copy(
                        baseUrl = preset.baseUrl,
                        model = model.trim(),
                        providerId = preset.id,
                        apiKey = change.apiKey,
                        apiKeyOrigin = change.apiKeyOrigin
                    )
                )
            },
            inferenceMode = InferenceMode.REMOTE_API
        )
        appPrefs.edit().putString("inference_mode", InferenceMode.REMOTE_API.name).apply()
        change.message?.let { message ->
            _uiState.update { it.copy(apiTestMessage = message) }
        }
        pushDiagnostics()
    }

    fun onApiBaseUrlChange(value: String) {
        val current = _uiState.value.apiConfig
        val change = CredentialBinding.onEndpointChanged(
            currentKey = current.apiKey,
            currentBoundOrigin = current.apiKeyOrigin,
            newUrl = value
        )
        updateApi {
            clampThinking(
                it.copy(
                    baseUrl = value,
                    providerId = ApiProviderId.CUSTOM,
                    apiKey = change.apiKey,
                    apiKeyOrigin = change.apiKeyOrigin
                )
            )
        }
        change.message?.let { message ->
            _uiState.update { it.copy(apiTestMessage = message) }
        }
        pushDiagnostics()
    }

    fun onApiKeyChange(value: String) {
        val current = _uiState.value.apiConfig
        updateApi {
            it.copy(
                apiKey = value.trim(),
                apiKeyOrigin = CredentialBinding.bindOrigin(current.baseUrl, value, "")
            )
        }
        pushDiagnostics()
    }

    fun onApiModelChange(value: String) {
        updateApi { clampThinking(it.copy(model = value.trim())) }
        pushDiagnostics()
    }

    fun onApiThinkingChange(enabled: Boolean) {
        val current = _uiState.value.apiConfig
        val support = ApiProviderCatalog.thinkingSupport(
            providerId = current.providerId,
            baseUrl = current.baseUrl,
            model = current.model
        )
        if (enabled && support == ApiThinkingSupport.NONE) {
            _uiState.update { it.copy(apiTestMessage = "Thinking mode is not supported for this provider and model.") }
            return
        }
        updateApi { it.copy(thinkingEnabled = enabled && support != ApiThinkingSupport.NONE) }
        pushDiagnostics()
    }

    fun refreshAvailableModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val models = LiteRtLmService.listAvailableModels(getApplication())
            _uiState.update { it.copy(availableModels = models) }
        }
    }

    fun testApiEndpoint() {
        val config = _uiState.value.apiConfig
        if (!isValidEndpointUrl(config.baseUrl)) {
            _uiState.update { it.copy(apiTestMessage = HTTPS_ENDPOINT_REQUIRED_MESSAGE) }
            return
        }
        if (config.providerId != ApiProviderId.CUSTOM && config.apiKey.isBlank()) {
            _uiState.update {
                it.copy(apiTestMessage = "Add an API key for ${ApiProviderCatalog.preset(config.providerId).displayName} before testing.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(apiTestMessage = "Testing endpoint...") }
            val res = runCatching { apiService.testEndpoint(config) }
            _uiState.update {
                val message = res.fold(
                    onSuccess = { RemoteErrorPolicy.endpointTestSuccessMessage() },
                    onFailure = { RemoteErrorPolicy.endpointTestFailureMessage() }
                )
                it.copy(apiTestMessage = message)
            }
        }
    }

    fun onModelPathChange(value: String) {
        _uiState.update { it.copy(modelPathInput = value) }
        appPrefs.edit().putString("model_path", value).apply()
    }
    fun onUseGpuChange(value: Boolean) {
        _uiState.update { it.copy(useGpu = value) }
        appPrefs.edit().putBoolean("use_gpu", value).apply()
    }

    fun onSpeakRepliesChange(value: Boolean) {
        _uiState.update { it.copy(speakReplies = value) }
        appPrefs.edit().putBoolean("speak_replies", value).apply()
        if (!value) {
            tts.stop()
            setSpeakingMessage(null)
        }
        Log.i("FRIDAY", "TTS: speakReplies=$value")
    }

    fun onTtsSpeechRateChange(value: Float) {
        updateTtsPreferences { it.copy(speechRate = TtsPreferences.snapSpeechRate(value)) }
    }

    fun onTtsPitchChange(value: Float) {
        updateTtsPreferences { it.copy(pitch = TtsPreferences.snapPitch(value)) }
    }

    fun onTtsLanguageChange(languageTag: String) {
        updateTtsPreferences { it.copy(languageTag = languageTag) }
    }

    /** Speaks a short sample so the user can hear the current voice settings. */
    fun previewTtsVoice() {
        if (tts.isUnavailable()) {
            _uiState.update { it.copy(ttsMessage = "Text-to-speech is not available on this device.") }
            Log.w("FRIDAY", "TTS: preview unavailable on this device")
            return
        }
        if (!tts.isReady()) {
            _uiState.update { it.copy(ttsMessage = "Text-to-speech is still starting. Try again in a moment.") }
            Log.w("FRIDAY", "TTS: preview not ready yet")
            return
        }
        _uiState.update { it.copy(ttsMessage = null) }
        _uiState.update { it.copy(speakingMessageId = null) }
        tts.speak("Hello. I am F.R.I.D.A.Y. This is how my voice sounds.")
        Log.i("FRIDAY", "TTS: preview voice requested")
    }

    fun clearTtsMessage() {
        _uiState.update { it.copy(ttsMessage = null) }
    }

    private fun updateTtsPreferences(transform: (TtsPreferences) -> TtsPreferences) {
        val current = _uiState.value.ttsPreferences
        val updated = transform(current).sanitized()
        if (updated == current) return
        _uiState.update { it.copy(ttsPreferences = updated) }
        ttsPreferencesStore.save(updated)
        tts.applyPreferences(updated)
        Log.i(
            "FRIDAY",
            "TTS: rate=${updated.speechRate} pitch=${updated.pitch} language=${updated.languageTag.ifBlank { "device-default" }}"
        )
    }

    fun speakMessage(messageId: String) {
        val msg = _uiState.value.activeSession?.messages?.firstOrNull { it.id == messageId } ?: return
        val text = msg.content.trim()
        if (text.isBlank()) return
        if (tts.isSpeaking() && speakingMessageId == messageId) {
            Log.i("FRIDAY", "TTS: stopped from speaker icon")
            tts.stop()
            setSpeakingMessage(null)
            return
        }
        Log.i("FRIDAY", "TTS: speak message ${text.length} chars")
        if (tts.isUnavailable()) return
        setSpeakingMessage(messageId)
        tts.speak(text)
    }

    private fun setSpeakingMessage(messageId: String?) {
        speakingMessageId = messageId
        _uiState.update { it.copy(speakingMessageId = messageId) }
        // Pause the wake listener while TTS talks and resume when it stops,
        // so FRIDAY's own voice cannot trigger the wake phrase.
        if (wakeWordStore.isEnabled()) {
            WakeWordController.apply(getApplication<Application>().applicationContext, messageId == null)
        }
    }

    private fun buildDiagnostics(): DiagnosticsInfo {
        val s = _uiState.value
        val app = getApplication<Application>()
        val pkg = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) pkg?.longVersionCode ?: 0L else (pkg?.versionCode ?: 0).toLong()
        return DiagnosticsInfo(
            device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
            androidVersion = "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            appVersion = "${pkg?.versionName ?: "?"} (versionCode $versionCode)",
            inferenceMode = if (s.inferenceMode == InferenceMode.REMOTE_API) "Remote API" else "Local (LiteRT-LM)",
            modelFile = if (s.inferenceMode == InferenceMode.REMOTE_API) {
                s.apiConfig.model.ifBlank { "(provider default)" }
            } else {
                s.modelStatus.resolvedPath?.substringAfterLast('/') ?: s.modelPathInput.substringAfterLast('/')
            },
            providerName = if (s.inferenceMode == InferenceMode.REMOTE_API) {
                s.selectedApiProvider.displayName
            } else {
                "On-device"
            },
            thinkingEnabled = s.inferenceMode == InferenceMode.REMOTE_API && s.apiConfig.thinkingEnabled,
            modelLoadMs = lastModelLoadMs,
            lastGenerationMs = lastGenerationMs,
            lastGenerationError = if (
                lastGenerationErrorSessionId == null || lastGenerationErrorSessionId == s.activeSessionId
            ) lastGenerationError else null,
            lastPersistenceError = lastPersistenceError,
            sessionCount = s.sessions.count { !it.incognito },
            messageCount = s.sessions.filterNot { it.incognito }.sumOf { it.messages.size },
            ttsReady = tts.isReady()
        )
    }

    private fun pushDiagnostics() {
        _uiState.update { it.copy(diagnostics = buildDiagnostics()) }
    }

    private fun updateLastGenerationError(
        sessionId: String? = null,
        transform: (String?) -> String?
    ): Boolean = synchronized(generationErrorLock) {
        val next = transform(lastGenerationError)
        val nextSessionId = if (next == null) null else sessionId
        if (next == lastGenerationError && nextSessionId == lastGenerationErrorSessionId) {
            return@synchronized false
        }
        lastGenerationError = next
        lastGenerationErrorSessionId = nextSessionId
        _uiState.update { it.copy(lastGenerationError = next) }
        true
    }

    private fun clearLastGenerationError() {
        updateLastGenerationError { null }
    }

    private fun clearLastGenerationErrorForSession(sessionId: String) {
        synchronized(generationErrorLock) {
            if (lastGenerationErrorSessionId != sessionId) return@synchronized
            lastGenerationError = null
            lastGenerationErrorSessionId = null
            _uiState.update { it.copy(lastGenerationError = null) }
        }
    }

    private fun clearLastGenerationErrorIfMatches(message: String) {
        synchronized(generationErrorLock) {
            if (lastGenerationError != message) return@synchronized
            lastGenerationError = null
            lastGenerationErrorSessionId = null
            _uiState.update { it.copy(lastGenerationError = null) }
        }
    }

    private fun updateLastPersistenceError(transform: (String?) -> String?): Boolean =
        synchronized(persistenceErrorLock) {
            val next = transform(lastPersistenceError)
            if (next == lastPersistenceError) return@synchronized false
            lastPersistenceError = next
            _uiState.update { it.copy(lastPersistenceError = next) }
            true
        }

    private fun updateApi(
        inferenceMode: InferenceMode? = null,
        transform: (ApiEndpointConfig) -> ApiEndpointConfig
    ) {
        // An explicit remote selection supersedes a pending local load and
        // invalidates its generation; plain config edits (key, model,
        // thinking) pass a null mode and do not supersede anything.
        val supersededPendingLoad = if (inferenceMode != null) {
            supersedePendingLocalLoad()
        } else {
            false
        }
        _uiState.update { state ->
            val next = clampThinking(transform(state.apiConfig))
            apiService.saveConfig(next)
            state.copy(
                apiConfig = next,
                inferenceMode = inferenceMode ?: state.inferenceMode,
                localModelLoadPendingPath = if (inferenceMode != null) null else state.localModelLoadPendingPath,
                localModelLoadMessage = if (inferenceMode != null) null else state.localModelLoadMessage,
                modelStatus = if (supersededPendingLoad) {
                    noLocalModelLoadedStatus(state.modelPathInput)
                } else {
                    state.modelStatus
                },
                nextMessageConfigPending = state.nextMessageConfigPending || state.isGenerating
            )
        }
    }

    private fun clampThinking(config: ApiEndpointConfig): ApiEndpointConfig {
        val supported = ApiProviderCatalog.thinkingSupport(
            providerId = config.providerId,
            baseUrl = config.baseUrl,
            model = config.model
        ) != ApiThinkingSupport.NONE
        return config.copy(thinkingEnabled = config.thinkingEnabled && supported)
    }

    fun saveApiConfig() { apiService.saveConfig(_uiState.value.apiConfig) }

    private val templatePersistMutex = Mutex()
    private var templatePersistJob: Job? = null
    private val memoryPersistMutex = Mutex()
    private var memoryPersistJob: Job? = null

    private fun persistChats() {
        chatPersistJob?.cancel()
        val savePoint = chatStatePersistencePoint
        chatPersistJob = viewModelScope.launch(Dispatchers.IO) {
            chatPersistenceCoordinator.runSave(savePoint) {
                val snapshot = _uiState.value
                val normalSessions = snapshot.sessions.filterNot { it.incognito }
                val activeId = normalSessions
                    .firstOrNull { it.id == snapshot.activeSessionId }
                    ?.id
                    ?: normalSessions.firstOrNull()?.id
                    .orEmpty()
                val saved = chatStore.save(normalSessions, activeId)
                val changed = updateLastPersistenceError { currentError ->
                    LocalPersistencePolicy.persistenceErrorAfterSave(currentError, saved)
                }
                if (!saved || changed) pushDiagnostics()
            }
        }
    }

    private fun persistStreamingChatProgress() {
        synchronized(streamingPersistStateLock) {
            if (streamingChatPersistStopping) return
            streamingChatPersistGate.request()
            if (streamingChatPersistJob?.isActive == true) return

            val workerId = ++streamingChatPersistWorkerId
            val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                try {
                    persistStreamingChatProgressLoop()
                } finally {
                    val restart = synchronized(streamingPersistStateLock) {
                        val isCurrentWorker = streamingChatPersistWorkerId == workerId
                        if (isCurrentWorker) {
                            streamingChatPersistJob = null
                        }
                        isCurrentWorker &&
                            streamingChatPersistGate.hasPending() &&
                            !streamingChatPersistStopping &&
                            viewModelScope.isActive
                    }
                    if (restart) persistStreamingChatProgress()
                }
            }
            streamingChatPersistJob = job
            // Start while holding the state lock. A lazy Job is not active until
            // started, so publishing it outside the lock allowed a concurrent
            // request to replace the current worker.
            if (!job.start() && streamingChatPersistWorkerId == workerId) {
                streamingChatPersistJob = null
            }
        }
    }

    private suspend fun persistStreamingChatProgressLoop() {
        while (true) {
            val waitMs = streamingChatPersistGate.millisUntilReady(System.currentTimeMillis())
            if (waitMs > 0L) delay(waitMs)

            val shouldSave = streamingChatPersistGate.consumeIfDue(System.currentTimeMillis())
            if (!shouldSave) {
                if (!streamingChatPersistGate.hasPending()) break
                continue
            }

            val savePoint = chatStatePersistencePoint
            chatPersistenceCoordinator.runSave(savePoint) {
                val snapshot = _uiState.value
                val normalSessions = snapshot.sessions.filterNot { it.incognito }
                val activeId = normalSessions
                    .firstOrNull { it.id == snapshot.activeSessionId }
                    ?.id
                    ?: normalSessions.firstOrNull()?.id
                    .orEmpty()
                val saved = chatStore.save(normalSessions, activeId)
                val changed = updateLastPersistenceError { currentError ->
                    LocalPersistencePolicy.persistenceErrorAfterSave(currentError, saved)
                }
                if (!saved || changed) pushDiagnostics()
            }

            if (!streamingChatPersistGate.hasPending()) break
        }
    }

    private suspend fun persistChatsForTeardown() {
        chatPersistJob?.cancel()
        synchronized(streamingPersistStateLock) {
            streamingChatPersistStopping = true
            streamingChatPersistJob?.cancel()
            streamingChatPersistGate.reset()
        }
        val savePoint = chatStatePersistencePoint
        chatPersistenceCoordinator.runSave(savePoint) {
            val snapshot = _uiState.value
            val normalSessions = snapshot.sessions.filterNot { it.incognito }
            val activeId = normalSessions
                .firstOrNull { it.id == snapshot.activeSessionId }
                ?.id
                ?: normalSessions.firstOrNull()?.id
                .orEmpty()
            chatStore.save(normalSessions, activeId)
        }
    }

    private fun persistTemplates() {
        templatePersistJob?.cancel()
        templatePersistJob = viewModelScope.launch(Dispatchers.IO) {
            templatePersistMutex.withLock {
                val customTemplates = _uiState.value.chatTemplates.filterNot { it.builtIn }
                val saved = chatTemplateStore.saveCustomTemplates(customTemplates)
                _uiState.update { state ->
                    state.copy(
                        templatePersistenceError = if (saved) {
                            null
                        } else {
                            LocalPersistencePolicy.TEMPLATE_SAVE_ERROR
                        }
                    )
                }
            }
        }
    }

    private fun persistMemory() {
        memoryPersistJob?.cancel()
        memoryPersistJob = viewModelScope.launch(Dispatchers.IO) {
            memoryPersistMutex.withLock {
                val snapshot = _uiState.value
                memoryStore.save(
                    MemorySnapshot(
                        persona = snapshot.personaConfig,
                        memories = snapshot.memories.filter { it.approved },
                        pending = snapshot.pendingMemories
                    )
                )
            }
        }
    }

    fun onPersonaPromptChange(value: String) {
        _uiState.update { it.copy(personaConfig = it.personaConfig.copy(systemPrompt = value)) }
        persistMemory()
    }
    fun resetPersonaPrompt() {
        _uiState.update { it.copy(personaConfig = it.personaConfig.copy(systemPrompt = PersonaConfig.DEFAULT_PERSONA_PROMPT)) }
        persistMemory()
    }
    fun onUseMemoriesChange(value: Boolean) {
        _uiState.update { it.copy(personaConfig = it.personaConfig.copy(useMemories = value)) }
        persistMemory()
    }
    fun addMemory(content: String) {
        val text = content.trim()
        if (text.isBlank()) return
        _uiState.update { state ->
            state.copy(memories = listOf(MemoryItem(content = text.take(1000))) + state.memories)
        }
        persistMemory()
    }
    fun updateMemory(id: String, content: String) {
        val text = content.trim()
        if (text.isBlank()) return
        _uiState.update { state ->
            state.copy(
                memories = state.memories.map {
                    if (it.id == id) it.copy(content = text.take(1000), updatedAt = System.currentTimeMillis()) else it
                },
                pendingMemories = state.pendingMemories.map {
                    if (it.id == id) it.copy(content = text.take(1000), updatedAt = System.currentTimeMillis()) else it
                }
            )
        }
        persistMemory()
    }
    fun deleteMemory(id: String) {
        _uiState.update { state ->
            state.copy(
                memories = state.memories.filterNot { it.id == id },
                pendingMemories = state.pendingMemories.filterNot { it.id == id }
            )
        }
        persistMemory()
    }
    fun clearMemories() {
        _uiState.update { it.copy(memories = emptyList(), pendingMemories = emptyList()) }
        persistMemory()
    }
    fun approveMemory(id: String) {
        val pending = _uiState.value.pendingMemories.firstOrNull { it.id == id } ?: return
        _uiState.update { state ->
            state.copy(
                memories = listOf(pending.copy(approved = true)) + state.memories,
                pendingMemories = state.pendingMemories.filterNot { it.id == id }
            )
        }
        persistMemory()
    }
    fun approveAllMemories() {
        val pending = _uiState.value.pendingMemories
        if (pending.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                memories = pending.map { it.copy(approved = true) } + state.memories,
                pendingMemories = emptyList()
            )
        }
        persistMemory()
    }
    fun discardMemory(id: String) {
        _uiState.update { state ->
            state.copy(pendingMemories = state.pendingMemories.filterNot { it.id == id })
        }
        persistMemory()
    }
    fun clearPendingMemories() {
        _uiState.update { it.copy(pendingMemories = emptyList()) }
        persistMemory()
    }

    fun extractMemoriesFromCurrentChat() {
        val session = _uiState.value.activeSession
        if (session != null) {
            val disabledMessage = MemoryContext.extractionDisabledMessage(session)
            if (disabledMessage != null) {
                _uiState.update { it.copy(memoryBusyMessage = disabledMessage) }
                return
            }
        }
        if (_uiState.value.isGenerating || _uiState.value.isMemoryBusy) return
        if (session == null) {
            _uiState.update { it.copy(memoryBusyMessage = "No active chat to extract memories from.") }
            return
        }
        val transcript = session.messages
            .filter { (it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT) && it.content.isNotBlank() && it.content != "Thinking..." }
            .takeLast(20)
            .joinToString("\n") { m ->
                val role = if (m.role == ChatRole.USER) "User" else "Assistant"
                "$role: ${m.content.trim().take(700)}"
            }
        if (transcript.isBlank()) {
            _uiState.update { it.copy(memoryBusyMessage = "Current chat has no messages to extract from.") }
            return
        }

        val mode = _uiState.value.inferenceMode
        val apiConfig = _uiState.value.apiConfig
        val localStatus = _uiState.value.modelStatus
        if (mode == InferenceMode.REMOTE_API && !apiConfig.isConfigured) {
            _uiState.update { it.copy(memoryBusyMessage = "Configure Remote API in Settings to extract memories.") }
            return
        }
        if (mode == InferenceMode.REMOTE_API && !isValidEndpointUrl(apiConfig.baseUrl)) {
            _uiState.update { it.copy(memoryBusyMessage = HTTPS_ENDPOINT_REQUIRED_MESSAGE) }
            return
        }
        if (mode == InferenceMode.REMOTE_API && apiConfig.providerId != ApiProviderId.CUSTOM && apiConfig.apiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    memoryBusyMessage =
                        "Add an API key for ${ApiProviderCatalog.preset(apiConfig.providerId).displayName} before extracting memories."
                )
            }
            return
        }
        if (mode == InferenceMode.LOCAL && isLocalLoadSendBlocked()) {
            _uiState.update { it.copy(memoryBusyMessage = localBusySendMessage()) }
            return
        }
        if (mode == InferenceMode.LOCAL && !localStatus.isReady) {
            _uiState.update { it.copy(memoryBusyMessage = "Load a local model in Settings to extract memories.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isMemoryBusy = true, memoryBusyMessage = "Extracting memories...") }
            try {
                val prompt = buildString {
                    append("Extract durable, useful memories from this chat (user preferences, facts about the user, ongoing goals/projects, important context). ")
                    append("Return ONLY a bullet list, one memory per line starting with '- '. ")
                    append("No intro, no outro, no duplicates, max 8 items. If none, return '- (none)'.\n\n")
                    append("Chat transcript:\n")
                    append(transcript)
                }
                val extractionSystem = "You extract concise persistent memories from conversations. Output only bullet points."
                val reply = when (mode) {
                    InferenceMode.REMOTE_API -> apiService.generateReply(prompt, emptyList(), apiConfig, extractionSystem, emptyList())
                    InferenceMode.LOCAL -> {
                        var latest = ""
                        localService.generateReply(prompt, emptyList(), extractionSystem, emptyList()).collect { latest = it }
                        latest
                    }
                }
                val parsed = parseExtractedMemories(reply)
                if (parsed.isEmpty()) {
                    _uiState.update { it.copy(isMemoryBusy = false, memoryBusyMessage = "No new memories extracted.") }
                } else {
                    val currentState = _uiState.value
                    val existing = (currentState.memories + currentState.pendingMemories)
                        .map { it.content.trim().lowercase() }
                        .toSet()
                    val newItems = parsed.filterNot { existing.contains(it.trim().lowercase()) }
                    if (mode == InferenceMode.REMOTE_API) {
                        val remoteItems = newItems.map {
                            MemoryItem(
                                content = it,
                                source = "extracted-remote",
                                origin = EndpointSecurity.normalizeOrigin(apiConfig.baseUrl)?.canonical ?: "",
                                model = apiConfig.model.trim(),
                                approved = false
                            )
                        }
                        _uiState.update { state ->
                            state.copy(
                                isMemoryBusy = false,
                                pendingMemories = remoteItems + state.pendingMemories,
                                memoryBusyMessage = if (remoteItems.isEmpty()) {
                                    "No new memories added (duplicates)."
                                } else {
                                    "${remoteItems.size} item(s) staged for review. Approve them in Persona & Memory to let FRIDAY use them."
                                }
                            )
                        }
                    } else {
                        val localModel = localStatus.resolvedPath
                            ?.substringAfterLast('/')
                            ?.substringAfterLast('\\')
                            .orEmpty()
                        val localItems = newItems.map {
                            MemoryItem(
                                content = it,
                                source = "extracted",
                                origin = "local",
                                model = localModel,
                                approved = true
                            )
                        }
                        _uiState.update { state ->
                            state.copy(
                                isMemoryBusy = false,
                                memories = localItems + state.memories,
                                memoryBusyMessage = if (localItems.isEmpty()) {
                                    "No new memories added (duplicates)."
                                } else {
                                    "Added ${localItems.size} memory item(s)."
                                }
                            )
                        }
                    }
                    persistMemory()
                }
            } catch (e: Exception) {
                val safeError = IncognitoPolicy.sanitizeGenerationFailure(
                    session = session,
                    rawMessage = e.message,
                    remote = mode == InferenceMode.REMOTE_API
                )
                _uiState.update {
                    it.copy(isMemoryBusy = false, memoryBusyMessage = "Memory extraction failed: $safeError")
                }
            }
        }
    }

    private fun parseExtractedMemories(text: String): List<String> {
        val lines = text.lineSequence().map { it.trim() }.toList()
        val bullets = lines.mapNotNull { line ->
            when {
                line.startsWith("- ") -> line.removePrefix("- ").trim()
                line.startsWith("* ") -> line.removePrefix("* ").trim()
                Regex("^\\d+[.)]\\s+").containsMatchIn(line) -> line.replace(Regex("^\\d+[.)]\\s+"), "").trim()
                else -> null
            }
        }.filter { it.isNotBlank() && !it.equals("(none)", ignoreCase = true) && !it.equals("none", ignoreCase = true) }
            .map { it.take(300) }
        if (bullets.isNotEmpty()) return bullets.distinct().take(8)
        // fallback: take short non-empty lines if model didn't follow format
        return lines.filter { it.isNotBlank() && it.length <= 200 && !it.equals("(none)", ignoreCase = true) }
            .take(5).distinct()
    }

    fun newSession() {
        if (_uiState.value.isGenerating) stopGeneration()
        clearLastGenerationError()
        val session = ChatSession(
            title = "New session",
            messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "New session started. How can I help?"))
        )
        _uiState.update { state ->
            state.copy(
                sessions = listOf(session) + state.sessions,
                activeSessionId = session.id,
                input = "",
                sessionSearchQuery = "",
                settingsOpen = false,
                chatsStorageOpen = false,
                editingMessageId = null
            )
        }
        persistChats()
        pushDiagnostics()
        if (_uiState.value.speakReplies) {
            if (tts.isUnavailable()) return
            setSpeakingMessage(session.messages.first().id)
            tts.speak("New session started. How can I help?")
        }
    }

    fun newIncognitoSession() {
        if (_uiState.value.isGenerating) stopGeneration()
        clearLastGenerationError()
        val session = ChatSession(
            title = "Incognito chat",
            messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "Incognito chat started. How can I help?")),
            incognito = true
        )
        _uiState.update { state ->
            state.copy(
                sessions = listOf(session) + state.sessions,
                activeSessionId = session.id,
                input = "",
                sessionSearchQuery = "",
                settingsOpen = false,
                chatsStorageOpen = false,
                editingMessageId = null
            )
        }
        persistChats()
        pushDiagnostics()
    }

    fun selectSession(id: String) {
        if (_uiState.value.isGenerating) stopGeneration()
        _uiState.update {
            it.copy(
                activeSessionId = id,
                input = "",
                sessionSearchQuery = "",
                settingsOpen = false,
                chatsStorageOpen = false,
                editingMessageId = null
            )
        }
        persistChats()
        pushDiagnostics()
    }

    fun deleteSession(id: String) {
        val target = _uiState.value.sessions.firstOrNull { it.id == id } ?: return
        if (target.incognito) {
            discardIncognitoSession(id)
            return
        }
        if (_uiState.value.activeSessionId == id && _uiState.value.isGenerating) stopGeneration()
        clearLastGenerationErrorForSession(id)
        _uiState.update { state ->
            val remaining = state.sessions.filterNot { it.id == id }
            if (remaining.isEmpty()) {
                state.copy(sessions = emptyList(), activeSessionId = "", editingMessageId = null, input = "")
            } else {
                val active = if (state.activeSessionId == id) {
                    remaining.firstOrNull { !it.incognito }?.id ?: remaining.first().id
                } else {
                    state.activeSessionId
                }
                state.copy(
                    sessions = remaining,
                    activeSessionId = active,
                    // Deleting the active chat must not carry its draft into
                    // the next chat (consistent with selectSession).
                    input = if (state.activeSessionId == id) "" else state.input,
                    editingMessageId = if (state.activeSessionId == id) null else state.editingMessageId
                )
            }
        }
        persistChats()
        pushDiagnostics()
    }

    fun discardIncognitoSession(id: String): Boolean {
        val target = _uiState.value.sessions.firstOrNull { it.id == id } ?: return false
        if (!target.incognito) return false
        val wasActive = _uiState.value.activeSessionId == id
        if (wasActive && _uiState.value.isGenerating) stopGeneration()
        if (wasActive) {
            tts.stop()
            setSpeakingMessage(null)
        }

        _uiState.update { state ->
            val remaining = state.sessions.filterNot { it.id == id }
            if (!wasActive) {
                state.copy(sessions = remaining)
            } else {
                val normalSession = remaining.firstOrNull { !it.incognito }
                if (normalSession != null) {
                    state.copy(
                        sessions = remaining,
                        activeSessionId = normalSession.id,
                        input = "",
                        sessionSearchQuery = "",
                        editingMessageId = null
                    )
                } else {
                    val replacement = ChatSession(
                        title = "New session",
                        messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "New session started. How can I help?"))
                    )
                    state.copy(
                        sessions = listOf(replacement) + remaining,
                        activeSessionId = replacement.id,
                        input = "",
                        sessionSearchQuery = "",
                        editingMessageId = null
                    )
                }
            }
        }
        clearLastGenerationErrorForSession(id)
        persistChats()
        pushDiagnostics()
        return true
    }

    fun loadModel() {
        val path = _uiState.value.modelPathInput.trim()
        if (path.isBlank()) {
            _uiState.update { it.copy(modelStatus = localService.currentStatus(error = "Enter a .litertlm model path.")) }
            return
        }
        // Same mutual exclusion as the picker: never close the engine
        // while it is generating or extracting memories. The refusal is
        // published on the status error (visible in Settings) and on the
        // load message (visible on the chat screen), without superseding
        // or starting any load.
        localLoadRefusalMessage(
            isGenerating = _uiState.value.isGenerating,
            isMemoryBusy = _uiState.value.isMemoryBusy
        )?.let { refusal ->
            _uiState.update {
                it.copy(
                    localModelLoadMessage = refusal,
                    modelStatus = localService.currentStatus(configuredPath = path, error = refusal)
                )
            }
            pushDiagnostics()
            return
        }
        // A Settings load is the newest local intent and supersedes any
        // pending picker load: the old job is cancelled, its generation is
        // invalidated, and only this request may publish its result.
        supersedePendingLocalLoad()
        val requestId = localModelLoadGate.begin()
        _uiState.update { it.copy(localModelLoadPendingPath = null, localModelLoadMessage = null) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val result = loadLocalModelPath(path)
            if (!localModelLoadGate.isCurrent(requestId)) return@launch
            localModelLoadGate.clearIfCurrent(requestId)
            _uiState.update { state ->
                state.copy(
                    modelStatus = result.getOrElse {
                        localService.currentStatus(configuredPath = path, error = "Failed to load model")
                    }
                )
            }
            pushDiagnostics()
        }
        localModelLoadJob = job
        job.start()
    }

    // Shared load path for Settings "Load model" and picker selection: marks
    // the model loading, times and logs the attempt, and returns the service
    // result. Callers own the final modelStatus/selection update.
    private suspend fun loadLocalModelPath(path: String): Result<ModelStatus> {
        _uiState.update { it.copy(modelStatus = localService.currentStatus(configuredPath = path, loading = true)) }
        val t0 = System.currentTimeMillis()
        val result = localService.loadModel(path, _uiState.value.useGpu)
        lastModelLoadMs = System.currentTimeMillis() - t0
        Log.i("FRIDAY", "MODEL: ${result.fold(onSuccess = { "loaded" }, onFailure = { "failed: ${it.javaClass.simpleName}" })} in $lastModelLoadMs ms (${path.substringAfterLast('/')})")
        return result
    }

    fun unloadModel() {
        // Unload supersedes any pending local load so its completion cannot
        // publish a ready status after the unload. It is itself a pending
        // gated operation: beginning a gate request and publishing an
        // unloading status blocks local sends, regenerate, and memory
        // extraction until the unload settles, instead of leaving the
        // status ready while the engine is being closed underneath them.
        supersedePendingLocalLoad()
        val requestId = localModelLoadGate.begin()
        _uiState.update {
            it.copy(
                localModelLoadPendingPath = null,
                localModelLoadMessage = null,
                modelStatus = ModelStatus(
                    configuredPath = it.modelPathInput,
                    resolvedPath = it.modelStatus.resolvedPath,
                    isReady = false,
                    isLoading = true,
                    statusText = "Unloading model..."
                )
            )
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val status = localService.unload()
                // A newer load, remote selection, or unload supersedes this
                // request and wins; a stale unload publishes nothing.
                if (!localModelLoadGate.isCurrent(requestId)) return@launch
                localModelLoadGate.clearIfCurrent(requestId)
                _uiState.update {
                    it.copy(
                        localModelLoadPendingPath = null,
                        localModelLoadMessage = null,
                        modelStatus = status.copy(configuredPath = it.modelPathInput)
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!localModelLoadGate.isCurrent(requestId)) return@launch
                localModelLoadGate.clearIfCurrent(requestId)
                // The service refuses to unload while a generation (reply
                // or memory extraction) is active and leaves the engine
                // loaded. Report that with a sanitized visible message and
                // restore the truthful loaded status, never the raw error.
                Log.w("FRIDAY", "MODEL: unload failed: ${e.javaClass.simpleName}")
                _uiState.update {
                    it.copy(
                        localModelLoadPendingPath = null,
                        localModelLoadMessage = LOCAL_MODEL_UNLOAD_FAILED_MESSAGE,
                        modelStatus = localService.currentStatus(
                            configuredPath = it.modelPathInput,
                            error = LOCAL_MODEL_UNLOAD_FAILED_MESSAGE
                        )
                    )
                }
            }
            pushDiagnostics()
        }
        localModelLoadJob = job
        job.start()
    }

    private fun cancelActiveGeneration(markStopped: Boolean) {
        pendingAgentGoal = null
        pendingBrowserGoal = null
        // A cancelled run must never keep waiting on its confirmation dialog.
        denyPendingAgentConfirmation()
        val prevId = activeGenerationId
        if (prevId != 0L) {
            activeGenerationId = 0L
            Log.i("FRIDAY", "GEN: cancelled by user")
            tts.stop()
            setSpeakingMessage(null)
        }
        generationJob?.cancel()
        generationJob = null
        if (markStopped) {
            _uiState.update { state ->
                val hadStreaming = state.sessions.any { s -> s.messages.any { it.isStreaming } }
                state.copy(
                    isGenerating = false,
                    nextMessageConfigPending = false,
                    metrics = state.metrics.copy(finishedAtMs = System.currentTimeMillis()),
                    sessions = state.sessions.map { session ->
                        session.copy(
                            messages = session.messages.map { m ->
                                if (m.isStreaming) m.copy(isStreaming = false, content = m.content.ifBlank { "(stopped)" }) else m
                            },
                            updatedAt = if (hadStreaming) System.currentTimeMillis() else session.updatedAt
                        )
                    }
                )
            }
            persistChats()
        }
    }

    fun stopGeneration() {
        if (!_uiState.value.isGenerating) return
        activeAgentController?.cancel()
        // Close the detached browser WebView before cancelling the run so a stop
        // never leaves a live WebView behind (close() is idempotent on Main).
        val browserExecutor = activeWebViewBrowserExecutor
        activeWebViewBrowserExecutor = null
        if (browserExecutor != null) {
            viewModelScope.launch {
                runCatching { browserExecutor.close() }
            }
        }
        cancelActiveGeneration(markStopped = true)
    }

    /**
     * Resolves the pending sensitive-action confirmation from the UI. [id]
     * must name the currently pending request (see [AgentConfirmationRequest.id]);
     * a stale id, a double resolve, or an answer to a superseded request is a
     * safe no-op. [allow] true lets the gated step run; false (including a
     * dialog dismissal) denies it, the step fails and the agent run stops.
     */
    fun resolveAgentConfirmation(id: String, allow: Boolean) {
        val resolved = agentConfirmationRegistry.resolve(id, allow)
        if (!resolved) return
        _uiState.update { state ->
            if (state.agentConfirmation?.id == id) state.copy(agentConfirmation = null) else state
        }
    }

    /**
     * Denies whatever confirmation is pending, if any, without needing its
     * id. Used by cancel/stop paths so a stopped run never leaves a dialog
     * behind or hangs on a stale request.
     */
    private fun denyPendingAgentConfirmation() {
        val deniedId = agentConfirmationRegistry.denyPending() ?: return
        _uiState.update { state ->
            if (state.agentConfirmation?.id == deniedId) state.copy(agentConfirmation = null) else state
        }
    }

    /**
     * Suspends the agent run until the user answers the confirmation dialog
     * for [action], or [AGENT_CONFIRMATION_TIMEOUT_MS] elapses. The whole
     * lifecycle (publish, timeout, supersede, cleanup) is owned by
     * [AgentConfirmationFlow]; a timeout surfaces as
     * [AgentConfirmationOutcome.TIMED_OUT] so the step can say
     * "No answer in time" instead of blaming the user. [goal] is the task goal
     * of the run this request belongs to, passed in per call (captured by the
     * run's own gate closure) so the dialog shows the right task even if a
     * newer run has started in the meantime.
     */
    private suspend fun requestAgentConfirmation(
        action: AgentAction,
        goal: String?
    ): AgentConfirmationOutcome =
        agentConfirmationFlow.request(
            action = action,
            goal = goal,
            onRequest = { request ->
                _uiState.update { it.copy(agentConfirmation = request) }
            },
            onCleared = {
                _uiState.update { it.copy(agentConfirmation = null) }
            }
        )

    /**
     * Shows a short usage hint as an assistant message (never sent as chat)
     * and clears the composer. Used for a bare `/agent` command with no goal.
     */
    private fun showAgentUsageHint() {
        val hint = AGENT_USAGE_MESSAGE
        _uiState.update { state ->
            val session = state.activeSession
            if (session == null) {
                val created = ChatSession(
                    title = "Agent",
                    messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = hint))
                )
                state.copy(
                    input = "",
                    sessions = listOf(created) + state.sessions,
                    activeSessionId = created.id
                )
            } else {
                state.copy(
                    input = "",
                    sessions = state.sessions.map { s ->
                        if (s.id == session.id) {
                            s.copy(
                                messages = s.messages + ChatMessage(role = ChatRole.ASSISTANT, content = hint),
                                updatedAt = System.currentTimeMillis()
                            )
                        } else {
                            s
                        }
                    }
                )
            }
        }
        persistChats()
    }

    /**
     * Captures the current screen for planning once the handoff is ready.
     * Keeps polling up to [AGENT_SCREEN_READY_TIMEOUT_MS] while the just-sent
     * draft is still visible in an editable field, so a slow recomposition
     * cannot hand the planner the composer draft. Returns the last snapshot
     * (possibly still stale or null); [AgentCapturePolicy.validate] decides
     * whether it is usable and produces the failure message otherwise.
     */
    private suspend fun captureReadyScreen(draft: String): ScreenSummary? {
        if (!AgentBridge.isServiceConnected()) return null
        fun capture(): ScreenSummary? = try {
            AgentBridge.captureScreenSummary()
        } catch (e: Exception) {
            null
        }
        val deadline = System.currentTimeMillis() + AGENT_SCREEN_READY_TIMEOUT_MS
        var summary = capture()
        while (System.currentTimeMillis() < deadline) {
            if (summary != null && !AgentCapturePolicy.editableContainsDraft(summary, draft)) {
                return summary
            }
            delay(AGENT_SCREEN_READY_POLL_MS)
            summary = capture()
        }
        return summary
    }

    fun regenerateLastResponse() {
        pendingAgentGoal = null
        pendingBrowserGoal = null
        if (_uiState.value.isGenerating || _uiState.value.isMemoryBusy) return
        if (isLocalLoadSendBlocked()) {
            _uiState.update { it.copy(localModelLoadMessage = localBusySendMessage()) }
            return
        }
        cancelActiveGeneration(markStopped = false)
        val session = _uiState.value.activeSession ?: return
        val lastAssistantIdx = session.messages.indexOfLast { it.role == ChatRole.ASSISTANT }
        val lastUserIdx = session.messages.indexOfLast { it.role == ChatRole.USER }
        if (lastAssistantIdx == -1 || lastUserIdx == -1 || lastUserIdx > lastAssistantIdx) return
        val prompt = session.messages[lastUserIdx].content
        val trimmed = session.messages.take(lastUserIdx + 1)
        // M3: replay must keep the original routing. A stored "/browser X" turn has to
        // regenerate as a browser task, not fall through to normal chat.
        val replayedBrowserTurn = prompt.startsWith("/browser ") ||
            session.messages[lastAssistantIdx].content.startsWith("Browser task:")
        if (replayedBrowserTurn) {
            pendingBrowserGoal = prompt.removePrefix("/browser ").trim()
        }
        val assistantId = java.util.UUID.randomUUID().toString()
        val placeholder = ChatMessage(id = assistantId, role = ChatRole.ASSISTANT, content = "", isStreaming = true)
        _uiState.update { state ->
            state.copy(
                isGenerating = true,
                editingMessageId = null,
                sessions = state.sessions.map { s ->
                    if (s.id == session.id) s.copy(messages = trimmed + placeholder, updatedAt = System.currentTimeMillis()) else s
                }
            )
        }
        startGeneration(session.id, prompt, trimmed, assistantId)
        persistChats()
    }

    fun renameSession(sessionId: String, title: String) {
        val t = title.trim().ifBlank { "New session" }
        _uiState.update { state ->
            state.copy(sessions = state.sessions.map { s -> if (s.id == sessionId) s.copy(title = t, updatedAt = System.currentTimeMillis()) else s })
        }
        persistChats()
    }

    fun clearCurrentSession(onResult: (Boolean) -> Unit = {}) {
        val state = _uiState.value
        if (IncognitoPolicy.shouldDiscardOnClear(state.activeSession)) {
            discardIncognitoSession(state.activeSessionId)
            onResult(true)
            return
        }
        if (_uiState.value.isGenerating) stopGeneration()
        val sessionId = _uiState.value.activeSessionId
        chatPersistJob?.cancel()
        synchronized(streamingPersistStateLock) {
            streamingChatPersistJob?.cancel()
            streamingChatPersistGate.reset()
        }
        val savePoint = chatPersistenceCoordinator.captureSavePoint()
        chatPersistenceScope.launch(Dispatchers.IO) {
            var durableSuccess = false
            val saveAccepted = chatPersistenceCoordinator.runSave(savePoint) {
                val current = _uiState.value
                val target = current.sessions.firstOrNull { it.id == sessionId }
                if (target == null) {
                    durableSuccess = true
                } else {
                    val clearedMessage = ChatMessage(
                        role = ChatRole.ASSISTANT,
                        content = "Chat cleared. How can I help?"
                    )
                    val clearedAt = System.currentTimeMillis()
                    val clearedSessions = current.sessions.map { session ->
                        if (session.id == sessionId) {
                            session.copy(
                                title = "New session",
                                messages = listOf(clearedMessage),
                                updatedAt = clearedAt
                            )
                        } else {
                            session
                        }
                    }
                    val normalSessions = clearedSessions.filterNot { it.incognito }
                    val activeId = normalSessions
                        .firstOrNull { it.id == current.activeSessionId }
                        ?.id
                        ?: normalSessions.firstOrNull()?.id
                        .orEmpty()
                    durableSuccess = chatStore.save(normalSessions, activeId)
                    if (durableSuccess) {
                        _uiState.update { uiState ->
                            uiState.copy(
                                editingMessageId = null,
                                sessions = uiState.sessions.map { session ->
                                    if (session.id == sessionId) {
                                        session.copy(
                                            title = "New session",
                                            messages = listOf(clearedMessage),
                                            updatedAt = clearedAt
                                        )
                                    } else {
                                        session
                                    }
                                }
                            )
                        }
                    }
                }
            }
            val succeeded = saveAccepted && durableSuccess
            if (succeeded) {
                updateLastPersistenceError { currentError ->
                    LocalPersistencePolicy.persistenceErrorAfterSave(currentError, saveSucceeded = true)
                }
                clearLastGenerationErrorForSession(sessionId)
                if (_uiState.value.speakReplies && _uiState.value.activeSessionId == sessionId) {
                    if (!tts.isUnavailable()) {
                        _uiState.value.activeSession?.messages?.firstOrNull()?.id?.let { setSpeakingMessage(it) }
                        tts.speak("Chat cleared. How can I help?")
                    }
                }
            } else {
                updateLastPersistenceError {
                    LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR
                }
                updateLastGenerationError(sessionId = sessionId) {
                    LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR
                }
            }
            pushDiagnostics()
            viewModelScope.launch { onResult(succeeded) }
        }
    }

    fun clearAllChats(onResult: (Boolean) -> Unit = {}) {
        if (_uiState.value.isGenerating) stopGeneration()
        chatPersistJob?.cancel()
        synchronized(streamingPersistStateLock) {
            streamingChatPersistJob?.cancel()
            streamingChatPersistGate.reset()
        }
        chatPersistenceCoordinator.startClear(
            scope = chatPersistenceScope,
            onComplete = { succeeded ->
                viewModelScope.launch { onResult(succeeded) }
            },
            clearAction = { clearAllChatsPersistence() }
        )
        chatStatePersistencePoint = chatPersistenceCoordinator.captureSavePoint()
    }

    private suspend fun clearAllChatsPersistence(): Boolean {
        val cleared = chatStore.clearAndPersistEmptyState()
        if (cleared) {
            _uiState.update {
                it.copy(
                    sessions = emptyList(),
                    activeSessionId = "",
                    input = "",
                    sessionSearchQuery = "",
                    editingMessageId = null
                )
            }
            updateLastPersistenceError { currentError ->
                LocalPersistencePolicy.persistenceErrorAfterSave(currentError, saveSucceeded = true)
            }
            clearLastGenerationError()
        } else {
            updateLastPersistenceError {
                LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR
            }
            updateLastGenerationError {
                LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR
            }
        }
        pushDiagnostics()
        return cleared
    }

    fun exportChatsJson(): String {
        val s = _uiState.value
        return chatStore.exportJson(s.sessions, s.activeSessionId)
    }

    fun importChatsJson(json: String): Boolean {
        val (sessions, activeId) = chatStore.parseImport(json)
        if (sessions.isEmpty()) return false
        if (_uiState.value.isGenerating) stopGeneration()
        val fixed = sessions.map { s -> s.copy(messages = s.messages.map { it.copy(isStreaming = false) }) }
        val resolvedActive = fixed.firstOrNull { it.id == activeId }?.id ?: fixed.first().id
        _uiState.update {
            it.copy(
                sessions = fixed,
                activeSessionId = resolvedActive,
                settingsOpen = false,
                chatsStorageOpen = false,
                personaMemoryOpen = false,
                editingMessageId = null,
                input = "",
                sessionSearchQuery = "",
                isGenerating = false
            )
        }
        persistChats()
        pushDiagnostics()
        return true
    }

    fun startEditMessage(messageId: String) {
        val session = _uiState.value.activeSession ?: return
        val msg = session.messages.firstOrNull { it.id == messageId && it.role == ChatRole.USER } ?: return
        _uiState.update { it.copy(input = msg.content, editingMessageId = messageId) }
    }

    fun cancelEdit() {
        _uiState.update { it.copy(editingMessageId = null, input = "") }
    }

    fun sendMessage() {
        pendingAgentGoal = null
        pendingBrowserGoal = null
        val prompt = _uiState.value.input.trim()
        if (prompt.isBlank() || _uiState.value.isGenerating || _uiState.value.isMemoryBusy) return
        // Deterministic quick intents run before any model or local-engine
        // work: they need no API key, no loaded model, and no network.
        // Agent/browser requests, agent mode, and edit-resends take their own
        // paths. Everything else falls through to the model.
        val quickIntent = quickIntentFor(prompt, _uiState.value)
        if (quickIntent != null) {
            sendQuickIntent(prompt, quickIntent)
            return
        }
        // Never generate from a local engine while a load is pending: the
        // load closes the previous engine, so a send here could race it.
        // Reject the send, keep the draft intact for a retry, and say why.
        if (isLocalLoadSendBlocked()) {
            _uiState.update { it.copy(localModelLoadMessage = localBusySendMessage()) }
            return
        }
        // Detect browser request: /browser prefix
        val isBrowserRequest = prompt.startsWith("/browser ")
        // Detect agent request: standalone /agent token (with or without a
        // trailing space) or agentModeEnabled. A bare /agent with no goal is
        // still the command, never chat: show usage guidance and return.
        val agentCommand = AgentCommand.parse(prompt)
        if (isBrowserRequest) {
            pendingBrowserGoal = prompt.removePrefix("/browser ").trim()
            pendingAgentGoal = null
        } else if (agentCommand != null) {
            if (agentCommand.goal.isBlank()) {
                showAgentUsageHint()
                return
            }
            pendingAgentGoal = agentCommand.goal
            pendingBrowserGoal = null
        } else if (_uiState.value.agentModeEnabled) {
            pendingAgentGoal = prompt
            pendingBrowserGoal = null
        }
        cancelActiveGeneration(markStopped = false)

        var stateNow = _uiState.value
        var session = stateNow.activeSession
        if (session == null) {
            val created = ChatSession(
                title = "New session",
                messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "New session started. How can I help?"))
            )
            _uiState.update { state -> state.copy(sessions = listOf(created) + state.sessions, activeSessionId = created.id) }
            stateNow = _uiState.value
            session = stateNow.activeSession ?: return
        }
        val sessionId = session.id
        val editingId = stateNow.editingMessageId
        val assistantId = java.util.UUID.randomUUID().toString()
        val placeholder = ChatMessage(id = assistantId, role = ChatRole.ASSISTANT, content = "", isStreaming = true)

        if (editingId != null) {
            val idx = session.messages.indexOfFirst { it.id == editingId }
            if (idx >= 0) {
                val base = session.messages.take(idx)
                val userMsg = session.messages[idx].copy(content = prompt, timestamp = System.currentTimeMillis())
                val newMessages = base + userMsg + placeholder
                _uiState.update { state ->
                    state.copy(
                        input = "",
                        isGenerating = true,
                        editingMessageId = null,
                        sessions = state.sessions.map { s ->
                            if (s.id == sessionId) s.copy(messages = newMessages, updatedAt = System.currentTimeMillis()) else s
                        }
                    )
                }
                startGeneration(sessionId, prompt, base, assistantId)
                persistChats()
                return
            }
        }

        val history = session.messages
        val userMsg = ChatMessage(role = ChatRole.USER, content = prompt)
        _uiState.update { state ->
            state.copy(
                input = "",
                isGenerating = true,
                editingMessageId = null,
                sessions = state.sessions.map { s ->
                    if (s.id == sessionId) {
                        val title = if (s.messages.count { it.role == ChatRole.USER } == 0)
                            prompt.take(32).ifBlank { s.title } else s.title
                        s.copy(
                            title = title,
                            messages = s.messages + userMsg + placeholder,
                            updatedAt = System.currentTimeMillis()
                        )
                    } else s
                }
            )
        }

        startGeneration(sessionId, prompt, history, assistantId)
        persistChats() // save user message/placeholder immediately
    }

    /**
     * Returns the deterministic quick intent for [prompt], or null when the
     * message must go to the normal model/agent/browser path. Agent mode,
     * `/agent`, `/browser`, and editing an existing message always win so a
     * quick intent can never hijack an agent goal or an edit-resend.
     */
    private fun quickIntentFor(prompt: String, state: ChatUiState): QuickIntent? {
        if (state.agentModeEnabled) return null
        if (state.editingMessageId != null) return null
        if (prompt.startsWith("/browser ")) return null
        if (AgentCommand.isCommand(prompt)) return null
        return QuickIntentParser.parse(prompt)
    }

    private data class QuickIntentResult(
        val text: String,
        val error: Boolean = false,
        val memoryToSave: String? = null
    )

    /**
     * Appends a user message and a deterministic assistant reply without
     * touching the model/API path. Side-effect intents launch an external
     * screen and fall back to an error reply when nothing can handle it;
     * memory commands write to the manual memory store and are refused in
     * incognito chats.
     */
    private fun sendQuickIntent(prompt: String, intent: QuickIntent) {
        var stateNow = _uiState.value
        var session = stateNow.activeSession
        if (session == null) {
            val created = ChatSession(
                title = "New session",
                messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "New session started. How can I help?"))
            )
            _uiState.update { state -> state.copy(sessions = listOf(created) + state.sessions, activeSessionId = created.id) }
            stateNow = _uiState.value
            session = stateNow.activeSession ?: return
        }
        val sessionId = session.id
        val assistantId = java.util.UUID.randomUUID().toString()
        val result = runQuickIntent(intent, session.incognito)
        val userMsg = ChatMessage(role = ChatRole.USER, content = prompt)
        val assistantMsg = ChatMessage(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            content = result.text,
            isError = result.error
        )
        if (result.memoryToSave != null) {
            addMemory(result.memoryToSave)
        }
        _uiState.update { state ->
            state.copy(
                input = "",
                editingMessageId = null,
                metrics = GenerationMetrics(),
                sessions = state.sessions.map { s ->
                    if (s.id == sessionId) {
                        val title = if (s.messages.count { it.role == ChatRole.USER } == 0)
                            prompt.take(32).ifBlank { s.title } else s.title
                        s.copy(
                            title = title,
                            messages = s.messages + userMsg + assistantMsg,
                            updatedAt = System.currentTimeMillis()
                        )
                    } else s
                }
            )
        }
        Log.i("FRIDAY", "QUICK: handled ${intent::class.simpleName} session=$sessionId")
        maybeSpeakReply(result.text, assistantId)
        persistChats()
    }

    private fun runQuickIntent(intent: QuickIntent, incognito: Boolean): QuickIntentResult {
        val now = ZonedDateTime.now()
        return when (intent) {
            QuickIntent.TimeNow -> QuickIntentResult(QuickIntentReplies.time(now))
            QuickIntent.DateToday -> QuickIntentResult(QuickIntentReplies.date(now))
            is QuickIntent.Calculate -> QuickIntentResult(QuickIntentReplies.math(intent.expression, intent.value))
            is QuickIntent.Remember -> {
                if (incognito) {
                    QuickIntentResult(QuickIntentReplies.MEMORY_DISABLED_IN_INCOGNITO)
                } else {
                    QuickIntentResult(
                        text = QuickIntentReplies.memorySaved(intent.content),
                        memoryToSave = intent.content
                    )
                }
            }
            QuickIntent.OpenSettings,
            QuickIntent.OpenYouTube,
            is QuickIntent.OpenUrl,
            is QuickIntent.WebSearch -> {
                if (launchQuickIntent(intent)) {
                    QuickIntentResult(QuickIntentReplies.opening(intent))
                } else {
                    QuickIntentResult(QuickIntentReplies.openFailed(intent), error = true)
                }
            }
        }
    }

    private fun launchQuickIntent(intent: QuickIntent): Boolean {
        val application = getApplication<Application>()
        val launch: Intent = when (intent) {
            QuickIntent.OpenSettings -> Intent(Settings.ACTION_SETTINGS)
            QuickIntent.OpenYouTube ->
                application.packageManager.getLaunchIntentForPackage(YOUTUBE_PACKAGE) ?: return false
            is QuickIntent.OpenUrl -> Intent(Intent.ACTION_VIEW, Uri.parse(intent.url))
            is QuickIntent.WebSearch -> Intent(Intent.ACTION_VIEW, Uri.parse(QuickIntentReplies.searchUrl(intent.query)))
            else -> return false
        }
        return runCatching {
            application.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrElse { failure ->
            Log.w("FRIDAY", "QUICK: launch failed (${failure.javaClass.simpleName})")
            false
        }
    }

    private fun isValidEndpointUrl(url: String): Boolean =
        EndpointSecurity.isSecureEndpoint(url.trim())

    private fun isActiveGeneration(id: Long): Boolean = activeGenerationId == id

    private fun startGeneration(sessionId: String, prompt: String, history: List<ChatMessage>, assistantId: String) {
        val myId = generationId.incrementAndGet()
        synchronized(streamingPersistStateLock) {
            streamingChatPersistStopping = false
        }
        activeGenerationId = myId
        val start = System.currentTimeMillis()
        // Snapshot the active configuration before the request starts. Provider,
        // model, and thinking changes made while this request runs are applied
        // to the next message instead of mutating the in-flight request.
        val modeSnapshot = _uiState.value.inferenceMode
        val apiConfigSnapshot = _uiState.value.apiConfig
        val localStatusSnapshot = _uiState.value.modelStatus
        val localLoadPendingSnapshot =
            modeSnapshot == InferenceMode.LOCAL &&
                (localModelLoadGate.hasPending() ||
                    _uiState.value.localModelLoadPendingPath != null ||
                    localStatusSnapshot.isLoading)
        val localBusyMessageSnapshot =
            if (localStatusSnapshot.statusText.startsWith("Unloading model")) {
                LOCAL_MODEL_UNLOADING_SEND_MESSAGE
            } else {
                LOCAL_MODEL_LOADING_SEND_MESSAGE
            }
        val modeLabel = if (modeSnapshot == InferenceMode.REMOTE_API) "remote" else "local"
        val modelName = if (modeSnapshot == InferenceMode.REMOTE_API) {
            apiConfigSnapshot.model.ifBlank { "remote-api" }
        } else {
            localStatusSnapshot.resolvedPath?.substringAfterLast('/') ?: "local-model"
        }
        val generationSession = _uiState.value.sessions.firstOrNull { it.id == sessionId }
        val personaConfigSnapshot = _uiState.value.personaConfig
        val memoryItemsSnapshot = _uiState.value.memories
        val persona = personaConfigSnapshot.systemPrompt
        val memories = generationSession?.let {
            MemoryContext.forSession(it, personaConfigSnapshot.useMemories, memoryItemsSnapshot)
        }.orEmpty()

        // Compute browser goal BEFORE agent goal: (a) prompt "/browser " prefix, else (b) pendingBrowserGoal
        val browserGoal = when {
            prompt.startsWith("/browser ") -> prompt.removePrefix("/browser ").trim()
            pendingBrowserGoal != null -> pendingBrowserGoal
            else -> null
        }
        // Consumed on every path so a pending goal cannot leak into the next run.
        pendingBrowserGoal = null
        // Compute agent goal: (a) standalone /agent command token, else (b) pendingAgentGoal, else (c) agentModeEnabled ? prompt : null
        val parsedAgentCommand = AgentCommand.parse(prompt)
        val agentGoal = when {
            parsedAgentCommand != null -> parsedAgentCommand.goal.ifBlank { null }
            pendingAgentGoal != null -> {
                val goal = pendingAgentGoal
                pendingAgentGoal = null
                goal
            }
            _uiState.value.agentModeEnabled -> prompt
            else -> null
        }
        // Priority: browserGoal (explicit /browser or pendingBrowser) wins over agentGoal
        if (browserGoal != null) {
            // Consume pendingAgentGoal on browser path too (no leak into next send)
            pendingAgentGoal = null
        } else if (pendingAgentGoal != null && agentGoal != null) {
            pendingAgentGoal = null
        }

        // B4: a new run must never inherit the previous run's agent card, whichever
        // branch it takes (mode switch, retry, regenerate).
        _uiState.update {
            it.copy(
                metrics = GenerationMetrics(startedAtMs = start, modelName = modelName, mode = modeLabel),
                agentTaskState = null
            )
        }
        Log.i("FRIDAY", "GEN: start mode=$modeLabel model=$modelName history=${history.size} browser=${browserGoal != null} agent=${agentGoal != null}")
        generationJob = viewModelScope.launch {
            // Browser branch FIRST when browserGoal != null
            if (browserGoal != null) {
                // Gate: agent must be enabled
                if (!agentSettingsStore.isEnabled()) {
                    val msg = "Agent is off. Enable it in Settings > Agent setup."
                    if (isActiveGeneration(myId)) {
                        appendToAssistant(sessionId, assistantId, msg, done = true, error = true)
                    }
                    return@launch
                }
                // Planner: uses same local/remote lambda as agent branch
                val generate: suspend (String, String) -> String = when (modeSnapshot) {
                    InferenceMode.REMOTE_API -> { system, user ->
                        apiService.generateReply(user, emptyList(), apiConfigSnapshot, system, emptyList())
                    }
                    InferenceMode.LOCAL -> { system, user ->
                        var latest = ""
                        localService.generateReply(user, emptyList(), system, emptyList()).collect { latest = it }
                        latest
                    }
                }
                val browserPlanner = PromptBrowserPlanner(generate)
                // Executor: detached WebView, no UI display in v1
                val appContext = getApplication<Application>().applicationContext
                val executor = WebViewBrowserExecutor(appContext)
                activeWebViewBrowserExecutor = executor
                var cumulative = StringBuilder("Browser task: $browserGoal")
                try {
                    val runner = BrowserAgentRunner(browserPlanner, executor, maxSteps = agentSettingsStore.maxSteps())
                    val events = runner.run(browserGoal)
                    var lines = mutableListOf<String>()
                    events.collect { event ->
                        if (!isActiveGeneration(myId)) return@collect
                        when (event) {
                            is BrowserAgentEvent.Started -> {
                                lines = mutableListOf("Browser task: ${event.goal}")
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = false, error = false)
                            }
                            is BrowserAgentEvent.ActionPlanned -> {
                                val label = browserActionLabel(event.action)
                                lines = (lines.filterNot { it.startsWith("${event.step}.") } + "${event.step}. $label [planned]").toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = false, error = false)
                            }
                            is BrowserAgentEvent.ActionStarted -> {
                                lines = (lines.filterNot { it.startsWith("${event.step}.") } + "${event.step}. ${browserActionLabel(event.action)} [running]").toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = false, error = false)
                            }
                            is BrowserAgentEvent.ActionCompleted -> {
                                lines = (lines.filterNot { it.startsWith("${event.step}.") } + "${event.step}. ${browserActionLabel(event.action)} [done]").toMutableList()
                                if (event.output != null && event.output.isNotBlank()) {
                                    lines += "  Output: ${event.output.take(200)}"
                                }
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = false, error = false)
                            }
                            is BrowserAgentEvent.ActionFailed -> {
                                lines = (lines.filterNot { it.startsWith("${event.step}.") } + "${event.step}. ${browserActionLabel(event.action)} [failed] ${event.reason}").toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = false, error = false)
                            }
                            is BrowserAgentEvent.PlanningFailed -> {
                                lines = (lines + "Planning failed: ${event.message}").toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = true, error = true)
                                return@collect
                            }
                            is BrowserAgentEvent.Finished -> {
                                val msg = if (event.awaitingUser) "Waiting for input: ${event.message}" else event.message
                                lines = (lines + msg).toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = true, error = false)
                                return@collect
                            }
                            is BrowserAgentEvent.Cancelled -> {
                                lines = (lines + "Cancelled: ${event.reason}").toMutableList()
                                cumulative = StringBuilder(lines.joinToString("\n"))
                                appendToAssistant(sessionId, assistantId, cumulative.toString(), done = true, error = false)
                                return@collect
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    if (isActiveGeneration(myId)) {
                        val msg = cumulative.toString() + "\nCancelled"
                        withContext(kotlinx.coroutines.NonCancellable) {
                            appendToAssistant(sessionId, assistantId, msg, done = true, error = false)
                        }
                    }
                    throw e
                } finally {
                    if (activeWebViewBrowserExecutor === executor) {
                        activeWebViewBrowserExecutor = null
                    }
                    withContext(kotlinx.coroutines.NonCancellable) {
                        executor.close()
                    }
                }
                return@launch
            }
            // Agent branch FIRST when agentGoal != null
            if (agentGoal != null) {
                var controller: AgentController? = null
                try {
                    if (!agentSettingsStore.isEnabled()) {
                        val msg = "Agent is off. Enable it in Settings > Agent setup."
                        if (isActiveGeneration(myId)) {
                            appendToAssistant(sessionId, assistantId, msg, done = true, error = true)
                            _uiState.update { it.copy(agentTaskState = AgentUiState(
                                status = AgentRunStatus.FAILED,
                                goal = agentGoal,
                                steps = emptyList(),
                                message = msg
                            )) }
                        }
                        return@launch
                    }
                    val planner: PromptAgentPlanner = when (modeSnapshot) {
                        InferenceMode.REMOTE_API -> FridayAgentPlannerFactory.createRemotePlanner(apiService, apiConfigSnapshot)
                        InferenceMode.LOCAL -> FridayAgentPlannerFactory.createSimplePlanner { system, user ->
                            var latest = ""
                            localService.generateReply(user, emptyList(), system, emptyList()).collect { latest = it }
                            latest
                        }
                    }
                    // Screen handoff: the composer is cleared in the same state
                    // update that starts the run, but Compose recomposes
                    // asynchronously. Keep the short settle delay, then poll
                    // until the just-sent draft is no longer in an editable
                    // field (instead of trusting a fixed delay alone), and fail
                    // with a clear message if the captured screen is not usable
                    // (service gone, empty window, or stale draft still showing).
                    delay(AGENT_PRE_CAPTURE_SETTLE_MS)
                    val screenSummary = captureReadyScreen(agentGoal)
                    val captureFailure = AgentCapturePolicy.validate(screenSummary, agentGoal)
                    if (screenSummary == null || captureFailure != null) {
                        val failure = captureFailure ?: AgentCapturePolicy.NO_SCREEN_MESSAGE
                        if (isActiveGeneration(myId)) {
                            appendToAssistant(sessionId, assistantId, failure, done = true, error = true)
                            _uiState.update { it.copy(agentTaskState = AgentUiState(
                                status = AgentRunStatus.FAILED,
                                goal = agentGoal,
                                steps = emptyList(),
                                message = failure
                            )) }
                        }
                        return@launch
                    }
                    // v1 limitation: while composing in Friday, the captured
                    // foreground window is Friday itself, not the target app.
                    // Tell the planner explicitly when that is what it sees.
                    val ownPackage = getApplication<Application>().packageName
                    val screenText = buildString {
                        if (screenSummary.packageName == ownPackage) append(AGENT_OWN_SCREEN_NOTE)
                        append(ScreenSummaryFormatter.format(screenSummary))
                    }
                    // Sensitive actions (pay, submit, delete, type into card
                    // fields, ...) are gated behind a user Allow/Deny dialog
                    // while the confirmation setting is on. nodeId-only
                    // actions are resolved against the live screen and failed
                    // closed when no trustworthy label exists. Users who
                    // disable confirmation opt out of the gate.
                    // Scope note: this gate covers AgentAction steps only; the
                    // /browser BrowserAction path runs outside it and is not
                    // gated (documented limitation, see AgentConfirmationGate).
                    val confirmationGate = AgentConfirmationGate(
                        confirmEnabled = { agentSettingsStore.confirmSensitiveActions() },
                        // Capture this run's goal in its own gate closure so a
                        // late cleanup from an older run can never blank the
                        // goal shown for a newer run's confirmation dialog.
                        requestConfirmation = { action ->
                            requestAgentConfirmation(action, goal = agentGoal)
                        },
                        resolveLabel = { selector -> AgentBridge.describeTarget(selector) }
                    )
                    controller = AgentController(
                        planner = planner,
                        executor = { action ->
                            confirmationGate.execute(action) { agentAction ->
                                AgentBridge.execute(agentAction)
                            }
                        },
                        maxSteps = agentSettingsStore.maxSteps()
                    )
                    activeAgentController = controller
                    controller.run(agentGoal, screenText, this)
                    // Collect uiState until terminal
                    controller.uiState.collect { agentUiState ->
                        if (!isActiveGeneration(myId)) return@collect
                        _uiState.update { it.copy(agentTaskState = agentUiState) }
                        val isTerminal = AgentPresentation.isTerminal(agentUiState.status)
                        val render = buildString {
                            append("Agent goal: ${agentUiState.goal}\n")
                            if (agentUiState.steps.isNotEmpty()) {
                                agentUiState.steps.forEach { step ->
                                    append(AgentPresentation.transcriptLine(step))
                                    append("\n")
                                }
                            }
                            if (agentUiState.message.isNotBlank()) {
                                append("\n${agentUiState.message}")
                            }
                        }
                        // A run the user stopped (denied/unanswered confirmation)
                        // is presented as "Stopped" in the card; do not paint
                        // the transcript bubble as a red error for it either.
                        val isError = agentUiState.status == AgentRunStatus.FAILED && !agentUiState.stoppedByUser
                        appendToAssistant(sessionId, assistantId, render, done = isTerminal, error = isError)
                        if (isTerminal) return@collect
                    }
                } catch (e: CancellationException) {
                    // Ensure final state is captured
                    controller?.let { c ->
                        val finalState = c.uiState.value
                        _uiState.update { it.copy(agentTaskState = finalState) }
                    }
                    throw e
                } catch (e: Exception) {
                    val msg = "Agent error: ${e.message ?: "Unexpected error"}"
                    if (isActiveGeneration(myId)) {
                        appendToAssistant(sessionId, assistantId, msg, done = true, error = true)
                        _uiState.update { it.copy(agentTaskState = AgentUiState(
                            status = AgentRunStatus.FAILED,
                            goal = agentGoal,
                            steps = emptyList(),
                            message = msg
                        )) }
                    }
                } finally {
                    if (activeAgentController === controller) {
                        activeAgentController = null
                    }
                    // Safety net, not the normal completion path: the normal
                    // allow/deny/timeout/cancel cleanup inside
                    // AgentConfirmationFlow.request already clears the dialog
                    // on every regular exit. This only matters if a future
                    // change ever leaves a request pending outside that
                    // cleanup, so no run can end with a dialog behind. Guarded
                    // by the generation id so a superseded run cannot clear a
                    // newer run's pending request.
                    if (isActiveGeneration(myId)) {
                        denyPendingAgentConfirmation()
                    }
                }
                // Agent branch handled; skip normal generation
                return@launch
            }

            val mode = modeSnapshot
            val apiConfig = apiConfigSnapshot
            val localStatus = localStatusSnapshot
            val localLoadPending = localLoadPendingSnapshot
            var first = true
            var chunks = 0
            var terminalHandled = false
            try {
                when {
                    mode == InferenceMode.REMOTE_API -> {
                        if (!apiConfig.isConfigured) {
                            appendToAssistant(sessionId, assistantId, "Remote API mode is selected but no endpoint is configured. Open Settings and add an API base URL (and optional key/model).", done = true, error = true)
                        } else if (!isValidEndpointUrl(apiConfig.baseUrl)) {
                            appendToAssistant(sessionId, assistantId, "Remote API endpoint URL is invalid or not secure. Use a full https:// URL (e.g. https://api.example.com/v1). Cleartext http:// is not allowed.", done = true, error = true)
                        } else if (apiConfig.providerId != ApiProviderId.CUSTOM && apiConfig.apiKey.isBlank()) {
                            val providerName = ApiProviderCatalog.preset(apiConfig.providerId).displayName
                            appendToAssistant(sessionId, assistantId, "Add an API key for $providerName in Settings, or switch to Local before sending.", done = true, error = true)
                        } else {
                            val reply = apiService.generateReply(prompt, history, apiConfig, persona, memories)
                            val now = System.currentTimeMillis()
                            chunks = 1
                            if (isActiveGeneration(myId)) {
                                _uiState.update { it.copy(metrics = it.metrics.copy(firstTokenAtMs = it.metrics.firstTokenAtMs ?: now, finishedAtMs = now, outputChars = reply.length, chunkCount = chunks)) }
                            }
                            if (isActiveGeneration(myId)) {
                                appendToAssistant(sessionId, assistantId, reply.ifBlank { "(empty response)" }, done = true, error = false)
                                maybeSpeakReply(reply, assistantId)
                            }
                        }
                    }
                    localLoadPending || localStatus.isLoading -> {
                        // Defense in depth: sendMessage and regenerate reject
                        // while a load is pending, but never generate from an
                        // engine that a pending load is about to close.
                        if (isActiveGeneration(myId)) {
                            _uiState.update { it.copy(metrics = it.metrics.copy(finishedAtMs = System.currentTimeMillis(), outputChars = localBusyMessageSnapshot.length, chunkCount = 1)) }
                        }
                        if (isActiveGeneration(myId)) {
                            appendToAssistant(sessionId, assistantId, localBusyMessageSnapshot, done = true, error = true)
                        }
                    }
                    localStatus.isReady -> {
                        val localHistory = history
                            .filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
                            .mapNotNull { m ->
                                val role = if (m.role == ChatRole.USER) "User" else "Assistant"
                                val text = m.content.trim()
                                if (text.isBlank() || text == "Thinking...") null else role to text
                            }
                        var latest = ""
                        localService.generateReply(prompt, localHistory, persona, memories).collect { chunk ->
                            if (!isActiveGeneration(myId)) return@collect
                            latest = chunk
                            chunks++
                            if (first && latest.isNotBlank()) {
                                first = false
                                _uiState.update { state ->
                                    if (isActiveGeneration(myId)) state.copy(metrics = state.metrics.copy(firstTokenAtMs = System.currentTimeMillis())) else state
                                }
                            }
                            _uiState.update { state ->
                                if (isActiveGeneration(myId)) state.copy(metrics = state.metrics.copy(outputChars = latest.length, chunkCount = chunks)) else state
                            }
                            appendToAssistant(sessionId, assistantId, latest, done = false, error = false)
                            // Checkpoint every emitted local chunk. The persistence gate
                            // coalesces bursts while guaranteeing a trailing save.
                            persistStreamingChatProgress()
                        }
                        if (isActiveGeneration(myId)) {
                            _uiState.update { it.copy(metrics = it.metrics.copy(finishedAtMs = System.currentTimeMillis(), outputChars = latest.length, chunkCount = chunks)) }
                        }
                        if (isActiveGeneration(myId)) {
                            appendToAssistant(sessionId, assistantId, latest.ifBlank { "(empty response)" }, done = true, error = false)
                            maybeSpeakReply(latest, assistantId)
                        }
                    }
                    else -> {
                        val fallback = buildFallbackReply(prompt, localStatus, apiConfig)
                        if (isActiveGeneration(myId)) {
                            _uiState.update { it.copy(metrics = it.metrics.copy(finishedAtMs = System.currentTimeMillis(), outputChars = fallback.length, chunkCount = 1)) }
                        }
                        if (isActiveGeneration(myId)) {
                            appendToAssistant(sessionId, assistantId, fallback, done = true, error = false)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (isActiveGeneration(myId)) {
                    val current = _uiState.value.sessions.flatMap { it.messages }.firstOrNull { it.id == assistantId }
                    val stopped = current?.content?.ifBlank { "(stopped)" } ?: "(stopped)"
                    _uiState.update { state ->
                        if (isActiveGeneration(myId)) state.copy(metrics = state.metrics.copy(finishedAtMs = System.currentTimeMillis(), outputChars = stopped.length, chunkCount = chunks), isGenerating = false, nextMessageConfigPending = false) else state
                    }
                    if (current?.isStreaming != false) {
                        appendToAssistant(sessionId, assistantId, stopped, done = true, error = false)
                    } else {
                        persistChats()
                    }
                    activeGenerationId = 0L
                    generationJob = null
                    terminalHandled = true
                }
                throw e
            } catch (e: Exception) {
                if (isActiveGeneration(myId)) {
                    val safeError = IncognitoPolicy.sanitizeGenerationFailure(
                        session = generationSession,
                        rawMessage = e.message,
                        remote = mode == InferenceMode.REMOTE_API
                    )
                    val msg = "Error: $safeError"
                    updateLastGenerationError(sessionId) { safeError }
                    Log.w("FRIDAY", "GEN: error: $safeError")
                    _uiState.update { state ->
                        if (isActiveGeneration(myId)) state.copy(metrics = state.metrics.copy(finishedAtMs = System.currentTimeMillis(), outputChars = msg.length, chunkCount = chunks)) else state
                    }
                    appendToAssistant(sessionId, assistantId, msg, done = true, error = true)
                }
            } finally {
                if (!terminalHandled && isActiveGeneration(myId)) {
                    activeGenerationId = 0L
                    generationJob = null
                    _uiState.update { it.copy(isGenerating = false, nextMessageConfigPending = false) }
                    persistChats()
                }
                if (isActiveGeneration(myId) || terminalHandled) {
                    lastGenerationMs = System.currentTimeMillis() - start
                    Log.i("FRIDAY", "GEN: finished in $lastGenerationMs ms chunks=$chunks")
                    pushDiagnostics()
                }
            }
        }
    }

    private fun browserActionLabel(action: com.friday.assistant.browser.BrowserAction): String = when (action) {
        is com.friday.assistant.browser.BrowserAction.Navigate -> "Navigate to ${truncate(action.url, 60)}"
        is com.friday.assistant.browser.BrowserAction.ClickText -> "Click \"${truncate(action.text, 40)}\""
        is com.friday.assistant.browser.BrowserAction.TypeInto -> "Type into \"${truncate(action.targetHint, 40)}\""
        is com.friday.assistant.browser.BrowserAction.ScrollDown -> "Scroll down"
        is com.friday.assistant.browser.BrowserAction.ScrollUp -> "Scroll up"
        is com.friday.assistant.browser.BrowserAction.Wait -> "Wait ${action.ms}ms"
        is com.friday.assistant.browser.BrowserAction.ExtractText -> "Extract text"
        is com.friday.assistant.browser.BrowserAction.GoBack -> "Go back"
        is com.friday.assistant.browser.BrowserAction.AskUser -> "Ask user"
        is com.friday.assistant.browser.BrowserAction.Done -> "Done"
    }

    private fun truncate(s: String, max: Int): String {
        val safeMax = max.coerceAtLeast(1)
        return if (s.length <= safeMax) s else s.substring(0, safeMax - 1) + "..."
    }

    private fun appendToAssistant(sessionId: String, messageId: String, content: String, done: Boolean, error: Boolean) {
        _uiState.update { state ->
            state.copy(
                sessions = state.sessions.map { session ->
                    if (session.id == sessionId) {
                        session.copy(
                            messages = session.messages.map { m ->
                                if (m.id == messageId) m.copy(content = content, isStreaming = !done, isError = error) else m
                            },
                            updatedAt = System.currentTimeMillis()
                        )
                    } else session
                }
            )
        }
        // Persistence on completion is handled by the generation flow. Streaming
        // checkpoints are requested explicitly after each local chunk.
    }

    private fun maybeSpeakReply(text: String, messageId: String? = null) {
        if (!_uiState.value.speakReplies) return
        val clean = text.trim()
        if (clean.isBlank() || clean.startsWith("(stopped") || clean.startsWith("(empty")) return
        if (tts.isUnavailable()) return
        setSpeakingMessage(messageId)
        tts.speak(clean)
    }

    private fun buildFallbackReply(prompt: String, status: ModelStatus, api: ApiEndpointConfig): String {
        val configured = status.configuredPath.ifBlank { "(not set)" }
        return buildString {
            append("Local on-device model is not loaded, so I can't generate an on-device response yet.\n\n")
            append("Options:\n")
            append("1. Load a .litertlm model in Settings (bundled or local path).\n")
            append("2. Switch to Remote API mode in Settings and add an endpoint URL (OpenAI-compatible or custom) so FRIDAY can answer via your API.\n\n")
            append("Configured local path: ")
            append(configured)
            if (api.isConfigured) {
                append("\nRemote endpoint: ")
                append(RemoteErrorPolicy.redactUrl(api.baseUrl))
            }
            status.lastError?.let {
                append("\nLast local error: ")
                append(it)
            }
        }
    }

    override fun onCleared() {
        cancelActiveGeneration(markStopped = false)
        val hadStreamingMessage = _uiState.value.sessions.any { session ->
            session.messages.any { it.isStreaming }
        }
        if (hadStreamingMessage) {
            val interruptedSessions = GenerationInterruptionPolicy.interruptSessions(_uiState.value.sessions)
            _uiState.update { state ->
                state.copy(isGenerating = false, sessions = interruptedSessions)
            }
        }
        // Always flush the latest state during graceful teardown. A final
        // chunk may already have cleared isStreaming while its coalesced or
        // normal completion save is still queued. Use the process-level IO
        // scope because viewModelScope is already being torn down.
        chatPersistenceScope.launch {
            runCatching { persistChatsForTeardown() }
            runCatching { localService.unload() }
        }
        tts.shutdown()
        super.onCleared()
    }
}

