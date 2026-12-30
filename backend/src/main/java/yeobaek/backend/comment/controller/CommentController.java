package yeobaek.backend.comment.controller;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.COMMENT_ID;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.auth.AuthMember;
import yeobaek.backend.comment.domain.CommentedSentenceFilter;
import yeobaek.backend.comment.dto.CommentCreateRequest;
import yeobaek.backend.comment.dto.CommentCreateRequestV2;
import yeobaek.backend.comment.dto.CommentResponseV2;
import yeobaek.backend.comment.dto.CommentsResponseV2;
import yeobaek.backend.comment.dto.CommentLikeResponse;
import yeobaek.backend.comment.dto.CommentedSentencesResponse;
import yeobaek.backend.comment.dto.CommentResponse;
import yeobaek.backend.comment.dto.CommentUpdateRequest;
import yeobaek.backend.comment.dto.CommentsResponse;
import yeobaek.backend.comment.dto.NewCommentCountResponse;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@Tag(name = "댓글")
@SecurityRequirement(name = "memberId")
@RestController
@RequiredArgsConstructor
@Slf4j
public class CommentController {

    private static final String CLUB_ID_DESCRIPTION = "모임 ID";
    private static final String COMMENT_ID_DESCRIPTION = "댓글 ID";

    private final CommentService commentService;
    private final AnalyticsTracker analyticsTracker;

    @Operation(summary = "문장의 댓글 목록 조회 (deprecated)", deprecated = true,
            description = "기존 앱에 회원 댓글만 작성일 오름차순으로 반환하고 VIEWED로 전환한다.")
    @GetMapping("/api/clubs/{clubId}/sentences/{sentenceId}/comments")
    public CommentsResponse findComments(@AuthMember Long memberId,
                                         @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
                                         @Parameter(description = "문장 ID") @PathVariable Long sentenceId) {
        logCommentAttempt("comment.findComments", clubId, sentenceId);
        CommentsResponse response = commentService.findComments(memberId, clubId, sentenceId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentsViewFromDeprecatedGet(
                clubId, sentenceId, response.comments().size()));
        logCommentSuccess("comment.findComments", clubId, sentenceId, response.comments().size());
        return response;
    }

    @Operation(summary = "문장의 댓글 상세 조회와 직접 확인 (deprecated)", deprecated = true,
            description = "회원 댓글을 작성일 오름차순으로 반환하고 VIEWED로 전환한다.")
    @PostMapping("/api/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views")
    public CommentsResponse findCommentDetails(@AuthMember Long memberId,
                                               @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
                                               @Parameter(description = "문장 ID") @PathVariable Long sentenceId) {
        logCommentAttempt("comment.findCommentDetails", clubId, sentenceId);
        CommentsResponse response = commentService.findComments(memberId, clubId, sentenceId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentsViewFromExplicitPost(
                clubId, sentenceId, response.comments().size()));
        logCommentSuccess("comment.findCommentDetails", clubId, sentenceId, response.comments().size());
        return response;
    }

    @Operation(summary = "문장의 댓글 상세 조회와 직접 확인",
            description = "회원 댓글과 AI 답변을 반환하고 읽음 처리한다. "
                    + "AI 질문의 aiReplyStatus가 PENDING이면 그 댓글 ID로 답변을 기다릴 수 있다.")
    @PostMapping("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views")
    public CommentsResponseV2 findCommentDetailsV2(@AuthMember Long memberId,
                                               @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
                                               @Parameter(description = "문장 ID") @PathVariable Long sentenceId) {
        logCommentAttempt("comment.findCommentDetailsV2", clubId, sentenceId);
        CommentsResponseV2 response = commentService.findCommentsV2(memberId, clubId, sentenceId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentsViewFromExplicitPost(
                clubId, sentenceId, response.comments().size()));
        logCommentSuccess("comment.findCommentDetailsV2", clubId, sentenceId, response.comments().size());
        return response;
    }

