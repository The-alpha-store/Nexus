package com.willykez.nexusforge.richcontent

data class ValidationResult(val component: RcComponent?, val issues: List<RcIssue>)

/**
 * Validates a JSON tree against [ComponentRegistry] and produces [RcComponent]s. Unknown properties are dropped,
 * text is length-capped, URLs are checked, ids are made unique, nesting and size are bounded. A bad CHILD becomes
 * an `invalid` placeholder (so the rest of a form still renders); a bad ROOT yields no component.
 */
object ComponentValidator {
    const val MAX_DEPTH = 5
    const val MAX_NODES = 200
    private val ID_OK = Regex("^[A-Za-z0-9_.:-]{1,64}$")

    fun validate(root: Jv): ValidationResult {
        val run = Run()
        val obj = when {
            root is Jv.Obj && root.str("type") != null -> root
            root is Jv.Obj && (root.map["components"] is Jv.Arr || root.map["children"] is Jv.Arr) -> Jv.Obj(mapOf("type" to Jv.Str("group")) + root.map)
            root is Jv.Arr -> Jv.Obj(mapOf("type" to Jv.Str("group"), "children" to root))
            else -> return ValidationResult(null, listOf(RcIssue("$", "payload must be an object with a \"type\"", true)))
        }
        val c = run.node(obj, "$", 0, null)
        return ValidationResult(c, run.issues)
    }

    private class Run {
        val issues = ArrayList<RcIssue>()
        var seq = 0
        var nodes = 0
        val used = HashSet<String>()

        fun uniqueId(explicit: String?, type: String): String {
            val base = explicit?.takeIf { ID_OK.matches(it) } ?: "$type-${seq}"
            seq++
            var id = base; var k = 2
            while (!used.add(id)) { id = "$base~$k"; k++ }
            return id
        }

        fun invalid(path: String, rawType: String?, msg: String, depthNote: Boolean = false): RcComponent {
            issues += RcIssue(path, msg, false)
            return RcComponent("invalid", RcSchema.VERSION, uniqueId(null, "invalid"), mapOf("message" to Jv.Str(msg), "rawType" to Jv.Str(rawType.orEmpty())))
        }

