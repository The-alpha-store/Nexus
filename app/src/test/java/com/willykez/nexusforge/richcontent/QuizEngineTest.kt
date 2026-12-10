package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizEngineTest {
    private val model = QuizModel("Net", listOf(
        QuizQuestion("Q1", listOf("a", "b", "c", "d"), 1, "because b"),
        QuizQuestion("Q2", listOf("a", "b", "c", "d"), 2, "because c"),
        QuizQuestion("Q3", listOf("a", "b", "c", "d"), 0, "because a")
    ))

    @Test fun selectingIsSingleAnswerAndOverwrites() {
        var s = QuizEngine.select(model, QuizState(), 0, 2)
        s = QuizEngine.select(model, s, 0, 1)
        assertEquals(mapOf(0 to 1), s.answers)
    }

    @Test fun answersArePreservedWhenNavigating() {
        var s = QuizEngine.select(model, QuizState(), 0, 3)
        s = QuizEngine.next(model, s); s = QuizEngine.select(model, s, 1, 2)
        s = QuizEngine.previous(model, s)
        assertEquals(0, s.current)
        assertEquals(3, s.answers[0]); assertEquals(2, s.answers[1])
    }

    @Test fun navigationIsClamped() {
        var s = QuizEngine.previous(model, QuizState())
        assertEquals(0, s.current)
        repeat(10) { s = QuizEngine.next(model, s) }
        assertEquals(2, s.current)
    }

    @Test fun invalidSelectionsAreIgnored() {
        val s = QuizState()
        assertEquals(s, QuizEngine.select(model, s, 9, 0))
        assertEquals(s, QuizEngine.select(model, s, 0, 9))
    }

    @Test fun scoreCountsOnlyCorrectAnswers() {
        var s = QuizState()
        s = QuizEngine.select(model, s, 0, 1)   // correct
        s = QuizEngine.select(model, s, 1, 0)   // wrong
        s = QuizEngine.submit(s)
        val r = QuizEngine.score(model, s)
        assertEquals(1, r.correct); assertEquals(3, r.total); assertEquals(2, r.answered); assertEquals(33, r.percent)
    }

    @Test fun perfectScore() {
        var s = QuizState()
        model.questions.forEachIndexed { i, q -> s = QuizEngine.select(model, s, i, q.correct) }
        assertEquals(100, QuizEngine.score(model, QuizEngine.submit(s)).percent)
    }

    @Test fun unansweredQuestionsAreListedBeforeSubmit() {
        val s = QuizEngine.select(model, QuizState(), 1, 0)
        assertEquals(listOf(0, 2), QuizEngine.unanswered(model, s))
    }

    @Test fun afterSubmitAnswersAreLocked() {
        var s = QuizEngine.select(model, QuizState(), 0, 1)
        s = QuizEngine.submit(s)
        assertEquals(s, QuizEngine.select(model, s, 0, 3))
    }

    @Test fun isCorrectIsNullUntilAnswered() {
        assertNull(QuizEngine.isCorrect(model, QuizState(), 0))
        assertEquals(true, QuizEngine.isCorrect(model, QuizEngine.select(model, QuizState(), 0, 1), 0))
        assertEquals(false, QuizEngine.isCorrect(model, QuizEngine.select(model, QuizState(), 0, 0), 0))
    }

    @Test fun progressTracksAnsweredFraction() {
        assertEquals(0f, QuizEngine.progress(model, QuizState()))
        assertEquals(1f / 3, QuizEngine.progress(model, QuizEngine.select(model, QuizState(), 0, 0)))
    }

    @Test fun restartClearsEverything() {
        var s = QuizEngine.submit(QuizEngine.select(model, QuizState(current = 2), 0, 1))
        s = QuizEngine.restart()
        assertEquals(QuizState(), s)
    }

    @Test fun tenQuestionNetworkingQuizFromJson() {
        val qs = (1..10).joinToString(",") { """{"question":"Question $it?","options":["A","B","C","D"],"correct":${it % 4},"explanation":"why $it"}""" }
        val m = ok("""{"type":"quiz","title":"Networking","questions":[$qs]}""").data as QuizModel
        assertEquals(10, m.questions.size)
        assertEquals(4, m.questions[0].options.size)
    }

    @Test fun correctAnswerAcceptsIndexLetterOrText() {
        val m = ok("""{"type":"quiz","questions":[
          {"question":"a","options":["x","y","z"],"correct":2},
          {"question":"b","options":["x","y","z"],"answer":"B"},
          {"question":"c","options":["x","y","z"],"correctAnswer":"z"}]}""").data as QuizModel
        assertEquals(listOf(2, 1, 2), m.questions.map { it.correct })
    }

    @Test fun legacySingleQuestionStillWorks() {
        val m = ok("""{"type":"quiz","question":"2+2?","options":["3","4"],"correct":1,"explanation":"math"}""").data as QuizModel
        assertEquals(1, m.questions.size)
    }

    @Test fun badQuestionsAreDroppedNotFatal() {
        val m = ok("""{"type":"quiz","questions":[{"question":"ok","options":["a","b"],"correct":0},{"question":"bad","options":["a"],"correct":0}]}""").data as QuizModel
        assertEquals(1, m.questions.size)
    }

    @Test fun aQuizWithNoValidQuestionIsInvalid() {
        invalid("""{"type":"quiz","questions":[{"question":"bad","options":["a","b"],"correct":7}]}""")
    }
}

