package io.throughline.springai.tools;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 滑动窗口限流：每个「操作人 + 工具」在窗口内最多调用 {@code limitPerWindow} 次。
 */
public final class SlidingWindowToolRateLimiter implements ToolRateLimiter {

    private final int limitPerWindow;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> calls = new HashMap<>();

    public SlidingWindowToolRateLimiter(int limitPerWindow, Duration window, Clock clock) {
        if (limitPerWindow < 1) {
            throw new IllegalArgumentException("limitPerWindow 必须为正数");
        }
        this.limitPerWindow = limitPerWindow;
        this.window = Objects.requireNonNull(window, "window");
        if (window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("window 必须为正数");
        }
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public synchronized boolean tryAcquire(String actorId, String toolName) {
        Instant now = clock.instant();
        Deque<Instant> timestamps = calls.computeIfAbsent(actorId + "\u0000" + toolName, key -> new ArrayDeque<>());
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
