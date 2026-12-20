package com.friday.assistant.agent

import com.friday.assistant.ai.ApiInferenceService
import com.friday.assistant.data.ApiEndpointConfig

/**
 * Factory helpers that wire [PromptAgentPlanner] to the app's LLM backends.
 *
 * [PromptAgentPlanner] is deliberately backend-agnostic: it takes a plain
 * `suspend (systemPrompt, userPrompt) -> String`. This factory adapts the
 * remote inference service to that shape. Local (LiteRT) planning can use
 * [createSimplePlanner] with a collector around
 * `LiteRtLmService.generateReply(...)`, which streams chunks and emits the
 * full sanitized text as its final value (take the last emission).
 */
object FridayAgentPlannerFactory {

    /**
     * Creates a [PromptAgentPlanner] backed by the remote API.
     *
     * [ApiInferenceService.generateReply] is already suspend and returns the
     * complete response text, so no coroutine bridging is needed. History is
     * intentionally empty: planning calls are stateless, one-shot requests.
     */
    fun createRemotePlanner(
        apiService: ApiInferenceService,
        config: ApiEndpointConfig
    ): PromptAgentPlanner = PromptAgentPlanner { system, user ->
        apiService.generateReply(
            prompt = user,
            history = emptyList(),
            config = config,
            systemPrompt = system,
            memories = emptyList()
        )
    }

    /**
     * Creates a [PromptAgentPlanner] from any generation function, e.g. a
     * local-model collector or a fake used in tests.
     */
    fun createSimplePlanner(
        generate: suspend (system: String, user: String) -> String
    ): PromptAgentPlanner = PromptAgentPlanner(generate)
}