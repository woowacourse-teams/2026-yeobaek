package yeobaek.backend.ai.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;
import yeobaek.backend.ai.domain.AiRetryBackoff;
import yeobaek.backend.ai.domain.AiRetryJitter;
import yeobaek.backend.ai.repository.AiProviderCircuitOpeningRepository;
import yeobaek.backend.ai.repository.AiProviderCircuitRepository;

@Service
@RequiredArgsConstructor
class AiProviderCircuits {

    static final String SLOW_CAUSE = "SLOW_RESPONSE";
    // 시험 요청이 응답 대기 상한을 넘겨 끝나지 않아도 다음 시험을 막지 않도록 잡아 두는 시간이다.
    private static final Duration PROBE_LEASE = AiHttp.READ_TIMEOUT.plusSeconds(30);

    private final AiProviderCircuitRepository circuits;
    private final AiProviderCircuitOpeningRepository openings;

    @Transactional(readOnly = true)
    public Set<AiProvider> openProviders() {
        Set<AiProvider> open = EnumSet.noneOf(AiProvider.class);
        for (AiProviderCircuit circuit : circuits.findAll()) {
            if (circuit.isOpen()) {
                open.add(circuit.getProvider());
            }
        }
        return open;
    }

    @Transactional(readOnly = true)
    public List<AiProvider> probesDueAt(LocalDateTime at) {
        return circuits.findAll().stream()
                .filter(circuit -> circuit.isProbeDueAt(at))
                .map(AiProviderCircuit::getProvider)
                .toList();
    }

    @Transactional
    public void recordSuccess(AiProvider provider) {
        circuits.resetFailures(provider);
    }

    @Transactional
    public void recordFailure(AiProvider provider, AiGenerationFailure failure, Duration retryAfter) {
        if (failure.getCircuit() == AiGenerationFailure.Circuit.IGNORE) {
            return;
        }
        // 기다릴 시간을 알려 준 제공자는 그때까지 쓸 수 없다고 보고, 그 시각에 회복을 확인한다.
        boolean opensImmediately = failure.getCircuit() == AiGenerationFailure.Circuit.OPEN || retryAfter != null;
        recordFailure(provider, failure.name(), opensImmediately, retryAfter);
    }

    @Transactional
    public void recordSlow(AiProvider provider) {
        recordFailure(provider, SLOW_CAUSE, false, null);
    }

    private void recordFailure(AiProvider provider, String cause, boolean opensImmediately, Duration retryAfter) {
        LocalDateTime failedAt = LocalDateTime.now();
        circuits.insertIfAbsent(provider.name());
        AiProviderCircuit circuit = circuits.findByIdForUpdate(provider).orElseThrow();
        if (circuit.recordFailure(opensImmediately, failedAt, probeDelay(retryAfter, 0))) {
            openings.save(new AiProviderCircuitOpening(provider, cause, failedAt));
        }
    }

    @Transactional
    public boolean claimProbe(AiProvider provider, LocalDateTime at) {
        return circuits.claimProbe(provider, at, at.plus(PROBE_LEASE)) > 0;
    }

    @Transactional
    public void recordProbeSuccess(AiProvider provider) {
        if (circuits.close(provider) > 0) {
            openings.closeOpen(provider, LocalDateTime.now());
        }
    }

    @Transactional
    public void recordProbeFailure(AiProvider provider, Duration retryAfter) {
        AiProviderCircuit circuit = circuits.findByIdForUpdate(provider).orElse(null);
        if (circuit != null && circuit.isOpen()) {
            circuit.recordProbeFailure(LocalDateTime.now(), probeDelay(retryAfter, circuit.getProbeFailures() + 1));
        }
    }

    // 계정 문제로 끊겨도 같은 간격을 쓴다. 충전·키 교체가 언제 끝날지 서버는 알 수 없다.
    private Duration probeDelay(Duration retryAfter, int probeFailures) {
        if (retryAfter != null) {
            return retryAfter;
        }
        return AiRetryJitter.random().shorten(AiRetryBackoff.PROVIDER_PROBE.delayAfter(probeFailures + 1));
    }
}
