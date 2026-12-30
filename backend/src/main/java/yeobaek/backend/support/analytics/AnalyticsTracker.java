package yeobaek.backend.support.analytics;

public interface AnalyticsTracker {

    void track(Long memberId, AnalyticsEvent event);

    void trackForClub(Long clubId, AnalyticsEvent event);
}
