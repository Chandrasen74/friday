package com.friday.assistant.data

import java.util.Locale
import java.util.UUID

data class ChatTemplate(
    val id: String,
    val title: String,
    val body: String,
    val description: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val builtIn: Boolean = false,
)

object ChatTemplateLimits {
    const val MAX_TITLE_LENGTH = 80
    const val MAX_BODY_LENGTH = 8_000
    const val MAX_DESCRIPTION_LENGTH = 240
    const val MAX_SEARCH_QUERY_LENGTH = 120
}

object ChatTemplateDefaults {
    val builtIns: List<ChatTemplate> = listOf(
        ChatTemplate(
            id = "builtin.summarize",
            title = "Summarize this",
            body = "Summarize the following clearly. Keep the main points, decisions, and open questions:\n\n",
            description = "Extract the key points and open questions.",
            builtIn = true
        ),
        ChatTemplate(
            id = "builtin.rewrite",
            title = "Rewrite clearly",
            body = "Rewrite the following text so it is clear, concise, and professional. Preserve the original meaning:\n\n",
            description = "Improve clarity while preserving meaning.",
            builtIn = true
        ),
        ChatTemplate(
            id = "builtin.explain",
            title = "Explain simply",
            body = "Explain the following in simple terms. Use a short example where it helps:\n\n",
            description = "Explain a topic in plain language.",
            builtIn = true
        ),
        ChatTemplate(
            id = "builtin.action-items",
            title = "Extract action items",
            body = "Extract the concrete action items from the following. Include the owner and deadline when they are stated:\n\n",
            description = "List concrete tasks, owners, and deadlines.",
            builtIn = true
        ),
        ChatTemplate(
            id = "builtin.email",
            title = "Draft an email",
            body = "Draft a concise email based on the following. Use a clear subject line and a professional tone:\n\n",
            description = "Create a professional email draft.",
            builtIn = true
        ),
        ChatTemplate(
            id = "builtin.code-review",
            title = "Review this code",
            body = "Review the following code for correctness, security, and maintainability. List actionable findings first:\n\n",
            description = "Review code and prioritize actionable findings.",
            builtIn = true
        )
    )
}

data class TemplateApplication(
    val applied: Boolean,
    val draft: String,
    val requiresReplaceConfirmation: Boolean
)

object ChatTemplateComposer {
    fun apply(currentDraft: String, body: String, replaceExisting: Boolean = false): TemplateApplication {
        if (body.trim().isBlank()) {
            return TemplateApplication(
                applied = false,
                draft = currentDraft,
                requiresReplaceConfirmation = false
            )
        }
        if (currentDraft.isBlank() || replaceExisting) {
            return TemplateApplication(
                applied = true,
                draft = body,
                requiresReplaceConfirmation = false
            )
        }
        return TemplateApplication(
            applied = false,
            draft = currentDraft,
            requiresReplaceConfirmation = true
        )
    }
}

object ChatTemplateSearch {
    fun filter(templates: List<ChatTemplate>, query: String): List<ChatTemplate> {
        val normalized = query.trim().take(ChatTemplateLimits.MAX_SEARCH_QUERY_LENGTH)
        if (normalized.isBlank()) return templates
        val needle = normalized.lowercase(Locale.ROOT)
        return templates.filter { template ->
            template.title.lowercase(Locale.ROOT).contains(needle) ||
                template.description.lowercase(Locale.ROOT).contains(needle) ||
                template.body.lowercase(Locale.ROOT).contains(needle)
        }
    }
}

object ChatTemplateFactory {
    fun create(
        title: String,
        body: String,
        description: String = "",
        now: Long = System.currentTimeMillis()
    ): ChatTemplate? {
        val normalizedTitle = title.trim().take(ChatTemplateLimits.MAX_TITLE_LENGTH)
        if (normalizedTitle.isBlank() || body.isBlank()) return null
        val normalizedBody = body.take(ChatTemplateLimits.MAX_BODY_LENGTH)
        return ChatTemplate(
            id = UUID.randomUUID().toString(),
            title = normalizedTitle,
            body = normalizedBody,
            description = description.trim().take(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH),
            createdAt = now,
            updatedAt = now,
            builtIn = false
        )
    }

    fun update(
        existing: ChatTemplate,
        title: String,
        body: String,
        description: String = "",
        now: Long = System.currentTimeMillis()
    ): ChatTemplate? {
        if (existing.builtIn) return null
        val normalizedTitle = title.trim().take(ChatTemplateLimits.MAX_TITLE_LENGTH)
        if (normalizedTitle.isBlank() || body.isBlank()) return null
        val normalizedBody = body.take(ChatTemplateLimits.MAX_BODY_LENGTH)
        return existing.copy(
            title = normalizedTitle,
            body = normalizedBody,
            description = description.trim().take(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH),
            updatedAt = now,
            builtIn = false
        )
    }
}
