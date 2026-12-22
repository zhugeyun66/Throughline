package io.throughline.external;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.artifact.AgentRun;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * 韧性层：有限重试与退避、熔断、明确终态（技术方案 §11.1、§11.2）。
 */
class ResilientExternalAgentTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final List<Duration> sleeps = new ArrayList<>();

    private ResilientExternalAgent agent(ExternalAgentTransport transport, int maxAttempts, CircuitBreaker breaker) {
        return new ResilientExternalAgent(
                transport,
                new RetryPolicy(maxAttempts, Duration.ofMillis(100), 2.0, Duration.ofSeconds(1)),
                breaker,
                CLOCK,
                sleeps::add);
    }

    private static ExternalAgentRequest request() {
        return new ExternalAgentRequest(
                "codex", "project-1", UUID.randomUUID(), AgentRun.Role.PRD_AUTHOR, "task-1", "key-1",
                Duration.ofSeconds(5), "{}", java.util.Map.of());
    }

    @Test
    void retriesRetryableFailuresThenSucceeds() {
        AtomicInteger calls = new AtomicInteger();
        ExternalAgentTransport transport = request -> {
            if (calls.incrementAndGet() < 3) {
                throw new ExternalAgentException(ExternalAgentException.Kind.TRANSPORT, "抖动");
            }
            return ExternalAgentResponse.of("{\"ok\":true}");
        };

        ExternalAgentOutcome outcome = agent(transport, 3, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.succeeded()).isTrue();
        assertThat(outcome.attempts()).isEqualTo(3);
        assertThat(calls.get()).isEqualTo(3);
        assertThat(sleeps).containsExactly(Duration.ofMillis(100), Duration.ofMillis(200));
    }

    @Test
    void retryExhaustionEndsInRetryableFailure() {
        ExternalAgentTransport transport = request -> {
            throw new ExternalAgentException(ExternalAgentException.Kind.TRANSPORT, "持续失败");
        };

        ExternalAgentOutcome outcome = agent(transport, 2, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.FAILED_RETRYABLE);
        assertThat(outcome.attempts()).isEqualTo(2);
        assertThat(outcome.agentErrorCode()).isEqualTo("EXTERNAL_AGENT_RETRY_EXHAUSTED");
    }

    @Test
    void timeoutExhaustionEndsInTimedOut() {
        ExternalAgentTransport transport = request -> {
            throw new ExternalAgentException(ExternalAgentException.Kind.TIMEOUT, "超时");
        };

        ExternalAgentOutcome outcome = agent(transport, 2, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.TIMED_OUT);
        assertThat(outcome.agentErrorCode()).isEqualTo("EXTERNAL_AGENT_TIMEOUT");
    }

    @Test
    void nonRetryableFailuresStopImmediately() {
        AtomicInteger calls = new AtomicInteger();
        ExternalAgentTransport transport = request -> {
            calls.incrementAndGet();
            throw new ExternalAgentException(ExternalAgentException.Kind.AUTH, "鉴权失效");
        };

        ExternalAgentOutcome outcome = agent(transport, 3, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void cancellationIsNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        ExternalAgentTransport transport = request -> {
            calls.incrementAndGet();
            throw new ExternalAgentException(ExternalAgentException.Kind.CANCELLED, "取消");
        };

        ExternalAgentOutcome outcome = agent(transport, 3, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.CANCELLED);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void manualRequiredIsReportedWithoutRetry() {
        ExternalAgentTransport transport = new ManualOnlyTransport("没有稳定接口");

        ExternalAgentOutcome outcome = agent(transport, 3, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.MANUAL_REQUIRED);
        assertThat(outcome.agentErrorCode()).isEqualTo("EXTERNAL_AGENT_MANUAL_REQUIRED");
    }

    @Test
    void circuitOpensAfterConsecutiveFailures() {
        CircuitBreaker breaker = new CircuitBreaker(2, Duration.ofSeconds(30));
        ExternalAgentTransport transport = request -> {
            throw new ExternalAgentException(ExternalAgentException.Kind.TRANSPORT, "失败");
        };
        ResilientExternalAgent agent = agent(transport, 1, breaker);

        agent.call(request());
        agent.call(request());
        ExternalAgentOutcome third = agent.call(request());

        assertThat(third.status()).isEqualTo(ExternalAgentOutcome.Status.CIRCUIT_OPEN);
        assertThat(third.attempts()).isZero();
        assertThat(breaker.state(NOW)).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void unexpectedRuntimeFailureIsUnrecoverable() {
        ExternalAgentTransport transport = request -> {
            throw new IllegalStateException("未预期错误");
        };

        ExternalAgentOutcome outcome = agent(transport, 3, new CircuitBreaker(5, Duration.ofSeconds(30))).call(request());

        assertThat(outcome.status()).isEqualTo(ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE);
    }

    @Test
    void circuitBreakerRecoversAfterCoolDown() {
        CircuitBreaker breaker = new CircuitBreaker(1, Duration.ofSeconds(30));
        breaker.recordFailure(NOW);

        assertThat(breaker.state(NOW)).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(breaker.allowRequest(NOW)).isFalse();
        assertThat(breaker.state(NOW.plusSeconds(31))).isEqualTo(CircuitBreaker.State.HALF_OPEN);
        assertThat(breaker.allowRequest(NOW.plusSeconds(31))).isTrue();

        breaker.recordSuccess();

        assertThat(breaker.state(NOW.plusSeconds(31))).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void retryPolicyBackoffIsCapped() {
        RetryPolicy policy = new RetryPolicy(5, Duration.ofMillis(100), 10.0, Duration.ofMillis(500));

        assertThat(policy.backoffAfter(1)).isEqualTo(Duration.ofMillis(100));
        assertThat(policy.backoffAfter(2)).isEqualTo(Duration.ofMillis(500));
        assertThat(policy.backoffAfter(3)).isEqualTo(Duration.ofMillis(500));
    }
}
