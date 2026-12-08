package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.support.storage.S3StorageProperties;

class AdminAiPersonaServiceTest {

    private static final String IMAGE_KEY = "prefix/profiles/ai-personas/123e4567-e89b-12d3-a456-426614174000";

    private final AiPersonaRepository repository = mock(AiPersonaRepository.class);
    private final S3StorageProperties storage = new S3StorageProperties(
            "bucket", "ap-northeast-2", "https://images.example", "prefix");
    private final AdminAiPersonaService service = new AdminAiPersonaService(
            repository, new AiProfileImageUrlResolver(storage), storage);

    @Test
    @DisplayName("발급받은 이미지 키로 페르소나를 등록하고 표시용 URL을 반환한다")
    void registerPersonaWithUploadedImageAndPublicUrl() {
        given(repository.save(any(AiPersona.class))).willAnswer(invocation -> invocation.getArgument(0));

        AdminAiPersonaResponse response = service.create(
                new AdminAiPersonaCreateRequest("소크라테스", IMAGE_KEY, "질문한다"));

        assertThat(response.name()).isEqualTo("소크라테스");
        assertThat(response.profileImageKey()).isEqualTo(IMAGE_KEY);
        assertThat(response.profileImageUrl()).isEqualTo("https://images.example/" + IMAGE_KEY);
        assertThat(response.instructions()).isEqualTo("질문한다");
    }

    @Test
    @DisplayName("페르소나 이미지 경로 밖의 키는 등록할 수 없다")
    void rejectForeignImageKey() {
        assertThatThrownBy(() -> service.create(
                new AdminAiPersonaCreateRequest("소크라테스", "prefix/book-covers/id", "질문한다")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
