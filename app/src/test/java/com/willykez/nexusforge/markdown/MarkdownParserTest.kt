package com.willykez.nexusforge.markdown

import com.willykez.nexusforge.ui.markdown.Align
import com.willykez.nexusforge.ui.markdown.Inline
import com.willykez.nexusforge.ui.markdown.InlineParser
import com.willykez.nexusforge.ui.markdown.MdNode
import com.willykez.nexusforge.ui.markdown.MdParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    private fun blocks(s: String) = MdParser.parseBlocks(s)
    private fun inline(s: String) = InlineParser.parse(s)

    @Test fun headingsOneToFour() {
        val b = blocks("# A\n## B\n### C\n#### D")
        assertEquals(listOf(1, 2, 3, 4), b.map { (it as MdNode.Heading).level })
        assertEquals("D", (b[3] as MdNode.Heading).text)
    }

    @Test fun underlineHtmlTagBecomesFormattingNotText() {
        val n = inline("some <u>underlined elements</u> here")
        assertTrue(n.any { it is Inline.Underline })
        assertTrue(n.none { it is Inline.Text && it.s.contains("<u>") })
    }

    @Test fun boldItalicStrikeCodeNest() {
        val n = inline("**bold with `code`** and *it* and ~~gone~~")
        val bold = n.filterIsInstance<Inline.Bold>().single()
        assertTrue(bold.c.any { it is Inline.Code })
        assertTrue(n.any { it is Inline.Italic })
        assertTrue(n.any { it is Inline.Strike })
    }

    @Test fun italicDoesNotEatSnakeCaseOrMath() {
        val n = inline("use my_var_name and 2 * 3 * 4")
        assertTrue(n.all { it is Inline.Text })
    }

    @Test fun italicAroundBold() {
        val n = inline("*a **b** c*")
        val it = n.single() as Inline.Italic
        assertTrue(it.c.any { x -> x is Inline.Bold })
    }

    @Test fun subscriptAndSuperscriptHtml() {
        val n = inline("H<sub>2</sub>O and x<sup>2</sup>")
        assertTrue(n.any { it is Inline.Sub })
        assertTrue(n.any { it is Inline.Sup })
    }

    @Test fun linksAndBareUrls() {
        val n = inline("see [docs](https://example.com/a) or https://example.org/x.")
        val links = n.filterIsInstance<Inline.Link>()
        assertEquals(listOf("https://example.com/a", "https://example.org/x"), links.map { it.url })
    }

    @Test fun inlineImageSyntaxIsNotALinkWithABang() {
        val n = inline("![CPU](https://x.test/cpu.png)")
        assertEquals(Inline.Image("CPU", "https://x.test/cpu.png"), n.single())
    }

    @Test fun orderedAndNestedLists() {
        val b = blocks("- Core\n  - Net\n  - Db\n- UI\n1. One\n2. Two\n   1. Sub")
        val items = b.filterIsInstance<MdNode.ListItem>()
        assertEquals(listOf(0, 2, 2, 0, 0, 0, 3), items.map { it.indent })
        assertEquals("1", items[4].number)
        assertNull(items[0].number)
    }

    @Test fun taskLists() {
        val items = blocks("- [x] done\n- [ ] todo").filterIsInstance<MdNode.ListItem>()
        assertEquals(listOf(true, false), items.map { it.task })
        assertEquals("done", items[0].text)
    }

    @Test fun consecutiveQuoteLinesStayOneQuote() {
        val q = blocks("> first\n> second\n\n> other").filterIsInstance<MdNode.Quote>()
        assertEquals(2, q.size)
        assertEquals(listOf("first", "second"), q[0].lines)
    }

    @Test fun horizontalRule() {
        assertTrue(blocks("---")[0] is MdNode.Rule)
        assertTrue(blocks("***")[0] is MdNode.Rule)
    }

    @Test fun singleImageAndGallery() {
        val one = blocks("![A](https://x.test/a.png)")[0] as MdNode.Images
        assertEquals(1, one.images.size)
        val gal = blocks("![A](https://x.test/a.png)\n![B](https://x.test/b.png \"cap\")\n![C](https://x.test/c.png)")[0] as MdNode.Images
        assertEquals(listOf("A", "B", "C"), gal.images.map { it.alt })
        assertEquals("cap", gal.images[1].title)
    }

    @Test fun imageInTheMiddleOfAParagraphIsSplit() {
        val b = blocks("before ![A](https://x.test/a.png) after")
        assertTrue(b[0] is MdNode.Paragraph && b[1] is MdNode.Images && b[2] is MdNode.Paragraph)
    }

    @Test fun displayMathSingleAndMultiLine() {
        val b = blocks("$\$A \\cdot B = 1$\$\n\n$\$\nx^2\n+ y\n$\$")
        assertEquals("A \\cdot B = 1", (b[0] as MdNode.Math).tex)
        assertEquals("x^2\n+ y", (b[1] as MdNode.Math).tex)
    }

    @Test fun displayMathWithClosingFenceOnNextLine() {
        val b = blocks("$\$D = \\frac{a}{b}\n$\$")
        assertEquals("D = \\frac{a}{b}", (b.single() as MdNode.Math).tex)
    }

    @Test fun unclosedDisplayMathWhileStreamingFallsBackToText() {
        val b = blocks("$\$x^2 + ")
        assertTrue(b.single() is MdNode.Paragraph)
    }
}

