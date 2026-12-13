package com.willykez.nexusforge.ui.markdown

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Display math ($$…$$): a real layout (stacked fractions, limits, bars) that scrolls sideways if it is wider than the screen. */
@Composable
fun MathBlock(tex: String, modifier: Modifier = Modifier) {
    val tree = remember(tex) { Latex.parse(tex) }
    val color = MaterialTheme.colorScheme.onSurface
    Box(modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()).testTag("math-block"), contentAlignment = Alignment.Center) {
        MathNode(tree, 18.sp, color)
    }
}

@Composable
fun MathNode(t: Tex, size: TextUnit, color: Color) {
    val small = size * 0.7f
    when (t) {
        is Tex.Run -> if (t.text.isNotEmpty()) Text(t.text, fontSize = size, color = color, fontFamily = FontFamily.Serif, fontStyle = if (t.italic) FontStyle.Italic else FontStyle.Normal)
        is Tex.Row -> Row(verticalAlignment = Alignment.CenterVertically) { t.items.forEach { MathNode(it, size, color) } }
        is Tex.Space -> Spacer(Modifier.width(with(LocalDensity.current) { (size * t.em).toDp() }))
        is Tex.Frac -> Column(Modifier.width(IntrinsicSize.Max).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MathNode(t.num, size * 0.9f, color)
            HorizontalDivider(Modifier.fillMaxWidth().padding(vertical = 1.dp), color = color, thickness = 1.dp)
            MathNode(t.den, size * 0.9f, color)
        }
        is Tex.Script -> {
            if (t.limits) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (t.sup != null) MathNode(t.sup, small, color)
                MathNode(t.base, size * 1.2f, color)
                if (t.sub != null) MathNode(t.sub, small, color)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                MathNode(t.base, size, color)
                Column(horizontalAlignment = Alignment.Start) {
                    if (t.sup != null) MathNode(t.sup, small, color) else if (t.sub != null) Spacer(Modifier.width(0.dp).padding(top = with(LocalDensity.current) { small.toDp() }))
                    if (t.sub != null) MathNode(t.sub, small, color) else if (t.sup != null) Spacer(Modifier.padding(top = with(LocalDensity.current) { small.toDp() }))
                }
            }
        }
        is Tex.Matrix -> {
            val cols = t.rows.maxOf { it.size }
            val leftAlign = t.left == "{" && t.right.isEmpty() || t.left.isEmpty() && t.right.isEmpty()
            val bracketSize = size * (1f + 0.5f * (t.rows.size - 1)).coerceAtMost(3.2f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.left.isNotEmpty()) Text(t.left, fontSize = bracketSize, color = color, fontFamily = FontFamily.Serif)
                Row(Modifier.padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(with(LocalDensity.current) { (size * 0.9f).toDp() })) {
                    for (col in 0 until cols) {
                        Column(horizontalAlignment = if (leftAlign) Alignment.Start else Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (row in t.rows) { val cell = row.getOrNull(col); if (cell != null) MathNode(cell, size, color) else Spacer(Modifier.padding(top = with(LocalDensity.current) { size.toDp() })) }
                        }
                    }
                }
                if (t.right.isNotEmpty()) Text(t.right, fontSize = bracketSize, color = color, fontFamily = FontFamily.Serif)
            }
        }
        is Tex.Over -> Box(Modifier.padding(top = 3.dp).drawBehind { drawLine(color, Offset(0f, 0f), Offset(this.size.width, 0f), strokeWidth = 1.5f) }) { MathNode(t.content, size, color) }
        is Tex.Sqrt -> Row(verticalAlignment = Alignment.CenterVertically) {
            if (t.index != null) MathNode(t.index, small, color)
            Text("√", fontSize = size * 1.2f, color = color)
            Box(Modifier.padding(top = 3.dp).drawBehind { drawLine(color, Offset(0f, 0f), Offset(this.size.width, 0f), strokeWidth = 1.5f) }) { MathNode(t.content, size, color) }
        }
    }
}
