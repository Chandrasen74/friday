package com.friday.assistant.wake

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Starts or stops [WakeWordService] from the current enabled switch and
 * microphone permission. Missing permission never crashes: the service is
 * stopped and a warning is logged instead.
 */
object WakeWordController {
    fun apply(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (WakeWordPolicy.canStart(enabled, micGranted)) {
            runCatching {
                ContextCompat.startForegroundService(
                    appContext,
                    Intent(appContext, WakeWordService::class.java)
                )
            }.onFailure { failure ->
                Log.w("FRIDAY", "WAKE: start failed (${failure.javaClass.simpleName})")
            }
        } else {
            if (enabled) Log.w("FRIDAY", "WAKE: microphone permission missing, service not started")
            runCatching { appContext.stopService(Intent(appContext, WakeWordService::class.java)) }
        }
    }
}
