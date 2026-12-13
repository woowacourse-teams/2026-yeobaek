package yeobaek.backend.ai.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 초대된 AI가 모임 회원들의 현재 진도를 기준으로 자동 댓글을 계획해야 한다는 요청.
 */
@Entity
@Table(name = "ai_auto_comment_plan_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiAutoCommentPlanRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ai_participant_id", nullable = false, updatable = false)
    private AiParticipant participant;

    public AiAutoCommentPlanRequest(AiParticipant participant) {
        if (participant == null) {
            throw new IllegalArgumentException("자동 댓글을 계획할 AI 참여자가 필요합니다.");
        }
        this.participant = participant;
    }
}
