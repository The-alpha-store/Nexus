package com.willykez.nexusforge.richcontent

/** Something the UI layer must do as the result of an interaction. The dispatcher never performs side effects. */
sealed interface RcEffect {
    data class Send(val text: String) : RcEffect
    data class Copy(val text: String) : RcEffect
    data class Open(val url: String) : RcEffect
}

/**
 * Pure interaction logic shared by every component: default values, display text, validation, form summaries and
 * the effects of a button. Keeping it free of Compose is what makes it unit-testable, and it is the ONLY place that
 * decides what a callback means, so a control inside a form behaves the same as a standalone one.
 */
object ComponentDispatcher {

    fun inputsIn(c: RcComponent): List<RcComponent> = c.walk().filter { it.isInput }.toList()

    /** Inputs plus toggle buttons, in document order. */
    fun statefulIn(c: RcComponent): List<RcComponent> = c.walk().filter { it.isStateful }.toList()

    fun defaultValue(c: RcComponent): Any = when (c.type) {
        "switch", "checkbox" -> c.bool("default")
        "radio", "dropdown" -> c.str("default")
        "slider" -> c.num("default") ?: c.num("min") ?: 0.0
        "datepicker", "textinput" -> c.str("default")
        "button" -> false
        else -> ""
    }

    fun labelOf(c: RcComponent): String =
        (if (c.type == "button") c.str("name") else "").ifBlank { c.str("label") }.ifBlank { c.str("title") }.ifBlank { c.id }

    fun fmtNumber(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.2f".format(d)

    fun displayValue(c: RcComponent, value: Any?): String = when (c.type) {
        "switch" -> if (value == true) "On" else "Off"
        "checkbox" -> if (value == true) "Yes" else "No"
        "slider" -> fmtNumber((value as? Number)?.toDouble() ?: 0.0) + c.str("unit").let { if (it.isBlank()) "" else " $it" }
        "button" -> if (value == true) c.str("stateOn", "On") else c.str("stateOff", "Off")
        "radio", "dropdown", "textinput", "datepicker" -> (value as? String)?.ifBlank { null } ?: "—"
        else -> value?.toString() ?: "—"
    }

    /** "label: value" text sent to the chat by a control's `submit` button. */
    fun submitText(c: RcComponent, value: Any?): String = labelOf(c) + ": " + when (c.type) {
        "switch", "checkbox" -> if (value == true) "yes" else "no"
        else -> displayValue(c, value)
    }

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    /** null when valid, otherwise a short message for the field. */
    fun validate(c: RcComponent, value: Any?): String? {
        val name = labelOf(c)
        val required = c.bool("required")
        when (c.type) {
            "switch", "checkbox" -> if (required && value != true) return "$name must be on"
            "radio", "dropdown", "datepicker" -> if (required && (value as? String).isNullOrBlank()) return "Choose a value for $name"
            "textinput" -> {
                val s = (value as? String).orEmpty().trim()
                if (s.isEmpty()) return if (required) "$name is required" else null
                when (c.str("inputType")) {
                    "email" -> if (!EMAIL.matches(s)) return "Enter a valid email address"
                    "number" -> if (s.toDoubleOrNull() == null) return "Enter a number"
                }
                c.num("minLength")?.toInt()?.let { if (s.length < it) return "$name needs at least $it characters" }
                c.num("maxLength")?.toInt()?.let { if (s.length > it) return "$name allows at most $it characters" }
                val pattern = c.str("pattern")
                if (pattern.isNotEmpty() && s.length <= 500) {
                    val ok = try { Regex(pattern).matches(s) } catch (e: Exception) { true }
                    if (!ok) return "$name has an invalid format"
                }
            }
        }
        return null
    }

    /** Errors for every input under [scope], keyed by component id. */
    fun validateAll(scope: List<RcComponent>, valueOf: (RcComponent) -> Any?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (c in scope.flatMap { inputsIn(it) }) validate(c, valueOf(c))?.let { out[c.id] = it }
        return out
    }

    /** (label, display value) for every input and toggle button under [scope]. */
    fun summaryLines(scope: List<RcComponent>, valueOf: (RcComponent) -> Any?): List<Pair<String, String>> =
        scope.flatMap { statefulIn(it) }.map { labelOf(it) to displayValue(it, valueOf(it)) }

    fun formMessage(title: String, lines: List<Pair<String, String>>): String =
        (title.ifBlank { "Form" } + " submitted\n") + lines.joinToString("\n") { "${it.first}: ${it.second}" }

    /** Effects of pressing a button. A `toggle` button has no effect outside the UI (it only flips local state). */
    fun onButton(c: RcComponent): List<RcEffect> {
        val value = c.str("value").ifBlank { c.str("label") }
        return when (c.str("action", "send")) {
            "copy" -> listOf(RcEffect.Copy(value))
            "open" -> SafeUrl.link(value)?.let { listOf(RcEffect.Open(it)) } ?: emptyList()
            "toggle" -> emptyList()
            else -> listOf(RcEffect.Send(value))
        }
    }

    fun buttonLabel(c: RcComponent, on: Boolean): String = when {
        c.str("action") != "toggle" -> c.str("label")
        on -> c.str("labelOn").ifBlank { c.str("label") }
        else -> c.str("labelOff").ifBlank { c.str("label") }
    }
}
