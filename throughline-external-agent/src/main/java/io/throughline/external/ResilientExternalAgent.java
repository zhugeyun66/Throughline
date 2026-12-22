package io.throughline.external;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * 韧性层：幂等键透传、有限重试与退避、熔断、超时与取消（技术方案 §11.1）。
 *
 * <p>本层不做契约校验，也不写任何业务状态；它只保证一次外部调用一定落到明确终态，
 * 不留“运行中”伪状态。
 */
public final class ResilientExternalAgent {

    /** 退避等待器，测试可替换。 */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final ExternalAgentTransport transport;
    private final RetryPolicy retryPolicy;
    private final CircuitBreaker circuitBreaker;
    private final Clock clock;
    private final Sleeper sleeper;

    public ResilientExternalAgent(ExternalAgentTransport transport) {
        this(transport, RetryPolicy.defaults(), new CircuitBreaker(3, Duration.ofSeconds(30)),
                Clock.systemUTC(), duration -> Thread.sleep(Math.max(0, duration.toMillis())));
    }

    public ResilientExternalAgent(
            ExternalAgentTransport transport,
            RetryPolicy retryPolicy,
            CircuitBreaker circuitBreaker,
            Clock clock,
            Sleeper sleeper) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.retryPolicy = Objects.requireNonNull(retryPolicy, "retryPolicy");
        this.circuitBreaker = Objects.requireNonNull(circuitBreaker, "circuitBreaker");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    /** 执行一次调用，返回明确终态的结果。 */
    public ExternalAgentOutcome call(ExternalAgentRequest request) {
        Objects.requireNonNull(request, "request");
        long startedAt = System.nanoTime();
        if (!circuitBreaker.allowRequest(clock.instant())) {
            return new ExternalAgentOutcome(
                    ExternalAgentOutcome.Status.CIRCUIT_OPEN, null, 0,
                    "EXTERNAL_AGENT_CIRCUIT_OPEN", "熔断器打开，暂不发起外部调用", elapsed(startedAt));
        }

        ExternalAgentException lastFailure = null;
        for (int attempt = 1; attempt <= retryPolicy.maxAttempts(); attempt++) {
            try {
                ExternalAgentResponse response = transport.call(request);
                circuitBreaker.recordSuccess();
                return new ExternalAgentOutcome(
                        ExternalAgentOutcome.Status.SUCCEEDED, response, attempt, null, null, elapsed(startedAt));
            } catch (ExternalAgentException e) {
                lastFailure = e;
                circuitBreaker.recordFailure(clock.instant());
                if (e.kind() == ExternalAgentException.Kind.CANCELLED) {
                    return failure(ExternalAgentOutcome.Status.CANCELLED, attempt, e, startedAt);
                }
                if (!e.isRetryable()) {
                    return failure(mapUnrecoverable(e.kind()), attempt, e, startedAt);
                }
                if (attempt == retryPolicy.maxAttempts()) {
                    return failure(mapExhausted(e.kind()), attempt, e, startedAt);
                }
                try {
                    sleeper.sleep(retryPolicy.backoffAfter(attempt));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return failure(ExternalAgentOutcome.Status.CANCELLED, attempt,
                            new ExternalAgentException(ExternalAgentException.Kind.CANCELLED, "等待退避时被取消"),
                            startedAt);
                }
            } catch (RuntimeException e) {
                lastFailure = new ExternalAgentException(
                        ExternalAgentException.Kind.UNRECOVERABLE, "外部调用出现未预期错误：" + e.getMessage(), e);
                circuitBreaker.recordFailure(clock.instant());
                return failure(ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE, attempt, lastFailure, startedAt);
            }
        }
        return failure(ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE, retryPolicy.maxAttempts(),
                lastFailure == null
                        ? new ExternalAgentException(ExternalAgentException.Kind.UNRECOVERABLE, "未知失败")
                        : lastFailure,
                startedAt);
    }

    private static ExternalAgentOutcome.Status mapUnrecoverable(ExternalAgentException.Kind kind) {
        return switch (kind) {
            case MANUAL_REQUIRED -> ExternalAgentOutcome.Status.MANUAL_REQUIRED;
            case TIMEOUT -> ExternalAgentOutcome.Status.TIMED_OUT;
            case AUTH, UNRECOVERABLE -> ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE;
            default -> ExternalAgentOutcome.Status.FAILED_UNRECOVERABLE;
        };
    }

    private static ExternalAgentOutcome.Status mapExhausted(ExternalAgentException.Kind kind) {
        return kind == ExternalAgentException.Kind.TIMEOUT
                ? ExternalAgentOutcome.Status.TIMED_OUT
                : ExternalAgentOutcome.Status.FAILED_RETRYABLE;
    }

    private static ExternalAgentOutcome failure(
            ExternalAgentOutcome.Status status, int attempts, ExternalAgentException e, long startedAt) {
        return new ExternalAgentOutcome(
                status, null, attempts, status.name(), e.getMessage(), elapsed(startedAt));
    }

    private static Duration elapsed(long startedAtNanos) {
        return Duration.ofNanos(Math.max(0, System.nanoTime() - startedAtNanos));
    }
}
