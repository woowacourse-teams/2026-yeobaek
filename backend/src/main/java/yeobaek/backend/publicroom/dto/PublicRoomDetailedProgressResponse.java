package yeobaek.backend.publicroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public record PublicRoomDetailedProgressResponse(
        @Schema(description = "최근 열람 문단의 도서 전체 순서") int lastReadPassageSequence,
        @Schema(description = "마지막으로 읽은 문장 ID") Long lastReadSentenceId,
        @Schema(description = "문장 원문 기준 0부터 시작하는 UTF-16 글자 위치") int lastReadCharacterOffset,
        @Schema(description = "진도율 (0~100 정수, 반올림)") int progressRate,
        @Schema(description = "마지막으로 읽은 시간") LocalDateTime lastReadAt
) {
}
