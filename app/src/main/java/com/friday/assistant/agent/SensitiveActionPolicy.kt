package com.friday.assistant.agent

/**
 * Classifies [AgentAction]s as sensitive (payment, destructive, or
 * account/auth related) and produces a short human-readable description for
 * the confirmation dialog.
 *
 * Only [AgentAction.Click], [AgentAction.LongClick] and [AgentAction.TypeText]
 * can ever be sensitive; navigation and informational actions (ReadScreen,
 * Done, Wait, Scroll, Swipe, Back, Home, OpenApp, AskUser) are never gated.
 *
 * Keyword matching is case-insensitive with word boundaries. A candidate is
 * tokenized by splitting on non-alphanumeric characters and on camelCase word
 * boundaries ("btnPay" -> btn + pay, "HTTPServer" -> http + server), then a
 * keyword matches a whole token or a simple inflection of it: plurals
 * ("Payments" -> payment), gerunds ("Submitting" -> submit), and the pair
 * phrases "log out"/"log in" in any separator form ("log_out", "Log Out").
 * "payment" matches, "paymentsys" and "reorder" do not; "btn_payment" does
 * because the underscore is a boundary.
 *
 * Conservative by design: a Click/LongClick/TypeText whose only descriptor is
 * a [UiSelector.nodeId] has nothing here to classify, so this policy reports
 * it as NOT sensitive. That is not a bypass: [AgentConfirmationGate] resolves
 * the nodeId against the live screen first, classifies the resolved label,
 * and fails closed (blocks) when no trustworthy label can be resolved while
 * confirmation is on. The /browser BrowserAction path is still not covered by
 * this policy or the gate (documented limitation).
 *
 * Typed payloads are never rendered: [describe] shows a fixed mask
 * ([TYPED_TEXT_MASK]) instead of the typed text, which can be a card number,
 * password or OTP. [explain] adds a short reason (money, deletion, account,
 * publishing) so the confirmation dialog says why the action needs approval.
 *
 * Pure Kotlin: no Android types.
 */
object SensitiveActionPolicy {

    /**
     * Conservative keyword list. "card" and "cvv" are included beyond the
     * core list because payment field labels ("Card number", "CVV") are the
     * canonical targets of sensitive TypeText actions. "password", "pin",
     * "otp", "cvc", "login", "account", "auth" and "security" cover the
     * credential and account surfaces a planner is most likely to touch.
     */
    private val SENSITIVE_KEYWORDS: Set<String> = setOf(
        "pay", "payment", "checkout", "purchase", "buy", "order", "submit",
        "send", "transfer", "wire", "withdraw", "deposit", "invoice", "refund",
        "revoke", "delete", "remove", "logout", "login", "sign", "approve",
        "approval", "verify", "escrow", "publish", "post", "share",
        "card", "cvv", "cvc", "password", "pin", "otp", "account", "auth",
        "security"
    )

    /**
     * Fixed stand-in rendered in place of an [AgentAction.TypeText] payload
     * in every user-visible label. The typed text can be a secret (card
     * number, password, OTP), so [maskedTypedText] never renders it.
     */
    const val TYPED_TEXT_MASK = "\u2022\u2022\u2022\u2022"

    /**
     * User-visible rendering of a typed payload: always [TYPED_TEXT_MASK],
     * never the raw text. Callers render the target field label separately
     * and keep it.
     */
    fun maskedTypedText(): String = TYPED_TEXT_MASK

    /** True when [action] targets something the user should confirm first. */
    fun isSensitive(action: AgentAction): Boolean {
        val candidates = sensitiveCandidates(action) ?: return false
        return candidates.any { candidate -> containsSensitiveKeyword(candidate) }
    }

    /**
     * Short human-readable description for the confirmation dialog, e.g.
     * `Click "Pay"` or `Type "\u2022\u2022\u2022\u2022" into "Card number"`. The
     * typed payload is masked; the target label is kept.
     */
    fun describe(action: AgentAction): String = when (action) {
        is AgentAction.Click -> "Click \"${labelOf(action.selector, action.reason) ?: "target"}\""
        is AgentAction.LongClick -> "Long press \"${labelOf(action.selector, action.reason) ?: "target"}\""
        is AgentAction.TypeText -> "Type \"${maskedTypedText()}\" into \"${labelOf(action.selector, action.reason) ?: "field"}\""
        else -> action.reason ?: action::class.simpleName.orEmpty()
    }

    /**
     * Short explanation of why [action] is gated, for the confirmation dialog.
     * Category order matters: a "delete account" is described as a deletion
     * (the destructive effect), not merely an account change.
     */
    fun explain(action: AgentAction): String {
        val candidates = sensitiveCandidates(action) ?: return DEFAULT_EXPLANATION
        val tokens = candidates.flatMap { tokenize(it) }.toSet()
        val hasLogOut = tokens.contains("logout") ||
            (tokens.contains("log") && tokens.contains("out")) ||
            (tokens.contains("sign") && tokens.contains("out"))
        val hasLogIn = tokens.contains("login") ||
            (tokens.contains("log") && tokens.contains("in")) ||
            (tokens.contains("sign") && tokens.contains("in"))
        return when {
            tokens.any { it in PAYMENT_TOKENS } -> PAYMENT_EXPLANATION
            tokens.any { it in DESTRUCTIVE_TOKENS } || hasLogOut -> DESTRUCTIVE_EXPLANATION
            tokens.any { it in CREDENTIAL_TOKENS } || hasLogIn -> CREDENTIAL_EXPLANATION
            tokens.any { it in SHARING_TOKENS } -> SHARING_EXPLANATION
            else -> DEFAULT_EXPLANATION
        }
    }

