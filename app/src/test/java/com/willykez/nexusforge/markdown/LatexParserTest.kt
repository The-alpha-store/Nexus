package com.willykez.nexusforge.markdown

import com.willykez.nexusforge.ui.markdown.Latex
import com.willykez.nexusforge.ui.markdown.ScriptPos
import com.willykez.nexusforge.ui.markdown.Tex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexParserTest {
    @Test fun fractionParsesToFracNode() {
        val t = Latex.parse("\\frac{a+b}{c}")
        assertTrue(t is Tex.Frac)
    }

    @Test fun superscriptAndSubscriptCombine() {
        val t = Latex.parse("x_i^2") as Tex.Script
        assertTrue(t.sub != null && t.sup != null)
    }

    @Test fun inlineFlattenRaisesAndLowersScripts() {
        val spans = Latex.flatten(Latex.parse("x_1^2"))
        assertEquals(listOf(ScriptPos.NORMAL, ScriptPos.SUB, ScriptPos.SUP), spans.map { it.pos })
    }

    @Test fun greekAndOperators() {
        assertEquals("α·β≤γ", Latex.toPlain("\\alpha \\cdot \\beta \\leq \\gamma").replace("\u2009", ""))
    }

    @Test fun overlineAddsCombiningBar() {
        val plain = Latex.toPlain("\\overline{A}")
        assertEquals("A\u0305", plain)
        assertEquals("A\u0305", Latex.toPlain("\\bar{A}"))
    }

    @Test fun textKeepsItsSpaces() {
        assertEquals("only when both A", Latex.toPlain("\\text{only when both }A").replace("\u2009", ""))
    }

    @Test fun bigOperatorWithLimits() {
        val t = Latex.parse("\\sum_{i=1}^{N} x_i") as Tex.Row
        val s = t.items[0] as Tex.Script
        assertTrue(s.limits)
        assertTrue(s.sub != null && s.sup != null)
    }

    @Test fun sqrtAndNestedFrac() {
        val t = Latex.parse("\\sqrt{\\frac{1}{2}}")
        assertTrue(t is Tex.Sqrt && t.content is Tex.Frac)
    }

    @Test fun unknownCommandIsKeptVisibleNotDropped() {
        assertEquals("\\foo", Latex.toPlain("\\foo"))
    }

    @Test fun braceMismatchDoesNotThrow() {
        Latex.parse("\\frac{a}{")
        Latex.parse("}}x{{")
        Latex.parse("\\")
    }

    @Test fun shannonHartleyFromTheScreenshot() {
        val tex = "C = B \\log_2 \\left(1 + \\frac{S}{N}\\right)"
        val plain = Latex.toPlain(tex)
        assertTrue(plain.contains("log") && plain.contains("S⁄N"))
    }
}
