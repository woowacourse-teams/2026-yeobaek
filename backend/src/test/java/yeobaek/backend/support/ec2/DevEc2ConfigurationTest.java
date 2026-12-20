package yeobaek.backend.support.ec2;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import java.util.Map;
import software.amazon.awssdk.services.ec2.Ec2Client;
import yeobaek.backend.admin.controller.DevEc2Controller;
import yeobaek.backend.admin.service.DevEc2Service;

class DevEc2ConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DevEc2Configuration.class, DevEc2Service.class, DevEc2Controller.class);

    @ParameterizedTest
    @ValueSource(strings = {"dev", "prod,dev", "local", "prod,local", "test"})
    @DisplayName("개발과 로컬에서는 설정을 켜도 API와 AWS 클라이언트를 등록하지 않는다")
    void disabledOutsideProduction(String profiles) {
        runner.withPropertyValues("spring.profiles.active=" + profiles, "dev.ec2.control.enabled=true")
                .run(context -> assertThat(context).doesNotHaveBean(DevEc2Controller.class)
                        .doesNotHaveBean(DevEc2Service.class).doesNotHaveBean(Ec2Client.class));
    }

    @Test
    @DisplayName("운영에서도 명시적으로 켜지 않으면 기능을 등록하지 않는다")
    void disabledByDefault() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .run(context -> assertThat(context).doesNotHaveBean(DevEc2Controller.class));
    }

    @Test
    @DisplayName("잘못된 인스턴스 ID를 지정하면 활성화에 실패한다")
    void rejectInvalidInstanceId() {
        runner.withPropertyValues("spring.profiles.active=prod", "dev.ec2.control.enabled=true", "dev.instance.id=*")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("운영 Compose의 환경변수로 제어 기능을 활성화한다")
    void enableForProduction() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource("compose", Map.of(
                                "DEV_EC2_CONTROL_ENABLED", "true",
                                "DEV_INSTANCE_ID", "i-0123456789abcdef0"))))
                .run(context -> assertThat(context).hasSingleBean(DevEc2Controller.class)
                        .hasSingleBean(DevEc2Service.class).hasSingleBean(Ec2Client.class));
    }
}
