package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for parsing the `/agent` command token.
 */
class AgentCommandTest {

    @Test
    fun `bare command without trailing space is recognised with empty goal`() {
        val parsed = AgentCommand.parse("/agent")
        assertNotNull(parsed)
        assertEquals("", parsed!!.goal)
        assertTrue(AgentCommand.isCommand("/agent"))
        assertEquals("", AgentCommand.goal("/agent"))
    }

    @Test
    fun `bare command with trailing whitespace is recognised with empty goal`() {
        assertEquals("", AgentCommand.parse("/agent   ")!!.goal)
        assertEquals("", AgentCommand.parse("/agent\t\n")!!.goal)
    }

    @Test
    fun `command with goal keeps the trimmed goal`() {
        val parsed = AgentCommand.parse("/agent open Settings and turn on Wi-Fi")
        assertEquals("open Settings and turn on Wi-Fi", parsed!!.goal)
    }

    @Test
    fun `command tolerates leading whitespace and case`() {
        assertEquals("do the thing", AgentCommand.parse("  /AGENT   do the thing  ")!!.goal)
        assertEquals("", AgentCommand.parse(" /Agent")!!.goal)
    }

    @Test
    fun `command token must stand alone`() {
        assertNull(AgentCommand.parse("/agentfoo"))
        assertNull(AgentCommand.parse("/agents/run"))
        assertFalse(AgentCommand.isCommand("/agentfoo"))
    }

    @Test
    fun `plain chat and other commands are not the agent command`() {
        assertNull(AgentCommand.parse("hello"))
        assertNull(AgentCommand.parse("use /agent to do things"))
        assertNull(AgentCommand.parse(""))
        assertNull(AgentCommand.parse("/browser open example.com"))
        assertFalse(AgentCommand.isCommand("hello"))
    }

    @Test
    fun `goal returns null for non-commands`() {
        assertNull(AgentCommand.goal("hello"))
        assertNull(AgentCommand.goal("/agentfoo"))
    }
}
