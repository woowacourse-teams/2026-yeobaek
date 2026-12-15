package yeobaek.backend.club.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ClubDetailV2Response(
        @Schema(description = "모임 ID") Long clubId,
        @Schema(description = "모임 이름") String name,
        @Schema(description = "참여 코드 (전역 unique, 영구 고정)") String joinCode,
        @Schema(description = "모임 도서") ClubBookResponse book,
        @Schema(description = "내 정밀 진도 (저장된 읽기 기록이 없으면 null)", nullable = true) MyDetailedProgressResponse myProgress,
        @Schema(description = "참여 중인 회원과 AI 목록") List<ClubParticipantResponse> members
) {

    public ClubDetailV2Response {
        members = List.copyOf(members);
    }
}
