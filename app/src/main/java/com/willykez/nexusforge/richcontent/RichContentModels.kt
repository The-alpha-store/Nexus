package com.willykez.nexusforge.richcontent

/** Version of the single component schema every AI-generated interactive component uses. */
object RcSchema {
    const val VERSION = 1
    val SUPPORTED_VERSIONS = setOf(1)
    /** Only these fence languages carry component payloads. A ```json fence is always ordinary code. */
    val FENCE_LANGS = setOf("ui", "component", "nexus-ui")
    fun isComponentFence(lang: String?): Boolean = lang != null && lang.lowercase() in FENCE_LANGS
}

/**
 * One validated component. [id] is unique inside its fence (author-supplied or generated "type-N", in document
 * order, so it is stable while a message streams). The full state key is built from message id + fence key + [id].
 * [data] holds the typed model for components that need one (quiz, chart, diagram, images).
 */
data class RcComponent(
    val type: String,
    val version: Int,
    val id: String,
    val props: Map<String, Jv>,
    val children: List<RcComponent> = emptyList(),
    val data: Any? = null
) {
    fun str(key: String, default: String = ""): String = (props[key] as? Jv.Str)?.s ?: default
    fun num(key: String): Double? = (props[key] as? Jv.Num)?.n
    fun bool(key: String, default: Boolean = false): Boolean = (props[key] as? Jv.Bool)?.b ?: default
    fun strings(key: String): List<String> = (props[key] as? Jv.Arr)?.items?.mapNotNull { (it as? Jv.Str)?.s } ?: emptyList()

    /** This component and every descendant, depth first. */
    fun walk(): Sequence<RcComponent> = sequence {
        yield(this@RcComponent)
        for (c in children) yieldAll(c.walk())
    }

    /** Components that hold a user-editable value. */
    val isInput: Boolean get() = type in RcTypes.INPUTS

    /** A `toggle` button keeps an on/off state of its own (e.g. Connect / Disconnect). */
    val isToggleButton: Boolean get() = type == "button" && str("action") == "toggle"

    /** Inputs and toggle buttons: everything a live summary can report on. */
    val isStateful: Boolean get() = isInput || isToggleButton
}

object RcTypes {
    /** Child types that are only valid inside one particular parent. */
    val CHILD_OF = mapOf("step" to setOf("steps", "form"), "tab" to setOf("tabs"))
    val INPUTS = setOf("switch", "checkbox", "radio", "dropdown", "slider", "textinput", "datepicker")
}

data class RcIssue(val path: String, val message: String, val fatal: Boolean)

sealed interface RcParse {
    data class Ok(val component: RcComponent, val warnings: List<RcIssue> = emptyList()) : RcParse
    /** The fence is still open (streaming): nothing is rendered yet; [typeHint] names what is coming. */
    data class Streaming(val typeHint: String?) : RcParse
    data class Invalid(val issues: List<RcIssue>, val raw: String, val typeHint: String?) : RcParse
}

/** A top-level piece of an assistant message. */
sealed interface RcBlock {
    data class Markdown(val text: String) : RcBlock
    data class Code(val language: String?, val code: String, val open: Boolean) : RcBlock
    /** [key] is the fence's position among component fences in the message ("c0", "c1"…). */
    data class Component(val key: String, val parse: RcParse, val raw: String = "") : RcBlock
}

// ---- typed models ------------------------------------------------------------------------------

data class QuizQuestion(val prompt: String, val options: List<String>, val correct: Int, val explanation: String)
data class QuizModel(val title: String, val questions: List<QuizQuestion>)

data class ChartSeries(val name: String, val values: List<Double>)
data class ChartDataset(val name: String, val labels: List<String>, val series: List<ChartSeries>)
data class ChartModel(val kind: String, val title: String, val unit: String, val datasets: List<ChartDataset>)

data class DNode(val id: String, val label: String, val kind: String)
data class DEdge(val from: String, val to: String, val label: String)
data class DiagramModel(val title: String, val nodes: List<DNode>, val edges: List<DEdge>)

data class StatItem(val label: String, val value: String, val delta: String, val caption: String)
data class StatsModel(val title: String, val items: List<StatItem>)

data class TimelineItem(val title: String, val body: String, val time: String, val status: String)
data class TimelineModel(val title: String, val items: List<TimelineItem>)

/** [align] is "left" | "center" | "right" per column; cells are Markdown inline text. */
data class TableModel(val title: String, val headers: List<String>, val rows: List<List<String>>, val align: List<String>)

data class ImageItem(val url: String, val alt: String, val caption: String)
data class GalleryModel(val title: String, val images: List<ImageItem>)

/** Only these URL schemes are ever opened or loaded from a reply. */
object SafeUrl {
    fun link(raw: String): String? {
        val u = raw.trim()
        if (u.isEmpty() || u.length > 2000 || u.any { it.isWhitespace() || it.code < 32 }) return null
        val scheme = u.substringBefore(':', "").lowercase()
        if (scheme !in setOf("http", "https", "mailto")) return null
        if (scheme != "mailto" && !u.substringAfter("://", "").let { it.isNotEmpty() && it[0] != '/' }) return null
        return u
    }

    /** Images load over http(s) only. */
    fun image(raw: String): String? = link(raw)?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
}
