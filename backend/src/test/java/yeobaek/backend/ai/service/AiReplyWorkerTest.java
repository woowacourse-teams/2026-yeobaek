package yeobaek.backend.ai.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiUnusableOutputs;

@ExtendWith(MockitoExtension.class)
class AiReplyWorkerTest {

    private static final long JOB_ID = 1L;
    private static final long QUESTION_COMMENT_ID = 2L;
    private static final long AI_PARTICIPANT_ID = 3L;

    @Mock
    private AiReplyJobs jobs;
    @Mock
    private AiReplyJobProcessor processor;
    private AiGenerationDispatcher<AiReplyJobs.Work> dispatcher;
    private AiReplyWorker worker;

    @BeforeEach
    void setUp() {
        dispatcher = AiGenerationDispatcher.create("test-reply-", 1, jobs::claimPendingJob, processor::process);
        worker = new AiReplyWorker(dispatcher);
    }

    @AfterEach
    void tearDown() {
        dispatcher.close();
    }

    @Test
    @DisplayName("선점한 대기 작업을 처리기에 넘긴다")
    void delegatesClaimedJob() {
        var work = new AiReplyJobs.Work(JOB_ID, 1, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID,
                new AiGenerationAttempts(LocalDateTime.now(), 0, AiUnusableOutputs.NONE));
        given(jobs.claimPendingJob()).willReturn(Optional.of(work), Optional.empty());

        worker.processNext();

        verify(processor, timeout(5000)).process(work);
    }

    @Test
    @DisplayName("선점할 대기 작업이 없으면 처리기를 호출하지 않는다")
    void skipsProcessingWhenNoJobIsAvailable() {
        given(jobs.claimPendingJob()).willReturn(Optional.empty());

        worker.processNext();

        verify(jobs).claimPendingJob();
        verifyNoInteractions(processor);
    }
}
