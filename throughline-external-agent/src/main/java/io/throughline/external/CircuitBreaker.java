package io.throughline.external;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 熔断器：连续失败达到阈值后打开，冷却期内直接拒绝调用（技术方案 §11.1）。
 *
 * <p>冷却期结束后放行一次试探调用；成功即闭合，失败重新打开。
 */
public final class CircuitBreaker {

    /** 熔断状态。 */
    public enum State {
        /** 正常放行。 */
        CLOSED,
        /** 熔断中，拒绝调用。 */
        OPEN,
        /** 冷却期结束，允许一次试探。 */
        HALF_OPEN
    }

    private final int failureThreshold;
    private final Duration coolDown;

    private int consecutiveFailures;
    private Instant openedAt;

    public CircuitBreaker(int failureThreshold, Duration coolDown) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold 必须 >= 1");
        }
        Objects.requireNonNull(coolDown, "coolDown");
        if (coolDown.isNegative()) {
            throw new IllegalArgumentException("coolDown 不能为负数");
        }
        this.failureThreshold = failureThreshold;
        this.coolDown = coolDown;
    }

    /** 是否允许发起调用。 */
    public synchronized boolean allowRequest(Instant now) {
        if (openedAt == null) {
            return true;
        }
        return !now.isBefore(openedAt.plus(coolDown));
    }

    /** 记录一次成功：闭合熔断器。 */
    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openedAt = null;
    }

    /** 记录一次失败：达到阈值后打开熔断器。 */
    public synchronized void recordFailure(Instant now) {
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            openedAt = now;
        }
    }

    /** 当前状态。 */
    public synchronized State state(Instant now) {
        if (openedAt == null) {
            return State.CLOSED;
        }
        return now.isBefore(openedAt.plus(coolDown)) ? State.OPEN : State.HALF_OPEN;
    }
}
