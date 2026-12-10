package com.willykez.nexusforge

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.willykez.nexusforge.ui.markdown.MarkdownText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Markdown features that used to fail in the visual tests: underline, LaTeX, tables, long tables. */
class MarkdownRenderingUiTest {
    @get:Rule val rule = createComposeRule()

    private fun show(md: String) = rule.setContent { MaterialTheme { Column { MarkdownText(md, messageId = "m1") } } }

    @Test fun underlineTagsAreNeverShownAsText() {
        show("some <u>underlined elements</u> here")
        assertTrue(rule.onAllNodesWithText("<u>", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("underlined elements", substring = true).assertIsDisplayed()
    }

    @Test fun dollarMathIsNotShownWithDollarSigns() {
        show("Represented as \$A \\cdot B\$ here")
        assertTrue(rule.onAllNodesWithText("\$A", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun displayMathGetsItsOwnBlock() {
        show("\$\$x = \\frac{a}{b}\$\$")
        rule.onNodeWithTag("math-block").assertIsDisplayed()
    }

    @Test fun centeredSeparatorTableRendersAsATable() {
        show("| A | B |\n| :-: | :-: |\n| 1 | 2 |")
        assertTrue(rule.onAllNodesWithText("|", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("A").assertIsDisplayed()
    }

    @Test fun wideTableDoesNotThrowOnNarrowContent() {
        val cols = (1..12).joinToString(" | ") { "Column $it" }
        show("| $cols |\n|${"---|".repeat(12)}\n| ${(1..12).joinToString(" | ") { "value $it" }} |")
        rule.onNodeWithText("Column 1").assertIsDisplayed()
    }
}
