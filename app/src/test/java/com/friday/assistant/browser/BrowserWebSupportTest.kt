package com.friday.assistant.browser

import org.junit.Assert.*
import org.junit.Test

class BrowserWebSupportTest {

    // BrowserJs.quote tests

    @Test
    fun `quote plain string`() {
        val result = BrowserJs.quote("hello world")
        assertEquals("\"hello world\"", result)
    }

    @Test
    fun `quote embedded quote`() {
        val result = BrowserJs.quote("he said \"hi\"")
        assertEquals("\"he said \\\"hi\\\"\"", result)
    }

    @Test
    fun `quote backslash`() {
        val result = BrowserJs.quote("path\\to\\file")
        assertEquals("\"path\\\\to\\\\file\"", result)
    }

    @Test
    fun `quote newline`() {
        val result = BrowserJs.quote("line1\nline2")
        assertEquals("\"line1\\nline2\"", result)
    }

    @Test
    fun `quote carriage return`() {
        val result = BrowserJs.quote("a\rb")
        assertEquals("\"a\\rb\"", result)
    }

    @Test
    fun `quote tab`() {
        val result = BrowserJs.quote("col1\tcol2")
        assertEquals("\"col1\\tcol2\"", result)
    }

    @Test
    fun `quote control char becomes unicode escape`() {
        val result = BrowserJs.quote("a\u0001b")
        assertEquals("\"a\\u0001b\"", result)
    }

    @Test
    fun `quote empty string`() {
        val result = BrowserJs.quote("")
        assertEquals("\"\"", result)
    }

    @Test
    fun `quote unicode emoji passthrough`() {
        val result = BrowserJs.quote("hello 👋 world 🌍")
        assertTrue("starts and ends with quotes", result.startsWith("\"") && result.endsWith("\""))
        assertTrue("contains emoji unchanged", result.contains("👋") && result.contains("🌍"))
    }

    // BrowserUrlGuard.isHttpUrl tests

    @Test
    fun `isHttpUrl http ok`() {
        assertTrue(BrowserUrlGuard.isHttpUrl("http://example.com"))
    }

    @Test
    fun `isHttpUrl https ok`() {
        assertTrue(BrowserUrlGuard.isHttpUrl("https://example.com"))
    }

    @Test
    fun `isHttpUrl uppercase scheme ok`() {
        assertTrue(BrowserUrlGuard.isHttpUrl("HTTP://example.com"))
        assertTrue(BrowserUrlGuard.isHttpUrl("HTTPS://example.com"))
        assertTrue(BrowserUrlGuard.isHttpUrl("Http://example.com"))
    }

    @Test
    fun `isHttpUrl ftp rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("ftp://example.com"))
    }

    @Test
    fun `isHttpUrl file rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("file:///etc/passwd"))
    }

    @Test
    fun `isHttpUrl javascript rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("javascript:alert(1)"))
    }

    @Test
    fun `isHttpUrl data rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("data:text/html,<h1>hi</h1>"))
    }

    @Test
    fun `isHttpUrl about rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("about:blank"))
    }

    @Test
    fun `isHttpUrl double slash no scheme rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("//example.com"))
    }

    @Test
    fun `isHttpUrl only scheme rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("https://"))
    }

    @Test
    fun `isHttpUrl scheme with query but no host rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("https://?x=1"))
    }

    @Test
    fun `isHttpUrl embedded space rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("https://ex ample.com"))
        assertFalse(BrowserUrlGuard.isHttpUrl("https://example.com/path with space"))
    }

    @Test
    fun `isHttpUrl embedded backslash rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("https://example.com\\path"))
    }

    @Test
    fun `isHttpUrl embedded newline rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl("https://example.com\n/path"))
    }

    @Test
    fun `isHttpUrl trimmed surrounding spaces accepted`() {
        assertTrue(BrowserUrlGuard.isHttpUrl("  https://example.com  "))
        assertTrue(BrowserUrlGuard.isHttpUrl("\thttp://example.com\n"))
    }

    @Test
    fun `isHttpUrl empty string rejected`() {
        assertFalse(BrowserUrlGuard.isHttpUrl(""))
        assertFalse(BrowserUrlGuard.isHttpUrl("   "))
    }

    // BrowserUrlGuard.isErrorPageUrl tests

    @Test
    fun `isErrorPageUrl chrome error url true`() {
        assertTrue(BrowserUrlGuard.isErrorPageUrl("chrome-error://chromewebdata/"))
    }

    @Test
    fun `isErrorPageUrl uppercase scheme true`() {
        assertTrue(BrowserUrlGuard.isErrorPageUrl("CHROME-ERROR://X"))
    }

    @Test
    fun `isErrorPageUrl trimmed url true`() {
        assertTrue(BrowserUrlGuard.isErrorPageUrl("  chrome-error://x  "))
    }

    @Test
    fun `isErrorPageUrl https url false`() {
        assertFalse(BrowserUrlGuard.isErrorPageUrl("https://example.com"))
    }

    @Test
    fun `isErrorPageUrl null false`() {
        assertFalse(BrowserUrlGuard.isErrorPageUrl(null))
    }

    @Test
    fun `isErrorPageUrl empty string false`() {
        assertFalse(BrowserUrlGuard.isErrorPageUrl(""))
    }
}