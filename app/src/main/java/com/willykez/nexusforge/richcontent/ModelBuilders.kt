package com.willykez.nexusforge.richcontent

/**
 * Turns the many shapes a model may send for charts, quizzes, diagrams and galleries into ONE canonical typed
 * model each. This is what makes "line and pie payloads are not consistently recognized" go away: every
 * accepted shape ends up in [ChartModel].
 */
object ModelBuilders {
    private const val MAX_POINTS = 24
    private const val MAX_SERIES = 6
    private const val MAX_VIEWS = 8

    private fun Jv?.text(max: Int = 200): String? = when (this) {
        is Jv.Str -> s.trim().take(max)
        is Jv.Num -> if (n == n.toLong().toDouble()) n.toLong().toString() else n.toString()
        else -> null
    }?.takeIf { it.isNotEmpty() }

    private fun Jv.Obj.first(vararg keys: String): Jv? = keys.firstNotNullOfOrNull { map[it] }
    private fun Jv?.numbers(): List<Double>? = (this as? Jv.Arr)?.items?.mapNotNull { (it as? Jv.Num)?.n?.takeIf { d -> d.isFinite() } ?: (it as? Jv.Str)?.s?.toDoubleOrNull() }?.take(MAX_POINTS)
    private fun Jv?.labels(): List<String>? = (this as? Jv.Arr)?.items?.map { it.text(40) ?: "" }?.take(MAX_POINTS)

    // ---- charts --------------------------------------------------------------------------------------

    fun chart(raw: Map<String, Jv>, kindIn: String, title: String, unit: String): ChartModel? {
        val o = Jv.Obj(raw)
        val kind = (o.first("kind", "chartType", "chart_type", "style") as? Jv.Str)?.s?.lowercase()?.takeIf { it in ChartKinds.ALL } ?: kindIn
        val views = ArrayList<ChartDataset>()
        val viewSource = (o.map["views"] as? Jv.Arr)?.items
            ?: (o.map["datasets"] as? Jv.Arr)?.items?.takeIf { it.isNotEmpty() && it.all { d -> d is Jv.Obj && (d.map.containsKey("series") || d.map.containsKey("labels")) } }
        if (viewSource != null) {
            for (v in viewSource.take(MAX_VIEWS)) {
                val vo = v as? Jv.Obj ?: continue
                single(vo, o)?.let { views += it.copy(name = vo.first("name", "label", "title").text(60) ?: "View ${views.size + 1}") }
            }
        } else {
            single(o, o)?.let { views += it.copy(name = "") }
        }
        if (views.isEmpty()) return null
        return ChartModel(kind, title.ifBlank { (o.first("title") as? Jv.Str)?.s.orEmpty() }, unit, views)
    }

    /** One set of labels + series out of [o]; falls back to [parent] for labels when [o] has none. */
    private fun single(o: Jv.Obj, parent: Jv.Obj): ChartDataset? {
        var labels = o.first("labels", "categories", "x", "xLabels", "months")?.let { (it as? Jv.Arr)?.let { _ -> it.labels() } }
            ?: parent.first("labels", "categories", "x", "xLabels", "months")?.labels()
        val series = ArrayList<ChartSeries>()

        fun addSeriesList(items: List<Jv>) {
            for ((i, it) in items.withIndex()) {
                if (series.size >= MAX_SERIES) break
                when (it) {
                    is Jv.Obj -> {
                        val vals = it.first("values", "data", "y", "points").numbers() ?: continue
                        if (vals.isNotEmpty()) series += ChartSeries(it.first("name", "label", "title").text(40) ?: "Series ${i + 1}", vals)
                    }
                    is Jv.Arr -> it.numbers()?.takeIf { v -> v.isNotEmpty() }?.let { v -> series += ChartSeries("Series ${i + 1}", v) }
                    else -> {}
                }
            }
        }

        val seriesNode = o.first("series") as? Jv.Arr
        val datasetsNode = (o.map["datasets"] as? Jv.Arr)?.takeIf { seriesNode == null }
        when {
            seriesNode != null -> addSeriesList(seriesNode.items)
            datasetsNode != null -> addSeriesList(datasetsNode.items)
            else -> {
                val data = o.first("data", "values", "items", "slices", "points")
                when (data) {
                    is Jv.Obj -> { // {"A": 3, "B": 5}
                        val keys = data.map.keys.toList().take(MAX_POINTS)
                        val vals = keys.mapNotNull { (data.map[it] as? Jv.Num)?.n }
                        if (vals.size == keys.size && vals.isNotEmpty()) { labels = keys; series += ChartSeries(o.first("name", "label").text(40) ?: "", vals) }
                    }
                    is Jv.Arr -> {
                        if (data.items.isNotEmpty() && data.items.all { it is Jv.Obj }) { // [{"label":"A","value":3}]
                            val l = ArrayList<String>(); val v = ArrayList<Double>()
                            for ((i, it) in data.items.take(MAX_POINTS).withIndex()) {
                                it as Jv.Obj
                                val value = it.first("value", "y", "count", "amount", "percentage", "percent").let { x -> (x as? Jv.Num)?.n ?: (x as? Jv.Str)?.s?.toDoubleOrNull() } ?: continue
                                l += it.first("label", "name", "x", "category").text(40) ?: "${i + 1}"; v += value
                            }
                            if (v.isNotEmpty()) { labels = l; series += ChartSeries("", v) }
                        } else data.numbers()?.takeIf { it.isNotEmpty() }?.let { series += ChartSeries(o.first("name", "label").text(40) ?: "", it) }
                    }
                    else -> {}
                }
            }
        }
        if (series.isEmpty()) return null
        val n = series.maxOf { it.values.size }
        val fixed = (0 until n).map { labels?.getOrNull(it)?.takeIf { l -> l.isNotEmpty() } ?: "${it + 1}" }
        return ChartDataset("", fixed, series)
    }

