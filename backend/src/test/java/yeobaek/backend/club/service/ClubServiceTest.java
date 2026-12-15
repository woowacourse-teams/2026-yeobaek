package yeobaek.backend.club.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.BookStatus;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.ReadingPositionFixture;
import yeobaek.backend.book.repository.ActiveBookRepository;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.service.BookCoverUrlResolver;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.dto.ClubDetailResponse;
import yeobaek.backend.club.dto.ClubDetailV2Response;
import yeobaek.backend.club.dto.ClubMemberResponse;
import yeobaek.backend.club.dto.ClubParticipantResponse;
import yeobaek.backend.club.event.ClubMemberJoinedEvent;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubMemberCount;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberBlockRepository;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;
import yeobaek.backend.support.LogCapture;

@ExtendWith(MockitoExtension.class)
class ClubServiceTest {

    private static final long READER_ID = 1L;
    private static final long CLUB_ID = 10L;
    private static final long BOOK_ID = 20L;
    private static final long AI_PARTICIPANT_ID = 31L;
    private static final String CLUB_JOIN_CODE = "CODE01";
    private static final String TAKEN_JOIN_CODE = "TAKEN1";
    private static final String AVAILABLE_JOIN_CODE = "FRESH1";

    @Mock
    private ClubRepository clubRepository;
    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private ActiveBookRepository bookRepository;
    @Mock
    private AuthorBookRepository authorBookRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private MemberBlockRepository memberBlockRepository;
    @Mock
    private BookCoverUrlResolver bookCoverUrlResolver;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private ClubMemberCount memberCount;
    @Mock
    private AiParticipantRepository aiParticipantRepository;
    @Mock
    private AiProfileImageUrlResolver aiProfileImageUrlResolver;
    @InjectMocks
    private ClubService clubService;

    private Book book;
    private Club club;
    private Member reader;
    private ClubMember membership;