    @Operation(summary = "탑바 새 댓글 개수 (deprecated)", description = "미확인 회원 댓글 수를 반환한다.", deprecated = true)
    @GetMapping("/api/clubs/{clubId}/comments/new-count")
    public NewCommentCountResponse countNewComments(
            @AuthMember Long memberId,
            @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
            @RequestParam("currentPassageId") Long currentPassageId) {
        log.atInfo().addKeyValue(OPERATION, "comment.countNewComments")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", currentPassageId).log("새 댓글 수 API 처리를 시작합니다.");
        NewCommentCountResponse response = commentService.countNewComments(memberId, clubId, currentPassageId);
        analyticsTracker.track(memberId, AnalyticsEvent.newCommentCountView(
                clubId, currentPassageId, response.newCommentCount()));
        log.atInfo().addKeyValue(OPERATION, "comment.countNewComments").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("resultCount", response.newCommentCount()).log("새 댓글 수 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "탑바 새 댓글 개수", description = "회원 댓글과 AI 답변을 포함한 미확인 댓글 수를 반환한다.")
    @GetMapping("/api/v2/clubs/{clubId}/comments/new-count")
    public NewCommentCountResponse countNewCommentsV2(
            @AuthMember Long memberId,
            @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
            @RequestParam("currentPassageId") Long currentPassageId) {
        log.atInfo().addKeyValue(OPERATION, "comment.countNewCommentsV2")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", currentPassageId).log("새 댓글 수 API 처리를 시작합니다.");
        NewCommentCountResponse response = commentService.countNewCommentsV2(memberId, clubId, currentPassageId);
        analyticsTracker.track(memberId, AnalyticsEvent.newCommentCountView(
                clubId, currentPassageId, response.newCommentCount()));
        log.atInfo().addKeyValue(OPERATION, "comment.countNewCommentsV2").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("resultCount", response.newCommentCount()).log("새 댓글 수 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "댓글 문장 전체 목록 조회 (deprecated)",
            description = "기존 응답과 정렬을 유지한다. 신규 클라이언트는 GET /api/v3/clubs/{clubId}/commented-sentences를 사용한다.",
            deprecated = true)
    @GetMapping("/api/clubs/{clubId}/commented-sentences")
    public CommentedSentencesResponse findCommentedSentences(
            @AuthMember Long memberId,
            @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
            @RequestParam("currentPassageId") Long currentPassageId) {
        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentences")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", currentPassageId).log("댓글 문장 목록 API 처리를 시작합니다.");
        CommentedSentencesResponse response = commentService.findCommentedSentences(
                memberId, clubId, currentPassageId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentedSentencesView(
                clubId, currentPassageId, response.commentedSentences().size()));
        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentences").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("resultCount", response.commentedSentences().size()).log("댓글 문장 목록 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "댓글 문장 목록 탭별 조회 (deprecated)", deprecated = true,
            description = "회원 댓글을 대상으로 한다. ALL은 보이는 댓글이 있는 책 전체의 문장, NEW는 현재 문단까지 미확인 댓글이 있는 문장을 반환한다. 두 탭 모두 책 순서로 정렬한다. ALL의 미래 문장은 contentVisibility가 REVEAL_REQUIRED일 때 응답의 content를 화면에서 가린다. 목록 조회는 읽음 처리·진도·방문 시각을 변경하지 않는다.")
    @GetMapping("/api/v2/clubs/{clubId}/commented-sentences")
    public CommentedSentencesResponse findCommentedSentencesV2(
            @AuthMember Long memberId,
            @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
            @Parameter(description = "이 책에서 현재 읽고 있는 문단 ID. NEW의 조회 범위와 ALL의 미래 문장 가림 기준이다. 없거나 다른 책의 문단이면 400(INVALID_REQUEST).")
            @RequestParam("currentPassageId") Long currentPassageId,
            @Parameter(description = "조회할 댓글 탭: 전체 댓글(ALL), 새 댓글(NEW)")
            @RequestParam("filter") CommentedSentenceFilter filter) {
        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentencesV2")
                .addKeyValue(CLUB_ID, clubId).addKeyValue("passageId", currentPassageId)
                .addKeyValue("filter", filter).log("댓글 문장 목록 v2 API 처리를 시작합니다.");

        CommentedSentencesResponse response = commentService.findCommentedSentencesV2(
                memberId, clubId, currentPassageId, filter);
        int resultCount = response.commentedSentences().size();
        analyticsTracker.track(memberId,
                AnalyticsEvent.clubCommentedSentencesViewV2(clubId, currentPassageId, resultCount, filter.name()));

        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentencesV2").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("passageId", currentPassageId)
                .addKeyValue("filter", filter).addKeyValue("resultCount", resultCount)
                .log("댓글 문장 목록 v2 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "댓글 문장 목록 탭별 조회",
            description = "회원 댓글과 AI 답변을 대상으로 한다. ALL은 보이는 댓글이 있는 책 전체의 문장, NEW는 현재 문단까지 미확인 댓글이 있는 문장을 반환한다. 두 탭 모두 책 순서로 정렬한다. ALL의 미래 문장은 contentVisibility가 REVEAL_REQUIRED일 때 응답의 content를 화면에서 가린다. 목록 조회는 읽음 처리·진도·방문 시각을 변경하지 않는다.")
    @GetMapping("/api/v3/clubs/{clubId}/commented-sentences")
    public CommentedSentencesResponse findCommentedSentencesV3(
            @AuthMember Long memberId,
            @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
            @Parameter(description = "이 책에서 현재 읽고 있는 문단 ID. NEW의 조회 범위와 ALL의 미래 문장 가림 기준이다. 없거나 다른 책의 문단이면 400(INVALID_REQUEST).")
            @RequestParam("currentPassageId") Long currentPassageId,
            @Parameter(description = "조회할 댓글 탭: 전체 댓글(ALL), 새 댓글(NEW)")
            @RequestParam("filter") CommentedSentenceFilter filter) {
        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentencesV3")
                .addKeyValue(CLUB_ID, clubId).addKeyValue("passageId", currentPassageId)
                .addKeyValue("filter", filter).log("댓글 문장 목록 v3 API 처리를 시작합니다.");

        CommentedSentencesResponse response = commentService.findCommentedSentencesV3(
                memberId, clubId, currentPassageId, filter);
        int resultCount = response.commentedSentences().size();
        analyticsTracker.track(memberId,
                AnalyticsEvent.clubCommentedSentencesViewV3(clubId, currentPassageId, resultCount, filter.name()));

        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentencesV3").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("passageId", currentPassageId)
                .addKeyValue("filter", filter).addKeyValue("resultCount", resultCount)
                .log("댓글 문장 목록 v3 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "댓글 작성 (deprecated)", description = "회원 댓글을 작성한다.", deprecated = true)
    @PostMapping("/api/clubs/{clubId}/sentences/{sentenceId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse create(@AuthMember Long memberId,
                                  @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
                                  @Parameter(description = "문장 ID") @PathVariable Long sentenceId,
                                  @Valid @RequestBody CommentCreateRequest request) {
        logCommentAttempt("comment.create", clubId, sentenceId);
        CommentResponse response = commentService.create(memberId, clubId, sentenceId, request.content());
        analyticsTracker.track(memberId,
                AnalyticsEvent.commentCreate(clubId, sentenceId, response.commentId()));
        logCommentSuccess("comment.create", clubId, sentenceId, null);
        return response;
    }

    @Operation(summary = "댓글 작성",
            description = "questionTargetAiParticipantId를 지정하면 AI 질문으로 등록한다. 201은 질문 저장과 답변 접수를 의미한다. "
                    + "응답의 commentId는 질문 댓글의 ID다. 대상 생략·null은 일반 댓글이다.")
    @PostMapping("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponseV2 createV2(@AuthMember Long memberId,
                                  @Parameter(description = CLUB_ID_DESCRIPTION) @PathVariable Long clubId,
                                  @Parameter(description = "문장 ID") @PathVariable Long sentenceId,
                                  @Valid @RequestBody CommentCreateRequestV2 request) {
        logCommentAttempt("comment.create", clubId, sentenceId);
        CommentResponseV2 response = commentService.createV2(memberId, clubId, sentenceId, request.content(),
                request.questionTargetAiParticipantId());
        analyticsTracker.track(memberId, AnalyticsEvent.commentCreate(
                clubId, sentenceId, response.commentId(), response.questionTargetAiParticipantId()));
        logCommentSuccess("comment.create", clubId, sentenceId, null);
        return response;
    }

    @Operation(summary = "댓글 수정", description = "본인 댓글이 아니면 403.")
    @PutMapping("/api/comments/{commentId}")
    public CommentResponse update(@AuthMember Long memberId,
                                  @Parameter(description = COMMENT_ID_DESCRIPTION) @PathVariable Long commentId,
                                  @Valid @RequestBody CommentUpdateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "comment.update")
                .addKeyValue(COMMENT_ID, commentId).log("댓글 수정 API 처리를 시작합니다.");
        CommentResponse response = commentService.update(memberId, commentId, request.content());
        analyticsTracker.track(memberId, AnalyticsEvent.commentUpdate(response.commentId()));
        log.atInfo().addKeyValue(OPERATION, "comment.update").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(COMMENT_ID, commentId).log("댓글 수정 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "댓글 삭제", description = "하드 삭제(PRD 3.5). 본인 댓글이 아니면 403.")
    @DeleteMapping("/api/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthMember Long memberId, @Parameter(description = COMMENT_ID_DESCRIPTION) @PathVariable Long commentId) {
        logCommentMutationAttempt("comment.delete", commentId);
        commentService.delete(memberId, commentId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentDelete(commentId));
        logCommentMutationSuccess("comment.delete", commentId);
    }

    @Operation(summary = "댓글 좋아요 추가",
            description = "모임·공개방 공통. 본인 댓글에도 가능하며 반복 요청해도 좋아요는 한 개만 유지한다.")
    @PutMapping("/api/comments/{commentId}/likes")
    public CommentLikeResponse addLike(@AuthMember Long memberId,
                                       @Parameter(description = COMMENT_ID_DESCRIPTION) @PathVariable Long commentId) {
        logCommentMutationAttempt("comment.addLike", commentId);
        CommentLikeResponse response = commentService.addLike(memberId, commentId);
        logCommentMutationSuccess("comment.addLike", commentId);
        return response;
    }

    @Operation(summary = "댓글 좋아요 취소",
            description = "모임·공개방 공통. 좋아요가 없어도 성공하며 처리 후 좋아요 수와 내 좋아요 여부를 반환한다.")
    @DeleteMapping("/api/comments/{commentId}/likes")
    public CommentLikeResponse cancelLike(@AuthMember Long memberId,
                                          @Parameter(description = COMMENT_ID_DESCRIPTION) @PathVariable Long commentId) {
        logCommentMutationAttempt("comment.cancelLike", commentId);
        CommentLikeResponse response = commentService.cancelLike(memberId, commentId);
        logCommentMutationSuccess("comment.cancelLike", commentId);
        return response;
    }

    @Operation(summary = "댓글 신고", description = "같은 회원의 동일 댓글 재신고는 새 신고를 만들지 않는다.")
    @PostMapping("/api/comments/{commentId}/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@AuthMember Long memberId, @Parameter(description = COMMENT_ID_DESCRIPTION) @PathVariable Long commentId) {
        logCommentMutationAttempt("comment.report", commentId);
        commentService.report(memberId, commentId);
        analyticsTracker.track(memberId, AnalyticsEvent.commentReport(commentId));
        logCommentMutationSuccess("comment.report", commentId);
    }

    private void logCommentAttempt(String operation, Long clubId, Long sentenceId) {
        log.atInfo().addKeyValue(OPERATION, operation)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("sentenceId", sentenceId)
                .log("댓글 API 처리를 시작합니다.");
    }

    private void logCommentSuccess(String operation, Long clubId, Long sentenceId, Integer resultCount) {
        var event = log.atInfo().addKeyValue(OPERATION, operation).addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("sentenceId", sentenceId);
        if (resultCount != null) {
            event = event.addKeyValue("resultCount", resultCount);
        }
        event.log("댓글 API 처리를 완료했습니다.");
    }

    private void logCommentMutationAttempt(String operation, Long commentId) {
        log.atInfo().addKeyValue(OPERATION, operation)
                .addKeyValue(COMMENT_ID, commentId).log("댓글 API 처리를 시작합니다.");
    }

    private void logCommentMutationSuccess(String operation, Long commentId) {
        log.atInfo().addKeyValue(OPERATION, operation).addKeyValue(RESULT, SUCCESS)
                .addKeyValue(COMMENT_ID, commentId).log("댓글 API 처리를 완료했습니다.");
    }
}
