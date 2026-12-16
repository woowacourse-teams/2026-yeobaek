package yeobaek.backend.e2e;

import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static yeobaek.backend.e2e.utils.BookE2eUtils.createBook;
import static yeobaek.backend.e2e.utils.ClubE2eUtils.createClub;
import static yeobaek.backend.e2e.utils.E2eRequests.memberRequest;
import static yeobaek.backend.e2e.utils.MemberE2eUtils.createMember;

import com.sun.net.httpserver.HttpServer;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

class AiAutoCommentE2eTest extends E2eTest {

    private static final String AUTO_COMMENT = "이 문단에서 가장 마음에 남는 장면은 무엇인가요?";
    private static final int FIRST_SENTENCE_NUMBER = 1;
    private static final String PROVIDER_RESPONSE = """
            {"status":"completed","output":[{"type":"message","content":[
              {"type":"output_text","text":"{\\"sentenceNumber\\":{sentenceNumber},\\"content\\":\\"{content}\\"}"}
            ]}]}
            """.replace("{sentenceNumber}", String.valueOf(FIRST_SENTENCE_NUMBER)).replace("{content}", AUTO_COMMENT);
    private static final int ONE_SEGMENT_CHARACTER_COUNT = 1500;
    private static final Duration WAIT_LIMIT = Duration.ofSeconds(15);
    private static HttpServer provider;

    @DynamicPropertySource
    static void configureProvider(DynamicPropertyRegistry properties) throws IOException {
        provider = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        provider.createContext("/v1/responses", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] response = PROVIDER_RESPONSE.getBytes(StandardCharsets.UTF_8);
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
    @DisplayName("초대한 AI는 책 처음 두 구간에, 진도를 갱신하면 그 다음 두 구간에 댓글을 하나씩 남긴다")
    void commentsAheadOfReadersOnInviteAndProgress() throws InterruptedException {
        long memberId = createMember(port, "자동 댓글 독자");
        long bookId = createBook(port, "자동 댓글 도서", List.of(
                oneSegmentPassage("첫 문단"),
                oneSegmentPassage("둘째 문단"),
                oneSegmentPassage("셋째 문단"),
                oneSegmentPassage("넷째 문단")));
        long clubId = createClub(port, memberId, bookId, "자동 댓글 모임").clubId();
        List<Long> passageIds = passageIds(memberId, clubId);
        List<Long> sentenceIds = sentenceIds(memberId, clubId);

        invite(memberId, clubId);

        assertThat(List.of(
                awaitAiComments(memberId, clubId, sentenceIds.get(0)),
                awaitAiComments(memberId, clubId, sentenceIds.get(1)),
                aiComments(memberId, clubId, sentenceIds.get(2))))
                .containsExactly(List.of(AUTO_COMMENT), List.of(AUTO_COMMENT), List.of());

        memberRequest(port, memberId)
                .body(Map.of("passageId", passageIds.get(1)))
                .put("/api/clubs/{clubId}/progress", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .body("lastReadPassageSequence", equalTo(2));

        assertThat(List.of(
                awaitAiComments(memberId, clubId, sentenceIds.get(2)),
                awaitAiComments(memberId, clubId, sentenceIds.get(3)),
                aiComments(memberId, clubId, sentenceIds.get(0))))
                .containsExactly(List.of(AUTO_COMMENT), List.of(AUTO_COMMENT), List.of(AUTO_COMMENT));
    }

    private String oneSegmentPassage(String label) {
        return label + " " + "가".repeat(ONE_SEGMENT_CHARACTER_COUNT);
    }

    private List<String> awaitAiComments(long memberId, long clubId, long sentenceId) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT_LIMIT.toNanos();
        List<String> comments = aiComments(memberId, clubId, sentenceId);
        while (comments.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            comments = aiComments(memberId, clubId, sentenceId);
        }
        return comments;
    }

    private List<String> aiComments(long memberId, long clubId, long sentenceId) {
        return memberRequest(port, memberId)
                .post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views", clubId, sentenceId)
                .then().log().ifValidationFails().statusCode(200)
                .extract().jsonPath().getList("comments.findAll { it.writerType == 'AI' }.content", String.class);
    }

    private List<Long> passageIds(long memberId, long clubId) {
        return passages(memberId, clubId).getList("passages.passageId", Long.class);
    }

    private List<Long> sentenceIds(long memberId, long clubId) {
        return passages(memberId, clubId).getList("passages.collect { it.sentences[0].sentenceId }", Long.class);
    }

    private JsonPath passages(long memberId, long clubId) {
        return memberRequest(port, memberId)
                .queryParam("from", 1)
                .queryParam("to", 4)
                .get("/api/clubs/{clubId}/passages", clubId)
                .then().log().ifValidationFails().statusCode(200)
                .extract().jsonPath();
    }

    private void invite(long memberId, long clubId) {
        long personaId = RestAssured.given().baseUri("http://localhost").port(port).contentType(JSON)
                .header("X-Admin-Token", "e2e-admin-token")
                .body(Map.of("name", "독서 친구", "instructions", "독자에게 질문을 건네세요.",
                        "profileImageKey", "yeobaek/book-covers/ai-personas/12345678-1234-1234-1234-123456789abc"))
                .post("/api/admin/ai-personas")
                .then().log().ifValidationFails().statusCode(201)
                .extract().jsonPath().getLong("personaId");
        memberRequest(port, memberId)
                .body(Map.of("personaId", personaId))
                .post("/api/clubs/{clubId}/ai-participants", clubId)
                .then().log().ifValidationFails().statusCode(201);
    }
}
