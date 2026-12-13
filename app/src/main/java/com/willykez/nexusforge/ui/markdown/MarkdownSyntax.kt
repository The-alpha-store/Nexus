package com.willykez.nexusforge.ui.markdown

/*
 * Pure-Kotlin Markdown parsing (no Compose, no Android) so it can be unit-tested on the JVM.
 * Block level:  MdParser.parseBlocks(text)  -> List<MdNode>
 * Inline level: InlineParser.parse(text)    -> List<Inline>
 * This replaces the earlier pile of per-line regexes with one scanner per level; the Compose layer in
 * Markdown.kt only draws the result.
 */

enum class Align { LEFT, CENTER, RIGHT }

data class MdImage(val alt: String, val url: String, val title: String)

sealed interface MdNode {
    data class Heading(val level: Int, val text: String) : MdNode
    data class Paragraph(val text: String) : MdNode
    /** indent = leading spaces (tabs = 4); number is the literal "1" of "1." (null for bullets). */
    data class ListItem(val indent: Int, val number: String?, val task: Boolean?, val text: String) : MdNode
    data class Quote(val lines: List<String>) : MdNode
    data object Rule : MdNode
    data class Table(val header: List<String>, val rows: List<List<String>>, val align: List<Align>) : MdNode
    data class Math(val tex: String) : MdNode
    /** One image, or several consecutive images (a gallery). */
    data class Images(val images: List<MdImage>) : MdNode
    /** GitHub-style alert: `> [!NOTE]`. [tone] is info | success | warning | error. */
    data class Alert(val tone: String, val title: String, val lines: List<String>) : MdNode
    /** HTML `<details><summary>…</summary>…</details>`; [body] is Markdown. */
    data class Details(val summary: String, val body: String, val open: Boolean) : MdNode
}

sealed interface Inline {
    data class Text(val s: String) : Inline
    data class Code(val s: String) : Inline
    data class Bold(val c: List<Inline>) : Inline
    data class Italic(val c: List<Inline>) : Inline
    data class Strike(val c: List<Inline>) : Inline
    data class Underline(val c: List<Inline>) : Inline
    data class Sub(val c: List<Inline>) : Inline
    data class Sup(val c: List<Inline>) : Inline
    data class Mark(val c: List<Inline>) : Inline
    data class Link(val c: List<Inline>, val url: String) : Inline
    data class Image(val alt: String, val url: String) : Inline
    data class Math(val tex: String) : Inline
    data object Break : Inline
}

