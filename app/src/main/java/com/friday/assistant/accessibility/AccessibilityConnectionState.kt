package com.friday.assistant.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observable connection state for the accessibility service.
 *
 * The service updates this from its lifecycle callbacks. UI observes
 * [connected] so the displayed status follows the real binding state instead
 * of a value read once at screen entry. Plain Kotlin, so it is unit-testable
 * without the Android framework.
 */
class AccessibilityConnectionState(initial: Boolean = false) {

    private val _connected = MutableStateFlow(initial)

    /** True while the accessibility service is bound. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /** Records a binding change. Duplicate values do not emit a new update. */
    fun update(connected: Boolean) {
        _connected.value = connected
    }
}
