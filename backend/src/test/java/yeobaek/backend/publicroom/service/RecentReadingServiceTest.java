package yeobaek.backend.publicroom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.BookStatus;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ReadingPositionFixture;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.service.BookCoverUrlResolver;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.domain.PublicRoomMember;
import yeobaek.backend.publicroom.dto.ClubReadingSpaceResponse;
import yeobaek.backend.publicroom.dto.PublicRoomReadingSpaceResponse;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;

@ExtendWith(MockitoExtension.class)
class RecentReadingServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long BOOK_ID = 10L;
    private static final long CLUB_ID = 20L;
    private static final long PUBLIC_ROOM_ID = 30L;
    private static final LocalDateTime READ_AT = LocalDateTime.of(2026, 1, 1, 12, 0);

    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private PublicRoomMemberRepository publicRoomMemberRepository;
    @Mock
    private AuthorBookRepository authorBookRepository;
    @Mock
    private BookCoverUrlResolver bookCoverUrlResolver;
    @InjectMocks
    private RecentReadingService recentReadingService;

    private Book book;
    private Club club;
    private PublicRoom publicRoom;
    private Member reader;
    private Passage passage;

    @BeforeEach
    void setUp() {
        book = new Book(new BookTitle("이어 읽는 책"), null, null, 4, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", BOOK_ID);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode("READ01"));
        ReflectionTestUtils.setField(club, "id", CLUB_ID);
        publicRoom = new PublicRoom(book);
        ReflectionTestUtils.setField(publicRoom, "id", PUBLIC_ROOM_ID);
        reader = new Member(new Nickname("독자"));
        passage = new Passage(new Chapter(book, new ChapterTitle("첫 장"), 1), 2,
                List.of(new SentenceContent("저장한 본문")));
    }

    @Test
    @DisplayName("모임과 공개방 모두 읽은 기록이 없으면 최근 읽기도 없다")
    void noReadingHistory() {
        assertThat(recentReadingService.findRecent(MEMBER_ID)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("한 공간에만 기록이 있으면 삭제된 도서도 저장 위치와 읽은 시각을 보존한다")
    void preservesOnlyReadingIncludingDeletedBook(boolean publicRoomReading) {
        if (publicRoomReading) {
            given(publicRoomMemberRepository.findReadingsByMemberId(MEMBER_ID))
                    .willReturn(List.of(publicReading(READ_AT)));
        } else {
            given(clubMemberRepository.findAllJoinedWithLastReadingByMemberId(MEMBER_ID))
                    .willReturn(List.of(clubReading(READ_AT)));
        }
        book.delete();

        var response = recentReadingService.findRecent(MEMBER_ID).orElseThrow();

        assertThat(response.space()).isEqualTo(publicRoomReading
                ? new PublicRoomReadingSpaceResponse(PUBLIC_ROOM_ID)
                : new ClubReadingSpaceResponse(CLUB_ID, club.getName()));
        assertThat(response.book().status()).isEqualTo(BookStatus.DELETED);
        assertThat(response.lastReadPassageSequence()).isEqualTo(2);
        assertThat(response.progressRate()).isEqualTo(50);
        assertThat(response.lastReadAt()).isEqualTo(READ_AT);
    }

    private ClubMember clubReading(LocalDateTime at) {
        ClubMember reading = new ClubMember(reader, club);
        reading.updateProgress(ReadingPositionFixture.at(2, 1, 0), at);
        return reading;
    }

    private PublicRoomMember publicReading(LocalDateTime at) {
        PublicRoomMember reading = new PublicRoomMember(reader, publicRoom);
        reading.updateProgress(passage, at);
        return reading;
    }
}
