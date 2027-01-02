package yeobaek.backend.support.tracing;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.ObservationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.support.ScheduledTaskObservationContext;

@Configuration(proxyBeanMethods = false)
public class ScheduledTraceSamplingConfiguration {

    // Collector의 tail_sampling(infra/*/otel-collector.yaml)이 이 이름과 값으로 대상을 고른다.
    private static final KeyValue ERROR_OR_SLOW_ONLY =
            KeyValue.of("yeobaek.trace.sampling", "error-or-slow-only");

    @Bean
    ObservationFilter scheduledTraceSamplingFilter() {
        return context -> context instanceof ScheduledTaskObservationContext
                ? context.addHighCardinalityKeyValue(ERROR_OR_SLOW_ONLY)
                : context;
    }
}
