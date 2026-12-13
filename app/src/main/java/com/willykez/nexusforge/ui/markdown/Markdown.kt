package com.willykez.nexusforge.ui.markdown

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.draw.rotate
import com.willykez.nexusforge.ui.richcontent.CalloutBox
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.willykez.nexusforge.richcontent.ImageItem
import com.willykez.nexusforge.richcontent.RcBlock
import com.willykez.nexusforge.richcontent.RichContentParser
import com.willykez.nexusforge.ui.richcontent.ImageList
import com.willykez.nexusforge.ui.richcontent.RichBlock
import androidx.compose.material3.LocalTextStyle
import com.willykez.nexusforge.data.core.UrlPolicy
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.Context
import android.content.Intent
import android.net.Uri

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.willykez.nexusforge.ui.components.CodeCard
import com.willykez.nexusforge.ui.components.displayLanguage
import com.willykez.nexusforge.ui.theme.MonoFamily

import kotlinx.coroutines.delay

/**
 * Lightweight Markdown renderer for AI/chat responses.
 *
 * Supported:
 * - # through #### headings
 * - **bold**
 * - *italic*
 * - ~~strikethrough~~
 * - `inline code`
 * - [links](url)
 * - unordered lists
 * - ordered lists
 * - blockquotes
 * - fenced code blocks
 * - streaming/incomplete code blocks
 *
 * This is intentionally dependency-free so it works with the existing Compose setup.
 */

/* -------------------------------------------------------------------------- */
/* Markdown model                                                             */
/* -------------------------------------------------------------------------- */

private sealed class MdBlock {

    data class Text(
        val content: String
    ) : MdBlock()

    data class Code(
        val language: String?,
        val code: String,
        val isOpen: Boolean
    ) : MdBlock()
}

/**
 * Text that opens [label](url) links when tapped. Only http, https and mailto are ever opened; anything else
 * (javascript:, file:, intent: …) is ignored. Text without links stays a plain, cheap Text.
 */
@Composable
private fun LinkText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null
) {
    val hasLinks = remember(text) { text.getStringAnnotations("URL", 0, text.length).isNotEmpty() }
    if (!hasLinks) {
        Text(text = text, modifier = modifier, style = style, fontWeight = fontWeight, fontStyle = fontStyle)
        return
    }
    val uriHandler = LocalUriHandler.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        modifier = modifier.pointerInput(text) {
            detectTapGestures { position ->
                val l = layout ?: return@detectTapGestures
                val offset = l.getOffsetForPosition(position)
                text.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { a ->
                    UrlPolicy.safe(a.item)?.let { url -> runCatching { uriHandler.openUri(url) } }
                }
            }
        },
        style = style,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        onTextLayout = { layout = it }
    )
}

/* -------------------------------------------------------------------------- */
/* Fence detection (user bubbles)                                             */
/* -------------------------------------------------------------------------- */

private val FENCE_LINE =
    Regex("^\\s*`{3,}\\s*([^\\s`]*)\\s*$")


/* -------------------------------------------------------------------------- */
/* Markdown block parser                                                      */
/* -------------------------------------------------------------------------- */

/**
 * Converts the raw AI response into text/code blocks.
 *
 * Important streaming behavior:
 * If an opening fence has arrived but the closing fence has not arrived yet,
 * the remaining content becomes an open Code block instead of leaking the
 * backticks into the normal text renderer.
 */
