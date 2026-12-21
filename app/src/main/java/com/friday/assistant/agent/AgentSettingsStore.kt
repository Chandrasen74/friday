package com.friday.assistant.agent

import android.content.Context
import android.content.SharedPreferences

class AgentSettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_AGENT_ENABLED, DEFAULT_AGENT_ENABLED)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AGENT_ENABLED, enabled).apply()
    }

    fun confirmSensitiveActions(): Boolean =
        prefs.getBoolean(KEY_CONFIRM_SENSITIVE, DEFAULT_CONFIRM_SENSITIVE)

    fun setConfirmSensitiveActions(confirm: Boolean) {
        prefs.edit().putBoolean(KEY_CONFIRM_SENSITIVE, confirm).apply()
    }

    fun maxSteps(): Int = prefs.getInt(KEY_MAX_STEPS, DEFAULT_MAX_STEPS)

    fun setMaxSteps(steps: Int) {
        prefs.edit().putInt(KEY_MAX_STEPS, steps).apply()
    }

    /**
     * True once the user has seen (and acknowledged) the first-run agent
     * setup guide. The guide must not reappear on every launch: the same
     * settings stay reachable from Settings > Agent setup.
     */
    fun onboardingAcknowledged(): Boolean =
        prefs.getBoolean(KEY_ONBOARDING_ACKNOWLEDGED, DEFAULT_ONBOARDING_ACKNOWLEDGED)

    fun setOnboardingAcknowledged(acknowledged: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_ACKNOWLEDGED, acknowledged).apply()
    }

    companion object {
        const val PREFS_NAME = "friday_agent_prefs"
        const val KEY_AGENT_ENABLED = "agent_enabled"
        const val KEY_CONFIRM_SENSITIVE = "agent_confirm_sensitive"
        const val KEY_MAX_STEPS = "agent_max_steps"
        const val KEY_ONBOARDING_ACKNOWLEDGED = "agent_onboarding_acknowledged"

        const val DEFAULT_AGENT_ENABLED = false
        const val DEFAULT_CONFIRM_SENSITIVE = true
        const val DEFAULT_MAX_STEPS = 12
        const val DEFAULT_ONBOARDING_ACKNOWLEDGED = false
    }
}