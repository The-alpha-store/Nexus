package com.willykez.nexusforge

import com.willykez.nexusforge.data.core.Change
import com.willykez.nexusforge.data.core.Checkpoint
import com.willykez.nexusforge.data.core.DiffLine
import com.willykez.nexusforge.data.core.LineDiff
import com.willykez.nexusforge.data.core.Patcher
import com.willykez.nexusforge.data.core.ReasoningPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for the agent's editing, diffing, undo and provider-policy logic. */
class AgentCoreTest {

    // ---- Patcher ----
    @Test fun patch_exactUniqueMatch() {
        val r = Patcher.apply("a\nb\nc\n", "b", "B") as Patcher.Result.Ok
        assertEquals("a\nB\nc\n", r.text); assertFalse(r.fuzzy); assertEquals(2, r.line)
    }
    @Test fun patch_rejectsAmbiguousMatch() {
        val r = Patcher.apply("x\nx\n", "x", "y")
        assertTrue(r is Patcher.Result.Fail && r.message.contains("more than one"))
    }
    @Test fun patch_fuzzyIgnoresIndentationAndReindents() {
        val src = "fun f() {\n        val a = 1\n        val b = 2\n}\n"
        val r = Patcher.apply(src, "val a = 1\nval b = 2", "val a = 10\nval b = 20") as Patcher.Result.Ok
        assertTrue(r.fuzzy)
        assertEquals("fun f() {\n        val a = 10\n        val b = 20\n}\n", r.text)
    }
    @Test fun patch_preservesCrlf() {
        val r = Patcher.apply("a\r\nb\r\n", "b", "c") as Patcher.Result.Ok
        assertEquals("a\r\nc\r\n", r.text)
    }
    @Test fun patch_notFoundGivesHint() {
        val r = Patcher.apply("alpha beta\ngamma\n", "alpha delta", "x") as Patcher.Result.Fail
        assertTrue(r.message.contains("not found"))
        assertTrue(r.message.contains("line 1"))
    }
    @Test fun patch_emptySearchFails() { assertTrue(Patcher.apply("a", "", "b") is Patcher.Result.Fail) }

    // ---- LineDiff ----
    @Test fun diff_identicalIsEmpty() { assertTrue(LineDiff.diff("a\nb\n", "a\nb\n").isEmpty()) }
    @Test fun diff_marksAddAndDelete() {
        val d = LineDiff.diff("a\nb\nc\n", "a\nB\nc\nd\n")
        assertEquals(1, d.count { it.kind == DiffLine.Kind.DEL && it.text == "b" })
        assertEquals(1, d.count { it.kind == DiffLine.Kind.ADD && it.text == "B" })
        assertEquals(1, d.count { it.kind == DiffLine.Kind.ADD && it.text == "d" })
    }
    @Test fun diff_collapsesFarAwayContext() {
        val old = (1..40).joinToString("\n") { "l$it" }
        val new = old.replace("l20", "CHANGED")
        val d = LineDiff.diff(old, new, context = 2)
        assertEquals(2, d.count { it.kind == DiffLine.Kind.SKIP })
        assertTrue(d.size < 12)
    }
    @Test fun diff_stat() {
        assertEquals("+3", LineDiff.stat(null, "a\nb\nc"))
        assertEquals("+1 −1", LineDiff.stat("a\nb", "a\nc"))
        assertEquals("no changes", LineDiff.stat("a\n", "a"))
    }

    // ---- Checkpoint / undo ----
    private class MemFiles(val m: MutableMap<String, String>) : Checkpoint.Files {
        override suspend fun exists(path: String) = path in m
        override suspend fun write(path: String, content: String) { m[path] = content }
        override suspend fun delete(path: String) { m.remove(path) }
        override suspend fun move(from: String, to: String) { m[to] = m.remove(from)!! }
    }
    @Test fun undo_restoresEverythingNewestFirst() = runBlocking {
        val fs = mutableMapOf("a.kt" to "v1", "old.txt" to "gone")
        val cp = Checkpoint("t")
        cp.recordWrite("a.kt", "v1"); fs["a.kt"] = "v2"
        cp.recordWrite("a.kt", "v2"); fs["a.kt"] = "v3" // second write must not overwrite the true original
        cp.recordWrite("new.kt", null); fs["new.kt"] = "n"
        cp.recordDelete("old.txt", "gone"); fs.remove("old.txt")
        cp.recordMove("a.kt", "b.kt"); fs["b.kt"] = fs.remove("a.kt")!!
        assertEquals(3, cp.fileCount.coerceAtMost(3))
        val report = cp.undo(MemFiles(fs))
        assertEquals(0, report.failed.size)
        assertEquals(mapOf("a.kt" to "v1", "old.txt" to "gone"), fs)
    }
    @Test fun undo_reportsUnrestorableDelete() = runBlocking {
        val cp = Checkpoint("t"); cp.recordDelete("img.png", null)
        val r = cp.undo(MemFiles(mutableMapOf()))
        assertEquals(1, r.failed.size)
    }

