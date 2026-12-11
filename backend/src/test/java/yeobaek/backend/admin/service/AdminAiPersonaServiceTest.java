package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.support.InvalidRequestException;
import yeobaek.backend.support.storage.S3StorageProperties;

class AdminAiPersonaServiceTest {

    private static final long PERSONA_ID = 7L;
    private static final String IMAGE_KEY = "prefix/profiles/ai-personas/123e4567-e89b-12d3-a456-426614174000";
    private static final String REPLACEMENT_IMAGE_KEY =
            "prefix/profiles/ai-personas/123e4567-e89b-12d3-a456-426614174001";

    private final AiPersonaRepository repository = mock(AiPersonaRepository.class);
    private final S3StorageProperties storage = new S3StorageProperties(
            "bucket", "ap-northeast-2", "https://images.example", "prefix");
    private final AdminAiPersonaService service = new AdminAiPersonaService(
            repository, new AiProfileImageUrlResolver(storage), storage);

    @Nested
    @DisplayName("페르소나 등록")
    class Registration {

        @Test
        @DisplayName("발급받은 이미지 키로 페르소나를 등록하고 표시용 URL을 반환한다")
        void registersPersonaWithUploadedImage() {
            given(repository.save(any(AiPersona.class))).willAnswer(invocation -> invocation.getArgument(0));

            AdminAiPersonaResponse response = service.create(
                    new AdminAiPersonaCreateRequest("소크라테스", IMAGE_KEY, "질문한다"));

            assertThat(response)
                    .extracting(AdminAiPersonaResponse::name, AdminAiPersonaResponse::profileImageKey,
                            AdminAiPersonaResponse::profileImageUrl, AdminAiPersonaResponse::instructions)
                    .containsExactly("소크라테스", IMAGE_KEY, "https://images.example/" + IMAGE_KEY, "질문한다");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"prefix/book-covers/id", "prefix/profiles/ai-personas/not-a-issued-key"})
        @DisplayName("발급 형식에 맞지 않는 이미지 키는 저장 전에 거절한다")
        void rejectsInvalidImageKeyBeforeSaving(String imageKey) {
            assertThatThrownBy(() -> service.create(
                    new AdminAiPersonaCreateRequest("소크라테스", imageKey, "질문한다")))
                    .isInstanceOf(InvalidRequestException.class);

            verifyNoInteractions(repository);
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
                    .containsExactly("독서 친구", "친절하게 답한다", IMAGE_KEY, "https://images.example/" + IMAGE_KEY);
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
                    .containsExactly(REPLACEMENT_IMAGE_KEY, "https://images.example/" + REPLACEMENT_IMAGE_KEY);
        }

        @Test
        @DisplayName("잘못된 교체 이미지 키는 기존 페르소나를 변경하기 전에 거절한다")
        void rejectsInvalidReplacementWithoutChangingPersona() {
            AiPersona persona = existingPersona();
            given(repository.findById(PERSONA_ID)).willReturn(Optional.of(persona));

            assertThatThrownBy(() -> service.update(PERSONA_ID,
                    new AdminAiPersonaUpdateRequest("바뀌면 안 되는 이름", "prefix/book-covers/id", "바뀌면 안 되는 지침")))
                    .isInstanceOf(InvalidRequestException.class);

            assertThat(persona)
                    .extracting(AiPersona::getName, AiPersona::getProfileImageKey, AiPersona::getInstructions)
                    .containsExactly("소크라테스", IMAGE_KEY, "질문한다");
        }

        @Test
        @DisplayName("존재하지 않는 페르소나는 수정할 수 없다")
        void rejectsMissingPersona() {
            given(repository.findById(PERSONA_ID)).willReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(PERSONA_ID,
                    new AdminAiPersonaUpdateRequest("독서 친구", null, null)))
                    .isInstanceOf(InvalidRequestException.class);
        }

        private AiPersona existingPersona() {
            return new AiPersona("소크라테스", IMAGE_KEY, "질문한다");
        }
    }
}
