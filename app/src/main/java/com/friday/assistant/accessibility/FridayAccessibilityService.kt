package com.friday.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Stub accessibility service for the Mika-inspired agent foundation (Stage 1).
 *
 * Declared in the manifest but does nothing yet. Screen-reading and gesture
 * capabilities will be wired in a later stage.
 */
class FridayAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // no-op stub
    }

    override fun onInterrupt() {
        // no-op stub
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    // Consumers of [instance] must be null-tolerant: the system can destroy this
    // service at any time, so [instance] may be null even right after it was set.
    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: FridayAccessibilityService? = null
            private set
    }
}