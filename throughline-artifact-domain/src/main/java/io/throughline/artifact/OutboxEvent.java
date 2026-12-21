package io.throughline.artifact;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 与数据库事务一起提交的异步任务请求（技术方案 §5.1、§12）。
 *
 * <p>Worker 通过租约领取任务：领取时记录 Worker 与时间，处理完成或失败后更新状态；
 * 租约超时的任务可被其他 Worker 重新领取。
 */
public record OutboxEvent(
        UUID eventId,
        String aggregateType,
        String aggregateId,
        String eventType,
        String payload,
        String idempotencyKey,
        Status status,
        int attempts,
        String claimedBy,
        Instant claimedAt,
        Instant processedAt,
        String lastError,
        Instant createdAt) {

    public enum Status {
        PENDING,
        CLAIMED,
        PROCESSED,
        FAILED
    }

    public OutboxEvent {
        Objects.requireNonNull(eventId, "eventId");
        Texts.requireText(aggregateType, "aggregateType");
        Texts.requireText(aggregateId, "aggregateId");
        Texts.requireText(eventType, "eventType");
        Objects.requireNonNull(payload, "payload");
        Texts.requireText(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(status, "status");
        if (attempts < 0) {
            throw new IllegalArgumentException("尝试次数不能为负数");
        }
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static OutboxEvent pending(
            UUID eventId,
            String aggregateType,
            String aggregateId,
            String eventType,
            String payload,
            String idempotencyKey,
            Instant now) {
        return new OutboxEvent(
                eventId, aggregateType, aggregateId, eventType, payload, idempotencyKey,
                Status.PENDING, 0, null, null, null, null, now);
    }

    /** 领取待处理或失败的任务。 */
    public OutboxEvent claim(String workerId, Instant now) {
        if (status != Status.PENDING && status != Status.FAILED) {
            throw new IllegalStateException("只有待处理或失败的任务可以领取，当前状态：" + status);
        }
        return withClaim(workerId, now);
    }

    /** 租约超时后由其他 Worker 重新领取。 */
    public OutboxEvent reclaimExpired(String workerId, Instant now, Duration leaseDuration) {
        if (!isLeaseExpired(now, leaseDuration)) {
            throw new IllegalStateException("租约未超时，不能重新领取");
        }
        return withClaim(workerId, now);
    }

    public OutboxEvent markProcessed(Instant now) {
        requireStatus(Status.CLAIMED);
        return new OutboxEvent(
                eventId, aggregateType, aggregateId, eventType, payload, idempotencyKey,
                Status.PROCESSED, attempts, claimedBy, claimedAt, Objects.requireNonNull(now, "now"), null, createdAt);
    }

    public OutboxEvent markFailed(String error, Instant now) {
        requireStatus(Status.CLAIMED);
        Texts.requireText(error, "error");
        return new OutboxEvent(
                eventId, aggregateType, aggregateId, eventType, payload, idempotencyKey,
                Status.FAILED, attempts, claimedBy, claimedAt, null, error, createdAt);
    }

    /** 主动释放租约，回到待处理状态。 */
    public OutboxEvent release() {
        requireStatus(Status.CLAIMED);
        return new OutboxEvent(
                eventId, aggregateType, aggregateId, eventType, payload, idempotencyKey,
                Status.PENDING, attempts, null, null, null, lastError, createdAt);
    }

    public boolean isLeaseExpired(Instant now, Duration leaseDuration) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(leaseDuration, "leaseDuration");
        return status == Status.CLAIMED && claimedAt.plus(leaseDuration).isBefore(now);
    }

    private OutboxEvent withClaim(String workerId, Instant now) {
        Texts.requireText(workerId, "workerId");
        Objects.requireNonNull(now, "now");
        return new OutboxEvent(
                eventId, aggregateType, aggregateId, eventType, payload, idempotencyKey,
                Status.CLAIMED, attempts + 1, workerId, now, null, null, createdAt);
    }

    private void requireStatus(Status expected) {
        if (status != expected) {
            throw new IllegalStateException("期望状态 " + expected + "，当前状态：" + status);
        }
    }
}