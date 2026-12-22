package io.throughline.observability;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 通用滑动窗口限流器：按 key 统计窗口内请求次数，超限返回 false。
 */
public final class SlidingWindowRequestLimiter {

    private final int limitPerWindow;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> windows = new HashMap<>();

    public SlidingWindowRequestLimiter(int limitPerWindow, Duration window, Clock clock) {
        if (limitPerWindow < 1) {
            throw new IllegalArgumentException("limitPerWindow 必须为正数");
        }
        if (window == null || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("window 必须为正数");
        }
        this.limitPerWindow = limitPerWindow;
        this.window = window;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** 尝试消耗一次额度；超限返回 false。 */
    public synchronized boolean tryAcquire(String key) {
        Objects.requireNonNull(key, "key");
        Instant now = clock.instant();
        Deque<Instant> timestamps = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        Instant cutoff = now.minus(window);
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.pollFirst();
        }
        if (timestamps.size() >= limitPerWindow) {
            return false;
        }
        timestamps.addLast(now);
        return true;
    }
}
