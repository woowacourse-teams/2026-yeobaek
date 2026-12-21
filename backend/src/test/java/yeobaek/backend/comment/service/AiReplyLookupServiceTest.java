package yeobaek.backend.comment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.ai.domain.AiReplyJob.Status;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.ai.repository.AiReplyLookup;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

@ExtendWith(MockitoExtension.class)
class AiReplyLookupServiceTest {

    private static final long REQUESTER_ID = 1L;
    private static final long CLUB_ID = 30L;
    private static final long QUESTION_COMMENT_ID = 40L;
    private static final long REPLY_COMMENT_ID = 50L;

    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private AiReplyJobRepository aiReplyJobRepository;
    @Mock
    private CommentRepository commentRepository;
    @InjectMocks
    private CommentService commentService;

    @Test
    @DisplayName("모임에 참여하지 않은 회원은 AI 답변을 조회할 수 없다")
    void nonMemberCannotFindAiReply() {
        given(clubMemberRepository.findJoinedByMemberIdAndClubId(REQUESTER_ID, CLUB_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    @Nested
    @DisplayName("모임 회원의 답변 결과 조회")
    class ReplyResult {

        @BeforeEach
        void joinClub() {
            given(clubMemberRepository.findJoinedByMemberIdAndClubId(REQUESTER_ID, CLUB_ID))
                    .willReturn(Optional.of(mock(ClubMember.class)));
        }

        @ParameterizedTest
        @EnumSource(value = Status.class, names = {"PENDING", "PROCESSING"})
        @DisplayName("답변이 대기 또는 처리 중이면 아직 반환할 댓글이 없다")
        void waitsUntilReplyIsPublished(Status status) {
            given(aiReplyJobRepository.findReply(CLUB_ID, QUESTION_COMMENT_ID, REQUESTER_ID))
                    .willReturn(Optional.of(new AiReplyLookup(status, null, QUESTION_COMMENT_ID)));

            assertThat(commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID)).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({"FAILED, AI_REPLY_FAILED", "REJECTED, AI_REPLY_REJECTED", "CANCELLED, AI_REPLY_CANCELLED"})
        @DisplayName("종료된 작업의 실패와 거절, 취소를 서로 다른 업무 오류로 알린다")
        void reportsTerminalFailure(Status status, ErrorCode expectedCode) {
            given(aiReplyJobRepository.findReply(CLUB_ID, QUESTION_COMMENT_ID, REQUESTER_ID))
                    .willReturn(Optional.of(new AiReplyLookup(status, null, QUESTION_COMMENT_ID)));

            assertThatThrownBy(() -> commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(expectedCode));
        }

        @Test
        @DisplayName("조회할 수 있는 작업이 없으면 작업 없음 오류를 반환한다")
        void reportsMissingReplyJob() {
            given(aiReplyJobRepository.findReply(CLUB_ID, QUESTION_COMMENT_ID, REQUESTER_ID))
                    .willReturn(Optional.empty());

            assertThatThrownBy(() -> commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_REPLY_JOB_NOT_FOUND));
        }

        @ParameterizedTest
        @EnumSource(value = Status.class, names = {"PENDING", "SUCCEEDED"})
        @DisplayName("원본 질문이 삭제됐으면 답변 게시 여부와 관계없이 취소로 응답한다")
        void reportsCancellationWhenOriginalQuestionWasDeleted(Status status) {
            Long replyCommentId = status == Status.SUCCEEDED ? REPLY_COMMENT_ID : null;
            given(aiReplyJobRepository.findReply(CLUB_ID, QUESTION_COMMENT_ID, REQUESTER_ID))
                    .willReturn(Optional.of(new AiReplyLookup(status, replyCommentId, null)));

            assertThatThrownBy(() -> commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_REPLY_CANCELLED));
        }

        @Test
        @DisplayName("완료된 작업의 답변이 삭제됐으면 취소로 응답한다")
        void reportsCancellationWhenPublishedReplyWasDeleted() {
            given(aiReplyJobRepository.findReply(CLUB_ID, QUESTION_COMMENT_ID, REQUESTER_ID))
                    .willReturn(Optional.of(new AiReplyLookup(Status.SUCCEEDED, REPLY_COMMENT_ID, QUESTION_COMMENT_ID)));
            given(commentRepository.findById(REPLY_COMMENT_ID)).willReturn(Optional.empty());

            assertThatThrownBy(() -> commentService.findAiReply(REQUESTER_ID, CLUB_ID, QUESTION_COMMENT_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_REPLY_CANCELLED));
        }
    }
}
