package yeobaek.backend.ai.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.PassageRange;

@ExtendWith(MockitoExtension.class)
class AiAutoCommentWorkerTest {

    @Mock
    private AiAutoCommentPlanner planner;
    @Mock
    private AiAutoCommentJobs jobs;
    @Mock
    private AiAutoCommentJobProcessor processor;
    @InjectMocks
    private AiAutoCommentWorker worker;

    @Test
    @DisplayName("초대 요청을 계획한 뒤 진도 변경 한 건을 소비해 계획한다")
    void plansInvitationAndProgressChange() {
        var signal = new AiAutoCommentPlanner.ProgressSignal(1L, new ContentSequence(3));
        given(planner.claimProgressChange()).willReturn(Optional.of(signal));

        worker.planNext();

        verify(planner).planNextInvitation();
        verify(planner).planForProgress(signal);
    }

    @Test
    @DisplayName("계획 중 예외가 나도 스케줄러로 전파하지 않는다")
    void swallowsPlanningFailure() {
        willThrow(new IllegalStateException("계획 실패")).given(planner).planNextInvitation();

        worker.planNext();

        verify(planner).planNextInvitation();
    }

    @Test
    @DisplayName("선점한 자동 댓글 작업 한 건을 처리기에 넘긴다")
    void delegatesClaimedJob() {
        var work = new AiAutoCommentJobs.Work(1L, 2L, new PassageRange(3, 4));
        given(jobs.claimPendingJob()).willReturn(Optional.of(work));

        worker.processNext();

        verify(processor).process(work);
    }

    @Test
    @DisplayName("선점할 작업이 없으면 처리기를 호출하지 않는다")
    void skipsWhenNoJob() {
        given(jobs.claimPendingJob()).willReturn(Optional.empty());

        worker.processNext();

        verifyNoInteractions(processor);
    }
}
