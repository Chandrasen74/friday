package com.friday.assistant.agent

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicReference

/**
 * Single-slot, identity-guarded registry for the pending sensitive-action
 * confirmation.
 *
 * Only one confirmation can be pending at a time. Each request gets a unique
 * id when it is registered, and [resolve] completes only the request whose id
 * matches: a stale dialog tap, a double resolve, or an answer to an already
 * superseded request is a safe no-op. Resolution is atomic (compare-and-set
 * on the pending slot), so concurrent resolves cannot complete a request
 * twice or answer a newer request with an older answer.
 *
 * Pure Kotlin (kotlinx.coroutines and java.util.concurrent only):
 * unit-testable without Android.
 */
class AgentConfirmationRegistry {

    private class Entry(
        val id: String,
        val deferred: CompletableDeferred<Boolean>
    )

    private val pending = AtomicReference<Entry?>(null)

    /**
     * Registers a new pending confirmation identified by [id], superseding
     * and cancelling any earlier request. Returns the deferred the requester
     * must await to learn the user's answer.
     */
    fun begin(id: String): CompletableDeferred<Boolean> {
        val deferred = CompletableDeferred<Boolean>()
        val superseded = pending.getAndSet(Entry(id, deferred))
        superseded?.deferred?.cancel()
        return deferred
    }

    /**
     * Resolves the pending confirmation when and only when it carries [id].
     * [allow] true lets the gated action run, false denies it. Returns true
     * when this call resolved it; false when nothing is pending, the id is
     * stale, or the request was already resolved (safe no-op).
     */
    fun resolve(id: String, allow: Boolean): Boolean {
        while (true) {
            val current = pending.get() ?: return false
            if (current.id != id) return false
            if (!pending.compareAndSet(current, null)) continue
            current.deferred.complete(allow)
            return true
        }
    }

    /**
     * Denies and clears whatever confirmation is pending, if any. Returns the
     * id of the denied request, or null when nothing was pending. Used by
     * cancel/stop paths so a stopped run never leaves a dialog behind or
     * hangs on a stale request.
     */
    fun denyPending(): String? {
        while (true) {
            val current = pending.get() ?: return null
            if (!pending.compareAndSet(current, null)) continue
            current.deferred.complete(false)
            return current.id
        }
    }

    /**
     * Clears the slot when and only when it still holds [id], without
     * touching the deferred. Returns true when this request still owned the
     * slot. Used by request cleanup after the deferred already finished.
     */
    fun clearIf(id: String): Boolean {
        while (true) {
            val current = pending.get() ?: return false
            if (current.id != id) return false
            if (pending.compareAndSet(current, null)) return true
        }
    }

    /** True when a confirmation with [id] is pending. */
    fun isPending(id: String): Boolean = pending.get()?.id == id
}