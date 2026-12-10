package yeobaek.backend.e2e;

import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static yeobaek.backend.e2e.utils.BookE2eUtils.createBook;
import static yeobaek.backend.e2e.utils.ClubE2eUtils.createClub;
import static yeobaek.backend.e2e.utils.ClubE2eUtils.findClubReadingIds;
import static yeobaek.backend.e2e.utils.ClubE2eUtils.joinClub;
import static yeobaek.backend.e2e.utils.E2eRequests.memberRequest;
import static yeobaek.backend.e2e.utils.MemberE2eUtils.createMember;

import com.sun.net.httpserver.HttpServer;
import io.restassured.RestAssured;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import yeobaek.backend.e2e.utils.ReadingIds;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

class AiReplyE2eTest extends E2eTest {

    private static final String FAILURE_QUESTION = "외부 호출 실패 시나리오";
    private static final String WAITING_QUESTION = "답변을 기다리는 다른 모임 회원";
    private static final CountDownLatch REPLY_REQUESTED = new CountDownLatch(1);
    private static final CountDownLatch RELEASE_REPLY = new CountDownLatch(1);
    private static HttpServer provider;

    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @DynamicPropertySource
    static void configureProvider(DynamicPropertyRegistry properties) throws IOException {
        provider = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        provider.createContext("/v1/responses", exchange -> {
            try (exchange) {
                var prompt = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (prompt.contains(FAILURE_QUESTION)) {
                    exchange.sendResponseHeaders(429, -1);
                    return;
                }
                if (prompt.contains(WAITING_QUESTION)) {
                    REPLY_REQUESTED.countDown();
                    try {
                        if (!RELEASE_REPLY.await(10, TimeUnit.SECONDS)) {
                            exchange.sendResponseHeaders(503, -1);
                            return;
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
                }
                byte[] response = """
                        {"status":"completed","output":[{"type":"message","content":[
                          {"type":"output_text","text":"문단을 함께 읽어볼까요?"}
                        ]}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        provider.start();
        properties.add("yeobaek.ai.worker-enabled", () -> "true");
        properties.add("yeobaek.ai.openai-api-key", () -> "test-key");
        properties.add("yeobaek.ai.openai-base-url", () -> "http://localhost:" + provider.getAddress().getPort());
    }

    @AfterAll
    static void stopProvider() {
        if (provider != null) {
            provider.stop(0);
        }
    }

    @Test
    @DisplayName("질문에 대한 AI 답변을 조회하면 읽음으로 기록되고 댓글 목록에서도 같은 답변을 볼 수 있다")
    void findsPublishedReplyInTheCommentListAfterReadingIt() {
        long memberId = createMember(port, "독자");
        long bookId = createBook(port, "페르소나 테스트 도서");
        long clubId = createClub(port, memberId, bookId, "독서 모임").clubId();
        ReadingIds reading = findClubReadingIds(port, memberId, clubId);
        long sentenceId = reading.sentenceId();
        long participantId = invite(memberId, clubId);

        int questionId = ask(memberId, clubId, sentenceId, participantId, "이 문장에 어떤 의미가 있나요?");

        int replyId = memberRequest(port, memberId)
                .get("/api/clubs/{clubId}/comments/{questionId}/ai-reply", clubId, questionId)
                .then().log().ifValidationFails().statusCode(200)
                .body("content", equalTo("문단을 함께 읽어볼까요?"))
                .body("writerType", equalTo("AI"))
                .extract().jsonPath().getInt("commentId");

        verify(analyticsTracker, timeout(2_000)).track(memberId, new AnalyticsEvent("backend_ai_reply_view", Map.of(
                "club_id", clubId, "question_comment_id", (long) questionId, "reply_comment_id", (long) replyId)));

        memberRequest(port, memberId)
                .queryParam("currentPassageId", reading.secondPassageId())
                .get("/api/v2/clubs/{clubId}/comments/new-count", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .body("newCommentCount", equalTo(0));

        memberRequest(port, memberId)
                .post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views", clubId, sentenceId)
                .then().log().ifValidationFails().statusCode(200)
                .body("comments.commentId", hasItem(replyId));
    }

    @Test
    @DisplayName("모임 회원은 댓글 목록에서 답변 대기 중인 질문을 찾아 답변을 조회하고 본인의 읽음 상태에 반영한다")
    void anotherMemberFindsWaitingQuestionAndReadsItsReply() throws InterruptedException {
        long writerId = createMember(port, "질문 작성자");
        long readerId = createMember(port, "답변을 기다리는 회원");
        long bookId = createBook(port, "함께 답변을 읽는 도서");
        var club = createClub(port, writerId, bookId, "함께 답변을 읽는 모임");
        long clubId = club.clubId();
        joinClub(port, readerId, club.joinCode());
        ReadingIds reading = findClubReadingIds(port, readerId, clubId);
        long participantId = invite(writerId, clubId);
        int questionId = ask(writerId, clubId, reading.sentenceId(), participantId, WAITING_QUESTION);

        try {
            assertThat(REPLY_REQUESTED.await(5, TimeUnit.SECONDS)).isTrue();

            memberRequest(port, readerId)
                    .post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views",
                            clubId, reading.sentenceId())
                    .then().log().ifValidationFails().statusCode(200)
                    .body("comments[0].commentId", equalTo(questionId))
                    .body("comments[0].aiReplyStatus", equalTo("PENDING"));
        } finally {
            RELEASE_REPLY.countDown();
        }

        memberRequest(port, readerId)
                .get("/api/clubs/{clubId}/comments/{questionId}/ai-reply", clubId, questionId)
                .then().log().ifValidationFails().statusCode(200)
                .body("content", equalTo("문단을 함께 읽어볼까요?"));

        memberRequest(port, readerId)
                .queryParam("currentPassageId", reading.secondPassageId())
                .get("/api/v2/clubs/{clubId}/comments/new-count", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .body("newCommentCount", equalTo(0));

        memberRequest(port, writerId)
                .queryParam("currentPassageId", reading.secondPassageId())
                .get("/api/v2/clubs/{clubId}/comments/new-count", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .body("newCommentCount", equalTo(1));
    }

    @Test
    @DisplayName("질문 작성자를 차단한 모임 회원은 해당 질문의 AI 답변을 조회할 수 없다")
    void memberWhoBlockedQuestionWriterCannotReadReply() {
        long writerId = createMember(port, "차단 대상 질문 작성자");
        long readerId = createMember(port, "질문 작성자를 차단한 회원");
        long bookId = createBook(port, "차단된 질문 검증 도서");
        var club = createClub(port, writerId, bookId, "질문 공개 범위 검증 모임");
        joinClub(port, readerId, club.joinCode());
        long sentenceId = findClubReadingIds(port, writerId, club.clubId()).sentenceId();
        long participantId = invite(writerId, club.clubId());
        int questionId = ask(writerId, club.clubId(), sentenceId, participantId, "이 질문은 차단 후 보이지 않아요");

        memberRequest(port, readerId)
                .put("/api/members/me/blocks/{memberId}", writerId)
                .then().log().ifValidationFails().statusCode(204);

        memberRequest(port, readerId)
                .get("/api/clubs/{clubId}/comments/{questionId}/ai-reply", club.clubId(), questionId)
                .then().log().ifValidationFails().statusCode(400)
                .body("code", equalTo("AI_REPLY_JOB_NOT_FOUND"));
    }

    /**
     * 목적: 외부 AI 호출이 실패해도 접수한 질문을 보존하고 실패 결과를 조회할 수 있게 한다.
     * 방법: 외부 API의 오류 응답 후 답변 조회와 댓글 재조회로 실패 상태 및 질문 보존을 확인한다.
     * 근거: backend/docs/비기능_요구사항.md, docs/API.md의 질문하고 답변 받기 계약
     */
    @Test
    @DisplayName("답변 생성 실패를 조회한 뒤에도 질문 댓글이 남아 있다")
    void reportsProviderFailureAndKeepsTheQuestion() {
        long memberId = createMember(port, "질문한 독자");
        long bookId = createBook(port, "실패 검증 도서");
        long clubId = createClub(port, memberId, bookId, "실패 검증 모임").clubId();
        long sentenceId = findClubReadingIds(port, memberId, clubId).sentenceId();
        long participantId = invite(memberId, clubId);

        int questionId = ask(memberId, clubId, sentenceId, participantId, FAILURE_QUESTION);

        memberRequest(port, memberId)
                .get("/api/clubs/{clubId}/comments/{questionId}/ai-reply", clubId, questionId)
                .then().log().ifValidationFails().statusCode(400)
                .body("code", equalTo("AI_REPLY_FAILED"));

        memberRequest(port, memberId)
                .post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views", clubId, sentenceId)
                .then().log().ifValidationFails().statusCode(200)
                .body("comments.commentId", hasItem(questionId))
                .body("comments[0].aiReplyStatus", equalTo("FAILED"));
    }

    @Test
    @DisplayName("AI를 초대한 모임도 기존 상세 응답에는 회원만 기존 형태로 포함한다")
    void keepsLegacyClubDetailCompatibleAfterInvitingAi() {
        long memberId = createMember(port, "기존 앱 회원");
        long bookId = createBook(port, "모임 호환성 검증 도서");
        long clubId = createClub(port, memberId, bookId, "모임 호환성 검증").clubId();
        invite(memberId, clubId);

        List<Map<String, Object>> members = memberRequest(port, memberId)
                .get("/api/clubs/{clubId}", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .extract().jsonPath().getList("members");

        assertThat(members).singleElement().satisfies(member -> {
            assertThat(member).containsEntry("memberId", (int) memberId);
            assertThat(member.keySet()).containsExactlyInAnyOrder("memberId", "nickname", "mine", "blocked");
        });
    }

    @Test
    @DisplayName("AI 답변이 게시된 문장도 기존 댓글 상세에서는 회원 댓글만 기존 형태로 조회된다")
    void keepsLegacyCommentDetailCompatibleAfterAiReplyIsPublished() {
        long memberId = createMember(port, "기존 앱 독자");
        long bookId = createBook(port, "기존 앱 검증 도서");
        long clubId = createClub(port, memberId, bookId, "기존 앱 모임").clubId();
        long sentenceId = findClubReadingIds(port, memberId, clubId).sentenceId();
        long participantId = invite(memberId, clubId);
        int questionId = ask(memberId, clubId, sentenceId, participantId, "기존 앱에서도 질문을 볼 수 있나요?");

        memberRequest(port, memberId)
                .get("/api/clubs/{clubId}/comments/{questionId}/ai-reply", clubId, questionId)
                .then().log().ifValidationFails().statusCode(200);

        List<Map<String, Object>> comments = memberRequest(port, memberId)
                .post("/api/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views", clubId, sentenceId)
                .then().log().ifValidationFails().statusCode(200)
                .extract().jsonPath().getList("comments");

        assertThat(comments).singleElement().satisfies(comment -> {
            assertThat(comment).containsEntry("commentId", questionId).containsEntry("memberId", (int) memberId);
            assertThat(comment.keySet()).containsExactlyInAnyOrder("commentId", "memberId", "nickname", "content",
                    "createdAt", "updatedAt", "mine", "likeCount", "likedByMe");
        });
    }

    private int ask(long memberId, long clubId, long sentenceId, long participantId, String content) {
        return memberRequest(port, memberId)
                .body(Map.of("content", content, "questionTargetAiParticipantId", participantId))
                .post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comments", clubId, sentenceId)
                .then().log().ifValidationFails().statusCode(201)
                .extract().jsonPath().getInt("commentId");
    }

    private long invite(long memberId, long clubId) {
        long personaId = RestAssured.given().baseUri("http://localhost").port(port).contentType(JSON)
                .header("X-Admin-Token", "e2e-admin-token")
                .body(Map.of("name", "독서 친구", "instructions", "질문에 친절히 답하세요.",
                        "profileImageKey", "yeobaek/profiles/ai-personas/12345678-1234-1234-1234-123456789abc"))
                .post("/api/admin/ai-personas")
                .then().log().ifValidationFails().statusCode(201)
                .extract().jsonPath().getLong("personaId");
        return memberRequest(port, memberId)
                .body(Map.of("personaId", personaId))
                .post("/api/clubs/{clubId}/ai-participants", clubId)
                .then().log().ifValidationFails().statusCode(201)
                .extract().jsonPath().getLong("aiParticipantId");
    }
}
