package yeobaek.backend.notification.clubjoin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.google.firebase.messaging.FirebaseMessagingException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.club.service.ClubService;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.notification.FcmPushSender;
import yeobaek.backend.notification.domain.FcmSendResult;
import yeobaek.backend.notification.registration.domain.NotificationRegistration;
import yeobaek.backend.notification.registration.dto.NotificationRegistrationRequest;
import yeobaek.backend.notification.registration.service.NotificationRegistrationService;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 가입 커밋 이후 실행되는 알림 리스너가 커밋된 회원·등록·설정 데이터를 조회한다.
class ClubJoinNotificationIntegrationTest extends DatabaseCleaningIntegrationTest {
    private static final JoinCode JOIN_CODE = new JoinCode("JOIN02");
    private static final String PHONE = "c" + "a".repeat(21);
    private static final String TITLE = "새로운 모임원이 참여했어요!";
    private static final String BODY = "모임에서 함께 이야기를 나눠 보세요.";

    @Autowired
    private ClubService clubService;
    @Autowired
    private BookManagementRepository books;
    @Autowired
    private ClubRepository clubs;
    @Autowired
    private ClubMemberRepository memberships;
    @Autowired
    private MemberRepository members;
    @Autowired
    private NotificationRegistrationService registrations;
    @MockitoBean
    private FcmPushSender sender;
    private Club club;
    private Member recipient;
    private Member joiner;

    @BeforeEach
    void setUp() throws FirebaseMessagingException {
        Book book = books.save(new Book(new BookTitle("입장 알림 도서"), null, null, 1, null, null, null, null, null));
        club = clubs.save(new Club(new ClubName("입장 알림 모임"), book, JOIN_CODE));
        recipient = members.save(new Member(new Nickname("기존 구성원")));
        memberships.save(new ClubMember(recipient, club));
        joiner = members.save(new Member(new Nickname("입장자")));
        register(recipient, PHONE);
        given(sender.send(any(), any(), any(), any())).willReturn(new FcmSendResult(1, List.of()));
    }

    @Test
    @DisplayName("가입 커밋 후 기존 구성원에게 보내고 입장자 본인의 기기는 제외한다")
    void sendAfterJoiningAndExcludeOwnDevices() throws FirebaseMessagingException {
        register(joiner, "e" + "a".repeat(21));

        clubService.join(joiner.getId(), JOIN_CODE);

        verify(sender).send(List.of(PHONE), TITLE, BODY, data());
        assertThat(memberships.existsJoinedByMemberIdAndClubId(joiner.getId(), club.getId())).isTrue();
    }

    @Test
    @DisplayName("재가입은 알리고 이미 가입 중인 회원의 중복 요청은 추가 알림을 보내지 않는다")
    void notifyRejoinButIgnoreRepeatedJoin() throws FirebaseMessagingException {
        clubService.join(joiner.getId(), JOIN_CODE);
        clubService.leave(joiner.getId(), club.getId());
        clearInvocations(sender);

        clubService.join(joiner.getId(), JOIN_CODE);
        clubService.join(joiner.getId(), JOIN_CODE);

        verify(sender, times(1)).send(List.of(PHONE), TITLE, BODY, data());
        assertThat(memberships.findByMemberIdAndClubId(joiner.getId(), club.getId())).isPresent();
    }

    private NotificationRegistration register(Member member, String fid) {
        return registrations.register(member.getId(), new NotificationRegistrationRequest(fid));
    }

    private Map<String, String> data() {
        return Map.of("type", "CLUB_JOIN", "clubId", club.getId().toString(), "memberId", joiner.getId().toString());
    }
}
