package com.willykez.nexusforge

import com.willykez.nexusforge.data.ChatExport
import com.willykez.nexusforge.data.ChatMessage
import com.willykez.nexusforge.data.DiffStat
import com.willykez.nexusforge.data.ToolChip
import com.willykez.nexusforge.data.ToolStatus
import com.willykez.nexusforge.data.UiChatMessage
import com.willykez.nexusforge.data.FunctionCall
import com.willykez.nexusforge.data.GeminiCompat
import com.willykez.nexusforge.data.ModelDiscovery
import com.willykez.nexusforge.data.PartialJson
import com.willykez.nexusforge.data.ProviderCompat
import com.willykez.nexusforge.data.ThinkFilter
import com.willykez.nexusforge.data.ToolCall
import com.willykez.nexusforge.data.organizer.DumpParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM checks of the logic the app's reliability depends on. Run with ./gradlew testDebugUnitTest. */
class CoreLogicTest {

    @Test fun partialJson_decodesWhatHasStreamedSoFar() {
        val partial = "{\"path\":\"A.kt\",\"content\":\"fun main() {\\n  prin"
        assertEquals("A.kt", PartialJson.string(partial, "path"))
        assertEquals("fun main() {\n  prin", PartialJson.string(partial, "content"))
        assertNull(PartialJson.string("{\"path\":\"A.kt\"", "content"))
    }

    @Test fun thinkFilter_splitsReasoningAcrossChunks() {
        val f = ThinkFilter()
        var visible = ""; var thought = ""
        for (t in listOf("Hel", "lo <th", "ink>plan a", "nd b</thi", "nk> world <", "b>x</b>", "!")) {
            val o = f.feed(t); visible += o.visible; thought += o.thought
        }
        assertEquals("Hello  world <b>x</b>!", visible)
        assertEquals("plan and b", thought)
    }

    @Test fun repair_givesEveryToolCallItsResult() {
        val call = ToolCall(id = "c1", function = FunctionCall("read_file", "{}"))
        val history = listOf(
            ChatMessage(role = "user", content = "hi"),
            ChatMessage(role = "assistant", content = null, toolCalls = listOf(call)),
            // interrupted: no tool result, then the next user message
            ChatMessage(role = "user", content = "continue"),
            ChatMessage(role = "tool", content = "orphan", toolCallId = "gone")
        )
        val fixed = ProviderCompat.repair(history)
        assertEquals(listOf("user", "assistant", "tool", "user"), fixed.map { it.role })
        assertEquals("c1", fixed[2].toolCallId)
    }

    @Test fun geminiModelIds_loseTheModelsPrefix() {
        assertEquals("gemini-3.5-flash-lite", GeminiCompat.normalizeModelId("models/gemini-3.5-flash-lite"))
        assertEquals("gpt-4o-mini", GeminiCompat.normalizeModelId(" gpt-4o-mini "))
    }

    @Test fun modelDiscovery_parsesOpenAiGeminiAndOpenRouterShapes() {
        val gemini = ModelDiscovery.parse("""{"data":[{"id":"models/gemini-3.5-flash-lite"},{"id":"models/text-embedding-004"}]}""")
        assertEquals(listOf("gemini-3.5-flash-lite"), gemini.map { it.id })
        val router = ModelDiscovery.parse("""{"data":[{"id":"a/b:free"},{"id":"c/d","pricing":{"prompt":"0.1","completion":"0.2"}}]}""")
        assertTrue(router.first { it.id == "a/b:free" }.isFree)
        assertFalse(router.first { it.id == "c/d" }.isFree)
    }

    @Test fun dumpParser_findsNamedFilesAndIgnoresProse() {
        val dump = "Here is the app.\n\n### app/Main.kt\n```kotlin\npackage x\nfun main() {}\n```\n**util/Strings.kt**\n```kotlin\nobject Strings\n```\n"
        val files = DumpParser.parse(dump)
        assertEquals(listOf("app/Main.kt", "util/Strings.kt"), files.map { it.path })
    }

    @Test fun dumpParser_readsFenceTitlesAndSeparators() {
        val a = DumpParser.parse("```python title=\"tools/run.py\"\nprint(1)\n```")
        assertEquals("tools/run.py", a.single().path)
        val b = DumpParser.parse("=== index.html ===\n<html><body>hi</body></html>\n=== css/styles.css ===\nbody { color: red; }\n")
        assertEquals(listOf("index.html", "css/styles.css"), b.map { it.path })
    }

    @Test fun diffStat_countsAddedAndRemovedLines() {
        assertEquals("+2 −1", DiffStat.summarize("a\nb\nc", "a\nx\nc\nd"))
        assertEquals("+2", DiffStat.summarize(null, "a\nb"))
        assertEquals("no changes", DiffStat.summarize("a\nb", "a\nb\n"))
    }

    @Test fun trimContext_shrinksOldBulkButKeepsStructureAndTail() {
        val big = "x".repeat(60_000)
        val msgs = ArrayList<ChatMessage>()
        msgs += ChatMessage(role = "system", content = "sys")
        msgs += ChatMessage(role = "user", content = "go")
        for (i in 0 until 6) {
            val id = "c$i"
            msgs += ChatMessage(role = "assistant", content = null, toolCalls = listOf(ToolCall(id = id, function = FunctionCall("read_file", "{}"))))
            msgs += ChatMessage(role = "tool", content = big, toolCallId = id, name = "read_file")
        }
        val out = ProviderCompat.trimContext(msgs)
        assertEquals(msgs.map { it.role }, out.map { it.role })        // same shape, so pairing stays valid
        assertTrue(out[3].content!!.startsWith("[Earlier output trimmed"))   // oldest read shrunk
        assertEquals(big, out.last().content)                          // newest read untouched
        assertEquals("sys", out.first().content)
    }

    @Test fun chatExport_includesPromptsAndWrittenCode() {
        val md = ChatExport.toMarkdown(
            listOf(
                UiChatMessage(role = "user", text = "Make a hello file"),
                UiChatMessage(role = "assistant", text = "Done.", toolChips = listOf(
                    ToolChip(toolName = "write_file", path = "src/Hello.kt", status = ToolStatus.DONE, content = "fun hi() {}", isNewFile = true, detail = "+1")
                ))
            ),
            "Demo"
        )
        assertTrue(md.startsWith("# Make a hello file"))
        assertTrue(md.contains("`src/Hello.kt` — created (+1)"))
        assertTrue(md.contains("```kt\nfun hi() {}\n```"))
    }
}
