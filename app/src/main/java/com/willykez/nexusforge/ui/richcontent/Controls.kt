package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.ComponentDispatcher
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.richcontent.RcDates
import com.willykez.nexusforge.richcontent.RcEffect
import com.willykez.nexusforge.ui.markdown.ChatActions
import com.willykez.nexusforge.ui.markdown.LocalChatActions
import kotlin.math.roundToInt

internal fun runEffects(effects: List<RcEffect>, actions: ChatActions, copy: (String) -> Unit, open: (String) -> Unit) {
    for (e in effects) when (e) {
        is RcEffect.Send -> actions.send(e.text)
        is RcEffect.Copy -> copy(e.text)
        is RcEffect.Open -> open(e.url)
    }
}

@Composable
private fun FieldError(c: RcComponent) {
    val msg = LocalFieldErrors.current[c.id] ?: return
    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("error-${c.id}"))
}

@Composable
private fun Label(text: String) {
    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

/** The optional "submit" button of a standalone control: sends "label: value" as the next message, once. */
@Composable
private fun SubmitRow(c: RcComponent, value: Any?, sentKey: String) {
    val submit = c.str("submit")
    if (submit.isBlank()) return
    val live = LocalLiveState.current
    val actions = LocalChatActions.current
    val sent = live.bool(sentKey)
    Button(
        onClick = { live.set(sentKey, true); actions.send(ComponentDispatcher.submitText(c, value)) },
        enabled = !sent && actions.canSend,
        modifier = Modifier.testTag("submit-${c.id}")
    ) { Text(submit, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun ChoicesControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current; val actions = LocalChatActions.current
    val primary = MaterialTheme.colorScheme.primary
    val pickedKey = scope.key(c.id)
    val picked = live.num(pickedKey, -1.0).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        c.strings("options").forEachIndexed { i, text ->
            val chosen = picked == i
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (chosen) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (chosen) primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().alpha(if (!chosen && picked >= 0) 0.5f else 1f).testTag("choice-${c.id}-$i")
                    .clickable(enabled = picked < 0 && actions.canSend) { live.set(pickedKey, i.toDouble()); actions.send(text) }
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(if (chosen) Icons.Default.Check else Icons.Default.ChevronRight, null, tint = if (chosen) primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun ToggleControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val on = live.valueOf(scope, c) == true
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    val isSwitch = c.type == "switch"
    RcCard {
        Row(
            Modifier.fillMaxWidth().toggleable(value = on, enabled = !sent, role = if (isSwitch) Role.Switch else Role.Checkbox) { live.write(scope, c, it) }.testTag(c.id),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isSwitch) Checkbox(checked = on, onCheckedChange = null, enabled = !sent)
            Text(c.str("label"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = if (isSwitch) 0.dp else 8.dp))
            if (isSwitch) Switch(checked = on, onCheckedChange = null, enabled = !sent)
        }
        FieldError(c)
        SubmitRow(c, on, sentKey)
    }
}

@Composable
fun PickControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val value = live.valueOf(scope, c) as String
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    val options = c.strings("options")
    RcCard {
        Label(c.str("label"))
        if (c.type == "radio") {
            Column(Modifier.testTag(c.id)) {
                options.forEachIndexed { i, o ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = value == o, enabled = !sent, role = Role.RadioButton) { live.write(scope, c, o) }.testTag("${c.id}-$i"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = value == o, onClick = null, enabled = !sent)
                        Text(o, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp))
                    }
                }
            }
        } else {
            var menu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !sent, modifier = Modifier.testTag(c.id)) {
                    Text(value.ifBlank { c.str("placeholder", "Choose…") }, style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    options.forEachIndexed { i, o ->
                        DropdownMenuItem(text = { Text(o) }, onClick = { live.write(scope, c, o); menu = false }, modifier = Modifier.testTag("${c.id}-$i"))
                    }
                }
            }
        }
        FieldError(c)
        SubmitRow(c, value, sentKey)
    }
}

