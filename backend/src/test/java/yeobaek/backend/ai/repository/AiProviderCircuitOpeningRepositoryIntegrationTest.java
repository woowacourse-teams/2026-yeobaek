package yeobaek.backend.ai.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;
import yeobaek.backend.support.IntegrationTest;

class AiProviderCircuitOpeningRepositoryIntegrationTest extends IntegrationTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2027, 1, 1, 0, 0);

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiProviderCircuitOpeningRepository openings;

    @BeforeEach
    void saveCircuits() {
        for (AiProvider provider : AiProvider.values()) {
            entityManager.persist(new AiProviderCircuit(provider));
        }
    }

    @Test
    @DisplayName("기간 시작 전에 열려 걸친 이력과 아직 닫히지 않은 이력을 읽고, 경계에서 끝나거나 시작한 이력은 제외한다")
    void findOverlapping() {
        var spanning = save(AiProvider.OPENAI, FROM.minusHours(1), FROM.plusHours(1));
        var inside = save(AiProvider.ANTHROPIC, FROM.plusDays(3), FROM.plusDays(3).plusSeconds(2));
        var stillOpen = save(AiProvider.GEMINI, FROM.minusDays(40), null);
        save(AiProvider.OPENAI, FROM.minusHours(2), FROM);
        save(AiProvider.ANTHROPIC, TO, TO.plusHours(1));
        entityManager.flush();
        entityManager.clear();

        assertThat(openings.findOverlapping(FROM, TO))
                .extracting(AiProviderCircuitOpening::getId)
                .containsExactlyInAnyOrder(spanning.getId(), inside.getId(), stillOpen.getId());
    }

    private AiProviderCircuitOpening save(AiProvider provider, LocalDateTime openedAt, LocalDateTime closedAt) {
        var opening = new AiProviderCircuitOpening(provider, "SERVER_ERROR", openedAt);
        if (closedAt != null) {
            opening.close(closedAt);
        }
        entityManager.persist(opening);
        return opening;
    }
}
