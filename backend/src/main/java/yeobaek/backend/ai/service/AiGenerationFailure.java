package yeobaek.backend.ai.service;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
enum AiGenerationFailure {

    NOT_SENT(Retry.SAFE, Circuit.COUNT),
    NO_RESPONSE(Retry.BILLING_RISK, Circuit.COUNT),
    // OpenAI 문서에 5XX 요청의 과금 여부가 없어, 요청이 처리됐을 수 있다고 본다.
    PROVIDER_ERROR(Retry.BILLING_RISK, Circuit.COUNT),
    // 응답은 받았지만 제공자가 약속한 형태가 아니다(본문 없음·해석 불가·알 수 없는 상태).
    INVALID_RESPONSE(Retry.BILLED_AGAIN, Circuit.COUNT),
    // 제공자는 정상 응답했지만 모델 출력이 지침을 어겼다(출력 상한 잘림·길이 초과·없는 문장 번호).
    // 제공자를 바꿔도 풀리지 않으므로 브레이커에 세지 않고 그 작업만 다시 시도한다.
    UNUSABLE_OUTPUT(Retry.BILLED_AGAIN, Circuit.IGNORE),
    // 계정 단위로 걸리는 실패라 한 번만 나도 그 제공자를 끊고, 다음 시도는 다른 제공자로 간다.
    RATE_LIMITED(Retry.SAFE, Circuit.OPEN),
    QUOTA_EXCEEDED(Retry.SAFE, Circuit.OPEN),
    UNAUTHORIZED(Retry.SAFE, Circuit.OPEN),
    // 요청을 거부한 원인은 대부분 모델·옵션 설정이나 계정 문제라고 보고, 한 번만 나도 그 제공자를 끊는다.
    INVALID_REQUEST(Retry.SAFE, Circuit.OPEN),
    // 정책 차단일 수 있어 다른 제공자에 다시 보내지 않는다. 입력 오류일 수도 있어 거절로 끝내지 않고 관리자가 확인한다.
    BLOCKED_PROMPT(Retry.NONE, Circuit.IGNORE),
    REFUSED(Retry.NONE, Circuit.IGNORE),
    NO_PROVIDER(Retry.NONE, Circuit.IGNORE),
    UNUSABLE_OUTPUT_ON_ALL_PROVIDERS(Retry.NONE, Circuit.IGNORE);

    private static final int BAD_REQUEST_STATUS = 400;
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

    private final Retry retry;
    private final Circuit circuit;

    boolean isRetryable() {
        return retry != Retry.NONE;
    }

    static AiGenerationFailure fromStatus(int status, String errorCode, String errorType) {
        if (status == TOO_MANY_REQUESTS_STATUS) {
            boolean quota = QUOTA_ERROR_TYPE.equals(errorType) || QUOTA_ERROR_CODES.contains(errorCode);
            return quota ? QUOTA_EXCEEDED : RATE_LIMITED;
        }
        if (status == BAD_REQUEST_STATUS && AiRequestRejection.BLOCKED_PROMPT_CODE.equals(errorCode)) {
            return BLOCKED_PROMPT;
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

    static AiGenerationFailure fromTransport(Throwable exception) {
        boolean sendFailed = false;
        boolean ioFailed = false;
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            sendFailed |= cause instanceof HttpConnectTimeoutException || cause instanceof ConnectException;
            ioFailed |= cause instanceof IOException;
        }
        // 연결 타임아웃은 응답 대기 타임아웃의 하위 타입이기도 하므로, 전달 실패를 먼저 판단한다.
        if (sendFailed) {
            return NOT_SENT;
        }
        // 응답 본문 변환 실패처럼 입출력 예외가 없으면 응답은 받았지만 쓸 수 없는 경우다.
        return ioFailed ? NO_RESPONSE : INVALID_RESPONSE;
    }

    enum Circuit {
        COUNT,
        OPEN,
        IGNORE
    }

    enum Retry {
        SAFE,
        BILLING_RISK,
        BILLED_AGAIN,
        NONE
    }
}
