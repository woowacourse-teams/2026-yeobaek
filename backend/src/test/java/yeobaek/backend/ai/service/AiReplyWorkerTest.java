package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

@ExtendWith(MockitoExtension.class)
class AiReplyWorkerTest {

    private static final long JOB_ID = 1L;
    private static final long QUESTION_COMMENT_ID = 2L;
    private static final long AI_PARTICIPANT_ID = 3L;

    @Mock
    private AiReplyJobs jobs;
    @Mock
    private AiReplyJobProcessor processor;
    @InjectMocks
    private AiReplyWorker worker;

    @Test
    @DisplayName("선점한 대기 작업 한 건을 처리기에 넘긴다")
    void delegatesClaimedJob() {
        var work = new AiReplyJobs.Work(JOB_ID, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID);
        given(jobs.claimPendingJob()).willReturn(Optional.of(work));

        worker.processNext();

        verify(jobs).claimPendingJob();
        verify(processor).process(work);
    }

    @Test
    @DisplayName("선점할 대기 작업이 없으면 처리기를 호출하지 않는다")
    void skipsProcessingWhenNoJobIsAvailable() {
        given(jobs.claimPendingJob()).willReturn(Optional.empty());

        worker.processNext();

        verify(jobs).claimPendingJob();
        verifyNoInteractions(processor);
    }

    @Test
    @DisplayName("한 번의 실행이 끝나면 500ms 뒤에 다시 대기 작업을 확인하도록 설정한다")
    void schedulesNextRunWithFixedDelay() throws NoSuchMethodException {
        Scheduled schedule = AiReplyWorker.class.getMethod("processNext").getAnnotation(Scheduled.class);

        assertThat(schedule).isNotNull();
        assertThat(Duration.of(schedule.fixedDelay(), schedule.timeUnit().toChronoUnit()))
                .isEqualTo(Duration.ofMillis(500));
    }
}
