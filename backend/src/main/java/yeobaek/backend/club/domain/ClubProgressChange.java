package yeobaek.backend.club.domain;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import yeobaek.backend.book.domain.vo.ContentSequence;

/**
 * 모임 회원의 진도가 갱신됐다는 사실. 회원당 한 행이며 마지막 진도만 남는다.
 * 진도 갱신은 이 변경을 누가 어떻게 소비하는지 알지 못한다.
 */
@Entity
@Table(name = "club_progress_changes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClubProgressChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_member_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ClubMember clubMember;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "passage_sequence", nullable = false))
    private ContentSequence passageSequence;

    @Column(name = "changed_at", nullable = false)
    private LocalDateTime changedAt;

    @Column(name = "pending", nullable = false)
    @Getter(AccessLevel.NONE)
    private boolean pending;

    public boolean isPending() {
        return pending;
    }

    public void consume() {
        pending = false;
    }

    public Long getClubId() {
        return clubMember.getClub().getId();
    }
}
