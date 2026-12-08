package yeobaek.backend.comment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import yeobaek.backend.comment.domain.vo.CommentContent;

public record CommentCreateRequestV2(
        @JsonProperty(required = true)
        @JsonSetter(nulls = Nulls.FAIL)
        @Schema(type = "string", description = "내용 (1~1000자)") @NotNull CommentContent content,
        @Schema(description = "이 모임에 참여 중인 AI의 ID. 생략·null이면 일반 댓글", nullable = true)
        Long questionTargetAiParticipantId
) {
}
