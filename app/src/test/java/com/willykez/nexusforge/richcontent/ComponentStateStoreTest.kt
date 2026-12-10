package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComponentStateStoreTest {
    private fun k(msg: String, fence: String, id: String, field: String = "value") = ComponentStateStore.key(msg, fence, id, field)

    @Test fun valuesSurviveWhateverTheUiDoes() {
        val store = ComponentStateStore()
        store.set(k("m1", "c0", "bw"), 42.0)
        // the composable leaves the LazyColumn and comes back: a new composable reads the same key
        assertEquals(42.0, store.get<Double>(k("m1", "c0", "bw")))
    }

    @Test fun stateSurvivesStreamingReparsesOfTheMessage() {
        val store = ComponentStateStore()
        val json = "```ui\n{\"type\":\"slider\",\"id\":\"bw\",\"min\":0,\"max\":100}\n```"
        val first = RichContentParser.splitBlocks(json).filterIsInstance<RcBlock.Component>().single()
        store.set(k("m1", first.key, (first.parse as RcParse.Ok).component.id), 75.0)
        // later tokens arrive: the text grows and is parsed again
        val later = RichContentParser.splitBlocks("$json\nand more tokens and more").filterIsInstance<RcBlock.Component>().single()
        assertEquals(75.0, store.get<Double>(k("m1", later.key, (later.parse as RcParse.Ok).component.id)))
    }

    @Test fun twoInstancesOfTheSameComponentDoNotShareState() {
        val store = ComponentStateStore()
        val blocks = RichContentParser.splitBlocks("```ui\n{\"type\":\"switch\",\"label\":\"X\"}\n```\n```ui\n{\"type\":\"switch\",\"label\":\"X\"}\n```").filterIsInstance<RcBlock.Component>()
        val keys = blocks.map { k("m1", it.key, (it.parse as RcParse.Ok).component.id) }
        store.set(keys[0], true)
        assertEquals(true, store.get<Boolean>(keys[0]))
        assertNull(store.get<Boolean>(keys[1]))
    }

    @Test fun sameComponentInTwoMessagesIsIndependent() {
        val store = ComponentStateStore()
        store.set(k("m1", "c0", "sw"), true)
        assertNull(store.get<Boolean>(k("m2", "c0", "sw")))
    }

    @Test fun snapshotCollectsAFencesValues() {
        val store = ComponentStateStore()
        store.set(k("m1", "c0", "a"), "x"); store.set(k("m1", "c0", "b"), 2.0); store.set(k("m1", "c1", "a"), "other")
        assertEquals(mapOf("a/value" to "x", "b/value" to 2.0), store.snapshot(ComponentStateStore.scopePrefix("m1", "c0")))
    }

    @Test fun clearMessageRemovesOnlyThatMessage() {
        val store = ComponentStateStore()
        store.set(k("m1", "c0", "a"), 1); store.set(k("m2", "c0", "a"), 2)
        store.clearMessage("m1")
        assertFalse(store.contains(k("m1", "c0", "a")))
        assertTrue(store.contains(k("m2", "c0", "a")))
    }

    @Test fun listenersAndVersionSeeChangesButNotNoOps() {
        val store = ComponentStateStore()
        val seen = ArrayList<String>()
        store.addListener { seen += it }
        store.set("k", 1); store.set("k", 1); store.set("k", 2)
        assertEquals(listOf("k", "k"), seen)
        assertEquals(2L, store.version)
    }

    @Test fun settingNullRemoves() {
        val store = ComponentStateStore()
        store.set("k", "v"); store.set("k", null)
        assertFalse(store.contains("k"))
    }

    @Test fun quizStateRoundTripsThroughThePrimitiveStore() {
        val store = ComponentStateStore()
        val s = QuizState(current = 3, answers = mapOf(0 to 1, 3 to 2), submitted = true)
        store.set("q", QuizEngine.encode(s))
        assertEquals(s, QuizEngine.decode(store.get<String>("q")))
    }
}
