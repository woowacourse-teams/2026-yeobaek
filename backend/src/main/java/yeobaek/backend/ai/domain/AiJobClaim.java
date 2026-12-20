package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiJobClaim {

    // 정상 처리 상한(외부 AI 호출 타임아웃 30초)보다 길어야 처리 중인 작업을 멈춘 작업으로 오인하지 않는다.
    private static final Duration LEASE = Duration.ofSeconds(60);
    private static final int MAX_RECOVERIES = 3;

    @Column(name = "lease_until")
    private LocalDateTime leaseUntil;

    @Column(name = "claim_count", nullable = false)
    private int count;

    @Column(name = "recoveries", nullable = false)
    private int recoveries;

    private AiJobClaim(LocalDateTime leaseUntil, int count, int recoveries) {
        this.leaseUntil = leaseUntil;
        this.count = count;
        this.recoveries = recoveries;
    }

    static AiJobClaim unclaimed() {
        return new AiJobClaim(null, 0, 0);
    }

    AiJobClaim claim(LocalDateTime claimedAt) {
        return new AiJobClaim(claimedAt.plus(LEASE), count + 1, recoveries);
    }

    AiJobClaim recover(LocalDateTime recoveredAt) {
        return new AiJobClaim(recoveredAt.plus(LEASE), count + 1, recoveries + 1);
    }

    // 선점 횟수는 펜싱 토큰이라 되돌리면 늦게 끝난 이전 처리의 쓰기가 통과하므로 유지한다.
    AiJobClaim reopen() {
        return new AiJobClaim(null, count, 0);
    }

    // 복구 상한까지 멈춘 작업은 원인을 고치지 않고 재처리하면 서버를 다시 멈출 수 있다.
    public boolean isRecoveryLimitReached() {
        return !canRecover();
    }

    boolean isExpiredAt(LocalDateTime at) {
        return leaseUntil != null && !at.isBefore(leaseUntil);
    }

    boolean canRecover() {
        return recoveries < MAX_RECOVERIES;
    }
}
