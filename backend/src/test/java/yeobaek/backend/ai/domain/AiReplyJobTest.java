package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiReplyJobTest {

    private static final long CLUB_ID = 1L;
    private static final long QUESTION_COMMENT_ID = 2L;
    private static final long QUESTION_WRITER_ID = 3L;
    private static final long AI_PARTICIPANT_ID = 4L;

    @Test
    @DisplayName("이미 처리 중인 답변 작업은 다시 시작할 수 없다")
    void rejectsStartingAJobAlreadyInProgress() {
        AiReplyJob job = new AiReplyJob(CLUB_ID, QUESTION_COMMENT_ID, QUESTION_WRITER_ID, AI_PARTICIPANT_ID);
        job.startProcessing();

        assertThat(job.getStatus()).isEqualTo(AiReplyJob.Status.PROCESSING);
        assertThatThrownBy(job::startProcessing).isInstanceOf(IllegalStateException.class);
    }
}
