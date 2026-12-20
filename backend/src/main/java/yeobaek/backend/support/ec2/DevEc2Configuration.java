package yeobaek.backend.support.ec2;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ec2.Ec2Client;

@Configuration(proxyBeanMethods = false)
@DevEc2Enabled
public class DevEc2Configuration {

    @Bean(destroyMethod = "close")
    public Ec2Client devEc2Client() {
        return Ec2Client.builder()
                .region(Region.AP_NORTHEAST_2)
                .overrideConfiguration(config -> config.apiCallAttemptTimeout(Duration.ofSeconds(4))
                        .apiCallTimeout(Duration.ofSeconds(10)))
                .build();
    }
}
