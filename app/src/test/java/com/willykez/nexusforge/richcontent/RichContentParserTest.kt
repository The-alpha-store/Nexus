package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun ok(json: String): RcComponent {
    val p = RichContentParser.parsePayload(json, open = false)
    assertTrue("expected Ok but was $p", p is RcParse.Ok)
    return (p as RcParse.Ok).component
}

internal fun invalid(json: String): RcParse.Invalid {
    val p = RichContentParser.parsePayload(json, open = false)
    assertTrue("expected Invalid but was $p", p is RcParse.Invalid)
    return p as RcParse.Invalid
}

class RichContentParserTest {
    @Test fun uiFenceBecomesAComponentBlock() {
        val b = RichContentParser.splitBlocks("Intro\n```ui\n{\"type\":\"switch\",\"label\":\"Wi-Fi\",\"default\":true}\n```\nOutro")
        assertEquals(3, b.size)
        val c = (b[1] as RcBlock.Component)
        assertEquals("c0", c.key)
        val comp = (c.parse as RcParse.Ok).component
        assertEquals("switch", comp.type)
        assertEquals(RcSchema.VERSION, comp.version)
        assertTrue(comp.bool("default"))
    }

    @Test fun jsonFenceIsOrdinaryCodeNeverAComponent() {
        val b = RichContentParser.splitBlocks("```json\n{\"type\":\"switch\",\"label\":\"x\"}\n```")
        assertTrue(b.single() is RcBlock.Code)
    }

    @Test fun otherFenceLanguagesAreCode() {
        val b = RichContentParser.splitBlocks("```kotlin\nval x = 1\n```")
        assertEquals("kotlin", (b.single() as RcBlock.Code).language)
    }

    @Test fun componentKeysFollowFenceOrderAndIgnoreProse() {
        val md = "a\n```ui\n{\"type\":\"switch\",\"label\":\"A\"}\n```\nmiddle text\n```ui\n{\"type\":\"switch\",\"label\":\"A\"}\n```"
        val keys = RichContentParser.splitBlocks(md).filterIsInstance<RcBlock.Component>().map { it.key }
        assertEquals(listOf("c0", "c1"), keys)
    }

    @Test fun aLongerFenceCanWrapAShorterOne() {
        val b = RichContentParser.splitBlocks("````ui\n{\"type\":\"callout\",\"body\":\"```kotlin\\nx\\n```\"}\n````")
        assertTrue((b.single() as RcBlock.Component).parse is RcParse.Ok)
    }

    @Test fun explicitIdAndVersionAreKept() {
        val c = ok("""{"type":"slider","id":"bw","v":1,"min":0,"max":100,"default":40}""")
        assertEquals("bw", c.id)
        assertEquals(40.0, c.num("default"))
    }

    @Test fun propsWrapperIsAccepted() {
        val c = ok("""{"type":"switch","props":{"label":"Wi-Fi","default":true}}""")
        assertEquals("Wi-Fi", c.str("label"))
    }

    @Test fun typeAliasesResolveToOneSchema() {
        assertEquals("expandable", ok("""{"type":"details","title":"T","body":"b"}""").type)
        assertEquals("dropdown", ok("""{"type":"select","options":["a","b"]}""").type)
        assertEquals("form", ok("""{"type":"multistep_form","steps":[{"title":"s"}]}""").type)
        assertEquals("datepicker", ok("""{"type":"date_picker","label":"DOB"}""").type)
    }

    @Test fun arrayPayloadBecomesAGroup() {
        val c = ok("""[{"type":"switch","label":"a"},{"type":"switch","label":"b"}]""")
        assertEquals("group", c.type)
        assertEquals(2, c.children.size)
    }

    @Test fun unknownTypeIsInvalidWithAReason() {
        val r = invalid("""{"type":"hologram"}""")
        assertTrue(r.issues.first().message.contains("hologram"))
    }

    @Test fun malformedJsonIsInvalidAndKeepsTheRawText() {
        val r = invalid("""{"type":"switch","label":""")
        assertTrue(r.raw.contains("switch"))
    }

    @Test fun unsupportedVersionIsRejected() {
        invalid("""{"type":"switch","label":"x","version":7}""")
    }

    @Test fun trailingCommasAndRawNewlinesInStringsAreTolerated() {
        val c = ok("{\"type\":\"expandable\",\"title\":\"SFTP\",\"body\":\"### Definition\nline two\",}")
        assertTrue(c.str("body").contains("line two"))
    }

    @Test fun expandableWithMarkdownBodyAndEmoji() {
        val c = ok("""{"type":"expandable","title":"🛡️ SFTP (SSH File Transfer Protocol)","body":"### Definition\nA separate protocol"}""")
        assertEquals("expandable", c.type)
    }

    // ---- chart shapes -------------------------------------------------------------------------

    private fun chart(json: String) = ok(json).data as ChartModel

