package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 제공자 활용을 30일보다 긴 기간으로 보기 위해, 끊긴 구간을 지표가 아니라 행으로 남긴다.
@Entity
@Table(name = "ai_provider_circuit_openings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiProviderCircuitOpening {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16, updatable = false)
    private AiProvider provider;

    @Column(nullable = false, length = 32, updatable = false)
    private String cause;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    public AiProviderCircuitOpening(AiProvider provider, String cause, LocalDateTime openedAt) {
        this.provider = provider;
        this.cause = cause;
        this.openedAt = openedAt;
    }

    public void close(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }
}