object MdParser {
    private val HEADER = Regex("^\\s{0,3}(#{1,6})\\s+(.+?)\\s*#*\\s*$")
    private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val NUMBERED = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val TASK = Regex("^\\[([ xX])]\\s+(.*)$")
    private val QUOTE = Regex("^\\s{0,3}>\\s?(.*)$")
    private val RULE = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
    private val IMAGE_LINE = Regex("^\\s*!\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"([^\"]*)\")?\\s*\\)\\s*$")
    private val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")

    fun parseBlocks(text: String): List<MdNode> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = ArrayList<MdNode>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) { i++; continue }
            val t = line.trim()

            if (t.startsWith("<details", ignoreCase = true)) {
                val d = parseDetails(lines, i)
                if (d != null) { out += d.first; i += d.second; continue }
            }

            // display math: $$ … $$ on one line, or spanning lines; also \[ … \]
            if (t.startsWith("$$") || t.startsWith("\\[")) {
                val open = if (t.startsWith("$$")) "$$" else "\\["
                val close = if (open == "$$") "$$" else "\\]"
                val rest = t.substring(2)
                val endInLine = rest.indexOf(close)
                if (endInLine >= 0 && rest.substring(endInLine + 2).isBlank()) {
                    rest.substring(0, endInLine).trim().takeIf { it.isNotEmpty() }?.let { out += MdNode.Math(it) }
                    i++; continue
                }
                if (endInLine < 0) {
                    val buf = StringBuilder(rest)
                    var j = i + 1; var closed = false
                    while (j < lines.size) {
                        val k = lines[j].indexOf(close)
                        if (k >= 0 && lines[j].substring(k + 2).isBlank()) { buf.append('\n').append(lines[j], 0, k); closed = true; break }
                        buf.append('\n').append(lines[j]); j++
                    }
                    if (closed) { out += MdNode.Math(buf.toString().trim()); i = j + 1; continue }
                    // unclosed (still streaming): fall through and show it as plain text
                }
            }

            if (RULE.matches(line)) { out += MdNode.Rule; i++; continue }

            val head = HEADER.matchEntire(line)
            if (head != null) { out += MdNode.Heading(head.groupValues[1].length, head.groupValues[2].trim()); i++; continue }

            if (line.contains('|')) {
                val table = parseTable(lines, i)
                if (table != null) { out += table.first; i += table.second; continue }
            }

            if (QUOTE.matches(line)) {
                val q = ArrayList<String>()
                while (i < lines.size) { val m = QUOTE.matchEntire(lines[i]) ?: break; q += m.groupValues[1]; i++ }
                out += asAlert(q) ?: MdNode.Quote(q); continue
            }

            val img = IMAGE_LINE.matchEntire(line)
            if (img != null) {
                val imgs = ArrayList<MdImage>()
                while (i < lines.size) {
                    val m = IMAGE_LINE.matchEntire(lines[i]) ?: break
                    imgs += MdImage(m.groupValues[1].trim(), m.groupValues[2], m.groupValues[3]); i++
                }
                out += MdNode.Images(imgs); continue
            }

            val bullet = BULLET.matchEntire(line)
            if (bullet != null) {
                val body = bullet.groupValues[2]
                val task = TASK.matchEntire(body)
                out += MdNode.ListItem(indentOf(bullet.groupValues[1]), null, task?.let { it.groupValues[1].isNotBlank() }, task?.groupValues?.get(2) ?: body.trim())
                i++; continue
            }

            val numbered = NUMBERED.matchEntire(line)
            if (numbered != null) {
                out += MdNode.ListItem(indentOf(numbered.groupValues[1]), numbered.groupValues[2], null, numbered.groupValues[3].trim()); i++; continue
            }

            out += splitInlineImages(line.trimEnd()); i++
        }
        return out
    }

    private val ALERT = Regex("^\\[!([A-Za-z]+)]\\s*(.*)$")
    private val ALERT_TONES = mapOf(
        "NOTE" to "info", "INFO" to "info", "IMPORTANT" to "info", "TIP" to "success", "SUCCESS" to "success",
        "WARNING" to "warning", "CAUTION" to "error", "DANGER" to "error"
    )

    /** `> [!NOTE]` / `> [!WARNING] Custom title` followed by quote lines. */
    fun asAlert(quote: List<String>): MdNode.Alert? {
        val m = ALERT.matchEntire(quote.firstOrNull()?.trim() ?: return null) ?: return null
        val kind = m.groupValues[1].uppercase()
        val tone = ALERT_TONES[kind] ?: return null
        val title = m.groupValues[2].trim().ifEmpty { kind.lowercase().replaceFirstChar { it.uppercase() } }
        return MdNode.Alert(tone, title, quote.drop(1))
    }

    private val SUMMARY = Regex("<summary[^>]*>([\\s\\S]*?)</summary>", RegexOption.IGNORE_CASE)

    /** Reads a (possibly nested) details block. An unclosed one (still streaming) is returned with what has arrived. */
    fun parseDetails(lines: List<String>, start: Int): Pair<MdNode.Details, Int>? {
        var depth = 0; var j = start
        val buf = StringBuilder()
        while (j < lines.size) {
            val l = lines[j]
            depth += Regex("<details", RegexOption.IGNORE_CASE).findAll(l).count()
            depth -= Regex("</details>", RegexOption.IGNORE_CASE).findAll(l).count()
            buf.append(l).append('\n'); j++
            if (depth <= 0) break
        }
        var text = buf.toString()
        val open = Regex("^\\s*<details[^>]*\\bopen\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val summary = SUMMARY.find(text)?.groupValues?.get(1)?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        text = SUMMARY.replaceFirst(text, "")
        text = text.replaceFirst(Regex("^\\s*<details[^>]*>", RegexOption.IGNORE_CASE), "")
        val last = text.lastIndexOf("</details>", ignoreCase = true)
        if (last >= 0) text = text.substring(0, last)
        return MdNode.Details(summary.ifEmpty { "Details" }, text.trim('\n', ' '), open) to (j - start)
    }

    private fun indentOf(ws: String) = ws.replace("\t", "    ").length

    /** A paragraph line with an image in the middle becomes text, image, text. */
    private fun splitInlineImages(line: String): List<MdNode> {
        val re = Regex("!\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"([^\"]*)\")?\\s*\\)")
        val ms = re.findAll(line).toList()
        if (ms.isEmpty()) return listOf(MdNode.Paragraph(line))
        val out = ArrayList<MdNode>()
        var c = 0
        for (m in ms) {
            if (m.range.first > c) line.substring(c, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { out += MdNode.Paragraph(it) }
            out += MdNode.Images(listOf(MdImage(m.groupValues[1].trim(), m.groupValues[2], m.groupValues[3])))
            c = m.range.last + 1
        }
        if (c < line.length) line.substring(c).trim().takeIf { it.isNotEmpty() }?.let { out += MdNode.Paragraph(it) }
        return out
    }

    // ---- tables ----------------------------------------------------------------------------------

    /** Splits a row on pipes, except inside `code` and after a backslash. */
    fun splitRow(line: String): List<String> {
        val s = line.trim()
        val cells = ArrayList<String>(); val cur = StringBuilder()
        var code = false; var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch == '\\' && i + 1 < s.length && s[i + 1] == '|' -> { cur.append('|'); i++ }
                ch == '`' -> { code = !code; cur.append(ch) }
                ch == '|' && !code -> { cells += cur.toString().trim(); cur.setLength(0) }
                else -> cur.append(ch)
            }
            i++
        }
        cells += cur.toString().trim()
        var out: List<String> = cells
        if (s.startsWith("|") && out.isNotEmpty()) out = out.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|") && out.isNotEmpty()) out = out.dropLast(1)
        return out
    }

    /** A GitHub-style table at [start]. Returns the table and how many lines it used. Accepts `:-:` (one dash). */
    fun parseTable(lines: List<String>, start: Int): Pair<MdNode.Table, Int>? {
        if (start + 1 >= lines.size || !lines[start].contains('|')) return null
        val sep = lines[start + 1]
        if (!sep.contains('-') || !TABLE_SEP.matches(sep)) return null
        val header = splitRow(lines[start])
        if (header.isEmpty() || header.all { it.isEmpty() }) return null
        val sepCells = splitRow(sep)
        val align = header.indices.map { c ->
            val cell = sepCells.getOrNull(c)?.trim().orEmpty()
            when { cell.startsWith(":") && cell.endsWith(":") && cell.length > 1 -> Align.CENTER; cell.endsWith(":") -> Align.RIGHT; else -> Align.LEFT }
        }
        val rows = ArrayList<List<String>>()
        var i = start + 2
        while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
            val r = splitRow(lines[i])
            rows += header.indices.map { r.getOrNull(it) ?: "" }
            i++
        }
        return MdNode.Table(header, rows, align) to (i - start)
    }
}

