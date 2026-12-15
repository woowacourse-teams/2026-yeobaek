package yeobaek.backend.publicroom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.book.service.BookCoverUrlResolver;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.domain.PublicRoomMember;
import yeobaek.backend.publicroom.dto.PublicRoomSort;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.publicroom.repository.PublicRoomVisitorCount;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;

@ExtendWith(MockitoExtension.class)
class PublicRoomServiceTest {

    @Mock
    private PublicRoomRepository publicRoomRepository;
    @Mock
    private PublicRoomMemberRepository publicRoomMemberRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private PassageRepository passageRepository;
    @Mock
    private SentenceRepository sentenceRepository;
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private AuthorBookRepository authorBookRepository;
    @Mock
    private BookCoverUrlResolver bookCoverUrlResolver;
    @Mock
    private PublicRoomVisitorCount visitorCount;
    @InjectMocks
    private PublicRoomService publicRoomService;

    private Book book;
    private PublicRoom room;
    private PublicRoomMember membership;
    private Passage passage;

    @BeforeEach
    void setUp() {
        book = new Book(new BookTitle("공개방 도서"), null, null, 4, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", 20L);
        room = new PublicRoom(book);
        ReflectionTestUtils.setField(room, "id", 10L);
        membership = new PublicRoomMember(new Member(new Nickname("독자")), room);
        passage = new Passage(new Chapter(book, new ChapterTitle("첫 장"), 1), 2,
                List.of(new SentenceContent("첫 번째 문장의 본문"), new SentenceContent("두 번째 문장의 본문")));
        ReflectionTestUtils.setField(passage, "id", 30L);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("검색어가 비어 있으면 전체 활성 방을 방문 수 순서로 반환한다")
    void sortActiveRoomsWithoutKeyword(String keyword) {
        PublicRoom other = new PublicRoom(book);
        ReflectionTestUtils.setField(other, "id", 11L);
        given(publicRoomRepository.findAllActiveWithBook()).willReturn(List.of(room, other));
        given(publicRoomMemberRepository.countVisitorsByPublicRoomIds(List.of(10L, 11L)))
                .willReturn(List.of(visitorCount));
        given(visitorCount.getPublicRoomId()).willReturn(11L);
        given(visitorCount.getVisitorCount()).willReturn(3L);

        var response = publicRoomService.findAll(1L, PublicRoomSort.MOST_VISITED, keyword);

        assertThat(response.publicRooms()).extracting(result -> result.publicRoomId()).containsExactly(11L, 10L);
        assertThat(response.publicRooms()).allSatisfy(result -> assertThat(result.myProgress()).isNull());
    }

    @Test
    @DisplayName("방문 시각을 갱신해도 마지막 읽기 위치는 유지한다")
    void visitPreservesProgress() {
        LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        ReadingPosition position = ReadingPosition.of(passage, passage.getSentences().get(1), 3);
        membership.updateProgress(position, readAt);
        givenMembership();
        LocalDateTime before = LocalDateTime.now();

        publicRoomService.visit(1L, 10L);

        assertThat(membership.getLastVisitedAt()).isBetween(before, LocalDateTime.now());
        assertThat(membership.getLastReadPosition()).isSameAs(position);
        assertThat(membership.getLastReadAt()).isEqualTo(readAt);
    }

    @Test
    @DisplayName("공개방 도서가 삭제되었으면 방문을 거절한다")
    void rejectsVisitForDeletedBook() {
        book.delete();
        given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));

        assertThatThrownBy(() -> publicRoomService.visit(1L, 10L))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));

    }

    @Nested
    @DisplayName("공개방 상세 조회")
    class DetailQuery {

        @Test
        @DisplayName("미방문 공개방도 가입 없이 상세를 조회한다")
        void detailBeforeVisit() {
            given(publicRoomRepository.findWithBookById(10L)).willReturn(Optional.of(room));

            var response = publicRoomService.findDetail(1L, 10L);

            assertThat(response.publicRoomId()).isEqualTo(10L);
            assertThat(response.myProgress()).isNull();
            assertThat(response.lastVisitedAt()).isNull();
        }

        @Test
        @DisplayName("공개방이 없으면 상세 조회를 거절한다")
        void rejectsDetailForMissingRoom() {
            assertThatThrownBy(() -> publicRoomService.findDetail(1L, 10L))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PUBLIC_ROOM_NOT_FOUND));
        }

        @Test
        @DisplayName("공개방 상세는 저장한 문장과 글자 위치를 진도에 포함하고 방문 시각을 유지한다")
        void detailsIncludeSavedReadingPosition() {
            Sentence sentence = passage.getSentences().get(1);
            ReflectionTestUtils.setField(sentence, "id", 40L);
            ReadingPosition position = ReadingPosition.of(passage, sentence, 3);
            LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            LocalDateTime visitedAt = readAt.minusMinutes(1);
            membership.updateProgress(position, readAt);
            membership.visit(visitedAt);
            givenDetailMembership();

            var response = publicRoomService.findDetail(1L, 10L);

            assertThat(response.myProgress())
                    .extracting(value -> value.lastReadPassageSequence(), value -> value.lastReadSentenceId(),
                            value -> value.lastReadCharacterOffset(), value -> value.progressRate(),
                            value -> value.lastReadAt())
                    .containsExactly(2, sentence.getId(), 3, 50, readAt);
            assertThat(response.lastVisitedAt()).isEqualTo(visitedAt);
        }

        @Test
        @DisplayName("방문만 하고 읽기 기록이 없으면 공개방 상세의 내 진도는 null이다")
        void detailsWithoutReadingRecordReturnNullProgress() {
            LocalDateTime visitedAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            membership.visit(visitedAt);
            givenDetailMembership();

            var response = publicRoomService.findDetail(1L, 10L);

            assertThat(response.myProgress()).isNull();
            assertThat(response.lastVisitedAt()).isEqualTo(visitedAt);
        }

        @Test
        @DisplayName("문장과 글자 위치가 없는 읽기 기록은 상세 응답에서 문단 시작으로 보완하고 저장 시각을 유지한다")
        void detailsFillMissingReadingPositionWithPassageStart() {
            Sentence firstSentence = passage.getSentences().getFirst();
            ReflectionTestUtils.setField(firstSentence, "id", 39L);
            ReadingPosition position = ReadingPosition.of(passage, firstSentence, 0);
            LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            // 문장·글자 위치 컬럼 추가 후 데이터 보완 전인 읽기 기록의 조회 상태를 준비한다.
            ReflectionTestUtils.setField(position, "sentence", null);
            ReflectionTestUtils.setField(position, "characterOffset", null);
            membership.updateProgress(position, readAt);
            givenDetailMembership();

            var progress = publicRoomService.findDetail(1L, 10L).myProgress();

            assertThat(progress)
                    .extracting(value -> value.lastReadPassageSequence(), value -> value.lastReadSentenceId(),
                            value -> value.lastReadCharacterOffset(), value -> value.progressRate(),
                            value -> value.lastReadAt())
                    .containsExactly(2, firstSentence.getId(), 0, 50, readAt);
            assertThat(membership.getLastReadPosition()).isSameAs(position);
            assertThat(position.getSentence()).isNull();
            assertThat(position.getCharacterOffset()).isNull();
        }

        private void givenDetailMembership() {
            given(publicRoomRepository.findWithBookById(10L)).willReturn(Optional.of(room));
            given(publicRoomMemberRepository.findByMemberIdAndPublicRoomId(1L, 10L))
                    .willReturn(Optional.of(membership));
        }
    }

    @Nested
    @DisplayName("문단만 지정한 진도 저장")
    class PassageOnlyProgress {

        @Test
        @DisplayName("문단을 지정하면 첫 문장과 글자 위치 0으로 저장하고 진도를 반환한다")
        void savesProgressAndReturnsResponse() {
            givenMembership();
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));
            LocalDateTime before = LocalDateTime.now();

            var response = publicRoomService.updateProgress(1L, 10L, 30L);

            assertThat(response.lastReadPassageSequence()).isEqualTo(2);
            assertThat(response.progressRate()).isEqualTo(50);
            assertThat(response.lastReadAt()).isBetween(before, LocalDateTime.now());
            assertSavedPassageStart();
            assertThat(membership.getLastReadAt()).isEqualTo(response.lastReadAt());
        }

        @Test
        @DisplayName("문단만 지정하면 정밀 위치를 문단 시작으로 덮어쓰고 방문 시각은 유지한다")
        void overwritesPositionWithPassageStartAndPreservesVisit() {
            LocalDateTime visitedAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            membership.visit(visitedAt);
            ReadingPosition position = ReadingPosition.of(passage, passage.getSentences().get(1), 3);
            membership.updateProgress(position, visitedAt);
            givenMembership();
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));

            publicRoomService.updateProgress(1L, 10L, 30L);

            assertSavedPassageStart();
            assertThat(membership.getLastVisitedAt()).isEqualTo(visitedAt);
        }

        @Test
        @DisplayName("문단이 공개방 도서에 속하지 않으면 진도 저장을 거절한다")
        void rejectsPassageFromAnotherBook() {
            Book other = new Book(new BookTitle("다른 책"), null, null, 1, null, null, null, null, null);
            ReflectionTestUtils.setField(other, "id", 21L);
            Passage otherPassage = new Passage(new Chapter(other, new ChapterTitle("첫 장"), 1), 1,
                    List.of(new SentenceContent("다른 본문")));
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
            given(passageRepository.findById(30L)).willReturn(Optional.of(otherPassage));

            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PASSAGE_NOT_FOUND));
        }

        private void assertSavedPassageStart() {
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
            selectedSentence = passage.getSentences().get(1);
            ReflectionTestUtils.setField(selectedSentence, "id", 40L);
        }

        @Test
        @DisplayName("문장과 글자 위치를 지정하면 해당 위치를 저장하고 반환하며 방문 시각은 유지한다")
        void savesProgressAndReturnsResponse() {
            LocalDateTime visitedAt = LocalDateTime.of(2026, 1, 1, 12, 0);
            membership.visit(visitedAt);
            givenMembership();
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));
            given(sentenceRepository.findById(40L)).willReturn(Optional.of(selectedSentence));
            LocalDateTime before = LocalDateTime.now();

            var response = publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3);

            ReadingPosition savedPosition = membership.getLastReadPosition();
            assertThat(savedPosition)
                    .extracting(ReadingPosition::getPassage, ReadingPosition::getSentence,
                            ReadingPosition::getCharacterOffset)
                    .containsExactly(passage, selectedSentence, selectedSentence.createCharacterOffset(3));
            assertThat(response)
                    .extracting(value -> value.lastReadPassageId(), value -> value.lastReadSentenceId(),
                            value -> value.lastReadCharacterOffset())
                    .containsExactly(passage.getId(), selectedSentence.getId(), 3);
            assertThat(membership.getLastReadAt()).isBetween(before, LocalDateTime.now());
            assertThat(membership.getLastVisitedAt()).isEqualTo(visitedAt);
        }

        @Test
        @DisplayName("방문 기록이 없는 회원도 정밀 진도를 처음 저장할 수 있다")
        void savesPrecisePositionWithoutVisit() {
            Member reader = new Member(new Nickname("첫 독자"));
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));
            given(sentenceRepository.findById(40L)).willReturn(Optional.of(selectedSentence));
            given(memberRepository.getReferenceById(1L)).willReturn(reader);
            given(publicRoomMemberRepository.save(any(PublicRoomMember.class)))
                    .willAnswer(invocation -> invocation.getArgument(0));
            LocalDateTime before = LocalDateTime.now();

            var response = publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3);

            ArgumentCaptor<PublicRoomMember> captor = ArgumentCaptor.forClass(PublicRoomMember.class);
            verify(publicRoomMemberRepository).save(captor.capture());
            PublicRoomMember savedMembership = captor.getValue();
            assertThat(savedMembership)
                    .extracting(PublicRoomMember::getMember, PublicRoomMember::getPublicRoom,
                            PublicRoomMember::getLastVisitedAt)
                    .containsExactly(reader, room, null);
            assertThat(savedMembership.getLastReadPosition())
                    .extracting(ReadingPosition::getPassage, ReadingPosition::getSentence,
                            ReadingPosition::getCharacterOffset)
                    .containsExactly(passage, selectedSentence, selectedSentence.createCharacterOffset(3));
            assertThat(savedMembership.getLastReadAt()).isBetween(before, LocalDateTime.now());
            assertThat(response)
                    .extracting(value -> value.lastReadPassageId(), value -> value.lastReadSentenceId(),
                            value -> value.lastReadCharacterOffset())
                    .containsExactly(passage.getId(), selectedSentence.getId(), 3);
        }

        @Test
        @DisplayName("공개방이 없으면 진도 저장을 거절한다")
        void rejectsMissingRoom() {
            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PUBLIC_ROOM_NOT_FOUND));
        }

        @Test
        @DisplayName("문단이 없으면 진도 저장을 거절한다")
        void rejectsMissingPassage() {
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));

            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PASSAGE_NOT_FOUND));
        }

        @Test
        @DisplayName("문장이 없으면 진도 저장을 거절한다")
        void rejectsMissingSentence() {
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));

            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.SENTENCE_NOT_FOUND));
        }

        @Test
        @DisplayName("문단이 공개방 도서에 속하지 않으면 진도 저장을 거절한다")
        void rejectsPassageFromAnotherBook() {
            Book other = new Book(new BookTitle("다른 책"), null, null, 1, null, null, null, null, null);
            ReflectionTestUtils.setField(other, "id", 21L);
            Passage otherPassage = new Passage(new Chapter(other, new ChapterTitle("첫 장"), 1), 1,
                    List.of(new SentenceContent("다른 본문")));
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
            given(passageRepository.findById(30L)).willReturn(Optional.of(otherPassage));

            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.PASSAGE_NOT_FOUND));
        }

        @Test
        @DisplayName("공개방 도서가 삭제되었으면 진도 저장을 거절한다")
        void rejectsDeletedBook() {
            book.delete();
            given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
            given(passageRepository.findById(30L)).willReturn(Optional.of(passage));

            assertThatThrownBy(() -> publicRoomService.updateProgress(1L, 10L, 30L, 40L, 3))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
        }
    }

    private void givenMembership() {
        given(publicRoomRepository.findWithBookByIdForUpdate(10L)).willReturn(Optional.of(room));
        given(publicRoomMemberRepository.findByMemberIdAndPublicRoomId(1L, 10L))
                .willReturn(Optional.of(membership));
    }
}
