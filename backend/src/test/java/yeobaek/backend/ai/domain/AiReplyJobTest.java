package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiReplyJobTest {

    @Test
    @DisplayName("이미 처리 중인 답변 작업은 다시 시작할 수 없다")
    void rejectsStartingAJobAlreadyInProgress() {
        AiReplyJob job = new AiReplyJob(1L, 2L, 3L, 4L);
        job.startProcessing();

        assertThat(job.getStatus()).isEqualTo(AiReplyJob.Status.PROCESSING);
        assertThatThrownBy(job::startProcessing).isInstanceOf(IllegalStateException.class);
    }
}
