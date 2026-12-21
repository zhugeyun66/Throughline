package io.throughline.persistence.outbox;

import io.throughline.artifact.OutboxEvent;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import io.throughline.persistence.workflow.OutboxRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outbox 存储（技术方案 §12）：与业务事务一起提交，由 Worker 通过租约幂等消费。
 */
@Repository
public class OutboxRepository {

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public OutboxRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void appendAll(List<OutboxRequest> requests) {
        if (requests == null) {
            return;
        }
        for (OutboxRequest request : requests) {
            OutboxEvent event = OutboxEvent.pending(
                    UUID.randomUUID(),
                    request.aggregateType(),
                    request.aggregateId(),
                    request.eventType(),
                    request.payload(),
                    request.idempotencyKey(),
                    request.now());
            jdbcClient.sql("""
                            INSERT INTO throughline.outbox_event
                                (event_id, aggregate_type, aggregate_id, event_type, payload, idempotency_key,
                                 status, attempts, created_at)
                            VALUES (:eventId, :aggregateType, :aggregateId, :eventType, CAST(:payload AS jsonb),
                                    :idempotencyKey, :status, :attempts, :createdAt)
                            """)
                    .param("eventId", event.eventId())
                    .param("aggregateType", event.aggregateType())
                    .param("aggregateId", event.aggregateId())
                    .param("eventType", event.eventType())
                    .param("payload", event.payload())
                    .param("idempotencyKey", event.idempotencyKey())
                    .param("status", event.status().name())
                    .param("attempts", event.attempts())
                    .param("createdAt", SqlTime.of(event.createdAt()))
                    .update();
        }
    }

    /**
     * 领取下一个可处理的任务：待处理、失败，或租约已超时的任务。
     *
     * <p>使用 {@code FOR UPDATE SKIP LOCKED}，多个 Worker 并发领取时不会拿到同一条。
     */
    @Transactional
    public Optional<OutboxEvent> claimNext(String workerId, Instant now, Duration leaseDuration) {
        Instant expiredBefore = now.minus(leaseDuration);
        return jdbcClient.sql("""
                        UPDATE throughline.outbox_event
                        SET status = 'CLAIMED', claimed_by = :workerId, claimed_at = :now, attempts = attempts + 1
                        WHERE event_id = (
                            SELECT event_id FROM throughline.outbox_event
                            WHERE status IN ('PENDING', 'FAILED')
                               OR (status = 'CLAIMED' AND claimed_at < :expiredBefore)
                            ORDER BY created_at
                            LIMIT 1
                            FOR UPDATE SKIP LOCKED
                        )
                        RETURNING event_id, aggregate_type, aggregate_id, event_type, payload, idempotency_key,
                                  status, attempts, claimed_by, claimed_at, processed_at, last_error, created_at
                        """)
                .param("workerId", workerId)
                .param("now", SqlTime.of(now))
                .param("expiredBefore", SqlTime.of(expiredBefore))
                .query(this::mapEvent)
                .optional();
    }

    @Transactional
    public void markProcessed(UUID eventId, Instant now) {
        jdbcClient.sql("""
                        UPDATE throughline.outbox_event
                        SET status = 'PROCESSED', processed_at = :now, last_error = NULL
                        WHERE event_id = :eventId
                        """)
                .param("eventId", eventId)
                .param("now", SqlTime.of(now))
                .update();
    }

    @Transactional
    public void markFailed(UUID eventId, String error) {
        jdbcClient.sql("""
                        UPDATE throughline.outbox_event
                        SET status = 'FAILED', last_error = :error
                        WHERE event_id = :eventId
                        """)
                .param("eventId", eventId)
                .param("error", error)
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<OutboxEvent> findById(UUID eventId) {
        return jdbcClient.sql("""
                        SELECT event_id, aggregate_type, aggregate_id, event_type, payload, idempotency_key,
                               status, attempts, claimed_by, claimed_at, processed_at, last_error, created_at
                        FROM throughline.outbox_event
                        WHERE event_id = :eventId
                        """)
                .param("eventId", eventId)
                .query(this::mapEvent)
                .optional();
    }

    @Transactional(readOnly = true)
    public Optional<OutboxEvent> findByIdempotencyKey(String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT event_id, aggregate_type, aggregate_id, event_type, payload, idempotency_key,
                               status, attempts, claimed_by, claimed_at, processed_at, last_error, created_at
                        FROM throughline.outbox_event
                        WHERE idempotency_key = :idempotencyKey
                        """)
                .param("idempotencyKey", idempotencyKey)
                .query(this::mapEvent)
                .optional();
    }

    private OutboxEvent mapEvent(ResultSet rs, int rowNum) throws SQLException {
        return new OutboxEvent(
                rs.getObject("event_id", UUID.class),
                rs.getString("aggregate_type"),
                rs.getString("aggregate_id"),
                rs.getString("event_type"),
                rs.getString("payload"),
                rs.getString("idempotency_key"),
                OutboxEvent.Status.valueOf(rs.getString("status")),
                rs.getInt("attempts"),
                rs.getString("claimed_by"),
                toInstant(rs, "claimed_at"),
                toInstant(rs, "processed_at"),
                rs.getString("last_error"),
                rs.getTimestamp("created_at").toInstant());
    }

    private Instant toInstant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}