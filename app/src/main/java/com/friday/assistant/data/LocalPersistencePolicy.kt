package com.friday.assistant.data

object LocalPersistencePolicy {
    const val CHAT_HISTORY_SAVE_ERROR = "Chat history could not be saved to local storage."
    const val TEMPLATE_SAVE_ERROR = "Could not save templates to local storage."

    fun persistenceErrorAfterSave(currentError: String?, saveSucceeded: Boolean): String? = when {
        !saveSucceeded -> CHAT_HISTORY_SAVE_ERROR
        currentError == CHAT_HISTORY_SAVE_ERROR -> null
        else -> currentError
    }

    fun chatErrorAfterSave(currentError: String?, saveSucceeded: Boolean): String? =
        persistenceErrorAfterSave(currentError, saveSucceeded)
}
