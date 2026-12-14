package yeobaek.backend.ai.controller;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.ai.dto.AiParticipantCreateRequest;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.ai.dto.AiPersonaResponse;
import yeobaek.backend.ai.service.AiParticipantService;
import yeobaek.backend.auth.AuthMember;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@Tag(name = "AI 참여자")
@SecurityRequirement(name = "memberId")
@RestController
@RequiredArgsConstructor
@Slf4j
public class AiParticipantController {

    private final AiParticipantService participantService;
    private final AnalyticsTracker analyticsTracker;

    @Operation(summary = "초대 가능한 AI 페르소나 조회",
            description = "공통 페르소나 중 이 모임에 참여 중인 AI를 제외한다. 결과가 없으면 빈 배열을 반환한다.")
    @GetMapping("/api/clubs/{clubId}/ai-personas/invitable")
    public List<AiPersonaResponse> findInvitable(@AuthMember Long memberId, @PathVariable Long clubId) {
        log.atInfo().addKeyValue(OPERATION, "aiParticipant.findInvitable")
                .addKeyValue(CLUB_ID, clubId).log("초대 가능한 AI 페르소나 조회를 시작합니다.");

        List<AiPersonaResponse> response = participantService.findInvitable(memberId, clubId);
        analyticsTracker.track(memberId, AnalyticsEvent.aiPersonasView(clubId, response.size()));

        log.atInfo().addKeyValue(OPERATION, "aiParticipant.findInvitable").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("resultCount", response.size())
                .log("초대 가능한 AI 페르소나를 조회했습니다.");
        return response;
    }

    @Operation(summary = "모임의 AI 참여자 조회",
            description = "모임에 참여 중인 AI 목록을 반환한다. 결과가 없으면 빈 배열을 반환한다.")
    @GetMapping("/api/clubs/{clubId}/ai-participants")
    public List<AiParticipantResponse> findParticipants(@AuthMember Long memberId, @PathVariable Long clubId) {
        log.atInfo().addKeyValue(OPERATION, "aiParticipant.findParticipants")
                .addKeyValue(CLUB_ID, clubId).log("모임의 AI 참여자 조회를 시작합니다.");

        List<AiParticipantResponse> response = participantService.findParticipants(memberId, clubId);
        analyticsTracker.track(memberId, AnalyticsEvent.aiParticipantsView(clubId, response.size()));

        log.atInfo().addKeyValue(OPERATION, "aiParticipant.findParticipants").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("resultCount", response.size())
                .log("모임의 AI 참여자를 조회했습니다.");
        return response;
    }

    @Operation(summary = "AI 페르소나 초대",
            description = "모임 구성원이 페르소나를 초대한다. 추방했던 페르소나를 다시 초대하면 이전 aiParticipantId로 복원한다. "
                    + "이미 참여 중이거나 동시 초대에서 먼저 초대된 경우 400 AI_ALREADY_PARTICIPATING을 반환한다.")
    @PostMapping("/api/clubs/{clubId}/ai-participants")
    @ResponseStatus(HttpStatus.CREATED)
    public AiParticipantResponse invite(@AuthMember Long memberId, @PathVariable Long clubId,
                                        @Valid @RequestBody AiParticipantCreateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "aiParticipant.invite").addKeyValue(CLUB_ID, clubId)
                .addKeyValue("personaId", request.personaId()).log("AI 초대를 시작합니다.");

        AiParticipantResponse response = participantService.invite(memberId, clubId, request.personaId());
        analyticsTracker.track(memberId,
                AnalyticsEvent.aiParticipantInvite(clubId, response.personaId(), response.aiParticipantId()));

        log.atInfo().addKeyValue(OPERATION, "aiParticipant.invite").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("personaId", response.personaId())
                .addKeyValue("aiParticipantId", response.aiParticipantId()).log("AI를 초대했습니다.");
        return response;
    }

    @Operation(summary = "AI 참여자 추방",
            description = "AI를 모임에서 내보내고 대기·처리 중인 답변을 취소한다. "
                    + "deleteComments=true이면 이 AI의 기존 댓글도 삭제한다. "
                    + "사용자가 남긴 질문은 보존한다.")
    @DeleteMapping("/api/clubs/{clubId}/ai-participants/{aiParticipantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void expel(@AuthMember Long memberId, @PathVariable Long clubId, @PathVariable Long aiParticipantId,
                      @Parameter(description = "기존 AI 댓글도 삭제할지 여부", required = true)
                      @RequestParam boolean deleteComments) {
        log.atInfo().addKeyValue(OPERATION, "aiParticipant.expel").addKeyValue(CLUB_ID, clubId)
                .addKeyValue("aiParticipantId", aiParticipantId).addKeyValue("deleteComments", deleteComments)
                .log("AI 추방을 시작합니다.");

        participantService.expel(memberId, clubId, aiParticipantId, deleteComments);
        analyticsTracker.track(memberId, AnalyticsEvent.aiParticipantExpel(clubId, aiParticipantId, deleteComments));

        log.atInfo().addKeyValue(OPERATION, "aiParticipant.expel").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("aiParticipantId", aiParticipantId)
                .addKeyValue("deleteComments", deleteComments).log("AI를 추방했습니다.");
    }
}
