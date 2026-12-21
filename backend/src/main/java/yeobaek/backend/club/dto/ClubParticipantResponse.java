package yeobaek.backend.club.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record ClubParticipantResponse(
        @Schema(description = "회원 ID. AI 참여자면 null", nullable = true) Long memberId,
        @Schema(description = "회원 닉네임 또는 AI 페르소나 이름") String nickname,
        @Schema(description = "요청자 본인 여부") boolean mine,
        @Schema(description = "요청자가 이 회원을 차단했는지 여부") boolean blocked,
        @Schema(description = "참여자 유형", allowableValues = {"MEMBER", "AI"}) String type,
        @Schema(description = "AI 참여자 ID", nullable = true) Long aiParticipantId,
        @Schema(description = "AI 프로필 이미지 URL", nullable = true) String profileImageUrl
) {
}
