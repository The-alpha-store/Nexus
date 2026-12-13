package com.willykez.nexusforge.ui.richcontent

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.ComponentDispatcher
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.ui.markdown.LocalChatActions
import com.willykez.nexusforge.ui.markdown.MarkdownText
import com.willykez.nexusforge.ui.theme.ErrorRed
import com.willykez.nexusforge.ui.theme.SuccessGreen
import kotlin.math.roundToInt

/**
 * Draws one validated component. This is the single dispatch point: every type in ComponentRegistry has exactly one
 * branch here, and containers call back into it for their children, so nesting works at any depth the validator allows.
 */
@Composable
fun RichComponent(c: RcComponent, modifier: Modifier = Modifier) {
    Box(modifier) {
        when (c.type) {
            "text" -> MarkdownText(c.str("markdown"), allowComponents = false)
            "callout" -> CalloutView(c)
            "choices" -> ChoicesControl(c)
            "button" -> ButtonControl(c)
            "switch", "checkbox" -> ToggleControl(c)
            "radio", "dropdown" -> PickControl(c)
            "slider" -> SliderControl(c)
            "textinput" -> TextInputControl(c)
            "datepicker" -> DatePickerControl(c)
            "progress" -> ProgressControl(c)
            "expandable" -> ExpandableView(c)
            "group" -> GroupView(c)
            "step", "tab" -> RichChildren(c)
            "columns" -> ColumnsView(c)
            "tabs" -> TabsView(c)
            "stats" -> StatsView(c)
            "timeline" -> TimelineView(c)
            "table" -> DataTableView(c)
            "chips" -> ChipsView(c)
            "steps" -> StepsView(c, validate = false)
            "form" -> StepsView(c, validate = true)
            "summary" -> SummaryView(c)
            "quiz" -> QuizView(c)
            "chart" -> ChartView(c)
            "flow" -> FlowView(c)
            "network" -> NetworkView(c)
            "image" -> ImageView(c)
            "gallery" -> GalleryView(c)
            "demux" -> DemuxLab(c)
            "mux" -> MuxLab(c)
            else -> InvalidView(c.str("message", "Unsupported component"), c.str("rawType"))
        }
    }
}

/** Children in document order, with the container's stateful components published for `summary`. */
@Composable
fun RichChildren(c: RcComponent, spacing: Int = 8) {
    CompositionLocalProvider(LocalInContainer provides true, LocalScopeComponents provides (LocalScopeComponents.current + c.children)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.dp)) {
            c.children.forEach { child -> key(child.id) { RichComponent(child) } }
        }
    }
}

@Composable
fun GroupView(c: RcComponent) {
    val nested = LocalInContainer.current
    val body: @Composable () -> Unit = {
        if (c.str("title").isNotBlank()) Text(c.str("title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
        if (c.str("body").isNotBlank()) MarkdownText(c.str("body"), allowComponents = false)
        RichChildren(c)
    }
    if (nested) Column { body() } else RcCard { body() }
}

/** Tinted box with an icon and a title; shared by the `callout` component and Markdown alerts (`> [!NOTE]`). */
@Composable
fun CalloutBox(tone: String, title: String, content: @Composable () -> Unit) {
    val color = when (tone) { "warning" -> Color(0xFFF59E0B); "success" -> SuccessGreen; "error" -> ErrorRed; else -> MaterialTheme.colorScheme.primary }
    val icon = when (tone) { "warning" -> Icons.Default.Warning; "success" -> Icons.Default.Check; "error" -> Icons.Default.ErrorOutline; else -> Icons.Default.Info }
    Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.10f), border = BorderStroke(1.dp, color.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("callout-$tone")) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title.isNotBlank()) Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, color = color)
                content()
            }
        }
    }
}

@Composable
fun CalloutView(c: RcComponent) {
    CalloutBox(c.str("tone", "info"), c.str("title")) {
        if (c.str("body").isNotBlank()) MarkdownText(c.str("body"), allowComponents = false)
    }
}

@Composable
fun ExpandableView(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val key = scope.key(c.id, "open")
    val open = live.bool(key, c.bool("open"))
    Surface(
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().animateContentSize().testTag("expandable-${c.id}")
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { live.set(key, !open) }.padding(horizontal = 14.dp, vertical = 12.dp).testTag("expandable-header-${c.id}"), verticalAlignment = Alignment.CenterVertically) {
                Text(c.str("title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ExpandMore, if (open) "Collapse" else "Expand", modifier = Modifier.size(22.dp).rotate(if (open) 180f else 0f))
            }
            if (open) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Column(Modifier.padding(14.dp).testTag("expandable-body-${c.id}")) {
                    if (c.str("body").isNotBlank()) MarkdownText(c.str("body"), allowComponents = false)
                    if (c.children.isNotEmpty()) RichChildren(c)
                }
            }
        }
    }
}

/**
 * `steps` (a walkthrough) and `form` (validated, with a submission summary) share one stepper. The step index,
 * "attempted" flag and "submitted" flag live in the state store so they survive scrolling and rotation.
 */
