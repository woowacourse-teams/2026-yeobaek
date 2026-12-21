package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiReplyJobTest {

    private static final LocalDateTime STARTED_AT = LocalDateTime.of(2026, 12, 19, 9, 0);
    private static final Duration LEASE = Duration.ofSeconds(60);
    private static final Duration RETRY_PERIOD = Duration.ofHours(4);
    private static final int MAX_RECOVERIES = 3;

    @Test
    @DisplayName("처리 기한이 남은 작업은 복구하지 않는다")
    void rejectsRecoveryBeforeLeaseExpires() {
        AiReplyJob job = processingJob();

        assertThatThrownBy(() -> job.recover(STARTED_AT.plus(LEASE).minusNanos(1_000)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("처리 기한이 지난 작업은 응답을 받지 못한 실패로 세고 다시 처리한다")
    void recoversExpiredJobAsFailure() {
        AiReplyJob job = processingJob();
        LocalDateTime recoveredAt = STARTED_AT.plus(LEASE);

        AiGenerationAttempts attempts = job.recover(recoveredAt).orElseThrow();

        assertThat(attempts).isEqualTo(new AiGenerationAttempts(STARTED_AT, 1, AiUnusableOutputs.NONE));
        assertThat(job.getClaim())
                .extracting(AiJobClaim::getCount, AiJobClaim::getRecoveries, AiJobClaim::getLeaseUntil)
                .containsExactly(2, 1, recoveredAt.plus(LEASE));
        assertThat(job.getStatus()).isEqualTo(AiReplyJob.Status.PROCESSING);
    }

    @Test
    @DisplayName("첫 시도부터 재시도 기간이 지났으면 복구하지 않고 실패로 끝낸다")
    void failsWhenRetryPeriodIsOver() {
        AiReplyJob job = processingJob();

        assertThat(job.recover(STARTED_AT.plus(RETRY_PERIOD))).isEmpty();

        assertThat(job)
                .extracting(AiReplyJob::getStatus, AiReplyJob::getConsecutiveFailures)
                .containsExactly(AiReplyJob.Status.FAILED, 1);
    }

    /**
     * 목적: 처리하던 서버를 매번 멈추게 하는 작업이 복구될 때마다 다른 서버까지 멈추게 하지 않는다.
     * 방법: 처리 기한이 지난 작업을 상한만큼 복구한 뒤 다시 복구하면 실패로 끝내는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
     */
    @Test
    @DisplayName("복구 상한만큼 복구한 작업은 다시 멈추면 실패로 끝낸다")
    void failsAfterMaxRecoveries() {
        AiReplyJob job = processingJob();
        LocalDateTime at = STARTED_AT;
        for (int recovery = 0; recovery < MAX_RECOVERIES; recovery++) {
            at = at.plus(LEASE);
            assertThat(job.recover(at)).isPresent();
        }

        assertThat(job.recover(at.plus(LEASE))).isEmpty();

        assertThat(job.getStatus()).isEqualTo(AiReplyJob.Status.FAILED);
    }

    /**
     * 목적: 관리자가 원인을 고친 뒤 재처리한 작업이 이전 시도 기록 때문에 곧바로 다시 실패하지 않게 한다.
     * 방법: 복구 상한까지 멈춰 실패한 작업을 되돌리면 재시도 기한과 복구 횟수가 처음부터 적용되는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
     */
    @Test
    @DisplayName("실패한 작업을 처음 접수된 상태로 되돌리되 선점 횟수는 유지한다")
    void reopensFailedJobKeepingClaimCount() {
        AiReplyJob job = failedAfterMaxRecoveries();
        int claimCount = job.getClaim().getCount();
        LocalDateTime reopenedAt = STARTED_AT.plus(RETRY_PERIOD).plusHours(1);

        job.reopen(reopenedAt);

        assertThat(job)
                .extracting(AiReplyJob::getStatus, AiReplyJob::getNextAttemptAt, AiReplyJob::getFirstAttemptedAt,
                        AiReplyJob::getConsecutiveFailures)
                .containsExactly(AiReplyJob.Status.PENDING, reopenedAt, reopenedAt, 0);
        assertThat(job.getClaim())
                .extracting(AiJobClaim::getCount, AiJobClaim::getRecoveries, AiJobClaim::getLeaseUntil)
                .containsExactly(claimCount, 0, null);
        assertThat(job.startProcessing(reopenedAt))
                .isEqualTo(new AiGenerationAttempts(reopenedAt, 0, AiUnusableOutputs.NONE));
        assertThat(job.getClaim().getCount()).isEqualTo(claimCount + 1);
    }

    @Test
    @DisplayName("복구 상한에 이른 실패 작업을 구분한다")
    void marksRecoveryLimit() {
        assertThat(failedAfterMaxRecoveries().getClaim().isRecoveryLimitReached()).isTrue();
        assertThat(processingJob().getClaim().isRecoveryLimitReached()).isFalse();
    }

    @Test
    @DisplayName("실패하지 않은 작업은 되돌리지 않는다")
    void rejectsReopeningUnfailedJob() {
        AiReplyJob job = processingJob();

        assertThatThrownBy(() -> job.reopen(STARTED_AT)).isInstanceOf(IllegalStateException.class);
        assertThat(job.getStatus()).isEqualTo(AiReplyJob.Status.PROCESSING);
    }

    private AiReplyJob failedAfterMaxRecoveries() {
        AiReplyJob job = processingJob();
        LocalDateTime at = STARTED_AT;
        for (int recovery = 0; recovery <= MAX_RECOVERIES; recovery++) {
            at = at.plus(LEASE);
            job.recover(at);
        }
        return job;
    }

    private AiReplyJob processingJob() {
        AiReplyJob job = new AiReplyJob(1L, 2L, 3L, 4L, STARTED_AT);
        job.startProcessing(STARTED_AT);
        return job;
    }
}