    @BeforeEach
    void setUp() {
        book = new Book(new BookTitle("함께 읽는 책"), null, null, 4, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", BOOK_ID);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode(CLUB_JOIN_CODE));
        ReflectionTestUtils.setField(club, "id", CLUB_ID);
        reader = member(READER_ID, "독자");
        membership = new ClubMember(reader, club);
    }

    @Test
    @DisplayName("모임 생성자는 발급된 코드의 모임에 자동 참여한다")
    void creatorJoinsNewClub() {
        given(bookRepository.getById(BOOK_ID)).willReturn(book);
        given(clubRepository.save(any(Club.class))).willAnswer(invocation -> {
            Club created = invocation.getArgument(0);
            ReflectionTestUtils.setField(created, "id", 11L);
            return created;
        });
        given(memberRepository.getReferenceById(READER_ID)).willReturn(reader);

        var response = clubService.create(READER_ID, new ClubName("새 모임"), BOOK_ID);

        ArgumentCaptor<ClubMember> saved = ArgumentCaptor.forClass(ClubMember.class);
        verify(clubMemberRepository).save(saved.capture());
        assertThat(saved.getValue().getMember()).isSameAs(reader);
        assertThat(saved.getValue().getClub().getId()).isEqualTo(response.clubId());
        assertThat(saved.getValue().isJoined()).isTrue();
        assertThat(response.joinCode()).matches("[A-Z0-9]{6}");
    }

    @Test
    @DisplayName("유효한 코드로 최초 참여하면 참여 상태를 저장한다")
    void joinByCode() {
        given(clubRepository.findByJoinCode(CLUB_JOIN_CODE)).willReturn(Optional.of(club));
        given(memberRepository.getReferenceById(READER_ID)).willReturn(reader);

        var response = clubService.join(READER_ID, new JoinCode(CLUB_JOIN_CODE));

        ArgumentCaptor<ClubMember> saved = ArgumentCaptor.forClass(ClubMember.class);
        verify(clubMemberRepository).save(saved.capture());
        assertThat(saved.getValue().getMember()).isSameAs(reader);
        assertThat(saved.getValue().getClub()).isSameAs(club);
        assertThat(response.clubId()).isEqualTo(CLUB_ID);
    }

    @Test
    @DisplayName("이미 참여한 모임의 재참여는 기존 상태와 응답을 유지한다")
    void repeatedJoin() {
        givenMembership();

        var response = clubService.join(READER_ID, new JoinCode(CLUB_JOIN_CODE));

        assertThat(response.clubId()).isEqualTo(CLUB_ID);
        assertThat(membership.isJoined()).isTrue();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("탈퇴 후 재참여하면 저장된 읽기 위치와 시각을 보존하고 참여 알림 대상을 만든다")
    void rejoinPreservesReading() {
        ReadingPosition position = ReadingPositionFixture.at(2, 1, 0);
        LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        membership.updateProgress(position, readAt);
        membership.leave();
        givenMembership();

        clubService.join(READER_ID, new JoinCode(CLUB_JOIN_CODE));

        assertThat(membership.isJoined()).isTrue();
        assertThat(membership.getLastReadPosition()).isSameAs(position);
        assertThat(membership.getLastReadAt()).isEqualTo(readAt);
        ArgumentCaptor<ClubMemberJoinedEvent> event = ArgumentCaptor.forClass(ClubMemberJoinedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().memberId()).isEqualTo(READER_ID);
    }

    @Test
    @DisplayName("삭제된 도서의 모임에는 참여할 수 없다")
    void rejectJoiningClubOfDeletedBook() {
        book.delete();
        given(clubRepository.findByJoinCode(CLUB_JOIN_CODE)).willReturn(Optional.of(club));

        assertThatThrownBy(() -> clubService.join(READER_ID, new JoinCode(CLUB_JOIN_CODE)))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("없는 참여 코드는 참여 코드 오류로 구분한다")
    void missingJoinCode() {
        assertThatThrownBy(() -> clubService.join(READER_ID, new JoinCode(CLUB_JOIN_CODE)))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.JOIN_CODE_NOT_FOUND));
    }

    @Test
    @DisplayName("탈퇴를 반복해도 탈퇴 상태를 유지한다")
    void repeatedLeave() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findByMemberIdAndClubId(READER_ID, CLUB_ID)).willReturn(Optional.of(membership));

        clubService.leave(READER_ID, CLUB_ID);
        clubService.leave(READER_ID, CLUB_ID);