@Composable
fun StepsView(c: RcComponent, validate: Boolean) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current; val actions = LocalChatActions.current
    val steps = remember(c) { c.children.filter { it.type == "step" }.ifEmpty { listOf(RcComponent("step", c.version, c.id + "-all", mapOf(), c.children)) } }
    val stepKey = scope.key(c.id, "step"); val submittedKey = scope.key(c.id, "submitted")
    val index = live.num(stepKey, 0.0).roundToInt().coerceIn(0, steps.lastIndex)
    val submitted = live.bool(submittedKey)
    var attempted by remember(c.id, index) { mutableStateOf(false) }
    val current = steps[index]
    val valueOf = { x: RcComponent -> live.valueOf(scope, x) }
    val errors = if (validate && attempted) ComponentDispatcher.validateAll(listOf(current), valueOf) else emptyMap()
    val all = remember(c) { listOf(c) }
    val last = index == steps.lastIndex

    RcCard(Modifier.testTag("form-${c.id}")) {
        if (c.str("title").isNotBlank()) Text(c.str("title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (submitted && validate) {
            SubmissionSummary(
                title = c.str("summaryTitle", "Submission summary"),
                lines = ComponentDispatcher.summaryLines(all, valueOf),
                onEdit = { live.set(submittedKey, null); live.set(stepKey, 0.0) },
                onReset = { live.clear(scope, all) }
            )
            return@RcCard
        }
        if (steps.size > 1) {
            Text("Step ${index + 1} of ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { (index + 1f) / steps.size }, modifier = Modifier.fillMaxWidth().testTag("form-progress-${c.id}"))
        }
        if (current.str("title").isNotBlank() && steps.size > 1) Text(current.str("title"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        CompositionLocalProvider(LocalFieldErrors provides errors) {
            if (current.str("body").isNotBlank()) MarkdownText(current.str("body"), allowComponents = false)
            RichChildren(current)
        }
        if (steps.size > 1 || validate) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) TextButton(onClick = { live.set(stepKey, (index - 1).toDouble()) }, modifier = Modifier.testTag("form-back-${c.id}")) { Text("Back") } else Spacer(Modifier.width(1.dp))
                Button(
                    onClick = {
                        if (validate) {
                            attempted = true
                            if (ComponentDispatcher.validateAll(listOf(current), valueOf).isNotEmpty()) return@Button
                        }
                        if (!last) live.set(stepKey, (index + 1).toDouble())
                        else if (validate) {
                            live.set(submittedKey, true)
                            if (c.str("onSubmit") == "send") actions.send(ComponentDispatcher.formMessage(c.str("title"), ComponentDispatcher.summaryLines(all, valueOf)))
                        }
                    },
                    enabled = !(last && !validate),
                    modifier = Modifier.testTag("form-next-${c.id}")
                ) { Text(if (last && validate) c.str("submitLabel", "Submit") else "Next") }
            }
        }
    }
}

@Composable
fun SubmissionSummary(title: String, lines: List<Pair<String, String>>, onEdit: (() -> Unit)? = null, onReset: (() -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(12.dp), color = SuccessGreen.copy(alpha = 0.10f), border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth().testTag("submission-summary")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            lines.forEach { (k, v) ->
                Row { Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f)); Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.6f)) }
            }
            if (onEdit != null || onReset != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onEdit != null) OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("summary-edit")) { Text("Edit") }
                if (onReset != null) TextButton(onClick = onReset, modifier = Modifier.testTag("summary-reset")) { Text("Start over") }
            }
        }
    }
}

/** Live configuration summary of the stateful components around it (or the ids listed in `of`). */
@Composable
fun SummaryView(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val around = LocalScopeComponents.current
    val wanted = c.strings("of").toSet()
    val pool = around.flatMap { ComponentDispatcher.statefulIn(it) }.distinctBy { it.id }.filter { wanted.isEmpty() || it.id in wanted }
    val lines = pool.map { ComponentDispatcher.labelOf(it) to ComponentDispatcher.displayValue(it, live.valueOf(scope, it)) }
    SubmissionSummaryCard(c.str("title", "Configuration summary"), lines, c.id)
}

@Composable
private fun SubmissionSummaryCard(title: String, lines: List<Pair<String, String>>, id: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)), modifier = Modifier.fillMaxWidth().testTag("summary-$id")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            if (lines.isEmpty()) Text("Nothing to summarise yet.", style = MaterialTheme.typography.bodySmall)
            lines.forEach { (k, v) -> Row { Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.45f)); Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.55f).testTag("summary-value-$k")) } }
        }
    }
}

/** Safe fallback for anything that failed validation or has an unknown type. Never throws, never hides the reason. */
@Composable
fun InvalidView(message: String, rawType: String = "") {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth().testTag("rc-invalid")) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.ErrorOutline, null, tint = ErrorRed, modifier = Modifier.size(18.dp))
            Text("Couldn't show ${rawType.ifBlank { "this component" }}: $message", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
