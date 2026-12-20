package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ai_provider_circuits")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiProviderCircuit {

    // 요청량이 적어 실패율은 표본이 모이지 않으므로 연속 실패 수로 판단한다.
    static final int FAILURE_THRESHOLD = 3;

    @Id
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    private AiProvider provider;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Column(name = "opened_at")
    private LocalDateTime openedAt;

    @Column(name = "probe_failures", nullable = false)
    private int probeFailures;

    @Column(name = "next_probe_at")
    private LocalDateTime nextProbeAt;

    public AiProviderCircuit(AiProvider provider) {
        this.provider = provider;
    }

    public boolean isOpen() {
        return openedAt != null;
    }

    public boolean isProbeDueAt(LocalDateTime at) {
        return isOpen() && !nextProbeAt.isAfter(at);
    }

    public void recordSuccess() {
        if (!isOpen()) {
            consecutiveFailures = 0;
        }
    }

    // 끊긴 동안 끝난 호출의 결과는 반영하지 않는다. 회복은 시험 요청만 판단한다.
    public boolean recordFailure(boolean opensImmediately, LocalDateTime failedAt, Duration firstProbeDelay) {
        if (isOpen()) {
            return false;
        }
        consecutiveFailures++;
        if (!opensImmediately && consecutiveFailures < FAILURE_THRESHOLD) {
            return false;
        }
        openedAt = failedAt;
        probeFailures = 0;
        nextProbeAt = failedAt.plus(firstProbeDelay);
        return true;
    }

    public void recordProbeFailure(LocalDateTime failedAt, Duration nextProbeDelay) {
        if (!isOpen()) {
            throw new IllegalStateException("끊긴 제공자만 시험 요청 실패를 기록합니다.");
        }
        probeFailures++;
        nextProbeAt = failedAt.plus(nextProbeDelay);
    }
}
