package yeobaek.backend.club.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.dto.PreciseProgressResponse;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;

@ExtendWith(MockitoExtension.class)
class ProgressServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long CLUB_ID = 10L;
    private static final long CLUB_BOOK_ID = 20L;
    private static final long OTHER_BOOK_ID = 21L;
    private static final long REQUESTED_PASSAGE_ID = 30L;
    private static final long REQUESTED_SENTENCE_ID = 5012L;
    private static final LocalDateTime SAVED_READ_AT = LocalDateTime.of(2026, 1, 1, 12, 0);

    @Mock
    private ClubRepository clubRepository;
    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private PassageRepository passageRepository;
    @Mock
    private SentenceRepository sentenceRepository;
    @InjectMocks
    private ProgressService progressService;

    private Book book;
    private Club club;
    private ClubMember membership;
    private Passage second;

    @BeforeEach
    void setUp() {
        book = new Book(new BookTitle("운수 좋은 날"), null, null, 4, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", CLUB_BOOK_ID);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode("CODE01"));
        ReflectionTestUtils.setField(club, "id", CLUB_ID);
        membership = new ClubMember(new Member(new Nickname("독자")), club);
        second = new Passage(new Chapter(book, new ChapterTitle("1장"), 1), 2,
                List.of(new SentenceContent("두 번째 본문의 첫 문장"), new SentenceContent("두 번째 본문의 다음 문장")));
        ReflectionTestUtils.setField(second, "id", REQUESTED_PASSAGE_ID);
    }

    @Nested
    @DisplayName("문단만 지정한 진도 저장")
    class PassageOnlyProgress {

        @Test
        @DisplayName("문단을 지정하면 첫 문장과 글자 위치 0으로 저장하고 진도를 반환한다")
        void savesPassageStartAndReturnsProgress() {
            stubProgressUpdateLookups(second);
            LocalDateTime before = LocalDateTime.now();

            var response = progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID);

            assertThat(response.lastReadPassageSequence()).isEqualTo(2);
            assertThat(response.progressRate()).isEqualTo(50);
            assertThat(response.lastReadAt()).isBetween(before, LocalDateTime.now());
            assertSavedPassageStart(second);
            assertThat(membership.getLastReadAt()).isEqualTo(response.lastReadAt());
        }

        @Test
        @DisplayName("같은 문단에 정밀 위치가 저장되어 있으면 문단 시작으로 덮어쓴다")
        void overwritesPositionWithPassageStart() {
            ReadingPosition precisePosition = ReadingPosition.of(second, second.getSentences().get(1), 3);
            LocalDateTime previousReadAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            membership.updateProgress(precisePosition, previousReadAt);
            stubProgressUpdateLookups(second);

            progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID);

            assertSavedPassageStart(second);
        }

        @Test
        @DisplayName("모임에 참여하지 않았으면 진도 저장을 거절한다")
        void rejectsNonParticipant() {
            given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));

            assertThatThrownBy(() -> progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID))
                    .isInstanceOfSatisfying(ForbiddenException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
        }

        @Test
        @DisplayName("문단이 모임 도서에 속하지 않으면 진도 저장을 거절한다")
        void rejectsPassageFromAnotherBook() {
            Book other = new Book(new BookTitle("다른 책"), null, null, 1, null, null, null, null, null);
            ReflectionTestUtils.setField(other, "id", OTHER_BOOK_ID);
            Passage otherPassage = new Passage(new Chapter(other, new ChapterTitle("첫 장"), 1), 1,
                    List.of(new SentenceContent("다른 본문")));
            stubProgressUpdateLookups(otherPassage);

            assertThatThrownBy(() -> progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
            assertThat(membership.getLastReadPosition()).isNull();
        }

        @Test
        @DisplayName("모임 도서가 삭제되었으면 진도 저장을 거절한다")
        void rejectsDeletedBook() {
            book.delete();
            stubProgressUpdateLookups(second);

            assertThatThrownBy(() -> progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
            assertThat(membership.getLastReadPosition()).isNull();
        }

        @Test
        @DisplayName("모임이 없으면 진도 저장을 거절한다")
        void rejectsMissingClub() {
            assertThatThrownBy(() -> progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.CLUB_NOT_FOUND));
        }

        @Test
        @DisplayName("문단이 없으면 진도 저장을 거절한다")
        void rejectsMissingPassage() {
            given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
            given(clubMemberRepository.findByMemberIdAndClubId(MEMBER_ID, CLUB_ID)).willReturn(Optional.of(membership));

            assertThatThrownBy(() -> progressService.updateProgress(MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PASSAGE_NOT_FOUND));
        }

        private void assertSavedPassageStart(Passage passage) {
            ReadingPosition savedPosition = membership.getLastReadPosition();
            Sentence firstSentence = passage.getSentences().getFirst();

            assertThat(savedPosition.getPassage()).isSameAs(passage);
            assertThat(savedPosition.getSentence()).isSameAs(firstSentence);
            assertThat(savedPosition.getCharacterOffset()).isEqualTo(firstSentence.createCharacterOffset(0));
        }
    }

    @Nested
    @DisplayName("문장과 글자 위치를 지정한 진도 저장")
    class PrecisePositionProgress {

        private Sentence selectedSentence;

        @BeforeEach
        void setUp() {
            selectedSentence = second.getSentences().get(1);
            ReflectionTestUtils.setField(selectedSentence, "id", REQUESTED_SENTENCE_ID);
        }

        @Test
        @DisplayName("문장과 글자 위치를 지정하면 해당 위치를 저장하고 반환한다")
        void savesAndReturnsPrecisePosition() {
            stubProgressUpdateLookups(second);
            given(sentenceRepository.findById(REQUESTED_SENTENCE_ID)).willReturn(Optional.of(selectedSentence));
            LocalDateTime before = LocalDateTime.now();

            var response = progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3);

            ReadingPosition savedPosition = membership.getLastReadPosition();
            assertThat(savedPosition.getPassage()).isSameAs(second);
            assertThat(savedPosition.getSentence()).isSameAs(selectedSentence);
            assertThat(savedPosition.getCharacterOffset()).isEqualTo(selectedSentence.createCharacterOffset(3));
            assertThat(response).isEqualTo(new PreciseProgressResponse(second.getId(), selectedSentence.getId(), 3));
            assertThat(membership.getLastReadAt()).isBetween(before, LocalDateTime.now());
        }

        @Test
        @DisplayName("문장이 없으면 진도 저장을 거절한다")
        void rejectsMissingSentence() {
            ReadingPosition savedPosition = savePositionBeforeRequest();
            stubProgressUpdateLookups(second);

            assertThatThrownBy(() -> progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.SENTENCE_NOT_FOUND));
            assertReadingRecordUnchanged(savedPosition);
        }

        @Test
        @DisplayName("모임에 참여하지 않았으면 진도 저장을 거절한다")
        void rejectsNonParticipant() {
            given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));

            assertThatThrownBy(() -> progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3))
                    .isInstanceOfSatisfying(ForbiddenException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
        }

        @Test
        @DisplayName("모임에서 탈퇴했으면 진도 저장을 거절한다")
        void rejectsLeftMembership() {
            ReadingPosition savedPosition = savePositionBeforeRequest();
            membership.leave();
            given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
            given(clubMemberRepository.findByMemberIdAndClubId(MEMBER_ID, CLUB_ID))
                    .willReturn(Optional.of(membership));

            assertThatThrownBy(() -> progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3))
                    .isInstanceOfSatisfying(ForbiddenException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
            assertReadingRecordUnchanged(savedPosition);
        }

        @Test
        @DisplayName("문단이 모임 도서에 속하지 않으면 진도 저장을 거절한다")
        void rejectsPassageFromAnotherBook() {
            ReadingPosition savedPosition = savePositionBeforeRequest();
            Book anotherBook = new Book(new BookTitle("다른 책"), null, null, 1, null, null, null, null, null);
            ReflectionTestUtils.setField(anotherBook, "id", OTHER_BOOK_ID);
            Passage anotherPassage = new Passage(new Chapter(anotherBook, new ChapterTitle("첫 장"), 1), 1,
                    List.of(new SentenceContent("다른 책의 문장")));
            stubProgressUpdateLookups(anotherPassage);

            assertThatThrownBy(() -> progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
            assertReadingRecordUnchanged(savedPosition);
        }

        @Test
        @DisplayName("모임 도서가 삭제되었으면 진도 저장을 거절한다")
        void rejectsDeletedBook() {
            ReadingPosition savedPosition = savePositionBeforeRequest();
            book.delete();
            stubProgressUpdateLookups(second);

            assertThatThrownBy(() -> progressService.updateProgress(
                    MEMBER_ID, CLUB_ID, REQUESTED_PASSAGE_ID, REQUESTED_SENTENCE_ID, 3))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
            assertReadingRecordUnchanged(savedPosition);
        }

        private ReadingPosition savePositionBeforeRequest() {
            ReadingPosition position = ReadingPosition.of(second, second.getSentences().getFirst(), 1);
            membership.updateProgress(position, SAVED_READ_AT);
            return position;
        }

        private void assertReadingRecordUnchanged(ReadingPosition savedPosition) {
            assertThat(membership.getLastReadPosition()).isSameAs(savedPosition);
            assertThat(membership.getLastReadAt()).isEqualTo(SAVED_READ_AT);
        }
    }

    private void stubProgressUpdateLookups(Passage passage) {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findByMemberIdAndClubId(MEMBER_ID, CLUB_ID)).willReturn(Optional.of(membership));
        given(passageRepository.findById(REQUESTED_PASSAGE_ID)).willReturn(Optional.of(passage));
    }
}
