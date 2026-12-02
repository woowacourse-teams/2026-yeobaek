package com.yeobaek

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.ReaderActions
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderMode
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.ReaderScreen
import com.yeobaek.feature.reader.ReaderUiState
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import kotlin.math.abs
import org.junit.Assert.assertTrue

internal class ReaderViewerSettingsFixture(private val rule: ComposeContentTestRule) {
    private val sentences = (1..40).map { index ->
        SentenceUiModel(index.toLong(), index, "${index}번째 문장을 읽으며 책장을 천천히 넘겼다. ", 0)
    }
    val body = ReaderPassageText(sentences).text
    var reportedPassages = 0
        private set
    private lateinit var replacePassagesAction: (List<PassageUiModel>) -> Unit

    fun replacePassages(passages: List<PassageUiModel>) {
        rule.runOnIdle { replacePassagesAction(passages) }
        rule.waitForIdle()
    }

    fun dragReader() {
        rule.onNode(hasScrollAction()).performTouchInput {
            swipe(center.copy(y = height * 0.75f), center.copy(y = height * 0.35f), durationMillis = 650L)
        }
        rule.waitForIdle()
    }

    fun scrollReaderWithAccessibility() {
        val list = rule.onNode(hasScrollAction())
        val distance = list.fetchSemanticsNode().size.height * 0.6f
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, distance)) }
        rule.waitForIdle()
    }

    data class VisibleText(val layout: TextLayoutResult, val viewportTopInText: Float) {
        fun firstVisibleCharacter(body: String): Int {
            val line = layout.getLineForVerticalPosition(viewportTopInText)
            return (layout.getLineStart(line) until layout.getLineEnd(line)).first {
                !body[it].isWhitespace() && body[it] != '\u200B'
            }
        }

        fun assertAnchorAtTop(offset: Int) {
            val top = layout.getLineTop(layout.getLineForOffset(offset))
            assertTrue("Anchor line top $top, viewport top $viewportTopInText", abs(top - viewportTopInText) <= 1f)
        }
    }

    fun visibleText(): VisibleText {
        val node = rule.onNodeWithText(body)
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> assertTrue(action(results)) }
        val textOrigin = node.fetchSemanticsNode().positionInRoot.y
        val viewportOrigin = rule.onNode(hasScrollAction()).fetchSemanticsNode().positionInRoot.y
        return VisibleText(results.single(), viewportOrigin - textOrigin)
    }

    fun showReader(
        passages: List<PassageUiModel> = listOf(PassageUiModel(1, 1, 1, sentences)),
        windowSize: DpSize? = DpSize(360.dp, 620.dp),
        onSentenceClick: (SentenceUiModel) -> Unit = {},
        onProgressChange: (Float) -> Unit = {},
        chapters: List<ChapterUiModel> = emptyList(),
        onVisibleCommentSentencesChange: (List<SentenceUiModel>) -> Unit = {},
        coverImageUrl: String? = null,
        showCoverOnEntry: Boolean = false,
        initialReadingSequence: Int = passages.firstOrNull()?.sequence ?: 0,
        totalPassageCount: Int = passages.lastOrNull()?.sequence ?: 0,
        onInitialPositionApplied: (Int?) -> Unit = {},
        onVisiblePassageChange: (PassageUiModel) -> Unit = {},
        onLoadPrevious: () -> Unit = {},
        onLoadNext: () -> Unit = {},
    ) {
        var ui by mutableStateOf(
            ReaderUiState(
                title = "뷰어 테스트 책",
                chapters = chapters,
                coverImageUrl = coverImageUrl,
                showCoverOnEntry = showCoverOnEntry,
                loadState = ReaderLoadState.Success,
                readingSequence = initialReadingSequence,
                totalPassageCount = totalPassageCount,
                passages = LoadedPassages(passages),
            ),
        )
        replacePassagesAction = { ui = ui.copy(passages = LoadedPassages(it)) }
        val actions = ReaderActions(
            onBackClick = {},
            onSentenceClick = onSentenceClick,
            onTableOfContentsClick = { ui = ui.copy(isTableOfContentsVisible = true) },
            onTableOfContentsDismiss = { ui = ui.copy(isTableOfContentsVisible = false) },
            onChapterClick = { chapter ->
                ui = ui.copy(
                    isTableOfContentsVisible = false,
                    mode = ReaderMode.MovingTo(chapter.startPassageSequence, isTargetLoaded = true),
                )
            },
            onTextSettingClick = { ui = ui.copy(isTextSettingMenuExpanded = true) },
            onTextSettingDismiss = { ui = ui.copy(isTextSettingMenuExpanded = false) },
            onProgressChange = onProgressChange,
            onProgressChangeFinished = {},
            onLoadPrevious = onLoadPrevious,
            onLoadNext = onLoadNext,
            onVisiblePassageChange = {
                reportedPassages++
                ui = ui.copy(readingSequence = it.sequence)
                onVisiblePassageChange(it)
            },
            onTargetPassageReached = { ui = ui.copy(mode = ReaderMode.Idle, readingSequence = it.sequence) },
            onTargetPassageNotFound = {},
            onCommentCollectionsClick = {},
            onCommentCollectionsDismiss = {},
            onCommentCollectionsRetry = {},
            onCommentCollectionFilterSelected = {},
            onCommentCardClick = {},
            onCommentSentenceReveal = { _, _ -> },
            onMoveToComment = {},
            onReturnToPreviousReadingPosition = {},
            onInitialPositionApplied = {
                if (it != null) ui = ui.copy(readingSequence = it)
                onInitialPositionApplied(it)
            },
            onVisibleCommentSentencesChange = onVisibleCommentSentencesChange,
            onReaderSettingChange = { setting, value, beforeChange ->
                val target = ui.readerSettings.with(setting, value)
                beforeChange(target)
                ui = ui.copy(readerSettings = target)
            },
            onReaderThemeChange = { ui = ui.copy(readerSettings = ui.readerSettings.copy(theme = it)) },
            onReaderSettingsReset = { ui = ui.copy(readerSettings = ReaderSettings()) },
        )
        val comments = CommentSheetActions(
            onDismiss = {},
            onRetry = {},
            onInputChange = {},
            onSubmit = {},
            onEdit = {},
            onEditCancel = {},
            onDelete = {},
            onDeleteCancel = {},
            onDeleteConfirm = {},
            onReport = {},
            onReportResultConsumed = {},
            onScrollToLatestConsumed = {},
            onLike = {},
            onLikeErrorConsumed = {},
        )
        val reader: @Composable () -> Unit = {
            YeobaekTheme {
                ReaderScreen(
                    uiState = ui,
                    actions = actions,
                    commentSheet = null,
                    commentSheetActions = comments,
                    isCommentLikeEnabled = false,
                )
            }
        }
        rule.setContent {
            if (windowSize == null) {
                reader()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(windowSize), reader)
            }
        }
        if (!coverImageUrl.isNullOrBlank() && showCoverOnEntry && passages.firstOrNull()?.sequence == 1) {
            rule.onNodeWithContentDescription("책 표지").assertIsDisplayed()
        } else {
            val target = passages.firstOrNull { it.sequence == initialReadingSequence } ?: passages.first()
            rule.onNodeWithText(ReaderPassageText(target.sentences).text).assertIsDisplayed()
        }
    }
}
