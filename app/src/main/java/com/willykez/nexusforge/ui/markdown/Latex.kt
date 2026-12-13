package com.willykez.nexusforge.ui.markdown

/*
 * A small LaTeX-subset parser (pure Kotlin). It understands what tutorials and Boolean-algebra / networking /
 * maths answers actually use: Greek letters, operators, \frac, ^ and _, \sqrt, \overline / \bar, \text, \sum-style
 * big operators with limits, \left … \right, spacing commands. Unknown commands are kept as visible text instead of
 * being dropped, so nothing the model wrote disappears silently.
 * Rendering: inline math flattens to styled spans ([Latex.flatten]); display math is laid out by MathUi.kt.
 */

sealed interface Tex {
    /** Plain run. [italic] for variables, upright for digits/operators/\text. */
    data class Run(val text: String, val italic: Boolean) : Tex
    data class Row(val items: List<Tex>) : Tex
    data class Frac(val num: Tex, val den: Tex) : Tex
    /** [limits] = big operator (∑ ∏ ∫) whose sub/sup are drawn above and below in display mode. */
    data class Script(val base: Tex, val sub: Tex?, val sup: Tex?, val limits: Boolean = false) : Tex
    data class Over(val content: Tex) : Tex
    data class Sqrt(val content: Tex, val index: Tex?) : Tex
    data class Space(val em: Float) : Tex
    /** pmatrix / bmatrix / cases / aligned … : [left] and [right] are the delimiters ("" for none). */
    data class Matrix(val rows: List<List<Tex>>, val left: String, val right: String) : Tex
}

enum class ScriptPos { NORMAL, SUP, SUB }
data class MathSpan(val text: String, val italic: Boolean, val pos: ScriptPos)

