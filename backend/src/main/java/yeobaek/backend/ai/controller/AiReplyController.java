package yeobaek.backend.ai.controller;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.WebAsyncTask;
import yeobaek.backend.auth.AuthMember;
import yeobaek.backend.comment.dto.CommentResponseV2;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.ErrorResponse;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@Tag(name = "AI 답변")
@SecurityRequirement(name = "memberId")
@RestController
@RequiredArgsConstructor
@Slf4j
public class AiReplyController {

    private static final Duration MAX_WAIT = Duration.ofSeconds(12);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    private final CommentService commentService;
    private final AnalyticsTracker analyticsTracker;

    @Operation(summary = "AI 답변 기다리기",
            description = "질문을 볼 수 있는 모임 회원이 최대 12초 동안 답변을 기다린다. "
                    + "답변을 반환하면 요청 회원의 읽음 상태에 반영한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "AI 답변 댓글",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CommentResponseV2.class))),
            @ApiResponse(responseCode = "204",
                    description = "대기 시간 안에 답변이 준비되지 않았다. 같은 질문 댓글 ID로 답변을 다시 조회할 수 있다.",
                    content = @Content),
            @ApiResponse(responseCode = "400",
                    description = "AI_REPLY_JOB_NOT_FOUND, AI_REPLY_FAILED(나중에 답변이 달릴 수 있음), "
                            + "AI_REPLY_REJECTED(정책 위반으로 거절함, 다시 시도하지 않음), AI_REPLY_CANCELLED 또는 접근·도서 오류",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)))
    })
    @GetMapping("/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply")
    public WebAsyncTask<ResponseEntity<CommentResponseV2>> findReply(@AuthMember Long memberId,
            @PathVariable Long clubId,
            @Parameter(description = "AI에게 질문한 댓글의 ID") @PathVariable Long questionCommentId,
            HttpServletResponse response) {
        long startedAt = System.nanoTime();
        log.atInfo().addKeyValue(OPERATION, "aiReply.findReply")
                .addKeyValue(CLUB_ID, clubId).addKeyValue("questionCommentId", questionCommentId)
                .log("AI 답변 조회를 시작합니다.");

        var foundReplyId = new AtomicReference<Long>();
        Callable<ResponseEntity<CommentResponseV2>> waitForReply = () -> awaitReply(memberId, clubId, questionCommentId)
                .map(comment -> {
                    foundReplyId.set(comment.commentId());
                    return ResponseEntity.ok(comment);
                })
                .orElseGet(() -> ResponseEntity.noContent().build());

        WebAsyncTask<ResponseEntity<CommentResponseV2>> task =
                new WebAsyncTask<>(MAX_WAIT.plusSeconds(1).toMillis(), waitForReply);
        task.onTimeout(() -> ResponseEntity.noContent().build());
        task.onCompletion(() -> completeFindReply(memberId, clubId, questionCommentId, foundReplyId.get(),
                response.getStatus(), startedAt));
        return task;
    }

    private void completeFindReply(Long memberId, Long clubId, Long questionCommentId, Long replyCommentId,
                                   int status, long startedAt) {
        LoggingEventBuilder event = status >= 500 ? log.atError() : log.atInfo();
        String result = status >= 500 ? "failure" : status >= 400 ? "rejected" : SUCCESS;

        event.addKeyValue(OPERATION, "aiReply.findReply").addKeyValue(RESULT, result)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("questionCommentId", questionCommentId)
                .addKeyValue("status", status)
                .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt))
                .log("AI 답변 조회를 완료했습니다.");

        if (status == HttpServletResponse.SC_OK && replyCommentId != null) {
            analyticsTracker.track(memberId, AnalyticsEvent.aiReplyView(clubId, questionCommentId, replyCommentId));
        }
    }

    private Optional<CommentResponseV2> awaitReply(
            Long memberId,
            Long clubId,
            Long questionCommentId
    ) {
        long deadline = System.nanoTime() + MAX_WAIT.toNanos();
        try {
            do {
                Optional<CommentResponseV2> reply = commentService.findAiReply(memberId, clubId, questionCommentId);
                if (reply.isPresent()) {
                    return reply;
                }
                long remaining = deadline - System.nanoTime();
                TimeUnit.NANOSECONDS.sleep(Math.min(POLL_INTERVAL.toNanos(), remaining));
            } while (System.nanoTime() < deadline);
        } catch (InterruptedException exception) {
            // 비동기 타임아웃 콜백보다 조회 스레드의 중단이 먼저 도착해도 204를 반환한다.
            Thread.currentThread().interrupt();
        }
        return Optional.empty();
    }
}
