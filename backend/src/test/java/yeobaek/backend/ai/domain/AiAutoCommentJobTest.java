package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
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
            "SUCCEEDED, true, true",
            "SUCCEEDED, false, false",
            "CANCELLED, false, false"
    })
    @DisplayName("대기·처리 중, 실패, 댓글이 남은 완료 작업만 그 범위를 다룬 것으로 본다")
    void judgesRangeCoveredByStatusAndRemainingComment(AiAutoCommentJob.Status status, boolean hasComment,
                                                         boolean expected) {
        AiAutoCommentJob job = new AiAutoCommentJob(PARTICIPANT_ID, new PassageRange(1, 1), LocalDateTime.now());
        ReflectionTestUtils.setField(job, "status", status);
        ReflectionTestUtils.setField(job, "commentId", hasComment ? COMMENT_ID : null);

        assertThat(job.isRangeCovered()).isEqualTo(expected);
    }
}
