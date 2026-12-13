package com.willykez.nexusforge.markdown

import com.willykez.nexusforge.ui.markdown.Emoji
import com.willykez.nexusforge.ui.markdown.Inline
import com.willykez.nexusforge.ui.markdown.InlineParser
import com.willykez.nexusforge.ui.markdown.Latex
import com.willykez.nexusforge.ui.markdown.MdNode
import com.willykez.nexusforge.ui.markdown.MdParser
import com.willykez.nexusforge.ui.markdown.Tex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertAndDetailsTest {
    private fun blocks(s: String) = MdParser.parseBlocks(s)

    @Test fun githubAlertsBecomeAlertNodes() {
        val a = blocks("> [!WARNING]\n> Back up first.\n> Then continue.")[0] as MdNode.Alert
        assertEquals("warning", a.tone)
        assertEquals("Warning", a.title)
        assertEquals(listOf("Back up first.", "Then continue."), a.lines)
    }

    @Test fun alertKindsMapToTonesAndCustomTitles() {
        fun tone(k: String) = (blocks("> [!$k]\n> x")[0] as MdNode.Alert).tone
        assertEquals(listOf("info", "success", "info", "warning", "error"), listOf("NOTE", "TIP", "IMPORTANT", "WARNING", "CAUTION").map { tone(it) })
        assertEquals("Heads up", (blocks("> [!NOTE] Heads up\n> body")[0] as MdNode.Alert).title)
    }

    @Test fun anOrdinaryQuoteOrUnknownTagStaysAQuote() {
        assertTrue(blocks("> just a quote")[0] is MdNode.Quote)
        assertTrue(blocks("> [!BANANA]\n> x")[0] is MdNode.Quote)
    }

    @Test fun detailsWithSummaryAndMarkdownBody() {
        val d = blocks("<details>\n<summary>More info</summary>\n\nSome **bold** text\n- item\n</details>\nafter")
        val node = d[0] as MdNode.Details
        assertEquals("More info", node.summary)
        assertTrue(node.body.contains("**bold**") && node.body.contains("- item"))
        assertTrue(d[1] is MdNode.Paragraph)
    }

    @Test fun detailsOpenAttributeAndOneLineForm() {
        assertEquals(true, (blocks("<details open><summary>S</summary>b</details>")[0] as MdNode.Details).open)
        val one = blocks("<details><summary>S</summary>body</details>")[0] as MdNode.Details
        assertEquals("body", one.body)
    }

    @Test fun nestedDetailsKeepTheirInnerBlock() {
        val d = blocks("<details>\n<summary>Outer</summary>\n<details>\n<summary>Inner</summary>\ninner body\n</details>\nouter tail\n</details>")[0] as MdNode.Details
        assertEquals("Outer", d.summary)
        assertTrue(d.body.contains("<summary>Inner</summary>") && d.body.contains("outer tail"))
    }

    @Test fun anUnclosedDetailsWhileStreamingStillRenders() {
        val d = blocks("<details>\n<summary>Growing</summary>\npartial text")[0] as MdNode.Details
        assertEquals("Growing", d.summary)
        assertEquals("partial text", d.body)
    }
}

class RichInlineTest {
    private fun inline(s: String) = InlineParser.parse(s)

    @Test fun highlight() {
        val n = inline("this is ==important== stuff")
        assertTrue(n.any { it is Inline.Mark })
    }

    @Test fun pandocSubAndSuperscript() {
        val n = inline("H~2~O and E = mc^2^")
        assertTrue(n.any { it is Inline.Sub } && n.any { it is Inline.Sup })
    }

    @Test fun strayCaretsAndTildesAreLeftAlone() {
        assertTrue(inline("2^3 and 4^5 are powers").all { it is Inline.Text })
        assertTrue(inline("about ~5 minutes, maybe ~10 later").all { it is Inline.Text })
        assertTrue(inline("a ~~struck~~ word").any { it is Inline.Strike })
    }

    @Test fun emojiShortcodes() {
        assertEquals("Ship it 🚀 now", Emoji.expand("Ship it :rocket: now"))
        assertEquals("time 12:30:45 and :nope:", Emoji.expand("time 12:30:45 and :nope:"))
        val n = inline("done :white_check_mark:")
        assertEquals("done ✅", (n.single() as Inline.Text).s)
    }

    @Test fun shortcodesInsideCodeAreNotExpanded() {
        val n = inline("use `:rocket:` literally")
        assertTrue(n.filterIsInstance<Inline.Code>().single().s == ":rocket:")
    }
}

class MatrixLatexTest {
    @Test fun pmatrixParsesRowsAndColumns() {
        val m = Latex.parse("\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}") as Tex.Matrix
        assertEquals(2, m.rows.size)
        assertEquals(2, m.rows[0].size)
        assertEquals("(" to ")", m.left to m.right)
    }

    @Test fun casesHasOnlyALeftBrace() {
        val m = Latex.parse("f(x)=\\begin{cases} 1 & x>0 \\\\ 0 & x\\le 0 \\end{cases}") as Tex.Row
        val cases = m.items.last() as Tex.Matrix
        assertEquals("{" to "", cases.left to cases.right)
        assertEquals(2, cases.rows.size)
    }

    @Test fun matrixFlattensForInlineUse() {
        assertEquals("[1, 0; 0, 1]", Latex.toPlain("\\begin{bmatrix}1&0\\\\0&1\\end{bmatrix}").replace("\u2009", ""))
    }

    @Test fun binomialAndBlackboardBold() {
        assertTrue(Latex.parse("\\binom{n}{k}") is Tex.Matrix)
        assertEquals("ℝ", Latex.toPlain("\\mathbb{R}"))
    }

    @Test fun unknownEnvironmentsAndUnclosedOnesDoNotCrash() {
        Latex.parse("\\begin{tikzpicture} x \\end{tikzpicture}")
        Latex.parse("\\begin{pmatrix} 1 & 2")
        Latex.parse("\\end{pmatrix}")
    }
}
