package yeobaek.backend.notification.registration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.notification.domain.NotificationType;
import yeobaek.backend.notification.registration.domain.FirebaseInstallationId;
import yeobaek.backend.notification.registration.domain.NotificationRegistration;
import yeobaek.backend.notification.registration.dto.NotificationClubPreferenceUpdateRequest;
import yeobaek.backend.notification.registration.dto.NotificationPreferencesUpdateRequest;
import yeobaek.backend.notification.registration.dto.NotificationRegistrationRequest;
import yeobaek.backend.notification.registration.repository.NotificationClubPreferenceRepository;
import yeobaek.backend.notification.registration.repository.NotificationRegistrationRepository;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;
import yeobaek.backend.support.NotFoundException;

// 재시도 REQUIRES_NEW 조회가 변경된 모임 설정과 참여 상태를 볼 수 있도록 픽스처를 커밋한다.
class NotificationClubPreferencesIntegrationTest extends DatabaseCleaningIntegrationTest {
    private static final FirebaseInstallationId PHONE = new FirebaseInstallationId("c" + "a".repeat(21));
    private static final FirebaseInstallationId TABLET = new FirebaseInstallationId("d" + "a".repeat(21));

    @Autowired
    private NotificationRegistrationService registrations;
    @Autowired
    private NotificationRecipientQueryService recipients;
    @Autowired
    private NotificationPreferencesService preferences;
    @Autowired
    private NotificationClubPreferencesService clubPreferences;
    @Autowired
    private NotificationClubPreferenceRepository clubPreferenceRepository;
    @Autowired
    private NotificationRegistrationRepository registrationRepository;
    @Autowired
    private MemberRepository members;
    @Autowired
    private JdbcTemplate jdbc;

    private Member member;
    private Long clubId;
    private NotificationRegistration phone;

    @BeforeEach
    void setUp() {
        member = members.save(new Member(new Nickname("모임 알림 회원")));
        clubId = joinClub("CLUB01");
        phone = register(PHONE);
    }

