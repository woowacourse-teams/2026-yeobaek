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
    @DisplayName("백그라운드 AI 게시 이벤트는 회원 대신 모임 식별자로 전송한다")
    void captureClubEventWithoutMemberIdentity() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        var event = AnalyticsEvent.aiAutoCommentPublished(CLUB_ID, 50L, 30L, 3L, 12L, 9L);

        tracker.trackForClub(CLUB_ID, event);

        var optionsCaptor = ArgumentCaptor.forClass(PostHogCaptureOptions.class);
        verify(postHog).capture(eq("club:10"), eq("backend_ai_comment_published"), optionsCaptor.capture());
        assertThat(optionsCaptor.getValue().getProperties())
                .containsEntry("club_id", CLUB_ID)
                .containsEntry("$process_person_profile", false)
                .doesNotContainKeys("member_id", "content");
    }

    @Test
    @DisplayName("PostHog 전송 실패를 격리하고 민감한 SDK 상세 없이 진단 경고를 남긴다")
    void logsCaptureFailureWithDiagnosticFields() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        var tracker = new PostHogAnalyticsTracker(postHog, "prod");
        String sdkErrorMessage = "capture failed with secret credential";
        doThrow(new IllegalStateException(sdkErrorMessage)).when(postHog)
                .capture(anyString(), anyString(), any());

        try (var logs = new LogCapture(PostHogAnalyticsTracker.class.getName())) {
            assertThatCode(() -> tracker.track(MEMBER_ID, AnalyticsEvent.memberCreate()))
                    .doesNotThrowAnyException();

            var event = logs.event("analytics.track", "recovered");
            assertThat(event).extracting(logged -> logged.getLevel(), logged -> logged.getThrowableProxy())
                    .containsExactly(Level.WARN, null);
            assertThat(List.of(logs.field(event, "analyticsMemberId"), logs.field(event, "eventName")))
                    .containsExactly(MEMBER_ID, "backend_member_create");
            assertThat(logs.hasField(event, "memberId")).isFalse();
            assertThat(logs.structuredText()).doesNotContain(sdkErrorMessage);
        }
    }
}
