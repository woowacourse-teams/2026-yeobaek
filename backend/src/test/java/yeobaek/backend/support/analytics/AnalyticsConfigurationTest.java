package yeobaek.backend.support.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.posthog.server.PostHog;
import com.posthog.server.PostHogCaptureOptions;
import com.posthog.server.PostHogConfig;
import com.posthog.server.PostHogInterface;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import yeobaek.backend.support.LogCapture;

class AnalyticsConfigurationTest {

    private static final long MEMBER_ID = 1L;

    private final AnalyticsConfiguration configuration = new AnalyticsConfiguration();

    @Nested
    @DisplayName("PostHog가 비활성화되면")
    class DisabledPostHog {

        private final ApplicationContextRunner disabledContext = new ApplicationContextRunner()
                .withUserConfiguration(AnalyticsConfiguration.class, PostHogConfiguration.class)
                .withPropertyValues("posthog.enabled=false");

        @Test
        @DisplayName("분석 이벤트를 전송하지 않는다")
        void doesNotSendEvents() {
            PostHogInterface postHog = mock();

            try (var postHogFactory = mockStatic(PostHog.class)) {
                postHogFactory.when(() -> PostHog.with(any(PostHogConfig.class))).thenReturn(postHog);

                disabledContext
                        .withPropertyValues(
                                "posthog.api-key=phc_test",
                                "posthog.host=https://posthog.example.test"
                        )
                        .run(context -> {
                            context.getBean(AnalyticsTracker.class).track(MEMBER_ID, AnalyticsEvent.memberCreate());

                            verifyNoInteractions(postHog);
                        });
            }
        }

        @Test
        @DisplayName("분석 이벤트 처리 완료 로그에 enabled=false를 남긴다")
        void logsDisabledStateOnEventCompletion() {
            try (var logs = new LogCapture(NoOpAnalyticsTracker.class.getName())) {
                disabledContext.run(context -> {
                    context.getBean(AnalyticsTracker.class).track(MEMBER_ID, AnalyticsEvent.memberCreate());

                    var completed = logs.event("analytics.track", "success");
                    assertThat(logs.field(completed, "enabled")).isEqualTo(false);
                    assertThat(logs.field(completed, "eventName")).isEqualTo("backend_member_create");
                });
            }
        }
    }

    @Test
    @DisplayName("PostHog가 활성화되면 이벤트에 활성 프로파일을 담는다")
    void createPostHogTrackerWithActiveProfile() {
        PostHogInterface postHog = mock(PostHogInterface.class);
        ObjectProvider<PostHogInterface> provider = mock();
        given(provider.getIfAvailable()).willReturn(postHog);
        var environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        AnalyticsTracker tracker = configuration.analyticsTracker(provider, environment);

        tracker.track(MEMBER_ID, AnalyticsEvent.memberCreate());

        var options = ArgumentCaptor.forClass(PostHogCaptureOptions.class);
        verify(postHog).capture(eq(Long.toString(MEMBER_ID)), eq("backend_member_create"), options.capture());
        assertThat(options.getValue().getProperties()).containsEntry("environment", "prod");
    }
}
