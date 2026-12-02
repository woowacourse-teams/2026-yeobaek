package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderBarsVisibilityTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val reader = ReaderViewerSettingsFixture(rule)
    private val clickedSentences = mutableListOf<Long>()
    private val progressChanges = mutableListOf<Float>()
    private val progressSlider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private val first = PassageUiModel(1, 1, 1, listOf(SentenceUiModel(1, 1, "밑줄이 있는 문장.", 1)))
    private val second = PassageUiModel(2, 2, 1, listOf(SentenceUiModel(2, 1, "밑줄이 없는 문장.", 0)))

    @Test
    fun sideMarginsToggleBothBarsWithoutMovingTheText() {
        reader.showReader(onSentenceClick = { clickedSentences += it.sentenceId })
        reader.dragReader()
        val before = reader.visibleText()
        assertTrue(before.firstVisibleCharacter(reader.body) > 0)
        val reportsBeforeToggle = rule.runOnIdle { reader.reportedPassages }

        tapMargin()
        assertBarsVisible(false)
        assertEquals(before.viewportTopInText, reader.visibleText().viewportTopInText, 0.1f)

        tapMargin(right = true)
        assertBarsVisible(true)
        assertEquals(before.viewportTopInText, reader.visibleText().viewportTopInText, 0.1f)
        rule.runOnIdle {
            assertEquals(reportsBeforeToggle, reader.reportedPassages)
            assertTrue(clickedSentences.isEmpty())
        }
    }

    @Test
    fun paragraphGapTogglesBothBarsWithoutOpeningASentence() {
        showShortPassages()
        val firstBounds = rule.onNodeWithText(ReaderPassageText(first.sentences).text)
            .fetchSemanticsNode().boundsInRoot
        val secondBounds = rule.onNodeWithText(ReaderPassageText(second.sentences).text)
            .fetchSemanticsNode().boundsInRoot
        val gap = Offset(firstBounds.center.x, (firstBounds.bottom + secondBounds.top) / 2f)
        assertTrue(secondBounds.top > firstBounds.bottom)

        rule.onRoot().performTouchInput { click(gap) }
        assertBarsVisible(false)
        rule.onRoot().performTouchInput { click(gap) }
        assertBarsVisible(true)
        rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
    }

    @Test
    fun sentenceTapsKeepTheirBehaviorWhileBarsAreVisibleOrHidden() {
        showShortPassages()
        tapSentence(first)
        tapSentence(second)
        assertBarsVisible(true)

        tapMargin()
        assertBarsVisible(false)
        tapSentence(first)
        tapSentence(second)
        assertBarsVisible(false)

        rule.runOnIdle { assertEquals(listOf(1L, 2L, 1L, 2L), clickedSentences) }
    }

    @Test
    fun scrollingFromTextAndMarginDoesNotToggleBarsOrOpenSentences() {
        reader.showReader(onSentenceClick = { clickedSentences += it.sentenceId })
        val initialOffset = reader.visibleText().viewportTopInText
        reader.dragReader()
        assertBarsVisible(true)
        val textScrollOffset = reader.visibleText().viewportTopInText
        assertTrue(textScrollOffset > initialOffset)

        dragMargin()
        assertBarsVisible(true)
        val marginScrollOffset = reader.visibleText().viewportTopInText
        assertTrue(marginScrollOffset > textScrollOffset)

        tapMargin()
        assertBarsVisible(false)
        reader.dragReader()
        assertBarsVisible(false)
        val hiddenTextScrollOffset = reader.visibleText().viewportTopInText
        assertTrue(hiddenTextScrollOffset > marginScrollOffset)

        dragMargin()
        assertBarsVisible(false)
        assertTrue(reader.visibleText().viewportTopInText > hiddenTextScrollOffset)
        rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
    }

    @Test
    fun hiddenBarsDoNotReceiveTouches() {
        showShortPassages()
        val settingsButton = rule.onNodeWithContentDescription("뷰어 설정 열기")
            .fetchSemanticsNode().boundsInRoot.center
        val sliderBounds = rule.onNode(progressSlider).fetchSemanticsNode().boundsInRoot
        val sliderStart = Offset(sliderBounds.left + sliderBounds.width * 0.25f, sliderBounds.center.y)
        val sliderEnd = Offset(sliderBounds.left + sliderBounds.width * 0.75f, sliderBounds.center.y)
        tapMargin()
        assertBarsVisible(false)

        rule.onRoot().performTouchInput { click(settingsButton) }
        rule.onRoot().performTouchInput { swipe(sliderStart, sliderEnd, durationMillis = 250L) }
        rule.onNodeWithText("뷰어 설정").assertDoesNotExist()
        assertBarsVisible(false)
        rule.runOnIdle { assertTrue(progressChanges.isEmpty()) }

        tapMargin()
        assertBarsVisible(true)
        rule.onRoot().performTouchInput { swipe(sliderStart, sliderEnd, durationMillis = 250L) }
        rule.runOnIdle { assertTrue(progressChanges.isNotEmpty()) }
        rule.onRoot().performTouchInput { click(settingsButton) }
        rule.onNodeWithText("뷰어 설정").assertIsDisplayed()
    }

    @Test
    fun accessibilityActionCanHideAndShowBars() {
        showShortPassages()
        performToggleAction("상하단바 숨기기")
        assertBarsVisible(false)
        performToggleAction("상하단바 표시")
        assertBarsVisible(true)
    }

    private fun showShortPassages() {
        reader.showReader(
            passages = listOf(first, second),
            onSentenceClick = { clickedSentences += it.sentenceId },
            onProgressChange = { progressChanges += it },
        )
    }

    private fun tapMargin(right: Boolean = false) {
        rule.onNode(hasScrollAction()).performTouchInput {
            click(Offset(if (right) width - 2f else 2f, height / 2f))
        }
    }

    private fun dragMargin() {
        rule.onNode(hasScrollAction()).performTouchInput {
            swipe(Offset(2f, height * 0.75f), Offset(2f, height * 0.35f), durationMillis = 650L)
        }
        rule.waitForIdle()
    }

    private fun tapSentence(passage: PassageUiModel) {
        val text = ReaderPassageText(passage.sentences).text
        val node = rule.onNodeWithText(text)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(layouts))
        }
        val character = layouts.single().getBoundingBox(0).center
        node.performTouchInput { click(character) }
    }

    private fun performToggleAction(label: String) {
        val action = rule.onNode(hasScrollAction()).fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].single { it.label == label }
        rule.runOnIdle { assertTrue(action.action()) }
    }

    private fun assertBarsVisible(visible: Boolean) {
        val topBarButton = rule.onNodeWithContentDescription("뷰어 설정 열기")
        val bottomBarSlider = rule.onNode(progressSlider)
        if (visible) {
            topBarButton.assertIsDisplayed()
            bottomBarSlider.assertIsDisplayed()
        } else {
            topBarButton.assertIsNotDisplayed()
            bottomBarSlider.assertIsNotDisplayed()
        }
    }
}
