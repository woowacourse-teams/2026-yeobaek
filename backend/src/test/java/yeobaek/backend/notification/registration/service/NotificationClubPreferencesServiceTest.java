package yeobaek.backend.notification.registration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.notification.registration.domain.FirebaseInstallationId;
import yeobaek.backend.notification.registration.domain.NotificationClubPreference;
import yeobaek.backend.notification.registration.domain.NotificationRegistration;
import yeobaek.backend.notification.registration.dto.NotificationClubPreferenceUpdateRequest;
import yeobaek.backend.notification.registration.repository.NotificationClubPreferenceRepository;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;

class NotificationClubPreferencesServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long CLUB_ID = 3L;
    private static final FirebaseInstallationId FID = new FirebaseInstallationId("c" + "a".repeat(21));

    private final NotificationRegistrationService registrations = mock(NotificationRegistrationService.class);
    private final ClubMemberRepository memberships = mock(ClubMemberRepository.class);
    private final NotificationClubPreferenceRepository preferences = mock(NotificationClubPreferenceRepository.class);
    private final NotificationClubPreferencesService service =
            new NotificationClubPreferencesService(registrations, memberships, preferences);

    @Test
    @DisplayName("미설정 모임의 알림은 ON이며 조회만으로 설정을 저장하지 않는다")
    void defaultsWithoutWriting() {
        given(registrations.find(MEMBER_ID, FID)).willReturn(registration());
        given(memberships.existsJoinedByMemberIdAndClubId(MEMBER_ID, CLUB_ID)).willReturn(true);
        given(preferences.findByRegistrationIdAndClubId(2L, CLUB_ID)).willReturn(Optional.empty());

        assertThat(service.find(MEMBER_ID, FID, CLUB_ID).enabled()).isTrue();

        verify(preferences, never()).save(any(NotificationClubPreference.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("현재 참여자가 아니면 모임 알림 설정을 조회하거나 변경할 수 없다")
    void rejectsNonMember(boolean update) {
        given(registrations.find(MEMBER_ID, FID)).willReturn(registration());

        assertThatThrownBy(() -> {
            if (update) {
                service.update(MEMBER_ID, FID, CLUB_ID, new NotificationClubPreferenceUpdateRequest(false));
            } else {
                service.find(MEMBER_ID, FID, CLUB_ID);
            }
        }).isInstanceOf(ForbiddenException.class)
                .extracting("code").isEqualTo(ErrorCode.NOT_CLUB_MEMBER);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("회원과 FID에 해당하는 등록이 없으면 모임 설정을 조회하거나 변경할 수 없다")
    void rejectsMissingRegistration(boolean update) {
        given(registrations.find(MEMBER_ID, FID)).willThrow(
                new NotFoundException(ErrorCode.NOTIFICATION_REGISTRATION_NOT_FOUND, "등록 없음"));

        assertThatThrownBy(() -> {
            if (update) {
                service.update(MEMBER_ID, FID, CLUB_ID, new NotificationClubPreferenceUpdateRequest(false));
            } else {
                service.find(MEMBER_ID, FID, CLUB_ID);
            }
        }).isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo(ErrorCode.NOTIFICATION_REGISTRATION_NOT_FOUND);
    }

    private NotificationRegistration registration() {
        return new NotificationRegistration(2L, new Member(new Nickname("독자")), FID);
    }
}
