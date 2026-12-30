package yeobaek.backend.support.analytics;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class ClubAnalyticsListener {

    private final AnalyticsTracker tracker;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void track(ClubAnalyticsEvent event) {
        tracker.trackForClub(event.clubId(), event.event());
    }
}