class TableParserTest {
    private fun table(s: String) = MdParser.parseBlocks(s).filterIsInstance<MdNode.Table>().single()

    @Test fun basicTable() {
        val t = table("| Module | Maintainer | Status | Coverage |\n|---|---|---|---|\n| auth | Alice | ok | 91% |\n| db | Bob | ok | 80% |")
        assertEquals(4, t.header.size)
        assertEquals(2, t.rows.size)
        assertEquals("91%", t.rows[0][3])
    }

    @Test fun singleDashCenteredSeparatorIsATable() {
        // `:-:` is valid GFM; the old regex needed two dashes and printed the pipes as text
        val t = table("| \$A\$ | \$B\$ | AND |\n| :-: | :-: | :-: |\n| \$0\$ | \$0\$ | \$0\$ |")
        assertEquals(listOf(Align.CENTER, Align.CENTER, Align.CENTER), t.align)
        assertEquals("\$0\$", t.rows[0][0])
    }

    @Test fun alignmentMarkers() {
        val t = table("| a | b | c |\n|:--|:-:|--:|\n| 1 | 2 | 3 |")
        assertEquals(listOf(Align.LEFT, Align.CENTER, Align.RIGHT), t.align)
    }

    @Test fun shortRowsArePaddedLongRowsTrimmed() {
        val t = table("| a | b |\n|---|---|\n| 1 |\n| 1 | 2 | 3 |")
        assertEquals(listOf("1", ""), t.rows[0])
        assertEquals(listOf("1", "2"), t.rows[1])
    }

    @Test fun pipesInsideCodeAndEscapedPipesStayInTheCell() {
        val t = table("| expr | note |\n|---|---|\n| `a | b` | x \\| y |")
        assertEquals("`a | b`", t.rows[0][0])
        assertEquals("x | y", t.rows[0][1])
    }

    @Test fun tableWithoutOuterPipes() {
        val t = table("a | b\n--- | ---\n1 | 2")
        assertEquals(listOf("a", "b"), t.header)
    }

    @Test fun truthTableWithLatexCellsAfterAHeading() {
        val md = "### 3. Truth Table\n| \$A\$ | \$B\$ | OR (\$A + B\$) |\n|:-:|:-:|:-:|\n| \$0\$ | \$1\$ | \$1\$ |"
        val b = MdParser.parseBlocks(md)
        assertTrue(b[0] is MdNode.Heading)
        assertTrue(b[1] is MdNode.Table)
    }

    @Test fun aLoneRuleAfterAPipeLineIsNotMistakenForATable() {
        val b = MdParser.parseBlocks("use a | b\n\ntext\n---")
        assertTrue(b.none { it is MdNode.Table })
    }
}

class LatexDetectionTest {
    private fun math(s: String) = InlineParser.parse(s).filterIsInstance<Inline.Math>()

    @Test fun inlineMathIsDetected() {
        assertEquals(listOf("A \\cdot B"), math("Represented as \$A \\cdot B\$ here").map { it.tex })
    }

    @Test fun currencyIsNotMath() {
        assertTrue(math("It costs \$5 and the other costs \$10.").isEmpty())
        assertTrue(math("between \$10-\$20 each").isEmpty())
    }

    @Test fun parenthesisForm() {
        assertEquals(listOf("x^2"), math("so \\(x^2\\) holds").map { it.tex })
    }

    @Test fun escapedDollarIsLiteral() {
        val n = InlineParser.parse("price \\\$5")
        assertTrue(n.none { it is Inline.Math })
    }

    @Test fun mathInsideTableCell() {
        assertEquals(1, math("\$\\bar{A}\$").size)
    }

    @Test fun codeSpansAreNeverMath() {
        assertTrue(math("`\$x\$` is a variable").isEmpty())
    }
}