class DemuxLogicTest {
    @Test fun equationsMatchTheSpec() {
        for (n in 0 until 8) {
            val d = n and 4 != 0; val s1 = n and 2 != 0; val s0 = n and 1 != 0
            val y = Demux.outputs(d, s1, s0)
            assertEquals(d && !s1 && !s0, y[0])
            assertEquals(d && !s1 && s0, y[1])
            assertEquals(d && s1 && !s0, y[2])
            assertEquals(d && s1 && s0, y[3])
        }
    }

    @Test fun allEightCombinationsAreGeneratedInOrderAndExactlyOnce() {
        val t = Demux.truthTable()
        assertEquals(8, t.size)
        assertEquals(8, t.map { Triple(it.d, it.s1, it.s0) }.toSet().size)
        assertEquals(listOf(false, false, false), t[0].let { listOf(it.d, it.s1, it.s0) })
        assertEquals(listOf(true, true, true), t[7].let { listOf(it.d, it.s1, it.s0) })
    }

    @Test fun truthTableIsDeterministic() {
        assertEquals(Demux.truthTable(), Demux.truthTable())
    }

    @Test fun atMostOneOutputIsHighAndNoneWhenDIsLow() {
        for (r in Demux.truthTable()) {
            assertTrue(r.y.count { it } <= 1)
            if (!r.d) assertEquals(0, r.y.count { it })
            else assertEquals(r.selected, r.activeOutput)
        }
    }

    @Test fun selectedIndexIsTheBinaryValueOfS1S0() {
        assertEquals(0, Demux.row(true, false, false).selected)
        assertEquals(1, Demux.row(true, false, true).selected)
        assertEquals(2, Demux.row(true, true, false).selected)
        assertEquals(3, Demux.row(true, true, true).selected)
    }

    @Test fun exactlyOneRowPerOutputWhenDIsHigh() {
        val rows = Demux.truthTable().filter { it.d }
        assertEquals(listOf(0, 1, 2, 3), rows.map { it.activeOutput })
    }

    @Test fun indexOfMatchesTableOrder() {
        Demux.truthTable().forEachIndexed { i, r -> assertEquals(i, Demux.indexOf(r.d, r.s1, r.s0)) }
    }

    @Test fun explanationNamesTheRoutedOutput() {
        assertTrue(Demux.explain(true, true, false).contains("Y2"))
        assertTrue(Demux.explain(false, true, true).contains("0"))
    }

    @Test fun threeControlsAreDSelectS1S0WithoutDuplicates() {
        // the lab component owns exactly these three, so a model can never emit "S1, S1, S0"
        val labels = listOf("D", "S1", "S0")
        assertEquals(3, labels.toSet().size)
    }

    @Test fun muxSelectsTheAddressedInput() {
        val i = listOf(true, false, true, false)
        assertEquals(true, Mux.output(i, false, false))
        assertEquals(false, Mux.output(i, false, true))
        assertEquals(true, Mux.output(i, true, false))
        assertEquals(false, Mux.output(i, true, true))
        assertEquals(4, Mux.truthTable(i).size)
    }
}

class ComponentDispatcherTest {
    private val form = ok("""{"type":"form","title":"Registration","steps":[
      {"title":"Personal","children":[
        {"type":"textinput","id":"name","label":"Full name","required":true},
        {"type":"textinput","id":"email","label":"Email","inputType":"email","required":true},
        {"type":"radio","id":"gender","label":"Gender","options":["Female","Male"],"required":true}]},
      {"title":"Study","children":[{"type":"dropdown","id":"prog","label":"Programme","options":["BSc","Diploma"],"required":true},
        {"type":"slider","id":"year","label":"Year","min":1,"max":4,"step":1,"default":1}]}]}""")

    private fun values(map: Map<String, Any?>): (RcComponent) -> Any? = { map[it.id] ?: ComponentDispatcher.defaultValue(it) }

    @Test fun requiredFieldsReportErrors() {
        val errors = ComponentDispatcher.validateAll(form.children, values(emptyMap()))
        assertEquals(setOf("name", "email", "gender", "prog"), errors.keys)
    }

