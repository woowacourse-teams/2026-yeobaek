package yeobaek.backend.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.MethodArgumentNotValidException;
import yeobaek.backend.book.domain.BookStatus;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.dto.ClubBookResponse;
import yeobaek.backend.club.dto.ClubCreateResponse;
import yeobaek.backend.club.dto.ClubDetailResponse;
import yeobaek.backend.club.dto.ClubDetailV2Response;
import yeobaek.backend.club.dto.ClubJoinResponse;
import yeobaek.backend.club.dto.ClubMemberResponse;
import yeobaek.backend.club.dto.ClubParticipantResponse;
import yeobaek.backend.club.dto.MyClubResponse;
import yeobaek.backend.club.dto.MyClubsResponse;
import yeobaek.backend.club.dto.MyDetailedProgressResponse;
import yeobaek.backend.club.dto.MyProgressResponse;
import yeobaek.backend.club.service.ClubService;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@WebMvcTest(ClubController.class)
class ClubControllerTest extends ControllerTest {

    @MockitoBean
    private ClubService clubService;

    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @Test
    @DisplayName("모임 생성 요청을 서비스에 전달하고 전체 응답 계약을 반환한다")
    void createClub() throws Exception {
        givenValidMember(1L);
        var response = new ClubCreateResponse(
                10L,
                "교환독서 1기",
                "A3F9KQ",
                new ClubBookResponse(5L, "운수 좋은 날", List.of("현진건"),
                        "https://covers.example/cover.jpg", 312, BookStatus.ACTIVE, List.of(), List.of()));
        given(clubService.create(1L, new ClubName("교환독서 1기"), 5L)).willReturn(response);

        mockMvc.perform(post("/api/clubs")
                        .header("X-Member-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"교환독서 1기","bookId":5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubId").value(10))
                .andExpect(jsonPath("$.name").value("교환독서 1기"))
                .andExpect(jsonPath("$.joinCode").value("A3F9KQ"))
                .andExpect(jsonPath("$.book").isMap())
                .andExpect(jsonPath("$.book.bookId").value(5))
                .andExpect(jsonPath("$.book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.book.authors").isArray())
                .andExpect(jsonPath("$.book.authors.length()").value(1))
                .andExpect(jsonPath("$.book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.book.coverImageUrl").value("https://covers.example/cover.jpg"))
                .andExpect(jsonPath("$.book.passageCount").value(312))
                .andExpect(jsonPath("$.book.status").value("ACTIVE"));

        verify(clubService, times(1)).create(1L, new ClubName("교환독서 1기"), 5L);
        verify(analyticsTracker, times(1)).track(1L, AnalyticsEvent.clubCreate(10L, 5L));
    }

    @Test
    @DisplayName("참여 코드를 서비스에 전달하고 모임 전체 계약을 반환한다")
    void joinClub() throws Exception {
        givenValidMember(2L);
        var response = new ClubJoinResponse(
                10L,
                "교환독서 1기",
                new ClubBookResponse(5L, "운수 좋은 날", List.of("현진건", "공동 저자"), null,
                        312, BookStatus.ACTIVE, List.of(), List.of()));
        given(clubService.join(2L, new JoinCode("A3F9KQ"))).willReturn(response);

        mockMvc.perform(post("/api/clubs/join")
                        .header("X-Member-Id", "2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"joinCode":"A3F9KQ"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubId").value(10))
                .andExpect(jsonPath("$.name").value("교환독서 1기"))
                .andExpect(jsonPath("$.book").isMap())
                .andExpect(jsonPath("$.book.bookId").value(5))
                .andExpect(jsonPath("$.book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.book.authors").isArray())
                .andExpect(jsonPath("$.book.authors.length()").value(2))
                .andExpect(jsonPath("$.book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.book.authors[1]").value("공동 저자"))
                .andExpect(jsonPath("$.book.coverImageUrl").value((Object) null))
                .andExpect(jsonPath("$.book.passageCount").value(312))
                .andExpect(jsonPath("$.book.status").value("ACTIVE"));

        verify(clubService, times(1)).join(2L, new JoinCode("A3F9KQ"));
        verify(analyticsTracker, times(1)).track(2L, AnalyticsEvent.clubJoin(10L, 5L));
    }

