package io.throughline.workbuddy;

import io.throughline.application.security.AuditRecorder;
import io.throughline.external.CircuitBreaker;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentTransport;
import io.throughline.external.FileHandoffStore;
import io.throughline.external.HandoffService;
import io.throughline.external.HttpExternalAgentTransport;
import io.throughline.external.ManualOnlyTransport;
import io.throughline.external.ProcessExternalAgentTransport;
import io.throughline.external.ResilientExternalAgent;
import io.throughline.external.RetryPolicy;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * WorkBuddy 连接器装配：API 优先；没有稳定接口时退到交接包。
 */
@Configuration
@EnableConfigurationProperties(WorkBuddyProperties.class)
@ConditionalOnProperty(prefix = "throughline.workbuddy", name = "enabled", havingValue = "true")
public class WorkBuddyConnectorConfiguration {

    @Bean
    public ExternalAgentTransport workBuddyTransport(WorkBuddyProperties properties) {
        String transport = properties.transport() == null ? "manual" : properties.transport();
        return switch (transport) {
            case "http" -> new HttpExternalAgentTransport(
                    URI.create(properties.endpoint()), () -> properties.authHeader());
            case "process" -> new ProcessExternalAgentTransport(
                    properties.command(), Path.of(properties.workDir()), properties.environment());
            default -> new ManualOnlyTransport("WorkBuddy 未配置稳定接口，改为半自动交接");
        };
    }

    @Bean
    public ResilientExternalAgent workBuddyResilientAgent(
            ExternalAgentTransport workBuddyTransport, WorkBuddyProperties properties) {
        return new ResilientExternalAgent(
                workBuddyTransport,
                new RetryPolicy(properties.maxAttempts(), Duration.ofMillis(200), 2.0, Duration.ofSeconds(2)),
                new CircuitBreaker(3, Duration.ofSeconds(30)),
                Clock.systemUTC(),
                duration -> Thread.sleep(Math.max(0, duration.toMillis())));
    }

    @Bean
    public HandoffService workBuddyHandoffService(WorkBuddyProperties properties, AuditRecorder audit) {
        return new HandoffService(new FileHandoffStore(Path.of(properties.handoffRoot())), audit);
    }

    @Bean
    public WorkBuddyConnector workBuddyConnector(
            ResilientExternalAgent workBuddyResilientAgent, HandoffService workBuddyHandoffService) {
        return new WorkBuddyConnector(
                new ExternalAgentInvoker(WorkBuddyConnector.CONNECTOR_ID, workBuddyResilientAgent),
                workBuddyHandoffService,
                Clock.systemUTC());
    }
}
