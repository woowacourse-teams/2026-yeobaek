package yeobaek.backend.ai.domain;

import java.util.EnumMap;
import java.util.Map;

public record AiUnusableOutputs(Map<AiProvider, Integer> counts) {

    public static final AiUnusableOutputs NONE = new AiUnusableOutputs(Map.of());

    public AiUnusableOutputs {
        counts.forEach((provider, count) -> {
            if (provider == null || count == null || count < 1) {
                throw new IllegalArgumentException("모델 출력 실패 수는 제공자마다 1 이상이어야 합니다.");
            }
        });
        counts = Map.copyOf(counts);
    }

    public int of(AiProvider provider) {
        return counts.getOrDefault(provider, 0);
    }

    public AiUnusableOutputs plus(AiProvider provider) {
        Map<AiProvider, Integer> added = new EnumMap<>(AiProvider.class);
        added.putAll(counts);
        added.merge(provider, 1, Integer::sum);
        return new AiUnusableOutputs(added);
    }
}
