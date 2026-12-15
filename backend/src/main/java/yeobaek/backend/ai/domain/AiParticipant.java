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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

@Entity
@Table(name = "ai_participants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "persona_id", nullable = false)
    private AiPersona persona;

    @Column(name = "active", nullable = false)
    @Getter(AccessLevel.NONE)
    private boolean participating;

    public AiParticipant(Club club, AiPersona persona) {
        if (club == null || persona == null) {
            throw new IllegalArgumentException("AI 참여에 모임과 페르소나가 필요합니다.");
        }

        this.club = club;
        this.persona = persona;
        this.participating = true;
    }

    public boolean participatesIn(Long clubId) {
        return participating && club.getId().equals(clubId);
    }

    public void expel() {
        participating = false;
    }

    public void rejoin() {
        if (participating) {
            throw new BadRequestException(ErrorCode.AI_ALREADY_PARTICIPATING, "이미 모임에 참여 중인 AI입니다.");
        }
        participating = true;
    }
}
