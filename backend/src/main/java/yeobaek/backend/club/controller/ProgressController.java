package yeobaek.backend.club.controller;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.auth.AuthMember;
import yeobaek.backend.club.dto.PreciseProgressResponse;
import yeobaek.backend.club.dto.PreciseProgressUpdateRequest;
import yeobaek.backend.club.dto.ProgressResponse;
import yeobaek.backend.club.dto.ProgressUpdateRequest;
import yeobaek.backend.club.service.ProgressService;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@Tag(name = "읽기")
@SecurityRequirement(name = "memberId")
@RestController
@RequiredArgsConstructor
@Slf4j
public class ProgressController {

    private final ProgressService progressService;
    private final AnalyticsTracker analyticsTracker;

    @Operation(summary = "정밀 진도 갱신",
            description = "마지막 열람 문단·문장·글자 위치로 덮어쓰고 저장한 위치를 반환한다.")
    @PutMapping("/api/v2/clubs/{clubId}/progress")
    public PreciseProgressResponse updateProgress(@AuthMember Long memberId,
                                                  @Parameter(description = "모임 ID") @PathVariable Long clubId,
                                                  @Valid @RequestBody PreciseProgressUpdateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", request.passageId())
                .addKeyValue("sentenceId", request.sentenceId())
                .addKeyValue("characterOffset", request.characterOffset()).log("정밀 진도 갱신 API 처리를 시작합니다.");
        PreciseProgressResponse response = progressService.updateProgress(
                memberId, clubId, request.passageId(), request.sentenceId(), request.characterOffset());
        analyticsTracker.track(memberId, AnalyticsEvent.progressUpdate(
                clubId, response.lastReadPassageId(), response.lastReadSentenceId(), response.lastReadCharacterOffset()));
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).log("정밀 진도 갱신 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "진도 갱신 v1 (구버전 호환)", deprecated = true,
            description = "신규 클라이언트는 v2를 사용한다. 요청 문단의 첫 문장과 글자 위치 0으로 보정해 저장한다. "
                    + "항상 마지막 열람 위치로 덮어쓰며, 앞부분 재열람 시 진도율은 후퇴한다.")
    @PutMapping("/api/clubs/{clubId}/progress")
    public ProgressResponse updateProgress(@AuthMember Long memberId,
                                           @Parameter(description = "모임 ID") @PathVariable Long clubId,
                                           @Valid @RequestBody ProgressUpdateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", request.passageId()).log("진도 갱신 API 처리를 시작합니다.");
        ProgressResponse response = progressService.updateProgress(memberId, clubId, request.passageId());
        analyticsTracker.track(memberId, AnalyticsEvent.progressUpdate(
                clubId, request.passageId(), response.lastReadPassageSequence(), response.progressRate()));
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("progressRate", response.progressRate()).log("진도 갱신 API 처리를 완료했습니다.");
        return response;
    }
}
