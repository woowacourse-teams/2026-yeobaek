package com.yeobaek

import com.yeobaek.data.api.createClubApi
import com.yeobaek.data.api.createCommentApi
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.data.repositoryImpl.remote.CommentRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.GroupRepositoryImpl
import com.yeobaek.feature.reader.model.toUiModel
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
