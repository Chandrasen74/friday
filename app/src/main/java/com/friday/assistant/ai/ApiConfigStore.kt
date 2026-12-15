package com.friday.assistant.ai

import android.content.SharedPreferences
import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ApiThinkingSupport

internal class ApiConfigStore(private val prefs: SharedPreferences) {
    fun loadConfig(): ApiEndpointConfig {
        val baseUrl = prefs.getString(KEY_BASE_URL, "") ?: ""
        val apiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        val model = prefs.getString(KEY_MODEL, "") ?: ""
        val storedOrigin = prefs.getString(KEY_API_KEY_ORIGIN, "") ?: ""
        val storedProviderId = prefs.getString(KEY_PROVIDER_ID, null)
        val isFreshConfig = storedProviderId == null && baseUrl.isBlank() && apiKey.isBlank() && model.isBlank()
        val providerId = if (isFreshConfig) {
            ApiProviderCatalog.defaultPreset.id
        } else {
            ApiProviderCatalog.presetForStoredId(storedProviderId, baseUrl)
        }
        val effectiveBaseUrl = if (isFreshConfig) ApiProviderCatalog.defaultPreset.baseUrl else baseUrl
        val effectiveModel = if (isFreshConfig) ApiProviderCatalog.defaultPreset.defaultModel else model
        val storedThinking = prefs.getBoolean(KEY_THINKING_ENABLED, false)
        val thinkingEnabled = storedThinking && ApiProviderCatalog.thinkingSupport(
            providerId = providerId,
            baseUrl = effectiveBaseUrl,
            model = effectiveModel
        ) != ApiThinkingSupport.NONE

        if (isFreshConfig || storedProviderId != providerId.name || storedThinking != thinkingEnabled) {
            prefs.edit()
                .putString(KEY_BASE_URL, effectiveBaseUrl)
                .putString(KEY_MODEL, effectiveModel)
                .putString(KEY_PROVIDER_ID, providerId.name)
                .putBoolean(KEY_THINKING_ENABLED, thinkingEnabled)
                .apply()
        }

        return ApiEndpointConfig(
            baseUrl = effectiveBaseUrl,
            apiKey = apiKey,
            model = effectiveModel,
            apiKeyOrigin = CredentialBinding.bindOrigin(effectiveBaseUrl, apiKey, storedOrigin),
            providerId = providerId,
            thinkingEnabled = thinkingEnabled
        )
    }

    fun saveConfig(config: ApiEndpointConfig) {
        val providerId = config.providerId
        val thinkingEnabled = config.thinkingEnabled && ApiProviderCatalog.thinkingSupport(
            providerId = providerId,
            baseUrl = config.baseUrl,
            model = config.model
        ) != ApiThinkingSupport.NONE
        prefs.edit()
            .putString(KEY_BASE_URL, config.baseUrl.trim())
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_MODEL, config.model.trim())
            .putString(
                KEY_API_KEY_ORIGIN,
                CredentialBinding.bindOrigin(config.baseUrl, config.apiKey, config.apiKeyOrigin)
            )
            .putString(KEY_PROVIDER_ID, providerId.name)
            .putBoolean(KEY_THINKING_ENABLED, thinkingEnabled)
            .apply()
    }

    companion object {
        const val KEY_BASE_URL = "base_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_API_KEY_ORIGIN = "api_key_origin"
        const val KEY_PROVIDER_ID = "provider_id"
        const val KEY_THINKING_ENABLED = "thinking_enabled"
    }
}
