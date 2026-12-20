package yeobaek.backend.admin.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

public record DevEc2Reservation(Instant launch, Instant deadline) {

    public DevEc2Reservation {
        if (!deadline.isAfter(launch)) {
            throw new IllegalArgumentException("중지 시각은 기동 시각보다 늦어야 합니다.");
        }
    }

    public static void validateMinutes(int minutes) {
        if (!Set.of(30, 60, 120, 240).contains(minutes)) {
            throw new IllegalArgumentException("사용 시간은 30, 60, 120, 240분 중 선택해 주세요.");
        }
    }

    public static DevEc2Reservation start(Instant launch, int minutes) {
        validateMinutes(minutes);
        return new DevEc2Reservation(launch, Instant.ofEpochSecond(launch.getEpochSecond() + minutes * 60L));
    }

    public static Optional<DevEc2Reservation> current(String value, Instant launch) {
        if (launch == null || value == null || !value.matches("[0-9]{13}:[0-9]{10}")) {
            return Optional.empty();
        }
        String[] parts = value.split(":");
        var deadline = Instant.ofEpochSecond(Long.parseLong(parts[1]));
        if (Long.parseLong(parts[0]) != launch.toEpochMilli() || !deadline.isAfter(launch)) {
            return Optional.empty();
        }
        return Optional.of(new DevEc2Reservation(launch, deadline));
    }

    public String encode() {
        return launch.toEpochMilli() + ":" + deadline.getEpochSecond();
    }

    public Optional<DevEc2Reservation> extend(Instant expected, Instant now) {
        if (!deadline.equals(expected) || !now.isBefore(expected)) {
            return Optional.empty();
        }
        return Optional.of(new DevEc2Reservation(launch, deadline.plusSeconds(3600)));
    }
}
