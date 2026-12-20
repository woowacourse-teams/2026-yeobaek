package yeobaek.backend.admin.service;

import java.time.Instant;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.CreateTagsRequest;
import software.amazon.awssdk.services.ec2.model.DeleteTagsRequest;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesRequest;
import software.amazon.awssdk.services.ec2.model.Instance;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import software.amazon.awssdk.services.ec2.model.StartInstancesRequest;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;
import software.amazon.awssdk.services.ec2.model.Tag;
import yeobaek.backend.admin.domain.DevEc2Reservation;
import yeobaek.backend.admin.dto.DevEc2Status;
import yeobaek.backend.support.ec2.DevEc2Enabled;

@Slf4j
@Service
@DevEc2Enabled
public final class DevEc2Service {

    private static final String RESERVATION_TAG = "YeobaekAutoStop";
    private final Ec2Client ec2;
    private final String instanceId;

    DevEc2Service(Ec2Client ec2, @Value("${dev.instance.id}") String instanceId) {
        if (!instanceId.matches("i-[0-9a-f]{17}")) {
            throw new IllegalArgumentException("DEV_INSTANCE_ID에 개발 EC2 인스턴스 ID를 지정하세요.");
        }
        this.ec2 = ec2;
        this.instanceId = instanceId;
    }

    public DevEc2Status status() {
        var instance = describe();
        return DevEc2Status.of(instance.state().name(), reservation(instance), Instant.now());
    }

    private Instance describe() {
        var request = DescribeInstancesRequest.builder().instanceIds(instanceId).build();
        return ec2.describeInstances(request).reservations().stream()
                .flatMap(reservation -> reservation.instances().stream())
                .filter(instance -> instanceId.equals(instance.instanceId()))
                .findFirst()
                .orElseThrow(() -> SdkClientException.create("개발 EC2를 찾지 못했습니다."));
    }

    public synchronized Optional<DevEc2Status> start(int minutes) {
        var instance = describe();
        if (instance.state().name() != InstanceStateName.STOPPED) {
            return Optional.empty();
        }
        DevEc2Reservation.validateMinutes(minutes);
        var result = ec2.startInstances(StartInstancesRequest.builder().instanceIds(instanceId).build());
        boolean started = result.startingInstances().stream().anyMatch(change -> instanceId.equals(change.instanceId())
                && change.previousState().name() == InstanceStateName.STOPPED);
        if (!started) {
            return Optional.empty();
        }
        var reservation = DevEc2Reservation.start(newLaunch(instance.launchTime()), minutes);
        save(reservation);
        log.info("개발 EC2 시작과 자동 중지 예약을 요청했습니다.");
        return Optional.of(DevEc2Status.of(InstanceStateName.PENDING, Optional.of(reservation), Instant.now()));
    }

    // StartInstances 응답에는 LaunchTime이 없다. 이전 조회 결과가 남아 있으면 새 기동을 확인한 뒤 예약한다.
    private Instant newLaunch(Instant previous) {
        for (int attempt = 0; attempt < 10; attempt++) {
            var instance = describe();
            var state = instance.state().name();
            if ((state == InstanceStateName.PENDING || state == InstanceStateName.RUNNING)
                    && instance.launchTime() != null && instance.launchTime().isAfter(previous)) {
                return instance.launchTime();
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw SdkClientException.create("개발 EC2 기동 확인이 중단됐습니다.", e);
            }
        }
        throw SdkClientException.create("개발 EC2의 새 기동 시각을 확인하지 못했습니다.");
    }

    public synchronized Optional<DevEc2Status> extend(Instant expectedStopAt) {
        var instance = describe();
        var now = Instant.now();
        var extended = reservation(instance).flatMap(value -> value.extend(expectedStopAt, now));
        if (extended.isEmpty()) {
            return Optional.empty();
        }
        save(extended.get());
        return Optional.of(DevEc2Status.of(InstanceStateName.RUNNING, extended, now));
    }

    public synchronized Optional<DevEc2Status> stop() {
        var instance = describe();
        if (instance.state().name() != InstanceStateName.RUNNING) {
            return Optional.empty();
        }
        ec2.stopInstances(StopInstancesRequest.builder().instanceIds(instanceId).build());
        instance.tags().stream().filter(tag -> RESERVATION_TAG.equals(tag.key())).findFirst()
                .ifPresent(this::clearReservation);
        log.info("개발 EC2 중지 요청을 AWS가 수락했습니다.");
        return Optional.of(DevEc2Status.of(InstanceStateName.STOPPING, Optional.empty(), Instant.now()));
    }

    private void clearReservation(Tag tag) {
        try {
            ec2.deleteTags(DeleteTagsRequest.builder().resources(instanceId).tags(tag).build());
        } catch (SdkException failure) {
            // 중지는 이미 접수됐다. 남은 태그는 다음 LaunchTime과 일치하지 않는다.
            log.warn("개발 EC2 중지 접수 후 이전 예약 태그를 삭제하지 못했습니다.", failure);
        }
    }

    private Optional<DevEc2Reservation> reservation(Instance instance) {
        if (instance.state().name() != InstanceStateName.RUNNING) {
            return Optional.empty();
        }
        return instance.tags().stream().filter(tag -> RESERVATION_TAG.equals(tag.key()))
                .flatMap(tag -> DevEc2Reservation.current(tag.value(), instance.launchTime()).stream()).findFirst();
    }

    private void save(DevEc2Reservation reservation) {
        var tag = Tag.builder().key(RESERVATION_TAG).value(reservation.encode()).build();
        ec2.createTags(CreateTagsRequest.builder().resources(instanceId).tags(tag).build());
    }
}
