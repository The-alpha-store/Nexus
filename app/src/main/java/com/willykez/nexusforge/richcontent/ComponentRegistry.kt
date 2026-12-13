package com.willykez.nexusforge.richcontent

enum class Kind { STR, TEXT, NUM, BOOL, STRS, LIST }

class PropDef(
    val name: String,
    val kind: Kind,
    val required: Boolean = false,
    val max: Int = 200,
    val enum: List<String>? = null,
    val aliases: List<String> = emptyList()
)

/** What a `check` hook sees while a component is validated. */
class CheckCtx(val type: String, val raw: Map<String, Jv>, val props: MutableMap<String, Jv>, private val sink: MutableList<RcIssue>, val path: String) {
    var data: Any? = null
    var failed = false
    fun fatal(msg: String) { failed = true; sink += RcIssue(path, msg, true) }
    fun warn(msg: String) { sink += RcIssue(path, msg, false) }
}

class ComponentSpec(
    val type: String,
    val props: List<PropDef> = emptyList(),
    /** null = no children. "*" = any component except `step`; "step" = only steps. */
    val children: Set<String>? = null,
    val bodyExpands: Boolean = false,
    val check: ((CheckCtx) -> Unit)? = null
)

/** Extra properties a legacy / alternative type name implies, e.g. "line_chart" = chart with kind=line. */
class TypeAlias(val canonical: String, val extra: Map<String, Jv> = emptyMap())

/**
 * The one registry of component types (schema v1). Every feature — chat, forms, quizzes, charts — validates
 * against the entries here; there is no second schema for the same component.
 */
object ComponentRegistry {
    private fun s(n: String, req: Boolean = false, max: Int = 200, vararg alias: String) = PropDef(n, Kind.STR, req, max, aliases = alias.toList())
    private fun t(n: String, req: Boolean = false, vararg alias: String) = PropDef(n, Kind.TEXT, req, 8000, aliases = alias.toList())
    private fun b(n: String, vararg alias: String) = PropDef(n, Kind.BOOL, aliases = alias.toList())
    private fun n(n: String, vararg alias: String) = PropDef(n, Kind.NUM, aliases = alias.toList())
    private fun e(n: String, vararg values: String) = PropDef(n, Kind.STR, enum = values.toList())
    private fun l(n: String, vararg alias: String) = PropDef(n, Kind.LIST, aliases = alias.toList())
    private fun ss(n: String, req: Boolean = false, vararg alias: String) = PropDef(n, Kind.STRS, req, aliases = alias.toList())

    private val submit = s("submit", max = 40)
    private val required = b("required")

    val aliases: Map<String, TypeAlias> = buildMap {
        put("details", TypeAlias("expandable")); put("accordion", TypeAlias("expandable")); put("collapsible", TypeAlias("expandable"))
        put("select", TypeAlias("dropdown")); put("toggle", TypeAlias("switch")); put("radio_group", TypeAlias("radio")); put("radiogroup", TypeAlias("radio"))
        put("input", TypeAlias("textinput")); put("text_input", TypeAlias("textinput")); put("textfield", TypeAlias("textinput"))
        put("date", TypeAlias("datepicker")); put("date_picker", TypeAlias("datepicker"))
        put("multistep_form", TypeAlias("form")); put("multi_step_form", TypeAlias("form")); put("wizard", TypeAlias("form"))
        put("flowchart", TypeAlias("flow")); put("network_diagram", TypeAlias("network")); put("topology", TypeAlias("network"))
        put("multiplexer", TypeAlias("mux")); put("demultiplexer", TypeAlias("demux"))
        put("panel", TypeAlias("group")); put("container", TypeAlias("group")); put("card", TypeAlias("group"))
        put("progressbar", TypeAlias("progress")); put("progress_bar", TypeAlias("progress"))
        put("images", TypeAlias("gallery")); put("image_gallery", TypeAlias("gallery"))
        put("grid", TypeAlias("columns")); put("kpi", TypeAlias("stats")); put("metrics", TypeAlias("stats"))
        put("data_table", TypeAlias("table")); put("datatable", TypeAlias("table")); put("badges", TypeAlias("chips")); put("tags", TypeAlias("chips"))
        for (k in ChartKinds.ALL) {
            put("${k}_chart", TypeAlias("chart", mapOf("kind" to Jv.Str(k))))
            put("${k}chart", TypeAlias("chart", mapOf("kind" to Jv.Str(k))))
        }
    }

