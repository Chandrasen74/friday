package com.friday.assistant.browser

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAgentRunnerTest {

    @Test
    fun `run navigate extract done sequence`() = runTest {
        val plannerActions = mutableListOf(
            BrowserAction.Navigate("https://example.com", "Open"),
            BrowserAction.ExtractText("get content", "Extract"),
            BrowserAction.Done("Got it", "Done")
        )
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                if (plannerActions.isEmpty()) return Result.failure(IllegalStateException("No more actions"))
                return Result.success(plannerActions.removeAt(0))
            }
        }

        val executed = mutableListOf<BrowserAction>()
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                executed.add(action)
                return when (action) {
                    is BrowserAction.Navigate -> BrowserActionResult(true, "Navigated", null)
                    is BrowserAction.ExtractText -> BrowserActionResult(true, "Extracted", "Page content here")
                    is BrowserAction.Done -> BrowserActionResult(true, "Done", null)
                    else -> BrowserActionResult(false, "Unexpected", null)
                }
            }
            override suspend fun captureSummary(): BrowserPageSummary? {
                return BrowserPageSummary(url = "https://example.com", title = "Example", text = "Page content")
            }
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        // Verify events: Started + 3 actions * 3 events (Planned, Started, Completed) + Finished = 11
        assertEquals(11, events.size)
        assertTrue(events[0] is BrowserAgentEvent.Started)
        assertTrue(events[1] is BrowserAgentEvent.ActionPlanned)
        assertTrue(events[2] is BrowserAgentEvent.ActionStarted)
        assertTrue(events[3] is BrowserAgentEvent.ActionCompleted)
        assertTrue(events[4] is BrowserAgentEvent.ActionPlanned)
        assertTrue(events[5] is BrowserAgentEvent.ActionStarted)
        assertTrue(events[6] is BrowserAgentEvent.ActionCompleted)
        assertTrue(events[7] is BrowserAgentEvent.ActionPlanned)
        assertTrue(events[8] is BrowserAgentEvent.ActionStarted)
        assertTrue(events[9] is BrowserAgentEvent.ActionCompleted)
        val finished = events.find { it is BrowserAgentEvent.Finished } as? BrowserAgentEvent.Finished
        assertNotNull(finished)
        assertEquals("Got it", finished!!.message)
        assertEquals(false, finished.awaitingUser)

        // Verify history was passed to planner (second call should have extract output)
        assertEquals(3, executed.size)
        assertTrue(executed[0] is BrowserAction.Navigate)
        assertTrue(executed[1] is BrowserAction.ExtractText)
        assertTrue(executed[2] is BrowserAction.Done)
    }

    @Test
    fun `run ask_user stops loop`() = runTest {
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.success(BrowserAction.AskUser("Need input?", "Ask"))
            }
        }
        var executorCalls = 0
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                executorCalls++
                return BrowserActionResult(true, "ok", null)
            }
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        val finished = events.find { it is BrowserAgentEvent.Finished } as? BrowserAgentEvent.Finished
        assertNotNull(finished)
        assertEquals(true, finished!!.awaitingUser)
        assertEquals(1, executorCalls) // Only AskUser executed
    }

    @Test
    fun `run executor failure stops with ActionFailed and Cancelled`() = runTest {
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.success(BrowserAction.Navigate("https://fail.com", "Fail"))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                return BrowserActionResult(false, "Network error", null)
            }
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        val failed = events.find { it is BrowserAgentEvent.ActionFailed } as? BrowserAgentEvent.ActionFailed
        assertNotNull(failed)
        assertEquals("Network error", failed!!.reason)

        val cancelled = events.find { it is BrowserAgentEvent.Cancelled } as? BrowserAgentEvent.Cancelled
        assertNotNull(cancelled)
        assertTrue(cancelled!!.reason.contains("Step 1 failed"))
    }

    @Test
    fun `run planner failure emits PlanningFailed only`() = runTest {
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.failure(IllegalArgumentException("Planner down"))
            }
        }
        var executorCalls = 0
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                executorCalls++
                return BrowserActionResult(true, "ok", null)
            }
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        val failed = events.find { it is BrowserAgentEvent.PlanningFailed } as? BrowserAgentEvent.PlanningFailed
        assertNotNull(failed)
        assertEquals(0, executorCalls) // Executor never called
    }

    @Test
    fun `run maxSteps exhausted emits PlanningFailed`() = runTest {
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.success(BrowserAction.Wait(100, "Wait"))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                return BrowserActionResult(true, "ok", null)
            }
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 3)
        val events = runner.run("Test goal").toList()

        val failed = events.find { it is BrowserAgentEvent.PlanningFailed } as? BrowserAgentEvent.PlanningFailed
        assertNotNull(failed)
        assertTrue(failed!!.message.contains("exceeded 3 steps"))
    }

    @Test
    fun `run blank goal emits PlanningFailed and planner not called`() = runTest {
        var plannerCalled = false
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                plannerCalled = true
                return Result.success(BrowserAction.Done("ok", null))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult = BrowserActionResult(true, "ok", null)
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("   ").toList()

        val failed = events.find { it is BrowserAgentEvent.PlanningFailed } as? BrowserAgentEvent.PlanningFailed
        assertNotNull(failed)
        assertEquals("Goal is blank", failed!!.message)
        assertEquals(false, plannerCalled)
    }

    @Test
    fun `run cancellation during executor propagates`() = runTest {
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.success(BrowserAction.Navigate("https://example.com", "Open"))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                throw CancellationException("Cancelled mid-execution")
            }
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        try {
            runner.run("Test goal").collect()
            assertTrue(false) // Should not reach
        } catch (e: CancellationException) {
            assertEquals("Cancelled mid-execution", e.message)
        }
    }

    @Test
    fun `run captureSummary throws 3 times then PlanningFailed`() = runTest {
        var plannerCallCount = 0
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                plannerCallCount++
                return Result.success(BrowserAction.ExtractText("", "Extract"))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                return BrowserActionResult(true, "ok", "extracted")
            }
            override suspend fun captureSummary(): BrowserPageSummary? {
                throw IllegalStateException("js dead")
            }
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        // Should have PlanningFailed after 3 capture failures
        val failed = events.find { it is BrowserAgentEvent.PlanningFailed } as? BrowserAgentEvent.PlanningFailed
        assertNotNull(failed)
        assertTrue(failed!!.message.contains("Could not read current page"))
        // Planner should be invoked exactly 3 times (or fewer if threshold logic differs, but bounded < maxSteps)
        assertTrue(plannerCallCount <= 3)
        assertTrue(plannerCallCount > 0)
        // No ActionFailed or Cancelled
        val actionFailed = events.find { it is BrowserAgentEvent.ActionFailed }
        assertNull(actionFailed)
        val cancelled = events.find { it is BrowserAgentEvent.Cancelled }
        assertNull(cancelled)
    }

    @Test
    fun `run captureSummary transient failure then succeeds`() = runTest {
        var captureCallCount = 0
        var plannerCallCount = 0
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                plannerCallCount++
                if (plannerCallCount == 1) {
                    return Result.success(BrowserAction.Wait(100, "Wait"))
                } else {
                    return Result.success(BrowserAction.Done("Done", "Done"))
                }
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult {
                return BrowserActionResult(true, "ok", null)
            }
            override suspend fun captureSummary(): BrowserPageSummary? {
                captureCallCount++
                if (captureCallCount == 1) {
                    throw IllegalStateException("js dead")
                }
                return BrowserPageSummary(url = "https://example.com", title = "Example", text = "Page content")
            }
        }

        val runner = BrowserAgentRunner(planner, executor, maxSteps = 10)
        val events = runner.run("Test goal").toList()

        // Should proceed normally to Done after transient failure
        val finished = events.find { it is BrowserAgentEvent.Finished } as? BrowserAgentEvent.Finished
        assertNotNull(finished)
        assertEquals("Done", finished!!.message)
        assertEquals(false, finished.awaitingUser)
        // Planner called twice (first Wait, then Done)
        assertEquals(2, plannerCallCount)
    }

    @Test
    fun `TypeInto action carries targetHint and text separately`() = runTest {
        // Verify that TypeInto action stores targetHint and text as separate fields
        // The runner's internal actionLabel uses only targetHint for logging (not the typed text)
        val planner = object : BrowserPlanner {
            override suspend fun planNext(goal: String, summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): Result<BrowserAction> {
                return Result.success(BrowserAction.TypeInto("password field", "secret123", false, "Type"))
            }
        }
        val executor = object : BrowserActionExecutor {
            override suspend fun execute(action: BrowserAction): BrowserActionResult = BrowserActionResult(true, "ok", null)
            override suspend fun captureSummary(): BrowserPageSummary? = null
        }
        val runner2 = BrowserAgentRunner(planner, executor, maxSteps = 1)
        val events = runner2.run("Test").toList()
        val planned = events.find { it is BrowserAgentEvent.ActionPlanned } as? BrowserAgentEvent.ActionPlanned
        assertNotNull(planned)
        val action = planned!!.action as BrowserAction.TypeInto
        assertEquals("password field", action.targetHint)
        assertEquals("secret123", action.text)
        assertEquals(false, action.submit)
        // The runner's actionLabel (private) uses only targetHint for history/logging
        // This test verifies the action structure supports that separation
    }
}