package yeobaek.backend.publicroom.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.ReadingPositionFixture;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;

class PublicRoomMemberTest {

    private final Book book = new Book(new BookTitle("책"), null, null, 2, null, null, null, List.of(), List.of());
    private final PublicRoomMember publicRoomMember = new PublicRoomMember(
            new Member(new Nickname("민서")), new PublicRoom(book));

    @Test
    @DisplayName("읽기 기록이 없는 회원은 진도가 없고 마지막 읽기 위치와 시각도 없다")
    void hasNoProgressBeforeReading() {
        assertThat(publicRoomMember.hasProgress()).isFalse();
        assertThat(publicRoomMember.getLastReadPosition()).isNull();
        assertThat(publicRoomMember.getLastReadAt()).isNull();
    }

    @Test
    @DisplayName("첫 진도 저장 시 회원의 읽기 기록을 생성한다")
    void createsReadingRecordOnFirstProgressSave() {
        ReadingPosition position = ReadingPositionFixture.at(1, 1, 3);
        LocalDateTime readAt = LocalDateTime.of(2026, 12, 12, 10, 0);

        publicRoomMember.updateProgress(position, readAt);

        assertThat(publicRoomMember.hasProgress()).isTrue();
        assertThat(publicRoomMember.getLastReadPosition()).isSameAs(position);
        assertThat(publicRoomMember.getLastReadAt()).isEqualTo(readAt);
    }
}
