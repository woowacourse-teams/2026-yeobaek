package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import yeobaek.backend.admin.dto.AiPersonaImageUploadRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadResponse;
import yeobaek.backend.support.storage.S3StorageProperties;

class AiPersonaImageUploadServiceTest {

    private static final long PROFILE_IMAGE_BYTES = 120L;
    private static final long MAX_PROFILE_IMAGE_BYTES = 5 * 1024 * 1024;

    private final S3Presigner presigner = mock(S3Presigner.class);
    private final AdminImageUploadService service = new AdminImageUploadService(presigner,
            new S3StorageProperties("bucket", "ap-northeast-2", "https://images.example", "prefix"));

    @ParameterizedTest
    @CsvSource({"image/jpeg, 1", "image/png, " + PROFILE_IMAGE_BYTES, "image/webp, " + MAX_PROFILE_IMAGE_BYTES})
    @DisplayName("허용된 프로필 이미지에 10분간 유효한 업로드 URL과 필수 헤더를 발급한다")
    void issueProfileImageUpload(String contentType, Long contentLength) throws Exception {
        PresignedPutObjectRequest signed = mock(PresignedPutObjectRequest.class);
        given(signed.url()).willReturn(URI.create("https://s3.example/upload").toURL());
        given(signed.expiration()).willReturn(Instant.parse("2026-12-02T01:00:00Z"));
        given(signed.signedHeaders()).willReturn(Map.of("host", List.of("s3.example")));

        AtomicReference<PutObjectPresignRequest> requested = new AtomicReference<>();
        given(presigner.presignPutObject(any(PutObjectPresignRequest.class))).willAnswer(invocation -> {
            requested.set(invocation.getArgument(0));
            return signed;
        });

        AiPersonaImageUploadResponse response = service.issueAiPersonaUploadUrl(
                new AiPersonaImageUploadRequest(contentType, contentLength));

        assertThat(response.profileImageKey()).isEqualTo(
                UUID.fromString(response.profileImageKey()).toString());
        assertThat(requested.get().putObjectRequest())
                .extracting(value -> value.bucket(), value -> value.key(), value -> value.contentType())
                .containsExactly("bucket", "prefix/profiles/ai-personas/" + response.profileImageKey(), contentType);
        assertThat(requested.get().signatureDuration()).isEqualTo(Duration.ofMinutes(10));
        assertThat(response).extracting(value -> value.uploadUrl(), value -> value.expiresAt())
                .containsExactly("https://s3.example/upload", Instant.parse("2026-12-02T01:00:00Z"));
        assertThat(response.requiredHeaders()).containsExactlyInAnyOrderEntriesOf(
                Map.of("Content-Type", contentType, "Cache-Control", AdminImageUploadService.CACHE_CONTROL));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "image/gif")
    @DisplayName("지원하지 않는 형식의 프로필 이미지 업로드를 거절한다")
    void rejectUnsupportedContentType(String contentType) {
        assertThatThrownBy(() -> service.issueAiPersonaUploadUrl(
                new AiPersonaImageUploadRequest(contentType, PROFILE_IMAGE_BYTES)))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(presigner);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, MAX_PROFILE_IMAGE_BYTES + 1})
    @DisplayName("크기가 없거나 1바이트부터 5MiB 범위를 벗어난 프로필 이미지 업로드를 거절한다")
    void rejectInvalidContentLength(Long contentLength) {
        assertThatThrownBy(() -> service.issueAiPersonaUploadUrl(new AiPersonaImageUploadRequest("image/png", contentLength)))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(presigner);
    }

    @Test
    @DisplayName("프로필 이미지 서명 실패는 해당 작업의 안전한 오류 메시지를 반환한다")
    void wrapProfileImagePresignerFailure() {
        given(presigner.presignPutObject(any(PutObjectPresignRequest.class)))
                .willThrow(SdkClientException.builder().message("credential detail").build());

        assertThatThrownBy(() -> service.issueAiPersonaUploadUrl(new AiPersonaImageUploadRequest("image/png", PROFILE_IMAGE_BYTES)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("AI 프로필 이미지 업로드 URL 발급에 실패했습니다.");
    }
}
