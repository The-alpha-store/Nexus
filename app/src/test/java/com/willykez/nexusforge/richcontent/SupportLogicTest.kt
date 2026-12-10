package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportLogicTest {
    @Test fun layersFollowTheLongestPath() {
        val m = ok("""{"type":"network","nodes":[{"id":"r","label":"Router"},{"id":"s","label":"Switch"},{"id":"a","label":"A"},{"id":"b","label":"B"}],
          "edges":[{"from":"r","to":"s"},{"from":"s","to":"a"},{"from":"s","to":"b"},{"from":"r","to":"a"}]}""").data as DiagramModel
        val layers = DiagramLayout.layers(m).map { l -> l.map { it.id } }
        assertEquals(listOf(listOf("r"), listOf("s"), listOf("a", "b")), layers)
    }

    @Test fun cyclesDoNotHangOrDropNodes() {
        val m = ok("""{"type":"flow","nodes":["a","b","c"],"edges":[["a","b"],["b","c"],["c","a"]]}""").data as DiagramModel
        assertEquals(3, DiagramLayout.layers(m).sumOf { it.size })
    }

    @Test fun datesRoundTrip() {
        val ms = RcDates.toMillis("2005-03-14")!!
        assertEquals("2005-03-14", RcDates.toIso(ms))
        assertEquals(null, RcDates.toMillis("14/03/2005"))
    }

    @Test fun toggleButtonsAppearInSummariesWithTheirStateWords() {
        val panel = ok("""{"type":"group","children":[
          {"type":"switch","id":"wifi","label":"Wi-Fi"},
          {"type":"button","id":"wan","label":"Connect","action":"toggle","name":"WAN","stateOn":"Connected","stateOff":"Disconnected"},
          {"type":"slider","id":"bw","label":"Bandwidth","max":100,"unit":"Mbps"},
          {"type":"summary"}]}""")
        val values = mapOf<String, Any?>("wifi" to true, "wan" to true, "bw" to 60.0)
        val lines = ComponentDispatcher.summaryLines(listOf(panel)) { values[it.id] ?: ComponentDispatcher.defaultValue(it) }
        assertEquals(listOf("Wi-Fi" to "On", "WAN" to "Connected", "Bandwidth" to "60 Mbps"), lines)
    }

    @Test fun demuxChangeDescriptionNamesTheControl() {
        val t = Demux.describeChange("S1", true, true, true, false)
        assertTrue(t.startsWith("S1 changed to 1.") && t.contains("Y2"))
    }

    @Test fun blocksCarryTheirRawPayloadSoTheyCanFallBackToCode() {
        val b = RichContentParser.splitBlocks("```ui\n{\"type\":\"hologram\"}\n```").filterIsInstance<RcBlock.Component>().single()
        assertTrue(b.raw.contains("hologram"))
        assertTrue(b.parse is RcParse.Invalid)
    }
}
