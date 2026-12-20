package yeobaek.backend.admin.service;

import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesRequest;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import software.amazon.awssdk.services.ec2.model.StartInstancesRequest;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;
import yeobaek.backend.support.ec2.DevEc2Enabled;

@Slf4j
@Service
@DevEc2Enabled
public final class DevEc2Service {

    private final Ec2Client ec2;
    private final String instanceId;

    DevEc2Service(Ec2Client ec2, @Value("${dev.instance.id}") String instanceId) {
        if (!instanceId.matches("i-[0-9a-f]{17}")) {
            throw new IllegalArgumentException("DEV_INSTANCE_ID에 개발 EC2 인스턴스 ID를 지정하세요.");
        }
        this.ec2 = ec2;
        this.instanceId = instanceId;
    }

    public InstanceStateName status() {
        var request = DescribeInstancesRequest.builder().instanceIds(instanceId).build();
        return ec2.describeInstances(request).reservations().stream()
                .flatMap(reservation -> reservation.instances().stream())
                .filter(instance -> instanceId.equals(instance.instanceId()))
                .map(instance -> instance.state().name())
                .findFirst()
                .orElseThrow(() -> SdkClientException.create("개발 EC2를 찾지 못했습니다."));
    }

    public synchronized Optional<InstanceStateName> start() {
        if (status() != InstanceStateName.STOPPED) {
            return Optional.empty();
        }
        var request = StartInstancesRequest.builder().instanceIds(instanceId).build();
        ec2.startInstances(request);
        log.info("개발 EC2 시작 요청을 AWS가 수락했습니다.");
        return Optional.of(InstanceStateName.PENDING);
    }

    public synchronized Optional<InstanceStateName> stop() {
        if (status() != InstanceStateName.RUNNING) {
            return Optional.empty();
        }
        var request = StopInstancesRequest.builder().instanceIds(instanceId).build();
        ec2.stopInstances(request);
        log.info("개발 EC2 중지 요청을 AWS가 수락했습니다.");
        return Optional.of(InstanceStateName.STOPPING);
    }
}
