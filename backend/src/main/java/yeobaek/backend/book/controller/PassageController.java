package yeobaek.backend.book.controller;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.auth.AuthMember;
import yeobaek.backend.book.dto.PassagesResponse;
import yeobaek.backend.book.service.PassageService;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@Tag(name = "읽기")
@SecurityRequirement(name = "memberId")
@RestController
@RequiredArgsConstructor
@Slf4j
public class PassageController {

    private final PassageService passageService;
    private final AnalyticsTracker analyticsTracker;

    @Deprecated
    @Operation(summary = "본문 범위 조회 (구버전 호환)", deprecated = true,
            description = "전체 순서 기준 범위(양 끝 포함)의 본문을 조회한다. 범위는 최대 100개, 모임 미소속은 403.")
    @GetMapping("/api/clubs/{clubId}/passages")
    public PassagesResponse findPassages(@AuthMember Long memberId,
                                         @Parameter(description = "모임 ID") @PathVariable Long clubId,
                                         @Parameter(description = "시작 본문의 전체 순서 (1 이상)")
                                         @RequestParam int from,
                                         @Parameter(description = "끝 본문의 전체 순서 (양 끝 포함, to-from+1 ≤ 100)")
                                         @RequestParam int to) {
        return findPassages(memberId, clubId, from, to, false);
    }

    @Operation(summary = "본문 범위 조회 v2",
            description = "전체 순서 기준 범위(양 끝 포함)의 본문을 조회한다. 문장의 댓글 수에 AI 답변을 포함한다. "
                    + "범위는 최대 100개, 모임 미소속은 403이다.")
    @GetMapping("/api/v2/clubs/{clubId}/passages")
    public PassagesResponse findPassagesWithAi(@AuthMember Long memberId,
                                               @Parameter(description = "모임 ID") @PathVariable Long clubId,
                                               @Parameter(description = "시작 본문의 전체 순서 (1 이상)")
                                               @RequestParam int from,
                                               @Parameter(description = "끝 본문의 전체 순서 (양 끝 포함, to-from+1 ≤ 100)")
                                               @RequestParam int to) {
        return findPassages(memberId, clubId, from, to, true);
    }

    private PassagesResponse findPassages(Long memberId, Long clubId, int from, int to, boolean includeAi) {
        log.atInfo().addKeyValue(OPERATION, "passage.findPassages")
                .addKeyValue(CLUB_ID, clubId).addKeyValue("from", from).addKeyValue("to", to)
                .log("본문 범위 API 처리를 시작합니다.");
        PassagesResponse response = includeAi
                ? passageService.findPassagesWithAi(memberId, clubId, from, to)
                : passageService.findPassages(memberId, clubId, from, to);
        analyticsTracker.track(memberId,
                AnalyticsEvent.passagesView(clubId, from, to, response.passages().size()));
        log.atInfo().addKeyValue(OPERATION, "passage.findPassages").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("resultCount", response.passages().size())
                .log("본문 범위 API 처리를 완료했습니다.");
        return response;
    }
}
