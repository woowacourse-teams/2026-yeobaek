package yeobaek.backend.club.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;

@Entity
@Table(name = "club_members", uniqueConstraints = {
        @UniqueConstraint(name = "uk_club_members_member_club", columnNames = {"member_id", "club_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClubMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id")
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id")
    private Club club;

    @OneToOne(mappedBy = "clubMember", fetch = FetchType.LAZY,
            cascade = CascadeType.ALL, orphanRemoval = true)
    @Getter(AccessLevel.NONE)
    private ClubMemberLastRead lastRead;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) default 'JOINED'")
    private ClubMemberStatus status = ClubMemberStatus.JOINED;

    public ClubMember(Member member, Club club) {
        this.member = member;
        this.club = club;
    }

    public void updateProgress(ReadingPosition position, LocalDateTime readAt) {
        if (lastRead == null) {
            lastRead = new ClubMemberLastRead(this, position, readAt);
            return;
        }
        lastRead.update(position, readAt);
    }

    public void rejoin() {
        this.status = ClubMemberStatus.JOINED;
    }

    public void leave() {
        this.status = ClubMemberStatus.LEFT;
    }

    public boolean isJoined() {
        return status == ClubMemberStatus.JOINED;
    }

    public boolean isOwnedBy(Long memberId) {
        return member.getId().equals(memberId);
    }

    public int progressRate() {
        return lastRead.progressRate(club.totalPassageCount()).roundedPercentage();
    }

    public ReadingPosition getLastReadPosition() {
        return lastRead == null ? null : lastRead.getLastReadPosition();
    }

    public Passage getLastReadPassage() {
        ReadingPosition position = getLastReadPosition();
        return position == null ? null : position.getPassage();
    }

    public LocalDateTime getLastReadAt() {
        return lastRead == null ? null : lastRead.getLastReadAt();
    }

    public void ensureBookAvailable() {
        club.ensureBookAvailable();
    }

    public void ensureJoined() {
        if (!isJoined()) {
            throw new ForbiddenException(
                    ErrorCode.NOT_CLUB_MEMBER,
                    "모임에 참여 중인 회원이 아닙니다.",
                    membershipLogContext());
        }
    }

    public void ensureCanRead(Passage passage) {
        ensureJoined();
        club.ensureReadablePassage(passage);
    }

    private Map<String, String> membershipLogContext() {
        Map<String, String> context = new HashMap<>();
        if (member.getId() != null) {
            context.put("memberId", member.getId().toString());
        }
        if (club.getId() != null) {
            context.put("clubId", club.getId().toString());
        }
        return context;
    }
}
