package yeobaek.backend.publicroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record PublicRoomPreciseProgressResponse(
        @Schema(description = "마지막으로 읽은 문단 ID") Long lastReadPassageId,
        @Schema(description = "마지막으로 읽은 문장 ID") Long lastReadSentenceId,
        @Schema(description = "문장 원문 기준 UTF-16 글자 위치 (0부터 시작)") int lastReadCharacterOffset
) {
}
