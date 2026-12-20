package com.friday.assistant.browser

/**
 * A single step the browser agent can ask the control loop to perform.
 * [reason] is a short human-readable label for UI/logging and is never required.
 */
sealed interface BrowserAction {
    val reason: String?

    data class Navigate(
        val url: String,
        override val reason: String? = null
    ) : BrowserAction

    data class ClickText(
        val text: String,
        override val reason: String? = null
    ) : BrowserAction

    data class TypeInto(
        val targetHint: String,
        val text: String,
        val submit: Boolean = false,
        override val reason: String? = null
    ) : BrowserAction

    data class ScrollDown(
        override val reason: String? = null
    ) : BrowserAction

    data class ScrollUp(
        override val reason: String? = null
    ) : BrowserAction

    data class Wait(
        val ms: Long,
        override val reason: String? = null
    ) : BrowserAction

    data class ExtractText(
        val note: String = "",
        override val reason: String? = null
    ) : BrowserAction

    data class GoBack(
        override val reason: String? = null
    ) : BrowserAction

    data class AskUser(
        val message: String,
        override val reason: String? = null
    ) : BrowserAction

    data class Done(
        val message: String,
        override val reason: String? = null
    ) : BrowserAction
}