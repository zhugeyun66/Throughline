package io.throughline.agentcontext;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 上下文归档与保留策略（技术方案 §9.4、§15；开发计划 M11）。
 *
 * @param enabled        是否启用定时归档
 * @param retentionDays  已关闭会话的保留天数，超过后归档并脱敏载荷
 * @param batchSize      单次批处理上限
 * @param interval       定时归档间隔（ISO-8601 或毫秒）
 * @param initialDelay   首次执行延迟（避免启动时立即扫描）
 */
@ConfigurationProperties(prefix = "throughline.agent-context.retention")
public record AgentContextRetentionProperties(
        boolean enabled, Integer retentionDays, Integer batchSize, String interval, String initialDelay) {

    public AgentContextRetentionProperties {
        retentionDays = retentionDays == null ? 30 : retentionDays;
        batchSize = batchSize == null ? 100 : batchSize;
        if (retentionDays < 1 || retentionDays > 3650) {
            throw new IllegalArgumentException("retentionDays 必须在 1 到 3650 之间");
        }
        if (batchSize < 1 || batchSize > 10000) {
            throw new IllegalArgumentException("batchSize 必须在 1 到 10000 之间");
        }
        interval = interval == null || interval.isBlank() ? "PT1H" : interval;
        initialDelay = initialDelay == null || initialDelay.isBlank() ? "PT1H" : initialDelay;
    }
}
