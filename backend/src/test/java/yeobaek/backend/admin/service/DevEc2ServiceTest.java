package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesRequest;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesResponse;
import software.amazon.awssdk.services.ec2.model.Instance;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import software.amazon.awssdk.services.ec2.model.Reservation;
import software.amazon.awssdk.services.ec2.model.StartInstancesRequest;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;

class DevEc2ServiceTest {

    private static final String ID = "i-0123456789abcdef0";
    private final Ec2Client ec2 = mock(Ec2Client.class);
    private final DevEc2Service service = new DevEc2Service(ec2, ID);
    private final DescribeInstancesRequest query = DescribeInstancesRequest.builder().instanceIds(ID).build();

    @Test
    @DisplayName("중지된 개발 인스턴스 하나에만 시작을 요청한다")
    void startsStoppedInstance() {
        givenState(InstanceStateName.STOPPED);

        assertThat(service.start()).contains(InstanceStateName.PENDING);
        verify(ec2).startInstances(StartInstancesRequest.builder().instanceIds(ID).build());
    }

    @Test
    @DisplayName("실행 중인 개발 인스턴스만 강제 종료 없이 중지한다")
    void stopsRunningInstance() {
        givenState(InstanceStateName.RUNNING);

        assertThat(service.stop()).contains(InstanceStateName.STOPPING);
        verify(ec2).stopInstances(StopInstancesRequest.builder().instanceIds(ID).build());
    }

    @ParameterizedTest
    @EnumSource(value = InstanceStateName.class, mode = EnumSource.Mode.EXCLUDE, names = "STOPPED")
    @DisplayName("중지 상태가 아니면 시작하지 않는다")
    void rejectsStart(InstanceStateName state) {
        givenState(state);

        assertThat(service.start()).isEmpty();
        verify(ec2).describeInstances(query);
        verifyNoMoreInteractions(ec2);
    }

    @ParameterizedTest
    @EnumSource(value = InstanceStateName.class, mode = EnumSource.Mode.EXCLUDE, names = "RUNNING")
    @DisplayName("실행 상태가 아니면 중지하지 않는다")
    void rejectsStop(InstanceStateName state) {
        givenState(state);

        assertThat(service.stop()).isEmpty();
        verify(ec2).describeInstances(query);
        verifyNoMoreInteractions(ec2);
    }

    @Test
    @DisplayName("설정한 인스턴스를 조회하지 못하면 변경하지 않는다")
    void failsClosedWhenMissing() {
        given(ec2.describeInstances(query)).willReturn(DescribeInstancesResponse.builder().build());

        assertThatThrownBy(service::stop).isInstanceOf(SdkClientException.class);
        verify(ec2).describeInstances(query);
        verifyNoMoreInteractions(ec2);
    }

    private void givenState(InstanceStateName state) {
        var instance = Instance.builder().instanceId(ID).state(builder -> builder.name(state)).build();
        var reservation = Reservation.builder().instances(instance).build();
        given(ec2.describeInstances(query)).willReturn(DescribeInstancesResponse.builder()
                .reservations(reservation).build());
    }
}