object InlineParser {
    private const val MAX_DEPTH = 8
    private const val ESCAPABLE = "\\`*_{}[]()#+-.!|~$<>^"

    fun parse(s: String): List<Inline> = parse(s, 0)

    private fun parse(s: String, depth: Int): List<Inline> {
        val out = ArrayList<Inline>()
        val text = StringBuilder()
        fun flush() { if (text.isNotEmpty()) { out += Inline.Text(Emoji.expand(text.toString())); text.setLength(0) } }
        fun nested(inner: String) = if (depth >= MAX_DEPTH) listOf<Inline>(Inline.Text(inner)) else parse(inner, depth + 1)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            // \( inline math \)
            if (c == '\\' && s.startsWith("\\(", i)) {
                val e = s.indexOf("\\)", i + 2)
                if (e > i + 2) { flush(); out += Inline.Math(s.substring(i + 2, e).trim()); i = e + 2; continue }
            }
            if (c == '\\' && i + 1 < s.length && s[i + 1] in ESCAPABLE) { text.append(s[i + 1]); i += 2; continue }
            if (c == '`') {
                var n = 0; while (i + n < s.length && s[i + n] == '`') n++
                val close = findRun(s, '`', n, i + n)
                if (close >= 0) {
                    flush()
                    var code = s.substring(i + n, close)
                    if (code.length > 2 && code.startsWith(" ") && code.endsWith(" ")) code = code.substring(1, code.length - 1)
                    out += Inline.Code(code); i = close + n; continue
                }
                text.append(s, i, i + n); i += n; continue
            }
            if (c == '$') {
                val end = mathEnd(s, i)
                if (end > 0) {
                    flush()
                    val dbl = s.startsWith("$$", i)
                    out += Inline.Math(s.substring(i + (if (dbl) 2 else 1), end).trim()); i = end + (if (dbl) 2 else 1); continue
                }
            }
            if (c == '<') {
                val tag = htmlTag(s, i)
                if (tag != null) { flush(); out += tag.first; i = tag.second; continue }
                val auto = autolink(s, i)
                if (auto != null) { flush(); out += auto.first; i = auto.second; continue }
            }
            if (c == '!' && s.startsWith("![", i)) {
                val m = linkAt(s, i + 1)
                if (m != null) { flush(); out += Inline.Image(m.label, m.url); i = m.end; continue }
            }
            if (c == '[') {
                val m = linkAt(s, i)
                if (m != null) { flush(); out += Inline.Link(nested(m.label), m.url); i = m.end; continue }
            }
            if ((c == '*' || c == '_') && i + 1 < s.length) {
                var n = 0; while (i + n < s.length && s[i + n] == c) n++
                val prevWord = i > 0 && (s[i - 1].isLetterOrDigit())
                val next = s.getOrNull(i + minOf(n, 3))
                val canOpen = next != null && !next.isWhitespace() && !(c == '_' && prevWord)
                if (canOpen && n >= 1) {
                    val take = minOf(n, 3)
                    val close = findClose(s, i + take, c, take)
                    if (close > i + take) {
                        flush()
                        val inner = nested(s.substring(i + take, close))
                        out += when (take) { 1 -> Inline.Italic(inner); 2 -> Inline.Bold(inner); else -> Inline.Bold(listOf(Inline.Italic(inner))) }
                        i = close + take; continue
                    }
                }
                text.append(s, i, i + n); i += n; continue
            }
            if (c == '~' && s.startsWith("~~", i) && i + 2 < s.length && !s[i + 2].isWhitespace()) {
                val close = findClose(s, i + 2, '~', 2)
                if (close > i + 2) { flush(); out += Inline.Strike(nested(s.substring(i + 2, close))); i = close + 2; continue }
            }
            if (c == '=' && s.startsWith("==", i) && i + 2 < s.length && !s[i + 2].isWhitespace() && s[i + 2] != '=') {
                val close = s.indexOf("==", i + 2)
                if (close > i + 2 && !s[close - 1].isWhitespace()) { flush(); out += Inline.Mark(nested(s.substring(i + 2, close))); i = close + 2; continue }
            }
            if ((c == '~' || c == '^') && !(c == '~' && s.startsWith("~~", i))) {
                val close = tightClose(s, i + 1, c)
                if (close > 0) {
                    flush()
                    val inner = nested(s.substring(i + 1, close))
                    out += if (c == '~') Inline.Sub(inner) else Inline.Sup(inner)
                    i = close + 1; continue
                }
            }
            if (c == 'h' && (s.startsWith("http://", i) || s.startsWith("https://", i)) && (i == 0 || !s[i - 1].isLetterOrDigit())) {
                var e = i; while (e < s.length && !s[e].isWhitespace() && s[e] != '<') e++
                while (e > i && s[e - 1] in ".,;:!?)]}'\"") e--
                if (e - i > 8) { flush(); val u = s.substring(i, e); out += Inline.Link(listOf(Inline.Text(u)), u); i = e; continue }
            }
            text.append(c); i++
        }
        flush()
        return out
    }

    /** H~2~O / x^2^ : the span may not contain whitespace or another marker, so prose with a stray ^ or ~ is left alone. */
    private fun tightClose(s: String, from: Int, ch: Char): Int {
        if (from >= s.length || s[from].isWhitespace() || s[from] == ch) return -1
        var j = from
        while (j < s.length && j - from <= 24) {
            val c = s[j]
            if (c == ch) return if (j > from) j else -1
            if (c.isWhitespace() || c == '`' || c == '$' || c == '[' || c == '*') return -1
            j++
        }
        return -1
    }

    private class LinkHit(val label: String, val url: String, val end: Int)

    /** [label](url "title") starting at the '[' at [from]. Brackets in the label may nest. */
    private fun linkAt(s: String, from: Int): LinkHit? {
        if (s.getOrNull(from) != '[') return null
        var depth = 0; var i = from
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '[' -> depth++
                ']' -> { depth--; if (depth == 0) break }
            }
            i++
        }
        if (i >= s.length || s.getOrNull(i + 1) != '(') return null
        val label = s.substring(from + 1, i)
        var j = i + 2; var parens = 1
        val start = j
        while (j < s.length) {
            if (s[j] == '(') parens++
            if (s[j] == ')') { parens--; if (parens == 0) break }
            j++
        }
        if (j >= s.length) return null
        val dest = s.substring(start, j).trim()
        val url = dest.substringBefore(' ').trim('<', '>')
        if (url.isEmpty()) return null
        return LinkHit(label, url, j + 1)
    }

    private fun autolink(s: String, i: Int): Pair<Inline, Int>? {
        val e = s.indexOf('>', i + 1)
        if (e < 0) return null
        val inner = s.substring(i + 1, e)
        if (inner.isEmpty() || inner.any { it.isWhitespace() }) return null
        if (inner.startsWith("http://") || inner.startsWith("https://") || (inner.startsWith("mailto:"))) return Inline.Link(listOf(Inline.Text(inner)), inner) to e + 1
        return null
    }

    private val TAGS = mapOf(
        "u" to "u", "ins" to "u", "sub" to "sub", "sup" to "sup", "mark" to "mark",
        "b" to "b", "strong" to "b", "i" to "i", "em" to "i", "s" to "s", "del" to "s", "strike" to "s"
    )

    private fun htmlTag(s: String, i: Int): Pair<Inline, Int>? {
        val m = Regex("^<(/?)([a-zA-Z]+)\\s*(/?)>").find(s.substring(i, minOf(s.length, i + 16))) ?: return null
        val closing = m.groupValues[1] == "/"
        val name = m.groupValues[2].lowercase()
        if (closing) return null
        if (name == "br") return Inline.Break to i + m.value.length
        val kind = TAGS[name] ?: return null
        val bodyStart = i + m.value.length
        val closeIdx = s.indexOf("</$name>", bodyStart, ignoreCase = true)
        if (closeIdx < 0) return null
        val inner = parse(s.substring(bodyStart, closeIdx), 1)
        val node = when (kind) {
            "u" -> Inline.Underline(inner); "sub" -> Inline.Sub(inner); "sup" -> Inline.Sup(inner); "mark" -> Inline.Mark(inner)
            "b" -> Inline.Bold(inner); "i" -> Inline.Italic(inner); else -> Inline.Strike(inner)
        }
        return node to closeIdx + name.length + 3
    }

    /** End index (of the closing '$') of an inline math span opened at [i], or -1 if it isn't math (e.g. "$5 and $10"). */
    fun mathEnd(s: String, i: Int): Int {
        val dbl = s.startsWith("$$", i)
        val open = if (dbl) 2 else 1
        val first = s.getOrNull(i + open) ?: return -1
        if (first.isWhitespace()) return -1
        var j = i + open
        while (j < s.length) {
            val ch = s[j]
            if (ch == '\\') { j += 2; continue }
            if (ch == '$') {
                if (dbl) { if (s.startsWith("$$", j) && j > i + 2) return j }
                else if (j > i + 1 && !s[j - 1].isWhitespace() && !(j + 1 < s.length && s[j + 1].isDigit())) {
                    return if (j - i <= 300) j else -1
                }
            }
            j++
        }
        return -1
    }

    private fun findRun(s: String, ch: Char, n: Int, from: Int): Int {
        var i = from
        while (i < s.length) {
            if (s[i] == ch) {
                var k = 0; while (i + k < s.length && s[i + k] == ch) k++
                if (k == n) return i
                i += k
            } else i++
        }
        return -1
    }

    /** Index of the closing delimiter run of [n] [ch]s, skipping code spans and escapes; -1 if none. */
    private fun findClose(s: String, from: Int, ch: Char, n: Int): Int {
        var i = from
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') { i += 2; continue }
            if (c == '`') {
                var k = 0; while (i + k < s.length && s[i + k] == '`') k++
                val e = findRun(s, '`', k, i + k)
                i = if (e >= 0) e + k else i + k
                continue
            }
            if (c == ch) {
                var k = 0; while (i + k < s.length && s[i + k] == ch) k++
                if (k == n && i > from && !s[i - 1].isWhitespace()) {
                    if (ch == '_' && i + n < s.length && s[i + n].isLetterOrDigit()) { i += k; continue }
                    return i
                }
                i += k; continue
            }
            i++
        }
        return -1
    }
}


