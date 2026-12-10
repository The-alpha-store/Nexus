package com.willykez.nexusforge.richcontent

/**
 * Entry point of the rich-content pipeline: assistant Markdown in, a list of [RcBlock]s out.
 *
 *  - Only ```ui / ```component / ```nexus-ui fences are component payloads. A ```json fence is ordinary code,
 *    so a JSON example in an explanation is never mistaken for (or executed as) a component.
 *  - A fence that is still open (streaming) becomes [RcParse.Streaming]; nothing half-parsed is rendered, and
 *    because component keys depend only on the fence's order, the finished component gets the same key.
 *  - Nothing in a payload is ever executed. It is data, validated against [ComponentRegistry].
 */
object RichContentParser {

    fun splitBlocks(markdown: String): List<RcBlock> {
        var n = 0
        return FenceScanner.scan(markdown).mapNotNull { seg ->
            when (seg) {
                is FenceScanner.Seg.Text -> seg.text.takeIf { it.isNotBlank() }?.let { RcBlock.Markdown(it) }
                is FenceScanner.Seg.Fence ->
                    if (RcSchema.isComponentFence(seg.lang)) RcBlock.Component("c${n++}", parsePayload(seg.body, seg.open), seg.body)
                    else RcBlock.Code(seg.lang, seg.body, seg.open)
            }
        }
    }

    fun parsePayload(raw: String, open: Boolean): RcParse {
        val parsed = LenientJson.parse(raw)
        val hint = ((parsed.value as? Jv.Obj)?.str("type"))
        if (open) return RcParse.Streaming(hint)
        if (parsed.value == null || parsed.error != null) {
            return RcParse.Invalid(listOf(RcIssue("$", "invalid JSON: ${parsed.error ?: "unreadable"}", true)), raw, hint)
        }
        if (!parsed.complete) return RcParse.Invalid(listOf(RcIssue("$", "JSON is cut off (incomplete payload)", true)), raw, hint)
        val r = ComponentValidator.validate(parsed.value)
        val c = r.component ?: return RcParse.Invalid(r.issues.ifEmpty { listOf(RcIssue("$", "invalid component", true)) }, raw, hint)
        return RcParse.Ok(c, r.issues)
    }

    /** Component fences found anywhere in [markdown], in order. Handy for tests and for state cleanup. */
    fun componentCount(markdown: String): Int = FenceScanner.scan(markdown).count { it is FenceScanner.Seg.Fence && RcSchema.isComponentFence(it.lang) }
}
