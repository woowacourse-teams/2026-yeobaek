package yeobaek.backend.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentSegmentsResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthDetailResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthlyOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderOpeningResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderStateResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProvidersResponse;
import yeobaek.backend.admin.dto.AdminDashboardBookResponse;
import yeobaek.backend.admin.dto.AdminDashboardBooksResponse;
import yeobaek.backend.admin.dto.AdminDashboardClubCountDistributionResponse;
import yeobaek.backend.admin.dto.AdminDashboardClubResponse;
import yeobaek.backend.admin.dto.AdminDashboardClubsResponse;
import yeobaek.backend.admin.dto.AdminDashboardMemberResponse;
import yeobaek.backend.admin.dto.AdminDashboardMembersResponse;
import yeobaek.backend.admin.service.AdminAiProviderDashboardService;
import yeobaek.backend.admin.service.AdminBookDashboardService;
import yeobaek.backend.admin.service.AdminClubDashboardService;
import yeobaek.backend.admin.service.AdminMemberDashboardService;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.book.domain.BookStatus;
import yeobaek.backend.support.ControllerTest;

@WebMvcTest(AdminDashboardController.class)
@TestPropertySource(properties = "admin.token=controller-test-token")
class AdminDashboardControllerTest extends ControllerTest {

    @MockitoBean
    private AdminClubDashboardService adminClubDashboardService;

    @MockitoBean
    private AdminBookDashboardService adminBookDashboardService;

    @MockitoBean
    private AdminMemberDashboardService adminMemberDashboardService;

    @MockitoBean
    private AdminAiProviderDashboardService adminAiProviderDashboardService;

