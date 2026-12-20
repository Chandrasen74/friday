package com.friday.assistant.browser

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserActionParserTest {

    @Test
    fun `parse navigates with http url`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com","reason":"Open"}"""
        val result = BrowserActionParser.parse(json)
        if (result.isFailure) {
            println("FAILURE: ${result.exceptionOrNull()?.message}")
            result.exceptionOrNull()?.printStackTrace()
        }
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Navigate
        assertEquals("https://example.com", action.url)
        assertEquals("Open", action.reason)
    }

    @Test
    fun `parse navigates with https url and query`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com/path?query=1"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Navigate
        assertEquals("https://example.com/path?query=1", action.url)
    }

    @Test
    fun `parse rejects file scheme`() = runTest {
        val json = """{"action":"navigate","url":"file:///etc/passwd"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects javascript scheme`() = runTest {
        val json = """{"action":"navigate","url":"javascript:alert(1)"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects data scheme`() = runTest {
        val json = """{"action":"navigate","url":"data:text/html,<h1>Hi</h1>"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects about scheme`() = runTest {
        val json = """{"action":"navigate","url":"about:blank"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects missing scheme`() = runTest {
        val json = """{"action":"navigate","url":"example.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse click_text valid`() = runTest {
        val json = """{"action":"click_text","text":"Login","reason":"Click login"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.ClickText
        assertEquals("Login", action.text)
    }

    @Test
    fun `parse type_into valid`() = runTest {
        val json = """{"action":"type_into","targetHint":"Search","text":"query","submit":true}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.TypeInto
        assertEquals("Search", action.targetHint)
        assertEquals("query", action.text)
        assertEquals(true, action.submit)
    }

    @Test
    fun `parse type_into default submit false`() = runTest {
        val json = """{"action":"type_into","targetHint":"Search","text":"query"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.TypeInto
        assertEquals(false, action.submit)
    }

    @Test
    fun `parse scroll_down`() = runTest {
        val json = """{"action":"scroll_down","reason":"More content"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull() is BrowserAction.ScrollDown)
    }

    @Test
    fun `parse scroll_up`() = runTest {
        val json = """{"action":"scroll_up"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull() is BrowserAction.ScrollUp)
    }

    @Test
    fun `parse wait valid bounds`() = runTest {
        val json = """{"action":"wait","ms":0}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        assertEquals(0L, (result.getOrNull() as BrowserAction.Wait).ms)
    }

    @Test
    fun `parse wait max bound`() = runTest {
        val json = """{"action":"wait","ms":30000}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        assertEquals(30000L, (result.getOrNull() as BrowserAction.Wait).ms)
    }

    @Test
    fun `parse wait rejects negative`() = runTest {
        val json = """{"action":"wait","ms":-1}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse wait rejects over max`() = runTest {
        val json = """{"action":"wait","ms":30001}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse wait rejects non-numeric string`() = runTest {
        val json = """{"action":"wait","ms":"abc"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse wait rejects float`() = runTest {
        val json = """{"action":"wait","ms":500.5}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse wait rejects numeric string`() = runTest {
        val json = """{"action":"wait","ms":"500"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse wait rejects missing ms`() = runTest {
        val json = """{"action":"wait"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse extract_text with note`() = runTest {
        val json = """{"action":"extract_text","note":"prices"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.ExtractText
        assertEquals("prices", action.note)
    }

    @Test
    fun `parse extract_text default empty note`() = runTest {
        val json = """{"action":"extract_text"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.ExtractText
        assertEquals("", action.note)
    }

    @Test
    fun `parse go_back`() = runTest {
        val json = """{"action":"go_back"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull() is BrowserAction.GoBack)
    }

    @Test
    fun `parse ask_user valid`() = runTest {
        val json = """{"action":"ask_user","message":"Which option?"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.AskUser
        assertEquals("Which option?", action.message)
    }

    @Test
    fun `parse done valid`() = runTest {
        val json = """{"action":"done","message":"Task complete"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Done
        assertEquals("Task complete", action.message)
    }

    @Test
    fun `parse accepts fenced json object`() = runTest {
        val json = """```json\n{"action":"navigate","url":"https://example.com"}\n```"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Navigate
        assertEquals("https://example.com", action.url)
    }

    @Test
    fun `parse rejects array with multiple elements`() = runTest {
        val json = """[{"action":"navigate","url":"https://a.com"},{"action":"done","message":"Done"}]"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("expected a single action") == true)
    }

    @Test
    fun `parse rejects empty array`() = runTest {
        val json = """[]"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects missing required fields`() = runTest {
        val json = """{"action":"navigate"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects unknown action`() = runTest {
        val json = """{"action":"unknown"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects oversized input`() = runTest {
        val hugeUrl = "https://example.com/" + "a".repeat(3000)
        val json = """{"action":"navigate","url":"$hugeUrl"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url with embedded newline`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com\n"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url with embedded tab`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com\t"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url with space`() = runTest {
        val json = """{"action":"navigate","url":"https://exa mple.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url with backslash`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com\\@evil.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url without scheme`() = runTest {
        val json = """{"action":"navigate","url":"//example.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects url with empty host`() = runTest {
        val json = """{"action":"navigate","url":"https://"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse accepts uppercase scheme`() = runTest {
        val json = """{"action":"navigate","url":"HTTPS://EXAMPLE.COM/Path?q=1#frag"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Navigate
        assertEquals("HTTPS://EXAMPLE.COM/Path?q=1#frag", action.url)
    }

    @Test
    fun `parse accepts valid port`() = runTest {
        val json = """{"action":"navigate","url":"http://sub.example.co.uk:8080/a?x=1&y=2"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isSuccess)
        val action = result.getOrNull() as BrowserAction.Navigate
        assertEquals("http://sub.example.co.uk:8080/a?x=1&y=2", action.url)
    }

    @Test
    fun `parse rejects port over 65535`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com:70000"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects host starting with dot`() = runTest {
        val json = """{"action":"navigate","url":"https://.example.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects host ending with dot`() = runTest {
        val json = """{"action":"navigate","url":"https://example.com."}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects host starting with hyphen`() = runTest {
        val json = """{"action":"navigate","url":"https://-example.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parse rejects host ending with hyphen`() = runTest {
        val json = """{"action":"navigate","url":"https://example-.com"}"""
        val result = BrowserActionParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseAll parses multiple actions`() = runTest {
        val json = """[{"action":"navigate","url":"https://a.com"},{"action":"done","message":"Done"}]"""
        val result = BrowserActionParser.parseAll(json)
        assertTrue(result.isSuccess)
        val actions = result.getOrNull()!!
        assertEquals(2, actions.size)
        assertTrue(actions[0] is BrowserAction.Navigate)
        assertTrue(actions[1] is BrowserAction.Done)
    }

    @Test
    fun `parseAll accepts single object as list`() = runTest {
        val json = """{"action":"navigate","url":"https://a.com"}"""
        val result = BrowserActionParser.parseAll(json)
        assertTrue(result.isSuccess)
        val actions = result.getOrNull()!!
        assertEquals(1, actions.size)
        assertTrue(actions[0] is BrowserAction.Navigate)
    }

    @Test
    fun `parseAll rejects oversized array`() = runTest {
        val items = List(51) { """{"action":"wait","ms":100}""" }.joinToString(",")
        val json = "[$items]"
        val result = BrowserActionParser.parseAll(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseAll rejects empty array`() = runTest {
        val json = """[]"""
        val result = BrowserActionParser.parseAll(json)
        assertTrue(result.isFailure)
    }
}