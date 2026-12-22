package yeobaek.backend.ai.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.comment.domain.vo.CommentContent;

// 실패한 시도를 같은 요청 안에서 다음 제공자로 넘기지 않는다. 다음 제공자는 작업 재시도가 이어 간다.
@Component
class AiCommentGenerators {

    static final String GENERATION_DURATION = "yeobaek.ai.generation.duration";
    static final String REPEATED_UNUSABLE_OUTPUTS = "yeobaek.ai.generation.repeated_unusable_outputs";
    static final String REJECTED_REQUESTS = "yeobaek.ai.generation.rejected_requests";
    // 같은 입력에 쓸 수 없는 출력이 반복되면 그 작업만 다음 제공자로 넘긴다. 같은 모델도 출력이 매번 달라 몇 번은 다시 시도한다.
    static final int UNUSABLE_OUTPUTS_PER_PROVIDER = 3;
    // 답변 대기 화면이 길어지는 것을 장애로 본다. 결과는 버리지 않고 쓴다.
    static final Duration SLOW_REPLY = Duration.ofSeconds(9);
    // 앞 서비스를 쓸 수 없을 때만 다음 서비스를 쓴다. Haiku는 지침을 더 충실히 따랐고, Gemini는 가장 빨랐지만 본문 사실을 잘못 옮긴 사례가 있었다.
    static final List<AiProvider> PROVIDER_ORDER = List.of(AiProvider.OPENAI, AiProvider.ANTHROPIC, AiProvider.GEMINI);

    private final List<AiCommentGenerator> generators;
    private final AiProviderCircuits circuits;
    private final MeterRegistry registry;
    private final Duration slowReply;

    @Autowired
    AiCommentGenerators(List<AiCommentGenerator> generators, AiProviderCircuits circuits, MeterRegistry registry) {
        this(generators, circuits, registry, SLOW_REPLY);
    }

    AiCommentGenerators(List<AiCommentGenerator> generators, AiProviderCircuits circuits, MeterRegistry registry,
                        Duration slowReply) {
        this.slowReply = slowReply;
        this.generators = generators.stream()
                .sorted(Comparator.comparingInt(AiCommentGenerators::orderOf))
                .toList();
        this.circuits = circuits;
        this.registry = registry;
    }

    private static int orderOf(AiCommentGenerator generator) {
        int order = PROVIDER_ORDER.indexOf(generator.provider());
        if (order < 0) {
            throw new IllegalStateException("사용 순서에 없는 AI 서비스입니다: " + generator.provider());
        }
        return order;
    }

    Generated<CommentContent> generateReply(AiReplyPrompt prompt, AiGenerationAttempts attempts) {
        return generate("reply", slowReply, attempts, generator -> generator.generateReply(prompt));
    }

    // 자동 댓글은 기다리는 사용자가 없어 응답 대기 상한(30초)을 넘긴 경우만 실패로 센다.
    <T> Generated<T> generateAutoComment(AiAutoCommentPrompt prompt, AiGenerationAttempts attempts,
                                         Function<AiAutoCommentDraft, T> validate) {
        return generate("auto_comment", null, attempts,
                generator -> validate.apply(generator.generateAutoComment(prompt)));
    }

    Optional<AiCommentGenerator> generatorOf(AiProvider provider) {
        return generators.stream().filter(generator -> generator.provider() == provider).findFirst();
    }

    private <T> Generated<T> generate(String kind, Duration slowThreshold, AiGenerationAttempts attempts,
                                      Function<AiCommentGenerator, T> call) {
        AiCommentGenerator generator = generatorFor(attempts);
        AiProvider provider = generator.provider();
        long startedAt = System.nanoTime();
        try {
            T result = call.apply(generator);
            Duration elapsed = record(kind, provider, "success", startedAt);
            if (slowThreshold != null && elapsed.compareTo(slowThreshold) > 0) {
                circuits.recordSlow(provider);
            } else {
                circuits.recordSuccess(provider);
            }
            return new Generated<>(result, AiGenerationOrigin.of(provider, generator.model()));
        } catch (AiGenerationException exception) {
            record(kind, provider, exception.getFailure().name(), startedAt);
            circuits.recordFailure(provider, exception.getFailure(), exception.getRetryAfter());
            countRepeatedUnusableOutput(kind, provider, attempts, exception);
            countRejectedRequest(kind, provider, exception.getRejection());
            exception.attributedTo(provider, generator.model());
            throw exception;
        }
    }

    private AiCommentGenerator generatorFor(AiGenerationAttempts attempts) {
        List<AiCommentGenerator> configured = generators.stream().filter(AiCommentGenerator::isConfigured).toList();
        List<AiCommentGenerator> remaining = configured.stream()
                .filter(generator -> attempts.unusableOutputs().of(generator.provider())
                        < UNUSABLE_OUTPUTS_PER_PROVIDER)
                .toList();
        if (!configured.isEmpty() && remaining.isEmpty()) {
            throw new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT_ON_ALL_PROVIDERS,
                    "모든 AI 제공자가 이 작업에 쓸 수 없는 출력을 냈거나 요청을 거부했습니다.");
        }
        Set<AiProvider> open = circuits.openProviders();
        return remaining.stream()
                .filter(generator -> !open.contains(generator.provider()))
                .findFirst()
                .orElseThrow(() -> new AiGenerationException(AiGenerationFailure.NO_PROVIDER,
                        "사용할 수 있는 AI 제공자가 없습니다."));
    }

    private void countRepeatedUnusableOutput(String kind, AiProvider provider, AiGenerationAttempts attempts,
                                             AiGenerationException exception) {
        if (exception.getFailure() != AiGenerationFailure.UNUSABLE_OUTPUT
                || attempts.unusableOutputs().of(provider) + 1 != UNUSABLE_OUTPUTS_PER_PROVIDER) {
            return;
        }
        registry.counter(REPEATED_UNUSABLE_OUTPUTS, "kind", kind, "provider", provider.name()).increment();
    }

    private void countRejectedRequest(String kind, AiProvider provider, AiRequestRejection rejection) {
        if (rejection == null) {
            return;
        }
        registry.counter(REJECTED_REQUESTS, "kind", kind, "provider", provider.name(),
                "cause", rejection.cause().name()).increment();
    }

    private Duration record(String kind, AiProvider provider, String result, long startedAt) {
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        Timer.builder(GENERATION_DURATION)
                .description("외부 AI 생성 호출 시간")
                .tag("kind", kind)
                .tag("provider", provider.name())
                .tag("result", result)
                .register(registry)
                .record(elapsed);
        return elapsed;
    }

    record Generated<T>(T result, AiGenerationOrigin origin) {
    }
}
