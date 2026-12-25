package com.friday.assistant.ai

import android.content.SharedPreferences
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ApiThinkingSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiConfigStoreTest {
    private class FakeSharedPreferences : SharedPreferences {
        val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue

        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST")
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?
            ): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) removals += key
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
            }

            override fun commit(): Boolean {
                applyChanges()
                return true
            }

            override fun apply() = applyChanges()

            private fun applyChanges() {
                if (clearAll) values.clear()
                removals.forEach { values.remove(it) }
                values.putAll(pending)
            }
        }
    }

    @Test
    fun freshInstallLoadsNvidiaDefaultsAndPersistsThem() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        val config = store.loadConfig()

        assertEquals(ApiProviderId.NVIDIA, config.providerId)
        assertEquals("https://integrate.api.nvidia.com/v1", config.baseUrl)
        assertEquals("thinkingmachines/inkling-2-mini", config.model)
        assertFalse(config.thinkingEnabled)
        assertEquals(ApiProviderId.NVIDIA.name, prefs.values[ApiConfigStore.KEY_PROVIDER_ID])
    }

    @Test
    fun existingEndpointWithoutProviderIdIsMigratedByHostWithoutLosingValues() {
        val prefs = FakeSharedPreferences().apply {
            values[ApiConfigStore.KEY_BASE_URL] = "https://api.openai.com/v1"
            values[ApiConfigStore.KEY_MODEL] = "gpt-4o-mini"
            values[ApiConfigStore.KEY_API_KEY] = "sk-test"
        }
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        val config = store.loadConfig()

        assertEquals(ApiProviderId.OPENAI, config.providerId)
        assertEquals("https://api.openai.com/v1", config.baseUrl)
        assertEquals("gpt-4o-mini", config.model)
        assertEquals("sk-test", config.apiKey)
        assertEquals(ApiProviderId.OPENAI.name, prefs.values[ApiConfigStore.KEY_PROVIDER_ID])
    }

    @Test
    fun validStoredProviderIdIsHonouredBeforeHostInference() {
        val prefs = FakeSharedPreferences().apply {
            values[ApiConfigStore.KEY_BASE_URL] = "https://integrate.api.nvidia.com/v1"
            values[ApiConfigStore.KEY_MODEL] = "thinkingmachines/inkling-2-mini"
            values[ApiConfigStore.KEY_PROVIDER_ID] = ApiProviderId.GROQ.name
        }
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        val config = store.loadConfig()

        assertEquals(ApiProviderId.GROQ, config.providerId)
        assertEquals("https://integrate.api.nvidia.com/v1", config.baseUrl)
    }

    @Test
    fun unsupportedThinkingFlagIsClampedAndRewritten() {
        val prefs = FakeSharedPreferences().apply {
            values[ApiConfigStore.KEY_BASE_URL] = "https://integrate.api.nvidia.com/v1"
            values[ApiConfigStore.KEY_MODEL] = "meta/llama-3.3-70b-instruct"
            values[ApiConfigStore.KEY_PROVIDER_ID] = ApiProviderId.NVIDIA.name
            values[ApiConfigStore.KEY_THINKING_ENABLED] = true
        }
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        val config = store.loadConfig()

        assertFalse(config.thinkingEnabled)
        assertEquals(false, prefs.values[ApiConfigStore.KEY_THINKING_ENABLED])
    }

    @Test
    fun supportedThinkingFlagIsPreservedAcrossReload() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        store.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "https://integrate.api.nvidia.com/v1",
                apiKey = "nvapi-test",
                model = "thinkingmachines/inkling-2-mini",
                providerId = ApiProviderId.NVIDIA,
                thinkingEnabled = true
            )
        )

        val config = store.loadConfig()
        assertTrue(config.thinkingEnabled)
        assertEquals(ApiProviderId.NVIDIA.name, prefs.values[ApiConfigStore.KEY_PROVIDER_ID])
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        assertEquals(FakeSecretCodec().encrypt("nvapi-test"), prefs.values[ApiConfigStore.KEY_API_KEY_ENCRYPTED])
    }

    @Test
    fun saveConfigDropsThinkingForUnsupportedModels() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        store.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-test",
                model = "gpt-4o-mini",
                providerId = ApiProviderId.OPENAI,
                thinkingEnabled = true
            )
        )

        val config = store.loadConfig()
        assertEquals(ApiThinkingSupport.NONE, ApiProviderCatalogSupport.thinkingSupport(config))
        assertFalse(config.thinkingEnabled)
    }

    @Test
    fun saveConfigEncryptsKeyAndNeverStoresPlaintext() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())
        store.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "https://integrate.api.nvidia.com/v1",
                apiKey = "nvapi-secret",
                model = "thinkingmachines/inkling-2-mini",
                providerId = ApiProviderId.NVIDIA
            )
        )
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        val stored = prefs.values[ApiConfigStore.KEY_API_KEY_ENCRYPTED] as String
        assertTrue(stored.isNotBlank())
        assertFalse(stored.contains("nvapi-secret"))
        assertEquals("nvapi-secret", store.loadConfig().apiKey)
    }

    @Test
    fun legacyPlaintextKeyIsMigratedToEncryptedOnLoad() {
        val prefs = FakeSharedPreferences().apply { values[ApiConfigStore.KEY_API_KEY] = "sk-legacy" }
        val store = ApiConfigStore(prefs, FakeSecretCodec())
        assertEquals("sk-legacy", store.loadConfig().apiKey)
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        assertTrue(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
        assertEquals("sk-legacy", store.loadConfig().apiKey)
    }

    @Test
    fun undecryptableStoredKeyIsClearedAndLoadsEmpty() {
        val prefs = FakeSharedPreferences().apply {
            values[ApiConfigStore.KEY_API_KEY_ENCRYPTED] = "not-valid-ciphertext"
        }
        val store = ApiConfigStore(prefs, FakeSecretCodec())
        assertEquals("", store.loadConfig().apiKey)
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
    }

    @Test
    fun undecryptableStoredKeyFallsBackToLegacyPlaintext() {
        val prefs = FakeSharedPreferences().apply {
            values[ApiConfigStore.KEY_API_KEY_ENCRYPTED] = "not-valid-ciphertext"
            values[ApiConfigStore.KEY_API_KEY] = "sk-legacy"
        }
        val store = ApiConfigStore(prefs, FakeSecretCodec())
        assertEquals("sk-legacy", store.loadConfig().apiKey)
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        assertTrue(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
    }

    @Test
    fun encryptionFailureFallsBackToLegacyKeyAndRetriesMigration() {
        val prefs = FakeSharedPreferences()
        val failing = ApiConfigStore(prefs, FakeSecretCodec(failEncrypt = true))
        failing.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-fallback",
                model = "gpt-4o-mini",
                providerId = ApiProviderId.OPENAI
            )
        )
        assertEquals("sk-fallback", prefs.values[ApiConfigStore.KEY_API_KEY])
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
        val working = ApiConfigStore(prefs, FakeSecretCodec())
        assertEquals("sk-fallback", working.loadConfig().apiKey)
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        assertTrue(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
    }

    @Test
    fun blankKeyRemovesStoredSecret() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())
        store.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-test",
                model = "gpt-4o-mini",
                providerId = ApiProviderId.OPENAI
            )
        )
        store.saveConfig(store.loadConfig().copy(apiKey = ""))
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY))
        assertFalse(prefs.values.containsKey(ApiConfigStore.KEY_API_KEY_ENCRYPTED))
        assertEquals("", store.loadConfig().apiKey)
    }

    @Test
    fun unboundKeyIsNotReboundToPresetOnSwitch() {
        val prefs = FakeSharedPreferences()
        val store = ApiConfigStore(prefs, FakeSecretCodec())

        // Key entered while the endpoint is blank: saved with no bound origin.
        store.saveConfig(
            com.friday.assistant.data.ApiEndpointConfig(
                baseUrl = "",
                apiKey = "sk-unbound",
                model = "",
                apiKeyOrigin = "",
                providerId = ApiProviderId.CUSTOM
            )
        )
        val unbound = store.loadConfig()
        assertEquals("sk-unbound", unbound.apiKey)
        assertEquals("", unbound.apiKeyOrigin)

        // Switching to a preset (a valid new origin) must clear the key
        // instead of binding it to the preset origin, and saving the cleared
        // config must not resurrect it on reload.
        val preset = com.friday.assistant.data.ApiProviderCatalog.preset(ApiProviderId.NVIDIA)
        val change = CredentialBinding.onEndpointChanged(
            currentKey = unbound.apiKey,
            currentBoundOrigin = unbound.apiKeyOrigin,
            newUrl = preset.baseUrl
        )
        assertEquals("", change.apiKey)
        assertEquals("", change.apiKeyOrigin)

        store.saveConfig(
            unbound.copy(
                baseUrl = preset.baseUrl,
                model = preset.defaultModel,
                providerId = preset.id,
                apiKey = change.apiKey,
                apiKeyOrigin = change.apiKeyOrigin
            )
        )
        val reloaded = store.loadConfig()
        assertEquals("", reloaded.apiKey)
        assertEquals("", reloaded.apiKeyOrigin)
        assertEquals(preset.baseUrl, reloaded.baseUrl)
    }
}

private object ApiProviderCatalogSupport {
    fun thinkingSupport(config: com.friday.assistant.data.ApiEndpointConfig): ApiThinkingSupport =
        com.friday.assistant.data.ApiProviderCatalog.thinkingSupport(
            providerId = config.providerId,
            baseUrl = config.baseUrl,
            model = config.model
        )
}

private class FakeSecretCodec(private val failEncrypt: Boolean = false) : SecretCodec {
    override fun encrypt(plainText: String): String? =
        if (failEncrypt) null else "enc:" + plainText.reversed()

    override fun decrypt(encoded: String): String? =
        if (encoded.startsWith("enc:")) encoded.removePrefix("enc:").reversed() else null
}
