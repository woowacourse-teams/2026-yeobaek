package yeobaek.backend.comment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.member.domain.Member;

class AiCommentTest {

    private static final long CLUB_ID = 7L;
    private static final long MEMBER_ID = 1L;

    @Test
    @DisplayName("AI 질문은 작성자와 질문 대상이 지정된 상태로 생성된다")
    void createsQuestionWithWriterAndTarget() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        ClubMember membership = mock(ClubMember.class);
        given(membership.getClub()).willReturn(club);
        Member writer = mock(Member.class);
        given(membership.getMember()).willReturn(writer);
        AiParticipant participant = new AiParticipant(club, new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "지침"));

        Comment question = Comment.question(membership, mock(Sentence.class), new CommentContent("질문"), participant);

        assertThat(question).extracting(Comment::getWriter, Comment::getQuestionTargetAiParticipant)
                .containsExactly(writer, participant);
    }

    @Test
    @DisplayName("추방된 AI를 질문 대상으로 지정할 수 없다")
    void rejectsExpelledQuestionTarget() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        ClubMember membership = mock(ClubMember.class);
        given(membership.getClub()).willReturn(club);
        AiParticipant participant = new AiParticipant(club, new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "지침"));
        participant.expel();

        assertThatThrownBy(() -> Comment.question(membership, mock(Sentence.class), new CommentContent("질문"), participant))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("질문 대상 AI는 해당 모임에 참여 중이어야 합니다.");
    }

    @Test
    @DisplayName("AI 답변은 질문과 같은 문장과 모임에 속한다")
    void replyBelongsToTheQuestionSentenceAndClub() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        ClubMember membership = mock(ClubMember.class);
        given(membership.getClub()).willReturn(club);
        given(membership.getMember()).willReturn(mock(Member.class));
        Sentence sentence = mock(Sentence.class);
        AiParticipant participant = new AiParticipant(club, new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "질문하며 답한다"));
        Comment question = Comment.question(membership, sentence, new CommentContent("어떻게 생각하나요?"), participant);

        Comment reply = Comment.aiReply(question, participant, new CommentContent("다른 관점에서 생각해 봅시다."));

        assertThat(reply).extracting(Comment::getSentence, Comment::getClubId)
                .containsExactly(sentence, CLUB_ID);
    }

    @Test
    @DisplayName("AI 답변의 작성자는 AI이며 회원은 답변의 작성자가 아니다")
    void identifiesAiAsTheReplyAuthor() {
        Comment reply = aiReply();

        assertThat(reply.isAiComment()).isTrue();
        assertThat(reply.isWrittenBy(MEMBER_ID)).isFalse();
        assertThat(reply.isWrittenByAny(Set.of(MEMBER_ID))).isFalse();
    }

    @Test
    @DisplayName("회원은 AI 답변을 신고할 수 있다")
    void memberCanReportAiReply() {
        Comment reply = aiReply();

        assertThatCode(() -> reply.ensureReportableBy(MEMBER_ID)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("추방된 AI는 모임에 답변을 남길 수 없다")
    void expelledParticipantCannotAnswer() {
        Club club = mock(Club.class);
        AiParticipant participant = new AiParticipant(club, new AiPersona("페르소나", "123e4567-e89b-12d3-a456-426614174000", "지침"));
        participant.expel();
        Comment question = mock(Comment.class);
        given(question.getClubId()).willReturn(CLUB_ID);

        assertThatThrownBy(() -> Comment.aiReply(question, participant, new CommentContent("답변")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private Comment aiReply() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        AiParticipant participant = new AiParticipant(club, new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "지침"));
        Comment question = mock(Comment.class);
        given(question.getClubId()).willReturn(CLUB_ID);
        return Comment.aiReply(question, participant, new CommentContent("답변"));
    }
}
