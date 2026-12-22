package io.throughline.application.port;

import java.time.Instant;
import java.util.Objects;

/**
 * 与状态迁移同事务提交的异步任务请求（技术方案 §12）。
 *
 * @param aggregateType  聚合类型
 * @param aggregateId    聚合标识
 * @param eventType      事件类型，决定由哪个处理器消费
 * @param payload        任务载荷（JSON）
 * @param idempotencyKey 幂等键
 * @param now            创建时间
 */
public record OutboxTaskRequest(
        String aggregateType,
        String aggregateId,
        String eventType,
        String payload,
        String idempotencyKey,
        Instant now) {

    public OutboxTaskRequest {
        requireText(aggregateType, "aggregateType");
        requireText(aggregateId, "aggregateId");
        requireText(eventType, "eventType");
        Objects.requireNonNull(payload, "payload");
        requireText(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(now, "now");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
