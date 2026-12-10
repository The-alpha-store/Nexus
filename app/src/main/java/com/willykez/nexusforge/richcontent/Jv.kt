package com.willykez.nexusforge.richcontent

/**
 * Tiny JSON value tree used by the rich-content pipeline. It is deliberately independent of
 * kotlinx.serialization: the parser below tolerates what an LLM actually streams (trailing commas, raw
 * newlines inside strings, a payload cut off mid-token) and reports whether the input was complete.
 */
sealed interface Jv {
    data class Obj(val map: Map<String, Jv>) : Jv {
        operator fun get(key: String): Jv? = map[key]
        fun str(key: String): String? = (map[key] as? Str)?.s
        fun num(key: String): Double? = (map[key] as? Num)?.n?.takeIf { it.isFinite() }
        fun bool(key: String): Boolean? = (map[key] as? Bool)?.b
        fun arr(key: String): List<Jv>? = (map[key] as? Arr)?.items
        fun obj(key: String): Obj? = map[key] as? Obj
    }

    data class Arr(val items: List<Jv>) : Jv
    data class Str(val s: String) : Jv
    data class Num(val n: Double) : Jv
    data class Bool(val b: Boolean) : Jv
    data object Null : Jv
}

/** [complete] is false when the text ended before the root value was closed (still streaming / truncated). */
data class JsonParse(val value: Jv?, val complete: Boolean, val error: String? = null)

object LenientJson {
    const val MAX_CHARS = 200_000
    const val MAX_DEPTH = 24

    fun parse(raw: String): JsonParse {
        val text = raw.trim()
        if (text.isEmpty()) return JsonParse(null, false, "empty")
        if (text.length > MAX_CHARS) return JsonParse(null, true, "payload too large")
        val p = Parser(text)
        return try {
            val v = p.value(0)
            p.skipWs()
            when {
                v == null -> JsonParse(null, false, "empty")
                !p.truncated && p.i < text.length -> JsonParse(null, true, "unexpected trailing content")
                else -> JsonParse(v, !p.truncated)
            }
        } catch (e: JsonError) {
            JsonParse(null, true, e.message)
        }
    }

    private class JsonError(msg: String) : Exception(msg)

    private class Parser(val s: String) {
        var i = 0
        var truncated = false

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(depth: Int): Jv? {
            if (depth > MAX_DEPTH) throw JsonError("nesting too deep")
            skipWs()
            if (i >= s.length) { truncated = true; return null }
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> Jv.Str(str())
                't', 'f', 'n' -> literal()
                else -> if (c == '-' || c.isDigit()) number() else throw JsonError("unexpected '$c' at $i")
            }
        }

        private fun obj(depth: Int): Jv {
            i++ // {
            val m = LinkedHashMap<String, Jv>()
            while (true) {
                skipWs()
                if (i >= s.length) { truncated = true; break }
                when (s[i]) {
                    '}' -> { i++; break }
                    ',' -> { i++; continue }
                    '"' -> {}
                    else -> throw JsonError("expected key at $i")
                }
                val key = str()
                if (truncated) break
                skipWs()
                if (i >= s.length) { truncated = true; break }
                if (s[i] != ':') throw JsonError("expected ':' at $i")
                i++
                val v = value(depth + 1)
                if (v == null) break
                m[key] = v
                if (truncated) break
            }
            return Jv.Obj(m)
        }

        private fun arr(depth: Int): Jv {
            i++ // [
            val l = ArrayList<Jv>()
            while (true) {
                skipWs()
                if (i >= s.length) { truncated = true; break }
                if (s[i] == ']') { i++; break }
                if (s[i] == ',') { i++; continue }
                val v = value(depth + 1) ?: break
                l += v
                if (truncated) break
            }
            return Jv.Arr(l)
        }

        /** Reads a string; if the text ends inside it, [truncated] is set and the partial text is returned. */
        private fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i]
                if (c == '"') { i++; return sb.toString() }
                if (c != '\\') { sb.append(c); i++; continue }
                if (i + 1 >= s.length) break
                when (val e = s[i + 1]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                    'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                    'u' -> {
                        if (i + 6 > s.length) break
                        val cp = s.substring(i + 2, i + 6).toIntOrNull(16)
                        if (cp != null) sb.append(cp.toChar())
                        i += 6
                        continue
                    }
                    else -> sb.append(e)
                }
                i += 2
            }
            truncated = true
            return sb.toString()
        }

        private fun literal(): Jv {
            for ((word, v) in listOf("true" to Jv.Bool(true), "false" to Jv.Bool(false), "null" to Jv.Null)) {
                if (s.startsWith(word, i)) { i += word.length; return v }
                if (i + word.length > s.length && word.startsWith(s.substring(i))) { i = s.length; truncated = true; return v }
            }
            throw JsonError("bad literal at $i")
        }

        private fun number(): Jv {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            if (i >= s.length) truncated = true
            val d = s.substring(start, i).toDoubleOrNull()
                ?: if (truncated) 0.0 else throw JsonError("bad number at $start")
            return Jv.Num(d)
        }
    }
}
