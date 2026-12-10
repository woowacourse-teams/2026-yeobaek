package yeobaek.backend.club.domain;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.HashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.PassageCount;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

@Entity
@Table(name = "clubs", uniqueConstraints = {
        @UniqueConstraint(name = "uk_clubs_join_code", columnNames = "join_code")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Club {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "name", nullable = false, length = ClubName.MAX_LENGTH))
    private ClubName name;

    @OneToOne(mappedBy = "club", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @Getter(AccessLevel.NONE)
    private ClubBook clubBook;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "join_code", nullable = false, length = 10))
    private JoinCode joinCode;

    public Club(ClubName name, Book book, JoinCode joinCode) {
        if (name == null) {
            throw new IllegalArgumentException("모임 이름은 필수입니다.");
        }
        this.name = name;
        this.clubBook = new ClubBook(this, book);
        this.joinCode = joinCode;
    }

    public String getName() {
        return name.value();
    }

    public String getJoinCode() {
        return joinCode.value();
    }

    public Book getBook() {
        return clubBook.getBook();
    }

    public boolean isReading(Passage passage) {
        return passage.belongsTo(getBook());
    }

    public boolean isReading(Sentence sentence) {
        return sentence.belongsTo(getBook());
    }

    public PassageCount totalPassageCount() {
        return getBook().getPassageCount();
    }

    public void ensureReadablePassage(Passage passage) {
        if (!isReading(passage)) {
            throw new BadRequestException(
                    ErrorCode.INVALID_REQUEST,
                    "해당 모임의 도서에 속한 문단이 아닙니다.",
                    readingLogContext(passage));
        }
        ensureBookAvailable();
    }

    public void ensureBookAvailable() {
        getBook().ensureAvailable();
    }

    private Map<String, String> readingLogContext(Passage passage) {
        Map<String, String> context = new HashMap<>();
        if (getId() != null) {
            context.put("clubId", getId().toString());
        }
        if (passage.getId() != null) {
            context.put("passageId", passage.getId().toString());
        }
        return context;
    }
}
