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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.QuizEngine
import com.willykez.nexusforge.richcontent.QuizModel
import com.willykez.nexusforge.richcontent.QuizState
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.ui.markdown.MarkdownText
import com.willykez.nexusforge.ui.theme.ErrorRed
import com.willykez.nexusforge.ui.theme.SuccessGreen

/**
 * Multi-question quiz. All state (current question, answers, submitted, review mode) is one encoded string in the
 * state store, driven by the pure [QuizEngine]: it survives scrolling, streaming re-parses and rotation.
 */
@Composable
fun QuizView(c: RcComponent) {
    val model = c.data as? QuizModel ?: return InvalidView("quiz has no data", "quiz")
    val live = LocalLiveState.current; val scope = LocalRcScope.current
    val key = scope.key(c.id, "quiz"); val reviewKey = scope.key(c.id, "review")
    val state = QuizEngine.decode(live.str(key))
    val reviewing = live.bool(reviewKey)
    val save = { s: QuizState -> live.set(key, QuizEngine.encode(s)) }
    val n = model.questions.size
    val showResult = state.submitted && !reviewing

    RcCard(Modifier.testTag("quiz-${c.id}")) {
        if (model.title.isNotBlank()) Text(model.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

        if (showResult) {
            val r = QuizEngine.score(model, state)
            Text("Score: ${r.correct} / ${r.total} (${r.percent}%)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (r.percent >= 50) SuccessGreen else ErrorRed, modifier = Modifier.testTag("quiz-score"))
            LinearProgressIndicator(progress = { r.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = if (r.percent >= 50) SuccessGreen else ErrorRed)
            model.questions.forEachIndexed { i, q ->
                val ok = QuizEngine.isCorrect(model, state, i)
                Row(Modifier.fillMaxWidth().clickable { live.set(reviewKey, true); save(state.copy(current = i)) }.padding(vertical = 4.dp).testTag("quiz-result-$i"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (ok) { true -> "✓"; false -> "✗"; null -> "–" }, color = when (ok) { true -> SuccessGreen; false -> ErrorRed; null -> MaterialTheme.colorScheme.onSurfaceVariant }, fontWeight = FontWeight.Bold)
                    Text("${i + 1}. ${q.prompt}", style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { live.set(reviewKey, true); save(state.copy(current = 0)) }, modifier = Modifier.testTag("quiz-review")) { Text("Review answers") }
                Button(onClick = { live.set(reviewKey, null); save(QuizEngine.restart()) }, modifier = Modifier.testTag("quiz-restart")) { Text("Restart") }
            }
            return@RcCard
        }

        val q = model.questions[state.current.coerceIn(0, n - 1)]
        val qi = state.current.coerceIn(0, n - 1)
        Text("Question ${qi + 1} of $n  ·  ${state.answers.size} answered", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("quiz-position"))
        LinearProgressIndicator(progress = { QuizEngine.progress(model, state) }, modifier = Modifier.fillMaxWidth().testTag("quiz-progress"))
        MarkdownText(q.prompt, allowComponents = false)

        val picked = state.answers[qi]
        q.options.forEachIndexed { oi, text ->
            val chosen = picked == oi
            val (border, fill) = when {
                state.submitted && oi == q.correct -> SuccessGreen to SuccessGreen.copy(alpha = 0.12f)
                state.submitted && chosen -> ErrorRed to ErrorRed.copy(alpha = 0.12f)
                chosen -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f) to Color.Transparent
            }
            Surface(
                shape = RoundedCornerShape(12.dp), color = fill, border = BorderStroke(1.dp, border),
                modifier = Modifier.fillMaxWidth().testTag("quiz-option-$qi-$oi").clickable(enabled = !state.submitted) { save(QuizEngine.select(model, state, qi, oi)) }
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = if (chosen) border else MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(26.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text(('A' + oi).toString(), style = MaterialTheme.typography.labelMedium, color = if (chosen) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }

        if (state.submitted) {
            val ok = picked == q.correct
            Text(if (picked == null) "Not answered. Correct: ${('A' + q.correct)}" else if (ok) "Correct" else "Incorrect. Correct answer: ${('A' + q.correct)}",
                color = if (ok) SuccessGreen else ErrorRed, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("quiz-feedback"))
            if (q.explanation.isNotBlank()) MarkdownText(q.explanation, allowComponents = false)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { save(QuizEngine.previous(model, state)) }, enabled = qi > 0, modifier = Modifier.testTag("quiz-prev")) { Text("Previous") }
            if (state.submitted) {
                TextButton(onClick = { live.set(reviewKey, null) }, modifier = Modifier.testTag("quiz-back-to-score")) { Text("Back to score") }
            } else if (qi < n - 1) {
                Button(onClick = { save(QuizEngine.next(model, state)) }, modifier = Modifier.testTag("quiz-next")) { Text("Next") }
            } else {
                val missing = QuizEngine.unanswered(model, state).size
                Button(onClick = { save(QuizEngine.submit(state)) }, modifier = Modifier.testTag("quiz-submit")) { Text(if (missing > 0) "Submit ($missing unanswered)" else "Submit") }
            }
            if (state.submitted && qi < n - 1) TextButton(onClick = { save(QuizEngine.next(model, state)) }, modifier = Modifier.testTag("quiz-next")) { Text("Next") }
        }
        if (!state.submitted && qi < n - 1 && state.answers.size == n) {
            Button(onClick = { save(QuizEngine.submit(state)) }, modifier = Modifier.fillMaxWidth().testTag("quiz-submit")) { Text("Submit") }
        }
    }
}