object Latex {
    private val SYMBOLS = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ",
        "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "cdot" to "·", "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "propto" to "∝", "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃",
        "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "infty" to "∞", "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
        "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "implies" to "⇒", "iff" to "⇔", "neg" to "¬", "lnot" to "¬", "land" to "∧", "wedge" to "∧",
        "lor" to "∨", "vee" to "∨", "oplus" to "⊕", "otimes" to "⊗", "forall" to "∀", "exists" to "∃", "partial" to "∂", "nabla" to "∇", "degree" to "°",
        "dots" to "…", "ldots" to "…", "cdots" to "⋯", "vdots" to "⋮", "ast" to "∗", "star" to "⋆", "circ" to "∘", "bullet" to "•", "angle" to "∠", "perp" to "⊥",
        "parallel" to "∥", "mid" to "∣", "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉", "langle" to "⟨", "rangle" to "⟩",
        "ll" to "≪", "gg" to "≫", "setminus" to "∖", "therefore" to "∴", "because" to "∵", "prime" to "′"
    )
    private val BIGOPS = mapOf("sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮", "bigcup" to "⋃", "bigcap" to "⋂", "lim" to "lim")
    private val FUNCS = setOf("log", "ln", "lg", "sin", "cos", "tan", "cot", "sec", "csc", "exp", "max", "min", "sup", "inf", "gcd", "det", "mod", "arg", "deg", "dim")
    private val SPACES = mapOf("quad" to 1f, "qquad" to 2f, "," to 0.17f, ";" to 0.28f, ":" to 0.22f, "!" to 0f, " " to 0.25f, "enspace" to 0.5f)
    /** Binary operators and relations get a thin space on both sides, as in TeX. */
    private val SPACED = setOf("·", "×", "÷", "±", "∓", "≤", "≥", "≠", "≈", "≡", "∼", "∝", "∈", "∉", "⊂", "⊆", "⊃", "∪", "∩", "→", "←", "↔", "⇒", "⇐", "⇔", "∧", "∨", "⊕", "⊗", "≪", "≫", "∖", "=", "+", "−", "<", ">")
    private val BLACKBOARD = mapOf('R' to 'ℝ', 'N' to 'ℕ', 'Z' to 'ℤ', 'Q' to 'ℚ', 'C' to 'ℂ', 'P' to 'ℙ', 'H' to 'ℍ')
    private val ENVIRONMENTS = mapOf(
        "matrix" to ("" to ""), "pmatrix" to ("(" to ")"), "bmatrix" to ("[" to "]"), "Bmatrix" to ("{" to "}"),
        "vmatrix" to ("|" to "|"), "Vmatrix" to ("‖" to "‖"), "cases" to ("{" to ""), "array" to ("" to ""), "tabular" to ("" to ""),
        "aligned" to ("" to ""), "align" to ("" to ""), "align*" to ("" to ""), "gathered" to ("" to ""), "split" to ("" to "")
    )
    private val COMBINING = mapOf("hat" to "\u0302", "vec" to "\u20D7", "tilde" to "\u0303", "dot" to "\u0307", "ddot" to "\u0308", "check" to "\u030C", "acute" to "\u0301", "grave" to "\u0300")

    fun parse(src: String): Tex = P(src).parseRow(null).let { if (it.items.size == 1) it.items[0] else it }

    private class P(val s: String) {
        var i = 0

        fun parseRow(until: Char?): Tex.Row {
            val items = ArrayList<Tex>()
            while (i < s.length) {
                val c = s[i]
                if (until != null && c == until) break
                if (c == '}' && until == null) { i++; continue } // stray brace
                val atom = atom() ?: continue
                items += scripts(atom)
            }
            return Tex.Row(items)
        }

        private fun scripts(base: Tex): Tex {
            var sub: Tex? = null; var sup: Tex? = null
            while (i < s.length) {
                skipSpaces()
                if (i >= s.length) break
                val c = s[i]
                if (c == '^' && sup == null) { i++; sup = arg() }
                else if (c == '_' && sub == null) { i++; sub = arg() }
                else if (c == '\'' ) { i++; sup = Tex.Run("′", false) }
                else break
            }
            if (sub == null && sup == null) return base
            val big = (base as? Tex.Run)?.text in setOf("∑", "∏", "⋃", "⋂", "lim")
            return Tex.Script(base, sub, sup, big)
        }

        private fun skipSpaces() { while (i < s.length && s[i] == ' ') i++ }

        /** The argument of ^ or _: a {group} or one token. */
        private fun arg(): Tex {
            skipSpaces()
            if (i >= s.length) return Tex.Row(emptyList())
            if (s[i] == '{') { i++; val r = parseRow('}'); if (i < s.length) i++; return r.simple() }
            if (s[i] == '\\') return atom() ?: Tex.Row(emptyList())
            val c = s[i]; i++
            return Tex.Run(c.toString(), c.isLetter())
        }

        private fun group(): Tex {
            skipSpaces()
            if (i < s.length && s[i] == '{') { i++; val r = parseRow('}'); if (i < s.length) i++; return r.simple() }
            return atom() ?: Tex.Row(emptyList())
        }

        private fun Tex.Row.simple(): Tex = if (items.size == 1) items[0] else this

        private fun rawGroup(): String {
            skipSpaces()
            if (i >= s.length || s[i] != '{') return ""
            var depth = 0; val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i]
                if (c == '{') { depth++; if (depth > 1) sb.append(c) }
                else if (c == '}') { depth--; if (depth == 0) { i++; break }; sb.append(c) }
                else sb.append(c)
                i++
            }
            return sb.toString()
        }

        fun atom(): Tex? {
            val c = s[i]
            return when {
                c == '{' -> { i++; val r = parseRow('}'); if (i < s.length) i++; r }
                c == '\\' -> command()
                c == ' ' -> { i++; null }
                c == '~' -> { i++; Tex.Space(0.25f) }
                c == '^' || c == '_' -> { Tex.Run("", false) }
                c.isLetter() -> { i++; Tex.Run(c.toString(), true) }
                c.isDigit() -> { val st = i; while (i < s.length && (s[i].isDigit() || (s[i] == '.' && i + 1 < s.length && s[i + 1].isDigit()))) i++; Tex.Run(s.substring(st, i), false) }
                c == '*' -> { i++; Tex.Run("∗", false) }
                c == '-' -> { i++; spaced(Tex.Run("−", false)) }
                else -> { i++; spaced(Tex.Run(c.toString(), false)) }
            }
        }

        /** \begin{env} … \end{env}; cells split on & and rows on \\ (outside braces). */
        private fun environment(): Tex? {
            val name = rawGroup().trim()
            val delims = ENVIRONMENTS[name] ?: run { return null }
            if (name == "array" || name == "tabular") { skipSpaces(); if (i < s.length && s[i] == '{') rawGroup() }
            val end = s.indexOf("\\end{$name}", i)
            val body = if (end < 0) s.substring(i) else s.substring(i, end)
            i = if (end < 0) s.length else end + "\\end{$name}".length
            val rows = splitTop(body, "\\\\").map { it.trim() }.filter { it.isNotEmpty() }.take(12).map { row ->
                splitTop(row, "&").take(8).map { cell -> P(cell.trim()).parseRow(null).simple() }
            }
            if (rows.isEmpty()) return null
            return Tex.Matrix(rows, delims.first, delims.second)
        }

        private fun splitTop(src: String, sep: String): List<String> {
            val out = ArrayList<String>(); var depth = 0; var st = 0; var k = 0
            while (k < src.length) {
                val c = src[k]
                if (c == '{') depth++ else if (c == '}') depth--
                if (depth == 0 && src.startsWith(sep, k)) { out += src.substring(st, k); k += sep.length; st = k; continue }
                k++
            }
            out += src.substring(st)
            return out
        }

        private fun spaced(r: Tex.Run): Tex =
            if (r.text in SPACED) Tex.Row(listOf(Tex.Space(0.17f), r, Tex.Space(0.17f))) else r

        private fun command(): Tex? {
            i++ // backslash
            if (i >= s.length) return Tex.Run("\\", false)
            val first = s[i]
            if (!first.isLetter()) { // \, \; \{ \} \% \\ …
                i++
                SPACES[first.toString()]?.let { return Tex.Space(it) }
                return when (first) {
                    '{', '}', '%', '&', '$', '#', '_' -> Tex.Run(first.toString(), false)
                    '\\' -> Tex.Space(0.5f)
                    '|' -> Tex.Run("‖", false)
                    else -> Tex.Run(first.toString(), false)
                }
            }
            val st = i
            while (i < s.length && s[i].isLetter()) i++
            val name = s.substring(st, i)
            SPACES[name]?.let { return Tex.Space(it) }
            SYMBOLS[name]?.let { return spaced(Tex.Run(it, false)) }
            BIGOPS[name]?.let { return Tex.Run(it, false) }
            if (name in FUNCS) return Tex.Run(name, false)
            return when (name) {
                "frac", "dfrac", "tfrac" -> { val n = group(); val d = group(); Tex.Frac(n, d) }
                "sqrt" -> {
                    skipSpaces()
                    var idx: Tex? = null
                    if (i < s.length && s[i] == '[') { i++; val e = s.indexOf(']', i).let { if (it < 0) s.length else it }; idx = P(s.substring(i, e)).parseRow(null); i = minOf(e + 1, s.length) }
                    Tex.Sqrt(group(), idx)
                }
                "overline", "bar", "overbar" -> Tex.Over(group())
                "underline" -> group()
                "text", "mathrm", "textrm", "mbox", "operatorname", "textit", "mathit", "textsf" -> Tex.Run(rawGroup(), name == "textit" || name == "mathit")
                "textbf", "mathbf", "boldsymbol", "bm" -> Tex.Run(rawGroup(), false)
                "mathbb" -> Tex.Run(rawGroup().map { BLACKBOARD[it]?.toString() ?: it.toString() }.joinToString(""), false)
                "mathcal", "mathscr", "mathfrak" -> Tex.Run(rawGroup(), true)
                "left", "right", "big", "Big", "bigg", "Bigg" -> {
                    if (i < s.length) { val d = s[i]; if (d == '.') { i++; null } else if (d == '\\') { command() } else { i++; Tex.Run(d.toString(), false) } } else null
                }
                "binom", "dbinom", "tbinom" -> { val n = group(); val k = group(); Tex.Matrix(listOf(listOf(n), listOf(k)), "(", ")") }
                "begin" -> environment()
                "end" -> { rawGroup(); null }
                "hline", "midrule", "toprule", "bottomrule", "centering" -> null
                "limits", "nolimits", "displaystyle", "textstyle", "scriptstyle" -> null
                in COMBINING.keys -> { val g = group(); Tex.Row(listOf(g, Tex.Run(COMBINING.getValue(name), false))) }
                else -> Tex.Run("\\$name", false)
            }
        }
    }

    // ---- inline flattening ---------------------------------------------------------------------------

    /** Single-line approximation used for inline `$…$`: fractions become a/b, scripts become raised/lowered spans. */
    fun flatten(t: Tex): List<MathSpan> {
        val out = ArrayList<MathSpan>()
        flattenInto(t, ScriptPos.NORMAL, out)
        return mergeAdjacent(out)
    }

    private fun isAtomic(t: Tex): Boolean = when (t) {
        is Tex.Run -> t.text.length <= 1 || t.text.all { it.isDigit() }
        is Tex.Row -> t.items.size == 1 && isAtomic(t.items[0])
        else -> false
    }

    private fun flattenInto(t: Tex, pos: ScriptPos, out: MutableList<MathSpan>) {
        when (t) {
            is Tex.Run -> if (t.text.isNotEmpty()) out += MathSpan(t.text, t.italic, pos)
            is Tex.Row -> t.items.forEach { flattenInto(it, pos, out) }
            is Tex.Space -> if (t.em > 0f) out += MathSpan(if (t.em >= 1f) "\u2003" else "\u2009", false, pos)
            is Tex.Frac -> {
                val wrapN = !isAtomic(t.num); val wrapD = !isAtomic(t.den)
                if (wrapN) out += MathSpan("(", false, pos); flattenInto(t.num, pos, out); if (wrapN) out += MathSpan(")", false, pos)
                out += MathSpan("⁄", false, pos)
                if (wrapD) out += MathSpan("(", false, pos); flattenInto(t.den, pos, out); if (wrapD) out += MathSpan(")", false, pos)
            }
            is Tex.Script -> {
                flattenInto(t.base, pos, out)
                t.sub?.let { flattenInto(it, ScriptPos.SUB, out) }
                t.sup?.let { flattenInto(it, ScriptPos.SUP, out) }
            }
            is Tex.Over -> {
                val inner = ArrayList<MathSpan>(); flattenInto(t.content, pos, inner)
                for (sp in inner) out += sp.copy(text = sp.text.map { ch -> if (ch.isWhitespace()) ch.toString() else "$ch\u0305" }.joinToString(""))
            }
            is Tex.Matrix -> {
                out += MathSpan(t.left, false, pos)
                t.rows.forEachIndexed { ri, row ->
                    if (ri > 0) out += MathSpan("; ", false, pos)
                    row.forEachIndexed { ci, cell -> if (ci > 0) out += MathSpan(", ", false, pos); flattenInto(cell, pos, out) }
                }
                out += MathSpan(t.right, false, pos)
            }
            is Tex.Sqrt -> { out += MathSpan("√", false, pos); out += MathSpan("(", false, pos); flattenInto(t.content, pos, out); out += MathSpan(")", false, pos) }
        }
    }

    private fun mergeAdjacent(l: List<MathSpan>): List<MathSpan> {
        val out = ArrayList<MathSpan>()
        for (s in l) {
            val last = out.lastOrNull()
            if (last != null && last.italic == s.italic && last.pos == s.pos) out[out.lastIndex] = last.copy(text = last.text + s.text) else out += s
        }
        return out
    }

    /** Plain-text form (tests, accessibility, copy). */
    fun toPlain(src: String): String = flatten(parse(src)).joinToString("") { it.text }
}
