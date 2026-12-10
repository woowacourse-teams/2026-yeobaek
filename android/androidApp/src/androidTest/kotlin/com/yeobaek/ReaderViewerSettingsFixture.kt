package com.yeobaek

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontPickerFactory
import com.yeobaek.core.readerfonts.LocalReaderFontPickerFactory
import com.yeobaek.core.readerfonts.rememberReaderFontLibrary
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.ReaderActions
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderMode
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.ReaderScreen
import com.yeobaek.feature.reader.ReaderUiState
import com.yeobaek.feature.reader.ReaderTelemetry
import com.yeobaek.core.analytics.ReaderDetailEvent
import com.yeobaek.core.readersettings.layout
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import kotlin.math.abs
import org.junit.Assert.assertTrue

internal class ReaderViewerSettingsFixture(private val rule: ComposeContentTestRule) {
    private val readerMatcher = hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)
    private val sentences = (1..40).map { index ->
        SentenceUiModel(index.toLong(), index, "${index}번째 문장을 읽으며 책장을 천천히 넘겼다. ", 0)
    }
    val body = ReaderPassageText(sentences).text
    var reportedPassages = 0
        private set

    fun dragReader() {
        rule.onNode(readerMatcher).performTouchInput {
            swipe(center.copy(y = height * 0.75f), center.copy(y = height * 0.35f), durationMillis = 650L)
        }
        rule.waitForIdle()
    }

    fun scrollReaderWithAccessibility() {
        val list = rule.onNode(readerMatcher)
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
        val viewportOrigin = rule.onNode(readerMatcher).fetchSemanticsNode().positionInRoot.y
        return VisibleText(results.single(), viewportOrigin - textOrigin)
    }

    fun showReader(
        passages: List<PassageUiModel> = listOf(PassageUiModel(1, 1, 1, sentences)),
        windowSize: DpSize? = DpSize(360.dp, 620.dp),
        onSentenceClick: (SentenceUiModel) -> Unit = {},
        onProgressChange: (Float) -> Unit = {},
        chapters: List<ChapterUiModel> = emptyList(),
        onVisibleCommentSentencesChange: (List<SentenceUiModel>) -> Unit = {},
        initialSettings: ReaderSettings = ReaderSettings(),
        fontLibrary: ReaderFontLibrary? = null,
        fontPickerFactory: ReaderFontPickerFactory? = null,
        onReaderEvent: ((ReaderDetailEvent) -> Unit)? = null,
        onFontFallback: () -> Unit = {},
    ) {
        var ui by mutableStateOf(
            ReaderUiState(
                title = "뷰어 테스트 책",
                readerSettings = initialSettings,
                chapters = chapters,
                loadState = ReaderLoadState.Success,
                readingSequence = passages.firstOrNull()?.sequence ?: 0,
                totalPassageCount = passages.lastOrNull()?.sequence ?: 0,
                passages = LoadedPassages(passages),
            ),
        )
        val telemetry = onReaderEvent?.let { ReaderTelemetry({ ui.readerSettings }, it) }
        telemetry?.foreground(true)
        telemetry?.startSession("test-reading-session")
        var committedSettings = ui.readerSettings
        fun commitSettings() {
            val target = ui.readerSettings
            if (target != committedSettings) {
                telemetry?.settingsChanged(committedSettings, target, committedSettings.layout != target.layout)
                committedSettings = target
            }
        }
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
            onTextSettingClick = { telemetry?.settings?.open(); ui = ui.copy(isTextSettingMenuExpanded = true) },
            onTextSettingDismiss = { commitSettings(); telemetry?.settings?.close("dismiss"); ui = ui.copy(isTextSettingMenuExpanded = false) },
            onProgressChange = onProgressChange,
            onProgressChangeFinished = {},
            onLoadPrevious = {},
            onLoadNext = {},
            onVisiblePassageChange = { reportedPassages++ },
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
            onVisibleCommentSentencesChange = onVisibleCommentSentencesChange,
            onReaderSettingChange = { setting, value, beforeChange ->
                val target = ui.readerSettings.with(setting, value)
                beforeChange(target)
                ui = ui.copy(readerSettings = target)
            },
            onReaderThemeChange = { ui = ui.copy(readerSettings = ui.readerSettings.copy(theme = it)); commitSettings() },
            onReaderFontFallback = { beforeChange ->
                val target = ui.readerSettings.copy(font = ReaderFont.Default)
                beforeChange(target)
                ui = ui.copy(readerSettings = target)
                onFontFallback()
                commitSettings()
            },
            onReaderFontChange = { font, beforeChange ->
                val target = ui.readerSettings.copy(font = font)
                beforeChange(target)
                ui = ui.copy(readerSettings = target)
                commitSettings()
            },
            onReaderSettingsReset = { telemetry?.settings?.resetClicked(); ui = ui.copy(readerSettings = ReaderSettings()); commitSettings() },
            onReaderSettingFinished = ::commitSettings,
            onTelemetryTick = { telemetry?.tick(emptyMap()) },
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
            CompositionLocalProvider(LocalReaderFontPickerFactory provides fontPickerFactory) {
                YeobaekTheme {
                    ReaderScreen(
                        uiState = ui,
                        actions = actions,
                        commentSheet = null,
                        commentSheetActions = comments,
                        isCommentLikeEnabled = false,
                        fontLibrary = fontLibrary ?: rememberReaderFontLibrary(),
                        telemetry = telemetry,
                        readingSessionId = if (telemetry != null) "test-reading-session" else null,
                    )
                }
            }
        }
        rule.setContent {
            if (windowSize == null) {
                reader()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(windowSize), reader)
            }
        }
        rule.onNodeWithText(ReaderPassageText(passages.first().sentences).text).assertIsDisplayed()
    }
}