/** A small set of the shortcodes models like to use. Unknown `:names:` are left exactly as written. */
object Emoji {
    private val MAP = mapOf(
        "smile" to "😄", "grin" to "😁", "joy" to "😂", "wink" to "😉", "heart" to "❤️", "thumbsup" to "👍", "+1" to "👍", "-1" to "👎",
        "tada" to "🎉", "rocket" to "🚀", "fire" to "🔥", "star" to "⭐", "sparkles" to "✨", "warning" to "⚠️", "check" to "✅",
        "white_check_mark" to "✅", "x" to "❌", "bulb" to "💡", "memo" to "📝", "book" to "📖", "books" to "📚", "lock" to "🔒",
        "key" to "🔑", "gear" to "⚙️", "wrench" to "🔧", "hammer" to "🔨", "bug" to "🐛", "zap" to "⚡", "computer" to "💻",
        "globe_with_meridians" to "🌐", "link" to "🔗", "pushpin" to "📌", "mag" to "🔍", "eyes" to "👀", "thinking" to "🤔",
        "point_right" to "👉", "arrow_right" to "➡️", "clock" to "🕒", "calendar" to "📅", "chart_with_upwards_trend" to "📈",
        "package" to "📦", "folder" to "📁", "file_folder" to "📁", "shield" to "🛡️", "construction" to "🚧", "100" to "💯"
    )
    private val RE = Regex(":([a-z0-9_+-]{1,32}):")
    fun expand(s: String): String = if (s.indexOf(':') < 0) s else RE.replace(s) { m -> MAP[m.groupValues[1]] ?: m.value }
}
