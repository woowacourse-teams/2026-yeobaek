package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;
import yeobaek.backend.ai.repository.AiProviderCircuitOpeningRepository;
import yeobaek.backend.ai.repository.AiProviderCircuitRepository;
import yeobaek.backend.support.IntegrationTest;

class AiProviderCircuitsTest extends IntegrationTest {

    @Autowired
    private AiProviderCircuits circuits;
    @Autowired
    private AiProviderCircuitRepository circuitRepository;
    @Autowired
    private AiProviderCircuitOpeningRepository openings;
    @Autowired
    private EntityManager entityManager;

    /**
     * 목적: 서버 여러 대가 같은 판단을 하도록 서비스 상태를 DB에 두고, 끊긴 기간을 나중에 볼 수 있게 남긴다.
     * 방법: 제공자 장애를 세 번 기록하면 끊긴 서비스로 보이고, 원인과 시작 시각이 있는 끊김 기록이 생기는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("제공자 장애가 세 번 이어지면 끊고 원인과 시작 시각을 기록한다")
    void opensAfterThreeProviderFailures() {
        LocalDateTime before = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.NO_RESPONSE, null);
        assertThat(circuits.openProviders()).isEmpty();
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.INVALID_RESPONSE, null);

        assertThat(circuits.openProviders()).containsExactly(AiProvider.OPENAI);
        assertThat(openings.findAll()).singleElement().satisfies(opening -> {
            assertThat(opening.getProvider()).isEqualTo(AiProvider.OPENAI);
            assertThat(opening.getCause()).isEqualTo("INVALID_RESPONSE");
            assertThat(opening.getOpenedAt()).isAfterOrEqualTo(before);
            assertThat(opening.getClosedAt()).isNull();
        });
    }

    /**
     * 목적: 마이그레이션이 한 번 넣어 둔 데이터에 기대지 않고, 상태 행이 없어도 동작하게 한다.
     * 방법: 행이 없는 상태에서 성공·회복 확인 결과를 기록해도 행이 생기지 않고,
     *      실패를 여러 번 기록하면 제공자마다 행이 하나만 생기는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("상태 행이 없으면 첫 실패 때 만들고, 제공자마다 하나만 둔다")
    void createsCircuitOnFirstFailure() {
        circuits.recordSuccess(AiProvider.OPENAI);
        circuits.recordProbeSuccess(AiProvider.OPENAI);
        circuits.recordProbeFailure(AiProvider.OPENAI, null);
        assertThat(circuitRepository.count()).isZero();

        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);

        assertThat(circuitRepository.findAll()).singleElement()
                .extracting(AiProviderCircuit::getProvider, AiProviderCircuit::getConsecutiveFailures)
                .containsExactly(AiProvider.OPENAI, 2);
    }

    /**
     * 목적: 다른 서비스로 생성할 수 있는데도 거부된 요청 때문에 사용자가 실패를 겪지 않게 한다.
     * 방법: 요청이 한 번 거부되면 그 서비스를 바로 끊어 다음 시도가 다른 서비스로 가게 하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("요청이 한 번 거부되면 그 서비스를 바로 끊는다")
    void opensOnRejectedRequest() {
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.INVALID_REQUEST, null);

        assertThat(circuits.openProviders()).containsExactly(AiProvider.OPENAI);
    }

    @Test
    @DisplayName("모델 출력 문제와 정책 거절은 서비스 장애로 세지 않는다")
    void ignoresModelAndRefusalFailures() {
        for (int attempt = 0; attempt < 3; attempt++) {
            circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.UNUSABLE_OUTPUT, null);
            circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.REFUSED, null);
            circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.BLOCKED_PROMPT, null);
        }

        assertThat(circuits.openProviders()).isEmpty();
        assertThat(openings.findAll()).isEmpty();
    }

    @Test
    @DisplayName("성공하면 이어지던 장애 수를 처음부터 다시 센다")
    void successResetsFailureCount() {
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);

        circuits.recordSuccess(AiProvider.OPENAI);
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, null);

        assertThat(circuits.openProviders()).isEmpty();
    }

    @Test
    @DisplayName("느린 응답도 장애로 세고 원인을 느린 응답으로 남긴다")
    void countsSlowResponses() {
        circuits.recordSlow(AiProvider.OPENAI);
        circuits.recordSlow(AiProvider.OPENAI);
        circuits.recordSlow(AiProvider.OPENAI);

        assertThat(openings.findAll()).singleElement()
                .extracting(AiProviderCircuitOpening::getCause).isEqualTo(AiProviderCircuits.SLOW_CAUSE);
    }

    @Test
    @DisplayName("한도 소진은 한 번에 끊고, 응답이 알려 준 대기 시간 뒤에 회복을 확인한다")
    void opensImmediatelyAndHonorsRetryAfter() {
        LocalDateTime before = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        circuits.recordFailure(AiProvider.ANTHROPIC, AiGenerationFailure.QUOTA_EXCEEDED, Duration.ofMinutes(5));

        assertThat(circuits.openProviders()).containsExactly(AiProvider.ANTHROPIC);
        assertThat(circuit(AiProvider.ANTHROPIC).getNextProbeAt()).isAfterOrEqualTo(before.plusMinutes(5));
        assertThat(circuits.probesDueAt(LocalDateTime.now())).isEmpty();
    }

    /**
     * 목적: 제공자가 기다릴 시간을 알려 주면, 그동안 작업이 그 제공자를 거치지 않고 다른 제공자로 가게 한다.
     * 방법: 연속 실패로 세는 실패라도 대기 시간이 있으면 한 번에 끊고 그 시각에 회복을 확인하는지,
     *      속도 제한은 대기 시간이 없어도 한 번에 끊는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("대기 시간을 알려 준 실패와 속도 제한은 한 번에 끊는다")
    void opensImmediatelyWhenProviderAsksToWait() {
        LocalDateTime before = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.PROVIDER_ERROR, Duration.ofMinutes(2));
        circuits.recordFailure(AiProvider.GEMINI, AiGenerationFailure.RATE_LIMITED, null);

        assertThat(circuits.openProviders()).containsExactlyInAnyOrder(AiProvider.OPENAI, AiProvider.GEMINI);
        assertThat(circuit(AiProvider.OPENAI).getNextProbeAt()).isAfterOrEqualTo(before.plusMinutes(2));
        assertThat(circuit(AiProvider.GEMINI).getNextProbeAt()).isBefore(before.plusMinutes(1));
    }

    /**
     * 목적: 서버 여러 대가 같은 서비스에 회복 확인 요청을 겹쳐 보내지 않게 한다.
     * 방법: 확인 시각이 된 서비스를 한 번 맡으면, 확인이 끝나기 전에는 다시 맡을 수 없는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("회복 확인은 확인 시각이 된 뒤 한 번만 맡을 수 있다")
    void claimsProbeOnce() {
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.UNAUTHORIZED, null);
        LocalDateTime due = circuit(AiProvider.OPENAI).getNextProbeAt();

        assertThat(circuits.claimProbe(AiProvider.OPENAI, due.minusNanos(1_000))).isFalse();
        assertThat(circuits.probesDueAt(due)).containsExactly(AiProvider.OPENAI);
        assertThat(circuits.claimProbe(AiProvider.OPENAI, due)).isTrue();
        assertThat(circuits.claimProbe(AiProvider.OPENAI, due)).isFalse();
    }

    @Test
    @DisplayName("회복 확인에 성공하면 다시 쓰고 끊김 기록에 종료 시각을 남긴다")
    void closesOnProbeSuccess() {
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.UNAUTHORIZED, null);

        circuits.recordProbeSuccess(AiProvider.OPENAI);

        assertThat(circuits.openProviders()).isEmpty();
        assertThat(openings.findAll()).singleElement()
                .satisfies(opening -> assertThat(opening.getClosedAt()).isNotNull());
    }

    @Test
    @DisplayName("회복 확인에 실패하면 간격을 늘려 다음 확인 시각을 미룬다")
    void postponesProbeOnFailure() {
        circuits.recordFailure(AiProvider.OPENAI, AiGenerationFailure.UNAUTHORIZED, null);
        LocalDateTime before = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        circuits.recordProbeFailure(AiProvider.OPENAI, null);
        circuits.recordProbeFailure(AiProvider.OPENAI, null);

        AiProviderCircuit circuit = circuit(AiProvider.OPENAI);
        assertThat(circuit.getProbeFailures()).isEqualTo(2);
        // 두 번째 실패 뒤 간격은 2초에서 최대 25%를 줄인 값이다.
        assertThat(circuit.getNextProbeAt()).isAfterOrEqualTo(before.plus(Duration.ofMillis(1_500)));
        assertThat(circuits.openProviders()).containsExactly(AiProvider.OPENAI);
    }

    private AiProviderCircuit circuit(AiProvider provider) {
        entityManager.flush();
        entityManager.clear();
        return circuitRepository.findById(provider).orElseThrow();
    }
}