    const val PAYMENT_EXPLANATION = "This can move money or complete a purchase."
    const val DESTRUCTIVE_EXPLANATION = "This can delete or change your data."
    const val CREDENTIAL_EXPLANATION = "This can change your account or sign-in."
    const val SHARING_EXPLANATION = "This can send or publish something on your behalf."
    const val DEFAULT_EXPLANATION = "This can change things outside this chat."

    private val PAYMENT_TOKENS: Set<String> = setOf(
        "pay", "payment", "checkout", "purchase", "buy", "order", "transfer",
        "wire", "withdraw", "deposit", "invoice", "refund", "card", "cvv",
        "cvc", "escrow"
    )

    private val DESTRUCTIVE_TOKENS: Set<String> = setOf(
        "delete", "remove", "revoke", "logout"
    )

    private val CREDENTIAL_TOKENS: Set<String> = setOf(
        "password", "pin", "otp", "auth", "security", "account", "login", "verify"
    )

    private val SHARING_TOKENS: Set<String> = setOf(
        "send", "share", "publish", "post", "submit", "approve", "approval", "sign"
    )

    /**
     * Descriptive strings to scan for [action], or null when the action can
     * never be sensitive. For Click/LongClick/TypeText this is the reason plus
     * the selector's descriptive criteria; for TypeText those criteria are the
     * target field label. Returns null when nothing descriptive exists (e.g.
     * a nodeId-only reference), which the caller treats as not sensitive.
     */
    private fun sensitiveCandidates(action: AgentAction): List<String>? = when (action) {
        is AgentAction.Click -> candidatesFor(action.selector, action.reason)
        is AgentAction.LongClick -> candidatesFor(action.selector, action.reason)
        is AgentAction.TypeText -> candidatesFor(action.selector, action.reason)
        else -> null
    }

    private fun candidatesFor(selector: UiSelector, reason: String?): List<String>? {
        val parts = listOfNotNull(
            reason,
            selector.text,
            selector.textContains,
            selector.contentDesc,
            selector.className,
            selector.resourceId
        ).filter { it.isNotBlank() }
        // No descriptive criteria and no reason: nothing to match against, so
        // never sensitive (a bare nodeId reference must not block the run).
        return parts.ifEmpty { null }
    }

    /**
     * Word-boundary keyword match: the candidate is tokenized on word
     * boundaries (non-alphanumeric runs and camelCase splits) and a keyword
     * matches a whole token, a simple plural or gerund of it, or the
     * "log out"/"log in" pair phrase.
     */
    private fun containsSensitiveKeyword(candidate: String): Boolean {
        val tokens = tokenize(candidate)
        if (tokens.any { tokenMatchesSensitiveKeyword(it) }) return true
        // "log out" and "log in" are sensitive as a pair, including their
        // underscore and punctuation forms. The single words "logout" and
        // "login" are already keywords.
        return tokens.zipWithNext().any { (first, second) ->
            first == "log" && (second == "out" || second == "in")
        }
    }

    private fun tokenMatchesSensitiveKeyword(token: String): Boolean {
        if (token in SENSITIVE_KEYWORDS) return true
        // Simple plural: "payments" -> payment, "orders" -> order.
        if (token.length > 3 && token.endsWith("s") && token.dropLast(1) in SENSITIVE_KEYWORDS) return true
        // Gerund/inflected verb: "paying" -> pay. Two spelling changes are
        // handled: a silent-e verb drops the e ("approving" -> approv + e =
        // approve) and a doubled final consonant is stripped ("submitting"
        // -> stem "submitt" -> submit).
        if (token.endsWith("ing")) {
            val stem = token.dropLast(3)
            if (stem in SENSITIVE_KEYWORDS) return true
            if (stem.length >= 2 && stem.last() != 'e' && stem + "e" in SENSITIVE_KEYWORDS) return true
            if (stem.length >= 3 && stem.last() == stem[stem.length - 2] &&
                stem.dropLast(1) in SENSITIVE_KEYWORDS
            ) return true
        }
        return false
    }

    /**
     * Splits [candidate] into lowercase tokens on word boundaries: runs of
     * non-alphanumeric characters and camelCase transitions ("btnPay" ->
     * btn, pay; "HTTPServer" -> http, server; "PAY" -> pay). Compounds like
     * "paymentsys" stay a single token, so they never match.
     */
    private fun tokenize(candidate: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                tokens += current.toString().lowercase()
                current.clear()
            }
        }
        for (i in candidate.indices) {
            val char = candidate[i]
            if (!char.isLetterOrDigit()) {
                flush()
                continue
            }
            if (char.isUpperCase() && current.isNotEmpty()) {
                val previous = candidate[i - 1]
                val next = candidate.getOrNull(i + 1)
                // Split before an uppercase that starts a new word: after a
                // lowercase or digit ("btnPay"), or inside an acronym run when
                // a normal word follows ("HTTPServer").
                val startsNewWord = (!previous.isUpperCase() && !previous.isDigit()) ||
                    (previous.isUpperCase() && next != null && next.isLowerCase())
                if (startsNewWord) flush()
            }
            current.append(char)
        }
        flush()
        return tokens
    }

    private fun labelOf(selector: UiSelector, reason: String?): String? =
        selector.text
            ?: selector.textContains
            ?: selector.contentDesc
            ?: selector.className
            ?: selector.resourceId
            ?: reason
}