    // ---- quiz ----------------------------------------------------------------------------------------

    fun quiz(raw: Map<String, Jv>, warn: (String) -> Unit): QuizModel? {
        val o = Jv.Obj(raw)
        val items: List<Jv> = (o.first("questions", "items") as? Jv.Arr)?.items ?: if (o.map.containsKey("question") || o.map.containsKey("prompt")) listOf(o) else emptyList()
        val out = ArrayList<QuizQuestion>()
        for ((i, it) in items.take(30).withIndex()) {
            val q = it as? Jv.Obj ?: continue
            val prompt = q.first("question", "prompt", "q", "text").text(400)
            val opts = (q.first("options", "choices", "answers") as? Jv.Arr)?.items?.mapNotNull { x -> (x as? Jv.Obj)?.first("text", "label", "value").text(160) ?: x.text(160) }?.take(8).orEmpty()
            val correct = correctIndex(q.first("correct", "correctIndex", "correctAnswer", "answer", "correct_answer"), opts)
            if (prompt == null || opts.size < 2 || correct == null) { warn("question ${i + 1} dropped (needs prompt, 2+ options, valid correct answer)"); continue }
            out += QuizQuestion(prompt, opts, correct, q.first("explanation", "rationale", "feedback").text(800).orEmpty())
        }
        if (out.isEmpty()) return null
        return QuizModel((o.first("title") as? Jv.Str)?.s?.trim()?.take(120).orEmpty(), out)
    }

    private fun correctIndex(v: Jv?, opts: List<String>): Int? {
        val idx = when (v) {
            is Jv.Num -> v.n.toInt()
            is Jv.Str -> {
                val t = v.s.trim()
                t.toIntOrNull()
                    ?: opts.indexOfFirst { it.equals(t, true) }.takeIf { it >= 0 }
                    ?: if (t.length == 1 && t[0].uppercaseChar() in 'A'..'H') t[0].uppercaseChar() - 'A' else null
            }
            else -> null
        }
        return idx?.takeIf { it in opts.indices }
    }

    // ---- diagrams ------------------------------------------------------------------------------------

    private val NODE_KINDS = setOf("router", "switch", "server", "pc", "cloud", "device", "firewall", "default")

    fun diagram(raw: Map<String, Jv>, title: String, network: Boolean, warn: (String) -> Unit): DiagramModel? {
        val o = Jv.Obj(raw)
        val nodes = ArrayList<DNode>()
        val edges = ArrayList<DEdge>()
        val stepList = (o.map["steps"] as? Jv.Arr)?.items
        val nodeItems = (o.first("nodes", "devices") as? Jv.Arr)?.items
        if (nodeItems != null) {
            for (it in nodeItems.take(24)) {
                val (id, label, kind) = when (it) {
                    is Jv.Obj -> {
                        val id = it.first("id", "name", "label").text(40) ?: continue
                        Triple(id, it.first("label", "name").text(60) ?: id, it.first("kind", "type", "group").text(20)?.lowercase() ?: "default")
                    }
                    else -> { val t = it.text(60) ?: continue; Triple(t, t, "default") }
                }
                if (nodes.none { n -> n.id == id }) nodes += DNode(id, label, if (kindOk(kind)) kind else "default")
            }
        } else if (stepList != null) { // flow from a plain list of step labels, chained in order
            stepList.take(24).forEachIndexed { i, it -> val t = (it as? Jv.Obj)?.first("label", "title", "name").text(60) ?: it.text(60) ?: return@forEachIndexed; nodes += DNode("n$i", t, "default") }
            for (i in 0 until nodes.size - 1) edges += DEdge(nodes[i].id, nodes[i + 1].id, "")
        }
        if (nodes.isEmpty()) return null
        val ids = nodes.map { it.id }.toSet()
        val labelToId = nodes.associate { it.label to it.id }
        for (it in ((o.first("edges", "links", "connections") as? Jv.Arr)?.items ?: emptyList()).take(48)) {
            val (f, t, l) = when (it) {
                is Jv.Obj -> Triple(it.first("from", "source", "a").text(40), it.first("to", "target", "b").text(40), it.first("label", "name").text(40).orEmpty())
                is Jv.Arr -> Triple(it.items.getOrNull(0).text(40), it.items.getOrNull(1).text(40), "")
                else -> continue
            }
            val from = f?.let { x -> if (x in ids) x else labelToId[x] }
            val to = t?.let { x -> if (x in ids) x else labelToId[x] }
            if (from == null || to == null || from == to) { warn("edge dropped (unknown or identical endpoints)"); continue }
            edges += DEdge(from, to, l)
        }
        return DiagramModel(title.ifBlank { (o.first("title") as? Jv.Str)?.s.orEmpty() }, nodes, edges)
    }

