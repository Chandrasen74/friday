package com.friday.assistant.setup

import android.content.Context
import android.content.SharedPreferences

/** Remembers that the first-startup permission setup screen was completed. */
class StartupSetupStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDone(): Boolean = prefs.getBoolean(KEY_DONE, false)

    fun setDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_DONE, done).apply()
    }

    companion object {
        const val PREFS_NAME = "friday_setup_prefs"
        const val KEY_DONE = "startup_setup_done"
    }
}
