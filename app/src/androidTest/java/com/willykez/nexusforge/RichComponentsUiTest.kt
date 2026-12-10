package com.willykez.nexusforge

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.willykez.nexusforge.richcontent.ComponentStateStore
import com.willykez.nexusforge.ui.markdown.ChatActions
import com.willykez.nexusforge.ui.markdown.LocalChatActions
import com.willykez.nexusforge.ui.markdown.MarkdownText
import com.willykez.nexusforge.ui.richcontent.LiveState
import com.willykez.nexusforge.ui.richcontent.LocalLiveState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Drives the REAL entry point (MarkdownText with a ```ui fence) and checks behaviour, not just that something drew:
 * every test performs an interaction and asserts the displayed state changed.
 */
class RichComponentsUiTest {
    @get:Rule val rule = createComposeRule()

    private val sent = mutableListOf<String>()
    private val store = ComponentStateStore()

    private fun fence(json: String) = "```ui\n$json\n```"

    private fun show(markdown: String, messageId: String = "m1", streaming: Boolean = false) {
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLiveState provides LiveState(store), LocalChatActions provides ChatActions(send = { sent += it })) {
                    Column { MarkdownText(markdown, messageId = messageId, isStreaming = streaming) }
                }
            }
        }
    }

    private val panel = fence("""{"type":"group","id":"net","title":"Network","children":[
        {"type":"switch","id":"wifi","label":"Wi-Fi","default":false},
        {"type":"checkbox","id":"dns","label":"DNS"},
        {"type":"radio","id":"proto","label":"Protocol","options":["TCP","UDP"],"default":"TCP"},
        {"type":"dropdown","id":"iface","label":"Interface","options":["eth0","wlan0"]},
        {"type":"slider","id":"bw","label":"Bandwidth","min":0,"max":100,"step":1,"default":10,"unit":"Mbps"},
        {"type":"textinput","id":"ip","label":"IP address"},
        {"type":"button","id":"wan","label":"Connect","action":"toggle","labelOn":"Disconnect","labelOff":"Connect","name":"WAN","stateOn":"Connected","stateOff":"Disconnected"},
        {"type":"summary","id":"sum"}]}""")

    @Test fun switchUpdatesTheLiveSummary() {
        show(panel)
        rule.onNodeWithTag("summary-value-Wi-Fi").assertTextEquals("Off")
        rule.onNodeWithTag("wifi").performClick()
        rule.onNodeWithTag("summary-value-Wi-Fi").assertTextEquals("On")
    }

    @Test fun checkboxToggles() {
        show(panel)
        rule.onNodeWithTag("summary-value-DNS").assertTextEquals("No")
        rule.onNodeWithTag("dns").performClick()
        rule.onNodeWithTag("summary-value-DNS").assertTextEquals("Yes")
    }

    @Test fun radioSelectionMovesAndSummaryFollows() {
        show(panel)
        rule.onNodeWithTag("proto-0").assertIsSelected()
        rule.onNodeWithTag("proto-1").performClick()
        rule.onNodeWithTag("proto-1").assertIsSelected()
        rule.onNodeWithTag("summary-value-Protocol").assertTextEquals("UDP")
    }

    @Test fun dropdownPicksAnOption() {
        show(panel)
        rule.onNodeWithTag("iface").performClick()
        rule.onNodeWithTag("iface-1").performClick()
        rule.onNodeWithTag("summary-value-Interface").assertTextEquals("wlan0")
    }

    @Test fun sliderChangesValueAndSummary() {
        show(panel)
        rule.onNodeWithTag("value-bw").assertTextEquals("10 Mbps")
        rule.onNodeWithTag("bw").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        rule.onNodeWithTag("value-bw").assertTextEquals("40 Mbps")
        rule.onNodeWithTag("summary-value-Bandwidth").assertTextEquals("40 Mbps")
    }

    @Test fun textInputAcceptsTypingAndShowsInSummary() {
        show(panel)
        rule.onNodeWithTag("ip").performTextInput("192.168.1.10")
        rule.onNodeWithTag("summary-value-IP address").assertTextEquals("192.168.1.10")
    }

    @Test fun toggleButtonFlipsItsLabelAndState() {
        show(panel)
        rule.onNodeWithTag("summary-value-WAN").assertTextEquals("Disconnected")
        rule.onNodeWithTag("wan").assertTextContains("Connect")
        rule.onNodeWithTag("wan").performClick()
        rule.onNodeWithTag("wan").assertTextContains("Disconnect")
        rule.onNodeWithTag("summary-value-WAN").assertTextEquals("Connected")
    }

    @Test fun choicesSendTheOptionOnce() {
        show(fence("""{"type":"choices","id":"pick","options":["Yes","No"]}"""))
        rule.onNodeWithTag("choice-pick-0").performClick()
        assertEquals(listOf("Yes"), sent)
        rule.onNodeWithTag("choice-pick-1").performClick()
        assertEquals(listOf("Yes"), sent)
    }

    @Test fun submitButtonOnAControlSendsLabelAndValueOnce() {
        show(fence("""{"type":"slider","id":"s","label":"Speed","max":10,"default":3,"submit":"Send"}"""))
        rule.onNodeWithTag("submit-s").performClick()
        assertEquals(listOf("Speed: 3"), sent)
        rule.onNodeWithTag("submit-s").performClick()
        assertEquals(1, sent.size)
    }

    // ---- forms -----------------------------------------------------------------------------------

    private val form = fence("""{"type":"form","id":"reg","title":"Registration","steps":[
      {"title":"Personal","children":[{"type":"textinput","id":"name","label":"Full name","required":true},{"type":"textinput","id":"email","label":"Email","inputType":"email","required":true}]},
      {"title":"Study","children":[{"type":"dropdown","id":"prog","label":"Programme","options":["BSc","Diploma"],"required":true}]}]}""")

    @Test fun formValidatesBeforeAdvancing() {
        show(form)
        rule.onNodeWithTag("form-next-reg").performClick()
        rule.onNodeWithText("Full name is required").assertIsDisplayed()
        rule.onNodeWithTag("name").performTextInput("Ann")
        rule.onNodeWithTag("email").performTextInput("nope")
        rule.onNodeWithTag("form-next-reg").performClick()
        rule.onNodeWithText("Enter a valid email address").assertIsDisplayed()
    }

    @Test fun formCompletesAndShowsALocalSummaryWithoutSendingAnything() {
        show(form)
        rule.onNodeWithTag("name").performTextInput("Ann")
        rule.onNodeWithTag("email").performTextInput("ann@ifm.ac.tz")
        rule.onNodeWithTag("form-next-reg").performClick()
        rule.onNodeWithText("Step 2 of 2").assertIsDisplayed()
        rule.onNodeWithTag("form-next-reg").performClick()   // programme still empty
        rule.onNodeWithText("Choose a value for Programme").assertIsDisplayed()
        rule.onNodeWithTag("prog").performClick()
        rule.onNodeWithTag("prog-0").performClick()
        rule.onNodeWithTag("form-next-reg").performClick()
        rule.onNodeWithTag("submission-summary").assertIsDisplayed()
        rule.onNodeWithText("ann@ifm.ac.tz").assertIsDisplayed()
        assertTrue(sent.isEmpty())
    }

    @Test fun formBackKeepsEnteredValues() {
        show(form)
        rule.onNodeWithTag("name").performTextInput("Ann")
        rule.onNodeWithTag("email").performTextInput("ann@ifm.ac.tz")
        rule.onNodeWithTag("form-next-reg").performClick()
        rule.onNodeWithTag("form-back-reg").performClick()
        rule.onNodeWithText("Ann").assertIsDisplayed()
    }

    @Test fun controlsNestedInAStepBodyAreRealControlsNotJson() {
        show(fence("""{"type":"steps","id":"w","title":"Panel","steps":[{"title":"One","body":"Use the switch\n```ui\n{\"type\":\"switch\",\"id\":\"sw\",\"label\":\"Wi-Fi\"}\n```"}]}"""))
        rule.onNodeWithTag("sw").performClick()
        rule.onAllNodesWithTag("rc-fallback").assertCountEquals(0)
    }

    // ---- quiz ------------------------------------------------------------------------------------

    private val quiz = fence("""{"type":"quiz","id":"q","title":"Networking","questions":[
      {"question":"Layer 3?","options":["Link","Network","Transport","App"],"correct":1,"explanation":"IP lives at layer 3"},
      {"question":"Layer 4?","options":["Link","Network","Transport","App"],"correct":2,"explanation":"TCP and UDP"}]}""")

    @Test fun quizAnswersNavigationScoreAndRestart() {
        show(quiz)
        rule.onNodeWithTag("quiz-position").assertTextContains("Question 1 of 2")
        rule.onNodeWithTag("quiz-option-0-1").performClick()
        rule.onNodeWithTag("quiz-next").performClick()
        rule.onNodeWithTag("quiz-position").assertTextContains("Question 2 of 2")
        rule.onNodeWithTag("quiz-option-1-0").performClick()           // wrong on purpose
        rule.onNodeWithTag("quiz-prev").performClick()
        rule.onNodeWithTag("quiz-position").assertTextContains("2 answered")   // answers preserved
        rule.onNodeWithTag("quiz-next").performClick()
        rule.onNodeWithTag("quiz-submit").performClick()
        rule.onNodeWithTag("quiz-score").assertTextEquals("Score: 1 / 2 (50%)")
        rule.onNodeWithTag("quiz-review").performClick()
        rule.onNodeWithText("IP lives at layer 3").assertIsDisplayed()
        rule.onNodeWithTag("quiz-back-to-score").performClick()
        rule.onNodeWithTag("quiz-restart").performClick()
        rule.onNodeWithTag("quiz-position").assertTextContains("0 answered")
    }

    // ---- logic labs ------------------------------------------------------------------------------

    @Test fun demuxRoutesDToTheSelectedOutputAndResets() {
        show(fence("""{"type":"demux","id":"dm"}"""))
        rule.onNodeWithTag("demux-d").performClick()
        rule.onNodeWithTag("demux-s1").performClick()          // S1S0 = 10 -> Y2
        rule.onNodeWithTag("demux-y2").assertTextContains("1")
        rule.onNodeWithTag("demux-y0").assertTextContains("0")
        rule.onNodeWithTag("demux-selection").assertTextContains("Y2")
        rule.onNodeWithTag("demux-s0").performClick()          // 11 -> Y3
        rule.onNodeWithTag("demux-y3").assertTextContains("1")
        rule.onNodeWithTag("demux-d").performClick()           // D = 0 -> nothing active
        rule.onNodeWithTag("demux-y3").assertTextContains("0")
        rule.onNodeWithTag("demux-reset").performClick()
        rule.onNodeWithTag("demux-selection").assertTextContains("= 0")
    }

    @Test fun demuxShowsAllEightTruthTableRows() {
        show(fence("""{"type":"demux","id":"dm"}"""))
        for (i in 0 until 8) rule.onNodeWithTag("demux-row-$i").performScrollTo().assertIsDisplayed()
    }

    @Test fun muxSelectsTheAddressedInput() {
        show(fence("""{"type":"mux","id":"mx"}"""))
        rule.onNodeWithTag("mux-i2").performClick()
        rule.onNodeWithTag("mux-y").assertTextContains("0")
        rule.onNodeWithTag("mux-s1").performClick()            // select I2
        rule.onNodeWithTag("mux-y").assertTextContains("1")
    }

    // ---- containers / charts ---------------------------------------------------------------------

    @Test fun expandableSectionsOpenAndCloseIndependently() {
        show(fence("""{"type":"expandable","id":"a","title":"FTP","body":"alpha text"}""") + "\n\n" + fence("""{"type":"expandable","id":"b","title":"SFTP","body":"beta text"}"""))
        rule.onNodeWithTag("expandable-header-a").performClick()
        rule.onNodeWithText("alpha text").assertIsDisplayed()
        rule.onAllNodesWithTag("expandable-body-b").assertCountEquals(0)
        rule.onNodeWithTag("expandable-header-b").performClick()
        rule.onNodeWithText("beta text").assertIsDisplayed()
        rule.onNodeWithTag("expandable-header-a").performClick()
        rule.onAllNodesWithTag("expandable-body-a").assertCountEquals(0)
        rule.onNodeWithText("beta text").assertIsDisplayed()
    }

    @Test fun lineAndPieChartsRender() {
        show(fence("""{"type":"chart","id":"l","kind":"line","title":"Six months","labels":["Jan","Feb","Mar"],"series":[{"name":"Avg","values":[60,70,80]}]}""") + "\n" +
            fence("""{"type":"pie_chart","id":"p","title":"Pass / fail","data":[{"label":"Pass","value":82},{"label":"Fail","value":18}]}"""))
        rule.onNodeWithTag("chart-l").assertIsDisplayed()
        rule.onNodeWithTag("chart-p").assertIsDisplayed()
        rule.onNodeWithText("Pass").assertIsDisplayed()
    }

    @Test fun chartDatasetDropdownSwitchesData() {
        show(fence("""{"type":"chart","id":"c","kind":"bar","views":[
          {"name":"Midterm","labels":["A","B"],"series":[{"name":"s","values":[1,2]}]},
          {"name":"Final","labels":["A","B"],"series":[{"name":"s","values":[30,40]}]}]}"""))
        rule.onNodeWithText("max 2", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("chart-dataset-c").performClick()
        rule.onNodeWithTag("chart-dataset-c-1").performClick()
        rule.onNodeWithText("max 40", substring = true).assertIsDisplayed()
    }

    // ---- state, streaming, fallbacks -------------------------------------------------------------

    @Test fun stateSurvivesNewStreamingTokens() {
        var text by mutableStateOf(fence("""{"type":"switch","id":"sw","label":"Wi-Fi"}"""))
        rule.setContent {
            MaterialTheme { CompositionLocalProvider(LocalLiveState provides LiveState(store), LocalChatActions provides ChatActions()) { Column { MarkdownText(text, messageId = "m1") } } }
        }
        rule.onNodeWithTag("sw").performClick()
        rule.runOnIdle { text += "\n\nMore tokens arrive after the component, and more, and more." }
        rule.onNodeWithText("More tokens", substring = true).assertIsDisplayed()
        assertEquals(true, store.get<Boolean>(ComponentStateStore.key("m1", "c0", "sw")))
    }

    @Test fun stateSurvivesLeavingAndReenteringComposition() {
        var visible by mutableStateOf(true)
        rule.setContent {
            MaterialTheme { CompositionLocalProvider(LocalLiveState provides LiveState(store), LocalChatActions provides ChatActions()) {
                if (visible) MarkdownText(fence("""{"type":"slider","id":"s","label":"S","max":100,"default":5}"""), messageId = "m1")
            } }
        }
        rule.onNodeWithTag("s").performSemanticsAction(SemanticsActions.SetProgress) { it(70f) }
        rule.runOnIdle { visible = false }
        rule.runOnIdle { visible = true }
        rule.onNodeWithTag("value-s").assertTextEquals("70")
    }

    @Test fun twoIdenticalComponentsKeepSeparateState() {
        val one = fence("""{"type":"switch","label":"Same"}""")
        show("$one\n\n$one")
        rule.onAllNodesWithTag("switch-0").assertCountEquals(2)
        rule.onAllNodesWithTag("switch-0")[0].performClick()
        assertEquals(true, store.get<Boolean>(ComponentStateStore.key("m1", "c0", "switch-0")))
        assertEquals(null, store.get<Boolean>(ComponentStateStore.key("m1", "c1", "switch-0")))
    }

    @Test fun sameComponentInTwoMessagesIsIndependent() {
        val md = fence("""{"type":"switch","id":"sw","label":"X"}""")
        rule.setContent {
            MaterialTheme { CompositionLocalProvider(LocalLiveState provides LiveState(store), LocalChatActions provides ChatActions()) {
                Column { MarkdownText(md, messageId = "A"); MarkdownText(md, messageId = "B") }
            } }
        }
        rule.onAllNodesWithTag("sw")[0].performClick()
        assertEquals(true, store.get<Boolean>(ComponentStateStore.key("A", "c0", "sw")))
        assertEquals(null, store.get<Boolean>(ComponentStateStore.key("B", "c0", "sw")))
    }

    @Test fun anOpenFenceShowsAPlaceholderNotAHalfBuiltControl() {
        show("```ui\n{\"type\":\"quiz\",\"questions\":[{\"question\":\"Wh", streaming = true)
        rule.onNodeWithTag("rc-streaming").assertIsDisplayed()
        rule.onAllNodesWithTag("rc-fallback").assertCountEquals(0)
    }

    @Test fun malformedAndUnknownComponentsFallBackSafely() {
        show(fence("""{"type":"hologram"}""") + "\n" + fence("""{"type":"switch","label":"""))
        rule.onAllNodesWithTag("rc-fallback").assertCountEquals(2)
    }

    @Test fun jsonFencesStayOrdinaryCode() {
        show("```json\n{\"type\":\"switch\",\"label\":\"x\"}\n```")
        rule.onAllNodesWithTag("switch-0").assertCountEquals(0)
        rule.onAllNodesWithTag("rc-fallback").assertCountEquals(0)
    }
}
