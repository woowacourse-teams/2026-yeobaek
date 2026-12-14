package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "ai_participant_invitations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiParticipantInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ai_participant_id", nullable = false, updatable = false)
    private AiParticipant participant;

    @Column(name = "invited_at", nullable = false, updatable = false)
    private LocalDateTime invitedAt;

    public AiParticipantInvitation(AiParticipant participant, LocalDateTime invitedAt) {
        if (participant == null || invitedAt == null) {
            throw new IllegalArgumentException("초대된 AI 참여자와 초대 시각이 필요합니다.");
        }
        this.participant = participant;
        this.invitedAt = invitedAt;
    }
}