    private fun kindOk(k: String) = k in NODE_KINDS

    // ---- stats / timeline / table ----------------------------------------------------------------

    fun stats(raw: Map<String, Jv>, title: String): StatsModel? {
        val o = Jv.Obj(raw)
        val items = ((o.first("items", "stats", "metrics", "kpis") as? Jv.Arr)?.items ?: emptyList()).take(12).mapNotNull {
            val io = it as? Jv.Obj ?: return@mapNotNull null
            val value = io.first("value", "number", "amount").text(40) ?: return@mapNotNull null
            val label = io.first("label", "title", "name").text(60) ?: return@mapNotNull null
            StatItem(label, value, io.first("delta", "change", "trend").text(24).orEmpty(), io.first("caption", "note", "description").text(80).orEmpty())
        }
        return items.takeIf { it.isNotEmpty() }?.let { StatsModel(title, it) }
    }

    fun timeline(raw: Map<String, Jv>, title: String): TimelineModel? {
        val o = Jv.Obj(raw)
        val items = ((o.first("items", "events", "steps") as? Jv.Arr)?.items ?: emptyList()).take(24).mapNotNull {
            when (it) {
                is Jv.Obj -> TimelineItem(
                    it.first("title", "label", "name", "event").text(120) ?: return@mapNotNull null,
                    it.first("body", "description", "text", "detail").text(600).orEmpty(),
                    it.first("time", "date", "when", "year").text(40).orEmpty(),
                    it.first("status", "state").text(20)?.lowercase().orEmpty()
                )
                is Jv.Str -> TimelineItem(it.s.take(120), "", "", "")
                else -> null
            }
        }
        return items.takeIf { it.isNotEmpty() }?.let { TimelineModel(title, it) }
    }

    /** rows may be arrays of cells or objects keyed by header; columns may be strings or {label|name|key}. */
    fun table(raw: Map<String, Jv>, title: String): TableModel? {
        val o = Jv.Obj(raw)
        val colNodes = (o.first("columns", "headers", "header") as? Jv.Arr)?.items.orEmpty().take(12)
        val keys = ArrayList<String>(); val headers = ArrayList<String>(); val align = ArrayList<String>()
        for (c in colNodes) when (c) {
            is Jv.Obj -> { val h = c.first("label", "title", "name", "key").text(60) ?: continue; headers += h; keys += c.first("key", "id", "name", "label").text(60) ?: h; align += c.first("align").text(8)?.lowercase()?.takeIf { it in setOf("left", "center", "right") } ?: "left" }
            else -> { val h = c.text(60) ?: continue; headers += h; keys += h; align += "left" }
        }
        val rowNodes = (o.first("rows", "data", "items") as? Jv.Arr)?.items.orEmpty().take(200)
        if (headers.isEmpty() && rowNodes.firstOrNull() is Jv.Obj) { // derive headers from the first object row
            (rowNodes.first() as Jv.Obj).map.keys.take(12).forEach { headers += it; keys += it; align += "left" }
        }
        if (headers.isEmpty()) return null
        val rows = rowNodes.mapNotNull { r ->
            when (r) {
                is Jv.Arr -> headers.indices.map { r.items.getOrNull(it).text(300).orEmpty() }
                is Jv.Obj -> keys.map { k -> r.map[k].text(300).orEmpty() }
                else -> null
            }
        }
        if (rows.isEmpty()) return null
        // right-align numeric-looking columns unless told otherwise
        val finalAlign = align.mapIndexed { i, a -> if (a == "left" && rows.all { it[i].isBlank() || TableOps.number(it[i]) != null } && rows.any { it[i].isNotBlank() }) "right" else a }
        return TableModel(title, headers, rows, finalAlign)
    }

    // ---- gallery -------------------------------------------------------------------------------------

    fun gallery(raw: Map<String, Jv>, title: String): GalleryModel? {
        val o = Jv.Obj(raw)
        val imgs = ((o.first("images", "items", "photos") as? Jv.Arr)?.items ?: emptyList()).take(24).mapNotNull {
            when (it) {
                is Jv.Obj -> SafeUrl.image(it.first("url", "src", "image").text(2000) ?: return@mapNotNull null)?.let { u ->
                    ImageItem(u, it.first("alt", "label").text(200).orEmpty(), it.first("caption", "title", "description").text(300).orEmpty())
                }
                is Jv.Str -> SafeUrl.image(it.s)?.let { u -> ImageItem(u, "", "") }
                else -> null
            }
        }
        return imgs.takeIf { it.isNotEmpty() }?.let { GalleryModel(title, it) }
    }
}
