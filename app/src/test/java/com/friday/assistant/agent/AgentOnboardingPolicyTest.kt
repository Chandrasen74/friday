package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentOnboardingPolicy] and [AgentReadiness].
 */
class AgentOnboardingPolicyTest {

    private val ready = AgentReadiness(
        accessibilityConnected = true,
        agentEnabled = true,
        modelReady = true,
        confirmSensitiveActions = true
    )

    @Test
    fun `fully configured setup is ready`() {
        assertTrue(ready.isReady)
        assertTrue(AgentOnboardingPolicy.missingRequirements(ready).isEmpty())
    }

    @Test
    fun `confirmation off is a choice and does not make setup unready`() {
        val readiness = ready.copy(confirmSensitiveActions = false)
        assertTrue(readiness.isReady)
        assertEquals(
            listOf(AgentRequirement.CONFIRM_SENSITIVE),
            AgentOnboardingPolicy.missingRequirements(readiness)
        )
    }

    @Test
    fun `prompt is shown only before acknowledgement and while setup is incomplete`() {
        assertFalse(AgentOnboardingPolicy.shouldPrompt(acknowledged = true, readiness = ready))
        assertFalse(
            AgentOnboardingPolicy.shouldPrompt(
                acknowledged = false,
                readiness = ready.copy(confirmSensitiveActions = false)
            )
        )
        assertTrue(AgentOnboardingPolicy.shouldPrompt(acknowledged = false, readiness = ready.copy(modelReady = false)))
        assertTrue(AgentOnboardingPolicy.shouldPrompt(acknowledged = false, readiness = AgentReadiness()))
    }

    @Test
    fun `acknowledgement stops the guide from reappearing`() {
        assertFalse(AgentOnboardingPolicy.shouldPrompt(acknowledged = true, readiness = AgentReadiness()))
    }

    @Test
    fun `missing requirements are listed in presentation order`() {
        val readiness = AgentReadiness(
            accessibilityConnected = false,
            agentEnabled = false,
            modelReady = false,
            confirmSensitiveActions = false
        )
        assertEquals(
            listOf(
                AgentRequirement.ACCESSIBILITY,
                AgentRequirement.AGENT_ENABLED,
                AgentRequirement.MODEL,
                AgentRequirement.CONFIRM_SENSITIVE
            ),
            AgentOnboardingPolicy.missingRequirements(readiness)
        )
        assertEquals(
            listOf(AgentRequirement.MODEL),
            AgentOnboardingPolicy.missingRequirements(ready.copy(modelReady = false))
        )
    }
}
