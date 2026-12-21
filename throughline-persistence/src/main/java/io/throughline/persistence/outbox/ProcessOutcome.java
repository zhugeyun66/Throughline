package io.throughline.persistence.outbox;

import io.throughline.artifact.OutboxEvent;
import java.util.UUID;

/**
 * 一次任务处理结果。
 *
 * @param eventId  任务标识
 * @param success  是否处理成功
 * @param attempts 已尝试次数
 * @param error    失败原因
 */
public record ProcessOutcome(UUID eventId, boolean success, int attempts, String error) {

    public static ProcessOutcome success(OutboxEvent event) {
        return new ProcessOutcome(event.eventId(), true, event.attempts(), null);
    }

    public static ProcessOutcome failure(OutboxEvent event, String error) {
        return new ProcessOutcome(event.eventId(), false, event.attempts(), error);
    }
}