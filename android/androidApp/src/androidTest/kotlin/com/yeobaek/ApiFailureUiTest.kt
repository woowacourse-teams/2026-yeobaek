package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.group.create.BookState
import com.yeobaek.feature.group.create.CreateBookSelectionContent
import com.yeobaek.feature.group.create.SearchState
import com.yeobaek.feature.notifications.NotificationSettingsScreen
import com.yeobaek.feature.notifications.NotificationSettingsUiState
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.CommentSheetUiState
import com.yeobaek.feature.reader.CommentSubmissionState
import com.yeobaek.feature.reader.PassageLoadError
import com.yeobaek.feature.reader.PassageLoadRequest
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.ReaderActions
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderScreen
import com.yeobaek.feature.reader.ReaderUiState
import com.yeobaek.feature.reader.component.CommentThreadInput
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ApiFailureUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val body = LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(SentenceUiModel(1, 1, "재시도해도 유지되는 본문", 0)))))

    @Test
    fun readerAccessFailureOffersBackInsteadOfRetry() {
        var backs = 0
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                ReaderScreen(
                    ReaderUiState(loadState = ReaderLoadState.Failed(ApiErrorUi("본문에 접근할 수 없어요.", ApiRecovery.GO_BACK))),
                    commentSheet = null,
                    commentSheetActions = commentActions(),
                    isCommentLikeEnabled = false,
                    actions = readerActions(onBack = { backs++ }, onRetry = { retries++ }),
                )
            }
        }
        rule.onNodeWithText("본문에 접근할 수 없어요.").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertDoesNotExist()
        rule.onNodeWithText("돌아가기").performClick()
        assertEquals(1, backs)
        assertEquals(0, retries)
    }

    @Test
    fun bookSearchInputFailureKeepsQueryAndRequiresEditing() {
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                CreateBookSelectionContent(
                    emptyList(), "데미안", {}, BookState.Success,
                    SearchState.Failure(ApiErrorUi("입력한 내용을 확인해 주세요.", ApiRecovery.EDIT_INPUT)),
                    null, rememberLazyGridState(), {}, {}, onRetry = { retries++ },
                )
            }
        }
        rule.onNodeWithText("데미안").assertIsDisplayed()
        rule.onNodeWithText("입력한 내용을 확인해 주세요.").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertDoesNotExist()
        assertEquals(0, retries)
    }

    @Test
    fun notificationAccessFailureOffersBackInsteadOfRetry() {
        var backs = 0
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                NotificationSettingsScreen(
                    uiState = NotificationSettingsUiState(
                        isLoading = false,
                        loadError = ApiErrorUi("회원 정보를 확인해 주세요.", ApiRecovery.GO_BACK),
                    ),
                    onBackClick = { backs++ },
                    onRetry = { retries++ },
                    onToggle = { _, _ -> },
                    onSaveErrorShown = {},
                )
            }
        }
        rule.onNodeWithText("회원 정보를 확인해 주세요.").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertDoesNotExist()
        rule.onNodeWithText("돌아가기").performClick()
        assertEquals(1, backs)
        assertEquals(0, retries)
    }

    @Test
    fun readerInitialFailureRetriesAndDisplaysBody() {
        val state = mutableStateOf(ReaderUiState(loadState = ReaderLoadState.Failed(ApiErrorUi("인터넷 연결을 확인해 주세요."))))
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                ReaderScreen(state.value, commentSheet = null, commentSheetActions = commentActions(), isCommentLikeEnabled = false, actions = readerActions {
                    retries++
                    state.value = state.value.copy(loadState = ReaderLoadState.Success, passages = body, totalPassageCount = 1, readingSequence = 1)
                })
            }
        }
        rule.onNodeWithText("인터넷 연결을 확인해 주세요.").assertIsDisplayed()
        capture("reader-initial-error")
        rule.onNodeWithText("다시 시도").performClick()
        rule.onNodeWithText(ReaderPassageText(body.items.single().sentences).text).assertIsDisplayed()
        assertEquals(1, retries)
    }

    @Test
    fun paginationErrorKeepsBodyAndRetriesOnlyPage() {
        val state = mutableStateOf(ReaderUiState(
            title = "책 제목", passages = body, readingSequence = 1, loadState = ReaderLoadState.Success, totalPassageCount = 2,
            passageError = PassageLoadError(PassageLoadRequest.Next, ApiErrorUi("다음 문단을 불러오지 못했어요.")),
        ))
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                ReaderScreen(state.value, commentSheet = null, commentSheetActions = commentActions(), isCommentLikeEnabled = false, actions = readerActions(onPageRetry = {
                    retries++
                    state.value = state.value.copy(passageError = null)
                }))
            }
        }
        rule.onNodeWithText(ReaderPassageText(body.items.single().sentences).text).assertIsDisplayed()
        rule.onNodeWithText("다음 문단을 불러오지 못했어요.").assertIsDisplayed()
        capture("reader-page-error")
        rule.onNodeWithText("다시 시도").performClick()
        rule.onNodeWithText("다음 문단을 불러오지 못했어요.").assertDoesNotExist()
        rule.onNodeWithText(ReaderPassageText(body.items.single().sentences).text).assertIsDisplayed()
        assertEquals(1, retries)
    }

    @Test
    fun bookSearchFailureKeepsQueryAndOffersRetry() {
        var retries = 0
        rule.setContent {
            YeobaekTheme {
                CreateBookSelectionContent(emptyList(), "데미안", {}, BookState.Success,
                    SearchState.Failure(ApiErrorUi("책 검색에 실패했어요.")), null, rememberLazyGridState(), {}, {},
                    onRetry = { retries++ })
            }
        }
        rule.onNodeWithText("데미안").assertIsDisplayed()
        rule.onNodeWithText("책 검색에 실패했어요.").assertIsDisplayed()
        rule.onNodeWithText("검색 결과가 없습니다.").assertDoesNotExist()
        rule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun uncertainCommentOffersListCheckInsteadOfAnotherSubmission() {
        var reads = 0
        var submissions = 0
        rule.setContent {
            YeobaekTheme {
                CommentThreadInput(
                    CommentSheetUiState(1, "문장", input = "보존할 초안",
                        submission = CommentSubmissionState.AwaitingResult("보존할 초안", emptyList())),
                    commentActions(onRetry = { reads++ }, onSubmit = { submissions++ }),
                    CommentPresentation.BOTTOM_SHEET,
                )
            }
        }
        rule.onNodeWithText("보존할 초안").assertIsDisplayed()
        rule.onNodeWithText("목록에서 확인").performClick()
        assertEquals(1, reads)
        assertEquals(0, submissions)
    }

    private fun commentActions(onRetry: () -> Unit = {}, onSubmit: () -> Unit = {}) = CommentSheetActions(
        onDismiss = {}, onRetry = onRetry, onInputChange = {}, onSubmit = { onSubmit() }, onEdit = {}, onEditCancel = {},
        onDelete = {}, onDeleteCancel = {}, onDeleteConfirm = {}, onReport = {}, onReportResultConsumed = {},
        onScrollToLatestConsumed = {}, onLike = {}, onLikeErrorConsumed = {},
    )

    private fun readerActions(onPageRetry: () -> Unit = {}, onBack: () -> Unit = {}, onRetry: () -> Unit = {}) = ReaderActions(
        onBackClick = onBack, onSentenceClick = {}, onTableOfContentsClick = {}, onTableOfContentsDismiss = {},
        onChapterClick = {}, onTextSettingClick = {}, onTextSettingDismiss = {}, onProgressChange = {},
        onProgressChangeFinished = {}, onLoadPrevious = {}, onLoadNext = {}, onVisiblePassageChange = {},
        onTargetPassageReached = {}, onTargetPassageNotFound = {}, onCommentCollectionsClick = {},
        onCommentCollectionsDismiss = {}, onCommentCollectionsRetry = {}, onCommentCollectionFilterSelected = {},
        onCommentCardClick = {}, onCommentSentenceReveal = { _, _ -> }, onMoveToComment = {},
        onReturnToPreviousReadingPosition = {}, onRetryReader = onRetry, onRetryPassageLoad = onPageRetry,
    )

    private fun capture(name: String) {
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "api-error-qa")
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use { stream ->
            rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
