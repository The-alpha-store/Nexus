package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.GridLayout
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.richcontent.StatsModel
import com.willykez.nexusforge.richcontent.TableModel
import com.willykez.nexusforge.richcontent.TableOps
import com.willykez.nexusforge.richcontent.TimelineModel
import com.willykez.nexusforge.ui.markdown.MarkdownInline
import com.willykez.nexusforge.ui.markdown.MarkdownText
import com.willykez.nexusforge.ui.theme.ErrorRed
import com.willykez.nexusforge.ui.theme.SuccessGreen
import kotlin.math.roundToInt

/** Children side by side; on a narrow screen the grid drops to fewer columns instead of squeezing the cells. */
@Composable
fun ColumnsView(c: RcComponent) {
    val requested = c.num("count")?.toInt() ?: GridLayout.defaultCount(c.children.size)
    val minWidth = (c.num("minWidth") ?: 150.0).toFloat()
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("columns-${c.id}")) {
        val cols = GridLayout.columnsFor(maxWidth.value, requested, minWidth)
        CompositionLocalProvider(LocalInContainer provides false, LocalScopeComponents provides (LocalScopeComponents.current + c.children)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.str("title").isNotBlank()) Text(c.str("title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                for (row in GridLayout.rows(c.children, cols)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (child in row) key(child.id) { Box(Modifier.weight(1f).fillMaxHeight()) { RichComponent(child) } }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Tabbed panels. The selected tab is kept in the state store, so it survives scrolling and rotation. */
@Composable
fun TabsView(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val tabs = c.children.filter { it.type == "tab" }
    if (tabs.isEmpty()) return InvalidView("tabs has no tab", "tabs")
    val tabKey = scope.key(c.id, "tab")
    val index = live.num(tabKey, 0.0).roundToInt().coerceIn(0, tabs.lastIndex)
    RcCard(Modifier.testTag("tabs-${c.id}")) {
        if (c.str("title").isNotBlank()) Text(c.str("title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ScrollableTabRow(selectedTabIndex = index, edgePadding = 0.dp, containerColor = Color.Transparent, divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)) }) {
            tabs.forEachIndexed { i, t ->
                Tab(selected = i == index, onClick = { live.set(tabKey, i.toDouble()) }, text = { Text(t.str("title"), maxLines = 1) }, modifier = Modifier.testTag("tab-${c.id}-$i"))
            }
        }
        val current = tabs[index]
        key(current.id) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("tab-body-${c.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current.str("body").isNotBlank()) MarkdownText(current.str("body"), allowComponents = false)
                if (current.children.isNotEmpty()) RichChildren(current)
            }
        }
    }
}

private fun deltaColor(delta: String, neutral: Color): Color = when {
    delta.startsWith("+") || delta.startsWith("▲") || delta.startsWith("↑") -> SuccessGreen
    delta.startsWith("-") || delta.startsWith("−") || delta.startsWith("▼") || delta.startsWith("↓") -> ErrorRed
    else -> neutral
}

/** KPI tiles: label, big value, optional coloured delta and caption. */
@Composable
fun StatsView(c: RcComponent) {
    val m = c.data as? StatsModel ?: return InvalidView("stats has no data", "stats")
    Column(Modifier.testTag("stats-${c.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (m.title.isNotBlank()) Text(m.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = GridLayout.columnsFor(maxWidth.value, minOf(m.items.size, 3), 120f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in GridLayout.rows(m.items, cols)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (item in row) {
                            Surface(
                                shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f).fillMaxHeight().testTag("stat-${item.label}")
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(item.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(item.value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                    if (item.delta.isNotBlank()) Text(item.delta, style = MaterialTheme.typography.labelLarge, color = deltaColor(item.delta, MaterialTheme.colorScheme.onSurfaceVariant), fontWeight = FontWeight.SemiBold)
                                    if (item.caption.isNotBlank()) Text(item.caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Vertical timeline with a dot per event; the dot colour follows an optional status. */
@Composable
fun TimelineView(c: RcComponent) {
    val m = c.data as? TimelineModel ?: return InvalidView("timeline has no events", "timeline")
    val line = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    Column(Modifier.fillMaxWidth().testTag("timeline-${c.id}")) {
        if (m.title.isNotBlank()) Text(m.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
        m.items.forEachIndexed { i, item ->
            val dot = when (item.status) {
                "done", "complete", "completed" -> SuccessGreen
                "active", "current", "in progress", "in-progress" -> MaterialTheme.colorScheme.primary
                "error", "blocked", "failed" -> ErrorRed
                else -> MaterialTheme.colorScheme.outline
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 4.dp).size(12.dp).clip(CircleShape).background(dot))
                    if (i < m.items.lastIndex) Box(Modifier.width(2.dp).weight(1f).background(line))
                }
                Column(Modifier.padding(start = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (item.time.isNotBlank()) Text(item.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MarkdownInline(item.title, fontWeight = FontWeight.SemiBold)
                    if (item.body.isNotBlank()) MarkdownInline(item.body, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/**
 * Data table: tap a header to sort (numbers sort as numbers), optional filter box, stretches to the screen when
 * narrow and scrolls sideways when wide. Sort and filter live in the state store.
 */
@Composable
fun DataTableView(c: RcComponent) {
    val m = c.data as? TableModel ?: return InvalidView("table has no data", "table")
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val sortKey = scope.key(c.id, "sort"); val queryKey = scope.key(c.id, "query")
    val sortable = c.props["sortable"]?.let { c.bool("sortable") } ?: true
    val sort = TableOps.decode(live.str(sortKey))
    val query = live.str(queryKey)
    var showAll by remember(c.id) { mutableStateOf(false) }
    val shown = remember(m, sort, query) {
        val filtered = TableOps.filter(m.rows, query)
        if (sort != null) TableOps.sort(filtered, sort.first, sort.second) else filtered
    }
    val limit = 50
    val visible = if (showAll) shown else shown.take(limit)
    val outline = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(10.dp)

    RcCard(Modifier.testTag("table-${c.id}")) {
        if (m.title.isNotBlank()) Text(m.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (c.bool("searchable")) {
            OutlinedTextField(value = query, onValueChange = { live.set(queryKey, it.take(80)) }, singleLine = true, placeholder = { Text("Filter rows…") }, modifier = Modifier.fillMaxWidth().testTag("table-filter-${c.id}"))
        }
        val columns = m.headers.size
        val natural = (0 until columns).map { col ->
            ((listOf(m.headers[col]) + m.rows.map { it[col] }).maxOf { it.replace("$", "").replace("\\", "").length }.coerceIn(5, 30) * 7 + 28)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val total = natural.sum()
            val stretch = if (total < maxWidth.value) maxWidth.value / total else 1f
            val widths = natural.map { (it * stretch).dp }
            Column(Modifier.clip(shape).border(1.dp, outline, shape).horizontalScroll(rememberScrollState())) {
                Row(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
                    for (col in 0 until columns) {
                        val current = sort
                        val arrow = if (current != null && current.first == col) (if (current.second) " ▲" else " ▼") else ""
                        Box(
                            Modifier.width(widths[col]).clickable(enabled = sortable) {
                                val next = TableOps.nextSort(sort, col)
                                live.set(sortKey, next?.let { TableOps.encode(it.first, it.second) })
                            }.padding(horizontal = 10.dp, vertical = 9.dp).testTag("table-header-${c.id}-$col")
                        ) { Text(m.headers[col] + arrow, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = alignOf(m.align[col]), modifier = Modifier.fillMaxWidth()) }
                    }
                }
                visible.forEachIndexed { r, row ->
                    HorizontalDivider(color = outline.copy(alpha = 0.5f))
                    Row(Modifier.background(if (r % 2 == 1) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f) else Color.Transparent)) {
                        for (col in 0 until columns) {
                            Box(Modifier.width(widths[col]).padding(horizontal = 10.dp, vertical = 8.dp).testTag("table-cell-${c.id}-$r-$col")) {
                                MarkdownInline(row[col], style = MaterialTheme.typography.bodyMedium.copy(textAlign = alignOf(m.align[col])), modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        if (shown.isEmpty()) Text("No matching rows", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("table-empty-${c.id}"))
        val caption = if (shown.size != m.rows.size) "${shown.size} of ${m.rows.size} rows" else "${m.rows.size} rows"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).testTag("table-count-${c.id}"))
            if (!showAll && shown.size > limit) TextButton(onClick = { showAll = true }) { Text("Show all ${shown.size}") }
        }
    }
}

private fun alignOf(a: String) = when (a) { "center" -> TextAlign.Center; "right" -> TextAlign.End; else -> TextAlign.Start }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipsView(c: RcComponent) {
    val tone = c.str("tone", "neutral")
    val color = when (tone) { "info" -> MaterialTheme.colorScheme.primary; "success" -> SuccessGreen; "warning" -> Color(0xFFF59E0B); "error" -> ErrorRed; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Column(Modifier.testTag("chips-${c.id}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (c.str("title").isNotBlank()) Text(c.str("title"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            c.strings("items").forEach { item ->
                Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f), border = BorderStroke(1.dp, color.copy(alpha = 0.45f))) {
                    Text(item, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
    }
}
