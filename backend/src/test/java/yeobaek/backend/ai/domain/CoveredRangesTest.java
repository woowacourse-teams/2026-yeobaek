package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.vo.PassageRange;

class CoveredRangesTest {

    private static final long PARTICIPANT_ID = 1L;

    @Test
    @DisplayName("이미 다룬 구간과 한 문단이라도 겹치는 후보는 고르지 않는다")
    void excludesCandidatesOverlappingCoveredRanges() {
        CoveredRanges covered = new CoveredRanges(List.of(job(new PassageRange(3, 4))));

        assertThat(covered.uncoveredAmong(List.of(
                new PassageRange(1, 2), new PassageRange(2, 3), new PassageRange(4, 6), new PassageRange(5, 6))))
                .containsExactly(new PassageRange(1, 2), new PassageRange(5, 6));
    }

    @Test
    @DisplayName("다룬 것으로 보지 않는 작업의 범위는 다시 고를 수 있다")
    void allowsCandidatesOverlappingReleasedRanges() {
        AiAutoCommentJob cancelled = job(new PassageRange(3, 4));
        ReflectionTestUtils.setField(cancelled, "status", AiAutoCommentJob.Status.CANCELLED);
        CoveredRanges covered = new CoveredRanges(List.of(cancelled));

        assertThat(covered.uncoveredAmong(List.of(new PassageRange(3, 4))))
                .containsExactly(new PassageRange(3, 4));
    }

    private AiAutoCommentJob job(PassageRange range) {
        return new AiAutoCommentJob(PARTICIPANT_ID, range, LocalDateTime.now());
    }
}
