package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.support.LogCapture;

@ExtendWith(MockitoExtension.class)
class AiProviderProbeWorkerTest {

    @Mock
    private AiProviderCircuits circuits;
    @Mock
    private AiCommentGenerators generators;
    @Mock
    private AiCommentGenerator openAi;
    @InjectMocks
    private AiProviderProbeWorker worker;

    @BeforeEach
    void setUp() {
        given(circuits.probesDueAt(any())).willReturn(List.of(AiProvider.OPENAI));
    }

    /**
     * 목적: 끊긴 서비스의 회복을 사용자 요청이 아니라 서버의 최소 생성 요청으로 확인해, 확인 실패를 사용자가 떠안지 않게 한다.
     * 방법: 확인 시각이 된 서비스를 맡아 최소 생성 요청이 성공하면 다시 쓰는 상태로 바꾸는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("맡은 서비스의 최소 생성 요청이 성공하면 다시 쓴다")
    void closesRecoveredProvider() {
        given(circuits.claimProbe(any(), any())).willReturn(true);
        given(generators.generatorOf(AiProvider.OPENAI)).willReturn(Optional.of(openAi));
        given(openAi.provider()).willReturn(AiProvider.OPENAI);

        try (var logs = new LogCapture(AiProviderProbeWorker.class.getName())) {
            worker.probeDue();

            var event = logs.event("aiProvider.probe", "success");
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(logs.field(event, "provider")).isEqualTo("OPENAI");
        }
        verify(openAi).probe();
        verify(circuits).recordProbeSuccess(AiProvider.OPENAI);
    }

    @Test
    @DisplayName("최소 생성 요청이 실패하면 응답이 알려 준 대기 시간으로 다음 확인을 미룬다")
    void postponesWhenStillFailing() {
        given(circuits.claimProbe(any(), any())).willReturn(true);
        given(generators.generatorOf(AiProvider.OPENAI)).willReturn(Optional.of(openAi));
        given(openAi.provider()).willReturn(AiProvider.OPENAI);
        willThrow(new AiGenerationException(AiGenerationFailure.RATE_LIMITED, "한도", 429, Duration.ofSeconds(7),
                null)).given(openAi).probe();

        try (var logs = new LogCapture(AiProviderProbeWorker.class.getName())) {
            worker.probeDue();

            var event = logs.event("aiProvider.probe", "failure");
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(List.of(logs.field(event, "provider"), logs.field(event, "failureType")))
                    .containsExactly("OPENAI", "RATE_LIMITED");
        }
        verify(circuits).recordProbeFailure(AiProvider.OPENAI, Duration.ofSeconds(7));
        verify(circuits, never()).recordProbeSuccess(any());
    }

    @Test
    @DisplayName("다른 서버가 이미 맡은 확인은 보내지 않는다")
    void skipsProbeClaimedByAnotherServer() {
        given(circuits.claimProbe(any(), any())).willReturn(false);

        worker.probeDue();

        verifyNoInteractions(generators);
    }
}
