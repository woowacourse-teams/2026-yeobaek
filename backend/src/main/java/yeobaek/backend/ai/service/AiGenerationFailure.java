package yeobaek.backend.ai.service;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.Set;

/**
 * 외부 AI 생성 실패를 중복 과금 위험과 재시도로 해결될 가능성에 따라 나눈다.
 */
enum AiGenerationFailure {

    /** 연결 실패·연결 타임아웃. 요청이 전달되지 않았다. */
    NOT_SENT,
    /** 응답 대기 타임아웃이나 연결 끊김. 요청이 이미 처리됐을 수 있다. */
    NO_RESPONSE,
    /** 429 요청 한도 초과. 요청이 처리되지 않았다. */
    RATE_LIMITED,
    /** 429 크레딧 소진·지출 한도 초과. 한도가 바뀌기 전에는 해결되지 않는다. */
    QUOTA_EXCEEDED,
    /** 5XX, 422, 응답 상태 failed. 처리 여부가 문서에 없어 요청이 처리됐을 수 있다고 본다. */
    PROVIDER_ERROR,
    /** 2XX 응답이지만 쓸 수 없다. 응답 미완료, 빈 응답, 형식·검증 오류. */
    INVALID_RESPONSE,
    /** 모델이나 안전 정책이 생성을 거절했다. */
    REFUSED,
    /** 401·403이나 API 키 없음. 설정을 고치기 전에는 해결되지 않는다. */
    UNAUTHORIZED,
    /** 그 밖의 4XX. 요청을 고치기 전에는 해결되지 않는다. */
    INVALID_REQUEST;

    private static final int UNAUTHORIZED_STATUS = 401;
    private static final int FORBIDDEN_STATUS = 403;
    private static final int UNPROCESSABLE_STATUS = 422;
    private static final int TOO_MANY_REQUESTS_STATUS = 429;
    private static final int SERVER_ERROR_STATUS = 500;
    private static final String QUOTA_ERROR_TYPE = "insufficient_quota";
    private static final String POLICY_VIOLATION_CODE = "misalignment_policy_violation";
    private static final Set<String> QUOTA_ERROR_CODES = Set.of(
            QUOTA_ERROR_TYPE,
            "credit_balance_exhausted",
            "organization_spend_limit_exceeded",
            "project_spend_limit_exceeded",
            "api_key_spend_limit_exceeded",
            "organization_usage_limit_exceeded");

    static AiGenerationFailure fromStatus(int status, String errorCode, String errorType) {
        if (status == TOO_MANY_REQUESTS_STATUS) {
            boolean quota = QUOTA_ERROR_TYPE.equals(errorType) || QUOTA_ERROR_CODES.contains(errorCode);
            return quota ? QUOTA_EXCEEDED : RATE_LIMITED;
        }
        if (status == FORBIDDEN_STATUS && POLICY_VIOLATION_CODE.equals(errorCode)) {
            return REFUSED;
        }
        if (status == UNAUTHORIZED_STATUS || status == FORBIDDEN_STATUS) {
            return UNAUTHORIZED;
        }
        if (status == UNPROCESSABLE_STATUS || status >= SERVER_ERROR_STATUS) {
            return PROVIDER_ERROR;
        }
        return INVALID_REQUEST;
    }

    /**
     * 응답을 받지 못한 실패를 원인 예외의 타입으로 나눈다.
     * {@link HttpConnectTimeoutException}은 응답 대기 타임아웃과 같은 상위 타입을 쓰므로 먼저 확인한다.
     */
    static AiGenerationFailure fromTransport(Throwable exception) {
        boolean sendFailed = false;
        boolean ioFailed = false;
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            sendFailed |= cause instanceof HttpConnectTimeoutException || cause instanceof ConnectException;
            ioFailed |= cause instanceof IOException;
        }
        if (sendFailed) {
            return NOT_SENT;
        }
        // 응답 본문 변환 실패처럼 입출력 예외가 없으면 응답은 받았지만 쓸 수 없는 경우다.
        return ioFailed ? NO_RESPONSE : INVALID_RESPONSE;
    }
}
