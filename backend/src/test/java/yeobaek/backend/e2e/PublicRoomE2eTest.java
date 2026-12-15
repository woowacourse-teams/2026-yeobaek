package yeobaek.backend.e2e;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static yeobaek.backend.e2e.utils.BookE2eUtils.createBook;
import static yeobaek.backend.e2e.utils.E2eRequests.memberRequest;
import static yeobaek.backend.e2e.utils.MemberE2eUtils.createMember;
import static yeobaek.backend.e2e.utils.PublicRoomE2eUtils.findPublicRoomId;
import static yeobaek.backend.e2e.utils.PublicRoomE2eUtils.findPublicRoomReadingIds;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import yeobaek.backend.e2e.utils.ReadingIds;

class PublicRoomE2eTest extends E2eTest {

    @ParameterizedTest
    @ValueSource(strings = {"운수", "현진"})
    @DisplayName("제목이나 작가 이름으로 공개방을 검색해 방문하고 책 본문을 읽는다")
    void searchPublicRoomAndRead(String keyword) {
        long memberId = createMember(port, "공개방 검색 독자");
        String passageContent = "검색해서 찾은 공개방의 본문입니다.";
        long bookId = createBook(port, "운수 좋은 날", List.of("현진건", "현진영"), List.of(passageContent));
        createBook(port, "다른 책");

        // 제목 또는 작가 이름의 일부로 검색하고 결과에서 공개방을 선택한다
        long publicRoomId = memberRequest(port, memberId)
                .queryParam("keyword", keyword)
                .queryParam("sort", "MOST_VISITED")
                .when()
                .get("/api/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].book.bookId", equalTo(Math.toIntExact(bookId)))
                .body("publicRooms[0].book.title", equalTo("운수 좋은 날"))
                .body("publicRooms[0].book.authors", hasSize(2))
                .body("publicRooms[0].myProgress", nullValue())
                .extract().jsonPath().getLong("publicRooms[0].publicRoomId");

        // 검색과 정보 조회만으로는 방문 기록을 만들지 않는다
        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("book.bookId", equalTo(Math.toIntExact(bookId)))
                .body("lastVisitedAt", nullValue());

        visit(memberId, publicRoomId);

        // 검색 결과에서 선택한 공개방을 통해 본문을 읽는다
        memberRequest(port, memberId)
                .queryParam("from", 1)
                .queryParam("to", 1)
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("passages", hasSize(1))
                .body("passages[0].sentences[0].content", equalTo(passageContent));

        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].publicRoomId", equalTo(Math.toIntExact(publicRoomId)));
    }

    @Test
    @DisplayName("새로운 공개방에 처음 방문하고 책 본문을 읽는다")
    void visitNewPublicRoomAndRead() {
        String firstPassageContent = "첫 번째 문단입니다.";
        List<String> passageContents = List.of(
                firstPassageContent,
                "두 번째 문단입니다.",
                "세 번째 문단입니다.",
                "네 번째 문단입니다.");
        long memberId = createMember(port, "첫 방문 독자");
        long bookId = createBook(port, "첫 방문 공개방의 책", passageContents);

        // 처음 이용할 공개방을 전체 목록에서 선택한다
        long publicRoomId = memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].book.bookId", equalTo(Math.toIntExact(bookId)))
                .body("publicRooms[0].myProgress", nullValue())
                .extract().jsonPath().getLong("publicRooms[0].publicRoomId");

        // 선택한 공개방에 처음 방문한다
        memberRequest(port, memberId)
                .when()
                .post("/api/public-rooms/{publicRoomId}/visits", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(204)
                .body(equalTo(""));

        // 첫 방문한 공개방이 내 방문 목록에 추가됐는지 조회한다
        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].publicRoomId", equalTo(Math.toIntExact(publicRoomId)));

        // 공개방을 통해 책 본문을 읽는다
        memberRequest(port, memberId)
                .queryParam("from", 1)
                .queryParam("to", passageContents.size())
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("passages", hasSize(passageContents.size()))
                .body("passages[0].sequence", equalTo(1))
                .body("passages[0].sentences[0].content", equalTo(firstPassageContent));
    }

    @Test
    @DisplayName("이미 방문한 공개방으로 다시 돌아와 책 본문을 읽는다")
    void returnToVisitedPublicRoomAndRead() {
        String firstPassageContent = "첫 번째 문단입니다.";
        List<String> passageContents = List.of(
                firstPassageContent,
                "두 번째 문단입니다.",
                "세 번째 문단입니다.",
                "네 번째 문단입니다.");
        long memberId = createMember(port, "재방문 독자");
        createBook(port, "재방문 공개방의 책", passageContents);
        long publicRoomId = findPublicRoomId(port, memberId);
        // 공개방을 이전에 방문한 상태로 준비한다
        visit(memberId, publicRoomId);

        // 내 방문 목록에서 이전에 이용한 공개방을 찾는다
        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].publicRoomId", equalTo(Math.toIntExact(publicRoomId)))
                .body("publicRooms[0].lastVisitedAt", notNullValue());

        // 방문 목록에서 선택한 공개방에 다시 방문한다
        visit(memberId, publicRoomId);

        // 재방문한 공개방의 상세 정보를 조회한다
        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRoomId", equalTo(Math.toIntExact(publicRoomId)))
                .body("lastVisitedAt", notNullValue());

        // 재방문한 공개방을 통해 책 본문을 읽는다
        memberRequest(port, memberId)
                .queryParam("from", 1)
                .queryParam("to", 1)
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("passages", hasSize(1))
                .body("passages[0].sentences[0].content", equalTo(firstPassageContent));
    }

    @Test
    @DisplayName("정밀 저장한 공개방 위치를 상세로 조회하고 문단만 저장하면 문단 시작으로 복원한다")
    void readsPrecisePositionThenPassageStartFromDetail() {
        long memberId = createMember(port, "정밀 이어 읽기 독자");
        createBook(port, "정밀 위치를 저장할 책", List.of("첫 번째 문단입니다.", "두 번째 문단입니다."));
        long publicRoomId = findPublicRoomId(port, memberId);
        var body = memberRequest(port, memberId)
                .queryParam("from", 2)
                .queryParam("to", 2)
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .extract().jsonPath();
        long passageId = body.getLong("passages[0].passageId");
        long sentenceId = body.getLong("passages[0].sentences[0].sentenceId");

        memberRequest(port, memberId)
                .body(Map.of("passageId", passageId, "sentenceId", sentenceId, "characterOffset", 3))
                .when()
                .put("/api/v2/public-rooms/{publicRoomId}/progress", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200);

        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("myProgress.lastReadPassageSequence", equalTo(2))
                .body("myProgress.lastReadSentenceId", equalTo(Math.toIntExact(sentenceId)))
                .body("myProgress.lastReadCharacterOffset", equalTo(3))
                .body("myProgress.progressRate", equalTo(100))
                .body("myProgress.lastReadAt", notNullValue())
                .body("lastVisitedAt", nullValue());

        memberRequest(port, memberId)
                .body(Map.of("passageId", passageId))
                .when()
                .put("/api/public-rooms/{publicRoomId}/progress", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200);

        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("myProgress.lastReadPassageSequence", equalTo(2))
                .body("myProgress.lastReadSentenceId", equalTo(Math.toIntExact(sentenceId)))
                .body("myProgress.lastReadCharacterOffset", equalTo(0));
    }

    @Test
    @DisplayName("이미 이용한 공개방은 재방문 후에도 이전 진도율과 마지막 위치를 보존한다")
    void resumePublicRoomFromPreviousProgress() {
        String secondPassageContent = "두 번째 문단입니다.";
        List<String> passageContents = List.of(
                "첫 번째 문단입니다.",
                secondPassageContent,
                "세 번째 문단입니다.",
                "네 번째 문단입니다.");
        long memberId = createMember(port, "공개방 이어 읽기 독자");
        createBook(port, "이어 읽을 공개방의 책", passageContents);
        long publicRoomId = findPublicRoomId(port, memberId);
        // 이어 읽을 공개방에 방문한 상태로 준비한다
        visit(memberId, publicRoomId);
        ReadingIds reading = findPublicRoomReadingIds(port, memberId, publicRoomId);

        // 두 번째 문단까지 읽은 진도를 공개방에 저장한다
        memberRequest(port, memberId)
                .body(Map.of("passageId", reading.secondPassageId()))
                .when()
                .put("/api/public-rooms/{publicRoomId}/progress", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("lastReadPassageSequence", equalTo(2))
                .body("progressRate", equalTo(50));

        // 내 방문 목록에서 이전 진도율과 마지막 위치를 조회한다
        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms[0].myProgress.lastReadPassageSequence", equalTo(2))
                .body("publicRooms[0].myProgress.progressRate", equalTo(50));

        // 공개방 상세에서 이전 진도율과 마지막 위치를 조회한다
        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("myProgress.lastReadPassageSequence", equalTo(2))
                .body("myProgress.progressRate", equalTo(50));

        // 이전 진도가 있는 공개방에 다시 방문한다
        visit(memberId, publicRoomId);

        // 저장된 두 번째 문단부터 공개방 책 읽기를 이어간다
        memberRequest(port, memberId)
                .queryParam("from", 2)
                .queryParam("to", passageContents.size())
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("passages", hasSize(passageContents.size() - 1))
                .body("passages[0].sequence", equalTo(2))
                .body("passages[0].sentences[0].content", equalTo(secondPassageContent));

        // 재방문 뒤에도 이전 진도가 유지되는지 조회한다
        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("myProgress.lastReadPassageSequence", equalTo(2))
                .body("myProgress.progressRate", equalTo(50));
    }

    @Test
    @DisplayName("읽던 공개방의 도서가 삭제돼도 상세와 최근 읽기는 보존하고 본문과 목록에서는 제외한다")
    void keepDeletedBookInDetailAndRecentReading() {
        long memberId = createMember(port, "삭제 도서 독자");
        long bookId = createBook(port, "삭제할 공개방의 책", List.of("첫 문단", "마지막 문단"));
        long publicRoomId = findPublicRoomId(port, memberId);
        long availableBookId = createBook(port, "계속 이용할 수 있는 책");
        visit(memberId, publicRoomId);
        ReadingIds reading = findPublicRoomReadingIds(port, memberId, publicRoomId);

        memberRequest(port, memberId)
                .body(Map.of("passageId", reading.secondPassageId()))
                .when()
                .put("/api/public-rooms/{publicRoomId}/progress", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("lastReadPassageSequence", equalTo(2))
                .body("progressRate", equalTo(100));

        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/recent-reading")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("space.type", equalTo("PUBLIC_ROOM"))
                .body("space.publicRoomId", equalTo(Math.toIntExact(publicRoomId)))
                .body("space", not(hasKey("clubId")));

        memberRequest(port, memberId)
                .header("X-Admin-Token", "e2e-admin-token")
                .when()
                .delete("/api/admin/books/{bookId}", bookId)
                .then()
                .log().ifValidationFails()
                .statusCode(204);

        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms/{publicRoomId}", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("book.status", equalTo("DELETED"))
                .body("myProgress.lastReadPassageSequence", equalTo(2));

        memberRequest(port, memberId)
                .when()
                .get("/api/members/me/recent-reading")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("space.publicRoomId", equalTo(Math.toIntExact(publicRoomId)))
                .body("book.status", equalTo("DELETED"));

        memberRequest(port, memberId)
                .queryParam("from", 1)
                .queryParam("to", 2)
                .when()
                .get("/api/public-rooms/{publicRoomId}/passages", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(400)
                .body("code", equalTo("BOOK_NOT_AVAILABLE"));

        memberRequest(port, memberId)
                .when()
                .get("/api/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("publicRooms", hasSize(1))
                .body("publicRooms[0].book.bookId", equalTo(Math.toIntExact(availableBookId)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "RECENT"})
    @DisplayName("빈 문자열과 지원하지 않는 공개방 정렬은 INVALID_REQUEST로 거부한다")
    void rejectInvalidSort(String sort) {
        long memberId = createMember(port, "정렬 독자");

        memberRequest(port, memberId)
                .queryParam("sort", sort)
                .when()
                .get("/api/public-rooms")
                .then()
                .log().ifValidationFails()
                .statusCode(400)
                .body("code", equalTo("INVALID_REQUEST"));
    }

    private void visit(long memberId, long publicRoomId) {
        // 회원의 공개방 방문 기록을 남긴다
        memberRequest(port, memberId)
                .when()
                .post("/api/public-rooms/{publicRoomId}/visits", publicRoomId)
                .then()
                .log().ifValidationFails()
                .statusCode(204)
                .body(equalTo(""));
    }
}
