package com.friday.assistant.intents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickIntentParserTest {

    private fun parse(prompt: String): QuickIntent? = QuickIntentParser.parse(prompt)

    @Test
    fun timePhrasesParseAsTimeNow() {
        val phrases = listOf(
            "time",
            "What time is it?",
            "what's the time",
            "what\u2019s the time",
            "whats the time",
            "what is the time",
            "current time",
            "what is the current time",
            "tell me the time.",
            "  What   time   is   it?  "
        )
        phrases.forEach { phrase ->
            assertEquals("phrase: $phrase", QuickIntent.TimeNow, parse(phrase))
        }
    }

    @Test
    fun timeQuestionWithExtraWordsFallsBackToModel() {
        assertNull(parse("what time is it in London"))
        assertNull(parse("what time does the train leave"))
    }

    @Test
    fun datePhrasesParseAsDateToday() {
        val phrases = listOf(
            "date",
            "today's date",
            "What's today's date?",
            "what is today's date",
            "what is the date today",
            "what day is it",
            "what day is it today",
            "what day is today",
            "what is today's day."
        )
        phrases.forEach { phrase ->
            assertEquals("phrase: $phrase", QuickIntent.DateToday, parse(phrase))
        }
    }

    @Test
    fun dateQuestionWithExtraWordsFallsBackToModel() {
        assertNull(parse("what is the date of the meeting"))
        assertNull(parse("what day works for you"))
    }

    @Test
    fun openSettingsPhrasesParseAsOpenSettings() {
        val phrases = listOf(
            "open settings",
            "Open the settings app.",
            "open settings app",
            "launch settings",
            "open phone settings",
            "open system settings"
        )
        phrases.forEach { phrase ->
            assertEquals("phrase: $phrase", QuickIntent.OpenSettings, parse(phrase))
        }
    }

    @Test
    fun openSettingsWithExtraTaskFallsBackToModel() {
        assertNull(parse("open settings and turn on wifi"))
        assertNull(parse("open wifi settings"))
    }

    @Test
    fun openYouTubePhrasesParseAsOpenYouTube() {
        val phrases = listOf(
            "open youtube",
            "Open YouTube app.",
            "open the youtube app",
            "launch youtube"
        )
        phrases.forEach { phrase ->
            assertEquals("phrase: $phrase", QuickIntent.OpenYouTube, parse(phrase))
        }
    }

    @Test
    fun openYouTubeWithExtraTaskFallsBackToModel() {
        assertNull(parse("open youtube and search for cats"))
    }

    @Test
    fun openUrlKeepsExplicitScheme() {
        assertEquals(
            QuickIntent.OpenUrl("https://example.com"),
            parse("open https://example.com")
        )
        assertEquals(
            QuickIntent.OpenUrl("https://example.com/path?q=1"),
            parse("go to https://example.com/path?q=1")
        )
        assertEquals(
            QuickIntent.OpenUrl("http://example.com"),
            parse("visit http://example.com")
        )
        assertEquals(
            QuickIntent.OpenUrl("https://example.com"),
            parse("open https://example.com.")
        )
    }

    @Test
    fun openUrlAddsHttpsToBareDomain() {
        assertEquals(
            QuickIntent.OpenUrl("https://example.com"),
            parse("open example.com")
        )
        assertEquals(
            QuickIntent.OpenUrl("https://www.example.com/path"),
            parse("open www.example.com/path")
        )
        assertEquals(
            QuickIntent.OpenUrl("https://example.com?x=1"),
            parse("go to example.com?x=1")
        )
        assertEquals(
            QuickIntent.OpenUrl("https://example.co.uk/docs"),
            parse("open example.co.uk/docs")
        )
    }

    @Test
    fun openUrlRejectsUnsafeOrIncompleteTargets() {
        val inputs = listOf(
            "open javascript:alert(1)",
            "open file:///etc/passwd",
            "open ftp://example.com",
            "open example",
            "open",
            "open two words.com",
            "open https://foo",
            "open example.com with extra words"
        )
        inputs.forEach { input ->
            assertNull("input: $input", parse(input))
        }
    }

    @Test
    fun webSearchPhrasesParseWithQuery() {
        assertEquals(QuickIntent.WebSearch("kotlin coroutines"), parse("search for kotlin coroutines"))
        assertEquals(QuickIntent.WebSearch("android 15"), parse("Search the web for android 15"))
        assertEquals(QuickIntent.WebSearch("weather today"), parse("google weather today"))
        assertEquals(QuickIntent.WebSearch("Ada Lovelace"), parse("look up Ada Lovelace"))
        assertEquals(QuickIntent.WebSearch("espresso recipe"), parse("web search espresso recipe"))
        assertEquals(QuickIntent.WebSearch("KSP setup"), parse("search online for KSP setup"))
        assertEquals(QuickIntent.WebSearch("cats"), parse("search for cats?"))
    }

    @Test
    fun webSearchNeedsAQuery() {
        assertNull(parse("search"))
        assertNull(parse("google"))
        assertNull(parse("search for"))
        assertNull(parse("search the web"))
        assertNull(parse("look up"))
    }

    @Test
    fun mathExpressionsParseWithValue() {
        val four = parse("2+2") as QuickIntent.Calculate
        assertEquals("2+2", four.expression)
        assertEquals(4.0, four.value, 0.0)

        val product = parse("what is 12 * 7?") as QuickIntent.Calculate
        assertEquals("12 * 7", product.expression)
        assertEquals(84.0, product.value, 0.0)

        val grouped = parse("Calculate (3 + 4) * 2") as QuickIntent.Calculate
        assertEquals("(3 + 4) * 2", grouped.expression)
        assertEquals(14.0, grouped.value, 0.0)

        val quotient = parse("10 / 4") as QuickIntent.Calculate
        assertEquals(2.5, quotient.value, 0.0)

        val negative = parse("-5 + 2") as QuickIntent.Calculate
        assertEquals(-3.0, negative.value, 0.0)

        val power = parse("2^3") as QuickIntent.Calculate
        assertEquals(8.0, power.value, 0.0)

        val modulo = parse("10 % 3") as QuickIntent.Calculate
        assertEquals(1.0, modulo.value, 0.0)

        val decimal = parse("0.1 + 0.2") as QuickIntent.Calculate
        assertEquals(0.30000000000000004, decimal.value, 1e-12)
    }

    @Test
    fun mathPercentOfParses() {
        val plain = parse("15% of 200") as QuickIntent.Calculate
        assertEquals("15% of 200", plain.expression)
        assertEquals(30.0, plain.value, 1e-9)

        val question = parse("what is 20% of 50?") as QuickIntent.Calculate
        assertEquals("20% of 50", question.expression)
        assertEquals(10.0, question.value, 1e-9)
    }

    @Test
    fun nonMathMessagesFallBackToModel() {
        val inputs = listOf(
            "hello 2+2",
            "2 apples + 3 oranges",
            "2+",
            "12345",
            "call 123-456-7890",
            "100 / 0",
            "what is 42",
            "what is the 2+2 meme"
        )
        inputs.forEach { input ->
            assertNull("input: $input", parse(input))
        }
    }

    @Test
    fun rememberFormsParse() {
        assertEquals(QuickIntent.Remember("I like green tea"), parse("remember that I like green tea"))
        assertEquals(
            QuickIntent.Remember("my birthday is in May"),
            parse("Please remember that my birthday is in May")
        )
        assertEquals(
            QuickIntent.Remember("I parked on level 2"),
            parse("remember: I parked on level 2")
        )
        assertEquals(
            QuickIntent.Remember("I am allergic to peanuts"),
            parse("Remember this: I am allergic to peanuts")
        )
        assertEquals(
            QuickIntent.Remember("padded"),
            parse("  remember that   padded  ")
        )
    }

    @Test
    fun rememberNeedsExplicitMarker() {
        val inputs = listOf(
            "remember",
            "remember that",
            "remember when we met",
            "remember to buy milk",
            "do you remember my name?"
        )
        inputs.forEach { input ->
            assertNull("input: $input", parse(input))
        }
    }

    @Test
    fun rememberContentIsCappedAtOneThousandChars() {
        val longContent = "a".repeat(1500)
        val intent = parse("remember that $longContent") as QuickIntent.Remember
        assertEquals(1000, intent.content.length)
        assertTrue(intent.content.all { it == 'a' })
    }

    @Test
    fun agentAndBrowserCommandsAreNeverQuickIntents() {
        assertNull(parse("/agent 2+2"))
        assertNull(parse("/agent open settings"))
        assertNull(parse("/browser search for cats"))
        assertNull(parse("/agent remember that I like tea"))
    }

    @Test
    fun blankAndPunctuationOnlyInputReturnsNull() {
        assertNull(parse(""))
        assertNull(parse("   "))
        assertNull(parse("???"))
        assertNull(parse("!!!"))
    }
}
