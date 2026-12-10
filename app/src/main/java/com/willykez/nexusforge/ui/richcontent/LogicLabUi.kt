package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.Demux
import com.willykez.nexusforge.richcontent.Mux
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

private fun Boolean.bit() = if (this) "1" else "0"

@Composable
private fun Led(on: Boolean, label: String, selected: Boolean, tag: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}.testTag(tag)) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(if (on) SuccessGreen else MaterialTheme.colorScheme.surfaceVariant)
                .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) { Text(on.bit(), color = if (on) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace) }
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LabSwitch(name: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
        Text(on.bit(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Cell(text: String, width: Int, bold: Boolean = false, color: Color = Color.Unspecified) {
    Text(text, modifier = Modifier.width(width.dp).padding(vertical = 3.dp), textAlign = TextAlign.Center, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color)
}

/**
 * 1-to-4 demultiplexer lab. The three controls are exactly D, S1 and S0 (a model can never duplicate or mislabel
 * them) and every output is computed here from [Demux], never taken from model text.
 */
@Composable
fun DemuxLab(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val kD = scope.key(c.id, "d"); val kS1 = scope.key(c.id, "s1"); val kS0 = scope.key(c.id, "s0")
    val kNote = scope.key(c.id, "note"); val kAuto = scope.key(c.id, "auto")
    val d = live.bool(kD); val s1 = live.bool(kS1); val s0 = live.bool(kS0)
    val auto = live.bool(kAuto, c.bool("autoDemo"))
    val row = Demux.row(d, s1, s0)
    val note = live.str(kNote, Demux.explain(d, s1, s0))

    LaunchedEffect(auto) {
        while (auto) {
            delay(1400)
            val next = (Demux.indexOf(live.bool(kD), live.bool(kS1), live.bool(kS0)) + 1) % 8
            val nd = next and 4 != 0; val n1 = next and 2 != 0; val n0 = next and 1 != 0
            live.set(kD, nd); live.set(kS1, n1); live.set(kS0, n0)
            live.set(kNote, "Auto demo: D=${nd.bit()}, S1=${n1.bit()}, S0=${n0.bit()}. " + Demux.explain(nd, n1, n0))
        }
    }

    RcCard(Modifier.testTag("demux-${c.id}")) {
        Text(c.str("title", "1-to-4 DEMUX laboratory"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LabSwitch("D", d, "demux-d") { live.set(kD, it); live.set(kNote, Demux.describeChange("D", it, it, s1, s0)) }
            LabSwitch("S1", s1, "demux-s1") { live.set(kS1, it); live.set(kNote, Demux.describeChange("S1", it, d, it, s0)) }
            LabSwitch("S0", s0, "demux-s0") { live.set(kS0, it); live.set(kNote, Demux.describeChange("S0", it, d, s1, it)) }
        }
        Text("Selection S1S0 = ${Demux.bits(s1, s0)}₂ = ${row.selected}  →  routes D to Y${row.selected}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.testTag("demux-selection"))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.y.forEachIndexed { i, on -> Led(on, "Y$i", i == row.selected, "demux-y$i") }
        }
        Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("demux-note"))
        Demux.EQUATIONS.forEach { Text(it, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace) }

        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row { listOf("D", "S1", "S0", "Y0", "Y1", "Y2", "Y3").forEach { Cell(it, 40, bold = true) } }
            Demux.truthTable().forEachIndexed { i, r ->
                val current = i == Demux.indexOf(d, s1, s0)
                Surface(color = if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent, shape = RoundedCornerShape(6.dp), modifier = Modifier.testTag("demux-row-$i")) {
                    Row {
                        Cell(r.d.bit(), 40, current); Cell(r.s1.bit(), 40, current); Cell(r.s0.bit(), 40, current)
                        r.y.forEach { y -> Cell(y.bit(), 40, y, if (y) SuccessGreen else Color.Unspecified) }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { live.set(kAuto, false); live.set(kD, false); live.set(kS1, false); live.set(kS0, false); live.set(kNote, "Reset: D=0, S1=0, S0=0. " + Demux.explain(false, false, false)) }, modifier = Modifier.testTag("demux-reset")) { Text("Reset") }
            Button(onClick = { live.set(kAuto, !auto) }, modifier = Modifier.testTag("demux-auto")) { Text(if (auto) "Stop auto demo" else "Auto demo") }
        }
    }
}

/** 4-to-1 multiplexer lab: four data inputs, two select lines, one output computed by [Mux]. */
@Composable
fun MuxLab(c: RcComponent) {
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val keys = listOf("i0", "i1", "i2", "i3").map { scope.key(c.id, it) }
    val kS1 = scope.key(c.id, "s1"); val kS0 = scope.key(c.id, "s0"); val kAuto = scope.key(c.id, "auto")
    val inputs = keys.map { live.bool(it) }
    val s1 = live.bool(kS1); val s0 = live.bool(kS0)
    val auto = live.bool(kAuto, c.bool("autoDemo"))
    val sel = (if (s1) 2 else 0) + (if (s0) 1 else 0)
    val y = Mux.output(inputs, s1, s0)

    LaunchedEffect(auto) {
        while (auto) {
            delay(1400)
            val cur = (if (live.bool(kS1)) 2 else 0) + (if (live.bool(kS0)) 1 else 0)
            val next = (cur + 1) % 4
            live.set(kS1, next and 2 != 0); live.set(kS0, next and 1 != 0)
        }
    }

    RcCard(Modifier.testTag("mux-${c.id}")) {
        Text(c.str("title", "4-to-1 MUX laboratory"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            inputs.forEachIndexed { i, v -> LabSwitch("I$i", v, "mux-i$i") { live.set(keys[i], it) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LabSwitch("S1", s1, "mux-s1") { live.set(kS1, it) }
            LabSwitch("S0", s0, "mux-s0") { live.set(kS0, it) }
            Led(y, "Y", true, "mux-y")
        }
        Text("S1S0 = ${Demux.bits(s1, s0)}₂ = $sel  →  Y = I$sel = ${y.bit()}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.testTag("mux-selection"))
        Text(Mux.EQUATION, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row { listOf("S1", "S0", "selected", "Y").forEach { Cell(it, if (it == "selected") 64 else 40, bold = true) } }
            Mux.truthTable(inputs).forEach { r ->
                val current = r.selected == sel
                Surface(color = if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent, shape = RoundedCornerShape(6.dp), modifier = Modifier.testTag("mux-row-${r.selected}")) {
                    Row { Cell(r.s1.bit(), 40, current); Cell(r.s0.bit(), 40, current); Cell("I${r.selected}", 64, current); Cell(r.y.bit(), 40, r.y, if (r.y) SuccessGreen else Color.Unspecified) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { live.set(kAuto, false); keys.forEach { live.set(it, false) }; live.set(kS1, false); live.set(kS0, false) }, modifier = Modifier.testTag("mux-reset")) { Text("Reset") }
            Button(onClick = { live.set(kAuto, !auto) }, modifier = Modifier.testTag("mux-auto")) { Text(if (auto) "Stop auto demo" else "Auto demo") }
        }
    }
}