private fun splitMarkdownBlocks(raw: String): List<MdBlock> {
    if (raw.isEmpty()) return emptyList()

    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")

    val blocks = mutableListOf<MdBlock>()
    val textBuffer = StringBuilder()

    fun flushText() {
        if (textBuffer.isNotEmpty()) {
            blocks += MdBlock.Text(
                content = textBuffer.toString().trimEnd('\n')
            )
            textBuffer.clear()
        }
    }

    var index = 0

    while (index < lines.size) {
        val fenceMatch = FENCE_LINE.matchEntire(lines[index])

        if (fenceMatch == null) {
            textBuffer.append(lines[index])

            if (index < lines.lastIndex) {
                textBuffer.append('\n')
            }

            index++
            continue
        }

        /* Opening fence */
        flushText()

        val language = fenceMatch
            .groupValues
            .getOrNull(1)
            ?.trim()
            ?.ifBlank { null }

        val codeLines = mutableListOf<String>()

        var cursor = index + 1
        var closed = false

        while (cursor < lines.size) {
            if (FENCE_LINE.matches(lines[cursor])) {
                closed = true
                break
            }

            codeLines += lines[cursor]
            cursor++
        }

        blocks += MdBlock.Code(
            language = language,
            code = codeLines.joinToString("\n").trimEnd(),
            isOpen = !closed
        )

        index = if (closed) {
            cursor + 1
        } else {
            lines.size
        }
    }

    flushText()

    return blocks
}


/* -------------------------------------------------------------------------- */
/* Inline renderer (AST -> AnnotatedString)                                    */
/* -------------------------------------------------------------------------- */

/**
 * Pure builder: no MaterialTheme / remember() here. The text is parsed by [InlineParser] (a real scanner, not a
 * regex pile) so bold/italic/strike/underline/sub/sup/links/inline code/inline LaTeX nest correctly.
 */
private fun renderInline(
    line: String,
    codeBackground: Color,
    linkColor: Color = Color.Unspecified
): AnnotatedString = buildAnnotatedString { appendNodes(InlineParser.parse(line), codeBackground, linkColor) }

private fun AnnotatedString.Builder.appendNodes(nodes: List<Inline>, bg: Color, link: Color) {
    for (n in nodes) when (n) {
        is Inline.Text -> append(n.s)
        is Inline.Code -> withStyle(SpanStyle(fontFamily = MonoFamily, background = bg)) { append(" "); append(n.s); append(" ") }
        is Inline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendNodes(n.c, bg, link) }
        is Inline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendNodes(n.c, bg, link) }
        is Inline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendNodes(n.c, bg, link) }
        is Inline.Underline -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { appendNodes(n.c, bg, link) }
        is Inline.Sub -> withStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)) { appendNodes(n.c, bg, link) }
        is Inline.Sup -> withStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)) { appendNodes(n.c, bg, link) }
        is Inline.Mark -> withStyle(SpanStyle(background = Color(0x66FFD54F))) { appendNodes(n.c, bg, link) }
        is Inline.Link -> {
            // The URL is not shown, but it is kept as an annotation so a tap can open it (see LinkText).
            pushStringAnnotation("URL", n.url)
            withStyle(SpanStyle(color = link, textDecoration = TextDecoration.Underline)) { appendNodes(n.c, bg, link) }
            pop()
        }
        is Inline.Image -> append("🖼 " + n.alt.ifBlank { "image" })
        is Inline.Math -> appendMath(n.tex)
        Inline.Break -> append("\n")
    }
}

/** Inline $…$ : serif italics for variables, raised / lowered spans for ^ and _, fractions as a⁄b. */
private fun AnnotatedString.Builder.appendMath(tex: String) {
    for (span in Latex.flatten(Latex.parse(tex))) {
        val style = SpanStyle(
            fontFamily = FontFamily.Serif,
            fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
            baselineShift = when (span.pos) { ScriptPos.SUP -> BaselineShift.Superscript; ScriptPos.SUB -> BaselineShift.Subscript; else -> null },
            fontSize = if (span.pos == ScriptPos.NORMAL) TextUnit.Unspecified else 0.75.em
        )
        withStyle(style) { append(span.text) }
    }
}

/** Inline Markdown (bold, code, links, math, sub/sup…) for other components: table cells, stat tiles, timeline text. */
@Composable
fun MarkdownInline(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    fontWeight: FontWeight? = null
) {
    val bg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val link = MaterialTheme.colorScheme.primary
    val rendered = remember(text, bg, link) { renderInline(text, bg, link) }
    LinkText(text = rendered, modifier = modifier, style = style, fontWeight = fontWeight)
}

