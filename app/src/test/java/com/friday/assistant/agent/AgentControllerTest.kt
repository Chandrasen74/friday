package com.friday.assistant.agent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Unit tests for [AgentController] state transitions against a fake planner
 * and executor (no Android runtime required).
 */
class AgentControllerTest {

    private class FakePlanner(private val plan: Result<AgentPlan>) : AgentPlanner {
        override suspend fun plan(goal: String, screenSummary: String?): Result<AgentPlan> = plan
    }

    private class CountingPlanner(private val plan: Result<AgentPlan>) : AgentPlanner {
        var invocations = 0
        override suspend fun plan(goal: String, screenSummary: String?): Result<AgentPlan> {
            invocations++
            return plan
        }
    }

    @Test
    fun `successful run ends DONE with every step DONE`() = runTest {
        val click = AgentAction.Click(UiSelector(text = "Save"))
        val done = AgentAction.Done(message = "all done")
        var controller: AgentController? = null
        val snapshots = mutableListOf<AgentUiState>()
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "save", actions = listOf(click, done)))
            ),
            executor = { action ->
                // Snapshot the controller state at execution time: the
                // controller has already applied StepPlanned/StepStarted.
                controller?.uiState?.value?.let { snapshots += it }
                AgentActionResult(ok = true, message = if (action is AgentAction.Done) "done" else "ok")
            }
        )
        controller = ctrl

        val job = ctrl.run("save", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.DONE, final.status)
        assertEquals("save", final.goal)
        assertEquals("all done", final.message)
        assertEquals(2, final.steps.size)
        assertEquals(StepStatus.DONE, final.steps[0].status)
        assertEquals("ok", final.steps[0].detail)
        assertEquals(StepStatus.DONE, final.steps[1].status)
        assertEquals("done", final.steps[1].detail)

        // Mid-run observations: step RUNNING while it executes, DONE before
        // the next step starts. All steps are known from the Plan event.
        assertEquals(2, snapshots.size)
        assertEquals(AgentRunStatus.RUNNING, snapshots[0].status)
        assertEquals(listOf(StepStatus.RUNNING, StepStatus.PENDING), snapshots[0].steps.map { it.status })
        assertEquals(AgentRunStatus.RUNNING, snapshots[1].status)
        assertEquals(listOf(StepStatus.DONE, StepStatus.RUNNING), snapshots[1].steps.map { it.status })
    }

    @Test
    fun `failed step ends FAILED with step detail`() = runTest {
        val click = AgentAction.Click(UiSelector(text = "Save"))
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "save", actions = listOf(click)))
            ),
            executor = { AgentActionResult(ok = false, message = "no match") }
        )

        val job = ctrl.run("save", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertTrue(final.message.contains("no match"))
        assertEquals(1, final.steps.size)
        assertEquals(StepStatus.FAILED, final.steps[0].status)
        assertEquals("no match", final.steps[0].detail)
    }

    @Test
    fun `ask user run ends WAITING_FOR_USER`() = runTest {
        val ask = AgentAction.AskUser(message = "which one?")
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "pick", actions = listOf(ask)))
            ),
            executor = { AgentActionResult(ok = true, message = "asked") }
        )

        val job = ctrl.run("pick", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.WAITING_FOR_USER, final.status)
        assertEquals("which one?", final.message)
    }

    @Test
    fun `cancel ends CANCELLED`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "goal", actions = listOf(AgentAction.Back())))
            ),
            executor = {
                gate.await()
                AgentActionResult(ok = true)
            }
        )

        val job = ctrl.run("goal", scope = this)
        advanceUntilIdle()
        assertEquals(AgentRunStatus.RUNNING, ctrl.uiState.value.status)

        ctrl.cancel()
        advanceUntilIdle()
        assertEquals(AgentRunStatus.CANCELLED, ctrl.uiState.value.status)
    }

    @Test
    fun `step failed marks later pending steps as CANCELLED`() = runTest {
        val click1 = AgentAction.Click(UiSelector(text = "Step1"))
        val click2 = AgentAction.Click(UiSelector(text = "Step2"))
        val click3 = AgentAction.Click(UiSelector(text = "Step3"))
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "multi", actions = listOf(click1, click2, click3)))
            ),
            executor = { action ->
                if (action == click2) AgentActionResult(ok = false, message = "fail step2")
                else AgentActionResult(ok = true, message = "ok")
            }
        )

        val job = ctrl.run("multi", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertEquals(3, final.steps.size)
        assertEquals(StepStatus.DONE, final.steps[0].status)
        assertEquals(StepStatus.FAILED, final.steps[1].status)
        assertEquals("fail step2", final.steps[1].detail)
        assertEquals(StepStatus.CANCELLED, final.steps[2].status)
    }

    @Test
    fun `planner failure ends FAILED not CANCELLED`() = runTest {
        val ctrl = AgentController(
            planner = FakePlanner(Result.failure(IllegalStateException("planner boom"))),
            executor = { AgentActionResult(ok = true) }
        )

        val job = ctrl.run("goal", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertTrue(final.message.contains("planner boom"))
        assertTrue(final.steps.isEmpty())
    }

    @Test
    fun `blank goal fails without invoking planner`() = runTest {
        val countingPlanner = CountingPlanner(Result.success(AgentPlan(goal = "x", actions = emptyList())))
        val ctrl = AgentController(
            planner = countingPlanner,
            executor = { AgentActionResult(ok = true) }
        )

        val job = ctrl.run("   ", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertEquals("Goal is blank", final.message)
        assertEquals(0, countingPlanner.invocations)
    }

    @Test
    fun `second run after first keeps final state from second run`() = runTest {
        val click1 = AgentAction.Click(UiSelector(text = "Step1"))
        val done1 = AgentAction.Done(message = "first done")
        val click2 = AgentAction.Click(UiSelector(text = "Step2"))
        val done2 = AgentAction.Done(message = "second done")

        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "first", actions = listOf(click1, done1)))
            ),
            executor = { action ->
                if (action == click1 || action == click2) AgentActionResult(ok = true, message = "ok")
                else AgentActionResult(ok = true, message = "done")
            }
        )

        // Start first run
        val job1 = ctrl.run("first", scope = this)
        advanceUntilIdle()

        // Start second run immediately (simulating stale events from first)
        val ctrl2 = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "second", actions = listOf(click2, done2)))
            ),
            executor = { action ->
                if (action == click1 || action == click2) AgentActionResult(ok = true, message = "ok")
                else AgentActionResult(ok = true, message = "done")
            }
        )
        val job2 = ctrl2.run("second", scope = this)
        job2.join()

        val final = ctrl2.uiState.value
        assertEquals(AgentRunStatus.DONE, final.status)
        assertEquals("second", final.goal)
        assertEquals("second done", final.message)
        assertEquals(2, final.steps.size)
        assertEquals(StepStatus.DONE, final.steps[0].status)
        assertEquals(StepStatus.DONE, final.steps[1].status)
    }

    @Test
    fun `maxSteps exceeded emits FAILED via PlanningFailed`() = runTest {
        val actions = List(13) { AgentAction.Back() }
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "many", actions = actions))
            ),
            executor = { AgentActionResult(ok = true) },
            maxSteps = 12
        )

        val job = ctrl.run("many", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertTrue(final.message.contains("exceeds max 12"))
        assertTrue(final.steps.isEmpty())
    }

    @Test
    fun `type text step label masks the payload and keeps the target`() = runTest {
        val type = AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242424242424242")
        val done = AgentAction.Done(message = "done")
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "pay", actions = listOf(type, done)))
            ),
            executor = { AgentActionResult(ok = true, message = "ok") }
        )

        val job = ctrl.run("pay", scope = this)
        job.join()

        val label = ctrl.uiState.value.steps[0].label
        // The raw secret must never appear in a user-visible step label.
        assertFalse(label.contains("4242424242424242"))
        assertFalse(label.contains("4242"))
        // The target label is kept and the mask stands in for the payload.
        assertTrue(label.contains("Card number"))
        assertTrue(label.contains(SensitiveActionPolicy.TYPED_TEXT_MASK))
    }

    @Test
    fun `ask user followed by more steps cancels trailing steps`() = runTest {
        val click1 = AgentAction.Click(UiSelector(text = "Step1"))
        val ask = AgentAction.AskUser(message = "which one?")
        val click2 = AgentAction.Click(UiSelector(text = "Step2"))
        val click3 = AgentAction.Click(UiSelector(text = "Step3"))
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "multi", actions = listOf(click1, ask, click2, click3)))
            ),
            executor = { AgentActionResult(ok = true, message = "ok") }
        )

        val job = ctrl.run("multi", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.WAITING_FOR_USER, final.status)
        assertEquals(4, final.steps.size)
        assertEquals(StepStatus.DONE, final.steps[0].status)
        assertEquals(StepStatus.DONE, final.steps[1].status)
        assertEquals("ok", final.steps[1].detail)
        assertEquals(StepStatus.CANCELLED, final.steps[2].status)
        assertEquals(StepStatus.CANCELLED, final.steps[3].status)
    }

    @Test
    fun `done followed by more steps cancels trailing step`() = runTest {
        val click1 = AgentAction.Click(UiSelector(text = "Step1"))
        val done = AgentAction.Done(message = "finished")
        val click2 = AgentAction.Click(UiSelector(text = "Step2"))
        val ctrl = AgentController(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "multi", actions = listOf(click1, done, click2)))
            ),
            executor = { AgentActionResult(ok = true, message = "ok") }
        )

        val job = ctrl.run("multi", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.DONE, final.status)
        assertEquals(3, final.steps.size)
        assertEquals(StepStatus.DONE, final.steps[0].status)
        assertEquals(StepStatus.DONE, final.steps[1].status)
        assertEquals("ok", final.steps[1].detail)
        assertEquals(StepStatus.CANCELLED, final.steps[2].status)
    }

    @Test
    fun `denied confirmation marks step STOPPED and run stoppedByUser`() = runTest {
        val pay = AgentAction.Click(UiSelector(text = "Pay"))
        val next = AgentAction.Click(UiSelector(text = "Next"))
        val ctrl = AgentController(
            planner = FakePlanner(Result.success(AgentPlan("pay", listOf(pay, next)))),
            executor = { action ->
                if (action == pay) AgentActionResult(
                    ok = false,
                    message = AgentConfirmationGate.DENIED_MESSAGE,
                    reason = AgentResultReason.DENIED
                ) else AgentActionResult(ok = true)
            }
        )

        val job = ctrl.run("pay", scope = this)
        job.join()

        val final = ctrl.uiState.value
        // Internal terminal status stays FAILED (existing handling), but the
        // run is flagged and presented as Stopped, not an error.
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertTrue(final.stoppedByUser)
        assertEquals(AgentConfirmationGate.DENIED_MESSAGE, final.message)
        assertEquals(StepStatus.STOPPED, final.steps[0].status)
        assertEquals(StepStatus.CANCELLED, final.steps[1].status)
        assertEquals("Stopped", AgentPresentation.runStatusLabel(final.status, final.stoppedByUser))
    }

    @Test
    fun `timed out confirmation marks step STOPPED and run stoppedByUser`() = runTest {
        val pay = AgentAction.Click(UiSelector(text = "Pay"))
        val ctrl = AgentController(
            planner = FakePlanner(Result.success(AgentPlan("pay", listOf(pay)))),
            executor = {
                AgentActionResult(
                    ok = false,
                    message = AgentConfirmationGate.TIMED_OUT_MESSAGE,
                    reason = AgentResultReason.TIMED_OUT
                )
            }
        )

        val job = ctrl.run("pay", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertTrue(final.stoppedByUser)
        assertEquals(AgentConfirmationGate.TIMED_OUT_MESSAGE, final.message)
        assertEquals(StepStatus.STOPPED, final.steps[0].status)
        assertEquals("Stopped", AgentPresentation.runStatusLabel(final.status, final.stoppedByUser))
    }

    @Test
    fun `confirmation failed stays a visible failure and never stopped`() = runTest {
        val pay = AgentAction.Click(UiSelector(text = "Pay"))
        val ctrl = AgentController(
            planner = FakePlanner(Result.success(AgentPlan("pay", listOf(pay)))),
            executor = {
                AgentActionResult(
                    ok = false,
                    message = AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE,
                    reason = AgentResultReason.CONFIRMATION_FAILED
                )
            }
        )

        val job = ctrl.run("pay", scope = this)
        job.join()

        val final = ctrl.uiState.value
        assertEquals(AgentRunStatus.FAILED, final.status)
        assertFalse(final.stoppedByUser)
        assertEquals(AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE, final.message)
        assertEquals(StepStatus.FAILED, final.steps[0].status)
        assertEquals("Failed", AgentPresentation.runStatusLabel(final.status, final.stoppedByUser))
    }
}