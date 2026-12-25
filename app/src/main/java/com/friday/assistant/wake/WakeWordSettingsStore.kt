package com.friday.assistant.wake

import android.content.Context
import android.content.SharedPreferences

/** Persists the wake word on/off switch in a small private prefs file. */
class WakeWordSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    companion object {
        const val PREFS_NAME = "friday_wake_prefs"
        const val KEY_ENABLED = "wake_enabled"
    }
}
