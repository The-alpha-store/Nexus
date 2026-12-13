package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import com.willykez.nexusforge.richcontent.ChartKinds
import com.willykez.nexusforge.richcontent.ChartMath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.willykez.nexusforge.richcontent.ChartDataset
import com.willykez.nexusforge.richcontent.ChartModel
import com.willykez.nexusforge.richcontent.ComponentDispatcher
import com.willykez.nexusforge.richcontent.RcComponent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal val CHART_COLORS = listOf(Color(0xFFFF8A2B), Color(0xFF4F8CFF), Color(0xFF34C77B), Color(0xFFB36BFF), Color(0xFFFF5C7A), Color(0xFF2CC7D0))

/** bar, line, area, stacked, horizontal bar, pie and donut charts; several series, legends, value labels, dataset dropdown. */
@Composable
fun ChartView(c: RcComponent) {
    val model = c.data as? ChartModel ?: return InvalidView("chart has no data", "chart")
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val viewKey = scope.key(c.id, "dataset")
    val viewIndex = live.num(viewKey, 0.0).roundToInt().coerceIn(0, model.datasets.lastIndex)
    val ds = model.datasets[viewIndex]
    val axis = MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val unit = model.unit.let { if (it.isBlank()) "" else " $it" }

    RcCard(Modifier.testTag("chart-${c.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (model.title.isNotBlank()) Text(model.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            else Box(Modifier.weight(1f))
            if (model.datasets.size > 1) {
                var open by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.testTag("chart-dataset-${c.id}")) {
                        Text(ds.name.ifBlank { "Dataset ${viewIndex + 1}" }, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        model.datasets.forEachIndexed { i, d ->
                            DropdownMenuItem(text = { Text(d.name.ifBlank { "Dataset ${i + 1}" }) }, onClick = { live.set(viewKey, i.toDouble()); open = false }, modifier = Modifier.testTag("chart-dataset-${c.id}-$i"))
                        }
                    }
                }
            }
        }

        val measurer = rememberTextMeasurer()
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        val surface = MaterialTheme.colorScheme.surface
        when {
            model.kind in ChartKinds.SLICED -> {
                val values = ds.series.first().values
                val pct = ChartMath.percentages(values)
                Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxWidth().height(170.dp)) { drawPie(ds, if (model.kind == "donut") surface else null) }
                    if (model.kind == "donut") Text(ComponentDispatcher.fmtNumber(values.filter { it > 0 }.sum()) + unit, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                ds.labels.forEachIndexed { i, label ->
                    val v = values.getOrNull(i) ?: return@forEachIndexed
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${ComponentDispatcher.fmtNumber(v)}$unit  ·  ${pct[i]}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            model.kind == "hbar" -> {
                // Horizontal bars use the full width for the bars and the label column for long names: best on phones.
                val max = ChartMath.max(ds)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("hbar-${c.id}")) {
                    ds.labels.forEachIndexed { li, label ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            ds.series.forEachIndexed { si, s ->
                                val v = s.values.getOrNull(li) ?: 0.0
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f).height(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))) {
                                        Box(Modifier.fillMaxHeight().fillMaxWidth(ChartMath.fraction(v, max).coerceAtLeast(0.01f)).clip(CircleShape).background(CHART_COLORS[si % CHART_COLORS.size]))
                                    }
                                    Text(ComponentDispatcher.fmtNumber(v) + unit, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                // Narrow screens: give every label at least 44dp and let the plot scroll sideways instead of squashing it.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val plotWidth: Dp = max(maxWidth.value, ds.labels.size * 44f).dp
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Column(Modifier.width(plotWidth), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                                when (model.kind) {
                                    "line" -> drawLines(ds, axis, grid, fill = false)
                                    "area" -> drawLines(ds, axis, grid, fill = true)
                                    "stacked" -> drawStacked(ds, axis, grid)
                                    else -> drawBars(ds, axis, grid, measurer, labelColor)
                                }
                            }
                            Row(Modifier.fillMaxWidth()) {
                                for (l in ds.labels) Text(l, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                val all = ds.series.flatMap { it.values }
                val top = if (model.kind == "stacked") ChartMath.stackedMax(ds) else all.max()
                Text("min ${ComponentDispatcher.fmtNumber(all.min())}$unit  ·  max ${ComponentDispatcher.fmtNumber(top)}$unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (model.kind !in ChartKinds.SLICED && (ds.series.size > 1 || ds.series.any { it.name.isNotBlank() })) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ds.series.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                        Text(s.name.ifBlank { "Series ${i + 1}" }, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBars(ds: ChartDataset, axis: Color, grid: Color, measurer: TextMeasurer, labelColor: Color) {
    val all = ds.series.flatMap { it.values }
    val maxV = max(all.max(), 0.0); val minV = min(all.min(), 0.0)
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val n = ds.labels.size
    val slot = size.width / n
    val barW = slot * 0.7f / ds.series.size
    val zeroY = size.height - ((0.0 - minV) / range).toFloat() * size.height
    for (g in 1..3) drawLine(grid, Offset(0f, size.height * g / 4f), Offset(size.width, size.height * g / 4f), strokeWidth = 1f)
    val labelled = ds.series.size == 1 && n <= 8
    ds.series.forEachIndexed { si, s ->
        s.values.forEachIndexed { i, v ->
            val y = size.height - ((v - minV) / range).toFloat() * size.height
            val left = i * slot + slot * 0.15f + si * barW
            drawRect(CHART_COLORS[si % CHART_COLORS.size], Offset(left, min(y, zeroY)), Size(barW, abs(zeroY - y).coerceAtLeast(1f)))
            if (labelled) {
                val t = measurer.measure(AnnotatedString(com.willykez.nexusforge.richcontent.ComponentDispatcher.fmtNumber(v)), TextStyle(fontSize = 9.sp, color = labelColor), maxLines = 1, constraints = Constraints(maxWidth = slot.toInt().coerceAtLeast(1)))
                drawText(t, topLeft = Offset(left + (barW - t.size.width) / 2f, (min(y, zeroY) - t.size.height - 2f).coerceAtLeast(0f)))
            }
        }
    }
    drawLine(axis, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1f)
}

private fun DrawScope.drawStacked(ds: ChartDataset, axis: Color, grid: Color) {
    val top = ChartMath.stackedMax(ds)
    val n = ds.labels.size
    val slot = size.width / n
    val barW = slot * 0.62f
    for (g in 1..3) drawLine(grid, Offset(0f, size.height * g / 4f), Offset(size.width, size.height * g / 4f), strokeWidth = 1f)
    for (i in 0 until n) {
        var acc = 0.0
        ds.series.forEachIndexed { si, s ->
            val v = (s.values.getOrNull(i) ?: 0.0).coerceAtLeast(0.0)
            val h = (v / top).toFloat() * size.height
            val y = size.height - (acc / top).toFloat() * size.height - h
            drawRect(CHART_COLORS[si % CHART_COLORS.size], Offset(i * slot + (slot - barW) / 2f, y), Size(barW, h.coerceAtLeast(0f)))
            acc += v
        }
    }
    drawLine(axis, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), strokeWidth = 1f)
}

private fun DrawScope.drawLines(ds: ChartDataset, axis: Color, grid: Color, fill: Boolean) {
    val all = ds.series.flatMap { it.values }
    val maxV = all.max(); val minV = if (fill) min(all.min(), 0.0) else all.min()
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val n = ds.labels.size
    val pad = 10f
    fun x(i: Int) = if (n == 1) size.width / 2 else pad + i * (size.width - 2 * pad) / (n - 1)
    fun y(v: Double) = pad + (1f - ((v - minV) / range).toFloat()) * (size.height - 2 * pad)
    for (g in 1..3) drawLine(grid, Offset(0f, size.height * g / 4f), Offset(size.width, size.height * g / 4f), strokeWidth = 1f)
    drawLine(axis, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), strokeWidth = 1f)
    ds.series.forEachIndexed { si, s ->
        val color = CHART_COLORS[si % CHART_COLORS.size]
        val path = Path()
        s.values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        if (fill && s.values.isNotEmpty()) {
            val area = Path().apply {
                addPath(path)
                lineTo(x(s.values.lastIndex), y(0.0.coerceIn(minV, maxV)))
                lineTo(x(0), y(0.0.coerceIn(minV, maxV)))
                close()
            }
            drawPath(area, color.copy(alpha = 0.22f))
        }
        drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        s.values.forEachIndexed { i, v -> drawCircle(color, radius = 5f, center = Offset(x(i), y(v))) }
    }
}

/** [hole] = background colour of a donut's centre, or null for a full pie. */
private fun DrawScope.drawPie(ds: ChartDataset, hole: Color?) {
    val values = ds.series.first().values.map { it.coerceAtLeast(0.0) }
    val total = values.sum().takeIf { it > 0 } ?: return
    val d = min(size.width, size.height)
    var start = -90f
    values.forEachIndexed { i, v ->
        val sweep = (v / total * 360.0).toFloat()
        drawArc(CHART_COLORS[i % CHART_COLORS.size], start, sweep, true, Offset((size.width - d) / 2f, (size.height - d) / 2f), Size(d, d))
        start += sweep
    }
    if (hole != null) drawCircle(hole, radius = d * 0.3f, center = Offset(size.width / 2f, size.height / 2f))
}
