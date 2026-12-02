package com.yeobaek

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import kotlin.math.roundToInt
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
    fun sideMarginsToggleBothBarsWithoutChangingTheReadingAnchor() {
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
        fun tapParagraphGap() {
            val firstBounds = rule.onNodeWithText(ReaderPassageText(first.sentences).text)
                .fetchSemanticsNode().boundsInRoot
            val secondBounds = rule.onNodeWithText(ReaderPassageText(second.sentences).text)
                .fetchSemanticsNode().boundsInRoot
            val gap = Offset(firstBounds.center.x, (firstBounds.bottom + secondBounds.top) / 2f)
            assertTrue(secondBounds.top > firstBounds.bottom)
            rule.onRoot().performTouchInput { click(gap) }
        }

        tapParagraphGap()
        assertBarsVisible(false)
        tapParagraphGap()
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
    fun paragraphIndentTogglesBarsWithoutOpeningTheFirstSentence() {
        showShortPassages()
        val text = rule.onNodeWithText(ReaderPassageText(first.sentences).text)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(layouts))
        }
        val firstCharacter = layouts.single().getBoundingBox(0)
        assertTrue(firstCharacter.left > 0f)
        val textOrigin = text.fetchSemanticsNode().positionInRoot -
            rule.onRoot().fetchSemanticsNode().positionInRoot
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val underlineOffset = with(rule.density) { 6.dp.toPx() }
        val underlineY = (textOrigin.y + layouts.single().getLineBaseline(0) + underlineOffset).roundToInt()
        val gapX = (textOrigin.x + firstCharacter.left / 2f).roundToInt()
        val characterX = (textOrigin.x + firstCharacter.center.x).roundToInt()
        assertEquals(pixels[gapX, textOrigin.y.roundToInt()], pixels[gapX, underlineY])
        assertTrue(pixels[characterX, underlineY] != pixels[gapX, underlineY])
        repeat(2) {
            text.performTouchInput {
                click(Offset(firstCharacter.left / 2f, firstCharacter.center.y))
            }
            assertBarsVisible(it == 1)
        }
        rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
        tapSentence(first)
        rule.runOnIdle { assertEquals(listOf(1L), clickedSentences) }
        captureReader("paragraph-indent")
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
    fun vacatedBarAreasBelongToTheReaderAndHiddenControlsDoNotReceiveTouches() {
        showShortPassages()
        val settingsButton = rule.onNodeWithContentDescription("뷰어 설정 열기")
            .fetchSemanticsNode().boundsInRoot.center
        val sliderBounds = rule.onNode(progressSlider).fetchSemanticsNode().boundsInRoot
        val sliderStart = Offset(sliderBounds.left + sliderBounds.width * 0.25f, sliderBounds.center.y)
        val sliderEnd = Offset(sliderBounds.left + sliderBounds.width * 0.75f, sliderBounds.center.y)
        tapMargin()
        assertBarsVisible(false)

        rule.onRoot().performTouchInput { click(sliderBounds.center) }
        assertBarsVisible(true)
        rule.runOnIdle { assertTrue(progressChanges.isEmpty()) }

        tapMargin()
        assertBarsVisible(false)
        rule.onRoot().performTouchInput { click(settingsButton) }
        rule.onNodeWithText("뷰어 설정").assertDoesNotExist()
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

    @Test
    fun barsSlideOverTheFullHeightReaderWithoutResizingItsViewport() {
        reader.showReader()
        reader.dragReader()
        val list = rule.onNode(hasScrollAction())
        val before = list.getUnclippedBoundsInRoot()
        val anchor = reader.visibleText().viewportTopInText
        val topBefore = rule.onNodeWithContentDescription("뷰어 설정 열기").getUnclippedBoundsInRoot()
        val bottomBefore = rule.onNode(progressSlider).getUnclippedBoundsInRoot()
        assertTrue(before.top < topBefore.top)
        assertTrue(before.bottom > bottomBefore.bottom)
        captureReader("visible")
        rule.mainClock.autoAdvance = false
        try {
            tapMargin()
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            val hiding = list.getUnclippedBoundsInRoot()
            assertEquals(before, hiding)
            assertEquals(anchor, reader.visibleText().viewportTopInText, 0.1f)
            assertTrue(rule.onNodeWithContentDescription("뷰어 설정 열기").getUnclippedBoundsInRoot().top < topBefore.top)
            assertTrue(rule.onNode(progressSlider).getUnclippedBoundsInRoot().top > bottomBefore.top)
            captureReader("hiding")

            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            assertEquals(before, list.getUnclippedBoundsInRoot())
            assertBarsVisible(false)
            assertEquals(anchor, reader.visibleText().viewportTopInText, 0.1f)
            captureReader("hidden")

            tapMargin()
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            val showing = list.getUnclippedBoundsInRoot()
            assertEquals(before, showing)
            assertEquals(anchor, reader.visibleText().viewportTopInText, 0.1f)

            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            assertBarsVisible(true)
            assertEquals(before, list.getUnclippedBoundsInRoot())
            assertEquals(anchor, reader.visibleText().viewportTopInText, 0.1f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun firstAndLastLinesCanBeReadWithoutBeingCoveredByTheBars() {
        reader.showReader()
        val body = rule.onNodeWithText(reader.body)
        val topBarButton = rule.onNodeWithContentDescription("뷰어 설정 열기").getUnclippedBoundsInRoot()
        assertTrue(body.getUnclippedBoundsInRoot().top >= topBarButton.bottom)

        rule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertTrue(scroll(0f, 100_000f))
        }
        rule.waitForIdle()
        val slider = rule.onNode(progressSlider).getUnclippedBoundsInRoot()
        assertTrue(body.getUnclippedBoundsInRoot().bottom <= slider.top)
        assertBarsVisible(true)
    }

    @Test
    fun hiddenBarAreasCanStartReaderScrollGestures() {
        reader.showReader(onSentenceClick = { clickedSentences += it.sentenceId })
        val top = rule.onNodeWithContentDescription("뷰어 설정 열기").getUnclippedBoundsInRoot()
        val bottom = rule.onNode(progressSlider).getUnclippedBoundsInRoot()
        val listTop = rule.onNode(hasScrollAction()).getUnclippedBoundsInRoot().top
        tapMargin()
        assertBarsVisible(false)
        val before = reader.visibleText().viewportTopInText
        rule.onNode(hasScrollAction()).performTouchInput {
            val startY = ((bottom.top + bottom.bottom) / 2 - listTop).toPx()
            swipe(Offset(2f, startY), Offset(2f, height / 2f), durationMillis = 650L)
        }
        val after = reader.visibleText().viewportTopInText
        assertTrue(after > before)
        rule.onNode(hasScrollAction()).performTouchInput {
            val startY = ((top.top + top.bottom) / 2 - listTop).toPx()
            swipe(Offset(2f, startY), Offset(2f, height / 2f), durationMillis = 650L)
        }
        assertTrue(reader.visibleText().viewportTopInText < after)
        assertBarsVisible(false)
        rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
    }

    @Test
    fun togglingAgainDuringTheTransitionRestoresVisibleBarsAndTheViewport() {
        reader.showReader(onSentenceClick = { clickedSentences += it.sentenceId })
        val list = rule.onNode(hasScrollAction())
        val before = list.getUnclippedBoundsInRoot()
        rule.mainClock.autoAdvance = false
        try {
            tapMargin()
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            val during = list.getUnclippedBoundsInRoot()
            assertEquals(before, during)

            tapMargin()
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            assertBarsVisible(true)
            assertEquals(before, list.getUnclippedBoundsInRoot())
            rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    private fun showShortPassages() {
        reader.showReader(
            passages = listOf(first, second),
            onSentenceClick = { clickedSentences += it.sentenceId },
            onProgressChange = { progressChanges += it },
        )
    }

    private fun captureReader(name: String) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            .resolve("reader-bars-$name.png")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
