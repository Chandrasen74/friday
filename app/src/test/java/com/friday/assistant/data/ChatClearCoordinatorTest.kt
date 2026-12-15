package com.friday.assistant.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class ChatClearCoordinatorTest {
    @Test
    fun canceledClearStillPerformsDeletion() = runBlocking {
        val order = ChatPersistenceOrder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val clearStarted = CountDownLatch(1)
        val releaseClear = CountDownLatch(1)
        val deleted = AtomicBoolean(false)
        val coordinator = ChatClearCoordinator(order)

        try {
            val clearJob = coordinator.start(scope) {
                clearStarted.countDown()
                releaseClear.await(5, TimeUnit.SECONDS)
                deleted.set(true)
                true
            }
            assertTrue(clearStarted.await(5, TimeUnit.SECONDS))
            clearJob.cancel()
            releaseClear.countDown()
            clearJob.join()

            assertTrue(deleted.get())
        } finally {
            releaseClear.countDown()
            scope.cancel()
        }
    }

    @Test
    fun durableClearFailureIsReportedToCompletionCallback() = runBlocking {
        val order = ChatPersistenceOrder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reported = CompletableDeferred<Boolean>()
        val coordinator = ChatClearCoordinator(order)

        try {
            coordinator.start(
                scope = scope,
                clearAction = { false },
                onComplete = { reported.complete(it) }
            )

            assertFalse(reported.await())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun durableClearSuccessIsReportedToCompletionCallback() = runBlocking {
        val order = ChatPersistenceOrder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reported = CompletableDeferred<Boolean>()
        val coordinator = ChatClearCoordinator(order)

        try {
            coordinator.start(
                scope = scope,
                clearAction = { true },
                onComplete = { reported.complete(it) }
            )

            assertTrue(reported.await())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun saveRequestedAfterClearWaitsUntilClearAttemptCompletes() = runBlocking {
        val order = ChatPersistenceOrder()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val allowClear = CompletableDeferred<Unit>()
        val saveStarted = CompletableDeferred<Unit>()
        val saveCompleted = AtomicBoolean(false)
        val coordinator = ChatClearCoordinator(order)

        try {
            val clearJob = coordinator.start(scope) {
                allowClear.await()
                true
            }
            val saveJob = launch {
                saveStarted.complete(Unit)
                order.awaitClear(order.latestClearId())
                saveCompleted.set(true)
            }

            saveStarted.await()
            assertFalse(saveCompleted.get())
            allowClear.complete(Unit)
            clearJob.join()
            saveJob.join()

            assertTrue(saveCompleted.get())
        } finally {
            allowClear.complete(Unit)
            scope.cancel()
        }
    }
}
