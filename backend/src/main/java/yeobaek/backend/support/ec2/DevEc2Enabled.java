package yeobaek.backend.support.ec2;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Profile("prod & !dev & !local & !test")
@ConditionalOnProperty(name = "dev.ec2.control.enabled", havingValue = "true")
public @interface DevEc2Enabled {
}
