package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.vo.PassageRange;

class AiAutoCommentJobTest {

    private static final long PARTICIPANT_ID = 1L;
    private static final long COMMENT_ID = 9L;

    @ParameterizedTest(name = "상태 = {0}, 댓글 남음 = {1} → 다룬 구간 = {2}")
    @CsvSource({
            "PENDING, false, true",
            "PROCESSING, false, true",
            "FAILED, false, true",
            "REJECTED, false, true",
            "SUCCEEDED, true, true",
            "SUCCEEDED, false, false",
            "CANCELLED, false, false"
    })
    @DisplayName("대기·처리 중, 실패·거절, 댓글이 남은 완료 작업만 그 범위를 다룬 것으로 본다")
    void judgesRangeCoveredByStatusAndRemainingComment(AiAutoCommentJob.Status status, boolean hasComment,
                                                         boolean expected) {
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), LocalDateTime.now());
        ReflectionTestUtils.setField(job, "status", status);
        ReflectionTestUtils.setField(job, "commentId", hasComment ? COMMENT_ID : null);

        assertThat(job.isRangeCovered()).isEqualTo(expected);
    }

    @Test
    @DisplayName("처리 기한이 지난 자동 댓글 작업도 응답을 받지 못한 실패로 세고 다시 처리한다")
    void recoversExpiredJobAsFailure() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 12, 19, 9, 0);
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), startedAt);
        job.startProcessing(startedAt);

        AiGenerationAttempts attempts = job.recover(startedAt.plus(Duration.ofSeconds(60))).orElseThrow();

        assertThat(attempts).isEqualTo(new AiGenerationAttempts(startedAt, 1, AiUnusableOutputs.NONE));
        assertThat(job.getClaim().getRecoveries()).isEqualTo(1);
    }

    @Test
    @DisplayName("재시도 기간이 지난 자동 댓글 작업은 복구하지 않고 실패로 끝낸다")
    void failsWhenRetryPeriodIsOver() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 12, 19, 9, 0);
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), startedAt);
        job.startProcessing(startedAt);

        assertThat(job.recover(startedAt.plus(Duration.ofHours(4)))).isEmpty();

        assertThat(job.getStatus()).isEqualTo(AiAutoCommentJob.Status.FAILED);
    }

    @Test
    @DisplayName("실패한 자동 댓글 작업을 처음 접수된 상태로 되돌려도 그 범위는 계속 다룬 것으로 본다")
    void reopensFailedJobKeepingRangeCovered() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 12, 19, 9, 0);
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), startedAt);
        job.startProcessing(startedAt);
        job.recover(startedAt.plus(Duration.ofHours(4)));
        LocalDateTime reopenedAt = startedAt.plus(Duration.ofHours(5));

        job.reopen(reopenedAt);

        assertThat(job)
                .extracting(AiAutoCommentJob::getStatus, AiAutoCommentJob::getNextAttemptAt,
                        AiAutoCommentJob::getFirstAttemptedAt, AiAutoCommentJob::getConsecutiveFailures)
                .containsExactly(AiAutoCommentJob.Status.PENDING, reopenedAt, reopenedAt, 0);
        assertThat(job.getClaim())
                .extracting(AiJobClaim::getCount, AiJobClaim::getRecoveries, AiJobClaim::getLeaseUntil)
                .containsExactly(1, 0, null);
        assertThat(job.isRangeCovered()).isTrue();
    }

    @Test
    @DisplayName("실패하지 않은 자동 댓글 작업은 되돌리지 않는다")
    void rejectsReopeningUnfailedJob() {
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), LocalDateTime.now());

        assertThatThrownBy(() -> job.reopen(LocalDateTime.now())).isInstanceOf(IllegalStateException.class);
    }
}
