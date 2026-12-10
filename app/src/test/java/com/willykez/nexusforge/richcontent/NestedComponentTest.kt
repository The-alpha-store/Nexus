package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NestedComponentTest {
    private val networkPanelFromScreenshot = """
    {"type":"steps","title":"Interactive Network Configuration Panel","steps":[
      {"title":"1. Power & Connectivity","body":"Use the Wi-Fi switch.\n```ui\n{\"type\":\"switch\",\"label\":\"Wi-Fi\",\"default\":true}\n```\n```ui\n{\"type\":\"button\",\"label\":\"Disconnect\",\"action\":\"toggle\",\"labelOn\":\"Disconnect\",\"labelOff\":\"Connect\"}\n```"},
      {"title":"2. Bandwidth","body":"```ui\n{\"type\":\"slider\",\"label\":\"Bandwidth\",\"min\":0,\"max\":100,\"unit\":\"Mbps\"}\n```"}
    ]}"""

    @Test fun controlsInsideAStepBodyBecomeRealChildren() {
        val steps = ok(networkPanelFromScreenshot)
        assertEquals("steps", steps.type)
        assertEquals(2, steps.children.size)
        val first = steps.children[0]
        assertEquals(listOf("text", "switch", "button"), first.children.map { it.type })
        assertEquals("Use the Wi-Fi switch.", first.children[0].str("markdown"))
    }

    @Test fun nestedInputsAreFoundAtAnyDepth() {
        val steps = ok(networkPanelFromScreenshot)
        assertEquals(listOf("switch", "slider"), ComponentDispatcher.inputsIn(steps).map { it.type })
    }

    @Test fun formStudentRegistrationWithRadioInsideAStep() {
        val form = ok("""{"type":"form","title":"Student Registration","steps":[
          {"title":"Personal","children":[{"type":"textinput","id":"name","label":"Full name","required":true},{"type":"radio","id":"gender","label":"Gender","options":["Female","Male","Other"]}]},
          {"title":"Study","children":[{"type":"dropdown","id":"prog","label":"Programme","options":["BSc","Diploma"]}]}]}""")
        assertEquals(listOf("name", "gender", "prog"), ComponentDispatcher.inputsIn(form).map { it.id })
        assertEquals(2, form.children.count { it.type == "step" })
    }

    @Test fun legacyStepsWithoutAnyNestedComponentStillWork() {
        val s = ok("""{"type":"steps","steps":[{"title":"One","body":"text"},{"title":"Two","body":"more"}]}""")
        assertEquals(2, s.children.size)
        assertEquals("text", s.children[0].str("body"))
    }

    @Test fun duplicateExplicitIdsGetUniqueSuffixes() {
        val g = ok("""{"type":"group","children":[{"type":"switch","id":"a","label":"1"},{"type":"switch","id":"a","label":"2"}]}""")
        val ids = g.children.map { it.id }
        assertEquals(2, ids.toSet().size)
    }

    @Test fun identicalControlsGetDistinctGeneratedIds() {
        val g = ok("""{"type":"group","children":[{"type":"switch","label":"Same"},{"type":"switch","label":"Same"}]}""")
        assertTrue(g.children[0].id != g.children[1].id)
    }

    @Test fun generatedIdsAreDeterministic() {
        val json = """{"type":"group","children":[{"type":"switch","label":"a"},{"type":"slider","max":10}]}"""
        assertEquals(ok(json).walk().map { it.id }.toList(), ok(json).walk().map { it.id }.toList())
    }

    @Test fun aBrokenChildBecomesAPlaceholderAndSiblingsSurvive() {
        val g = ok("""{"type":"group","children":[{"type":"switch","label":"ok"},{"type":"hologram"},{"type":"slider","min":5,"max":1}]}""")
        assertEquals(listOf("switch", "invalid", "invalid"), g.children.map { it.type })
    }

    @Test fun stepOutsideStepsOrFormIsRejected() {
        val g = ok("""{"type":"group","children":[{"type":"step","title":"x"}]}""")
        assertEquals("invalid", g.children[0].type)
    }

    @Test fun nestingDepthIsBounded() {
        var json = """{"type":"switch","label":"deep"}"""
        repeat(10) { json = """{"type":"group","children":[$json]}""" }
        val r = RichContentParser.parsePayload(json, false)
        val c = (r as RcParse.Ok).component
        assertTrue(c.walk().any { it.type == "invalid" })
        assertTrue(c.walk().none { it.type == "switch" })
    }

    @Test fun componentCountIsCapped() {
        val kids = (1..300).joinToString(",") { """{"type":"switch","label":"s$it"}""" }
        val c = ok("""{"type":"group","children":[$kids]}""")
        assertTrue(c.walk().count() <= ComponentValidator.MAX_NODES + 1)
    }

    @Test fun nonContainersIgnoreChildren() {
        val c = ok("""{"type":"switch","label":"x","children":[{"type":"switch","label":"y"}]}""")
        assertTrue(c.children.isEmpty())
    }

    @Test fun expandableMayHoldControls() {
        val e = ok("{\"type\":\"expandable\",\"title\":\"Advanced\",\"body\":\"text\\n```ui\\n{\\\"type\\\":\\\"checkbox\\\",\\\"label\\\":\\\"TCP\\\"}\\n```\"}")
        assertEquals(listOf("text", "checkbox"), e.children.map { it.type })
    }
}
