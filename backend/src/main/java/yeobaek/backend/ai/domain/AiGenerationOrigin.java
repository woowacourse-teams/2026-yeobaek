package yeobaek.backend.ai.domain;

import java.util.Objects;

public record AiGenerationOrigin(AiGenerationSource source, String model) {

    public static final AiGenerationOrigin ADMIN = new AiGenerationOrigin(AiGenerationSource.ADMIN, null);

    public AiGenerationOrigin {
        Objects.requireNonNull(source, "생성 출처가 필요합니다.");
    }

    public static AiGenerationOrigin of(AiProvider provider, String model) {
        return new AiGenerationOrigin(AiGenerationSource.valueOf(provider.name()), model);
    }
}