    val specs: Map<String, ComponentSpec> = listOf(
        ComponentSpec("text", listOf(t("markdown", true, "text", "content", "body"))),
        ComponentSpec("callout", listOf(e("tone", "info", "warning", "success", "error"), s("title", max = 120), t("body", false, "text", "content"))),
        ComponentSpec("choices", listOf(ss("options", true))) { c ->
            val o = c.props["options"]; if (o !is Jv.Arr || o.items.isEmpty()) c.fatal("choices needs at least one option")
        },
        ComponentSpec("button", listOf(s("label", true, 60), e("action", "send", "copy", "open", "toggle"), s("value", false, 2000, "text", "url"), s("labelOn", max = 60), s("labelOff", max = 60), s("name", max = 60), s("stateOn", max = 30), s("stateOff", max = 30))) { c ->
            if ((c.props["action"] as? Jv.Str)?.s == "open" && SafeUrl.link((c.props["value"] as? Jv.Str)?.s ?: "") == null) c.fatal("open button needs an http, https or mailto URL")
        },
        ComponentSpec("switch", listOf(s("label", true, 200), b("default", "value", "checked", "selected"), required, submit)),
        ComponentSpec("checkbox", listOf(s("label", true, 200), b("default", "value", "checked", "selected"), required, submit)),
        ComponentSpec("radio", listOf(s("label", max = 160), ss("options", true), s("default", false, 160, "value", "selected"), required, submit), check = ::checkPick),
        ComponentSpec("dropdown", listOf(s("label", max = 160), ss("options", true), s("default", false, 160, "value", "selected"), s("placeholder", max = 60), required, submit), check = ::checkPick),
        ComponentSpec("slider", listOf(s("label", max = 160), n("min"), PropDef("max", Kind.NUM, true), n("step"), n("default", "value"), s("unit", max = 12), submit), check = ::checkSlider),
        ComponentSpec("textinput", listOf(s("label", max = 160), s("placeholder", max = 120), e("inputType", "text", "email", "number", "password", "multiline"), required, s("pattern", max = 200), n("minLength"), n("maxLength"), s("default", false, 500, "value"), submit)),
        ComponentSpec("datepicker", listOf(s("label", max = 160), required, s("default", false, 10, "value"), submit)) { c ->
            val d = (c.props["default"] as? Jv.Str)?.s
            if (d != null && !Regex("""\d{4}-\d{2}-\d{2}""").matches(d)) { c.props.remove("default"); c.warn("default date must be yyyy-MM-dd") }
        },
        ComponentSpec("progress", listOf(s("label", max = 120), n("value"), n("max"), b("indeterminate"))),
        ComponentSpec("expandable", listOf(s("title", true, 160), t("body"), b("open")), children = setOf("*"), bodyExpands = true),
        ComponentSpec("group", listOf(s("title", max = 160), t("body")), children = setOf("*"), bodyExpands = true),
        ComponentSpec("step", listOf(s("title", true, 120), t("body")), children = setOf("*"), bodyExpands = true),
        ComponentSpec("steps", listOf(s("title", max = 120), l("steps")), children = setOf("step"), check = ::checkSteps),
        ComponentSpec("form", listOf(s("title", max = 120), s("submitLabel", max = 40), s("summaryTitle", max = 80), e("onSubmit", "local", "send"), l("steps")), children = setOf("*", "step"), check = ::checkSteps),
        ComponentSpec("summary", listOf(s("title", max = 80), ss("of"))),
        ComponentSpec("quiz", listOf(s("title", max = 120)), check = ::checkQuiz),
        ComponentSpec("chart", listOf(e("kind", *ChartKinds.ALL.toTypedArray()), s("title", max = 120), s("unit", max = 12)), check = ::checkChart),
        ComponentSpec("flow", listOf(s("title", max = 120)), check = { c -> checkDiagram(c, false) }),
        ComponentSpec("network", listOf(s("title", max = 120)), check = { c -> checkDiagram(c, true) }),
        ComponentSpec("columns", listOf(s("title", max = 120), n("count"), n("minWidth")), children = setOf("*")),
        ComponentSpec("tabs", listOf(s("title", max = 120), l("tabs")), children = setOf("tab")),
        ComponentSpec("tab", listOf(s("title", true, 40), t("body")), children = setOf("*"), bodyExpands = true),
        ComponentSpec("stats", listOf(s("title", max = 120)), check = ::checkStats),
        ComponentSpec("timeline", listOf(s("title", max = 120)), check = ::checkTimeline),
        ComponentSpec("table", listOf(s("title", max = 120), b("sortable"), b("searchable")), check = ::checkTable),
        ComponentSpec("chips", listOf(ss("items", true), e("tone", "neutral", "info", "success", "warning", "error"), s("title", max = 80))) { c ->
            if ((c.props["items"] as? Jv.Arr)?.items.isNullOrEmpty()) c.fatal("chips needs at least one item")
        },
        ComponentSpec("image", listOf(s("url", true, 2000, "src", "image"), s("alt", false, 200, "label"), s("caption", false, 300, "title"))) { c ->
            if (SafeUrl.image((c.props["url"] as? Jv.Str)?.s ?: "") == null) c.fatal("image needs an http or https URL")
        },
        ComponentSpec("gallery", listOf(s("title", max = 120)), check = ::checkGallery),
        ComponentSpec("demux", listOf(s("title", max = 120), b("autoDemo"))),
        ComponentSpec("mux", listOf(s("title", max = 120), b("autoDemo")))
    ).associateBy { it.type }

