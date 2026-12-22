package io.throughline.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 可观测与防护过滤器装配：traceId 过滤器 + HTTP API 限流过滤器。
 */
@Configuration
@EnableConfigurationProperties(ObservabilityProperties.class)
@ConditionalOnProperty(prefix = "throughline.observability", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ObservabilityConfiguration {

    @Bean
    @ConditionalOnProperty(
            prefix = "throughline.observability.trace", name = "enabled", havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter(ObjectProvider<MeterRegistry> metrics) {
        FilterRegistrationBean<TraceIdFilter> registration =
                new FilterRegistrationBean<>(new TraceIdFilter(metrics.getIfAvailable(SimpleMeterRegistry::new)));
        registration.setName("throughlineTraceIdFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "throughline.observability.rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<ApiRateLimitFilter> apiRateLimitFilter(
            ObservabilityProperties properties,
            ObjectProvider<MeterRegistry> metrics,
            ObjectProvider<Clock> clocks) {
        Clock clock = clocks.getIfAvailable(Clock::systemUTC);
        ObservabilityProperties.RateLimit rateLimit = properties.rateLimit();
        SlidingWindowRequestLimiter limiter = new SlidingWindowRequestLimiter(
                rateLimit.requestsPerMinute(), Duration.ofSeconds(rateLimit.windowSeconds()), clock);
        ApiRateLimitFilter filter = new ApiRateLimitFilter(
                limiter, rateLimit.windowSeconds(), clock, metrics.getIfAvailable(SimpleMeterRegistry::new));
        FilterRegistrationBean<ApiRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("throughlineApiRateLimitFilter");
        registration.addUrlPatterns("/api/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