    // ---- ReasoningPolicy ----
    private val gem = "https://generativelanguage.googleapis.com/v1beta/openai"
    @Test fun reasoning_geminiThinkingOnly() {
        assertNull(ReasoningPolicy.effort(gem, "gemini-4-hydrogen", "auto"))
        assertEquals("high", ReasoningPolicy.effort(gem, "models/gemini-3.5-flash", "high"))
        assertNull(ReasoningPolicy.effort(gem, "gemini-2.5-flash", "high"))
    }
    @Test fun reasoning_openAiReasoningModelsOnly() {
        assertNull(ReasoningPolicy.effort("https://api.openai.com/v1", "o3-mini", "auto"))
        assertNull(ReasoningPolicy.effort("https://api.openai.com/v1", "gpt-4o", "high"))
    }
    @Test fun reasoning_neverSentToOthers() {
        assertNull(ReasoningPolicy.effort("https://api.deepseek.com/v1", "deepseek-reasoner", "high"))
        assertNull(ReasoningPolicy.effort("http://10.0.2.2:11434/v1", "qwen3", "high"))
    }
}

class HeuristicsTest {
    @Test fun unfinishedWork_detected() {
        assertTrue(com.willykez.nexusforge.data.core.Heuristics.looksLikeUnfinishedWork("Now I'll update the key files:"))
        assertTrue(com.willykez.nexusforge.data.core.Heuristics.looksLikeUnfinishedWork("Let me create the model"))
    }
    @Test fun finishedWork_notFlagged() {
        val h = com.willykez.nexusforge.data.core.Heuristics
        assertFalse(h.looksLikeUnfinishedWork("I've updated the three files and everything builds."))
        assertFalse(h.looksLikeUnfinishedWork("Which approach do you prefer?"))
        assertFalse(h.looksLikeUnfinishedWork("Let me know if you want more."))
    }
    @Test fun argumentsComplete() {
        val h = com.willykez.nexusforge.data.core.Heuristics
        assertTrue(h.argumentsComplete(""))
        assertTrue(h.argumentsComplete("""{"path":"a","content":"x { y } \" z"}"""))
        assertFalse(h.argumentsComplete("""{"path":"a","content":"half"""))
        assertFalse(h.argumentsComplete("""{"a":[1,2}"""))
        assertFalse(h.argumentsComplete("""{"a":"b\"}"""))
    }
    @Test fun tokens() {
        val h = com.willykez.nexusforge.data.core.Heuristics
        assertEquals(3, h.approxTokens(10)); assertEquals("1.5k", h.humanTokens(1500)); assertEquals("900", h.humanTokens(900))
    }
}

class ErrorHintsTest {
    private val h = com.willykez.nexusforge.data.core.ErrorHints
    @Test fun signatureError() { assertTrue(h.friendly("Function call is missing a thought_signature in functionCall parts")!!.contains("signature")) }
    @Test fun authError() { assertTrue(h.friendly("Provider error 401: Unauthorized")!!.contains("API key")) }
    @Test fun rateLimit() { assertTrue(h.friendly("429 Too Many Requests: quota exceeded")!!.contains("Rate limit")) }
    @Test fun invalidArgument() { assertTrue(h.friendly("\"status\": \"INVALID_ARGUMENT\"")!!.contains("rejected")) }
    @Test fun unknownIsNull() { assertNull(h.friendly("something odd")); assertNull(h.friendly(null)) }
}

class PathNormTest {
    private val n = com.willykez.nexusforge.data.core.PathNorm
    @Test fun dotIsRoot() { assertEquals("", n.clean(".")); assertEquals("", n.clean("./")); assertEquals("", n.clean("")); assertEquals("", n.clean("  /  ")) }
    @Test fun leadingDotSlashAndSlash() { assertEquals("src/App.kt", n.clean("./src/App.kt")); assertEquals("src/App.kt", n.clean("/src/App.kt")) }
    @Test fun collapsesDotsAndDoubleSlashes() { assertEquals("a/b", n.clean("a//./b/")); assertEquals("a/b", n.clean("a\\b")) }
    @Test fun absoluteRootBecomesRelative() {
        assertEquals("src/x.kt", n.clean("/storage/emulated/0/Download/App/src/x.kt", "/storage/emulated/0/Download/App"))
        assertEquals("", n.clean("/storage/emulated/0/Download/App", "/storage/emulated/0/Download/App/"))
    }
    @Test fun parentTraversalIsPreservedForRejection() { assertEquals("../secret", n.clean("./../secret")); assertTrue(n.clean("a/../../b").contains("..")) }
}