    @Test
    @DisplayName("모임 탈퇴 요청의 식별자를 서비스에 전달하고 본문 없이 응답한다")
    void leaveClub() throws Exception {
        givenValidMember(8L);

        mockMvc.perform(delete("/api/clubs/{clubId}/members/me", 10L)
                        .header("X-Member-Id", "8"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(clubService, times(1)).leave(8L, 10L);
        verify(analyticsTracker).track(8L, AnalyticsEvent.clubLeave(10L));
    }

    @Test
    @DisplayName("내 모임 목록의 중첩 객체와 nullable 필드를 모두 반환한다")
    void findMyClubs() throws Exception {
        givenValidMember(3L);
        var lastReadAt = LocalDateTime.of(2026, 8, 5, 14, 30);
        var book = new ClubBookResponse(5L, "운수 좋은 날", List.of("현진건"), null,
                312, BookStatus.ACTIVE, List.of(), List.of());
        var response = new MyClubsResponse(List.of(
                new MyClubResponse(10L, "교환독서 1기", 4, book,
                        new MyProgressResponse(42, 13, lastReadAt)),
                new MyClubResponse(11L, "아직 읽기 전", 1, book, null)));
        given(clubService.findMyClubs(3L)).willReturn(response);

        mockMvc.perform(get("/api/clubs")
                        .header("X-Member-Id", "3"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubs").isArray())
                .andExpect(jsonPath("$.clubs.length()").value(2))
                .andExpect(jsonPath("$.clubs[0].clubId").value(10))
                .andExpect(jsonPath("$.clubs[0].name").value("교환독서 1기"))
                .andExpect(jsonPath("$.clubs[0].memberCount").value(4))
                .andExpect(jsonPath("$.clubs[0].book").isMap())
                .andExpect(jsonPath("$.clubs[0].book.bookId").value(5))
                .andExpect(jsonPath("$.clubs[0].book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.clubs[0].book.authors").isArray())
                .andExpect(jsonPath("$.clubs[0].book.authors.length()").value(1))
                .andExpect(jsonPath("$.clubs[0].book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.clubs[0].book.coverImageUrl").value((Object) null))
                .andExpect(jsonPath("$.clubs[0].book.passageCount").value(312))
                .andExpect(jsonPath("$.clubs[0].book.status").value("ACTIVE"))
                .andExpect(jsonPath("$.clubs[0].myProgress").isMap())
                .andExpect(jsonPath("$.clubs[0].myProgress.lastReadPassageSequence").value(42))
                .andExpect(jsonPath("$.clubs[0].myProgress.progressRate").value(13))
                .andExpect(jsonPath("$.clubs[0].myProgress.lastReadAt").value("2026-08-05T14:30:00"))
                .andExpect(jsonPath("$.clubs[1].clubId").value(11))
                .andExpect(jsonPath("$.clubs[1].name").value("아직 읽기 전"))
                .andExpect(jsonPath("$.clubs[1].memberCount").value(1))
                .andExpect(jsonPath("$.clubs[1].book").isMap())
                .andExpect(jsonPath("$.clubs[1].book.bookId").value(5))
                .andExpect(jsonPath("$.clubs[1].book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.clubs[1].book.authors").isArray())
                .andExpect(jsonPath("$.clubs[1].book.authors.length()").value(1))
                .andExpect(jsonPath("$.clubs[1].book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.clubs[1].book.coverImageUrl").value((Object) null))
                .andExpect(jsonPath("$.clubs[1].book.passageCount").value(312))
                .andExpect(jsonPath("$.clubs[1].book.status").value("ACTIVE"))
                .andExpect(jsonPath("$.clubs[1].myProgress").value((Object) null));

        verify(clubService, times(1)).findMyClubs(3L);
        verify(analyticsTracker).track(3L, AnalyticsEvent.clubsView(2));
    }

    @Test
    @DisplayName("모임 상세 v1은 정밀 진도와 회원 목록을 반환한다")
    void findClubDetail() throws Exception {
        givenValidMember(4L);
        var lastReadAt = LocalDateTime.of(2026, 8, 6, 9, 15);
        var response = new ClubDetailResponse(
                10L,
                "교환독서 1기",
                "A3F9KQ",
                new ClubBookResponse(5L, "운수 좋은 날", List.of("현진건"), null, 312, BookStatus.ACTIVE, List.of(), List.of()),
                new MyDetailedProgressResponse(42, 5012L, 7, 13, lastReadAt),
                List.of(
                        new ClubMemberResponse(4L, "민서", true, false),
                        new ClubMemberResponse(8L, "지수", false, true)));
        given(clubService.findDetail(4L, 10L)).willReturn(response);

        mockMvc.perform(get("/api/clubs/{clubId}", 10L)
                        .header("X-Member-Id", "4"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubId").value(10))
                .andExpect(jsonPath("$.name").value("교환독서 1기"))
                .andExpect(jsonPath("$.joinCode").value("A3F9KQ"))
                .andExpect(jsonPath("$.book").isMap())
                .andExpect(jsonPath("$.book.bookId").value(5))
                .andExpect(jsonPath("$.book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.book.authors").isArray())
                .andExpect(jsonPath("$.book.authors.length()").value(1))
                .andExpect(jsonPath("$.book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.book.coverImageUrl").value((Object) null))
                .andExpect(jsonPath("$.book.passageCount").value(312))
                .andExpect(jsonPath("$.book.status").value("ACTIVE"))
                .andExpect(jsonPath("$.myProgress").isMap())
                .andExpect(jsonPath("$.myProgress.lastReadPassageSequence").value(42))
                .andExpect(jsonPath("$.myProgress.lastReadSentenceId").value(5012))
                .andExpect(jsonPath("$.myProgress.lastReadCharacterOffset").value(7))
                .andExpect(jsonPath("$.myProgress.progressRate").value(13))
                .andExpect(jsonPath("$.myProgress.lastReadAt").value("2026-08-06T09:15:00"))
                .andExpect(jsonPath("$.members").isArray())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].memberId").value(4))
                .andExpect(jsonPath("$.members[0].nickname").value("민서"))
                .andExpect(jsonPath("$.members[0].mine").value(true))
                .andExpect(jsonPath("$.members[0].blocked").value(false))
                .andExpect(jsonPath("$.members[0].type").doesNotExist())
                .andExpect(jsonPath("$.members[0].aiParticipantId").doesNotExist())
                .andExpect(jsonPath("$.members[0].profileImageUrl").doesNotExist())
                .andExpect(jsonPath("$.members[1].memberId").value(8))
                .andExpect(jsonPath("$.members[1].nickname").value("지수"))
                .andExpect(jsonPath("$.members[1].mine").value(false))
                .andExpect(jsonPath("$.members[1].blocked").value(true));

        verify(clubService, times(1)).findDetail(4L, 10L);
        verify(analyticsTracker).track(4L,
                AnalyticsEvent.clubView(10L, 5L, 2, 13, "ACTIVE"));
    }

    @Test
    @DisplayName("모임 상세 v2는 정밀 진도와 회원·AI 참여자 목록을 반환한다")
    void findClubDetailV2() throws Exception {
        long memberId = 4L;
        long clubId = 10L;
        long bookId = 5L;
        long aiParticipantId = 12L;
        int passageCount = 312;
        var lastReadAt = LocalDateTime.of(2026, 8, 6, 9, 15);

        givenValidMember(memberId);
        var response = new ClubDetailV2Response(clubId, "독서 모임", "A3F9KQ",
                new ClubBookResponse(bookId, "운수 좋은 날", List.of("현진건"), null, passageCount,
                        BookStatus.ACTIVE, List.of(), List.of()),
                new MyDetailedProgressResponse(42, 5012L, 7, 13, lastReadAt),
                List.of(new ClubParticipantResponse(memberId, "민서", true, false, "MEMBER", null, null),
                        new ClubParticipantResponse(null, "독서 친구", false, false, "AI", aiParticipantId,
                                "https://images.test/ai-profile")));
        given(clubService.findDetailV2(memberId, clubId)).willReturn(response);

        mockMvc.perform(get("/api/v2/clubs/{clubId}", clubId).header("X-Member-Id", String.valueOf(memberId)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.name").value("독서 모임"))
                .andExpect(jsonPath("$.joinCode").value("A3F9KQ"))
                .andExpect(jsonPath("$.book.bookId").value(bookId))
                .andExpect(jsonPath("$.book.title").value("운수 좋은 날"))
                .andExpect(jsonPath("$.book.authors[0]").value("현진건"))
                .andExpect(jsonPath("$.book.coverImageUrl").value((Object) null))
                .andExpect(jsonPath("$.book.passageCount").value(passageCount))
                .andExpect(jsonPath("$.book.status").value("ACTIVE"))
                .andExpect(jsonPath("$.book.genres").isEmpty())
                .andExpect(jsonPath("$.book.hashtags").isEmpty())
                .andExpect(jsonPath("$.myProgress").isMap())
                .andExpect(jsonPath("$.myProgress.lastReadPassageSequence").value(42))
                .andExpect(jsonPath("$.myProgress.lastReadSentenceId").value(5012))
                .andExpect(jsonPath("$.myProgress.lastReadCharacterOffset").value(7))
                .andExpect(jsonPath("$.myProgress.progressRate").value(13))
                .andExpect(jsonPath("$.myProgress.lastReadAt").value("2026-08-06T09:15:00"))
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].memberId").value(memberId))
                .andExpect(jsonPath("$.members[0].nickname").value("민서"))
                .andExpect(jsonPath("$.members[0].mine").value(true))
                .andExpect(jsonPath("$.members[0].blocked").value(false))
                .andExpect(jsonPath("$.members[0].type").value("MEMBER"))
                .andExpect(jsonPath("$.members[0].aiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.members[0].profileImageUrl").value((Object) null))
                .andExpect(jsonPath("$.members[1].memberId").value((Object) null))
                .andExpect(jsonPath("$.members[1].nickname").value("독서 친구"))
                .andExpect(jsonPath("$.members[1].mine").value(false))
                .andExpect(jsonPath("$.members[1].blocked").value(false))
                .andExpect(jsonPath("$.members[1].type").value("AI"))
                .andExpect(jsonPath("$.members[1].aiParticipantId").value(aiParticipantId))
                .andExpect(jsonPath("$.members[1].profileImageUrl").value("https://images.test/ai-profile"));

        verify(clubService, times(1)).findDetailV2(memberId, clubId);
        verify(analyticsTracker).track(memberId, AnalyticsEvent.clubView(clubId, bookId, 2, 13, "ACTIVE"));
    }

    @Test
    @DisplayName("모임 상세 v2의 진도가 없으면 JSON null을 반환하고 진도율 없이 조회 이벤트를 기록한다")
    void findClubDetailV2WithoutProgress() throws Exception {
        givenValidMember(4L);
        var response = new ClubDetailV2Response(10L, "독서 모임", "A3F9KQ",
                new ClubBookResponse(5L, "운수 좋은 날", List.of("현진건"), null, 312,
                        BookStatus.ACTIVE, List.of(), List.of()),
                null,
                List.of(new ClubParticipantResponse(4L, "민서", true, false, "MEMBER", null, null)));
        given(clubService.findDetailV2(4L, 10L)).willReturn(response);

        mockMvc.perform(get("/api/v2/clubs/{clubId}", 10L).header("X-Member-Id", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myProgress").value((Object) null));

        verify(clubService, times(1)).findDetailV2(4L, 10L);
        verify(analyticsTracker).track(4L, AnalyticsEvent.clubView(10L, 5L, 1, null, "ACTIVE"));
    }

    @Test
    @DisplayName("모임 생성 본문이 없으면 서비스를 호출하지 않는다")
    void rejectMissingCreateBody() throws Exception {
        givenValidMember(5L);

        mockMvc.perform(post("/api/clubs")
                        .header("X-Member-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(result -> assertInstanceOf(
                        HttpMessageNotReadableException.class,
                        result.getResolvedException()));

        verifyNoInteractions(clubService);
        verifyNoInteractions(analyticsTracker);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"bookId\":5}",
            "{\"name\":null,\"bookId\":5}",
            "{\"name\":\"교환독서 1기\"}",
            "{\"name\":\"교환독서 1기\",\"bookId\":null}"
    })
    @DisplayName("모임 생성 필수 필드가 누락되거나 null이면 서비스를 호출하지 않는다")
    void rejectMissingOrNullCreateField(String content) throws Exception {
        givenValidMember(5L);

        mockMvc.perform(post("/api/clubs")
                        .header("X-Member-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(content))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).isInstanceOfAny(
                        MethodArgumentNotValidException.class, HttpMessageNotReadableException.class));

        verifyNoInteractions(clubService);
    }

    @Test
    @DisplayName("모임 참여 본문이 없으면 서비스를 호출하지 않는다")
    void rejectMissingJoinBody() throws Exception {
        givenValidMember(6L);

        mockMvc.perform(post("/api/clubs/join")
                        .header("X-Member-Id", "6")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(result -> assertInstanceOf(
                        HttpMessageNotReadableException.class,
                        result.getResolvedException()));

        verifyNoInteractions(clubService);
        verifyNoInteractions(analyticsTracker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"joinCode\":null}"})
    @DisplayName("필수 참여 코드가 누락되거나 null이면 서비스를 호출하지 않는다")
    void rejectMissingOrNullJoinCode(String content) throws Exception {
        givenValidMember(6L);

        mockMvc.perform(post("/api/clubs/join")
                        .header("X-Member-Id", "6")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(content))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).isInstanceOfAny(
                        MethodArgumentNotValidException.class, HttpMessageNotReadableException.class));

        verifyNoInteractions(clubService);
    }

    @Test
    @DisplayName("서비스 예외를 변경하지 않고 전파한다")
    void propagateServiceException() throws Exception {
        givenValidMember(7L);
        var serviceException = new ForbiddenException(
                ErrorCode.NOT_CLUB_MEMBER,
                "모임에 참여 중인 회원만 상세 정보를 조회할 수 있습니다: clubId=999");
        given(clubService.findDetail(7L, 999L)).willThrow(serviceException);

        var result = mockMvc.perform(get("/api/clubs/{clubId}", 999L)
                        .header("X-Member-Id", "7"))
                .andReturn();

        assertSame(serviceException, result.getResolvedException(),
                "컨트롤러는 서비스 예외 인스턴스를 변경하지 않아야 한다");
        verify(clubService, times(1)).findDetail(7L, 999L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":null}", "{\"name\":\" \"}"})
    @DisplayName("name VO를 만들 수 없는 요청은 서비스 호출 전에 거부한다")
    void rejectInvalidNameOnPost(String body) throws Exception {
        givenValidMember(1L);

        mockMvc.perform(post("/api/clubs")
                        .header("X-Member-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertInstanceOf(
                        HttpMessageNotReadableException.class, result.getResolvedException()));

        verifyNoInteractions(clubService, analyticsTracker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"joinCode\":null}", "{\"joinCode\":\" \"}", "{\"joinCode\":\"invalid\"}"})
    @DisplayName("joinCode VO를 만들 수 없는 요청은 서비스 호출 전에 거부한다")
    void rejectInvalidJoinCodeOnPost(String body) throws Exception {
        givenValidMember(1L);

        mockMvc.perform(post("/api/clubs/join")
                        .header("X-Member-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertInstanceOf(
                        HttpMessageNotReadableException.class, result.getResolvedException()));

        verifyNoInteractions(clubService, analyticsTracker);
    }
}
