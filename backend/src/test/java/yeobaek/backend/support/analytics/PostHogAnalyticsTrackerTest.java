package yeobaek.backend.support.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import com.posthog.server.PostHogCaptureOptions;
import com.posthog.server.PostHogInterface;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import yeobaek.backend.support.LogCapture;

class PostHogAnalyticsTrackerTest {

    private static final long MEMBER_ID = 1L;
    private static final long CLUB_ID = 10L;
    private static final long BOOK_ID = 5L;

    @Test
    @DisplayName("식별자와 공통 속성을 포함해 PostHog 이벤트를 전송한다")
    void captureEventWithCommonProperties() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        var event = AnalyticsEvent.clubCreate(CLUB_ID, BOOK_ID);

        tracker.track(MEMBER_ID, event);

        var optionsCaptor = ArgumentCaptor.forClass(PostHogCaptureOptions.class);
        verify(postHog).capture(eq(Long.toString(MEMBER_ID)), eq("backend_club_create"), optionsCaptor.capture());
        assertThat(optionsCaptor.getValue().getProperties())
                .containsEntry("club_id", CLUB_ID)
                .containsEntry("book_id", BOOK_ID)
                .containsEntry("source", "backend")
                .containsEntry("environment", "prod")
                .containsEntry("event_schema_version", 2)
                .containsEntry("$process_person_profile", false);
    }

    @Test
    @DisplayName("복구 가능한 PostHog 전송 예외는 호출자에게 전파되지 않는다")
    void doesNotPropagateSdkFailure() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        doThrow(new IllegalStateException()).when(postHog).capture(anyString(), anyString(), any());

        assertThatCode(() -> tracker.track(MEMBER_ID, AnalyticsEvent.memberCreate())).doesNotThrowAnyException();

        verify(postHog).capture(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("PostHog 전송 요청이 실패하면 회원과 이벤트를 식별할 수 있는 경고를 남긴다")
    void logsCaptureFailureWithDiagnosticFields() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        doThrow(new IllegalStateException()).when(postHog).capture(anyString(), anyString(), any());

        try (var logs = new LogCapture(PostHogAnalyticsTracker.class.getName())) {
            tracker.track(MEMBER_ID, AnalyticsEvent.memberCreate());

            var event = logs.event("analytics.track", "recovered");
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(List.of(logs.field(event, "analyticsMemberId"), logs.field(event, "eventName")))
                    .containsExactly(MEMBER_ID, "backend_member_create");
            assertThat(logs.hasField(event, "memberId")).isFalse();
        }
    }

    @Test
    @DisplayName("PostHog 전송 실패 경고에서 SDK 오류 원문과 스택 트레이스를 제외한다")
    void omitsSdkExceptionDetailsFromCaptureFailureWarning() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        String sdkErrorMessage = "capture failed";
        doThrow(new IllegalStateException(sdkErrorMessage)).when(postHog).capture(anyString(), anyString(), any());

        try (var logs = new LogCapture(PostHogAnalyticsTracker.class.getName())) {
            tracker.track(MEMBER_ID, AnalyticsEvent.memberCreate());

            var event = logs.event("analytics.track", "recovered");
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(logs.structuredText()).doesNotContain(sdkErrorMessage);
        }
    }
}
