package io.throughline.codex;

import io.throughline.external.CircuitBreaker;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentTransport;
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
 * Codex 连接器装配：传输方式由配置决定，韧性层统一包在外面。
 */
@Configuration
@EnableConfigurationProperties(CodexProperties.class)
@ConditionalOnProperty(prefix = "throughline.codex", name = "enabled", havingValue = "true")
public class CodexConnectorConfiguration {

    @Bean
    public ExternalAgentTransport codexTransport(CodexProperties properties) {
        String transport = properties.transport() == null ? "manual" : properties.transport();
        return switch (transport) {
            case "http" -> new HttpExternalAgentTransport(
                    URI.create(properties.endpoint()), () -> properties.authHeader());
            case "process" -> new ProcessExternalAgentTransport(
                    properties.command(), Path.of(properties.workDir()), properties.environment());
            default -> new ManualOnlyTransport("Codex 未配置稳定接口");
        };
    }

    @Bean
    public ResilientExternalAgent codexResilientAgent(ExternalAgentTransport codexTransport, CodexProperties properties) {
        return new ResilientExternalAgent(
                codexTransport,
                new RetryPolicy(properties.maxAttempts(), Duration.ofMillis(200), 2.0, Duration.ofSeconds(2)),
                new CircuitBreaker(3, Duration.ofSeconds(30)),
                Clock.systemUTC(),
                duration -> Thread.sleep(Math.max(0, duration.toMillis())));
    }

    @Bean
    public CodexConnector codexConnector(ResilientExternalAgent codexResilientAgent) {
        return new CodexConnector(new ExternalAgentInvoker(CodexConnector.CONNECTOR_ID, codexResilientAgent));
    }
}
