package com.friday.assistant.browser

/**
 * Result of executing a single [BrowserAction].
 * [success] indicates whether the action completed without error.
 * [message] carries a human-readable status or error description.
 * [output] carries the extracted text when the action was [BrowserAction.ExtractText].
 */
data class BrowserActionResult(
    val success: Boolean,
    val message: String = "",
    val output: String? = null
)

/**
 * Interface for executing browser actions and capturing page summaries.
 * Implementations will use WebView or other browser engines.
 */
interface BrowserActionExecutor {
    /**
     * Executes the given [action] against the current page.
     * Suspends until the action completes or fails.
     */
    suspend fun execute(action: BrowserAction): BrowserActionResult

    /**
     * Captures a summary of the current page state.
     * Returns null if no page is loaded or capture fails.
     */
    suspend fun captureSummary(): BrowserPageSummary?

    /**
     * Destroys underlying resources. Idempotent.
     * After close, execute() returns failure and captureSummary() returns null.
     */
    suspend fun close() = Unit
}