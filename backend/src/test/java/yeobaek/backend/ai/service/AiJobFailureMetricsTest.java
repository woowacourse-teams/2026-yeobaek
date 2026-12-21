package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AiJobFailureMetricsTest {

    @Mock
    private AiReplyJobs replyJobs;
    @Mock
    private AiAutoCommentJobs autoCommentJobs;

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private AiJobFailureMetrics metrics;

    @BeforeEach
    void setUp() {
        metrics = new AiJobFailureMetrics(replyJobs, autoCommentJobs, registry);
    }

    /**
     * 목적: 관리자 대응이 필요한 실패를 로그 유실과 무관하게 대응할 때까지 알린다.
     * 방법: 실패 작업 수를 작업 종류별 지표로 내보내는지 확인한다. Better Stack 알림은 이 지표 이름과 태그를 쓴다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
     */
    @Test
    @DisplayName("작업 종류별 실패 작업 수를 지표로 노출한다")
    void exposesFailedCountsByType() {
        given(replyJobs.countFailed()).willReturn(2L);
        given(autoCommentJobs.countFailed()).willReturn(5L);

        metrics.refresh();

        assertThat(List.of(failed("reply"), failed("auto_comment"))).containsExactly(2.0, 5.0);
    }

    @Test
    @DisplayName("지표를 읽을 때는 DB를 다시 세지 않고 마지막으로 센 값을 쓴다")
    void readsLastCountWithoutQuerying() {
        given(replyJobs.countFailed()).willReturn(1L);
        given(autoCommentJobs.countFailed()).willReturn(0L);
        metrics.refresh();

        failed("reply");
        failed("reply");

        verify(replyJobs, times(1)).countFailed();
    }

    @Test
    @DisplayName("세지 못하면 직전 값을 유지한다")
    void keepsPreviousCountWhenCountingFails() {
        given(replyJobs.countFailed()).willReturn(3L).willThrow(new IllegalStateException("DB 연결 실패"));
        given(autoCommentJobs.countFailed()).willReturn(0L);
        metrics.refresh();

        metrics.refresh();

        assertThat(failed("reply")).isEqualTo(3.0);
    }

    private double failed(String type) {
        return registry.get(AiJobFailureMetrics.FAILED_JOBS).tag("type", type).gauge().value();
    }
}
