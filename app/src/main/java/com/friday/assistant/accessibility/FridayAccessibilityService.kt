package com.friday.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.StateFlow

/**
 * Accessibility service for the agent foundation.
 *
 * Screen-reading and gesture capabilities are provided through [instance];
 * [connected] exposes the same binding state as an observable flow so UI
 * screens can follow connect/disconnect changes while they are open.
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
        setInstance(this)
        Log.i("FRIDAY", "A11Y: service connected")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        // Only clear the shared state if this instance still owns it; a
        // newer instance may already have replaced it.
        if (instance === this) setInstance(null)
        Log.i("FRIDAY", "A11Y: service unbound")
        return super.onUnbind(intent)
    }

    // Consumers of [instance] must be null-tolerant: the system can destroy this
    // service at any time, so [instance] may be null even right after it was set.
    override fun onDestroy() {
        if (instance === this) setInstance(null)
        Log.i("FRIDAY", "A11Y: service destroyed")
        super.onDestroy()
    }

    companion object {
        private val connectionState = AccessibilityConnectionState()

        /** Live binding state for UI observation. */
        val connected: StateFlow<Boolean> = connectionState.connected

        @Volatile
        var instance: FridayAccessibilityService? = null
            private set

        // Keeps the instance reference and the observable state in one place.
        private fun setInstance(service: FridayAccessibilityService?) {
            instance = service
            connectionState.update(service != null)
        }
    }
}
