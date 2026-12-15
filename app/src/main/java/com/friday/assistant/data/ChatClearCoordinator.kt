package com.friday.assistant.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class ChatClearCoordinator(
    private val order: ChatPersistenceOrder
) {
    private val coordinatorLock = Any()
    private var latestClearJob: Job? = null

    fun start(
        scope: CoroutineScope,
        onComplete: (Boolean) -> Unit = {},
        clearAction: suspend () -> Boolean
    ): Job {
        lateinit var clearJob: Job
        synchronized(coordinatorLock) {
            val previousClearJob = latestClearJob
            val clearId = order.beginClear()
            clearJob = scope.launch(start = CoroutineStart.LAZY) {
                val succeeded = withContext(NonCancellable) {
                    previousClearJob?.join()
                    clearAction()
                }
                onComplete(succeeded)
            }
            clearJob.invokeOnCompletion { order.completeClear(clearId) }
            latestClearJob = clearJob
        }
        clearJob.start()
        return clearJob
    }
}

internal class ChatPersistenceCoordinator(
    private val order: ChatPersistenceOrder
) {
    private val persistenceMutex = Mutex()
    private val clearCoordinator = ChatClearCoordinator(order)

    fun captureSavePoint(): Long? = order.latestClearId()

    suspend fun <T> runLoad(action: suspend (Long?) -> T): T {
        while (true) {
            val loadPoint = order.latestClearId()
            order.awaitClear(loadPoint)
            val attempt = persistenceMutex.withLock {
                if (order.isSaveSuperseded(loadPoint)) {
                    null
                } else {
                    val value = action(loadPoint)
                    if (order.isSaveSuperseded(loadPoint)) null else Loaded(value)
                }
            }
            if (attempt != null) return attempt.value
        }
    }

    suspend fun runSave(
        savePoint: Long? = captureSavePoint(),
        action: suspend () -> Unit
    ): Boolean {
        order.awaitClear(savePoint)
        return persistenceMutex.withLock {
            if (order.isSaveSuperseded(savePoint)) {
                false
            } else {
                action()
                true
            }
        }
    }

    fun startClear(
        scope: CoroutineScope,
        onComplete: (Boolean) -> Unit = {},
        clearAction: suspend () -> Boolean
    ): Job = clearCoordinator.start(
        scope = scope,
        onComplete = onComplete,
        clearAction = { persistenceMutex.withLock { clearAction() } }
    )

    private data class Loaded<T>(val value: T)
}
