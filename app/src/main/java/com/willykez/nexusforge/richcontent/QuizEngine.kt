package com.willykez.nexusforge.richcontent

/** Immutable quiz state. Every transition returns a new state; nothing here touches the UI. */
data class QuizState(
    val current: Int = 0,
    val answers: Map<Int, Int> = emptyMap(),
    val submitted: Boolean = false
)

data class QuizResult(val correct: Int, val total: Int, val answered: Int) {
    val percent: Int get() = if (total == 0) 0 else Math.round(correct * 100f / total)
}

object QuizEngine {
    fun select(m: QuizModel, s: QuizState, question: Int, option: Int): QuizState {
        if (s.submitted) return s
        val q = m.questions.getOrNull(question) ?: return s
        if (option !in q.options.indices) return s
        return s.copy(answers = s.answers + (question to option))
    }

    fun goTo(m: QuizModel, s: QuizState, index: Int): QuizState = s.copy(current = index.coerceIn(0, (m.questions.size - 1).coerceAtLeast(0)))
    fun next(m: QuizModel, s: QuizState) = goTo(m, s, s.current + 1)
    fun previous(m: QuizModel, s: QuizState) = goTo(m, s, s.current - 1)

    fun unanswered(m: QuizModel, s: QuizState): List<Int> = m.questions.indices.filter { it !in s.answers }
    fun submit(s: QuizState): QuizState = s.copy(submitted = true)
    fun restart(): QuizState = QuizState()

    fun isCorrect(m: QuizModel, s: QuizState, question: Int): Boolean? {
        val picked = s.answers[question] ?: return null
        return picked == m.questions.getOrNull(question)?.correct
    }

    fun score(m: QuizModel, s: QuizState): QuizResult =
        QuizResult(m.questions.indices.count { s.answers[it] == m.questions[it].correct }, m.questions.size, s.answers.size)

    /** Fraction of questions answered (before submit) — drives the progress bar. */
    fun progress(m: QuizModel, s: QuizState): Float = if (m.questions.isEmpty()) 0f else s.answers.size.toFloat() / m.questions.size

    /** Persistence helpers: the state store keeps primitives, so a state round-trips through a string. */
    fun encode(s: QuizState): String = "${s.current}|${if (s.submitted) 1 else 0}|" + s.answers.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
    fun decode(raw: String?): QuizState {
        if (raw.isNullOrBlank()) return QuizState()
        val p = raw.split("|")
        if (p.size < 3) return QuizState()
        val answers = p[2].split(",").mapNotNull { e -> e.split(":").takeIf { it.size == 2 }?.let { (a, b) -> a.toIntOrNull()?.let { k -> b.toIntOrNull()?.let { v -> k to v } } } }.toMap()
        return QuizState(p[0].toIntOrNull() ?: 0, answers, p[1] == "1")
    }
}