        fun node(o: Jv.Obj, path: String, depth: Int, parentType: String?): RcComponent? {
            val isRoot = depth == 0
            fun bad(msg: String): RcComponent? {
                if (isRoot) { issues += RcIssue(path, msg, true); return null }
                return invalid(path, o.str("type"), msg)
            }
            if (++nodes > MAX_NODES) return bad("too many components (max $MAX_NODES)")
            if (depth > MAX_DEPTH) return bad("components nested too deeply (max $MAX_DEPTH)")
            val rawType = o.str("type")?.trim()?.lowercase() ?: return bad("missing \"type\"")
            val (spec, extra) = ComponentRegistry.resolve(rawType) ?: return bad("unsupported component type \"$rawType\"")
            RcTypes.CHILD_OF[spec.type]?.let { allowed -> if (parentType !in allowed) return bad("\"${spec.type}\" is only valid inside ${allowed.joinToString(" or ")}") }

            val version = when (val v = o.map["version"] ?: o.map["v"]) {
                null -> RcSchema.VERSION
                is Jv.Num -> v.n.toInt()
                is Jv.Str -> v.s.trim().removePrefix("v").toIntOrNull() ?: -1
                else -> -1
            }
            if (version !in RcSchema.SUPPORTED_VERSIONS) return bad("unsupported schema version $version")

            // merge: top-level keys, then an optional "props" object (not overriding), then alias-implied extras
            val merged = LinkedHashMap<String, Jv>(o.map)
            (o.map["props"] as? Jv.Obj)?.map?.forEach { (k, v) -> merged.putIfAbsent(k, v) }
            extra.forEach { (k, v) -> merged.putIfAbsent(k, v) }

            val props = LinkedHashMap<String, Jv>()
            val localIssues = ArrayList<RcIssue>()
            for (def in spec.props) {
                val src = (listOf(def.name) + def.aliases).firstNotNullOfOrNull { merged[it] } ?: continue
                val coerced = coerce(def, src)
                if (coerced != null) props[def.name] = coerced
                else if (def.enum != null) localIssues += RcIssue(path, "${def.name} must be one of ${def.enum.joinToString()}", false)
            }
            for (def in spec.props) if (def.required && props[def.name] == null && def.kind != Kind.STRS && def.kind != Kind.LIST) return bad("${spec.type} is missing \"${def.name}\"")
            issues += localIssues

            val ctx = CheckCtx(spec.type, merged, props, issues, path)
            spec.check?.invoke(ctx)
            if (ctx.failed) {
                if (isRoot) return null
                val msg = issues.last().message
                issues.removeAt(issues.lastIndex)
                return invalid(path, rawType, msg)
            }

            val children = ArrayList<RcComponent>()
            val rawKids = ((merged["children"] ?: merged["components"]) as? Jv.Arr)?.items.orEmpty()
            if (rawKids.isNotEmpty() && spec.children == null) issues += RcIssue(path, "${spec.type} cannot contain components; children ignored", false)
            else for ((i, k) in rawKids.withIndex()) {
                if (nodes >= MAX_NODES) { issues += RcIssue(path, "too many components; the rest were dropped (max $MAX_NODES)", false); break }
                val ko = k as? Jv.Obj
                if (ko == null) { issues += RcIssue("$path.children[$i]", "child is not an object", false); continue }
                val child = node(ko, "$path.children[$i]", depth + 1, spec.type) ?: continue
                val allowed = spec.children ?: emptySet()
                if (child.type != "invalid" && "*" !in allowed && child.type !in allowed) {
                    children += invalid("$path.children[$i]", child.type, "${spec.type} only accepts ${allowed.joinToString(" or ")}, not ${child.type}")
                } else children += child
            }

            // legacy `steps: [{title, body, children?}]` on steps/form becomes real `step` children
            if ((spec.type == "steps" || spec.type == "form") && children.none { it.type == "step" }) {
                val legacy = (merged["steps"] as? Jv.Arr)?.items.orEmpty()
                for ((i, st) in legacy.take(12).withIndex()) {
                    val so = st as? Jv.Obj ?: continue
                    val withType = Jv.Obj(mapOf("type" to Jv.Str("step")) + so.map)
                    node(withType, "$path.steps[$i]", depth + 1, spec.type)?.let { children += it }
                }
                if (spec.type == "steps" && children.isEmpty()) { if (isRoot) { issues += RcIssue(path, "steps needs at least one step", true); return null } }
            }

            // legacy `tabs: [{title, body|children}]` becomes real `tab` children
            if (spec.type == "tabs" && children.none { it.type == "tab" }) {
                for ((i, tb) in (merged["tabs"] as? Jv.Arr)?.items.orEmpty().take(8).withIndex()) {
                    val to = tb as? Jv.Obj ?: continue
                    node(Jv.Obj(mapOf("type" to Jv.Str("tab")) + to.map), "$path.tabs[$i]", depth + 1, spec.type)?.let { children += it }
                }
                if (children.isEmpty()) { if (isRoot) { issues += RcIssue(path, "tabs needs at least one tab", true); return null } }
            }

            // a body that contains ```ui fences becomes text + nested components (ordered)
            if (spec.bodyExpands) {
                val body = (props["body"] as? Jv.Str)?.s
                if (body != null && body.contains("```")) {
                    val segs = FenceScanner.scan(body)
                    if (segs.any { it is FenceScanner.Seg.Fence && RcSchema.isComponentFence(it.lang) }) {
                        props.remove("body")
                        val expanded = ArrayList<RcComponent>()
                        for (seg in segs) when (seg) {
                            is FenceScanner.Seg.Text -> if (seg.text.isNotBlank()) expanded += RcComponent("text", RcSchema.VERSION, uniqueId(null, "text"), mapOf("markdown" to Jv.Str(seg.text)))
                            is FenceScanner.Seg.Fence -> if (RcSchema.isComponentFence(seg.lang)) {
                                val p = LenientJson.parse(seg.body)
                                val po = p.value as? Jv.Obj
                                if (!p.complete || po == null) expanded += invalid("$path.body", null, "nested component JSON is invalid")
                                else node(po, "$path.body", depth + 1, spec.type)?.let { expanded += it }
                            } else expanded += RcComponent("text", RcSchema.VERSION, uniqueId(null, "text"), mapOf("markdown" to Jv.Str("```${seg.lang.orEmpty()}\n${seg.body}\n```")))
                        }
                        children.addAll(0, expanded)
                    }
                }
            }

            val id = uniqueId((merged["id"] as? Jv.Str)?.s?.trim(), spec.type)
            return RcComponent(spec.type, version, id, props, children, ctx.data)
        }

        private fun coerce(def: PropDef, v: Jv): Jv? = when (def.kind) {
            Kind.STR, Kind.TEXT -> {
                val s = when (v) { is Jv.Str -> v.s; is Jv.Num -> if (v.n == v.n.toLong().toDouble()) v.n.toLong().toString() else v.n.toString(); is Jv.Bool -> v.b.toString(); else -> null }
                    ?.let { if (def.kind == Kind.STR) it.trim() else it.trim('\n') }?.take(def.max)
                if (s == null || (def.enum != null && s.lowercase() !in def.enum)) null else Jv.Str(if (def.enum != null) s.lowercase() else s)
            }
            Kind.NUM -> when (v) { is Jv.Num -> v.takeIf { it.n.isFinite() }; is Jv.Str -> v.s.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Jv.Num(it) }; else -> null }
            Kind.BOOL -> when (v) { is Jv.Bool -> v; is Jv.Str -> when (v.s.trim().lowercase()) { "true", "yes", "on" -> Jv.Bool(true); "false", "no", "off" -> Jv.Bool(false); else -> null }; else -> null }
            Kind.STRS -> (v as? Jv.Arr)?.let { a ->
                Jv.Arr(a.items.mapNotNull { x -> when (x) { is Jv.Str -> x.s.trim(); is Jv.Num -> if (x.n == x.n.toLong().toDouble()) x.n.toLong().toString() else x.n.toString(); else -> null }?.takeIf { it.isNotEmpty() }?.take(160)?.let { Jv.Str(it) } }.take(24))
            }
            Kind.LIST -> v as? Jv.Arr
        }
    }
}
