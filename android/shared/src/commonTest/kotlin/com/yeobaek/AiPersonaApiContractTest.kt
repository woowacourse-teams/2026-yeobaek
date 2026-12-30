package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.data.api.createClubApi
import com.yeobaek.data.api.createCommentApi
import com.yeobaek.data.api.createReaderApi
import com.yeobaek.data.local.AiQuestionRetryStore
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.data.repositoryImpl.remote.CommentRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.GroupRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.ReaderRepositoryImpl
import com.yeobaek.feature.reader.CommentSheetUiState
import com.yeobaek.feature.reader.CommentSubmissionState
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.feature.reader.model.toUiModel
import com.yeobaek.feature.reader.withCommentSaved
import com.yeobaek.reader.ReaderTestSettings
import com.yeobaek.reader.commentController
import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.ResponseConverterFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@OptIn(ExperimentalCoroutinesApi::class)
class AiPersonaApiContractTest {
    @Test
    fun readsClubDetailV2WithBothMemberAndAiParticipant() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v2/clubs/7", request.url.encodedPath)
            respondJson(
                """
                {
                  "clubId": 7,
                  "name": "독서 모임",
                  "joinCode": "BOOK42",
                  "book": {
                    "bookId": 1, "title": "데미안", "authors": ["헤르만 헤세"],
                    "coverImageUrl": null, "passageCount": 20, "status": "AVAILABLE"
                  },
                  "myProgress": null,
                  "members": [
                    { "memberId": 12, "nickname": "독자", "mine": true, "blocked": false,
                      "type": "MEMBER", "aiParticipantId": null, "profileImageUrl": null },
                    { "memberId": null, "nickname": "설록 홈즈", "mine": false, "blocked": false,
                      "type": "AI", "aiParticipantId": 12, "profileImageUrl": "https://example.test/holmes" }
                  ]
                }
                """.trimIndent(),
            )
        }) { ktorfit ->
            val detail = GroupRepositoryImpl(ktorfit.createClubApi()).getGroupDetail(7)

            assertEquals(12, detail.members.single().id)
            assertEquals("독자", detail.members.single().nickname)
            assertEquals(
                AiParticipantModel(12, "설록 홈즈", "https://example.test/holmes"),
                detail.aiParticipants.single(),
            )
        }
    }

    @Test
    fun readsMemberQuestionsAndAiCommentsThroughClubDetailViewsV2() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/v2/clubs/7/sentences/9/comment-detail-views", request.url.encodedPath)
            respondJson("""{"comments":[$MEMBER_COMMENT,$AI_QUESTION,$AI_COMMENT]}""")
        }) { ktorfit ->
            val comments = CommentRepositoryImpl(ktorfit.createCommentApi())
                .getComments(club, 9).comments.map { it.toUiModel() }

            assertEquals(listOf(31L, 32L, 33L), comments.map { it.commentId })
            assertEquals(listOf<Long?>(12, 12, null), comments.map { it.memberId })
            val (member, question, answer) = comments
            assertEquals(CommentWriterType.MEMBER, member.writerType)
            assertNull(member.aiReplyStatus)
            assertEquals(CommentWriterType.MEMBER, question.writerType)
            assertEquals(12L, question.questionTargetAiParticipantId)
            assertEquals("설록 홈즈", question.questionTargetName)
            assertEquals(AiReplyStatus.PENDING, question.aiReplyStatus)
            assertEquals(CommentWriterType.AI, answer.writerType)
            assertEquals(12L, answer.aiParticipantId)
            assertEquals("https://example.test/holmes", answer.profileImageUrl)
            assertNull(answer.questionTargetAiParticipantId)
        }
    }

    @Test
    fun writesOrdinaryClubCommentsThroughV2WithTheExistingBody() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/v2/clubs/7/sentences/9/comments", request.url.encodedPath)
            assertEquals(
                Json.parseToJsonElement("""{"content":"일반 댓글"}"""),
                Json.parseToJsonElement((request.body as TextContent).text),
            )
            respondJson(MEMBER_COMMENT, HttpStatusCode.Created)
        }) { ktorfit ->
            val comment = CommentRepositoryImpl(ktorfit.createCommentApi()).createComment(club, 9, "일반 댓글")

            assertEquals(31L, comment.commentId)
        }
    }

    @Test
    fun writesAiQuestionWithTheParticipationIdAndDecodesTheAcceptedQuestion() = runTest {
        var requests = 0
        withAiPersonaMockApi({ request ->
            requests++
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/v2/clubs/7/sentences/9/comments", request.url.encodedPath)
            assertEquals(
                Json.parseToJsonElement("""{"content":"질문","questionTargetAiParticipantId":12}"""),
                Json.parseToJsonElement((request.body as TextContent).text),
            )
            respondJson(AI_QUESTION, HttpStatusCode.Created)
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val question = repository.createComment(club, 9, "질문", questionTargetAiParticipantId = 12)

            assertEquals(32L, question.commentId)
            assertEquals(AiReplyStatus.PENDING, question.aiReplyStatus)
        }
        assertEquals(1, requests)
    }

    @Test
    fun mapsTheFirstReplyHttpOutcomesIncludingTheEmptyResponse() = runTest {
        var outcome = HttpStatusCode.OK.value
        var businessCode = ""
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/clubs/2/comments/32/ai-reply", request.url.encodedPath)
            when (outcome) {
                200 -> respondJson(AI_COMMENT)
                204 -> respond("", HttpStatusCode.NoContent)
                else -> respondJson("""{"code":"$businessCode"}""", HttpStatusCode.BadRequest)
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val published = assertIs<AiReplyLookupResult.Published>(repository.awaitAiReply(2, 32))
            assertEquals(33L, published.reply.commentId)
            outcome = 204
            assertEquals(AiReplyLookupResult.NoReplyYet, repository.awaitAiReply(2, 32))
            outcome = 400
            for (status in listOf(AiReplyStatus.FAILED, AiReplyStatus.REJECTED, AiReplyStatus.CANCELLED)) {
                businessCode = "AI_REPLY_${status.name}"
                assertEquals(AiReplyLookupResult.Finished(status), repository.awaitAiReply(2, 32))
            }
        }
    }

    @Test
    fun readerEndsTheFirstReplyWaitAtTwelveSecondsAndDoesNotRestartOnReentry() = runTest {
        var lookupCount = 0
        var detailCount = 0
        var saved = false
        var lookupCancelled = false
        withAiPersonaMockApi({ request ->
            when (request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    detailCount++
                    val list = if (saved) AI_QUESTION else ""
                    respondJson("""{"comments":[$list]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    saved = true
                    respondJson(AI_QUESTION, HttpStatusCode.Created)
                }

                "/api/clubs/2/comments/32/ai-reply" -> {
                    lookupCount++
                    try {
                        awaitCancellation()
                    } finally {
                        lookupCancelled = true
                    }
                }

                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            val sentence = SentenceUiModel(9, 1, "문장", 0)
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()

            assertEquals(setOf(32L), controller.waitingAiQuestionIds)
            assertEquals(1, lookupCount)
            advanceTimeBy(11_999)
            runCurrent()
            assertFalse(lookupCancelled)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(lookupCancelled)
            assertTrue(controller.waitingAiQuestionIds.isEmpty())

            controller.dismiss()
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            assertEquals(2, detailCount)
            assertEquals(1, lookupCount)
            assertEquals(AiReplyStatus.PENDING, controller.uiState?.comments?.single()?.aiReplyStatus)
        }
    }

    @Test
    fun readerMergesThePublishedReplyAndKeepsAUniqueCommentOnReentry() = runTest {
        var lookupCount = 0
        var detailCount = 0
        var replyPublished = false
        val questionWithReply = AI_QUESTION.replace("PENDING", "SUCCEEDED")
        withAiPersonaMockApi({ request ->
            when (request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    detailCount++
                    val list = if (replyPublished) "$questionWithReply,$AI_COMMENT" else ""
                    respondJson("""{"comments":[$list]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> respondJson(AI_QUESTION, HttpStatusCode.Created)

                "/api/clubs/2/comments/32/ai-reply" -> {
                    lookupCount++
                    replyPublished = true
                    respondJson(AI_COMMENT)
                }

                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            val sentence = SentenceUiModel(9, 1, "문장", 0)
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()

            val comments = requireNotNull(controller.uiState).comments
            assertEquals(listOf(32L, 33L), comments.map { it.commentId })
            assertEquals(AiReplyStatus.SUCCEEDED, comments.first().aiReplyStatus)
            assertEquals(1, detailCount)
            assertTrue(controller.waitingAiQuestionIds.isEmpty())

            controller.dismiss()
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            assertEquals(listOf(32L, 33L), controller.uiState?.comments?.map { it.commentId })
            assertEquals(2, detailCount)
            assertEquals(1, lookupCount)
        }
    }

    @Test
    fun closingThePortraitSheetCancelsTheReplyAlreadyInProgress() = runTest {
        var cancelled = false
        withAiPersonaMockApi({ request ->
            when (request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> respondJson("""{"comments":[]}""")

                "/api/v2/clubs/2/sentences/9/comments" -> respondJson(AI_QUESTION, HttpStatusCode.Created)

                "/api/clubs/2/comments/32/ai-reply" -> try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }

                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(SentenceUiModel(9, 1, "문장", 0), passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()
            assertEquals(setOf(32L), controller.waitingAiQuestionIds)

            controller.dismiss()
            runCurrent()

            assertTrue(cancelled)
            assertTrue(controller.waitingAiQuestionIds.isEmpty())
        }
    }

    @Test
    fun retryPostsOnceBeforeDeletingAndWaitsOnlyForTheReplacement() = runTest {
        val requests = mutableListOf<String>()
        val allowCreation = CompletableDeferred<Unit>()
        val allowDeletion = CompletableDeferred<Unit>()
        withAiPersonaMockApi({ request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            when (path) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" ->
                    respondJson("""{"comments":[$FAILED_QUESTION]}""")

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    assertEquals(
                        Json.parseToJsonElement("""{"content":"질문","questionTargetAiParticipantId":12}"""),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    allowCreation.await()
                    respondJson(REPLACEMENT_QUESTION, HttpStatusCode.Created)
                }

                "/api/comments/32" -> {
                    allowDeletion.await()
                    respond("", HttpStatusCode.NoContent)
                }

                "/api/clubs/2/comments/34/ai-reply" -> {
                    awaitCancellation()
                }

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(SentenceUiModel(9, 1, "문장", 1), passageSequence = 1)
            runCurrent()

            controller.updateInput("작성 중인 다른 댓글")
            controller.retryAiQuestion(9, 32)
            controller.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(listOf(32L), controller.uiState?.comments?.map { it.commentId })
            assertEquals(1, requests.count { it.endsWith("/sentences/9/comments") })
            assertFalse(requests.any { it.startsWith("DELETE") })

            allowCreation.complete(Unit)
            runCurrent()
            assertEquals(listOf(34L), controller.uiState?.comments?.map { it.commentId })
            assertEquals("작성 중인 다른 댓글", controller.uiState?.input)

            allowDeletion.complete(Unit)
            runCurrent()
            assertEquals(setOf(34L), controller.waitingAiQuestionIds)
            assertEquals(
                listOf(
                    "POST /api/v2/clubs/2/sentences/9/comment-detail-views",
                    "POST /api/v2/clubs/2/sentences/9/comments",
                    "DELETE /api/comments/32",
                    "GET /api/clubs/2/comments/34/ai-reply",
                ),
                requests,
            )
        }
    }

    @Test
    fun aRejectedReplacementKeepsTheFailedQuestionAndNeverDeletesIt() = runTest {
        var createCalls = 0
        withAiPersonaMockApi({ request ->
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" ->
                    respondJson("""{"comments":[$FAILED_QUESTION]}""")

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    createCalls++
                    respondJson("""{"code":"INVALID_COMMENT","message":"질문을 저장하지 못했어요"}""", HttpStatusCode.BadRequest)
                }

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(SentenceUiModel(9, 1, "문장", 1), passageSequence = 1)
            runCurrent()

            controller.retryAiQuestion(9, 32)
            runCurrent()
            assertEquals(AiReplyStatus.FAILED, controller.uiState?.comments?.single()?.aiReplyStatus)
            controller.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(2, createCalls)
            assertEquals(32L, controller.uiState?.comments?.single()?.commentId)
            assertTrue(controller.waitingAiQuestionIds.isEmpty())
        }
    }

    @Test
    fun whenDeletingFailsOnlyTheDeleteIsRetriedAndTheOldQuestionStaysHiddenOnReopen() = runTest {
        var createCalls = 0
        var deleteCalls = 0
        var detailCalls = 0
        withAiPersonaMockApi({ request ->
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    val comments = if (++detailCalls == 1) FAILED_QUESTION else "$FAILED_QUESTION,$REPLACEMENT_QUESTION"
                    respondJson("""{"comments":[$comments]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    createCalls++
                    respondJson(REPLACEMENT_QUESTION, HttpStatusCode.Created)
                }

                "/api/comments/32" -> {
                    deleteCalls++
                    if (deleteCalls == 1) {
                        respondJson(
                            """{"code":"SERVER_ERROR","message":"삭제하지 못했어요"}""",
                            HttpStatusCode.InternalServerError,
                        )
                    } else {
                        respond("", HttpStatusCode.NoContent)
                    }
                }

                "/api/clubs/2/comments/34/ai-reply" -> respond("", HttpStatusCode.NoContent)

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val settings = ReaderTestSettings()
            val retryStore = AiQuestionRetryStore(settings, memberId = 110, clubId = 2)
            val controller = commentController(repository, SavedStateHandle(), retryStore)
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            val sentence = SentenceUiModel(9, 1, "문장", 1)
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            controller.retryAiQuestion(9, 32)
            runCurrent()
            assertEquals(listOf(34L), controller.uiState?.comments?.map { it.commentId })

            assertEquals(mapOf(32L to 9L), retryStore.pendingDeletes())
            assertTrue(AiQuestionRetryStore(settings, memberId = 111, clubId = 2).pendingDeletes().isEmpty())
            controller.onReaderClosed()
            val reopened = commentController(
                repository,
                SavedStateHandle(),
                AiQuestionRetryStore(settings, memberId = 110, clubId = 2),
            )
            reopened.open(sentence, passageSequence = 1)
            runCurrent()

            assertEquals(1, createCalls)
            assertEquals(2, deleteCalls)
            assertEquals(2, detailCalls)
            assertEquals(listOf(34L), reopened.uiState?.comments?.map { it.commentId })
            assertTrue(retryStore.pendingDeletes().isEmpty())
        }
    }

    @Test
    fun retryChecksForAnAlreadyCreatedReplacementAfterAnUncertainResponse() = runTest {
        var createCalls = 0
        var deleteCalls = 0
        var detailCalls = 0
        withAiPersonaMockApi({ request ->
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    val comments = if (++detailCalls == 1) FAILED_QUESTION else "$FAILED_QUESTION,$REPLACEMENT_QUESTION"
                    respondJson("""{"comments":[$comments]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    createCalls++
                    respondJson("""{"code":"SERVER_ERROR"}""", HttpStatusCode.InternalServerError)
                }

                "/api/comments/32" -> {
                    deleteCalls++
                    respond("", HttpStatusCode.NoContent)
                }

                "/api/clubs/2/comments/34/ai-reply" -> respond("", HttpStatusCode.NoContent)

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(SentenceUiModel(9, 1, "문장", 1), passageSequence = 1)
            runCurrent()

            controller.retryAiQuestion(9, 32)
            runCurrent()
            assertEquals(32L, controller.uiState?.comments?.single()?.commentId)
            assertEquals(0, deleteCalls)

            controller.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(1, createCalls)
            assertEquals(1, deleteCalls)
            assertEquals(2, detailCalls)
            assertEquals(34L, controller.uiState?.comments?.single()?.commentId)
        }
    }

    @Test
    fun retryRecoversTheSubmittedQuestionAfterTheOriginalIsEdited() = runTest {
        var createCalls = 0
        var original = FAILED_QUESTION
        val deletedIds = mutableListOf<Long>()
        val storage = ReaderTestSettings()
        val editedContent = "수정한 질문"
        withAiPersonaMockApi({ request ->
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    val replacement = if (createCalls > 0) ",$REPLACEMENT_QUESTION" else ""
                    respondJson("""{"comments":[$original$replacement]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    createCalls++
                    respondJson("""{"code":"SERVER_ERROR"}""", HttpStatusCode.InternalServerError)
                }

                "/api/comments/32" -> when (request.method) {
                    HttpMethod.Put -> {
                        original = FAILED_QUESTION.replace("\"content\":\"질문\"", "\"content\":\"$editedContent\"")
                        respondJson(original)
                    }

                    HttpMethod.Delete -> {
                        deletedIds += 32L
                        respond("", HttpStatusCode.NoContent)
                    }

                    else -> error("Unexpected method: ${request.method}")
                }

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val sentence = SentenceUiModel(9, 1, "문장", 1)
            val participants = listOf(AiParticipantModel(12, "설록 홈즈", null))
            val first = commentController(
                repository,
                SavedStateHandle(),
                AiQuestionRetryStore(storage, memberId = 110, clubId = 2),
            )
            first.setAiParticipants(participants)
            first.open(sentence, passageSequence = 1)
            runCurrent()
            first.retryAiQuestion(9, 32)
            runCurrent()
            assertEquals(1, createCalls)

            first.startEditing(32)
            first.updateInput(editedContent)
            first.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()
            assertEquals(editedContent, first.uiState?.comments?.single()?.content)

            val reopened = commentController(
                repository,
                SavedStateHandle(),
                AiQuestionRetryStore(storage, memberId = 110, clubId = 2),
            )
            reopened.setAiParticipants(participants)
            reopened.open(sentence, passageSequence = 1)
            runCurrent()
            reopened.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(1, createCalls)
            assertEquals(listOf(32L), deletedIds)
            assertEquals(listOf(34L), reopened.uiState?.comments?.map { it.commentId })
        }
    }

    @Test
    fun retryAfterRestartReusesTheReplacementCommittedBeforeTheResponseArrived() = runTest {
        var createCalls = 0
        val deletedIds = mutableListOf<Long>()
        val replyIds = mutableListOf<Long>()
        val storage = ReaderTestSettings()
        withAiPersonaMockApi({ request ->
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> {
                    val replacement = if (createCalls > 0) ",$REPLACEMENT_QUESTION" else ""
                    respondJson("""{"comments":[$FAILED_QUESTION$replacement]}""")
                }

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    createCalls++
                    if (createCalls == 1) awaitCancellation()
                    respondJson(
                        REPLACEMENT_QUESTION.replace("\"commentId\":34", "\"commentId\":35"),
                        HttpStatusCode.Created,
                    )
                }

                "/api/comments/32" -> {
                    deletedIds += 32L
                    respond("", HttpStatusCode.NoContent)
                }

                "/api/clubs/2/comments/34/ai-reply", "/api/clubs/2/comments/35/ai-reply" -> {
                    replyIds += path.removeSuffix("/ai-reply").substringAfterLast('/').toLong()
                    respond("", HttpStatusCode.NoContent)
                }

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val sentence = SentenceUiModel(9, 1, "문장", 1)
            val participants = listOf(AiParticipantModel(12, "설록 홈즈", null))
            val first = commentController(
                repository,
                SavedStateHandle(),
                AiQuestionRetryStore(storage, memberId = 110, clubId = 2),
            )
            first.setAiParticipants(participants)
            first.open(sentence, passageSequence = 1)
            runCurrent()
            first.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(1, createCalls)
            assertEquals(listOf(32L), first.uiState?.comments?.map { it.commentId })
            assertTrue(deletedIds.isEmpty())

            val reopened = commentController(
                repository,
                SavedStateHandle(),
                AiQuestionRetryStore(storage, memberId = 110, clubId = 2),
            )
            reopened.setAiParticipants(participants)
            reopened.open(sentence, passageSequence = 1)
            runCurrent()
            assertEquals(1, createCalls)
            assertEquals(listOf(32L, 34L), reopened.uiState?.comments?.map { it.commentId })

            reopened.retryAiQuestion(9, 32)
            runCurrent()

            assertEquals(1, createCalls)
            assertEquals(listOf(32L), deletedIds)
            assertEquals(listOf(34L), reopened.uiState?.comments?.map { it.commentId })
            assertTrue(replyIds.isEmpty())
        }
    }

    @Test
    fun onlyTheReadersFailedQuestionsForActiveAiParticipantsCanBeRetried() = runTest {
        val otherQuestion = FAILED_QUESTION.replace("32", "35").replace("\"mine\":true", "\"mine\":false")
        val rejectedQuestion = FAILED_QUESTION.replace("32", "36").replace("FAILED", "REJECTED")
        withAiPersonaMockApi({ request ->
            assertEquals("/api/v2/clubs/2/sentences/9/comment-detail-views", request.url.encodedPath)
            respondJson("""{"comments":[$FAILED_QUESTION,$otherQuestion,$rejectedQuestion]}""")
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.open(SentenceUiModel(9, 1, "문장", 3), passageSequence = 1)
            runCurrent()
            val comments = checkNotNull(controller.uiState).comments
            assertTrue(comments.none(controller.aiQuestionRetryUiState::canRetry))
            controller.retryAiQuestion(9, 32)
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            assertEquals(32L, comments.single(controller.aiQuestionRetryUiState::canRetry).commentId)
            controller.retryAiQuestion(9, 35)
            controller.retryAiQuestion(9, 36)
            runCurrent()
            assertEquals(listOf(32L, 35L, 36L), controller.uiState?.comments?.map { it.commentId })
            assertTrue(controller.waitingAiQuestionIds.isEmpty())
        }
    }

    @Test
    fun readerSubmitsTheSelectedAiOnceAndShowsTheQuestionFromTheResponse() = runTest {
        val sent = mutableListOf<String>()
        val acceptQuestion = CompletableDeferred<Unit>()
        withAiPersonaMockApi({ request ->
            sent += request.url.encodedPath
            when (request.url.encodedPath) {
                "/api/v2/clubs/2/sentences/9/comment-detail-views" -> respondJson("""{"comments":[]}""")

                "/api/v2/clubs/2/sentences/9/comments" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(
                        Json.parseToJsonElement("""{"content":"질문","questionTargetAiParticipantId":12}"""),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    acceptQuestion.await()
                    respondJson(AI_QUESTION, HttpStatusCode.Created)
                }

                "/api/clubs/2/comments/32/ai-reply" -> respond("", HttpStatusCode.NoContent)

                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { ktorfit ->
            val controller = commentController(CommentRepositoryImpl(ktorfit.createCommentApi()), SavedStateHandle())
            controller.setAiParticipants(listOf(AiParticipantModel(12, "설록 홈즈", null)))
            controller.open(SentenceUiModel(9, 1, "문장", 0), passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()

            assertIs<CommentSubmissionState.Submitting>(controller.uiState?.submission)
            assertEquals("질문", controller.uiState?.input)
            acceptQuestion.complete(Unit)
            runCurrent()

            val thread = requireNotNull(controller.uiState)
            assertEquals("", thread.input)
            assertEquals(32L, thread.comments.single().commentId)
            assertEquals(AiReplyStatus.PENDING, thread.comments.single().aiReplyStatus)
            assertEquals(
                listOf(
                    "/api/v2/clubs/2/sentences/9/comment-detail-views",
                    "/api/v2/clubs/2/sentences/9/comments",
                    "/api/clubs/2/comments/32/ai-reply",
                ),
                sent,
            )
        }
    }

    @Test
    fun rejectedAiQuestionKeepsTheDraftAndSelectedParticipant() = runTest {
        withAiPersonaMockApi({ request ->
            if (request.url.encodedPath.endsWith("/comment-detail-views")) {
                respondJson("""{"comments":[]}""")
            } else {
                respondJson("""{"code":"INVALID_REQUEST"}""", HttpStatusCode.BadRequest)
            }
        }) { ktorfit ->
            val saved = SavedStateHandle()
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val participant = AiParticipantModel(12, "설록 홈즈", null)
            val sentence = SentenceUiModel(9, 1, "문장", 0)
            val controller = commentController(repository, saved)
            controller.setAiParticipants(listOf(participant))
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()

            val thread = requireNotNull(controller.uiState)
            assertIs<CommentSubmissionState.Failed>(thread.submission)
            assertEquals("질문", thread.input)
            assertEquals(12L, thread.questionTargetAiParticipantId)
            assertEquals(emptyList(), thread.comments)

            val restored = commentController(repository, saved)
            restored.setAiParticipants(listOf(participant))
            restored.restore(sentence)
            runCurrent()

            assertEquals("질문", restored.uiState?.input)
            assertEquals(12L, restored.uiState?.questionTargetAiParticipantId)
        }
    }

    @Test
    fun restoredAiQuestionChecksItsTargetBeforeTreatingAMatchingCommentAsTheResult() = runTest {
        var posted = 0
        var listedComments = ""
        withAiPersonaMockApi({ request ->
            if (request.url.encodedPath.endsWith("/comment-detail-views")) {
                respondJson("""{"comments":[$listedComments]}""")
            } else {
                posted++
                respondJson("""{"code":"SERVER_ERROR"}""", HttpStatusCode.ServiceUnavailable)
            }
        }) { ktorfit ->
            val saved = SavedStateHandle()
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val participants = listOf(AiParticipantModel(12, "설록 홈즈", null))
            val sentence = SentenceUiModel(9, 1, "문장", 0)
            val controller = commentController(repository, saved)
            controller.setAiParticipants(participants)
            controller.open(sentence, passageSequence = 1)
            runCurrent()
            controller.selectAiQuestionTarget(12)
            controller.updateInput("질문")
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()

            assertIs<CommentSubmissionState.AwaitingResult>(controller.uiState?.submission)
            listedComments = MEMBER_COMMENT.replace("일반 댓글", "질문")
            val restored = commentController(repository, saved)
            restored.setAiParticipants(participants)
            restored.restore(sentence)
            runCurrent()

            assertIs<CommentSubmissionState.AwaitingResult>(restored.uiState?.submission)
            assertEquals("질문", restored.uiState?.input)
            restored.submit(CommentPresentation.BOTTOM_SHEET)
            assertEquals(1, posted)

            listedComments += ",$AI_QUESTION"
            restored.retryLoad()
            runCurrent()

            assertIs<CommentSubmissionState.Idle>(restored.uiState?.submission)
            assertEquals("", restored.uiState?.input)
            assertEquals(1, posted)
        }
    }

    @Test
    fun keepsQuestionMetadataWhenTheLegacyEditResponseOmitsIt() = runTest {
        withAiPersonaMockApi({ request ->
            when (request.method) {
                HttpMethod.Post -> respondJson("""{"comments":[$AI_QUESTION]}""")

                HttpMethod.Put -> {
                    assertEquals("/api/comments/32", request.url.encodedPath)
                    respondJson(
                        """
                        {"commentId":32,"memberId":12,"nickname":"독자","content":"수정한 질문",
                        "createdAt":"2026-12-18T09:01:00","updatedAt":"2026-12-18T09:04:00","mine":true}
                        """.trimIndent(),
                    )
                }

                else -> error("Unexpected method: ${request.method}")
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            val comments = repository.getComments(club, 9).comments.map { it.toUiModel() }
            val state = CommentSheetUiState(sentenceId = 9, sentenceContent = "문장", comments = comments)
            val updated = repository.updateComment(32, "수정한 질문").toUiModel()
            val question = state.withCommentSaved(updated, editedCommentId = 32).comments.single()

            assertEquals("수정한 질문", question.content)
            assertEquals("2026-12-18T09:04:00", question.updatedAt)
            assertEquals(12L, question.questionTargetAiParticipantId)
            assertEquals("설록 홈즈", question.questionTargetName)
            assertEquals(AiReplyStatus.PENDING, question.aiReplyStatus)
        }
    }

    @Test
    fun savesTheReadingPassageThroughTheProgressEndpointThatTriggersAutomaticComments() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Put, request.method)
            assertEquals("/api/clubs/7/progress", request.url.encodedPath)
            assertEquals(
                Json.parseToJsonElement("""{"passageId":3}"""),
                Json.parseToJsonElement((request.body as TextContent).text),
            )
            respondJson("""{"lastReadPassageSequence":1,"progressRate":10,"lastReadAt":"2026-12-18T09:03:00"}""")
        }) { ktorfit ->
            val progress = ReaderRepositoryImpl(ktorfit.createReaderApi()).updatePassage(7, 3)

            assertEquals(1, progress.lastReadPassageSequence)
        }
    }

    @Test
    fun readsClubPassagesThroughV2WithAiCommentCounts() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v2/clubs/7/passages", request.url.encodedPath)
            assertEquals("1", request.url.parameters["from"])
            assertEquals("2", request.url.parameters["to"])
            respondJson(
                """
                {"passages":[{"passageId":3,"sequence":1,"chapterId":2,
                "sentences":[{"sentenceId":9,"sequence":1,"content":"문장","commentCount":3}]}],
                "resumePosition":null}
                """.trimIndent(),
            )
        }) { ktorfit ->
            val passages = ReaderRepositoryImpl(ktorfit.createReaderApi()).getPassages(7, from = 1, to = 2)

            assertEquals(3, passages.passages.single().sentences.single().commentCount)
        }
    }

    @Test
    fun readsClubNewCommentCountThroughV2() = runTest {
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v2/clubs/7/comments/new-count", request.url.encodedPath)
            assertEquals("3", request.url.parameters["currentPassageId"])
            respondJson("""{"newCommentCount":1}""")
        }) { ktorfit ->
            val count = CommentRepositoryImpl(ktorfit.createCommentApi()).getNewCommentCount(club, 3)

            assertEquals(1, count.newCommentCount)
        }
    }

    @Test
    fun readsClubCommentedSentencesThroughV3ForBothFilters() = runTest {
        val filters = mutableListOf<String>()
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/v3/clubs/7/commented-sentences", request.url.encodedPath)
            assertEquals("3", request.url.parameters["currentPassageId"])
            filters += requireNotNull(request.url.parameters["filter"])
            respondJson(
                """
                {"commentedSentences":[{"sentenceId":9,"sentenceSequence":1,"passageId":3,
                "passageSequence":1,"content":"문장","commentCount":2,"unreadCommentCount":1,
                "future":false,"contentVisibility":"VISIBLE","latestCommentCreatedAt":"2026-12-18T09:02:00"}]}
                """.trimIndent(),
            )
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())
            CommentedSentenceFilter.entries.forEach { filter ->
                val sentence = repository.getCommentedSentences(club, 3, filter).commentedSentences.single()
                assertEquals(2, sentence.commentCount)
                assertEquals(1, sentence.unreadCommentCount)
            }
        }
        assertEquals(listOf("ALL", "NEW"), filters)
    }

    @Test
    fun publicRoomCommentsKeepTheirPathsAndLegacyPayload() = runTest {
        val room = CommentSpace.PublicRoom(7)
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Post, request.method)
            when (request.url.encodedPath) {
                "/api/public-rooms/7/sentences/9/comment-detail-views" -> {
                    respondJson("""{"comments":[$MEMBER_COMMENT]}""")
                }

                "/api/public-rooms/7/sentences/9/comments" -> {
                    assertEquals(
                        setOf("content"),
                        Json.parseToJsonElement((request.body as TextContent).text).jsonObject.keys,
                    )
                    respondJson(MEMBER_COMMENT, HttpStatusCode.Created)
                }

                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())

            val comment = repository.getComments(room, 9).comments.single()
            assertEquals(12L, comment.memberId)
            assertEquals(CommentWriterType.MEMBER, comment.writerType)
            val saved = repository.createComment(room, 9, "일반 댓글")
            assertEquals(31L, saved.commentId)
            assertNull(saved.aiReplyStatus)
        }
    }

    @Test
    fun rejectsAiQuestionInAPublicRoomBeforeSendingIt() = runTest {
        withAiPersonaMockApi({ error("Unexpected HTTP request") }) { ktorfit ->
            val repository = CommentRepositoryImpl(ktorfit.createCommentApi())

            assertFailsWith<IllegalArgumentException> {
                repository.createComment(CommentSpace.PublicRoom(7), 9, "질문", questionTargetAiParticipantId = 12)
            }
        }
    }

    private companion object {
        val club = CommentSpace.Group(7)
        const val MEMBER_COMMENT = """
            {"commentId":31,"memberId":12,"nickname":"독자","content":"일반 댓글",
            "createdAt":"2026-12-18T09:00:00","updatedAt":null,"mine":true,"likeCount":1,"likedByMe":true}
        """
        const val AI_QUESTION = """
            {"commentId":32,"memberId":12,"nickname":"독자","content":"질문",
            "createdAt":"2026-12-18T09:01:00","updatedAt":null,"mine":true,"likeCount":0,"likedByMe":false,
            "writerType":"MEMBER","questionTargetAiParticipantId":12,"questionTargetName":"설록 홈즈",
            "aiReplyStatus":"PENDING"}
        """
        val FAILED_QUESTION = AI_QUESTION.replace("PENDING", "FAILED")
        val REPLACEMENT_QUESTION = AI_QUESTION.replace("\"commentId\":32", "\"commentId\":34")
        const val AI_COMMENT = """
            {"commentId":33,"memberId":null,"nickname":"설록 홈즈","content":"답변",
            "createdAt":"2026-12-18T09:02:00","updatedAt":null,"mine":false,"likeCount":0,"likedByMe":false,
            "writerType":"AI","aiParticipantId":12,"profileImageUrl":"https://example.test/holmes"}
        """
    }
}

internal suspend fun TestScope.withAiPersonaMockApi(
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    block: suspend (Ktorfit) -> Unit,
) {
    val engine = MockEngine(
        MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        },
    )
    val client = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
    try {
        val ktorfit = Ktorfit.Builder()
            .baseUrl("https://example.test/")
            .httpClient(client)
            .converterFactories(ResponseConverterFactory())
            .build()
        block(ktorfit)
    } finally {
        client.close()
        engine.close()
    }
}

internal fun MockRequestHandleScope.respondJson(
    body: String,
    status: HttpStatusCode = HttpStatusCode.OK,
): HttpResponseData = respond(body, status, headersOf("Content-Type", "application/json"))
