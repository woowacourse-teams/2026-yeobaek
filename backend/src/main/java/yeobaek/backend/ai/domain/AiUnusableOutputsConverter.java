package yeobaek.backend.ai.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;

// "OPENAI:3,ANTHROPIC:1"처럼 제공자 순서대로 저장한다. 실패가 없으면 빈 문자열이다.
@Converter
public class AiUnusableOutputsConverter implements AttributeConverter<AiUnusableOutputs, String> {

    private static final String ENTRY_DELIMITER = ",";
    private static final String COUNT_DELIMITER = ":";

    @Override
    public String convertToDatabaseColumn(AiUnusableOutputs outputs) {
        AiUnusableOutputs stored = outputs == null ? AiUnusableOutputs.NONE : outputs;
        return Arrays.stream(AiProvider.values())
                .filter(provider -> stored.of(provider) > 0)
                .map(provider -> provider.name() + COUNT_DELIMITER + stored.of(provider))
                .collect(Collectors.joining(ENTRY_DELIMITER));
    }

    @Override
    public AiUnusableOutputs convertToEntityAttribute(String column) {
        if (column == null || column.isBlank()) {
            return AiUnusableOutputs.NONE;
        }
        Map<AiProvider, Integer> counts = new EnumMap<>(AiProvider.class);
        for (String entry : column.split(ENTRY_DELIMITER)) {
            String[] parts = entry.split(COUNT_DELIMITER);
            counts.put(AiProvider.valueOf(parts[0]), Integer.valueOf(parts[1]));
        }
        return new AiUnusableOutputs(counts);
    }
}
