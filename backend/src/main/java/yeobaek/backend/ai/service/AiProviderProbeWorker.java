package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import yeobaek.backend.ai.domain.AiProvider;

// 실제 작업으로 회복을 확인하면 사용자 요청이 실패를 떠안으므로, 서버가 최소 생성 요청을 보내 확인한다.
@Component
@RequiredArgsConstructor
@Slf4j
class AiProviderProbeWorker {

    private static final String PROBE_OPERATION = "aiProvider.probe";

    private final AiProviderCircuits circuits;
    private final AiCommentGenerators generators;

    @Scheduled(fixedDelay = 500, scheduler = "aiProviderProbeScheduler")
    void probeDue() {
        LocalDateTime now = LocalDateTime.now();
        for (AiProvider provider : circuits.probesDueAt(now)) {
            if (circuits.claimProbe(provider, now)) {
                generators.generatorOf(provider).ifPresent(this::probe);
            }
        }
    }

    private void probe(AiCommentGenerator generator) {
        AiProvider provider = generator.provider();
        try {
            generator.probe();
            circuits.recordProbeSuccess(provider);
            log.atInfo().addKeyValue(OPERATION, PROBE_OPERATION).addKeyValue(RESULT, "success")
                    .addKeyValue("provider", provider.name())
                    .log("AI 제공자가 회복되어 다시 사용합니다.");
        } catch (AiGenerationException exception) {
            circuits.recordProbeFailure(provider, exception.getRetryAfter());
            log.atWarn().addKeyValue(OPERATION, PROBE_OPERATION).addKeyValue(RESULT, "failure")
                    .addKeyValue("provider", provider.name())
                    .addKeyValue("failureType", exception.getFailure().name())
                    .log("AI 제공자가 아직 회복되지 않았습니다.");
        }
    }
}
