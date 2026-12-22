package io.throughline.external;

import java.time.Duration;
import java.util.Objects;

/**
 * 重试策略：有限重试 + 指数退避（技术方案 §11.1）。
 *
 * @param maxAttempts   最大尝试次数（含首次）
 * @param initialBackoff 首次退避
 * @param multiplier    退避倍数
 * @param maxBackoff    退避上限
 */
public record RetryPolicy(int maxAttempts, Duration initialBackoff, double multiplier, Duration maxBackoff) {

    public RetryPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts 必须 >= 1");
        }
        Objects.requireNonNull(initialBackoff, "initialBackoff");
        Objects.requireNonNull(maxBackoff, "maxBackoff");
        if (multiplier < 1.0) {
            throw new IllegalArgumentException("multiplier 必须 >= 1");
        }
    }

    /** 默认策略：最多 3 次尝试，退避 200ms 起，上限 2s。 */
    public static RetryPolicy defaults() {
        return new RetryPolicy(3, Duration.ofMillis(200), 2.0, Duration.ofSeconds(2));
    }

    /** 第 attempt 次失败后的退避时长。 */
    public Duration backoffAfter(int attempt) {
        double millis = initialBackoff.toMillis() * Math.pow(multiplier, Math.max(0, attempt - 1));
        long capped = (long) Math.min(millis, maxBackoff.toMillis());
        return Duration.ofMillis(Math.max(0, capped));
    }
}
