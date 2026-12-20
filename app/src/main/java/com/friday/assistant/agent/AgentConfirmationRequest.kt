package com.friday.assistant.agent

/**
 * A pending sensitive-action confirmation: the [action] awaiting approval and
 * its human-readable [description] (see [SensitiveActionPolicy.describe]) for
 * the confirmation dialog.
 *
 * [id] uniquely identifies this pending request. UI resolution callbacks must
 * carry it back (see ChatViewModel.resolveAgentConfirmation) so only the
 * request that currently owns the pending slot can be resolved; a stale id
 * from a superseded dialog is ignored.
 */
data class AgentConfirmationRequest(
    val id: String,
    val action: AgentAction,
    val description: String
)