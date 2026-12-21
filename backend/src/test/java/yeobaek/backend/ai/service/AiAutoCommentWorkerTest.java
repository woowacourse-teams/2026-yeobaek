package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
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
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.support.LogCapture;

@ExtendWith(MockitoExtension.class)
class AiAutoCommentWorkerTest {

    @Mock
    private AiAutoCommentJobCreator jobCreator;
    @Mock
    private AiAutoCommentJobs jobs;
    @Mock
    private AiAutoCommentJobProcessor processor;
    private AiGenerationDispatcher<AiAutoCommentJobs.Work> dispatcher;
    private AiAutoCommentWorker worker;

    @BeforeEach
    void setUp() {
        dispatcher = AiGenerationDispatcher.create("test-auto-comment-", 1, jobs::claimPendingJob, processor::process);
        worker = new AiAutoCommentWorker(jobCreator, dispatcher);
    }

    @AfterEach
    void tearDown() {
        dispatcher.close();
    }

    @Test
    @DisplayName("AI 초대와 진도 변경은 각자의 스케줄에서 작업을 생성한다")
    void createsJobsForInvitationAndProgressChangeSeparately() {
        worker.createJobsForInvitation();

        verify(jobCreator).createJobsForPendingInvitation();
        verify(jobCreator, never()).createJobsForPendingProgressChange();

        worker.createJobsForProgressChange();

        verify(jobCreator).createJobsForPendingProgressChange();
        verify(jobCreator).createJobsForPendingInvitation();
    }

    @Test
    @DisplayName("이벤트로 작업 생성에 실패하면 그 이벤트를 실패로 기록하고, 기록한 이벤트를 로그에 남긴다")
    void marksEventFailedWhenJobCreationFails() {
        willThrow(new AutoCommentJobCreationException(7L, new IllegalStateException("작업 생성 실패")))
                .given(jobCreator).createJobsForPendingProgressChange();

        try (var logs = new LogCapture(AiAutoCommentWorker.class.getName())) {
            worker.createJobsForProgressChange();

            verify(jobCreator).markProgressChangeFailed(7L);
            assertThat(failureLogFields(logs, "eventType", "eventId", "errorType", "failureRecorded"))
                    .containsExactly("progressChange", 7L, "IllegalStateException", true);
        }
    }

    @Test
    @DisplayName("이벤트를 꺼내기 전에 실패하면 실패로 기록할 이벤트가 없다")
    void swallowsFailureBeforeClaimingEvent() {
        willThrow(new IllegalStateException("연결 실패")).given(jobCreator).createJobsForPendingInvitation();

        try (var logs = new LogCapture(AiAutoCommentWorker.class.getName())) {
            worker.createJobsForInvitation();

            verify(jobCreator, never()).markInvitationFailed(anyLong());
            assertThat(failureLogFields(logs, "eventType", "eventId", "errorType", "failureRecorded"))
                    .containsExactly("invitation", null, "IllegalStateException", false);
        }
    }

    @Test
    @DisplayName("실패 기록마저 실패해도 스케줄러로 전파하지 않고, 기록하지 못한 이벤트임을 로그에 남긴다")
    void swallowsFailureOfRecordingFailure() {
        willThrow(new AutoCommentJobCreationException(7L, new IllegalStateException("작업 생성 실패")))
                .given(jobCreator).createJobsForPendingInvitation();
        willThrow(new IllegalArgumentException("기록 실패")).given(jobCreator).markInvitationFailed(7L);

        try (var logs = new LogCapture(AiAutoCommentWorker.class.getName())) {
            worker.createJobsForInvitation();

            verify(jobCreator).markInvitationFailed(7L);
            assertThat(failureLogFields(logs, "eventId", "errorType", "failureRecorded", "recordErrorType"))
                    .containsExactly(7L, "IllegalStateException", false, "IllegalArgumentException");
        }
    }

    @Test
    @DisplayName("선점한 자동 댓글 작업을 처리기에 넘긴다")
    void delegatesClaimedJob() {
        var work = new AiAutoCommentJobs.Work(1L, 1, 2L, new PassageRange(3, 4),
                new AiGenerationAttempts(LocalDateTime.now(), 0, AiUnusableOutputs.NONE));
        given(jobs.claimPendingJob()).willReturn(Optional.of(work), Optional.empty());

        worker.generateAutoComment();

        verify(processor, timeout(5000)).process(work);
    }

    @Test
    @DisplayName("선점할 작업이 없으면 처리기를 호출하지 않는다")
    void skipsWhenNoJob() {
        given(jobs.claimPendingJob()).willReturn(Optional.empty());

        worker.generateAutoComment();

        verifyNoInteractions(processor);
    }

    private static List<Object> failureLogFields(LogCapture logs, String... keys) {
        assertThat(logs.events("aiAutoComment.createJobs")).hasSize(1);
        var event = logs.event("aiAutoComment.createJobs", "failure");
        return Arrays.stream(keys).map(key -> logs.field(event, key)).toList();
    }
}
