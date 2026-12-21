package com.yeobaek

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderChapterPresentationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val reader = ReaderViewerSettingsFixture(rule)
    private val firstChapter = ChapterUiModel(1, 2, 1, 1, "두 세계")
    private val secondChapter = ChapterUiModel(2, 3, 2, 3, "제2장 카인")
    private val first = passage(1, 1, "첫 장의 첫 문단입니다.")
    private val middle = passage(2, 1, "첫 장의 두 번째 문단입니다.")
    private val last = passage(3, 2, "다음 장의 첫 문단입니다.")

    @Test
    fun chapterTitlesAppearOnlyAtTheirActualStartPassagesAndKeepTheirOriginalNames() {
        reader.showReader(
            passages = listOf(first, middle, last),
            chapters = listOf(firstChapter, secondChapter),
        )

        for ((chapter, passage) in listOf(firstChapter to first, secondChapter to last)) {
            rule.onAllNodesWithText(chapter.title).assertCountEquals(1)
            val heading = rule.onNode(
                hasText(chapter.title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading),
            ).assertIsDisplayed()
            val body = rule.onNodeWithText(ReaderPassageText(passage.sentences).text).assertIsDisplayed()
            assertTrue(heading.fetchSemanticsNode().boundsInRoot.bottom < body.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(
                textLayout(chapter.title).layoutInput.style.fontSize >
                    textLayout(bodyText(passage)).layoutInput.style.fontSize,
            )
        }
        rule.onNodeWithText("제1장").assertDoesNotExist()
        assertChapterAndParagraphSpacing(paragraphSpacing = 32f)
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("문단 간격").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { change -> assertTrue(change(64f)) }
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
        assertChapterAndParagraphSpacing(paragraphSpacing = 64f)
        captureScreen("chapter-titles")
    }

    @Test
    fun loadingFromTheMiddleDoesNotRepeatThePreviousChapterTitle() {
        reader.showReader(
            passages = listOf(middle, last),
            chapters = listOf(firstChapter, secondChapter),
        )

        rule.onNodeWithText(firstChapter.title).assertDoesNotExist()
        rule.onNodeWithText(secondChapter.title).assertIsDisplayed()
        rule.onNodeWithText(bodyText(middle)).assertIsDisplayed()
    }

    @Test
    fun chapterTitleTapsToggleBarsWithoutOpeningASentence() {
        val clickedSentences = mutableListOf<Long>()
        reader.showReader(
            passages = listOf(first, middle, last),
            chapters = listOf(firstChapter, secondChapter),
            onSentenceClick = { clickedSentences += it.sentenceId },
        )
        val title = rule.onNodeWithText(firstChapter.title)
        title.performTouchInput { click() }
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsNotDisplayed()
        captureScreen("chapter-titles-hidden-bars")

        title.performTouchInput { click() }
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsDisplayed()
        rule.runOnIdle { assertTrue(clickedSentences.isEmpty()) }
    }

    @Test
    fun tableOfContentsNavigationShowsTheTargetTitleAboveItsFirstPassage() {
        val longFirst = passage(1, 1, "앞 장의 본문을 읽습니다. ".repeat(60))
        val longLast = passage(3, 2, "다음 장의 본문을 읽습니다. ".repeat(60))
        reader.showReader(
            passages = listOf(longFirst, middle, longLast),
            chapters = listOf(firstChapter, secondChapter),
        )
        rule.onNodeWithText(secondChapter.title).assertIsNotDisplayed()

        rule.onNodeWithContentDescription("목차 열기").performClick()
        rule.onNode(hasText(secondChapter.title) and hasAnyAncestor(isDialog())).performClick()

        rule.onNode(isDialog()).assertDoesNotExist()
        val heading = rule.onNodeWithText(secondChapter.title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val body = rule.onNodeWithText(bodyText(longLast)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val viewport = rule.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        assertTrue(heading.top >= viewport.top)
        assertTrue(heading.bottom < body.top)
    }

    @Test
    fun changingTypographyPreservesTheVisibleCharacterInsideAChapter() {
        val chapter = firstChapter.copy(
            title = "글자 크기와 좌우 여백에 따라 여러 줄로 표시되는 긴 챕터 제목입니다",
        )
        reader.showReader(chapters = listOf(chapter))
        reader.dragReader()
        reader.dragReader()
        val before = reader.visibleText()
        val anchor = before.firstVisibleCharacter(reader.body)
        assertTrue(anchor > 0)
        val reportsBefore = rule.runOnIdle { reader.reportedPassages }

        changeTypography()

        val after = reader.visibleText()
        assertEquals(26f, after.layout.layoutInput.style.fontSize.value, 0.01f)
        after.assertAnchorAtTop(anchor)
        rule.runOnIdle { assertEquals(reportsBefore, reader.reportedPassages) }
    }

    @Test
    fun changingSettingsAtAChapterStartKeepsTheTitleVisible() {
        reader.showReader(chapters = listOf(firstChapter))
        rule.onNodeWithText(firstChapter.title).assertIsDisplayed()

        changeTypography()

        rule.onNodeWithText(firstChapter.title).assertIsDisplayed()
        val bodyTop = rule.onNodeWithText(reader.body).fetchSemanticsNode().boundsInRoot.top
        val titleBottom = rule.onNodeWithText(firstChapter.title).fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(titleBottom < bodyTop)
    }

    @Test
    fun visibleCommentsAccountForTheSpaceTakenByTheChapterTitle() {
        val firstSentence = SentenceUiModel(11, 1, "앞 문장을 천천히 읽습니다.\n".repeat(10), 1)
        val nextSentence = SentenceUiModel(12, 2, "아직 화면 아래에 있는 문장입니다.", 1)
        val passage = PassageUiModel(1, 1, 1, listOf(firstSentence, nextSentence))
        val text = ReaderPassageText(passage.sentences)
        var reportedSentences = emptyList<Long>()
        reader.showReader(
            passages = listOf(passage),
            chapters = listOf(firstChapter),
            windowSize = DpSize(1_000.dp, 620.dp),
            onVisibleCommentSentencesChange = { reportedSentences = it.map(SentenceUiModel::sentenceId) },
        )
        val list = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(text.text)))
        val viewport = list.fetchSemanticsNode().boundsInRoot
        val body = rule.onNodeWithText(text.text).fetchSemanticsNode().boundsInRoot
        val result = textLayout(text.text)
        val nextLineTop = result.getLineTop(result.getLineForOffset(text.sentenceRanges[1].start))
        assertTrue(
            "The next commented sentence must start below the viewport",
            body.top + nextLineTop >= viewport.bottom,
        )
        rule.runOnIdle { assertEquals(listOf(11L), reportedSentences) }

        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertTrue(scroll(0f, nextLineTop))
        }
        rule.waitForIdle()
        rule.runOnIdle { assertTrue(12L in reportedSentences) }
    }

    private fun assertChapterAndParagraphSpacing(paragraphSpacing: Float) {
        val firstBody = rule.onNodeWithText(bodyText(first)).getUnclippedBoundsInRoot()
        val previousBody = rule.onNodeWithText(bodyText(middle)).getUnclippedBoundsInRoot()
        val heading = rule.onNodeWithText(secondChapter.title).getUnclippedBoundsInRoot()
        val nextBody = rule.onNodeWithText(bodyText(last)).getUnclippedBoundsInRoot()
        assertEquals(40f, (heading.top - previousBody.bottom).value, 1f)
        assertEquals(40f, (nextBody.top - heading.bottom).value, 1f)
        assertEquals(paragraphSpacing, (previousBody.top - firstBody.bottom).value, 1f)
    }

    private fun changeTypography() {
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        for ((label, value) in listOf("글자 크기" to 26f, "좌우 여백" to 60f, "줄간격" to 240f)) {
            rule.onNodeWithContentDescription(label).performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { change -> assertTrue(change(value)) }
        }
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(results))
        }
        return results.single()
    }

    private fun passage(sequence: Int, chapterId: Long, text: String) = PassageUiModel(
        passageId = sequence.toLong(),
        sequence = sequence,
        chapterId = chapterId,
        sentences = listOf(SentenceUiModel(sequence.toLong(), 1, text, 0)),
    )

    private fun bodyText(passage: PassageUiModel) = ReaderPassageText(passage.sentences).text

    private fun captureScreen(name: String) {
        rule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            val image = instrumentation.uiAutomation.takeScreenshot() ?: return
            try {
                val file = instrumentation.targetContext.cacheDir.resolve("reader-$name.png")
                file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                image.recycle()
            }
        } catch (failure: Exception) {
            Log.w("ReaderChapterPresentationTest", "Screenshot capture failed: $name", failure)
        }
    }
}
