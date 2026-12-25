package com.friday.assistant.ai

import android.content.SharedPreferences
import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiThinkingSupport

internal class ApiConfigStore(
    private val prefs: SharedPreferences,
    private val secretCodec: SecretCodec
) {
    fun loadConfig(): ApiEndpointConfig {
        val baseUrl = prefs.getString(KEY_BASE_URL, "") ?: ""
        val apiKey = readApiKey()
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
        val editor = prefs.edit()
            .putString(KEY_BASE_URL, config.baseUrl.trim())
            .putString(KEY_MODEL, config.model.trim())
            .putString(
                KEY_API_KEY_ORIGIN,
                CredentialBinding.bindOrigin(config.baseUrl, config.apiKey, config.apiKeyOrigin)
            )
            .putString(KEY_PROVIDER_ID, providerId.name)
            .putBoolean(KEY_THINKING_ENABLED, thinkingEnabled)
        val trimmedKey = config.apiKey.trim()
        if (trimmedKey.isEmpty()) {
            editor.remove(KEY_API_KEY_ENCRYPTED).remove(KEY_API_KEY)
        } else {
            val encrypted = secretCodec.encrypt(trimmedKey)
            if (encrypted != null) {
                editor.putString(KEY_API_KEY_ENCRYPTED, encrypted).remove(KEY_API_KEY)
            } else {
                // Keystore failed: fall back to the legacy file (excluded from backup)
                // so a working device never loses the key; the next load retries migration.
                editor.putString(KEY_API_KEY, trimmedKey).remove(KEY_API_KEY_ENCRYPTED)
            }
        }
        editor.apply()
    }

    private fun readApiKey(): String {
        val encrypted = prefs.getString(KEY_API_KEY_ENCRYPTED, null)
        val legacyPlain = prefs.getString(KEY_API_KEY, null)
        if (!encrypted.isNullOrEmpty()) {
            val decrypted = secretCodec.decrypt(encrypted)
            if (decrypted != null) {
                if (legacyPlain != null) prefs.edit().remove(KEY_API_KEY).apply()
                return decrypted
            }
            // The stored value cannot be decrypted (for example the keystore key
            // was lost). Drop it and require re-entry instead of crashing.
            prefs.edit().remove(KEY_API_KEY_ENCRYPTED).apply()
        }
        if (!legacyPlain.isNullOrBlank()) {
            migrateLegacyKey(legacyPlain)
            return legacyPlain
        }
        return legacyPlain.orEmpty()
    }

    private fun migrateLegacyKey(plain: String) {
        val encrypted = secretCodec.encrypt(plain)
        if (encrypted != null) {
            prefs.edit()
                .putString(KEY_API_KEY_ENCRYPTED, encrypted)
                .remove(KEY_API_KEY)
                .apply()
        }
    }

    companion object {
        const val KEY_BASE_URL = "base_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_API_KEY_ENCRYPTED = "api_key_encrypted"
        const val KEY_MODEL = "model"
        const val KEY_API_KEY_ORIGIN = "api_key_origin"
        const val KEY_PROVIDER_ID = "provider_id"
        const val KEY_THINKING_ENABLED = "thinking_enabled"
    }
}
