package com.friday.assistant.agent

/**
 * Parses the `/agent` command token.
 *
 * The token is matched independently of a trailing space: `/agent`, `/agent`
 * followed by any whitespace, and `/agent <goal>` are all the command, while
 * `/agentfoo` is not. Leading whitespace and case are ignored so a pasted or
 * voice-inserted command still works.
 *
 * Pure Kotlin (no Android types) so command routing is unit-testable. A parsed
 * command with a blank goal is a valid command with an empty goal: callers
 * should show usage guidance instead of sending it as chat.
 */
object AgentCommand {

    const val TOKEN = "/agent"

    /** A parsed `/agent` command; [goal] is blank for a bare command. */
    data class Parsed(val goal: String)

    /** Returns the parsed command, or null when [prompt] is not `/agent`. */
    fun parse(prompt: String): Parsed? {
        val trimmed = prompt.trimStart()
        if (!trimmed.startsWith(TOKEN, ignoreCase = true)) return null
        val remainder = trimmed.substring(TOKEN.length)
        // The token must stand alone: "/agentfoo" is not the command.
        if (remainder.isNotEmpty() && !remainder.first().isWhitespace()) return null
        return Parsed(remainder.trim())
    }

    /** True when [prompt] starts with the standalone `/agent` token. */
    fun isCommand(prompt: String): Boolean = parse(prompt) != null

    /** Goal text after the token, or null when [prompt] is not the command. */
    fun goal(prompt: String): String? = parse(prompt)?.goal
}
