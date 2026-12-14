package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.book.domain.vo.PassageRange;

class ExistingJobRangesTest {

    @Test
    @DisplayName("이미 작업을 만든 범위와 한 문단이라도 겹치는 후보는 고르지 않는다")
    void excludesCandidatesOverlappingExistingJobRanges() {
        ExistingJobRanges existing = new ExistingJobRanges(List.of(new PassageRange(3, 4)));

        assertThat(existing.newRangesAmong(List.of(
                new PassageRange(1, 2), new PassageRange(2, 3), new PassageRange(4, 6), new PassageRange(5, 6))))
                .containsExactly(new PassageRange(1, 2), new PassageRange(5, 6));
    }
}