    @Test
    @DisplayName("모임 대시보드의 전체 응답 계약을 반환한다")
    void findClubsWithMemberAndCommentCounts() throws Exception {
        var response = new AdminDashboardClubsResponse(List.of(
                new AdminDashboardClubResponse(1L, "함께 읽기", 2L, "여백", BookStatus.DELETED, 3L, 4L)));
        given(adminClubDashboardService.findClubsWithMemberAndCommentCounts()).willReturn(response);

        mockMvc.perform(get("/api/admin/dashboard/clubs")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.clubs").isArray())
                .andExpect(jsonPath("$.clubs.length()").value(1))
                .andExpect(jsonPath("$.clubs[0].clubId").value(1))
                .andExpect(jsonPath("$.clubs[0].name").value("함께 읽기"))
                .andExpect(jsonPath("$.clubs[0].bookId").value(2))
                .andExpect(jsonPath("$.clubs[0].bookTitle").value("여백"))
                .andExpect(jsonPath("$.clubs[0].bookStatus").value("DELETED"))
                .andExpect(jsonPath("$.clubs[0].memberCount").value(3))
                .andExpect(jsonPath("$.clubs[0].commentCount").value(4));

        verify(adminClubDashboardService, times(1)).findClubsWithMemberAndCommentCounts();
    }

    @Test
    @DisplayName("도서 대시보드의 전체 응답 계약을 반환한다")
    void findBooksWithClubCounts() throws Exception {
        var response = new AdminDashboardBooksResponse(List.of(
                new AdminDashboardBookResponse(2L, "여백", BookStatus.ACTIVE, 3L)));
        given(adminBookDashboardService.findBooksWithClubCounts()).willReturn(response);

        mockMvc.perform(get("/api/admin/dashboard/books")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.books").isArray())
                .andExpect(jsonPath("$.books.length()").value(1))
                .andExpect(jsonPath("$.books[0].bookId").value(2))
                .andExpect(jsonPath("$.books[0].title").value("여백"))
                .andExpect(jsonPath("$.books[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.books[0].clubCount").value(3));

        verify(adminBookDashboardService, times(1)).findBooksWithClubCounts();
    }

    @Test
    @DisplayName("회원 대시보드의 전체 응답 계약을 반환한다")
    void findMemberClubParticipationStatistics() throws Exception {
        var response = new AdminDashboardMembersResponse(
                List.of(new AdminDashboardMemberResponse(7L, "독서가", 2L)),
                new BigDecimal("1.50"),
                List.of(
                        new AdminDashboardClubCountDistributionResponse(0L, 1L),
                        new AdminDashboardClubCountDistributionResponse(2L, 3L)));
        given(adminMemberDashboardService.findMemberClubParticipationStatistics()).willReturn(response);

        mockMvc.perform(get("/api/admin/dashboard/members")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.members").isArray())
                .andExpect(jsonPath("$.members.length()").value(1))
                .andExpect(jsonPath("$.members[0].memberId").value(7))
                .andExpect(jsonPath("$.members[0].nickname").value("독서가"))
                .andExpect(jsonPath("$.members[0].clubCount").value(2))
                .andExpect(jsonPath("$.averageClubCount").value(1.5))
                .andExpect(jsonPath("$.distribution").isArray())
                .andExpect(jsonPath("$.distribution.length()").value(2))
                .andExpect(jsonPath("$.distribution[0].clubCount").value(0))
                .andExpect(jsonPath("$.distribution[0].memberCount").value(1))
                .andExpect(jsonPath("$.distribution[1].clubCount").value(2))
                .andExpect(jsonPath("$.distribution[1].memberCount").value(3));

        verify(adminMemberDashboardService, times(1)).findMemberClubParticipationStatistics();
    }

    @Test
    @DisplayName("각 통계 영역에 데이터가 없으면 빈 배열과 0.00 평균을 반환한다")
    void findDashboardStatisticsWhenEmpty() throws Exception {
        given(adminClubDashboardService.findClubsWithMemberAndCommentCounts())
                .willReturn(new AdminDashboardClubsResponse(List.of()));
        given(adminBookDashboardService.findBooksWithClubCounts())
                .willReturn(new AdminDashboardBooksResponse(List.of()));
        given(adminMemberDashboardService.findMemberClubParticipationStatistics())
                .willReturn(new AdminDashboardMembersResponse(
                        List.of(), new BigDecimal("0.00"), List.of()));

        mockMvc.perform(get("/api/admin/dashboard/clubs")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clubs.length()").value(0));
        mockMvc.perform(get("/api/admin/dashboard/books")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.books.length()").value(0));
        mockMvc.perform(get("/api/admin/dashboard/members")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(0))
                .andExpect(jsonPath("$.averageClubCount").value(0.0))
                .andExpect(jsonPath("$.distribution.length()").value(0));

        verify(adminClubDashboardService, times(1)).findClubsWithMemberAndCommentCounts();
        verify(adminBookDashboardService, times(1)).findBooksWithClubCounts();
        verify(adminMemberDashboardService, times(1)).findMemberClubParticipationStatistics();
    }

    @Test
    @DisplayName("관리자 토큰이 없으면 대시보드 조회를 거부한다")
    void rejectWithoutAdminToken() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/clubs"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                adminClubDashboardService,
                adminBookDashboardService,
                adminMemberDashboardService,
                adminAiProviderDashboardService);
    }

    @Test
    @DisplayName("서비스 예외를 변경하지 않고 전파한다")
    void propagateServiceException() throws Exception {
        var serviceException = new IllegalStateException("대시보드 조회 실패");
        given(adminClubDashboardService.findClubsWithMemberAndCommentCounts()).willThrow(serviceException);

        var result = mockMvc.perform(get("/api/admin/dashboard/clubs")
                        .header("X-Admin-Token", "controller-test-token"))
                .andReturn();

        assertThat(result.getResolvedException()).isSameAs(serviceException);
        verify(adminClubDashboardService, times(1)).findClubsWithMemberAndCommentCounts();
    }

    @Test
    @DisplayName("AI 제공자 차단 현황의 전체 응답 계약을 반환한다")
    void findAiProviderOutages() throws Exception {
        LocalDateTime openedAt = LocalDateTime.of(2026, 12, 20, 9, 30, 15);
        var response = new AdminDashboardAiProvidersResponse(
                List.of(
                        new AdminDashboardAiProviderStateResponse(AiProvider.OPENAI, true, openedAt,
                                "SERVER_ERROR", openedAt.plusMinutes(1)),
                        new AdminDashboardAiProviderStateResponse(AiProvider.GEMINI, false, null, null, null)),
                List.of(new AdminDashboardAiProviderMonthResponse(YearMonth.of(2026, 12), 1_000L,
                        List.of(new AdminDashboardAiProviderMonthlyOutageResponse(AiProvider.OPENAI, 2L, 100L,
                                new BigDecimal("0.900000"))),
                        List.of(new AdminDashboardAiProviderConcurrentOutageResponse(1, 100L,
                                new BigDecimal("0.100000"))))));
        given(adminAiProviderDashboardService.findProviderOutages()).willReturn(response);

        mockMvc.perform(get("/api/admin/dashboard/ai-providers")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.providers.length()").value(2))
                .andExpect(jsonPath("$.providers[0].provider").value("OPENAI"))
                .andExpect(jsonPath("$.providers[0].blocked").value(true))
                .andExpect(jsonPath("$.providers[0].openedAt").value("2026-12-20T09:30:15"))
                .andExpect(jsonPath("$.providers[0].cause").value("SERVER_ERROR"))
                .andExpect(jsonPath("$.providers[0].nextProbeAt").value("2026-12-20T09:31:15"))
                .andExpect(jsonPath("$.providers[1].provider").value("GEMINI"))
                .andExpect(jsonPath("$.providers[1].blocked").value(false))
                .andExpect(jsonPath("$.providers[1].openedAt").value(nullValue()))
                .andExpect(jsonPath("$.providers[1].cause").value(nullValue()))
                .andExpect(jsonPath("$.providers[1].nextProbeAt").value(nullValue()))
                .andExpect(jsonPath("$.months.length()").value(1))
                .andExpect(jsonPath("$.months[0].month").value("2026-12"))
                .andExpect(jsonPath("$.months[0].elapsedMillis").value(1000))
                .andExpect(jsonPath("$.months[0].providers.length()").value(1))
                .andExpect(jsonPath("$.months[0].providers[0].provider").value("OPENAI"))
                .andExpect(jsonPath("$.months[0].providers[0].openingCount").value(2))
                .andExpect(jsonPath("$.months[0].providers[0].blockedMillis").value(100))
                .andExpect(jsonPath("$.months[0].providers[0].availability").value(0.9))
                .andExpect(jsonPath("$.months[0].concurrent.length()").value(1))
                .andExpect(jsonPath("$.months[0].concurrent[0].minimumBlockedProviders").value(1))
                .andExpect(jsonPath("$.months[0].concurrent[0].blockedMillis").value(100))
                .andExpect(jsonPath("$.months[0].concurrent[0].ratio").value(0.1));

        verify(adminAiProviderDashboardService, times(1)).findProviderOutages();
    }

    @Test
    @DisplayName("고른 달의 AI 제공자 차단 이력 응답 계약을 반환한다")
    void findAiProviderMonthOutages() throws Exception {
        LocalDateTime openedAt = LocalDateTime.of(2026, 11, 3, 4, 5, 6);
        var response = new AdminDashboardAiProviderMonthDetailResponse(YearMonth.of(2026, 11),
                List.of(
                        new AdminDashboardAiProviderOpeningResponse(AiProvider.ANTHROPIC, "SLOW_RESPONSE", openedAt,
                                openedAt.plusSeconds(3), 3_000L),
                        new AdminDashboardAiProviderOpeningResponse(AiProvider.GEMINI, "SERVER_ERROR", openedAt,
                                null, 5_000L)),
                List.of(
                        new AdminDashboardAiProviderConcurrentSegmentsResponse(1, 2, 5_000L, openedAt),
                        new AdminDashboardAiProviderConcurrentSegmentsResponse(2, 0, null, null)));
        given(adminAiProviderDashboardService.findMonthOutages(YearMonth.of(2026, 11))).willReturn(response);

        mockMvc.perform(get("/api/admin/dashboard/ai-providers/months/2026-11")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.openings.length()").value(2))
                .andExpect(jsonPath("$.openings[0].provider").value("ANTHROPIC"))
                .andExpect(jsonPath("$.openings[0].cause").value("SLOW_RESPONSE"))
                .andExpect(jsonPath("$.openings[0].openedAt").value("2026-11-03T04:05:06"))
                .andExpect(jsonPath("$.openings[0].closedAt").value("2026-11-03T04:05:09"))
                .andExpect(jsonPath("$.openings[0].durationMillis").value(3000))
                .andExpect(jsonPath("$.openings[1].closedAt").value(nullValue()))
                .andExpect(jsonPath("$.openings[1].durationMillis").value(5000))
                .andExpect(jsonPath("$.concurrent.length()").value(2))
                .andExpect(jsonPath("$.concurrent[0].minimumBlockedProviders").value(1))
                .andExpect(jsonPath("$.concurrent[0].segmentCount").value(2))
                .andExpect(jsonPath("$.concurrent[0].longestMillis").value(5000))
                .andExpect(jsonPath("$.concurrent[0].longestStartedAt").value("2026-11-03T04:05:06"))
                .andExpect(jsonPath("$.concurrent[1].segmentCount").value(0))
                .andExpect(jsonPath("$.concurrent[1].longestMillis").value(nullValue()))
                .andExpect(jsonPath("$.concurrent[1].longestStartedAt").value(nullValue()));

        verify(adminAiProviderDashboardService, times(1)).findMonthOutages(YearMonth.of(2026, 11));
    }

    @Test
    @DisplayName("연월 형식이 아닌 달은 조회하지 않고 거부한다")
    void rejectInvalidMonth() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/ai-providers/months/2026-13")
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(adminAiProviderDashboardService);
    }
}
