package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingPayloadTest {
    private val message = "Here is a panel:\n```ui\n{\"type\":\"slider\",\"id\":\"bw\",\"label\":\"Bandwidth\",\"min\":0,\"max\":100}\n```\nDone."

    @Test fun anOpenFenceIsStreamingAndNamesWhatIsComing() {
        val b = RichContentParser.splitBlocks("x\n```ui\n{\"type\":\"quiz\",\"questions\":[{\"question\":\"Which")
        val p = (b.last() as RcBlock.Component).parse
        assertEquals(RcParse.Streaming("quiz"), p)
    }

    @Test fun anOpenFenceWithNoJsonYetIsStreamingWithoutAHint() {
        val b = RichContentParser.splitBlocks("```ui\n")
        assertEquals(RcParse.Streaming(null), (b.single() as RcBlock.Component).parse)
    }

    @Test fun everyPrefixOfAMessageParsesWithoutThrowing() {
        for (n in 0..message.length) RichContentParser.splitBlocks(message.substring(0, n))
    }

    @Test fun noPrefixEverRendersAHalfBuiltComponent() {
        for (n in 0 until message.indexOf("```\nDone")) {
            val blocks = RichContentParser.splitBlocks(message.substring(0, n)).filterIsInstance<RcBlock.Component>()
            assertTrue("prefix $n produced a finished component", blocks.none { it.parse is RcParse.Ok })
        }
    }

    @Test fun theFinishedComponentKeepsTheKeyAndIdItHadWhileStreaming() {
        val during = RichContentParser.splitBlocks(message.substring(0, message.indexOf("```\nDone") - 5)).filterIsInstance<RcBlock.Component>().single()
        val after = RichContentParser.splitBlocks(message).filterIsInstance<RcBlock.Component>().single()
        assertEquals(during.key, after.key)
        assertEquals("bw", (after.parse as RcParse.Ok).component.id)
    }

    @Test fun textArrivingAfterAComponentDoesNotChangeItsKey() {
        val a = RichContentParser.splitBlocks("```ui\n{\"type\":\"switch\",\"label\":\"x\"}\n```").filterIsInstance<RcBlock.Component>().single()
        val b = RichContentParser.splitBlocks("```ui\n{\"type\":\"switch\",\"label\":\"x\"}\n```\nmore and more prose").filterIsInstance<RcBlock.Component>().single()
        assertEquals(a.key, b.key)
        assertEquals((a.parse as RcParse.Ok).component.id, (b.parse as RcParse.Ok).component.id)
    }

    @Test fun aClosedFenceWithCutOffJsonIsInvalidNotStreaming() {
        val b = RichContentParser.splitBlocks("```ui\n{\"type\":\"switch\",\"label\":\"x\n```")
        assertTrue((b.single() as RcBlock.Component).parse is RcParse.Invalid)
    }

    @Test fun lenientJsonReportsIncompleteInput() {
        assertEquals(false, LenientJson.parse("{\"a\":[1,2").complete)
        assertEquals(false, LenientJson.parse("{\"a\":\"partial str").complete)
        assertEquals(false, LenientJson.parse("{\"a\":tr").complete)
        assertEquals(true, LenientJson.parse("{\"a\":[1,2]}").complete)
    }

    @Test fun lenientJsonKeepsWhatHasArrivedSoFar() {
        val v = LenientJson.parse("{\"type\":\"quiz\",\"title\":\"Net").value as Jv.Obj
        assertEquals("quiz", v.str("type"))
        assertEquals("Net", v.str("title"))
    }

    @Test fun garbageIsAnErrorNotACrash() {
        assertTrue(LenientJson.parse("}{").error != null)
        assertNull(LenientJson.parse("}{").value)
        assertTrue(LenientJson.parse("{\"a\":1} trailing").error != null)
    }

    @Test fun veryDeepJsonIsRejected() {
        assertTrue(LenientJson.parse("[".repeat(500)).error != null)
    }

    @Test fun multipleComponentsInOneMessageAllParse() {
        val md = (1..4).joinToString("\ntext\n") { "```ui\n{\"type\":\"switch\",\"label\":\"s$it\"}\n```" }
        val blocks = RichContentParser.splitBlocks(md).filterIsInstance<RcBlock.Component>()
        assertEquals(listOf("c0", "c1", "c2", "c3"), blocks.map { it.key })
        assertTrue(blocks.all { it.parse is RcParse.Ok })
    }
}
