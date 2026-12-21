package io.throughline.persistence.workflow;

import java.time.Instant;

/**
 * 与状态迁移同事务提交的异步任务请求。
 *
 * @param aggregateType  聚合类型
 * @param aggregateId    聚合标识
 * @param eventType      事件类型（决定由哪个处理器消费）
 * @param payload        任务载荷（JSON）
 * @param idempotencyKey 幂等键
 * @param now            创建时间
 */
public record OutboxRequest(
        String aggregateType,
        String aggregateId,
        String eventType,
        String payload,
        String idempotencyKey,
        Instant now) {
}