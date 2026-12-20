package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.CreateTagsRequest;
import software.amazon.awssdk.services.ec2.model.DeleteTagsRequest;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesRequest;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesResponse;
import software.amazon.awssdk.services.ec2.model.Instance;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import software.amazon.awssdk.services.ec2.model.Reservation;
import software.amazon.awssdk.services.ec2.model.StartInstancesRequest;
import software.amazon.awssdk.services.ec2.model.StartInstancesResponse;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;
import software.amazon.awssdk.services.ec2.model.Tag;
import yeobaek.backend.admin.domain.DevEc2Reservation;

class DevEc2ServiceTest {

    private static final String ID = "i-0123456789abcdef0";
    private final Ec2Client ec2 = mock(Ec2Client.class);
    private final DevEc2Service service = new DevEc2Service(ec2, ID);
    private final DescribeInstancesRequest query = DescribeInstancesRequest.builder().instanceIds(ID).build();

    @Test
    @DisplayName("중지된 개발 인스턴스 하나에만 시작을 요청한다")
    void startsStoppedInstance() {
        var launch = Instant.ofEpochSecond(Instant.now().getEpochSecond());
        given(ec2.describeInstances(query)).willReturn(response(InstanceStateName.STOPPED, launch.minusSeconds(600)))
                .willReturn(response(InstanceStateName.PENDING, launch));
        var start = StartInstancesRequest.builder().instanceIds(ID).build();
        given(ec2.startInstances(start)).willReturn(StartInstancesResponse.builder().startingInstances(
                change -> change.instanceId(ID).previousState(state -> state.name(InstanceStateName.STOPPED))).build());

        var result = service.start(60).orElseThrow();
        assertThat(result.state()).isEqualTo("pending");
        assertThat(result.stopAt()).isEqualTo(launch.plusSeconds(3600));
        var tag = Tag.builder().key("YeobaekAutoStop")
                .value(launch.toEpochMilli() + ":" + result.stopAt().getEpochSecond()).build();
        verify(ec2).createTags(CreateTagsRequest.builder().resources(ID).tags(tag).build());
        verify(ec2).startInstances(start);
    }

    @Test
    @DisplayName("시작이 거부된 경우 다른 기동에 적용될 예약을 남기지 않는다")
    void rejectedByAws() {
        givenState(InstanceStateName.STOPPED);
        var start = StartInstancesRequest.builder().instanceIds(ID).build();
        given(ec2.startInstances(start)).willThrow(SdkClientException.create("failed"));
        assertThatThrownBy(() -> service.start(60)).isInstanceOf(SdkClientException.class);
        verify(ec2).describeInstances(query);
        verify(ec2).startInstances(start);
        verifyNoMoreInteractions(ec2);
    }

    @Test
    @DisplayName("실행 중인 개발 인스턴스만 강제 종료 없이 중지한다")
    void stopsRunningInstance() {
        givenState(InstanceStateName.RUNNING);

        assertThat(service.stop().orElseThrow().state()).isEqualTo("stopping");
        verify(ec2).stopInstances(StopInstancesRequest.builder().instanceIds(ID).build());
    }

    @ParameterizedTest
    @EnumSource(value = InstanceStateName.class, mode = EnumSource.Mode.EXCLUDE, names = "STOPPED")
    @DisplayName("중지 상태가 아니면 시작하지 않는다")
    void rejectsStart(InstanceStateName state) {
        givenState(state);

        assertThat(service.start(60)).isEmpty();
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

    @Test
    @DisplayName("기존 예약 만료 시각에 한 시간을 더하고 수동 중지 시 예약을 삭제한다")
    void extendAndCancel() {
        var launch = Instant.now().minusSeconds(120);
        var original = DevEc2Reservation.start(launch, 30);
        givenState(InstanceStateName.RUNNING, launch, tag(original));
        assertThat(service.status().stopAt()).isEqualTo(original.deadline());
        var extended = service.extend(original.deadline()).orElseThrow();
        assertThat(extended.stopAt()).isEqualTo(original.deadline().plusSeconds(3600));
        var saved = tag(original.extend(original.deadline(), launch).orElseThrow());
        verify(ec2).createTags(CreateTagsRequest.builder().resources(ID).tags(saved).build());
        givenState(InstanceStateName.RUNNING, launch, saved);
        assertThat(service.extend(original.deadline())).isEmpty();
        service.stop();
        verify(ec2).deleteTags(DeleteTagsRequest.builder().resources(ID).tags(saved).build());
    }

    @Test
    @DisplayName("예약 태그 정리가 실패해도 접수된 중지는 유지되고 다음 기동에서 이전 예약은 무효다")
    void failedTagCleanup() {
        var launch = Instant.now().minusSeconds(600);
        var old = tag(DevEc2Reservation.start(launch, 30));
        givenState(InstanceStateName.RUNNING, launch, old);
        given(ec2.deleteTags(DeleteTagsRequest.builder().resources(ID).tags(old).build()))
                .willThrow(SdkClientException.create("unavailable"));
        assertThat(service.stop().orElseThrow().state()).isEqualTo("stopping");
        givenState(InstanceStateName.RUNNING, launch.plusSeconds(1), old);
        assertThat(service.status().stopAt()).isNull();
    }

    @Test
    @DisplayName("만료된 예약은 타이머가 확인하기 전이라도 연장할 수 없다")
    void rejectExpired() {
        var launch = Instant.now().minusSeconds(1801);
        var expired = DevEc2Reservation.start(launch, 30);
        givenState(InstanceStateName.RUNNING, launch, tag(expired));
        assertThat(service.extend(expired.deadline())).isEmpty();
        verify(ec2).describeInstances(query);
        verifyNoMoreInteractions(ec2);
    }

    @Test
    @DisplayName("예약이 없거나 다른 기동의 예약이면 연장하지 않는다")
    void staleLaunch() {
        var now = Instant.now();
        var previous = DevEc2Reservation.start(now.minusSeconds(1), 30);
        givenState(InstanceStateName.RUNNING, now, tag(previous));
        assertThat(service.status().stopAt()).isNull();
        assertThat(service.extend(previous.deadline())).isEmpty();
    }

    @Test
    @DisplayName("선택할 수 없는 사용 시간은 예약과 시작 전에 거부한다")
    void invalidDuration() {
        givenState(InstanceStateName.STOPPED);
        assertThatThrownBy(() -> service.start(1)).isInstanceOf(IllegalArgumentException.class);
        verify(ec2).describeInstances(query);
        verifyNoMoreInteractions(ec2);
    }

    private Tag tag(DevEc2Reservation reservation) {
        return Tag.builder().key("YeobaekAutoStop").value(reservation.encode()).build();
    }

    private void givenState(InstanceStateName state) {
        givenState(state, Instant.ofEpochMilli(1700000000000L));
    }

    private void givenState(InstanceStateName state, Instant launch, Tag... tags) {
        given(ec2.describeInstances(query)).willReturn(response(state, launch, tags));
    }

    private DescribeInstancesResponse response(InstanceStateName state, Instant launch, Tag... tags) {
        var instance = Instance.builder().instanceId(ID).launchTime(launch).tags(tags)
                .state(builder -> builder.name(state)).build();
        var reservation = Reservation.builder().instances(instance).build();
        return DescribeInstancesResponse.builder().reservations(reservation).build();
    }
}