        assertThat(membership.isJoined()).isFalse();
    }

    @Test
    @DisplayName("가입 이력이 없으면 탈퇴할 수 없다")
    void rejectLeaveWithoutMembership() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));

        assertThatThrownBy(() -> clubService.leave(READER_ID, CLUB_ID))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    @Test
    @DisplayName("없는 모임을 조회하거나 탈퇴하면 모임 오류로 구분한다")
    void missingClub() {
        assertThatThrownBy(() -> clubService.findDetail(READER_ID, CLUB_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.CLUB_NOT_FOUND));
        assertThatThrownBy(() -> clubService.leave(READER_ID, CLUB_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.CLUB_NOT_FOUND));
    }

    @Test
    @DisplayName("상세는 내 표시와 차단 여부를 회원별로 제공하고 삭제 도서 정보도 보존한다")
    void detailMemberVisibility() {
        ClubMember blocked = new ClubMember(member(2L, "다른 독자"), club);
        book.delete();
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findAllJoinedWithMemberByClubId(CLUB_ID)).willReturn(List.of(membership, blocked));
        given(memberBlockRepository.findBlockedMemberIds(READER_ID, List.of(READER_ID, 2L))).willReturn(List.of(2L));

        var response = clubService.findDetail(READER_ID, CLUB_ID);

        assertThat(response.members()).extracting(member -> tuple(member.memberId(), member.mine(), member.blocked()))
                .containsExactly(tuple(READER_ID, true, false), tuple(2L, false, true));
        assertThat(response.book().status()).isEqualTo(BookStatus.DELETED);
    }

    @Test
    @DisplayName("모임 상세는 저장한 문장과 글자 위치를 진도에 포함한다")
    void detailsIncludeSavedReadingPosition() {
        ReadingPosition position = ReadingPositionFixture.at(2, 2, 3);
        Long sentenceId = position.getSentence().getId();
        LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        membership.updateProgress(position, readAt);
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findAllJoinedWithMemberByClubId(CLUB_ID)).willReturn(List.of(membership));

        var progress = clubService.findDetail(READER_ID, CLUB_ID).myProgress();

        assertThat(progress)
                .extracting(value -> value.lastReadPassageSequence(),
                        value -> value.lastReadSentenceId(),
                        value -> value.lastReadCharacterOffset(),
                        value -> value.progressRate(), value -> value.lastReadAt())
                .containsExactly(2, sentenceId, 3, 50, readAt);
    }

    @Test
    @DisplayName("읽기 기록이 없으면 모임 상세의 내 진도는 null이다")
    void detailsWithoutReadingRecordReturnNullProgress() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findAllJoinedWithMemberByClubId(CLUB_ID)).willReturn(List.of(membership));

        var progress = clubService.findDetail(READER_ID, CLUB_ID).myProgress();

        assertThat(progress).isNull();
    }

    @Test
    @DisplayName("문장과 글자 위치가 없는 읽기 기록은 상세 응답에서 문단 시작으로 보완하고 저장 시각을 유지한다")
    void detailsFillMissingReadingPositionWithPassageStart() {
        ReadingPosition position = ReadingPositionFixture.at(2, 1, 0);
        Long firstSentenceId = position.getSentence().getId();
        LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        // 문장·글자 위치 컬럼 추가 후 데이터 보완 전인 읽기 기록의 조회 상태를 준비한다.
        ReflectionTestUtils.setField(position, "sentence", null);
        ReflectionTestUtils.setField(position, "characterOffset", null);
        membership.updateProgress(position, readAt);
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findAllJoinedWithMemberByClubId(CLUB_ID)).willReturn(List.of(membership));

        var progress = clubService.findDetail(READER_ID, CLUB_ID).myProgress();

        assertThat(progress)
                .extracting(value -> value.lastReadPassageSequence(),
                        value -> value.lastReadSentenceId(),
                        value -> value.lastReadCharacterOffset(),
                        value -> value.progressRate(), value -> value.lastReadAt())
                .containsExactly(2, firstSentenceId, 0, 50, readAt);
        assertThat(membership.getLastReadPosition()).isSameAs(position);
        assertThat(position.getSentence()).isNull();
        assertThat(position.getCharacterOffset()).isNull();
    }

    @Test
    @DisplayName("AI를 초대한 모임도 구버전 명단은 회원만 반환하고 v2 명단에는 AI가 포함된다")
    void includesAiOnlyInV2Detail() {
        var persona = new AiPersona("독서 친구", "book-covers/ai-personas/reader", "친절하게 답한다");
        var participant = new AiParticipant(club, persona);
        ReflectionTestUtils.setField(participant, "id", AI_PARTICIPANT_ID);
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.findAllJoinedWithMemberByClubId(CLUB_ID)).willReturn(List.of(membership));
        given(aiParticipantRepository.findParticipantsByClubId(CLUB_ID)).willReturn(List.of(participant));
        given(aiProfileImageUrlResolver.resolve(persona.getProfileImageKey()))
                .willReturn("https://images.test/reader");

        ClubDetailResponse legacyDetail = clubService.findDetail(READER_ID, CLUB_ID);
        ClubDetailV2Response detailWithAi = clubService.findDetailV2(READER_ID, CLUB_ID);

        assertThat(legacyDetail.members()).extracting(ClubMemberResponse::memberId).containsExactly(READER_ID);
        assertThat(detailWithAi.members()).extracting(ClubParticipantResponse::type, ClubParticipantResponse::memberId,
                        ClubParticipantResponse::aiParticipantId, ClubParticipantResponse::profileImageUrl)
                .containsExactlyInAnyOrder(tuple("MEMBER", READER_ID, null, null),
                        tuple("AI", null, AI_PARTICIPANT_ID, "https://images.test/reader"));
    }

    @Test
    @DisplayName("참여 중인 회원 목록에 없으면 모임 상세를 볼 수 없다")
    void rejectDetailWithoutMembership() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));

        assertThatThrownBy(() -> clubService.findDetail(READER_ID, CLUB_ID))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
    }

    @Test
    @DisplayName("내 모임은 집계된 인원과 저장 진도 및 삭제 도서 상태를 반환한다")
    void myClubsWithProgress() {
        ReadingPosition position = ReadingPositionFixture.at(2, 1, 0);
        membership.updateProgress(position, LocalDateTime.of(2026, 1, 1, 12, 0));
        book.delete();
        given(clubMemberRepository.findAllJoinedWithClubAndBookByMemberId(READER_ID)).willReturn(List.of(membership));
        given(clubMemberRepository.countJoinedMembersByClubIds(List.of(CLUB_ID))).willReturn(List.of(memberCount));
        given(memberCount.getClubId()).willReturn(CLUB_ID);
        given(memberCount.getMemberCount()).willReturn(3L);

        var response = clubService.findMyClubs(READER_ID);

        assertThat(response.clubs()).singleElement().satisfies(result -> {
            assertThat(result.memberCount()).isEqualTo(3L);
            assertThat(result.myProgress().lastReadPassageSequence()).isEqualTo(2);
            assertThat(result.myProgress().progressRate()).isEqualTo(50);
            assertThat(result.book().status()).isEqualTo(BookStatus.DELETED);
        });
    }

    private void givenMembership() {
        given(clubRepository.findByJoinCode(CLUB_JOIN_CODE)).willReturn(Optional.of(club));
        given(clubMemberRepository.findByMemberIdAndClubId(READER_ID, CLUB_ID)).willReturn(Optional.of(membership));
    }

    private Member member(Long id, String nickname) {
        Member member = new Member(new Nickname(nickname));
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    @Test
    @DisplayName("발급된 코드가 이미 존재하면 재생성해 유일한 코드를 발급한다")
    void regenerateOnCollision() {
        given(bookRepository.getById(BOOK_ID)).willReturn(book);
        given(clubRepository.existsByJoinCode(TAKEN_JOIN_CODE)).willReturn(true);
        given(clubRepository.existsByJoinCode(AVAILABLE_JOIN_CODE)).willReturn(false);
        given(clubRepository.save(any(Club.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(memberRepository.getReferenceById(READER_ID)).willReturn(reader);

        try (var logs = new LogCapture(ClubService.class.getName());
                MockedStatic<JoinCode> mockedJoinCode = mockStatic(JoinCode.class)) {
            mockedJoinCode.when(JoinCode::generate)
                    .thenReturn(new JoinCode(TAKEN_JOIN_CODE), new JoinCode(TAKEN_JOIN_CODE),
                            new JoinCode(AVAILABLE_JOIN_CODE));
            var response = clubService.create(READER_ID, new ClubName("새 모임"), BOOK_ID);

            var recovered = logs.event("club.generateUniqueJoinCode", "recovered");
            assertThat(logs.field(recovered, "retryCount")).isEqualTo(2);
            assertThat(logs.structuredText()).doesNotContain(TAKEN_JOIN_CODE, AVAILABLE_JOIN_CODE);
            assertThat(response.joinCode()).isEqualTo(AVAILABLE_JOIN_CODE);
        }
    }

    @Test
    @DisplayName("5회 연속 충돌하면 서버 에러로 처리한다")
    void failAfterFiveCollisions() {
        given(bookRepository.getById(BOOK_ID)).willReturn(book);
        given(clubRepository.existsByJoinCode(TAKEN_JOIN_CODE)).willReturn(true);

        try (MockedStatic<JoinCode> mockedJoinCode = mockStatic(JoinCode.class)) {
            mockedJoinCode.when(JoinCode::generate).thenReturn(new JoinCode(TAKEN_JOIN_CODE));

            assertThatThrownBy(() -> clubService.create(READER_ID, new ClubName("새 모임"), BOOK_ID))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}
