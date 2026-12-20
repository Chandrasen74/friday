package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActionParserTest {

    @Test
    fun `parses click with selector and reason`() {
        val result = AgentActionParser.parse(
            """{"action":"click","selector":{"textContains":"Settings"},"reason":"Open settings"}"""
        )
        assertTrue(result.isSuccess)
        assertEquals(
            AgentAction.Click(UiSelector(textContains = "Settings"), "Open settings"),
            result.getOrNull()
        )
    }

    @Test
    fun `parses long_click with resource id and index`() {
        val result = AgentActionParser.parse(
            """{"action":"long_click","selector":{"resourceId":"com.android.settings:id/item","index":1}}"""
        )
        val action = result.getOrThrow() as AgentAction.LongClick
        assertEquals("com.android.settings:id/item", action.selector.resourceId)
        assertEquals(1, action.selector.index)
        assertEquals(null, action.reason)
    }

    @Test
    fun `parses type_text with clear_first flag`() {
        val result = AgentActionParser.parse(
            """{"action":"type_text","selector":{"contentDesc":"Search"},"text":"weather","clearFirst":true}"""
        )
        val action = result.getOrThrow() as AgentAction.TypeText
        assertEquals("weather", action.text)
        assertTrue(action.clearFirst)
        assertEquals("Search", action.selector.contentDesc)
    }

    @Test
    fun `scroll defaults to down direction`() {
        val result = AgentActionParser.parse("""{"action":"scroll"}""")
        val action = result.getOrThrow() as AgentAction.Scroll
        assertEquals(Direction.DOWN, action.direction)
        assertEquals(null, action.selector)
    }

    @Test
    fun `scroll parses direction and optional selector`() {
        val result = AgentActionParser.parse(
            """{"action":"scroll","selector":{"className":"androidx.recyclerview.widget.RecyclerView"},"direction":"up"}"""
        )
        val action = result.getOrThrow() as AgentAction.Scroll
        assertEquals(Direction.UP, action.direction)
        assertEquals("androidx.recyclerview.widget.RecyclerView", action.selector?.className)
    }

    @Test
    fun `parses swipe with coordinates and default duration`() {
        val result = AgentActionParser.parse(
            """{"action":"swipe","startX":100,"startY":800,"endX":100,"endY":200}"""
        )
        val action = result.getOrThrow() as AgentAction.Swipe
        assertEquals(100, action.startX)
        assertEquals(800, action.startY)
        assertEquals(100, action.endX)
        assertEquals(200, action.endY)
        assertEquals(300L, action.durationMs)
    }

    @Test
    fun `parses back and home`() {
        assertEquals(
            AgentAction.Back("leave screen"),
            AgentActionParser.parse("""{"action":"back","reason":"leave screen"}""").getOrThrow()
        )
        assertEquals(
            AgentAction.Home(),
            AgentActionParser.parse("""{"action":"home"}""").getOrThrow()
        )
    }

    @Test
    fun `parses open_app with package name`() {
        val result = AgentActionParser.parse(
            """{"action":"open_app","packageName":"com.whatsapp"}"""
        )
        val action = result.getOrThrow() as AgentAction.OpenApp
        assertEquals("com.whatsapp", action.packageName)
    }

    @Test
    fun `parses read_screen without selector`() {
        val result = AgentActionParser.parse("""{"action":"read_screen","reason":"see what is on screen"}""")
        assertEquals(
            AgentAction.ReadScreen("see what is on screen"),
            result.getOrThrow()
        )
    }

    @Test
    fun `parses done and ask_user with message`() {
        assertEquals(
            AgentAction.Done("Turned on Wi-Fi"),
            AgentActionParser.parse("""{"action":"done","message":"Turned on Wi-Fi"}""").getOrThrow()
        )
        assertEquals(
            AgentAction.AskUser("Which contact?"),
            AgentActionParser.parse("""{"action":"ask_user","message":"Which contact?"}""").getOrThrow()
        )
    }

    @Test
    fun `parses wait with milliseconds`() {
        val action = AgentActionParser.parse("""{"action":"wait","ms":1500}""").getOrThrow() as AgentAction.Wait
        assertEquals(1500L, action.ms)
    }

    @Test
    fun `unknown action fails`() {
        val result = AgentActionParser.parse("""{"action":"launch_rocket"}""")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("Unknown agent action"))
    }

    @Test
    fun `click without selector fails`() {
        val result = AgentActionParser.parse("""{"action":"click","reason":"no target"}""")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("selector"))
    }

    @Test
    fun `selector without criteria fails`() {
        val result = AgentActionParser.parse("""{"action":"click","selector":{}}""")
        assertTrue(result.isFailure)
    }

    @Test
    fun `type_text without text fails`() {
        val result = AgentActionParser.parse(
            """{"action":"type_text","selector":{"text":"name"}}"""
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `malformed json fails`() {
        assertTrue(AgentActionParser.parse("not json at all").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"click"""").isFailure)
    }

    @Test
    fun `parseAll returns actions in order`() {
        val result = AgentActionParser.parseAll(
            """
            [
              {"action":"open_app","packageName":"com.android.settings"},
              {"action":"click","selector":{"textContains":"Wi-Fi"}},
              {"action":"done","message":"Connected"}
            ]
            """.trimIndent()
        )
        assertTrue(result.isSuccess)
        val actions = result.getOrThrow()
        assertEquals(3, actions.size)
        assertEquals("com.android.settings", (actions[0] as AgentAction.OpenApp).packageName)
        assertEquals("Wi-Fi", (actions[1] as AgentAction.Click).selector.textContains)
        assertEquals("Connected", (actions[2] as AgentAction.Done).message)
    }

    @Test
    fun `parseAll fails entirely when one entry is invalid`() {
        val result = AgentActionParser.parseAll(
            """[{"action":"back"},{"action":"teleport"}]"""
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseAll rejects a single object`() {
        assertTrue(AgentActionParser.parseAll("""{"action":"back"}""").isFailure)
    }

    @Test
    fun `parseAll accepts empty array`() {
        val result = AgentActionParser.parseAll("[]")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isEmpty())
        assertFalse(result.getOrThrow().isNotEmpty())
    }

    @Test
    fun `selector index outside 0 to 1000 is rejected`() {
        val negative = AgentActionParser.parse(
            """{"action":"click","selector":{"text":"ok","index":-1}}"""
        )
        assertTrue(negative.isFailure)
        assertTrue(negative.exceptionOrNull()!!.message!!.contains("index"))

        val tooBig = AgentActionParser.parse(
            """{"action":"click","selector":{"text":"ok","index":1001}}"""
        )
        assertTrue(tooBig.isFailure)

        val boundary = AgentActionParser.parse(
            """{"action":"click","selector":{"text":"ok","index":1000}}"""
        )
        assertTrue(boundary.isSuccess)
    }

    @Test
    fun `parses selector nodeId from nodeId or id key`() {
        val byNodeId = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":12}}"""
        ).getOrThrow() as AgentAction.Click
        assertEquals(12, byNodeId.selector.nodeId)
        assertEquals(null, byNodeId.selector.text)

        val byId = AgentActionParser.parse(
            """{"action":"click","selector":{"id":7,"textContains":"Save"}}"""
        ).getOrThrow() as AgentAction.Click
        assertEquals(7, byId.selector.nodeId)
        assertEquals("Save", byId.selector.textContains)

        val zero = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":0}}"""
        ).getOrThrow() as AgentAction.Click
        assertEquals(0, zero.selector.nodeId)
    }

    @Test
    fun `nodeId outside 0 to 100000 or non-integer is rejected`() {
        val negative = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":-1}}"""
        )
        assertTrue(negative.isFailure)
        assertTrue(negative.exceptionOrNull()!!.message!!.contains("nodeId"))

        val tooBig = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":100001}}"""
        )
        assertTrue(tooBig.isFailure)

        val fractional = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":1.5}}"""
        )
        assertTrue(fractional.isFailure)

        val maxBoundary = AgentActionParser.parse(
            """{"action":"click","selector":{"nodeId":100000}}"""
        )
        assertTrue(maxBoundary.isSuccess)
    }

    @Test
    fun `wait ms outside 1 to 30000 is rejected`() {
        assertTrue(AgentActionParser.parse("""{"action":"wait","ms":0}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"wait","ms":30001}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"wait","ms":999999999}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"wait","ms":30000}""").isSuccess)
    }

    @Test
    fun `swipe duration outside 1 to 10000 is rejected`() {
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":0,"startY":0,"endX":0,"endY":0,"durationMs":0}"""
            ).isFailure
        )
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":0,"startY":0,"endX":0,"endY":0,"durationMs":10001}"""
            ).isFailure
        )
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":0,"startY":0,"endX":0,"endY":0,"durationMs":999999}"""
            ).isFailure
        )
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":0,"startY":0,"endX":0,"endY":0,"durationMs":10000}"""
            ).isSuccess
        )
    }

    @Test
    fun `swipe coordinates outside allowed range are rejected`() {
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":200000,"startY":0,"endX":0,"endY":0}"""
            ).isFailure
        )
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":-100001,"startY":0,"endX":0,"endY":0}"""
            ).isFailure
        )
        assertTrue(
            AgentActionParser.parse(
                """{"action":"swipe","startX":100000,"startY":-100000,"endX":0,"endY":0}"""
            ).isSuccess
        )
    }

    @Test
    fun `parseAll rejects more than 50 entries`() {
        val tooMany = (1..51).joinToString(",") { """{"action":"back"}""" }
        val result = AgentActionParser.parseAll("[$tooMany]")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("50"))

        val exactlyMax = (1..50).joinToString(",") { """{"action":"back"}""" }
        assertTrue(AgentActionParser.parseAll("[$exactlyMax]").isSuccess)
    }

    @Test
    fun `oversized input is rejected`() {
        val payload = """{"action":"back","pad":"""" + "a".repeat(64_000) + """}"""
        assertTrue(payload.length > 64_000)
        val result = AgentActionParser.parse(payload)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("64000"))

        val arrayPayload = """[{"action":"back","pad":"""" + "a".repeat(64_000) + """}]"""
        val arrayResult = AgentActionParser.parseAll(arrayPayload)
        assertTrue(arrayResult.isFailure)
        assertTrue(arrayResult.exceptionOrNull()!!.message!!.contains("64000"))
    }

    @Test
    fun `invalid package name is rejected`() {
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":"com;rm"}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":"com.app extra"}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":"com.app-hyphen"}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":""}""").isFailure)
        val longPackage = "a".repeat(257)
        assertTrue(
            AgentActionParser.parse("""{"action":"open_app","packageName":"$longPackage"}""").isFailure
        )
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":"com.whatsapp"}""").isSuccess)
        assertTrue(AgentActionParser.parse("""{"action":"open_app","packageName":"com.app_1.0"}""").isSuccess)
    }

    @Test
    fun `oversized string fields are rejected`() {
        val hugeReason = "r".repeat(513)
        assertTrue(
            AgentActionParser.parse("""{"action":"back","reason":"$hugeReason"}""").isFailure
        )
        val hugeText = "t".repeat(4_097)
        assertTrue(
            AgentActionParser.parse(
                """{"action":"type_text","selector":{"text":"x"},"text":"$hugeText"}"""
            ).isFailure
        )
        val hugeMessage = "m".repeat(4_097)
        assertTrue(
            AgentActionParser.parse("""{"action":"done","message":"$hugeMessage"}""").isFailure
        )
        val hugeSelectorField = "s".repeat(513)
        assertTrue(
            AgentActionParser.parse(
                """{"action":"click","selector":{"text":"$hugeSelectorField"}}"""
            ).isFailure
        )
    }
}