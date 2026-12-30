package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.InvalidRequestException;
import yeobaek.backend.support.NotFoundException;
import yeobaek.backend.support.storage.S3StorageProperties;

class AdminAiPersonaServiceTest {

    private static final long PERSONA_ID = 7L;
    private static final String IMAGE_URL_PREFIX = "https://images.example/prefix/profiles/ai-personas/";
    private static final String IMAGE_KEY = "123e4567-e89b-12d3-a456-426614174000";
    private static final String REPLACEMENT_IMAGE_KEY =
            "123e4567-e89b-12d3-a456-426614174001";

    private final AiPersonaRepository repository = mock(AiPersonaRepository.class);
    private final AiParticipantRepository participants = mock(AiParticipantRepository.class);
    private final S3StorageProperties storage = new S3StorageProperties(
            "bucket", "ap-northeast-2", "https://images.example", "prefix");
    private final AdminAiPersonaService service = new AdminAiPersonaService(
            repository, new AiProfileImageUrlResolver(storage), participants);

    @Test
    @DisplayName("초대 이력에 따라 목록의 삭제 가능 여부와 사유를 반환한다")
    void listDeletionEligibility() {
        var unused = new AiPersona("미초대", IMAGE_KEY, "질문한다");
        var invited = new AiPersona("초대됨", IMAGE_KEY, "질문한다");
        ReflectionTestUtils.setField(unused, "id", 1L);
        ReflectionTestUtils.setField(invited, "id", 2L);
        given(repository.findAll(Sort.by("id"))).willReturn(List.of(unused, invited));
        given(participants.findInvitedPersonaIds()).willReturn(List.of(2L));

        assertThat(service.findAll())
                .extracting(AdminAiPersonaResponse::deletable, AdminAiPersonaResponse::deletionBlockedReason)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(true, null),
                        org.assertj.core.groups.Tuple.tuple(false, AdminAiPersonaResponse.DELETION_BLOCKED_REASON));
    }

    @Test
    @DisplayName("초대 기록이 생긴 페르소나 삭제는 정책 오류로 거절한다")
    void rejectInvitedPersonaDeletion() {
        given(repository.existsById(PERSONA_ID)).willReturn(true);
        given(repository.deleteIfNeverInvited(PERSONA_ID)).willReturn(0);

        assertThatThrownBy(() -> service.delete(PERSONA_ID))
                .isInstanceOfSatisfying(BadRequestException.class, exception -> {
                    assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_IN_USE);
                    assertThat(exception.getMessage()).isEqualTo(AdminAiPersonaResponse.DELETION_BLOCKED_REASON);
                });
    }

    @Test
    @DisplayName("없는 페르소나를 삭제하면 대상 부재 오류를 반환한다")
    void rejectMissingPersonaDeletion() {
        assertThatThrownBy(() -> service.delete(PERSONA_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_NOT_FOUND));
    }

    @Test
    @DisplayName("동시 초대로 발생한 참조 제약 오류는 삭제 불가 사유로 전달한다")
    void translatesConcurrentInvitationConstraint() {
        given(repository.existsById(PERSONA_ID)).willReturn(true);
        var violation = new ConstraintViolationException("제약 위반", new SQLException("참조 중"),
                "fk_ai_participants_persona");
        given(repository.deleteIfNeverInvited(PERSONA_ID))
                .willThrow(new DataIntegrityViolationException("삭제 실패", violation));

        assertThatThrownBy(() -> service.delete(PERSONA_ID))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_IN_USE));
    }

    @Test
    @DisplayName("다른 무결성 오류는 초대 이력 오류로 바꾸지 않는다")
    void preservesUnrelatedIntegrityFailure() {
        given(repository.existsById(PERSONA_ID)).willReturn(true);
        var failure = new DataIntegrityViolationException("다른 무결성 오류");
        given(repository.deleteIfNeverInvited(PERSONA_ID)).willThrow(failure);

        assertThatThrownBy(() -> service.delete(PERSONA_ID)).isSameAs(failure);
    }

    @Nested
    @DisplayName("페르소나 등록")
    class Registration {

        @Test
        @DisplayName("이전 표지 하위 경로의 키로 새 AI 프로필을 등록할 수 없다")
        void rejectsLegacyProfileKeyForRegistration() {
            String legacyKey = "prefix/book-covers/ai-personas/123e4567-e89b-12d3-a456-426614174000";

            assertThatThrownBy(() -> service.create(new AdminAiPersonaCreateRequest("독서 친구", legacyKey, "질문한다")))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        @DisplayName("발급받은 이미지 키로 페르소나를 등록하고 표시용 URL을 반환한다")
        void registersPersonaWithUploadedImage() {
            given(repository.save(any(AiPersona.class))).willAnswer(invocation -> invocation.getArgument(0));

            AdminAiPersonaResponse response = service.create(
                    new AdminAiPersonaCreateRequest("소크라테스", IMAGE_KEY, "질문한다"));

            assertThat(response)
                    .extracting(AdminAiPersonaResponse::name, AdminAiPersonaResponse::profileImageKey,
                            AdminAiPersonaResponse::profileImageUrl, AdminAiPersonaResponse::instructions)
                    .containsExactly("소크라테스", IMAGE_KEY, IMAGE_URL_PREFIX + IMAGE_KEY, "질문한다");
        }
    }

    @Nested
    @DisplayName("페르소나 편집")
    class Editing {

        @Test
        @DisplayName("이미지를 교체하지 않고 이름과 지침을 수정하면 기존 이미지가 유지된다")
        void editsTextWithoutReplacingImage() {
            AiPersona persona = existingPersona();
            given(repository.findById(PERSONA_ID)).willReturn(Optional.of(persona));

            AdminAiPersonaResponse response = service.update(PERSONA_ID,
                    new AdminAiPersonaUpdateRequest("독서 친구", null, "친절하게 답한다"));

            assertThat(response)
                    .extracting(AdminAiPersonaResponse::name, AdminAiPersonaResponse::instructions,
                            AdminAiPersonaResponse::profileImageKey, AdminAiPersonaResponse::profileImageUrl)
                    .containsExactly("독서 친구", "친절하게 답한다", IMAGE_KEY, IMAGE_URL_PREFIX + IMAGE_KEY);
        }

        @Test
        @DisplayName("새 이미지 키를 지정하면 이미지와 표시용 URL을 함께 교체한다")
        void replacesImageAndItsPublicUrl() {
            AiPersona persona = existingPersona();
            given(repository.findById(PERSONA_ID)).willReturn(Optional.of(persona));

            AdminAiPersonaResponse response = service.update(PERSONA_ID,
                    new AdminAiPersonaUpdateRequest(null, REPLACEMENT_IMAGE_KEY, null));

            assertThat(response)
                    .extracting(AdminAiPersonaResponse::profileImageKey, AdminAiPersonaResponse::profileImageUrl)
                    .containsExactly(REPLACEMENT_IMAGE_KEY, IMAGE_URL_PREFIX + REPLACEMENT_IMAGE_KEY);
        }

        @Test
        @DisplayName("존재하지 않는 페르소나는 수정할 수 없다")
        void rejectsMissingPersona() {
            given(repository.findById(PERSONA_ID)).willReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(PERSONA_ID,
                    new AdminAiPersonaUpdateRequest("독서 친구", null, null)))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        @DisplayName("새 S3 경로도 UUID 대신 전체 경로를 보내면 교체할 수 없다")
        void rejectsFullPathOnUpdate() {
            given(repository.findById(PERSONA_ID)).willReturn(Optional.of(existingPersona()));
            String path = "prefix/profiles/ai-personas/" + REPLACEMENT_IMAGE_KEY;

            assertThatThrownBy(() -> service.update(PERSONA_ID, new AdminAiPersonaUpdateRequest(null, path, null)))
                    .isInstanceOf(InvalidRequestException.class);
        }

        private AiPersona existingPersona() {
            return new AiPersona("소크라테스", IMAGE_KEY, "질문한다");
        }
    }
}