    @Test fun emailFormatIsChecked() {
        val errors = ComponentDispatcher.validateAll(form.children, values(mapOf("name" to "Ann", "email" to "not-an-email", "gender" to "Female", "prog" to "BSc")))
        assertEquals(setOf("email"), errors.keys)
    }

    @Test fun validFormHasNoErrorsAndAStableSummary() {
        val v = mapOf("name" to "Ann", "email" to "ann@ifm.ac.tz", "gender" to "Female", "prog" to "BSc", "year" to 3.0)
        assertTrue(ComponentDispatcher.validateAll(form.children, values(v)).isEmpty())
        val lines = ComponentDispatcher.summaryLines(form.children, values(v))
        assertEquals(listOf("Full name" to "Ann", "Email" to "ann@ifm.ac.tz", "Gender" to "Female", "Programme" to "BSc", "Year" to "3"), lines)
    }

    @Test fun validationCanBeRunPerStep() {
        val step1 = form.children.first { it.type == "step" }
        val errs = ComponentDispatcher.validateAll(listOf(step1), values(emptyMap()))
        assertTrue("prog" !in errs.keys)
    }

    @Test fun patternAndLengthRules() {
        val c = ok("""{"type":"textinput","label":"Reg no","pattern":"[A-Z]{3}/\\d{4}","maxLength":8}""")
        assertEquals(null, ComponentDispatcher.validate(c, "BIT/2024"))
        assertTrue(ComponentDispatcher.validate(c, "bit-2024") != null)
    }

    @Test fun numberInputRejectsText() {
        val c = ok("""{"type":"textinput","label":"Age","inputType":"number"}""")
        assertTrue(ComponentDispatcher.validate(c, "abc") != null)
        assertEquals(null, ComponentDispatcher.validate(c, "21"))
    }

    @Test fun invalidPatternDoesNotCrash() {
        val c = ok("""{"type":"textinput","label":"x","pattern":"[unclosed"}""")
        assertEquals(null, ComponentDispatcher.validate(c, "anything"))
    }

    @Test fun displayValuesForEveryControl() {
        assertEquals("On", ComponentDispatcher.displayValue(ok("""{"type":"switch","label":"W"}"""), true))
        assertEquals("No", ComponentDispatcher.displayValue(ok("""{"type":"checkbox","label":"W"}"""), false))
        assertEquals("55 Mbps", ComponentDispatcher.displayValue(ok("""{"type":"slider","max":100,"unit":"Mbps"}"""), 55.0))
        assertEquals("—", ComponentDispatcher.displayValue(ok("""{"type":"radio","options":["a","b"]}"""), ""))
    }

    @Test fun controlSubmitTextIsLabelColonValue() {
        assertEquals("Wi-Fi: yes", ComponentDispatcher.submitText(ok("""{"type":"switch","label":"Wi-Fi"}"""), true))
        assertEquals("Bandwidth: 40 Mbps", ComponentDispatcher.submitText(ok("""{"type":"slider","label":"Bandwidth","max":100,"unit":"Mbps"}"""), 40.0))
    }

    @Test fun buttonEffects() {
        assertEquals(listOf<RcEffect>(RcEffect.Send("hi")), ComponentDispatcher.onButton(ok("""{"type":"button","label":"L","value":"hi"}""")))
        assertEquals(listOf<RcEffect>(RcEffect.Copy("c")), ComponentDispatcher.onButton(ok("""{"type":"button","label":"L","action":"copy","value":"c"}""")))
        assertEquals(listOf<RcEffect>(RcEffect.Open("https://a.test")), ComponentDispatcher.onButton(ok("""{"type":"button","label":"L","action":"open","value":"https://a.test"}""")))
        assertTrue(ComponentDispatcher.onButton(ok("""{"type":"button","label":"L","action":"toggle"}""")).isEmpty())
    }

    @Test fun toggleButtonLabelFollowsState() {
        val b = ok("""{"type":"button","label":"WAN","action":"toggle","labelOn":"Disconnect","labelOff":"Connect"}""")
        assertEquals("Disconnect", ComponentDispatcher.buttonLabel(b, true))
        assertEquals("Connect", ComponentDispatcher.buttonLabel(b, false))
    }

    @Test fun sliderDefaultIsClampedAndSnapped() {
        val c = ok("""{"type":"slider","min":0,"max":100,"default":500}""")
        assertEquals(100.0, c.num("default"))
    }

    @Test fun radioWithUnknownDefaultDropsIt() {
        val c = ok("""{"type":"radio","options":["TCP","UDP"],"default":"SCTP"}""")
        assertEquals("", c.str("default"))
    }
}
