package com.willykez.nexusforge.richcontent

/** Splits Markdown into prose and fenced blocks. A closing fence needs at least as many backticks as the opener. */
object FenceScanner {
    sealed interface Seg {
        data class Text(val text: String) : Seg
        data class Fence(val lang: String?, val body: String, val open: Boolean) : Seg
    }

    private val OPEN = Regex("^\\s*(`{3,})\\s*([^\\s`]*)[^`]*$")

    fun scan(raw: String): List<Seg> {
        if (raw.isEmpty()) return emptyList()
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = ArrayList<Seg>()
        val text = StringBuilder()
        fun flush() { if (text.isNotEmpty()) { out += Seg.Text(text.toString().trimEnd('\n')); text.setLength(0) } }
        var i = 0
        while (i < lines.size) {
            val m = OPEN.matchEntire(lines[i])
            if (m == null) {
                text.append(lines[i]); if (i < lines.lastIndex) text.append('\n'); i++; continue
            }
            flush()
            val ticks = m.groupValues[1].length
            val lang = m.groupValues[2].ifBlank { null }
            val body = ArrayList<String>()
            var j = i + 1; var closed = false
            while (j < lines.size) {
                val t = lines[j].trim()
                if (t.length >= ticks && t.all { it == '`' }) { closed = true; break }
                body += lines[j]; j++
            }
            out += Seg.Fence(lang, body.joinToString("\n").trimEnd(), !closed)
            i = if (closed) j + 1 else lines.size
        }
        flush()
        return out
    }
}