    @Test fun lineChartWithLabelsAndSeries() {
        val m = chart("""{"type":"chart","kind":"line","title":"Six months","labels":["Jan","Feb","Mar"],"series":[{"name":"Avg","values":[60,70,80]}]}""")
        assertEquals("line", m.kind)
        assertEquals(listOf("Jan", "Feb", "Mar"), m.datasets[0].labels)
    }

    @Test fun chartJsStyleDatasets() {
        val m = chart("""{"type":"chart","kind":"line","labels":["A","B"],"datasets":[{"label":"x","data":[1,2]},{"label":"y","data":[3,4]}]}""")
        assertEquals(1, m.datasets.size)
        assertEquals(listOf("x", "y"), m.datasets[0].series.map { it.name })
    }

    @Test fun pieFromLabelValueObjects() {
        val m = chart("""{"type":"chart","kind":"pie","data":[{"label":"Pass","value":82},{"label":"Fail","value":18}]}""")
        assertEquals(listOf("Pass", "Fail"), m.datasets[0].labels)
        assertEquals(listOf(82.0, 18.0), m.datasets[0].series[0].values)
    }

    @Test fun pieFromAMap() {
        val m = chart("""{"type":"pie_chart","data":{"Pass":82,"Fail":18}}""")
        assertEquals("pie", m.kind)
        assertEquals(2, m.datasets[0].labels.size)
    }

    @Test fun barFromValuesAndCategories() {
        val m = chart("""{"type":"bar","categories":["a","b"],"values":[1,2]}""".replace("\"bar\"", "\"chart\""))
        assertEquals(listOf(1.0, 2.0), m.datasets[0].series[0].values)
    }

    @Test fun switchableViewsForADatasetDropdown() {
        val m = chart("""{"type":"chart","kind":"bar","views":[{"name":"Midterm","labels":["A","B"],"series":[{"name":"s","values":[1,2]}]},{"name":"Final","labels":["A","B"],"series":[{"name":"s","values":[3,4]}]}]}""")
        assertEquals(listOf("Midterm", "Final"), m.datasets.map { it.name })
    }

    @Test fun chartWithoutNumbersIsInvalid() {
        invalid("""{"type":"chart","kind":"line","labels":["a"],"series":[{"name":"x","values":["many"]}]}""")
    }

    @Test fun missingLabelsAreNumbered() {
        val m = chart("""{"type":"chart","series":[{"values":[5,6,7]}]}""")
        assertEquals(listOf("1", "2", "3"), m.datasets[0].labels)
    }

    // ---- diagrams / media -------------------------------------------------------------------------

    @Test fun networkDiagramNodesKindsAndEdges() {
        val m = ok("""{"type":"network","nodes":[{"id":"r","label":"Router","kind":"router"},{"id":"s","label":"Switch","kind":"switch"}],"edges":[{"from":"r","to":"s","label":"uplink"},{"from":"r","to":"ghost"}]}""").data as DiagramModel
        assertEquals(listOf("router", "switch"), m.nodes.map { it.kind })
        assertEquals(1, m.edges.size)
    }

    @Test fun flowFromAPlainListOfSteps() {
        val m = ok("""{"type":"flow","steps":["Sender","Router","Receiver"]}""").data as DiagramModel
        assertEquals(2, m.edges.size)
    }

    @Test fun imageRequiresASafeHttpUrl() {
        ok("""{"type":"image","url":"https://x.test/a.png","alt":"A"}""")
        invalid("""{"type":"image","url":"javascript:alert(1)"}""")
        invalid("""{"type":"image","url":"file:///sdcard/a.png"}""")
    }

    @Test fun galleryDropsUnsafeImages() {
        val g = ok("""{"type":"gallery","images":[{"url":"https://x.test/a.png"},{"url":"data:text/html,x"},"https://x.test/b.png"]}""").data as GalleryModel
        assertEquals(2, g.images.size)
    }

    @Test fun openButtonNeedsASafeUrl() {
        invalid("""{"type":"button","label":"Go","action":"open","value":"intent://x"}""")
        ok("""{"type":"button","label":"Go","action":"open","value":"https://example.com"}""")
    }

    @Test fun oversizedTextIsCapped() {
        val c = ok("""{"type":"switch","label":"${"x".repeat(5000)}"}""")
        assertTrue(c.str("label").length <= 200)
    }

    @Test fun validatedDataIsNotExecutedAndUnknownPropsAreDropped() {
        val c = ok("""{"type":"switch","label":"a","onClick":"alert(1)","script":"x"}""")
        assertTrue(c.props.keys.none { it == "onClick" || it == "script" })
    }

    @Test fun parseResultNeverNull() {
        assertNotNull(RichContentParser.parsePayload("", false))
        assertNotNull(RichContentParser.parsePayload("not json", false))
        assertNotNull(RichContentParser.parsePayload("[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[", false))
    }
}
