package com.yeobaek

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.core.analytics.CommentSheetSource
import com.yeobaek.core.analytics.CommentPanelAction
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.data.model.CommentedSentencesModel
import com.yeobaek.data.model.CommentsModel
import com.yeobaek.data.model.NewCommentCountModel
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.AiQuestionRetryUiState
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.CommentSheetAnalytics
import com.yeobaek.feature.reader.CommentSheetController
import com.yeobaek.feature.reader.CommentSheetUiState
import com.yeobaek.feature.reader.CommentedSentenceMode
import com.yeobaek.feature.reader.ReaderActions
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderPanelCommentAction
import com.yeobaek.feature.reader.ReaderPanelComments
import com.yeobaek.feature.reader.ReaderPanelThread
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.ReaderScreen
import com.yeobaek.feature.reader.ReaderUiState
import com.yeobaek.feature.reader.ReadingSessionTracker
import com.yeobaek.feature.reader.model.CommentUiModel
import com.yeobaek.feature.reader.model.CommentedSentenceUiModel
import com.yeobaek.feature.reader.model.CommentedSentencesUiModel
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.feature.reader.model.toUiModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderCommentPresentationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun portraitIncludesTheAutomaticCommentInTheBodyBadgeAndEachCollectionTab() {
        showAutomaticCommentAggregates(IntSize(400, 780))
        assertAutomaticCommentAggregates()

        rule.onNodeWithContentDescription("댓글 모아보기 닫기").performClick()
        val body = ReaderPassageText(listOf(SentenceUiModel(9, 1, "본문 자동 댓글 문장", 2))).text
        rule.onNodeWithText(body).performFirstLinkClick { link ->
            (link.item as? LinkAnnotation.Clickable)?.tag == "9"
        }
        rule.onNodeWithText("AI가 먼저 남긴 댓글").assertIsDisplayed()
        rule.onNodeWithText("AI").assertIsDisplayed()
    }

    @Test
    fun landscapeIncludesTheAutomaticCommentInTheBodyPanelBadgeAndEachCollectionTab() {
        showAutomaticCommentAggregates(IntSize(1_194, 834))
        rule.onNodeWithText("AI가 먼저 남긴 댓글").assertIsDisplayed()
        rule.onNodeWithText("AI").assertIsDisplayed()
        assertAutomaticCommentAggregates()
    }

    private fun assertAutomaticCommentAggregates() {
        rule.onNode(
            hasContentDescription("댓글 모아보기 열기") and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "새 댓글 1개"),
        ).assertIsDisplayed()
        rule.onNodeWithContentDescription("댓글 모아보기 열기").performClick()
        rule.onNodeWithText("본문 자동 댓글 문장").assertIsDisplayed()
        rule.onNodeWithText("2").assertIsDisplayed()

        val newCommentsTab = hasText("새 댓글") and hasClickAction()
        rule.onNode(newCommentsTab and SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)).performClick()
        rule.onNode(newCommentsTab and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertIsDisplayed()
        rule.onNodeWithText("본문 자동 댓글 문장").assertIsDisplayed()
        rule.onNodeWithText("1").assertIsDisplayed()
    }

    private fun showAutomaticCommentAggregates(size: IntSize) {
        val sentence = SentenceUiModel(9, 1, "본문 자동 댓글 문장", 2)
        val comments = listOf(
            comment(10, "회원이 남긴 댓글"),
            comment(11, "AI가 먼저 남긴 댓글").copy(
                nickname = "설록 홈즈",
                isMine = false,
                writerType = CommentWriterType.AI,
                aiParticipantId = 12,
                memberId = null,
            ),
        )
        val collection = CommentedSentenceUiModel(
            sentenceId = 9,
            passageId = 3,
            content = sentence.content,
            sentenceSequence = 1,
            progress = 100f,
            isFuture = false,
            requiresReveal = false,
            commentCount = 2,
            unreadCommentCount = 1,
            passageSequence = 1,
        )
        val state = mutableStateOf(
            ReaderUiState(
                loadState = ReaderLoadState.Success,
                title = "테스트 책",
                passages = LoadedPassages(listOf(PassageUiModel(3, 1, 1, listOf(sentence)))),
                readingSequence = 1,
                totalPassageCount = 1,
                newCommentCount = 1,
            ),
        )
        val thread = mutableStateOf<CommentSheetUiState?>(null)
        val actions = createReaderActions(
            onPanelLike = { _, _ -> },
            onPanelThreadShown = {},
            onOpenCollections = {
                state.value = state.value.copy(
                    isCommentCollectionsVisible = true,
                    commentedSentences = CommentedSentencesUiModel(listOf(collection)),
                    commentedSentenceMode = CommentedSentenceMode.Exists,
                )
            },
            onCloseCollections = { state.value = state.value.copy(isCommentCollectionsVisible = false) },
            onSelectCollectionFilter = { state.value = state.value.copy(commentCollectionFilter = it) },
        ) {
            thread.value = CommentSheetUiState(sentence.sentenceId, sentence.content, comments = comments)
        }
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(size.width.dp, size.height.dp))) {
                YeobaekTheme {
                    ReaderScreen(
                        uiState = state.value,
                        commentSheet = thread.value,
                        actions = actions,
                        commentSheetActions = createCommentActions(onDismiss = { thread.value = null }),
                        isCommentLikeEnabled = true,
                        panelThreads = mapOf(sentence.sentenceId to ReaderPanelThread.Loaded(comments)),
                    )
                }
            }
        }
    }

    @Test
    fun portraitShowsAnAiBadgeNextToTheAiComment() {
        val exposures = mutableListOf<Pair<Long, CommentPresentation>>()
        showAiComment(IntSize(600, 1_000)) { sentenceId, commentId, participantId, presentation ->
            assertEquals(1L, sentenceId)
            assertEquals(12L, participantId)
            exposures += commentId to presentation
        }

        rule.onNodeWithText("AI가 남긴 감상").assertIsDisplayed()
        rule.onNodeWithText("AI").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(10L to CommentPresentation.BOTTOM_SHEET), exposures)
        }
    }

    @Test
    fun landscapePanelShowsAnAiBadgeNextToTheAiComment() {
        val exposures = mutableListOf<Pair<Long, CommentPresentation>>()
        showAiComment(IntSize(1_194, 834)) { sentenceId, commentId, participantId, presentation ->
            assertEquals(1L, sentenceId)
            assertEquals(12L, participantId)
            exposures += commentId to presentation
        }

        rule.onNodeWithText("AI가 남긴 감상").assertIsDisplayed()
        rule.onNodeWithText("AI").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(10L to CommentPresentation.SIDE_PANEL), exposures)
        }
    }

    @Test
    fun portraitRecordsAnAiCommentOnlyAfterItScrollsIntoView() {
        val exposures = mutableListOf<Long>()
        val humanComments = (1L..15L).map { id -> comment(id, "회원 댓글 $id") }
        val aiComment = comment(20, "목록 아래에 있는 AI 댓글").copy(
            memberId = null,
            writerType = CommentWriterType.AI,
            aiParticipantId = 12L,
        )
        setReaderContent(
            windowSize = mutableStateOf(IntSize(600, 1_000)),
            thread = mutableStateOf(selectedThread.copy(comments = humanComments + aiComment, input = "")),
            onAiCommentShown = { _, commentId, _, _ -> exposures += commentId },
        )

        rule.onNodeWithText("회원 댓글 1").assertIsDisplayed()
        rule.runOnIdle { assertTrue(exposures.isEmpty()) }
        val commentList = rule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        commentList.performScrollToIndex(humanComments.size)
        rule.onNodeWithText("목록 아래에 있는 AI 댓글").assertIsDisplayed()
        commentList.performScrollToIndex(0)
        commentList.performScrollToIndex(humanComments.size)
        rule.runOnIdle { assertEquals(listOf(20L), exposures) }
    }

    @Test
    fun portraitShowsDeferredGuidanceForAPendingQuestionLoadedFromTheList() {
        showLoadedAiQuestion(IntSize(600, 1_000))

        rule.onNodeWithText("AI에게 남긴 질문").assertIsDisplayed()
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").assertIsDisplayed()
        rule.onNodeWithText("AI가 답변을 준비하고 있어요").assertDoesNotExist()
    }

    @Test
    fun landscapeShowsDeferredGuidanceForAPendingQuestionLoadedFromTheList() {
        showLoadedAiQuestion(IntSize(1_194, 834))

        rule.onNodeWithText("AI에게 남긴 질문").assertIsDisplayed()
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").assertIsDisplayed()
        rule.onNodeWithText("AI가 답변을 준비하고 있어요").assertDoesNotExist()
    }

    private fun showLoadedAiQuestion(size: IntSize) {
        val pending = comment(10, "AI에게 남긴 질문").copy(
            questionTargetAiParticipantId = 12,
            aiReplyStatus = AiReplyStatus.PENDING,
        )
        val sentence = SentenceUiModel(1, 1, selectedThread.sentenceContent, 1)
        setReaderContent(
            windowSize = mutableStateOf(size),
            thread = mutableStateOf(
                if (size.width > size.height) null else selectedThread.copy(comments = listOf(pending)),
            ),
            passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(sentence)))),
            panelThreads = mapOf(1L to ReaderPanelThread.Loaded(listOf(pending))),
            suppressKeyboard = true,
        )
    }

    @Test
    fun selectsAnAiAndRegistersTheQuestionInThePortraitCommentSheet() {
        val holmes = AiParticipantModel(12, "셜록 홈즈", null)
        val watson = AiParticipantModel(13, "존 왓슨", null)
        val (controller, repository) = showAiQuestionEditor(
            size = IntSize(600, 1_000),
            participants = listOf(holmes, watson),
        )

        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement("이 장면을 어떻게 이해하면 될까요?")
        rule.onNodeWithText("AI에게 묻기").performClick()
        rule.onNodeWithText("존 왓슨").performClick()
        rule.onNodeWithText("존 왓슨에게 묻기").performClick()
        rule.onNodeWithText("일반 댓글").performClick()
        rule.onNodeWithText("AI에게 묻기").performClick()
        rule.onNodeWithText("셜록 홈즈").performClick()
        rule.onNodeWithText("셜록 홈즈에게 묻기").assertIsDisplayed()
        rule.onNodeWithText("등록").performClick()

        rule.onNodeWithText("이 장면을 어떻게 이해하면 될까요?").assertIsDisplayed()
        rule.onNodeWithText("셜록 홈즈에게 묻기").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(12L), repository.questionTargets)
            assertEquals("", controller.uiState?.input)
            assertEquals(AiReplyStatus.PENDING, controller.uiState?.comments?.last()?.aiReplyStatus)
        }
    }

    @Test
    fun registersAQuestionToTheOnlyAiAndKeepsItInTheLandscapePanel() {
        val (controller, repository) = showAiQuestionEditor(
            size = IntSize(1_194, 834),
            participants = listOf(AiParticipantModel(12, "셜록 홈즈", null)),
        )

        rule.onNodeWithText("AI에게 묻기").performClick()
        rule.onNodeWithText("셜록 홈즈에게 묻기").assertIsDisplayed()
        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement("이 문장에 숨은 뜻이 있나요?")
        rule.onNodeWithText("등록").performClick()

        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        rule.onNodeWithText("이 문장에 숨은 뜻이 있나요?").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(12L), repository.questionTargets)
            assertNull(controller.uiState)
        }
    }

    @Test
    fun portraitFirstWaitStopsAt204AndShowsTheLaterAnswerAfterReopening() {
        val replyGate = CompletableDeferred<AiReplyLookupResult>()
        val repository = CommentMutationRepository().apply { replyResult = { replyGate.await() } }
        val (controller, _) = showAiQuestionEditor(
            size = IntSize(600, 1_000),
            participants = listOf(AiParticipantModel(12, "셜록 홈즈", null)),
            repository = repository,
        )
        registerAiQuestion("첫 질문입니다")
        rule.onNodeWithText("AI가 답변을 준비하고 있어요").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI 답변 대기 중").assertIsDisplayed()
        rule.runOnIdle { replyGate.complete(AiReplyLookupResult.NoReplyYet) }
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI 답변 대기 중").assertDoesNotExist()

        rule.runOnIdle {
            controller.dismiss()
            val question = repository.comments.last()
            repository.comments[repository.comments.lastIndex] = question.copy(aiReplyStatus = AiReplyStatus.SUCCEEDED)
            repository.comments += CommentModel(
                20,
                null,
                "셜록 홈즈",
                "나중에 도착한 답변",
                "2026-11-16T12:00:10",
                null,
                false,
                writerType = CommentWriterType.AI,
                aiParticipantId = 12,
            )
            controller.open(SentenceUiModel(1, 1, selectedThread.sentenceContent, 4), passageSequence = 1)
        }
        rule.onNodeWithText("나중에 도착한 답변").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(12L), repository.replyQuestionIds) }
    }

    @Test
    fun landscapeClosingThePanelCancelsReplyAndReopeningRefreshesTheSameCount() {
        var cancelled = false
        val repository = CommentMutationRepository().apply {
            replyResult = {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
        }
        showAiQuestionEditor(
            size = IntSize(1_194, 834),
            participants = listOf(AiParticipantModel(12, "셜록 홈즈", null)),
            repository = repository,
        )
        registerAiQuestion("가로 패널에 남긴 질문")
        rule.onNodeWithText("AI가 답변을 준비하고 있어요").assertIsDisplayed()
        rule.onNodeWithContentDescription("문장 댓글 닫기").performClick()

        rule.runOnIdle {
            assertTrue(cancelled)
            val question = repository.comments.last()
            repository.comments[repository.comments.lastIndex] = question.copy(aiReplyStatus = AiReplyStatus.REJECTED)
        }
        rule.onNodeWithContentDescription("문장 댓글 열기").performClick()
        rule.onNodeWithText("AI가 답변을 거절했어요").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI 답변 대기 중").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(12L), repository.replyQuestionIds)
            assertEquals(2, repository.detailCalls)
        }
    }

    @Test
    fun landscapeCanReloadCachedCommentsAfterAReopenRefreshFails() {
        val repository = CommentMutationRepository().apply {
            val question = comments.first().copy(
                content = "AI에게 남긴 질문",
                aiReplyStatus = AiReplyStatus.PENDING,
                questionTargetAiParticipantId = 12L,
            )
            comments.clear()
            comments.add(question)
        }
        showAiQuestionEditor(
            size = IntSize(1_194, 834),
            participants = listOf(AiParticipantModel(12, "셜록 홈즈", null)),
            repository = repository,
            openEditor = false,
        )
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").assertIsDisplayed()
        rule.onNodeWithContentDescription("문장 댓글 닫기").performClick()
        rule.runOnIdle { repository.detailFailure = ApiException(ApiFailureKind.CONNECTION) }
        rule.onNodeWithContentDescription("문장 댓글 열기").performClick()

        rule.onNodeWithText("AI에게 남긴 질문").assertIsDisplayed()
        val reload = rule.onNodeWithText("다시 불러오기")
        reload.performScrollTo().assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(2, repository.detailCalls)
            repository.detailFailure = null
            repository.comments[0] = repository.comments.single().copy(aiReplyStatus = AiReplyStatus.REJECTED)
        }
        reload.performClick()

        rule.onNodeWithText("AI가 답변을 거절했어요").assertIsDisplayed()
        reload.assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(3, repository.detailCalls)
            assertTrue(repository.replyQuestionIds.isEmpty())
        }
    }

    @Test
    fun aPublishedReplyAppearsInTheOpenLandscapePanelWithoutAnotherDetailRequest() {
        val gate = CompletableDeferred<AiReplyLookupResult>()
        val repository = CommentMutationRepository().apply { replyResult = { gate.await() } }
        showAiQuestionEditor(
            size = IntSize(1_194, 834),
            participants = listOf(AiParticipantModel(12, "셜록 홈즈", null)),
            repository = repository,
        )
        registerAiQuestion("가로 패널에 남긴 질문")
        rule.onNodeWithText("AI가 답변을 준비하고 있어요").assertIsDisplayed()

        rule.runOnIdle {
            gate.complete(
                AiReplyLookupResult.Published(
                    CommentModel(
                        20, null, "셜록 홈즈", "첫 조회에서 받은 답변", "2026-11-16T12:00:10", null, false,
                        writerType = CommentWriterType.AI,
                        aiParticipantId = 12,
                    ),
                ),
            )
        }

        rule.onNodeWithText("첫 조회에서 받은 답변").assertIsDisplayed()
        rule.onNodeWithText("AI").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI 답변 대기 중").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(12L), repository.replyQuestionIds)
            assertEquals(1, repository.detailCalls)
        }
    }

    @Test
    fun portraitRetryReplacesTheOldQuestionWithoutChangingTheDraft() {
        val allowCreation = CompletableDeferred<Unit>()
        val repository = failedQuestionRepository().apply { beforeCreate = { allowCreation.await() } }
        showAiQuestionEditor(IntSize(400, 780), listOf(AiParticipantModel(12, "설록 홈즈", null)), repository)
        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement("작성 중인 댓글")
        rule.onNodeWithText("다시 시도").performClick()

        rule.onNodeWithText("AI 답변을 생성하지 못했어요").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertIsNotEnabled()
        rule.runOnIdle {
            assertEquals(listOf("create"), repository.mutations)
            allowCreation.complete(Unit)
        }
        rule.waitUntil {
            rule.onAllNodesWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").fetchSemanticsNodes().size == 1
        }
        rule.onNodeWithText("다시 시도").assertDoesNotExist()
        rule.onNodeWithText("작성 중인 댓글").assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText("다시 물어볼 질문").fetchSemanticsNodes().size)
        rule.runOnIdle {
            assertEquals(listOf("create", "delete:10"), repository.mutations)
        }
    }

    @Test
    fun landscapeRetryFromThePanelKeepsTheOldQuestionWhenRegistrationFails() {
        val repository = failedQuestionRepository().apply {
            beforeCreate = { throw ApiException(ApiFailureKind.REJECTED, 400, "INVALID_COMMENT") }
        }
        showAiQuestionEditor(
            IntSize(780, 400),
            listOf(AiParticipantModel(12, "설록 홈즈", null)),
            repository,
            openEditor = false,
        )

        rule.onNodeWithText("다시 시도").performScrollTo().performClick()
        rule.onNodeWithText("AI 답변을 생성하지 못했어요").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf("create"), repository.mutations)
            assertEquals(10L, repository.comments.single().commentId)
            repository.beforeCreate = {}
        }

        rule.onNodeWithText("다시 시도").performClick()
        rule.waitUntil {
            rule.onAllNodesWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").fetchSemanticsNodes().size == 1
        }
        rule.onNodeWithText("답변은 나중에 이 댓글창에서 확인할 수 있어요").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("다시 시도").assertDoesNotExist()
        assertEquals(1, rule.onAllNodesWithText("다시 물어볼 질문").fetchSemanticsNodes().size)
        rule.runOnIdle {
            assertEquals(listOf("create", "create", "delete:10"), repository.mutations)
        }
    }

    private fun failedQuestionRepository() = CommentMutationRepository().apply {
        comments.retainAll { it.commentId == 10L }
        comments[0] = comments[0].copy(
            content = "다시 물어볼 질문",
            questionTargetAiParticipantId = 12,
            aiReplyStatus = AiReplyStatus.FAILED,
        )
    }

    private fun registerAiQuestion(content: String) {
        rule.onNodeWithText("AI에게 묻기").performClick()
        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement(content)
        rule.onNodeWithText("등록").performClick()
    }

    private fun showAiQuestionEditor(
        size: IntSize,
        participants: List<AiParticipantModel>,
        repository: CommentMutationRepository = CommentMutationRepository(),
        openEditor: Boolean = true,
    ): Pair<CommentSheetController, CommentMutationRepository> {
        val sentence = SentenceUiModel(1, 1, selectedThread.sentenceContent, repository.comments.size)
        val loaded = mutableStateOf(LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(sentence)))))
        val panel = ReaderPanelComments(rule.activity.lifecycleScope) { id ->
            repository.getComments(CommentSpace.Group(2), id).comments.map { it.toUiModel() }
        }
        val controller = CommentSheetController(
            savedStateHandle = SavedStateHandle(),
            commentSpace = CommentSpace.Group(2),
            commentRepository = repository,
            crashReporter = CrashReporter(isDebug = true),
            scope = rule.activity.lifecycleScope,
            crashContext = { operation, _, _ -> CrashContext(TrackedScreen.READER, operation) },
            onCommentCountChanged = { id, count -> loaded.value = loaded.value.updateCommentCount(id, count) },
            onCommentsViewed = {},
            onCommentsUpdated = panel::replace,
            onLikeUpdated = { _, _ -> },
            analytics = CommentSheetAnalytics({}, ReadingSessionTracker({}), { 1L }, { 1 }, { false }),
            isCommentLikeEnabled = { true },
            isPanelLikePending = { false },
            panelCommentsFor = { id -> (panel.threads[id] as? ReaderPanelThread.Loaded)?.comments },
            onAiReplyOutsideSheet = panel::applyAiReplyResult,
        )
        val isLandscape = size.width > size.height
        rule.runOnUiThread {
            controller.setAiParticipants(participants)
            if (openEditor) controller.open(sentence, passageSequence = 1, openedInPanel = isLandscape)
        }
        setReaderContent(
            windowSize = mutableStateOf(size),
            thread = mutableStateOf(null),
            panelThreads = panel.threads,
            suppressKeyboard = true,
            controller = controller,
            livePassages = loaded,
            onVisiblePanelSentences = panel::updateVisible,
            onPanelThreadRetry = panel::retry,
            onPanelToggled = { action ->
                when (action) {
                    CommentPanelAction.CLOSE -> controller.onPanelClosed()

                    CommentPanelAction.REOPEN -> {
                        panel.onReopened()
                        controller.onPanelReopened()
                    }
                }
            },
        )
        return controller to repository
    }

    private fun showAiComment(
        size: IntSize,
        onAiCommentShown: (Long, Long, Long, CommentPresentation) -> Unit,
    ) {
        val aiComment = comment(10, "AI가 남긴 감상").copy(
            memberId = null,
            nickname = "셜록 홈즈",
            writerType = CommentWriterType.AI,
            aiParticipantId = 12,
        )
        val sentence = SentenceUiModel(1, 1, selectedThread.sentenceContent, 1)
        val landscape = size.width > size.height
        setReaderContent(
            windowSize = mutableStateOf(size),
            thread = mutableStateOf(if (landscape) null else selectedThread.copy(comments = listOf(aiComment))),
            passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(sentence)))),
            panelThreads = mapOf(1L to ReaderPanelThread.Loaded(listOf(aiComment))),
            suppressKeyboard = true,
            onAiCommentShown = onAiCommentShown,
        )
    }

    @Test
    fun sentenceQuotesKeepFixedTypographyAndFollowSelectedFontInBottomSheetAndLandscapePanel() {
        val windowSize = mutableStateOf(IntSize(600, 1_000))
        val thread = mutableStateOf<CommentSheetUiState?>(selectedThread.copy(input = ""))
        val settings = mutableStateOf(ReaderSettings())
        val sentence = SentenceUiModel(1, 1, selectedThread.sentenceContent, 1)
        val sentences = listOf(sentence, SentenceUiModel(2, 2, " 이어지는 문장.", 0))
        val passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, sentences)))
        val bodyText = ReaderPassageText(sentences).text
        val quoteText = ReaderPassageText(listOf(sentence)).text
        setReaderContent(windowSize, thread, passages = passages, suppressKeyboard = true, readerSettings = settings)

        for (size in listOf(IntSize(600, 1_000), IntSize(1_000, 600))) {
            rule.runOnIdle { windowSize.value = size }
            for (selected in listOf(
                ReaderSettings(font = ReaderFont.BuiltIn.GOWUN_BATANG, fontSize = 22, lineSpacingPercent = 160),
                ReaderSettings(font = ReaderFont.BuiltIn.GOWUN_DODUM, fontSize = 18, lineSpacingPercent = 240),
            )) {
                rule.runOnIdle { settings.value = selected }
                val layouts = listOf(bodyText, quoteText).map { text ->
                    val results = mutableListOf<TextLayoutResult>()
                    rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get ->
                        assertTrue(get(results))
                    }
                    results.single().layoutInput.style
                }
                assertEquals(layouts[0].fontFamily, layouts[1].fontFamily)
                assertEquals(selected.fontSize.sp, layouts[0].fontSize)
                assertEquals((selected.fontSize * selected.lineSpacingPercent / 100f).sp, layouts[0].lineHeight)
                assertEquals(15.sp, layouts[1].fontSize)
                assertEquals(24.sp, layouts[1].lineHeight)
                for (style in layouts) {
                    assertEquals(FontWeight.Normal, style.fontWeight)
                    assertEquals(layouts[0].letterSpacing, style.letterSpacing)
                }
            }
        }
    }

    @Test
    fun rotatingWithAPanelDraftKeepsTheReaderVisibleAndRestoresTheDraftInLandscape() {
        val windowSize = mutableStateOf(IntSize(1_000, 600))
        val thread = mutableStateOf<CommentSheetUiState?>(null)
        setReaderContent(windowSize, thread)

        rule.onNodeWithText("문장 댓글").assertIsDisplayed()
        rule.onNodeWithText("0개 문장").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.runOnIdle { thread.value = selectedThread.copy(openedInPanel = true) }
        rule.onNodeWithText("1개 문장").assertIsDisplayed()
        rule.onNodeWithText("초안").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.runOnIdle { windowSize.value = IntSize(600, 1_000) }
        rule.onNodeWithText("테스트 책").assertIsDisplayed()
        rule.onNodeWithText("문장 댓글").assertDoesNotExist()
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        rule.runOnIdle { assertEquals("초안", thread.value?.input) }

        rule.runOnIdle { windowSize.value = IntSize(800, 800) }
        rule.onNodeWithText("문장 댓글").assertDoesNotExist()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.runOnIdle { windowSize.value = IntSize(1_000, 600) }
        rule.onNodeWithText("1개 문장").assertIsDisplayed()
        rule.onNodeWithText("초안").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.onNodeWithText("취소").performClick()
        rule.onNodeWithText("0개 문장").assertIsDisplayed()
        rule.onNodeWithText("초안").assertDoesNotExist()
    }

    @Test
    fun rotatingWithAnEmptyPanelEditorDoesNotOpenTheBottomSheet() {
        val windowSize = mutableStateOf(IntSize(1_000, 600))
        val thread = mutableStateOf<CommentSheetUiState?>(selectedThread.copy(input = "", openedInPanel = true))
        setReaderContent(windowSize, thread)

        rule.onNodeWithContentDescription("댓글 입력").assertIsDisplayed()
        rule.runOnIdle { windowSize.value = IntSize(600, 1_000) }
        rule.onNodeWithText("테스트 책").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
    }

    @Test
    fun portraitThreadReturnsToTheReaderAfterBeingShownInThePanel() {
        val windowSize = mutableStateOf(IntSize(600, 1_000))
        val thread = mutableStateOf<CommentSheetUiState?>(null)
        setReaderContent(windowSize, thread)

        rule.onNode(isDialog()).assertDoesNotExist()
        rule.runOnIdle { thread.value = selectedThread }
        rule.onNode(isDialog()).assertExists()
        rule.onNodeWithText("초안").assertIsDisplayed()

        rule.runOnIdle { windowSize.value = IntSize(1_000, 600) }
        rule.onNodeWithText("문장 댓글").assertIsDisplayed()
        rule.onNodeWithText("초안").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.runOnIdle { windowSize.value = IntSize(600, 1_000) }
        rule.onNodeWithText("테스트 책").assertIsDisplayed()
        rule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun collectionThreadStaysModalInLandscape() {
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_000, 600)),
            thread = mutableStateOf(selectedThread.copy(source = CommentSheetSource.COMMENT_COLLECTION)),
            collectionsVisible = true,
        )

        rule.onNode(isDialog()).assertExists()
        rule.onNodeWithText("초안").assertIsDisplayed()
    }

    @Test
    fun landscapePhoneCollectionThreadShowsTheAiCommentAndNavigationAction() {
        rule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        rule.waitUntil(5_000) {
            rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        rule.activityRule.scenario.onActivity { it.enableEdgeToEdge() }

        val holmes = AiParticipantModel(12, "셜록 홈즈", null)
        val aiComment = comment(81, "장면의 어수선함이 인물의 긴장을 드러내요.").copy(
            memberId = null,
            nickname = holmes.name,
            writerType = CommentWriterType.AI,
            aiParticipantId = holmes.aiParticipantId,
            isMine = false,
        )
        setReaderContent(
            windowSize = null,
            thread = mutableStateOf(
                selectedThread.copy(
                    source = CommentSheetSource.COMMENT_COLLECTION,
                    targetPassageSequence = 1,
                    sentenceContent = "자신의 뛰어난 영혼이라면 마땅히 누려야 할 행복이 너무 늦게 온다고 여겼다.",
                    input = "",
                    comments = listOf(aiComment),
                    aiParticipants = listOf(holmes),
                ),
            ),
            collectionsVisible = true,
        )

        rule.onNode(isDialog()).assertExists()
        rule.onNodeWithText(holmes.name).assertIsDisplayed()
        rule.onNodeWithText("AI", substring = false).assertIsDisplayed()
        rule.onNodeWithText(aiComment.content).assertIsDisplayed()
        rule.onNodeWithText("이 문장 보러 가기").assertIsDisplayed()
    }

    @Test
    fun collapsingThePanelKeepsTheDraftAndPlacesTheIconInTheReaderMargin() {
        val windowSize = mutableStateOf(IntSize(1_194, 834))
        val sentences = listOf(
            SentenceUiModel(1, 1, "첫 문장. ", 1),
            SentenceUiModel(2, 2, "둘째 문장.", 2),
        )
        val thread = mutableStateOf<CommentSheetUiState?>(
            selectedThread.copy(sentenceContent = sentences.first().content, openedInPanel = true),
        )
        val passageWithoutComments = PassageUiModel(
            2,
            2,
            1,
            listOf(SentenceUiModel(3, 1, "댓글 없이 읽는 본문이에요. ".repeat(180), 0)),
        )
        setReaderContent(
            windowSize = windowSize,
            thread = thread,
            passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, sentences), passageWithoutComments)),
            panelThreads = mapOf(
                1L to ReaderPanelThread.Loaded(listOf(comment(10, "첫 댓글"))),
                2L to ReaderPanelThread.Loaded(listOf(comment(20, "둘째 댓글"), comment(21, "셋째 댓글"))),
            ),
        )

        val close = rule.onNodeWithContentDescription("문장 댓글 닫기")
        val reopen = rule.onNodeWithContentDescription("문장 댓글 열기")
        val body = rule.onNodeWithText(ReaderPassageText(sentences).text)
        val openBodyBounds = body.getUnclippedBoundsInRoot()
        close.performClick()
        rule.onNodeWithText("문장 댓글").assertDoesNotExist()
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        rule.onNode(isDialog()).assertDoesNotExist()
        val reopenBounds = reopen.assertIsDisplayed().getUnclippedBoundsInRoot()
        val textBounds = body.getUnclippedBoundsInRoot()
        assertEquals(openBodyBounds.left, textBounds.left)
        assertTrue(reopenBounds.left >= textBounds.right)

        rule.runOnIdle { windowSize.value = IntSize(600, 1_000) }
        reopen.assertDoesNotExist()
        rule.onNode(isDialog()).assertDoesNotExist()

        rule.runOnIdle { windowSize.value = IntSize(1_194, 834) }
        reopen.assertIsDisplayed().performClick()
        close.assertIsDisplayed()
        rule.onNodeWithText("초안").assertIsDisplayed()

        close.performClick()
        rule.onNode(hasScrollAction()).performScrollToIndex(1)
        reopen.assertIsDisplayed().performClick()
        close.assertIsDisplayed()
    }

    @Test
    fun hidingBarsExpandsLandscapeCommentsVerticallyAndRestoresTheirBounds() {
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_000, 600)),
            thread = mutableStateOf(
                selectedThread.copy(
                    openedInPanel = true,
                    comments = (1L..12L).map { comment(it, "댓글 $it") },
                ),
            ),
            suppressKeyboard = true,
        )
        val reader = rule.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        val comments = rule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex) and
                !SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions),
        )
        val before = comments.getUnclippedBoundsInRoot()
        val readerBounds = reader.getUnclippedBoundsInRoot()
        capturePanel("bars-visible")
        rule.mainClock.autoAdvance = false
        try {
            reader.performTouchInput { click(Offset(2f, height / 2f)) }
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            val during = comments.getUnclippedBoundsInRoot()
            assertTrue(during.top < before.top)
            assertTrue(during.bottom > before.bottom)

            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            val expanded = comments.getUnclippedBoundsInRoot()
            assertTrue(expanded.top < during.top)
            assertTrue(expanded.bottom > during.bottom)
            assertEquals(before.left, expanded.left)
            assertEquals(before.right, expanded.right)
            assertEquals(readerBounds, reader.getUnclippedBoundsInRoot())
            rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsNotDisplayed()
            rule.onNodeWithText("초안").assertIsDisplayed()
            capturePanel("bars-hidden")

            reader.performTouchInput { click(Offset(2f, height / 2f)) }
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            assertEquals(before, comments.getUnclippedBoundsInRoot())
            assertEquals(readerBounds, reader.getUnclippedBoundsInRoot())
            rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsDisplayed()
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("초안").performScrollTo().assertIsDisplayed()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun togglingBarsDoesNotReopenManuallyCollapsedComments() {
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_000, 600)),
            thread = mutableStateOf(selectedThread.copy(openedInPanel = true)),
            suppressKeyboard = true,
        )
        rule.onNodeWithContentDescription("문장 댓글 닫기").performClick()
        val reader = rule.onNode(hasScrollAction())
        for (label in listOf("상하단바 숨기기", "상하단바 표시")) {
            val action = reader.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
            rule.runOnIdle { assertTrue(action.action()) }
            rule.onNodeWithText("문장 댓글").assertDoesNotExist()
            rule.onNodeWithContentDescription("문장 댓글 열기").assertIsDisplayed()
        }
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsDisplayed()
        rule.onNodeWithContentDescription("문장 댓글 열기").performClick()
        rule.onNodeWithText("초안").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun selectingAnUncommentedSentenceRevealsItsQuoteAndInputTogether() {
        val uncommented = SentenceUiModel(2, 2, "아직 댓글이 없는 문장이에요. ", 0)
        val sentences = listOf(
            SentenceUiModel(1, 1, "앞 문장. ", 7),
            uncommented,
            SentenceUiModel(3, 3, "뒤 문장.", 4),
        )
        val body = ReaderPassageText(sentences).text
        val quote = ReaderPassageText(listOf(uncommented)).text
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_194, 834)),
            thread = mutableStateOf(null),
            passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, sentences))),
            panelThreads = mapOf(
                1L to ReaderPanelThread.Loaded(List(7) { comment(10L + it, "앞 문장의 댓글") }),
                3L to ReaderPanelThread.Loaded(List(4) { comment(30L + it, "뒤 문장의 댓글") }),
            ),
        )

        rule.onNodeWithText("2개 문장").assertIsDisplayed()
        rule.onNodeWithText(body).performFirstLinkClick { link ->
            (link.item as? LinkAnnotation.Clickable)?.tag == uncommented.sentenceId.toString()
        }

        val panel = rule.onNode(hasScrollAction() and !hasAnyDescendant(hasText(body)))
            .getUnclippedBoundsInRoot()
        val quoteBounds = rule.onNodeWithText(quote).assertIsDisplayed().getUnclippedBoundsInRoot()
        val inputBounds = rule.onNodeWithContentDescription("댓글 입력").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(quoteBounds.top >= panel.top)
        assertTrue(quoteBounds.bottom <= inputBounds.top)
        assertTrue(inputBounds.bottom <= panel.bottom)
    }

    @Test
    fun tappingOutsideThePanelInputClearsFocusAndKeepsTheDraft() {
        val sentence = SentenceUiModel(1, 1, "댓글이 있는 문장.", 1)
        val comments = listOf(comment(10, "기존 댓글"))
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_194, 834)),
            thread = mutableStateOf(
                CommentSheetUiState(
                    sentenceId = sentence.sentenceId,
                    sentenceContent = sentence.content,
                    comments = comments,
                    input = "작성 중인 댓글",
                    openedInPanel = true,
                ),
            ),
            passages = LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(sentence)))),
            panelThreads = mapOf(1L to ReaderPanelThread.Loaded(comments)),
            suppressKeyboard = true,
        )

        val input = rule.onNodeWithContentDescription("댓글 입력")
        fun assertTapClearsFocus(tap: () -> Unit) {
            input.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            input.assertIsFocused()
            tap()
            input.assertIsNotFocused()
            rule.onNodeWithText("작성 중인 댓글").assertIsDisplayed()
        }
        assertTapClearsFocus {
            rule.onNodeWithText("기존 댓글").assertIsDisplayed().performTouchInput { click() }
        }
        assertTapClearsFocus {
            rule.onNodeWithText("문장 댓글").assertIsDisplayed().performTouchInput { click() }
        }
    }

    @Test
    fun showsMultipleThreadsImmediatelyAndReplacesThemWhenThePassageScrolls() {
        val thread = mutableStateOf<CommentSheetUiState?>(null)
        val passages = LoadedPassages(
            listOf(
                PassageUiModel(
                    passageId = 1,
                    sequence = 1,
                    chapterId = 1,
                    sentences = listOf(
                        SentenceUiModel(1, 1, "첫 문장. ", 1),
                        SentenceUiModel(2, 2, "둘째 문장. ", 1),
                        SentenceUiModel(3, 3, "긴 본문을 계속 읽어요. ".repeat(90), 0),
                        SentenceUiModel(4, 4, "마지막 문장.", 2),
                    ),
                ),
            ),
        )
        val previews = mutableStateMapOf<Long, ReaderPanelThread>(
            1L to ReaderPanelThread.Loaded(listOf(comment(11, "첫 댓글"))),
            2L to ReaderPanelThread.Loaded(
                listOf(comment(21, "둘째 댓글")) + List(4) { comment(22L + it, "추가 댓글") },
            ),
            4L to ReaderPanelThread.Loaded(listOf(comment(41, "마지막 댓글 하나"), comment(42, "마지막 댓글 둘"))),
        )
        setReaderContent(
            windowSize = mutableStateOf(IntSize(1_194, 834)),
            thread = thread,
            passages = passages,
            panelThreads = previews,
            onPanelLike = { sentenceId, commentId ->
                val loaded = previews[sentenceId] as ReaderPanelThread.Loaded
                previews[sentenceId] = loaded.copy(
                    comments = loaded.comments.map {
                        if (it.commentId == commentId) it.copy(likedByMe = true, likeCount = 1) else it
                    },
                )
            },
        )

        rule.onNodeWithText("2개 문장").assertIsDisplayed()
        val firstComment = rule.onNodeWithText("첫 댓글").assertIsDisplayed()
        val secondComment = rule.onNodeWithText("둘째 댓글").assertIsDisplayed()
        assertTrue(firstComment.getUnclippedBoundsInRoot().top < secondComment.getUnclippedBoundsInRoot().top)
        val secondCommentTop = secondComment.getUnclippedBoundsInRoot().top
        rule.onAllNodesWithContentDescription("댓글 좋아요 취소")[0].performClick()
        rule.onNodeWithContentDescription("댓글 좋아요").assertIsDisplayed()
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        assertEquals(secondCommentTop, secondComment.getUnclippedBoundsInRoot().top)
        rule.runOnIdle { assertNull(thread.value) }

        val firstCommentTop = firstComment.getUnclippedBoundsInRoot().top
        rule.onAllNodesWithText("댓글 달기")[0].performClick()
        rule.onNodeWithContentDescription("댓글 입력").assertIsDisplayed()
        assertEquals(firstCommentTop, firstComment.getUnclippedBoundsInRoot().top)
        rule.onNodeWithText("취소").performClick()

        rule.onNodeWithText("마지막 댓글 하나").assertDoesNotExist()
        rule.onNode(hasScrollAction() and !hasAnyDescendant(hasText("첫 댓글")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 50_000f) }
        rule.onNodeWithText("첫 댓글").assertDoesNotExist()
        rule.onNodeWithText("마지막 댓글 하나").assertIsDisplayed()
        rule.onNodeWithText("마지막 댓글 둘").assertIsDisplayed()
        rule.onNodeWithText("댓글 달기").performClick()
        rule.onNodeWithContentDescription("댓글 입력").assertIsDisplayed()
        rule.runOnIdle { check(thread.value?.sentenceId == 4L) }

        rule.runOnIdle { thread.value = thread.value?.copy(input = "작성 중인 초안") }
        rule.onNodeWithText("작성 중인 초안").assertIsDisplayed()
        val cancel = rule.onNodeWithText("취소")
        val input = rule.onNodeWithContentDescription("댓글 입력")
        assertTrue(input.getUnclippedBoundsInRoot().top - cancel.getUnclippedBoundsInRoot().bottom <= 4.dp)
        cancel.performClick()
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        rule.onNodeWithText("마지막 댓글 하나").assertIsDisplayed()
        rule.onNodeWithText("댓글 달기").performClick()
        rule.onNodeWithContentDescription("댓글 입력").assertIsDisplayed()
        rule.onNodeWithText("작성 중인 초안").assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun deletingTheFinalCommentRemovesTheSentenceAndSavingClosesTheEditor() {
        val first = SentenceUiModel(1, 1, "내 댓글이 있는 문장. ", 2)
        val second = SentenceUiModel(2, 2, "다른 댓글이 있는 문장. ", 1)
        val repository = CommentMutationRepository()
        val passages = mutableStateOf(LoadedPassages(listOf(PassageUiModel(1, 1, 1, listOf(first, second)))))
        val previews = mutableStateMapOf<Long, ReaderPanelThread>(
            1L to ReaderPanelThread.Loaded(repository.comments.map { it.toUiModel() }),
            2L to ReaderPanelThread.Loaded(listOf(comment(20, "다른 문장의 댓글"))),
        )
        val controller = CommentSheetController(
            savedStateHandle = SavedStateHandle(),
            commentSpace = CommentSpace.PublicRoom(1),
            commentRepository = repository,
            crashReporter = CrashReporter(isDebug = true),
            scope = rule.activity.lifecycleScope,
            crashContext = { operation, _, _ -> CrashContext(TrackedScreen.READER, operation) },
            onCommentCountChanged = { sentenceId, count ->
                passages.value = passages.value.updateCommentCount(sentenceId, count)
            },
            onCommentsViewed = {},
            onCommentsUpdated = { sentenceId, comments -> previews[sentenceId] = ReaderPanelThread.Loaded(comments) },
            onLikeUpdated = { _, _ -> },
            analytics = CommentSheetAnalytics({}, ReadingSessionTracker({}), { 1L }, { 1 }, { false }),
            isCommentLikeEnabled = { true },
            isPanelLikePending = { false },
        )
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(1_194.dp, 834.dp))) {
                YeobaekTheme {
                    ReaderScreen(
                        uiState = ReaderUiState(
                            loadState = ReaderLoadState.Success,
                            title = "테스트 책",
                            passages = passages.value,
                            readingSequence = 1,
                            totalPassageCount = 1,
                        ),
                        commentSheet = controller.uiState,
                        actions = createReaderActions(
                            onPanelLike = { _, _ -> },
                            onPanelThreadShown = {},
                            onPanelCommentAction = { sentence, commentId, action ->
                                val comments = (previews[sentence.sentenceId] as ReaderPanelThread.Loaded).comments
                                when (action) {
                                    ReaderPanelCommentAction.Edit -> {
                                        controller.open(sentence, 1, cachedComments = comments, openedInPanel = true)
                                        controller.startEditing(commentId)
                                    }

                                    ReaderPanelCommentAction.Delete -> {
                                        controller.requestPanelDelete(sentence, comments, commentId)
                                    }

                                    ReaderPanelCommentAction.Report -> error("Unexpected report action")
                                }
                            },
                            onSentenceClick = { sentence ->
                                val comments = (previews[sentence.sentenceId] as ReaderPanelThread.Loaded).comments
                                controller.open(sentence, 1, cachedComments = comments, openedInPanel = true)
                            },
                        ),
                        commentSheetActions = createCommentActions(controller::dismiss, controller),
                        isCommentLikeEnabled = true,
                        panelThreads = previews,
                    )
                }
            }
        }

        val body = ReaderPassageText(listOf(first, second)).text
        val panel = rule.onNode(hasScrollAction() and !hasAnyDescendant(hasText(body)))
        rule.onNodeWithText("2개 문장").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("댓글 메뉴 열기")[0].performClick()
        rule.onNodeWithText("수정").performClick()
        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement("저장한 댓글")
        rule.onNodeWithText("저장").performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        panel.performScrollToIndex(0)
        rule.onNodeWithText("저장한 댓글").assertIsDisplayed()

        fun openDeleteConfirmation() {
            rule.onAllNodesWithContentDescription("댓글 메뉴 열기")[0].performClick()
            rule.onNodeWithText("삭제").performClick()
            rule.onNodeWithText("댓글을 삭제할까요?").assertIsDisplayed()
            rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        }

        openDeleteConfirmation()
        rule.onNodeWithText("취소").performClick()
        rule.onNodeWithText("댓글을 삭제할까요?").assertDoesNotExist()
        rule.onNodeWithText("저장한 댓글").assertIsDisplayed()

        openDeleteConfirmation()
        rule.onNodeWithText("삭제").performClick()
        rule.onNodeWithText("저장한 댓글").assertDoesNotExist()
        rule.onNodeWithText("2개 문장").assertIsDisplayed()

        openDeleteConfirmation()
        rule.onNodeWithText("삭제").performClick()
        rule.onNodeWithText("1개 문장").assertIsDisplayed()
        rule.onNodeWithText(ReaderPassageText(listOf(first)).text).assertDoesNotExist()
        rule.onNodeWithText("다른 문장의 댓글").assertIsDisplayed()

        rule.onNodeWithText(body).performFirstLinkClick { link ->
            (link.item as? LinkAnnotation.Clickable)?.tag == first.sentenceId.toString()
        }
        rule.onNodeWithContentDescription("댓글 입력").performTextReplacement("새로 등록한 댓글")
        rule.onNodeWithText("등록").performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("2개 문장").fetchSemanticsNodes().size == 1
        }
        rule.onNodeWithText("2개 문장").assertIsDisplayed()
        rule.onNodeWithText("새로 등록한 댓글").assertIsDisplayed()

        rule.runOnIdle {
            previews[2L] = ReaderPanelThread.Loaded(List(8) { comment(20L + it, "다른 문장의 댓글") })
            passages.value = passages.value.updateCommentCount(2L, 8)
        }
        val existingComment = rule.onNodeWithText("새로 등록한 댓글")
        panel.performScrollToIndex(0)
        rule.onAllNodesWithText("댓글 달기")[0].performClick()
        rule.onNodeWithContentDescription("댓글 입력").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("두 번째로 등록한 댓글"))
        }
        val existingCommentTop = existingComment.getUnclippedBoundsInRoot().top
        rule.onNodeWithText("등록").performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNodeWithContentDescription("댓글 입력").assertDoesNotExist()
        assertEquals(existingCommentTop, existingComment.getUnclippedBoundsInRoot().top)
        rule.onNodeWithText("두 번째로 등록한 댓글").assertIsDisplayed()
    }

    private fun capturePanel(name: String) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("reader-panel-$name.png")
        file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun comment(id: Long, body: String) = CommentUiModel(
        commentId = id,
        memberId = 1,
        nickname = "독자",
        content = body,
        createdAt = "2026-11-16T12:00:00",
        updatedAt = null,
        isMine = false,
    )

    @OptIn(ExperimentalComposeUiApi::class)
    private fun setReaderContent(
        windowSize: MutableState<IntSize>?,
        thread: MutableState<CommentSheetUiState?>,
        collectionsVisible: Boolean = false,
        passages: LoadedPassages = LoadedPassages(),
        panelThreads: Map<Long, ReaderPanelThread> = emptyMap(),
        onPanelLike: (Long, Long) -> Unit = { _, _ -> },
        suppressKeyboard: Boolean = false,
        readerSettings: MutableState<ReaderSettings> = mutableStateOf(ReaderSettings()),
        controller: CommentSheetController? = null,
        livePassages: MutableState<LoadedPassages>? = null,
        onVisiblePanelSentences: (List<SentenceUiModel>) -> Unit = {},
        onPanelThreadRetry: (Long) -> Unit = {},
        onPanelToggled: (CommentPanelAction) -> Unit = {},
        onAiCommentShown: (Long, Long, Long, CommentPresentation) -> Unit = { _, _, _, _ -> },
    ) {
        val commentActions = createCommentActions(
            onDismiss = {
                controller?.dismiss()
                thread.value = null
            },
            controller = controller,
            onAiCommentShown = onAiCommentShown,
        )
        val readerActions = createReaderActions(
            onPanelLike = onPanelLike,
            onVisiblePanelSentences = onVisiblePanelSentences,
            onPanelThreadRetry = onPanelThreadRetry,
            onPanelToggled = onPanelToggled,
            onPanelThreadShown = { sentenceId ->
                thread.value = thread.value?.let {
                    if (it.sentenceId == sentenceId) it.copy(openedInPanel = true) else it
                }
            },
        ) { sentence ->
            val comments = (panelThreads[sentence.sentenceId] as? ReaderPanelThread.Loaded)?.comments.orEmpty()
            thread.value = CommentSheetUiState(sentence.sentenceId, sentence.content, comments = comments)
        }
        rule.setContent {
            val size = windowSize?.value
            val readerContent: @Composable () -> Unit = {
                YeobaekTheme {
                    val displayedPassages = livePassages?.value ?: passages
                    ReaderScreen(
                        uiState = ReaderUiState(
                            readerSettings = readerSettings.value,
                            loadState = ReaderLoadState.Success,
                            title = "테스트 책",
                            isCommentCollectionsVisible = collectionsVisible,
                            passages = displayedPassages,
                            readingSequence = if (displayedPassages.items.isEmpty()) 0 else 1,
                            totalPassageCount = displayedPassages.items.size,
                        ),
                        commentSheet = controller?.uiState ?: thread.value,
                        actions = readerActions,
                        commentSheetActions = commentActions,
                        isCommentLikeEnabled = true,
                        panelThreads = panelThreads,
                        waitingAiQuestionIds = controller?.waitingAiQuestionIds.orEmpty(),
                        aiQuestionRetry = controller?.aiQuestionRetryUiState
                            ?: AiQuestionRetryUiState(),
                    )
                }
            }
            val content: @Composable () -> Unit = {
                if (suppressKeyboard) {
                    InterceptPlatformTextInput(
                        interceptor = { _, _ -> awaitCancellation() },
                        content = readerContent,
                    )
                } else {
                    readerContent()
                }
            }
            if (size == null) {
                content()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(size.width.dp, size.height.dp))) {
                    content()
                }
            }
        }
    }

    private val selectedThread = CommentSheetUiState(
        sentenceId = 1,
        sentenceContent = "선택한 문장",
        input = "초안",
    )

    private fun createReaderActions(
        onPanelLike: (Long, Long) -> Unit,
        onPanelThreadShown: (Long) -> Unit,
        onPanelCommentAction: (SentenceUiModel, Long, ReaderPanelCommentAction) -> Unit = { _, _, _ -> },
        onVisiblePanelSentences: (List<SentenceUiModel>) -> Unit = {},
        onPanelThreadRetry: (Long) -> Unit = {},
        onPanelToggled: (CommentPanelAction) -> Unit = {},
        onOpenCollections: () -> Unit = {},
        onCloseCollections: () -> Unit = {},
        onSelectCollectionFilter: (CommentedSentenceFilter) -> Unit = {},
        onSentenceClick: (SentenceUiModel) -> Unit,
    ) = ReaderActions(
        onBackClick = {},
        onSentenceClick = onSentenceClick,
        onTableOfContentsClick = {},
        onTableOfContentsDismiss = {},
        onChapterClick = {},
        onTextSettingClick = {},
        onTextSettingDismiss = {},
        onProgressChange = {},
        onProgressChangeFinished = {},
        onLoadPrevious = {},
        onLoadNext = {},
        onVisiblePassageChange = {},
        onTargetPassageReached = {},
        onTargetPassageNotFound = {},
        onCommentCollectionsClick = onOpenCollections,
        onCommentCollectionsDismiss = onCloseCollections,
        onCommentCollectionsRetry = {},
        onCommentCollectionFilterSelected = onSelectCollectionFilter,
        onCommentCardClick = {},
        onCommentSentenceReveal = { _, _ -> },
        onMoveToComment = {},
        onReturnToPreviousReadingPosition = {},
        onPanelLike = onPanelLike,
        onPanelThreadRetry = onPanelThreadRetry,
        onPanelThreadShown = onPanelThreadShown,
        onPanelCommentAction = onPanelCommentAction,
        onVisibleCommentSentencesChange = onVisiblePanelSentences,
        onPanelToggled = onPanelToggled,
    )

    private fun createCommentActions(
        onDismiss: () -> Unit,
        controller: CommentSheetController? = null,
        onAiCommentShown: (Long, Long, Long, CommentPresentation) -> Unit = { _, _, _, _ -> },
    ) = CommentSheetActions(
        onDismiss = onDismiss,
        onRetry = {},
        onInputChange = { input -> controller?.updateInput(input) },
        onSubmit = { presentation -> controller?.submit(presentation) },
        onEdit = {},
        onEditCancel = {},
        onDelete = {},
        onDeleteCancel = { controller?.cancelDelete() },
        onDeleteConfirm = { controller?.confirmDelete() },
        onReport = {},
        onReportResultConsumed = {},
        onScrollToLatestConsumed = {},
        onLike = {},
        onLikeErrorConsumed = {},
        onAiQuestionTargetSelected = { id -> controller?.selectAiQuestionTarget(id) },
        onRetryAiQuestion = { sentenceId, questionId -> controller?.retryAiQuestion(sentenceId, questionId) },
        onAiCommentShown = onAiCommentShown,
    )

    private class CommentMutationRepository : CommentRepository {
        val questionTargets = mutableListOf<Long?>()
        val mutations = mutableListOf<String>()
        var beforeCreate: suspend () -> Unit = {}
        var detailFailure: Exception? = null
        var replyResult: suspend () -> AiReplyLookupResult = { AiReplyLookupResult.NoReplyYet }
        val replyQuestionIds = mutableListOf<Long>()
        var detailCalls = 0
            private set
        val comments = mutableListOf(
            CommentModel(10, 1, "독자", "첫 댓글", "2026-11-16T12:00:00", null, true),
            CommentModel(11, 1, "독자", "둘째 댓글", "2026-11-16T12:00:00", null, true),
        )

        override suspend fun getComments(space: CommentSpace, sentenceId: Long): CommentsModel {
            detailCalls++
            detailFailure?.let { throw it }
            return CommentsModel(comments.toList())
        }

        override suspend fun updateComment(commentId: Long, content: String): CommentModel {
            val index = comments.indexOfFirst { it.commentId == commentId }
            return comments[index].copy(content = content).also { comments[index] = it }
        }

        override suspend fun deleteComment(commentId: Long) {
            mutations += "delete:$commentId"
            check(comments.removeAll { it.commentId == commentId })
        }

        override suspend fun createComment(
            space: CommentSpace,
            sentenceId: Long,
            content: String,
            questionTargetAiParticipantId: Long?,
        ): CommentModel {
            mutations += "create"
            beforeCreate()
            questionTargets += questionTargetAiParticipantId
            val commentId = (comments.maxOfOrNull { it.commentId } ?: 11L) + 1
            return CommentModel(
                commentId,
                1,
                "독자",
                content,
                "2026-11-16T12:00:00",
                null,
                true,
                questionTargetAiParticipantId = questionTargetAiParticipantId,
                aiReplyStatus = AiReplyStatus.PENDING.takeIf { questionTargetAiParticipantId != null },
            ).also { comments.add(it) }
        }

        override suspend fun awaitAiReply(clubId: Long, questionCommentId: Long): AiReplyLookupResult {
            replyQuestionIds += questionCommentId
            return replyResult()
        }

        override suspend fun setCommentLiked(commentId: Long, liked: Boolean): Nothing = error("Unexpected like")

        override suspend fun reportComment(commentId: Long): Nothing = error("Unexpected report")

        override suspend fun getNewCommentCount(space: CommentSpace, currentPassageId: Long) = NewCommentCountModel(0)

        override suspend fun getCommentedSentences(
            space: CommentSpace,
            currentPassageId: Long,
            filter: CommentedSentenceFilter,
        ) = CommentedSentencesModel(emptyList())
    }
}
