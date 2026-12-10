package com.willykez.nexusforge.data.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The interactive pieces a reply may embed in a ```ui fenced block. The model only ever supplies DATA (JSON);
 * nothing in it is executed. Anything unknown, malformed or oversized is rejected (null) and the block is
 * shown as an ordinary code card instead.
 */
sealed interface UiSpec {
    data class Choices(val options: List<String>) : UiSpec
    data class Quiz(val question: String, val options: List<String>, val correct: Int, val explanation: String) : UiSpec
    data class Series(val name: String, val values: List<Double>)
    data class Chart(val kind: String, val title: String, val labels: List<String>, val series: List<Series>) : UiSpec
    data class Step(val title: String, val body: String)
    data class Steps(val title: String, val steps: List<Step>) : UiSpec
    data class Node(val id: String, val label: String)
    data class Edge(val from: String, val to: String, val label: String)
    data class Flow(val title: String, val nodes: List<Node>, val edges: List<Edge>) : UiSpec
    data class Callout(val tone: String, val title: String, val body: String) : UiSpec
    data class Expandable(val title: String, val body: String, val open: Boolean) : UiSpec
    /** kind: "radio" or "dropdown". [submit] non-null adds a button that sends "label: choice" as a message. */
    data class Pick(val kind: String, val label: String, val options: List<String>, val submit: String?) : UiSpec
    data class Slider(val label: String, val min: Double, val max: Double, val step: Double, val start: Double, val unit: String, val submit: String?) : UiSpec
    /** kind: "switch" or "checkbox". */
    data class Toggle(val kind: String, val label: String, val start: Boolean, val submit: String?) : UiSpec
    /** action: "send" (value becomes the user's next message), "copy" or "open" (value is a URL). */
    data class Button(val label: String, val action: String, val value: String) : UiSpec
}

object UiSpecParser {
    private const val MAX_JSON = 20_000

    fun parse(raw: String): UiSpec? {
        if (raw.isBlank() || raw.length > MAX_JSON) return null
        val root = try { Json.parseToJsonElement(raw.trim()) } catch (e: Exception) { return null }
        if (root !is JsonObject) return null
        return try { build(root) } catch (e: Exception) { null }
    }

    // ---- small, defensive accessors ---------------------------------------------------------
    private fun JsonObject.str(key: String, max: Int = 200): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.take(max)

    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun strings(a: JsonArray?, limit: Int, each: Int = 160): List<String> =
        a?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.takeIf { s -> s.isNotEmpty() }?.take(each) }?.take(limit).orEmpty()

    private fun build(o: JsonObject): UiSpec? {
        val submit = o.str("submit", 40)?.takeIf { it.isNotBlank() }
        return when (o.str("type")?.lowercase()) {
            "choices" -> strings(o.arr("options"), 8).takeIf { it.isNotEmpty() }?.let { UiSpec.Choices(it) }

            "quiz" -> {
                val q = o.str("question", 400)?.takeIf { it.isNotBlank() } ?: return null
                val opts = strings(o.arr("options"), 8)
                val correct = (o.num("correct") ?: o.num("correctAnswer"))?.toInt() ?: return null
                if (opts.size < 2 || correct !in opts.indices) return null
                UiSpec.Quiz(q, opts, correct, o.str("explanation", 800).orEmpty())
            }

            "chart" -> {
                val kind = o.str("kind")?.lowercase()?.takeIf { it in setOf("bar", "line", "pie") } ?: "bar"
                val labels = strings(o.arr("labels"), 24, 40)
                val series = o.arr("series")?.take(4)?.mapNotNull { s ->
                    val so = s as? JsonObject ?: return@mapNotNull null
                    val vals = so.arr("values")?.take(24)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.takeIf { d -> d.isFinite() } }.orEmpty()
                    if (vals.isEmpty()) null else UiSpec.Series(so.str("name", 40).orEmpty(), vals)
                }.orEmpty()
                if (series.isEmpty()) return null
                val n = series.maxOf { it.values.size }
                val fixed = (0 until n).map { labels.getOrNull(it) ?: "${it + 1}" }
                UiSpec.Chart(kind, o.str("title", 120).orEmpty(), fixed, series.map { UiSpec.Series(it.name, it.values) })
            }

            "steps" -> {
                val steps = o.arr("steps")?.take(12)?.mapNotNull { s ->
                    val so = s as? JsonObject ?: return@mapNotNull null
                    val t = so.str("title", 120)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    UiSpec.Step(t, so.str("body", 1200).orEmpty())
                }.orEmpty()
                if (steps.isEmpty()) null else UiSpec.Steps(o.str("title", 120).orEmpty(), steps)
            }

            "flow" -> {
                val nodes = o.arr("nodes")?.take(16)?.mapNotNull { n ->
                    val no = n as? JsonObject ?: return@mapNotNull null
                    val id = no.str("id", 40)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    UiSpec.Node(id, no.str("label", 60)?.takeIf { it.isNotBlank() } ?: id)
                }?.distinctBy { it.id }.orEmpty()
                if (nodes.isEmpty()) return null
                val ids = nodes.map { it.id }.toSet()
                val edges = o.arr("edges")?.take(32)?.mapNotNull { e ->
                    val eo = e as? JsonObject ?: return@mapNotNull null
                    val f = eo.str("from", 40); val t = eo.str("to", 40)
                    if (f == null || t == null || f !in ids || t !in ids || f == t) null else UiSpec.Edge(f, t, eo.str("label", 40).orEmpty())
                }.orEmpty()
                UiSpec.Flow(o.str("title", 120).orEmpty(), nodes, edges)
            }

            "callout" -> {
                val body = o.str("body", 1500).orEmpty()
                val title = o.str("title", 120).orEmpty()
                if (body.isBlank() && title.isBlank()) null
                else UiSpec.Callout(o.str("tone")?.lowercase()?.takeIf { it in setOf("info", "warning", "success", "error") } ?: "info", title, body)
            }

            "expandable", "details" -> {
                val title = o.str("title", 160)?.takeIf { it.isNotBlank() } ?: return null
                UiSpec.Expandable(title, o.str("body", 6000).orEmpty(), o.bool("open") ?: false)
            }

            "radio", "dropdown", "select" -> {
                val opts = strings(o.arr("options"), 12)
                if (opts.size < 2) null
                else UiSpec.Pick(if (o.str("type").equals("radio", true)) "radio" else "dropdown", o.str("label", 160).orEmpty(), opts, submit)
            }

            "slider" -> {
                val min = o.num("min") ?: 0.0
                val max = o.num("max") ?: return null
                if (max <= min) return null
                val step = (o.num("step") ?: 1.0).takeIf { it > 0 } ?: 1.0
                UiSpec.Slider(o.str("label", 160).orEmpty(), min, max, step, (o.num("default") ?: min).coerceIn(min, max), o.str("unit", 12).orEmpty(), submit)
            }

            "switch", "checkbox" -> {
                val label = o.str("label", 200)?.takeIf { it.isNotBlank() } ?: return null
                UiSpec.Toggle(if (o.str("type").equals("switch", true)) "switch" else "checkbox", label, o.bool("default") ?: false, submit)
            }

            "button" -> {
                val label = o.str("label", 60)?.takeIf { it.isNotBlank() } ?: return null
                val action = o.str("action")?.lowercase()?.takeIf { it in setOf("send", "copy", "open") } ?: "send"
                val value = o.str("value", 2000) ?: o.str("text", 2000) ?: o.str("url", 2000) ?: label
                if (action == "open" && UrlPolicy.safe(value) == null) null else UiSpec.Button(label, action, value)
            }

            else -> null
        }
    }
}

/** Only these URL schemes are ever opened from a reply. */
object UrlPolicy {
    fun safe(raw: String): String? {
        val u = raw.trim()
        if (u.isEmpty() || u.length > 2000 || u.any { it.isWhitespace() || it.code < 32 }) return null
        val scheme = u.substringBefore(':', "").lowercase()
        if (scheme !in setOf("http", "https", "mailto")) return null
        if (scheme != "mailto" && !u.substringAfter("://", "").let { it.isNotEmpty() && it[0] != '/' }) return null
        return u
    }
}

/** Longest-path layering for the flow diagram. Edges that would form a cycle are ignored for layering only. */
object FlowLayout {
    fun layers(nodes: List<UiSpec.Node>, edges: List<UiSpec.Edge>): List<List<UiSpec.Node>> {
        val level = HashMap<String, Int>().apply { nodes.forEach { put(it.id, 0) } }
        repeat(nodes.size) {
            var changed = false
            for (e in edges) {
                val want = (level[e.from] ?: 0) + 1
                if (want > (level[e.to] ?: 0) && want < nodes.size) { level[e.to] = want; changed = true }
            }
            if (!changed) return@repeat
        }
        return nodes.groupBy { level[it.id] ?: 0 }.toSortedMap().values.toList()
    }
}