class UiSpecTest {
    private val p = com.willykez.nexusforge.data.core.UiSpecParser
    @Test fun quizParses() {
        val q = p.parse("""{"type":"quiz","question":"How many?","options":["One","Two","Four"],"correct":2,"explanation":"Four."}""")
        assertTrue(q is com.willykez.nexusforge.data.core.UiSpec.Quiz && q.correct == 2 && q.options.size == 3)
    }
    @Test fun quizAcceptsCorrectAnswerAlias() { assertTrue(p.parse("""{"type":"quiz","question":"q","options":["a","b"],"correctAnswer":1}""") is com.willykez.nexusforge.data.core.UiSpec.Quiz) }
    @Test fun quizRejectsBadIndexAndFewOptions() {
        assertNull(p.parse("""{"type":"quiz","question":"q","options":["a","b"],"correct":5}"""))
        assertNull(p.parse("""{"type":"quiz","question":"q","options":["a"],"correct":0}"""))
    }
    @Test fun unknownTypeAndGarbageRejected() {
        assertNull(p.parse("""{"type":"script","code":"alert(1)"}"""))
        assertNull(p.parse("not json")); assertNull(p.parse("[1,2]")); assertNull(p.parse(""))
    }
    @Test fun choicesTrimAndLimit() {
        val c = p.parse("""{"type":"choices","options":["A"," B ","","C","D","E","F","G","H","I","J"]}""") as com.willykez.nexusforge.data.core.UiSpec.Choices
        assertEquals(8, c.options.size); assertEquals("B", c.options[1])
    }
    @Test fun chartFillsLabelsAndFiltersNonFinite() {
        val c = p.parse("""{"type":"chart","kind":"line","labels":["a"],"series":[{"name":"s","values":[1,2,3]}]}""") as com.willykez.nexusforge.data.core.UiSpec.Chart
        assertEquals(listOf("a", "2", "3"), c.labels); assertEquals("line", c.kind)
        assertNull(p.parse("""{"type":"chart","series":[{"values":[]}]}"""))
    }
    @Test fun chartUnknownKindDefaultsToBar() { assertEquals("bar", (p.parse("""{"type":"chart","kind":"3d","series":[{"values":[1]}]}""") as com.willykez.nexusforge.data.core.UiSpec.Chart).kind) }
    @Test fun flowDropsEdgesToUnknownNodes() {
        val f = p.parse("""{"type":"flow","nodes":[{"id":"a"},{"id":"b","label":"B"}],"edges":[{"from":"a","to":"b"},{"from":"a","to":"zzz"},{"from":"a","to":"a"}]}""") as com.willykez.nexusforge.data.core.UiSpec.Flow
        assertEquals(1, f.edges.size); assertEquals("a", f.nodes[0].label)
    }
    @Test fun flowLayersByLongestPathAndSurvivesCycles() {
        val n = listOf("a", "b", "c").map { com.willykez.nexusforge.data.core.UiSpec.Node(it, it) }
        val e = listOf(com.willykez.nexusforge.data.core.UiSpec.Edge("a", "b", ""), com.willykez.nexusforge.data.core.UiSpec.Edge("b", "c", ""), com.willykez.nexusforge.data.core.UiSpec.Edge("a", "c", ""))
        assertEquals(3, com.willykez.nexusforge.data.core.FlowLayout.layers(n, e).size)
        val cyc = e + com.willykez.nexusforge.data.core.UiSpec.Edge("c", "a", "")
        assertTrue(com.willykez.nexusforge.data.core.FlowLayout.layers(n, cyc).isNotEmpty())
    }
    @Test fun sliderValidation() {
        assertNull(p.parse("""{"type":"slider","min":5,"max":1}"""))
        val s = p.parse("""{"type":"slider","label":"x","min":0,"max":10,"default":99,"submit":"Send"}""") as com.willykez.nexusforge.data.core.UiSpec.Slider
        assertEquals(10.0, s.start); assertEquals("Send", s.submit)
    }
    @Test fun buttonOpenRequiresSafeUrl() {
        assertNull(p.parse("""{"type":"button","label":"Go","action":"open","value":"javascript:alert(1)"}"""))
        assertTrue(p.parse("""{"type":"button","label":"Go","action":"open","value":"https://example.com/x"}""") is com.willykez.nexusforge.data.core.UiSpec.Button)
    }
    @Test fun urlPolicy() {
        val u = com.willykez.nexusforge.data.core.UrlPolicy
        assertEquals("https://a.dev/x?y=1", u.safe(" https://a.dev/x?y=1 ")); assertEquals("mailto:a@b.c", u.safe("mailto:a@b.c"))
        assertNull(u.safe("javascript:alert(1)")); assertNull(u.safe("file:///etc/passwd")); assertNull(u.safe("https:///x")); assertNull(u.safe("https://a b.com")); assertNull(u.safe("intent://x"))
    }
    @Test fun pickAndToggleAndCallout() {
        assertNull(p.parse("""{"type":"radio","options":["only"]}"""))
        assertTrue(p.parse("""{"type":"dropdown","label":"L","options":["a","b"]}""") is com.willykez.nexusforge.data.core.UiSpec.Pick)
        assertNull(p.parse("""{"type":"switch"}"""))
        assertEquals("info", (p.parse("""{"type":"callout","tone":"weird","body":"hi"}""") as com.willykez.nexusforge.data.core.UiSpec.Callout).tone)
    }
}
