package io.throughline.persistence.workflow;

import io.throughline.persistence.support.SqlTime;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowEventType;
import io.throughline.workflow.WorkflowState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作流事件存储：只追加，按 {@code workflow_id + sequence} 唯一。
 *
 * <p>页面断线后按事件序号补取（技术方案 §14.2）。
 */
@Repository
public class WorkflowEventStore {

    private final JdbcClient jdbcClient;

    public WorkflowEventStore(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public void appendAll(List<WorkflowEvent> events) {
        for (WorkflowEvent event : events) {
            jdbcClient.sql("""
                            INSERT INTO throughline.workflow_event
                                (workflow_id, sequence, event_type, from_state, to_state, command, actor,
                                 idempotency_key, reason, manual_override_code, version_after, occurred_at)
                            VALUES (:workflowId, :sequence, :eventType, :fromState, :toState, :command, :actor,
                                    :idempotencyKey, :reason, :manualOverrideCode, :versionAfter, :occurredAt)
                            """)
                    .param("workflowId", event.workflowId())
                    .param("sequence", event.sequence())
                    .param("eventType", event.type().name())
                    .param("fromState", event.fromState() == null ? null : event.fromState().name())
                    .param("toState", event.toState().name())
                    .param("command", event.command() == null ? null : event.command().name())
                    .param("actor", event.actor().name())
                    .param("idempotencyKey", event.idempotencyKey())
                    .param("reason", event.reason())
                    .param("manualOverrideCode", event.manualOverrideCode())
                    .param("versionAfter", event.versionAfter())
                    .param("occurredAt", SqlTime.of(event.occurredAt()))
                    .update();
        }
    }

    /** 补取指定序号之后的事件，按序号升序。 */
    @Transactional(readOnly = true)
    public List<WorkflowEvent> findAfter(UUID workflowId, long afterSequence) {
        return jdbcClient.sql("""
                        SELECT workflow_id, sequence, event_type, from_state, to_state, command, actor,
                               idempotency_key, reason, manual_override_code, version_after, occurred_at
                        FROM throughline.workflow_event
                        WHERE workflow_id = :workflowId AND sequence > :afterSequence
                        ORDER BY sequence
                        """)
                .param("workflowId", workflowId)
                .param("afterSequence", afterSequence)
                .query(this::mapEvent)
                .list();
    }

    @Transactional(readOnly = true)
    public long latestSequence(UUID workflowId) {
        return jdbcClient.sql("SELECT COALESCE(MAX(sequence), 0) FROM throughline.workflow_event WHERE workflow_id = :workflowId")
                .param("workflowId", workflowId)
                .query(Long.class)
                .single();
    }

    private WorkflowEvent mapEvent(ResultSet rs, int rowNum) throws SQLException {
        String fromState = rs.getString("from_state");
        String command = rs.getString("command");
        return new WorkflowEvent(
                rs.getLong("sequence"),
                rs.getObject("workflow_id", UUID.class),
                WorkflowEventType.valueOf(rs.getString("event_type")),
                fromState == null ? null : WorkflowState.valueOf(fromState),
                WorkflowState.valueOf(rs.getString("to_state")),
                command == null ? null : WorkflowCommandType.valueOf(command),
                ActorRole.valueOf(rs.getString("actor")),
                rs.getString("idempotency_key"),
                rs.getString("reason"),
                rs.getString("manual_override_code"),
                rs.getLong("version_after"),
                rs.getTimestamp("occurred_at").toInstant());
    }
}