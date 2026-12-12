package yeobaek.backend.admin.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.REASON;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadResponse;
import yeobaek.backend.admin.dto.BookCoverUploadUrlRequest;
import yeobaek.backend.admin.dto.BookCoverUploadUrlResponse;
import yeobaek.backend.support.InvalidRequestException;
import yeobaek.backend.support.storage.S3StorageProperties;

@Service
@Slf4j
public class AdminImageUploadService {

    public static final long MAX_CONTENT_LENGTH = 5L * 1024 * 1024;
    public static final String CACHE_CONTROL = "public,max-age=31536000,immutable";
    // 임시 경로: 운영 S3 권한이 book-covers/* 에만 열려 있어 그 하위를 쓴다. 권한을 바꿀 수 있게 되면 /profiles/ai-personas/로 되돌린다.
    static final String AI_PERSONA_IMAGE_KEY_PATH = "/book-covers/ai-personas/";
    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(10);
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final S3Presigner s3Presigner;
    private final S3StorageProperties properties;

    public AdminImageUploadService(S3Presigner s3Presigner, S3StorageProperties properties) {
        this.s3Presigner = s3Presigner;
        this.properties = properties;
    }

    public BookCoverUploadUrlResponse issueBookCoverUploadUrl(BookCoverUploadUrlRequest request) {
        log.atInfo().addKeyValue(OPERATION, "admin.bookCover.issueBookCoverUploadUrl")
                .addKeyValue("contentTypeProvided", request.contentType() != null)
                .addKeyValue("contentLength", request.contentLength())
                .log("표지 업로드 URL을 발급합니다.");
        validateContentType(request.contentType());
        validateContentLength(request.contentLength());
        validateContentLength(request.lowContentLength());

        String id = UUID.randomUUID().toString();
        String baseKey = properties.prefix() + "/book-covers/";
        var response = new BookCoverUploadUrlResponse(id,
                issueTarget(baseKey + "orgin/" + id, request.contentType()),
                issueTarget(baseKey + "low/" + id, "image/jpeg"),
                issueTarget(baseKey + id, "image/jpeg"));

        log.atInfo().addKeyValue(OPERATION, "admin.bookCover.issueBookCoverUploadUrl").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("contentType", request.contentType()).addKeyValue("contentLength", request.contentLength())
                .addKeyValue("lowContentLength", request.lowContentLength())
                .log("표지 업로드 URL을 발급했습니다.");
        return response;
    }

    public AiPersonaImageUploadResponse issueAiPersonaUploadUrl(AiPersonaImageUploadRequest request) {
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.issueAiPersonaUploadUrl")
                .addKeyValue("contentTypeProvided", request.contentType() != null)
                .addKeyValue("contentLength", request.contentLength())
                .log("AI 프로필 이미지 업로드 URL 발급을 시작합니다.");
        validateAiPersonaImage(request);

        String key = properties.prefix() + AI_PERSONA_IMAGE_KEY_PATH + UUID.randomUUID();
        PresignedPutObjectRequest signed = presign(key, request.contentType(),
                "AI 프로필 이미지 업로드 URL 발급에 실패했습니다.");
        var response = new AiPersonaImageUploadResponse(key, signed.url().toString(), signed.expiration(),
                requiredHeaders(signed, request.contentType()));

        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.issueAiPersonaUploadUrl").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("contentType", request.contentType()).addKeyValue("contentLength", request.contentLength())
                .log("AI 프로필 이미지 업로드 URL을 발급했습니다.");
        return response;
    }

    private BookCoverUploadUrlResponse.UploadTarget issueTarget(String key, String contentType) {
        PresignedPutObjectRequest presigned = presign(key, contentType, "표지 이미지 업로드 URL 발급에 실패했습니다.");
        return new BookCoverUploadUrlResponse.UploadTarget(presigned.url().toString(), presigned.expiration(),
                requiredHeaders(presigned, contentType));
    }

    private PresignedPutObjectRequest presign(String key, String contentType, String failureMessage) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(key)
                .contentType(contentType)
                .cacheControl(CACHE_CONTROL)
                .build();

        log.atInfo().addKeyValue(OPERATION, "s3.presign")
                .log("S3 서명 URL 발급 요청을 시작합니다.");
        try {
            PresignedPutObjectRequest response = s3Presigner.presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(UPLOAD_URL_TTL)
                    .putObjectRequest(putObjectRequest)
                    .build());
            log.atInfo().addKeyValue(OPERATION, "s3.presign").addKeyValue(RESULT, SUCCESS)
                    .log("S3 서명 URL 발급 요청을 완료했습니다.");
            return response;
        } catch (SdkException exception) {
            throw new IllegalStateException(failureMessage, exception);
        }
    }

    private Map<String, String> requiredHeaders(PresignedPutObjectRequest presigned, String contentType) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", contentType);
        headers.put("Cache-Control", CACHE_CONTROL);
        presigned.signedHeaders().forEach((name, values) -> {
            if (!"host".equalsIgnoreCase(name)
                    && !"content-type".equalsIgnoreCase(name)
                    && !"cache-control".equalsIgnoreCase(name)) {
                headers.put(name, String.join(",", values));
            }
        });
        return headers;
    }

    private void validateContentType(String contentType) {
        if (contentType == null) {
            throw new InvalidRequestException("표지 이미지 MIME 타입은 필수입니다.",
                    Map.of(REASON, "content_type_missing"));
        }
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new InvalidRequestException("표지 이미지는 JPEG, PNG, WebP 형식만 허용합니다.",
                    Map.of(REASON, "content_type_unsupported"));
        }
    }

    private void validateContentLength(Long contentLength) {
        if (contentLength == null || contentLength < 1 || contentLength > MAX_CONTENT_LENGTH) {
            throw new InvalidRequestException("표지 이미지 크기는 1바이트 이상 5 MiB 이하여야 합니다.",
                    Map.of(REASON, "content_length_out_of_range", "contentLength", String.valueOf(contentLength)));
        }
    }

    private void validateAiPersonaImage(AiPersonaImageUploadRequest request) {
        if (request.contentType() == null || !ALLOWED_CONTENT_TYPES.contains(request.contentType())) {
            throw new InvalidRequestException("AI 프로필 이미지는 JPEG, PNG, WebP 형식만 허용합니다.",
                    Map.of(REASON, "content_type_unsupported"));
        }
        if (request.contentLength() == null || request.contentLength() < 1
                || request.contentLength() > MAX_CONTENT_LENGTH) {
            throw new InvalidRequestException("AI 프로필 이미지 크기는 1바이트 이상 5 MiB 이하여야 합니다.",
                    Map.of(REASON, "content_length_out_of_range"));
        }
    }
}