    @Test
    @DisplayName("처음 조회한 모임 알림 설정은 기본값 ON이며 조회만으로 설정을 저장하지 않는다")
    void defaultWithoutWriting() {
        assertThat(clubPreferences.find(member.getId(), PHONE, clubId).enabled()).isTrue();
        assertThat(clubPreferenceRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("모임별 설정을 처음 변경하면 저장하고 다시 변경하면 기존 설정을 갱신한다")
    void createAndUpdatePreference(boolean enabled) {
        change(PHONE, clubId, enabled);
        var original = clubPreferenceRepository.findByRegistrationIdAndClubId(phone.getId(), clubId).orElseThrow();

        change(PHONE, clubId, !enabled);
        var updated = clubPreferenceRepository.findByRegistrationIdAndClubId(phone.getId(), clubId).orElseThrow();

        assertThat(updated.getId()).isEqualTo(original.getId());
        assertThat(updated.isEnabled()).isEqualTo(!enabled);
        assertThat(clubPreferenceRepository.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"CLUB_JOIN", "CLUB_COMMENT"})
    @DisplayName("휴대전화의 특정 모임 알림을 꺼도 태블릿과 다른 모임의 설정은 유지한다")
    void isolateInstallationAndClub(NotificationType type) {
        register(TABLET);
        Long otherClubId = joinClub("CLUB02");
        change(PHONE, clubId, false);

        assertThat(recipients.findClubRecipients(List.of(member.getId()), type, clubId)
                .firebaseInstallationIds()).containsExactly(TABLET.value());
        assertThat(recipients.findClubRecipients(List.of(member.getId()), type, otherClubId)
                .firebaseInstallationIds()).containsExactlyInAnyOrder(PHONE.value(), TABLET.value());
        assertThat(clubPreferences.find(member.getId(), TABLET, clubId).enabled()).isTrue();
        assertThat(clubPreferences.find(member.getId(), PHONE, otherClubId).enabled()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"false,true,true", "true,false,true", "true,true,false"})
    @DisplayName("모임별 알림이 켜져 있어도 전체 알림이나 해당 알림 유형을 끄면 발송 대상에서 제외한다")
    void retainOverallAndTypeFilters(boolean overall, boolean clubJoin, boolean clubComment) {
        change(PHONE, clubId, true);
        preferences.update(member.getId(), PHONE,
                new NotificationPreferencesUpdateRequest(overall, clubJoin, clubComment, null));
        NotificationType type = !clubComment ? NotificationType.CLUB_COMMENT : NotificationType.CLUB_JOIN;

        assertThat(recipients.findClubRecipients(List.of(member.getId()), type, clubId)
                .firebaseInstallationIds()).isEmpty();
        assertThat(clubPreferences.find(member.getId(), PHONE, clubId).enabled()).isTrue();
    }

    @Test
    @DisplayName("모임 알림 OFF는 공개방 댓글 알림에 영향을 주지 않는다")
    void retainPublicRoomNotification() {
        change(PHONE, clubId, false);

        assertThat(recipients.findPublicRoomRecipients(List.of(member.getId()))
                .firebaseInstallationIds()).containsExactly(PHONE.value());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("최초 발송 후 모임 설정을 끄거나 탈퇴하면 재시도 대상에서 제외한다")
    void recheckClubBeforeRetry(boolean disablePreference) {
        var selected = recipients.findClubRecipients(
                List.of(member.getId()), NotificationType.CLUB_COMMENT, clubId);
        assertThat(selected.findRegistrationIdsByFid(PHONE)).containsExactly(phone.getId());
        if (disablePreference) {
            change(PHONE, clubId, false);
        } else {
            jdbc.update("update club_members set status = 'LEFT' where member_id = ? and club_id = ?",
                    member.getId(), clubId);
        }

        assertThat(recipients.snapshotForClubRetry(selected.findRegistrationIdsByFid(PHONE), PHONE,
                NotificationType.CLUB_COMMENT, clubId).firebaseInstallationIds()).isEmpty();
    }

    @Test
    @DisplayName("재시도는 새 등록이나 다른 FID를 추가하지 않는다")
    void retryOnlyOriginalRegistration() {
        register(TABLET);
        registrationRepository.deleteById(phone.getId());
        var replacement = register(PHONE);

        assertThat(replacement.getId()).isNotEqualTo(phone.getId());
        assertThat(recipients.snapshotForClubRetry(List.of(phone.getId()), PHONE,
                NotificationType.CLUB_COMMENT, clubId).firebaseInstallationIds()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("다른 회원이 등록한 기기의 모임 알림 설정은 조회하거나 변경할 수 없다")
    void rejectOtherMembersInstallation(boolean update) {
        var other = members.save(new Member(new Nickname("다른 회원")));

        assertThatThrownBy(() -> {
            if (update) {
                clubPreferences.update(other.getId(), PHONE, clubId, new NotificationClubPreferenceUpdateRequest(false));
            } else {
                clubPreferences.find(other.getId(), PHONE, clubId);
            }
        }).isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo(ErrorCode.NOTIFICATION_REGISTRATION_NOT_FOUND);
        assertThat(clubPreferenceRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("탈퇴한 회원은 설정을 조회하거나 변경할 수 없다")
    void rejectLeftMember(boolean update) {
        jdbc.update("update club_members set status = 'LEFT' where member_id = ? and club_id = ?",
                member.getId(), clubId);

        assertThatThrownBy(() -> {
            if (update) {
                change(PHONE, clubId, false);
            } else {
                clubPreferences.find(member.getId(), PHONE, clubId);
            }
        }).isInstanceOf(ForbiddenException.class).extracting("code").isEqualTo(ErrorCode.NOT_CLUB_MEMBER);
        assertThat(clubPreferenceRepository.count()).isZero();
    }

    @Test
    @DisplayName("재등록과 모임 탈퇴 후 재가입은 기존 모임 설정을 유지한다")
    void retainPreferenceAcrossRejoinAndRegistration() {
        change(PHONE, clubId, false);
        jdbc.update("update club_members set status = 'LEFT' where member_id = ? and club_id = ?",
                member.getId(), clubId);
        register(PHONE);
        jdbc.update("update club_members set status = 'JOINED' where member_id = ? and club_id = ?",
                member.getId(), clubId);

        assertThat(clubPreferences.find(member.getId(), PHONE, clubId).enabled()).isFalse();
        assertThat(clubPreferenceRepository.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("기기의 알림 등록이나 모임을 삭제하면 연결된 모임별 알림 설정만 삭제한다")
    void cascadeOnlyRelatedPreferences(boolean deleteRegistration) {
        var tablet = register(TABLET);
        Long otherClubId = joinClub("CLUB02");
        change(PHONE, clubId, false);
        change(TABLET, otherClubId, false);
        if (deleteRegistration) {
            registrationRepository.deleteById(phone.getId());
        } else {
            jdbc.update("delete from club_members where club_id = ?", clubId);
            jdbc.update("delete from clubs where id = ?", clubId);
        }

        assertThat(clubPreferenceRepository.findAll()).singleElement().satisfies(setting -> {
            assertThat(setting.getRegistrationId()).isEqualTo(tablet.getId());
            assertThat(setting.getClubId()).isEqualTo(otherClubId);
        });
    }

    private Long joinClub(String code) {
        jdbc.update("insert into clubs (name, join_code) values (?, ?)", "알림 모임", code);
        Long id = jdbc.queryForObject("select id from clubs where join_code = ?", Long.class, code);
        jdbc.update("insert into club_members (member_id, club_id, status) values (?, ?, 'JOINED')", member.getId(), id);
        return id;
    }

    private NotificationRegistration register(FirebaseInstallationId fid) {
        return registrations.register(member.getId(), new NotificationRegistrationRequest(fid.value()));
    }

    private void change(FirebaseInstallationId fid, Long targetClubId, boolean enabled) {
        clubPreferences.update(member.getId(), fid, targetClubId, new NotificationClubPreferenceUpdateRequest(enabled));
    }
}
