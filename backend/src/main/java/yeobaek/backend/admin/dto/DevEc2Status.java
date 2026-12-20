package yeobaek.backend.admin.dto;

import java.time.Instant;
import java.util.Optional;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import yeobaek.backend.admin.domain.DevEc2Reservation;

public record DevEc2Status(String state, Instant stopAt, Long remainingSeconds) {

    public static DevEc2Status of(InstanceStateName state, Optional<DevEc2Reservation> reservation, Instant now) {
        return new DevEc2Status(state.toString(), reservation.map(DevEc2Reservation::deadline).orElse(null),
                reservation.map(value -> Math.max(0L, value.deadline().getEpochSecond() - now.getEpochSecond())).orElse(null));
    }
}
