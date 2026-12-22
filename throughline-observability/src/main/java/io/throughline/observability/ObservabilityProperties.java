package io.throughline.observability;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 生产化横切能力配置（技术方案 §15、§16）。
 */
@ConfigurationProperties(prefix = "throughline.observability")
public record ObservabilityProperties(boolean enabled, Trace trace, RateLimit rateLimit) {

    public ObservabilityProperties {
        trace = trace == null ? new Trace(true) : trace;
        rateLimit = rateLimit == null ? new RateLimit(true, 300, 60) : rateLimit;
    }

    /**
     * 链路追踪。
     *
     * @param enabled 是否启用 traceId 生成、响应头与 MDC
     */
    public record Trace(boolean enabled) {
    }

    /**
     * HTTP API 限流。
     *
     * @param enabled            是否启用
     * @param requestsPerMinute  每个操作人/来源 IP 在窗口内的请求上限
     * @param windowSeconds      限流窗口秒数
     */
    public record RateLimit(boolean enabled, int requestsPerMinute, int windowSeconds) {

        public RateLimit {
            if (requestsPerMinute < 1 || requestsPerMinute > 1_000_000) {
                throw new IllegalArgumentException("requestsPerMinute 必须在 1 到 1000000 之间");
            }
            if (windowSeconds < 1 || windowSeconds > 3600) {
                throw new IllegalArgumentException("windowSeconds 必须在 1 到 3600 之间");
            }
        }
    }
}
