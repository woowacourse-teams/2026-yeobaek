package yeobaek.backend.publicroom.domain;

import jakarta.persistence.AssociationOverride;
import jakarta.persistence.AssociationOverrides;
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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import yeobaek.backend.book.domain.vo.PassageCount;
import yeobaek.backend.book.domain.vo.ProgressRate;
import yeobaek.backend.book.domain.vo.ReadingPosition;

@Entity
@Table(name = "public_room_member_last_reads", uniqueConstraints = {
        @UniqueConstraint(name = "uk_public_room_member_last_reads_member", columnNames = "public_room_member_id")
})
@Getter(AccessLevel.PACKAGE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PublicRoomMemberLastRead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "public_room_member_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private PublicRoomMember publicRoomMember;

    @Embedded
    @AssociationOverrides({
            @AssociationOverride(name = "passage",
                    joinColumns = @JoinColumn(name = "last_read_passage_id", nullable = true)),
            @AssociationOverride(name = "sentence",
                    joinColumns = @JoinColumn(name = "last_read_sentence_id", nullable = true))
    })
    @AttributeOverride(name = "characterOffset.offset",
            column = @Column(name = "last_read_character_offset", nullable = true))
    private ReadingPosition lastReadPosition;

    @Column
    private LocalDateTime lastReadAt;

    PublicRoomMemberLastRead(PublicRoomMember publicRoomMember, ReadingPosition lastReadPosition,
                             LocalDateTime lastReadAt) {
        this.publicRoomMember = publicRoomMember;
        this.lastReadPosition = lastReadPosition;
        this.lastReadAt = lastReadAt;
    }

    void update(ReadingPosition position, LocalDateTime readAt) {
        this.lastReadPosition = position;
        this.lastReadAt = readAt;
    }

    ProgressRate progressRate(PassageCount totalCount) {
        return ProgressRate.calculate(lastReadPosition, totalCount);
    }
}
