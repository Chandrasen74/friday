package com.friday.assistant.agent

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentRuntime] against a fake planner and a fake executor
 * (no Android runtime required).
 */
class AgentRuntimeTest {

    private class FakePlanner(private val plan: Result<AgentPlan>) : AgentPlanner {
        override suspend fun plan(goal: String, screenSummary: String?): Result<AgentPlan> = plan
    }

    private fun executor(vararg results: AgentActionResult): suspend (AgentAction) -> AgentActionResult {
        var i = 0
        return {
            val r = results.getOrElse(i) { AgentActionResult(ok = true) }
            i++
            r
        }
    }

    @Test
    fun `emits Started then PlanningFailed when planner fails`() = runTest {
        val runtime = AgentRuntime(
            planner = FakePlanner(Result.failure(IllegalStateException("boom"))),
            executor = executor()
        )

        val events = runtime.run("goal").toList()

        assertEquals(2, events.size)
        assertEquals(AgentEvent.Started("goal"), events[0])
        assertTrue(events[1] is AgentEvent.PlanningFailed)
        assertTrue((events[1] as AgentEvent.PlanningFailed).message.contains("boom"))
    }

    @Test
    fun `executes actions in order and emits Finished on Done`() = runTest {
        val click = AgentAction.Click(UiSelector(text = "Save"))
        val done = AgentAction.Done(message = "all done")
        val runtime = AgentRuntime(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "save", actions = listOf(click, done)))
            ),
            executor = executor(
                AgentActionResult(ok = true, message = "clicked"),
                AgentActionResult(ok = true, message = "done")
            )
        )

        val events = runtime.run("save").toList()

        assertTrue(events[0] is AgentEvent.Started)
        assertEquals(AgentEvent.Plan(listOf(click, done)), events[1])
        assertEquals(AgentEvent.StepPlanned(1, click), events[2])
        assertEquals(AgentEvent.StepStarted(1, click), events[3])
        assertEquals(AgentEvent.StepCompleted(1, click, AgentActionResult(ok = true, message = "clicked")), events[4])
        assertEquals(AgentEvent.StepPlanned(2, done), events[5])
        assertEquals(AgentEvent.StepStarted(2, done), events[6])
        assertEquals(AgentEvent.StepCompleted(2, done, AgentActionResult(ok = true, message = "done")), events[7])
        assertEquals(AgentEvent.Finished("all done"), events[8])
        assertEquals(9, events.size)
    }

    @Test
    fun `stops on failure`() = runTest {
        val click = AgentAction.Click(UiSelector(text = "Save"))
        val back = AgentAction.Back()
        val runtime = AgentRuntime(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "save", actions = listOf(click, back)))
            ),
            executor = executor(AgentActionResult(ok = false, message = "no match"))
        )

        val events = runtime.run("save").toList()

        assertTrue(events[0] is AgentEvent.Started)
        assertEquals(AgentEvent.Plan(listOf(click, back)), events[1])
        assertEquals(AgentEvent.StepPlanned(1, click), events[2])
        assertEquals(AgentEvent.StepStarted(1, click), events[3])
        assertEquals(AgentEvent.StepFailed(1, click, "no match"), events[4])
        assertTrue(events[5] is AgentEvent.Cancelled)
        assertTrue((events[5] as AgentEvent.Cancelled).reason.contains("no match"))
        assertEquals(6, events.size)
    }

    @Test
    fun `emits PlanningFailed for plan exceeding maxSteps before executing`() = runTest {
        val actions = List(13) { AgentAction.Back() }
        var executed = 0
        val runtime = AgentRuntime(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "many", actions = actions))
            ),
            executor = {
                executed++
                AgentActionResult(ok = true)
            },
            maxSteps = 12
        )

        val events = runtime.run("many").toList()

        assertEquals("executor must not run for an oversized plan", 0, executed)
        assertEquals(2, events.size)
        assertEquals(AgentEvent.Started("many"), events[0])
        assertTrue(events[1] is AgentEvent.PlanningFailed)
        assertTrue((events[1] as AgentEvent.PlanningFailed).message.contains("exceeds max 12"))
    }

    @Test
    fun `stops at maxSteps`() = runTest {
        val actions = List(3) { AgentAction.Back() }
        val runtime = AgentRuntime(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "loop", actions = actions))
            ),
            executor = { AgentActionResult(ok = true) },
            maxSteps = 3
        )

        val events = runtime.run("loop").toList()

        val completed = events.filterIsInstance<AgentEvent.StepCompleted>()
        assertEquals(3, completed.size)
        assertTrue("no step beyond maxSteps may start",
            events.none { it is AgentEvent.StepStarted && it.step > 3 })
        assertTrue(events.last() is AgentEvent.Finished)
    }

    @Test
    fun `stops on AskUser`() = runTest {
        val ask = AgentAction.AskUser(message = "which one?")
        val runtime = AgentRuntime(
            planner = FakePlanner(
                Result.success(AgentPlan(goal = "pick", actions = listOf(ask)))
            ),
            executor = executor(AgentActionResult(ok = true, message = "asked"))
        )

        val events = runtime.run("pick").toList()

        assertTrue(events[0] is AgentEvent.Started)
        assertEquals(AgentEvent.Plan(listOf(ask)), events[1])
        assertEquals(AgentEvent.StepPlanned(1, ask), events[2])
        assertEquals(AgentEvent.StepStarted(1, ask), events[3])
        assertEquals(AgentEvent.StepCompleted(1, ask, AgentActionResult(ok = true, message = "asked")), events[4])
        assertEquals(AgentEvent.Finished("which one?"), events[5])
        assertEquals(6, events.size)
    }
}