/* -------------------------------------------------------------------------- */
/* Tables                                                                     */
/* -------------------------------------------------------------------------- */

/**
 * Responsive: when the table is narrower than the screen its columns stretch to fill it; when it is wider it keeps
 * readable column widths and scrolls sideways. Cells wrap, honour :--: alignment and may contain inline math.
 */
@Composable
private fun MarkdownTable(table: MdNode.Table, codeBackground: Color, linkColor: Color) {
    val columns = table.header.size
    val all = listOf(table.header) + table.rows
    val natural = (0 until columns).map { c ->
        val longest = all.maxOf { (it.getOrNull(c) ?: "").replace("$", "").replace("\\", "").length }
        (longest.coerceIn(5, 32) * 7 + 28)
    }
    val outline = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(8.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val total = natural.sum()
        val stretch = if (total < maxWidth.value) maxWidth.value / total else 1f
        val widths = natural.map { (it * stretch).dp }
        Column(Modifier.clip(shape).border(1.dp, outline, shape).horizontalScroll(rememberScrollState())) {
            for ((r, row) in all.withIndex()) {
                if (r > 0) HorizontalDivider(color = outline.copy(alpha = 0.6f))
                Row(Modifier.background(if (r == 0) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)) {
                    for (c in 0 until columns) {
                        Box(Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 8.dp)) {
                            LinkText(
                                text = renderInline(row.getOrNull(c) ?: "", codeBackground, linkColor),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textAlign = when (table.align.getOrNull(c)) { Align.CENTER -> TextAlign.Center; Align.RIGHT -> TextAlign.End; else -> TextAlign.Start }
                                ),
                                fontWeight = if (r == 0) FontWeight.Bold else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Markdown text                                                              */
/* -------------------------------------------------------------------------- */

/**
 * Renders an assistant message: prose, code cards and inline interactive components.
 *
 * @param messageId  stable id of the chat message; with the fence's position it keys every component's state, so
 *                   state survives streaming, scrolling and rotation and two identical components never collide.
 * @param allowComponents  false for text that is itself INSIDE a component (a quiz question, a callout body): a
 *                   ```ui fence there is shown as code, which bounds recursion and keeps payloads from nesting forever.
 */
@Composable
fun MarkdownText(
    raw: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    messageId: String = "",
    allowComponents: Boolean = true
) {
    val blocks = remember(raw) { RichContentParser.splitBlocks(raw) }
    val codeBackground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)

    Column(modifier = modifier) {
        for (block in blocks) {
            when (block) {
                is RcBlock.Code -> {
                    val live = isStreaming && block.open
                    CodeCard(
                        code = block.code,
                        language = block.language,
                        title = displayLanguage(block.language),
                        live = live,
                        verb = if (live) "Writing" else null,
                        showShare = true,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                is RcBlock.Component ->
                    if (allowComponents) RichBlock(block, messageId, isStreaming)
                    else CodeCard(code = block.raw, language = "json", title = "Interactive block", showShare = false, modifier = Modifier.padding(vertical = 4.dp))
                is RcBlock.Markdown -> MarkdownTextBlock(
                    content = block.text,
                    codeBackground = codeBackground,
                    linkColor = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MarkdownTextBlock(content: String, codeBackground: Color, linkColor: Color) {
    if (content.isBlank()) return
    val nodes = remember(content) { MdParser.parseBlocks(content) }
    val body = MaterialTheme.typography.bodyMedium

    SelectionContainer {
        Column {
            for (node in nodes) when (node) {
                is MdNode.Rule -> HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), modifier = Modifier.padding(vertical = 8.dp))

                is MdNode.Heading -> LinkText(
                    text = renderInline(node.text, codeBackground, linkColor),
                    style = when (node.level) { 1 -> MaterialTheme.typography.titleLarge; 2 -> MaterialTheme.typography.titleMedium; 3 -> MaterialTheme.typography.bodyLarge; else -> body },
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = if (node.level <= 2) 12.dp else 8.dp, bottom = 2.dp)
                )

                is MdNode.ListItem -> Row(
                    modifier = Modifier.fillMaxWidth().padding(start = (4 + node.indent / 2 * 14).dp, top = 2.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = when {
                            node.task != null -> if (node.task) "☑" else "☐"
                            node.number != null -> "${node.number}."
                            node.indent >= 2 -> "◦"
                            else -> "•"
                        },
                        style = body, modifier = Modifier.padding(end = 8.dp)
                    )
                    LinkText(text = renderInline(node.text, codeBackground, linkColor), style = body, modifier = Modifier.weight(1f))
                }

                is MdNode.Quote -> Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp)
                ) {
                    Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
                        Surface(color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(3.dp).fillMaxHeight()) {}
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            for (line in node.lines) if (line.isNotBlank()) {
                                LinkText(text = renderInline(line, codeBackground, linkColor), style = body, fontStyle = FontStyle.Italic)
                            }
                        }
                    }
                }

                is MdNode.Alert -> CalloutBox(node.tone, node.title) {
                    if (node.lines.any { it.isNotBlank() }) MarkdownText(node.lines.joinToString("\n"), allowComponents = false)
                }

                is MdNode.Details -> {
                    var open by rememberSaveable(node.summary) { mutableStateOf(node.open) }
                    Surface(
                        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).animateContentSize()
                    ) {
                        Column {
                            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(node.summary, style = body, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ExpandMore, if (open) "Collapse" else "Expand", modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
                            }
                            if (open && node.body.isNotBlank()) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) { MarkdownText(node.body, allowComponents = false) }
                        }
                    }
                }

                is MdNode.Table -> MarkdownTable(node, codeBackground, linkColor)
                is MdNode.Math -> MathBlock(node.tex)
                is MdNode.Images -> ImageList(node.images.map { ImageItem(it.url, it.alt, it.title) }, Modifier.padding(vertical = 4.dp))

                is MdNode.Paragraph -> LinkText(
                    text = renderInline(node.text, codeBackground, linkColor),
                    style = body,
                    modifier = Modifier.padding(top = 2.dp, bottom = 1.dp)
                )
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Sender-side content                                                        */
/* -------------------------------------------------------------------------- */

private val MENTION_TOKEN = Regex("(?<=^|\\s)@[\\w\\-./]+")

/** true when [raw] contains a fenced code block (the sender bubble then widens to fit it). */
fun containsCodeFence(raw: String): Boolean = raw.lineSequence().any { FENCE_LINE.matches(it) }

/**
 * What the user typed, as rich content: plain text with @file mentions picked out as small mono
 * chips, and any fenced code they pasted shown as a proper code card instead of raw backticks.
 */
@Composable
fun UserMessageText(
    raw: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(raw) { splitMarkdownBlocks(raw) }
    val mentionColor = MaterialTheme.colorScheme.primary
    val mentionBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Code -> CodeCard(
                    code = block.code,
                    language = block.language,
                    title = displayLanguage(block.language),
                    showShare = false
                )

                is MdBlock.Text -> {
                    if (block.content.isNotBlank()) {
                        SelectionContainer {
                            Text(
                                text = remember(block.content, mentionColor) {
                                    buildAnnotatedString {
                                        var cursor = 0
                                        for (m in MENTION_TOKEN.findAll(block.content)) {
                                            append(block.content.substring(cursor, m.range.first))
                                            withStyle(
                                                SpanStyle(
                                                    color = mentionColor,
                                                    fontFamily = MonoFamily,
                                                    background = mentionBackground
                                                )
                                            ) { append(m.value) }
                                            cursor = m.range.last + 1
                                        }
                                        append(block.content.substring(cursor))
                                    }
                                },
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
