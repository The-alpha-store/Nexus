package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.willykez.nexusforge.richcontent.DNode
import com.willykez.nexusforge.richcontent.DiagramLayout
import com.willykez.nexusforge.richcontent.DiagramModel
import com.willykez.nexusforge.richcontent.RcComponent
import kotlin.math.max
import kotlin.math.roundToInt

private fun isNoiseLabel(l: String): Boolean {
    val t = l.trim().lowercase()
    return t.isEmpty() || t.length <= 2 && t.none { it.isLetterOrDigit() } || t in setOf("down", "up", "next", "then", "to", "step")
}

/** Top-to-bottom flow. Each layer WRAPS onto several rows on a narrow screen, so nothing is cut off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowView(c: RcComponent) {
    val m = c.data as? DiagramModel ?: return InvalidView("diagram has no nodes", "flow")
    val layers = remember(m) { DiagramLayout.layers(m) }
    val primary = MaterialTheme.colorScheme.primary
    val names = remember(m) { m.nodes.associate { it.id to it.label } }
    RcCard(Modifier.testTag("flow-${c.id}")) {
        if (m.title.isNotBlank()) Text(m.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        layers.forEachIndexed { li, layer ->
            if (li > 0) Text("↓", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (node in layer) {
                    Surface(shape = RoundedCornerShape(10.dp), color = primary.copy(alpha = 0.12f), border = BorderStroke(1.dp, primary.copy(alpha = 0.5f))) {
                        Text(node.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
        val labelled = m.edges.filter { !isNoiseLabel(it.label) }
        if (labelled.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (e in labelled) Text("${names[e.from]} → ${names[e.to]}: ${e.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val KIND_COLORS = mapOf(
    "router" to Color(0xFFFF8A2B), "switch" to Color(0xFF4F8CFF), "server" to Color(0xFF34C77B),
    "pc" to Color(0xFFB36BFF), "cloud" to Color(0xFF2CC7D0), "firewall" to Color(0xFFFF5C7A), "device" to Color(0xFF9AA4B2)
)

private const val NODE_W = 108f
private const val NODE_H = 44f
private const val GAP_X = 14f
private const val GAP_Y = 54f

/**
 * Network topology drawn on a Canvas with real links between devices. The canvas can be zoomed with the −/+ buttons
 * and scrolled both ways inside a bounded box, so it never fights the chat list for touch events.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkView(c: RcComponent) {
    val m = c.data as? DiagramModel ?: return InvalidView("diagram has no nodes", "network")
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val zoomKey = scope.key(c.id, "zoom")
    val zoom = live.num(zoomKey, 1.0).toFloat().coerceIn(0.5f, 2.5f)
    val layers = remember(m) { DiagramLayout.layers(m) }
    val widest = layers.maxOf { it.size }
    val baseW = widest * (NODE_W + GAP_X) + GAP_X
    val baseH = layers.size * NODE_H + (layers.size - 1) * GAP_Y + 2 * GAP_X
    val positions = remember(m) {
        val map = HashMap<String, Offset>()
        layers.forEachIndexed { li, layer ->
            val rowW = layer.size * (NODE_W + GAP_X) - GAP_X
            val startX = (baseW - rowW) / 2f
            layer.forEachIndexed { i, n -> map[n.id] = Offset(startX + i * (NODE_W + GAP_X), GAP_X + li * (NODE_H + GAP_Y)) }
        }
        map
    }
    val measurer = rememberTextMeasurer()
    val line = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurface
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surface

    RcCard(Modifier.testTag("network-${c.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { live.set(zoomKey, (zoom - 0.25).coerceAtLeast(0.5)) }, modifier = Modifier.testTag("network-zoom-out-${c.id}")) { Text("−") }
            Text("${(zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { live.set(zoomKey, (zoom + 0.25).coerceAtMost(2.5)) }, modifier = Modifier.testTag("network-zoom-in-${c.id}")) { Text("+") }
            TextButton(onClick = { live.set(zoomKey, 1.0) }) { Text("Fit") }
        }
        val widthDp = (baseW * zoom).dp; val heightDp = (baseH * zoom).dp
        Column(Modifier.fillMaxWidth().height(heightDp.coerceAtMost(420.dp)).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Canvas(Modifier.width(widthDp).height(heightDp)) {
                    // base units are dp; k converts them to pixels at the current zoom (text is measured at the same scale)
                    val k = zoom * density
                    fun px(o: Offset) = Offset(o.x * k, o.y * k)
                    val corner = CornerRadius(10f * k)
                    val stroke = 1.6f * density
                    for (e in m.edges) {
                        val a = positions[e.from] ?: continue; val b = positions[e.to] ?: continue
                        val p1 = Offset(a.x + NODE_W / 2, a.y + NODE_H); val p2 = Offset(b.x + NODE_W / 2, b.y)
                        drawLine(line, px(p1), px(p2), strokeWidth = stroke)
                        if (!isNoiseLabel(e.label)) {
                            val t = measurer.measure(AnnotatedString(e.label), TextStyle(fontSize = (9f * zoom).sp, color = sub), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (90f * k).toInt().coerceAtLeast(1)))
                            val mid = px(Offset((p1.x + p2.x) / 2 + 3f, (p1.y + p2.y) / 2))
                            drawText(t, topLeft = Offset(mid.x, mid.y - t.size.height / 2f))
                        }
                    }
                    for (n in m.nodes) {
                        val p = positions[n.id] ?: continue
                        val color = KIND_COLORS[n.kind] ?: Color(0xFFFF8A2B)
                        val tl = px(p); val sz = Size(NODE_W * k, NODE_H * k)
                        drawRoundRect(surface, tl, sz, corner)
                        drawRoundRect(color.copy(alpha = 0.16f), tl, sz, corner)
                        drawRoundRect(color, tl, sz, corner, style = Stroke(width = stroke))
                        val t = measurer.measure(AnnotatedString(n.label), TextStyle(fontSize = (11f * zoom).sp, color = textColor, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = ((NODE_W - 10f) * k).toInt().coerceAtLeast(1)))
                        drawText(t, topLeft = Offset(tl.x + (sz.width - t.size.width) / 2f, tl.y + (sz.height - t.size.height) / 2f))
                    }
                }
            }
        }
        val legend = m.nodes.map { it.kind }.distinct().filter { it in KIND_COLORS }
        if (legend.isNotEmpty()) Text(legend.joinToString("  ·  ") { it.replaceFirstChar { ch -> ch.uppercase() } }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