    fun resolve(rawType: String): Pair<ComponentSpec, Map<String, Jv>>? {
        val key = rawType.trim().lowercase()
        specs[key]?.let { return it to emptyMap() }
        val a = aliases[key] ?: return null
        return specs[a.canonical]?.let { it to a.extra }
    }

    // ---- per-type checks ---------------------------------------------------------------------------

    private fun checkPick(c: CheckCtx) {
        val opts = (c.props["options"] as? Jv.Arr)?.items?.size ?: 0
        if (opts < 2) c.fatal("${c.type} needs at least two options")
        val d = (c.props["default"] as? Jv.Str)?.s
        if (d != null && (c.props["options"] as? Jv.Arr)?.items?.none { (it as? Jv.Str)?.s == d } == true) { c.props.remove("default"); c.warn("default is not one of the options") }
    }

    private fun checkSlider(c: CheckCtx) {
        val min = (c.props["min"] as? Jv.Num)?.n ?: 0.0
        val max = (c.props["max"] as? Jv.Num)?.n ?: return c.fatal("slider needs max")
        if (max <= min) return c.fatal("slider max must be greater than min")
        val step = (c.props["step"] as? Jv.Num)?.n?.takeIf { it > 0 } ?: 1.0
        val def = ((c.props["default"] as? Jv.Num)?.n ?: min).coerceIn(min, max)
        c.props["min"] = Jv.Num(min); c.props["max"] = Jv.Num(max); c.props["step"] = Jv.Num(step); c.props["default"] = Jv.Num(def)
    }

    /** Legacy `steps:[{title, body}]` becomes `step` children; handled by the validator through [stepsFromProps]. */
    private fun checkSteps(c: CheckCtx) {}

    private fun checkQuiz(c: CheckCtx) {
        val warn = { m: String -> c.warn(m) }
        val qs = ModelBuilders.quiz(c.raw, warn)
        if (qs == null) c.fatal("quiz needs questions with at least two options and a valid correct answer") else c.data = qs
    }

    private fun checkChart(c: CheckCtx) {
        val kind = (c.props["kind"] as? Jv.Str)?.s ?: "bar"
        val m = ModelBuilders.chart(c.raw, kind, (c.props["title"] as? Jv.Str)?.s ?: "", (c.props["unit"] as? Jv.Str)?.s ?: "")
        if (m == null) c.fatal("chart needs numeric series (labels + values)") else { c.data = m; c.props["kind"] = Jv.Str(m.kind) }
    }

    private fun checkDiagram(c: CheckCtx, network: Boolean) {
        val warn = { m: String -> c.warn(m) }
        val m = ModelBuilders.diagram(c.raw, (c.props["title"] as? Jv.Str)?.s ?: "", network, warn)
        if (m == null) c.fatal("${c.type} needs nodes") else c.data = m
    }

    private fun checkStats(c: CheckCtx) {
        val m = ModelBuilders.stats(c.raw, (c.props["title"] as? Jv.Str)?.s ?: "")
        if (m == null) c.fatal("stats needs items with a label and a value") else c.data = m
    }

    private fun checkTimeline(c: CheckCtx) {
        val m = ModelBuilders.timeline(c.raw, (c.props["title"] as? Jv.Str)?.s ?: "")
        if (m == null) c.fatal("timeline needs items with a title") else c.data = m
    }

    private fun checkTable(c: CheckCtx) {
        val m = ModelBuilders.table(c.raw, (c.props["title"] as? Jv.Str)?.s ?: "")
        if (m == null) c.fatal("table needs headers and at least one row") else c.data = m
    }

    private fun checkGallery(c: CheckCtx) {
        val m = ModelBuilders.gallery(c.raw, (c.props["title"] as? Jv.Str)?.s ?: "")
        if (m == null) c.fatal("gallery needs at least one http(s) image") else c.data = m
    }
}
