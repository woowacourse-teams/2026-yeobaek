package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiProviderCircuitTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0);
    private static final Duration FIRST_PROBE_DELAY = Duration.ofMillis(500);

    /**
     * 목적: 일시적인 오류 한두 번으로 멀쩡한 서비스를 끊지 않으면서, 이어지는 장애에서는 빨리 다음 서비스로 넘어간다.
     * 방법: 연속 실패가 기준에 닿을 때만 끊기고 첫 회복 확인 시각이 정해지는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("세 번 연달아 실패해야 끊고 첫 회복 확인 시각을 정한다")
    void opensAfterConsecutiveFailures() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);

        List<Boolean> opened = List.of(circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY),
                circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY),
                circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY));

        assertThat(opened).containsExactly(false, false, true);

        assertThat(circuit.isOpen()).isTrue();
        assertThat(circuit.getNextProbeAt()).isEqualTo(NOW.plus(FIRST_PROBE_DELAY));
        assertThat(circuit.isProbeDueAt(NOW)).isFalse();
        assertThat(circuit.isProbeDueAt(NOW.plus(FIRST_PROBE_DELAY))).isTrue();
    }

    @Test
    @DisplayName("성공하면 연속 실패 수를 처음부터 다시 센다")
    void successResetsConsecutiveFailures() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);
        circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY);
        circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY);

        circuit.recordSuccess();

        assertThat(circuit.recordFailure(false, NOW, FIRST_PROBE_DELAY)).isFalse();
        assertThat(circuit.isOpen()).isFalse();
    }

    @Test
    @DisplayName("한도 소진·인증 실패처럼 바로 끊는 실패는 한 번에 끊는다")
    void opensImmediatelyForAccountFailure() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);

        assertThat(circuit.recordFailure(true, NOW, FIRST_PROBE_DELAY)).isTrue();
        assertThat(circuit.isOpen()).isTrue();
    }

    @Test
    @DisplayName("끊긴 동안 끝난 호출의 실패와 성공은 회복 판단에 쓰지 않는다")
    void ignoresCallResultsWhileOpen() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);
        circuit.recordFailure(true, NOW, FIRST_PROBE_DELAY);

        assertThat(circuit.recordFailure(true, NOW.plusSeconds(10), FIRST_PROBE_DELAY)).isFalse();
        circuit.recordSuccess();

        assertThat(circuit.isOpen()).isTrue();
        assertThat(circuit.getNextProbeAt()).isEqualTo(NOW.plus(FIRST_PROBE_DELAY));
    }

    @Test
    @DisplayName("회복 확인에 실패하면 확인 실패 수를 세고 다음 확인 시각을 미룬다")
    void probeFailurePostponesNextProbe() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);
        circuit.recordFailure(true, NOW, FIRST_PROBE_DELAY);

        circuit.recordProbeFailure(NOW.plusSeconds(1), Duration.ofSeconds(1));

        assertThat(circuit.getProbeFailures()).isEqualTo(1);
        assertThat(circuit.getNextProbeAt()).isEqualTo(NOW.plusSeconds(2));
    }

    @Test
    @DisplayName("끊기지 않은 서비스에는 회복 확인 실패를 기록하지 않는다")
    void rejectsProbeFailureWhileClosed() {
        var circuit = new AiProviderCircuit(AiProvider.OPENAI);

        assertThatThrownBy(() -> circuit.recordProbeFailure(NOW, FIRST_PROBE_DELAY))
                .isInstanceOf(IllegalStateException.class);
    }
}
