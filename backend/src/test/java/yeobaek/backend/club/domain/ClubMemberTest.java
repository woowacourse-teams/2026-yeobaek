package yeobaek.backend.club.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.Collections;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.ReadingPositionFixture;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;

class ClubMemberTest {

    @Test
    @DisplayName("모임 참여 정보는 참여 중 상태로 생성된다")
    void statusStartsJoined() {
        ClubMember clubMember = new ClubMember(
                new Member(new Nickname("민서")), new Club(new ClubName("1기"), new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null), new JoinCode("CODE01")));

        assertThat(clubMember.getStatus()).isEqualTo(ClubMemberStatus.JOINED);
        assertThat(clubMember.isJoined()).isTrue();
    }

    @Test
    @DisplayName("모임을 탈퇴한 후 재가입할 수 있다")
    void leaveAndRejoin() {
        ClubMember clubMember = new ClubMember(
                new Member(new Nickname("민서")), new Club(new ClubName("1기"), new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null), new JoinCode("CODE01")));

        clubMember.leave();

        assertThat(clubMember.getStatus()).isEqualTo(ClubMemberStatus.LEFT);
        assertThat(clubMember.isJoined()).isFalse();

        clubMember.rejoin();

        assertThat(clubMember.getStatus()).isEqualTo(ClubMemberStatus.JOINED);
        assertThat(clubMember.isJoined()).isTrue();
    }

    @Test
    @DisplayName("본인의 회원 id를 전달하면 참을 반환한다")
    void isOwnedByWhenIdMatches() {
        Member member = new Member(new Nickname("민서"));
        ReflectionTestUtils.setField(member, "id", 1L);
        ClubMember clubMember = new ClubMember(member, new Club(new ClubName("1기"), new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null), new JoinCode("CODE01")));

        assertThat(clubMember.isOwnedBy(1L)).isTrue();
    }

    @Test
    @DisplayName("다른 회원의 id를 전달하면 거짓을 반환한다")
    void isNotOwnedByWhenIdDiffers() {
        Member member = new Member(new Nickname("민서"));
        ReflectionTestUtils.setField(member, "id", 1L);
        ClubMember clubMember = new ClubMember(member, new Club(new ClubName("1기"), new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null), new JoinCode("CODE01")));

        assertThat(clubMember.isOwnedBy(2L)).isFalse();
    }

    @Test
    @DisplayName("읽기 기록이 없는 회원은 마지막 읽기 위치와 시각이 없다")
    void hasNoLastReadBeforeReading() {
        ClubMember clubMember = clubMember(book(1L));

        assertThat(clubMember.getLastReadPosition()).isNull();
        assertThat(clubMember.getLastReadAt()).isNull();
    }

    @Test
    @DisplayName("첫 진도 저장 시 회원의 읽기 기록을 생성한다")
    void createsReadingRecordOnFirstProgressSave() {
        ClubMember clubMember = clubMember(book(1L));
        ReadingPosition position = ReadingPositionFixture.at(1, 1, 3);
        LocalDateTime readAt = LocalDateTime.of(2026, 12, 12, 10, 0);

        clubMember.updateProgress(position, readAt);

        assertThat(clubMember.getLastReadPosition()).isSameAs(position);
        assertThat(clubMember.getLastReadAt()).isEqualTo(readAt);
    }

    @Test
    @DisplayName("참여 중인 회원은 모임의 이용 가능한 도서에 속한 문단을 읽을 수 있다")
    void ensureCanReadJoinedClubBookPassage() {
        Book book = book(1L);
        ClubMember clubMember = clubMember(book);

        assertThatCode(() -> clubMember.ensureCanRead(passage(book, 11L)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("참여 중이어도 모임에서 읽을 수 없는 문단이면 거절한다")
    void ensureCanReadRejectsOtherBookPassage() {
        Book clubBook = book(1L);
        Book otherBook = book(2L);
        ClubMember clubMember = clubMember(clubBook);

        assertThatThrownBy(() -> clubMember.ensureCanRead(passage(otherBook, 11L)))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("모임에서 읽을 수 있는 문단이어도 탈퇴한 회원이면 거절한다")
    void ensureCanReadRejectsLeftMember() {
        Book book = book(1L);
        ClubMember clubMember = clubMember(book);
        Passage passage = passage(book, 11L);
        clubMember.leave();

        assertThatThrownBy(() -> clubMember.ensureCanRead(passage))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    @Test
    @DisplayName("탈퇴한 회원은 참여 상태 검증에서 거절된다")
    void ensureJoinedRejectsLeftMember() {
        ClubMember clubMember = clubMember(book(1L));
        clubMember.leave();

        assertThatThrownBy(clubMember::ensureJoined)
                .isInstanceOfSatisfying(ForbiddenException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    private ClubMember clubMember(Book book) {
        Member member = new Member(new Nickname("민서"));
        ReflectionTestUtils.setField(member, "id", 7L);
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));
        ReflectionTestUtils.setField(club, "id", 5L);
        return new ClubMember(member, club);
    }

    private Book book(Long id) {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", id);
        return book;
    }

    private Passage passage(Book book, Long id) {
        Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);
        Passage passage = new Passage(chapter, 1, Collections.singletonList(new SentenceContent("본문")));
        ReflectionTestUtils.setField(passage, "id", id);
        return passage;
    }
}
