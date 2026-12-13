package yeobaek.backend.club.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.ReadingPositionFixture;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;

class ClubMemberLastReadTest {

    private final Book book = new Book(new BookTitle("책"), null, null, 1, null, null, null, List.of(), List.of());
    private final ClubMember clubMember = new ClubMember(
            new Member(new Nickname("민서")), new Club(new ClubName("모임"), book, new JoinCode("CODE01")));
    private final LocalDateTime readAt = LocalDateTime.of(2026, 12, 12, 10, 0);

    @Test
    @DisplayName("읽기 위치와 마지막 읽은 시각으로 기록을 생성한다")
    void createsWithReadingPositionAndReadAt() {
        ReadingPosition position = ReadingPositionFixture.at(1, 1, 3);

        ClubMemberLastRead lastRead = new ClubMemberLastRead(clubMember, position, readAt);

        assertThat(lastRead.getLastReadPosition())
                .extracting(saved -> saved.getPassage().getId(), saved -> saved.getSentence().getId(),
                        saved -> saved.getCharacterOffset().value())
                .containsExactly(position.getPassage().getId(), position.getSentence().getId(),
                        position.getCharacterOffset().value());
        assertThat(lastRead.getLastReadAt()).isEqualTo(readAt);
    }

    @ParameterizedTest(name = "변경 후 문단 순서={0}, 문장 순서={1}, 글자 위치={2}")
    @CsvSource({
            "2, 1, 3", // 문단 변경
            "1, 2, 3", // 같은 문단에서 문장만 변경
            "1, 1, 7"  // 같은 문장에서 글자 위치만 변경
    })
    @DisplayName("문단·문장·글자 위치가 바뀌면 전달한 위치와 마지막 읽은 시각으로 갱신한다")
    void updatesReadingPositionAndReadAt(int passageSequence, int sentenceSequence, int characterOffset) {
        ReadingPosition position = ReadingPositionFixture.at(1, 1, 3);
        ClubMemberLastRead lastRead = new ClubMemberLastRead(clubMember, position, readAt);
        ReadingPosition newPosition = ReadingPositionFixture.at(passageSequence, sentenceSequence, characterOffset);
        LocalDateTime newReadAt = readAt.plusMinutes(1);

        lastRead.update(newPosition, newReadAt);

        assertThat(lastRead.getLastReadPosition())
                .extracting(saved -> saved.getPassage().getId(), saved -> saved.getSentence().getId(),
                        saved -> saved.getCharacterOffset().value())
                .containsExactly(newPosition.getPassage().getId(), newPosition.getSentence().getId(), characterOffset);
        assertThat(lastRead.getLastReadAt()).isEqualTo(newReadAt);
    }

    @ParameterizedTest(name = "재독 위치의 문단 순서={0}, 문장 순서={1}, 글자 위치={2}")
    @CsvSource({
            "1, 2, 7", // 앞 문단 재독
            "2, 1, 7", // 같은 문단의 앞 문장 재독
            "2, 2, 3"  // 같은 문장의 앞부분 재독
    })
    @DisplayName("앞부분을 다시 읽으면 해당 읽기 위치와 시각으로 갱신한다")
    void overwritesWithEarlierReadingPosition(int passageSequence, int sentenceSequence, int characterOffset) {
        ReadingPosition position = ReadingPositionFixture.at(2, 2, 7);
        ClubMemberLastRead lastRead = new ClubMemberLastRead(clubMember, position, readAt);
        ReadingPosition earlierPosition = ReadingPositionFixture.at(passageSequence, sentenceSequence,
                characterOffset);
        LocalDateTime newReadAt = readAt.plusMinutes(1);

        lastRead.update(earlierPosition, newReadAt);

        assertThat(lastRead.getLastReadPosition())
                .extracting(saved -> saved.getPassage().getId(), saved -> saved.getSentence().getId(),
                        saved -> saved.getCharacterOffset().value())
                .containsExactly(earlierPosition.getPassage().getId(), earlierPosition.getSentence().getId(),
                        characterOffset);
        assertThat(lastRead.getLastReadAt()).isEqualTo(newReadAt);
    }

    @Test
    @DisplayName("같은 읽기 위치를 다시 저장해도 마지막 읽은 시각은 갱신한다")
    void updatesReadAtForSameReadingPosition() {
        ReadingPosition position = ReadingPositionFixture.at(1, 1, 3);
        ClubMemberLastRead lastRead = new ClubMemberLastRead(clubMember, position, readAt);
        ReadingPosition samePosition = ReadingPositionFixture.at(1, 1, 3);
        LocalDateTime newReadAt = readAt.plusMinutes(1);

        lastRead.update(samePosition, newReadAt);

        assertThat(lastRead.getLastReadPosition())
                .extracting(saved -> saved.getPassage().getId(), saved -> saved.getSentence().getId(),
                        saved -> saved.getCharacterOffset().value())
                .containsExactly(position.getPassage().getId(), position.getSentence().getId(),
                        position.getCharacterOffset().value());
        assertThat(lastRead.getLastReadAt()).isEqualTo(newReadAt);
    }
}
