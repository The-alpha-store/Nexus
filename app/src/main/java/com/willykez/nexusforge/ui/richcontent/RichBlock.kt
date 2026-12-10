package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.RcBlock
import com.willykez.nexusforge.richcontent.RcParse
import com.willykez.nexusforge.ui.components.CodeCard

/**
 * One ```ui fence inside an assistant message.
 *  - valid      -> the native component, keyed by (messageId, fence position) so its state is stable
 *  - streaming  -> a small placeholder; nothing half-parsed is ever drawn, so nothing flickers or resets
 *  - invalid    -> the reason plus the raw payload as a code card, so a bad block never hides what the model wrote
 */
@Composable
fun RichBlock(block: RcBlock.Component, messageId: String, messageStreaming: Boolean) {
    val scope = remember(messageId, block.key) { RcScope(messageId, block.key) }
    CompositionLocalProvider(LocalRcScope provides scope, LocalInContainer provides false) {
        when (val p = block.parse) {
            is RcParse.Ok -> RichComponent(p.component, Modifier.padding(vertical = 4.dp))
            is RcParse.Streaming ->
                if (messageStreaming) StreamingPlaceholder(p.typeHint)
                else Fallback(block.raw, "the block was cut off before it was complete")
            is RcParse.Invalid -> Fallback(block.raw, p.issues.firstOrNull()?.message ?: "invalid component")
        }
    }
}

@Composable
private fun StreamingPlaceholder(typeHint: String?) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("rc-streaming"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Building ${typeHint ?: "interactive component"}…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Fallback(raw: String, reason: String) {
    Column(Modifier.testTag("rc-fallback"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InvalidView(reason, "interactive block")
        if (raw.isNotBlank()) CodeCard(code = raw, language = "json", title = "Interactive block (couldn't be rendered)", showShare = false, modifier = Modifier.padding(vertical = 2.dp))
    }
}
