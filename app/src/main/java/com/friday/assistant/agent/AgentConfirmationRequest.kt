package com.friday.assistant.agent

/**
 * A pending sensitive-action confirmation: the [action] awaiting approval, a
 * human-readable [description] (see [SensitiveActionPolicy.describe]), the
 * task [goal] it belongs to, and a short [explanation] of why it is gated
 * (see [SensitiveActionPolicy.explain]).
 *
 * [id] uniquely identifies this pending request. UI resolution callbacks must
 * carry it back (see ChatViewModel.resolveAgentConfirmation) so only the
 * request that currently owns the pending slot can be resolved; a stale id
 * from a superseded dialog is ignored.
 */
data class AgentConfirmationRequest(
    val id: String,
    val action: AgentAction,
    val description: String,
    /** The agent task goal, so the dialog can show which task this belongs to. */
    val goal: String = "",
    /** Why the action is sensitive (money, deletion, account, publishing). */
    val explanation: String = ""
)
