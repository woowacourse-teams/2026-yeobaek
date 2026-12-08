package yeobaek.backend.comment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.ai.domain.AiReplyJob.Status;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.ai.repository.AiReplyLookup;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

@ExtendWith(MockitoExtension.class)
class AiReplyLookupServiceTest {

    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private AiReplyJobRepository aiReplyJobRepository;
    @InjectMocks
    private CommentService commentService;

    @Test
    @DisplayName("모임에 참여하지 않은 회원은 AI 답변을 조회할 수 없다")
    void nonMemberCannotFindAiReply() {
        given(clubMemberRepository.existsJoinedByMemberIdAndClubId(1L, 30L)).willReturn(false);

        assertThatThrownBy(() -> commentService.findAiReply(1L, 30L, 40L))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    @Test
    @DisplayName("원본 질문이 삭제되면 게시된 AI 답변도 취소로 응답한다")
    void reportsCancellationWhenOriginalQuestionWasDeleted() {
        given(clubMemberRepository.existsJoinedByMemberIdAndClubId(1L, 30L)).willReturn(true);
        given(aiReplyJobRepository.findReply(30L, 40L, 1L))
                .willReturn(Optional.of(new AiReplyLookup(Status.SUCCEEDED, 50L, null)));

        assertThatThrownBy(() -> commentService.findAiReply(1L, 30L, 40L))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_REPLY_CANCELLED));
    }
}