@Composable
fun SliderControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val min = c.num("min") ?: 0.0; val max = c.num("max") ?: 100.0; val step = c.num("step") ?: 1.0
    val value = live.valueOf(scope, c) as Double
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    val intervals = ((max - min) / step).roundToInt().coerceIn(1, 200)
    fun snap(v: Float): Double = (min + ((v - min) / step).roundToInt() * step).coerceIn(min, max)
    RcCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("label").ifBlank { "Value" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(ComponentDispatcher.displayValue(c, value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("value-${c.id}"))
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { live.write(scope, c, snap(it)) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = intervals - 1,
            enabled = !sent,
            modifier = Modifier.testTag(c.id)
        )
        FieldError(c)
        SubmitRow(c, value, sentKey)
    }
}

@Composable
fun TextInputControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val value = live.valueOf(scope, c) as String
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    val type = c.str("inputType", "text")
    val error = LocalFieldErrors.current[c.id]
    RcCard {
        OutlinedTextField(
            value = value,
            onValueChange = { v -> live.write(scope, c, c.num("maxLength")?.toInt()?.let { v.take(it.coerceAtLeast(1) + 50) } ?: v.take(500)) },
            label = { Text(c.str("label").ifBlank { c.id } + if (c.bool("required")) " *" else "") },
            placeholder = if (c.str("placeholder").isNotBlank()) ({ Text(c.str("placeholder")) }) else null,
            singleLine = type != "multiline",
            minLines = if (type == "multiline") 3 else 1,
            isError = error != null,
            supportingText = if (error != null) { { Text(error) } } else null,
            enabled = !sent,
            keyboardOptions = KeyboardOptions(keyboardType = when (type) { "email" -> KeyboardType.Email; "number" -> KeyboardType.Decimal; "password" -> KeyboardType.Password; else -> KeyboardType.Text }),
            visualTransformation = if (type == "password") PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().testTag(c.id)
        )
        SubmitRow(c, value, sentKey)
    }
}

@Composable
fun DatePickerControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val value = live.valueOf(scope, c) as String
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    var show by remember { mutableStateOf(false) }
    RcCard {
        Label(c.str("label") + if (c.bool("required")) " *" else "")
        OutlinedButton(onClick = { show = true }, enabled = !sent, modifier = Modifier.testTag(c.id)) {
            Text(value.ifBlank { "Pick a date" }, style = MaterialTheme.typography.labelLarge)
        }
        FieldError(c)
        SubmitRow(c, value, sentKey)
    }
    if (show) {
        val state = rememberDatePickerState(initialSelectedDateMillis = RcDates.toMillis(value))
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { live.write(scope, c, RcDates.toIso(it)) }; show = false }, modifier = Modifier.testTag("date-ok-${c.id}")) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }
}

@Composable
fun ButtonControl(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current; val actions = LocalChatActions.current
    val clipboard = LocalClipboardManager.current; val uri = LocalUriHandler.current
    val action = c.str("action", "send")
    val on = live.valueOf(scope, c) == true
    val sentKey = scope.key(c.id, "sent")
    val sent = live.bool(sentKey)
    Row {
        Button(
            onClick = {
                runEffects(ComponentDispatcher.onButton(c), actions, { clipboard.setText(AnnotatedString(it)) }, { runCatching { uri.openUri(it) } })
                when (action) {
                    "toggle" -> live.write(scope, c, !on)
                    "send" -> live.set(sentKey, true)
                    "copy" -> live.set(sentKey, true)
                }
            },
            enabled = when (action) { "send" -> !sent && actions.canSend; else -> true },
            modifier = Modifier.testTag(c.id)
        ) { Text(if (action == "copy" && sent) "Copied" else ComponentDispatcher.buttonLabel(c, on), style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
fun ProgressControl(c: RcComponent) {
    RcCard {
        val label = c.str("label")
        val max = (c.num("max") ?: 100.0).coerceAtLeast(1.0)
        val v = (c.num("value") ?: 0.0).coerceIn(0.0, max)
        if (label.isNotBlank()) Row { Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)); if (!c.bool("indeterminate")) Text("${(v / max * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium) }
        if (c.bool("indeterminate")) LinearProgressIndicator(Modifier.fillMaxWidth().testTag(c.id))
        else LinearProgressIndicator(progress = { (v / max).toFloat() }, modifier = Modifier.fillMaxWidth().testTag(c.id))
    }
}
