package io.throughline.persistence.audit;

import io.throughline.application.security.AuditEntry;
import io.throughline.persistence.support.SqlTime;
import io.throughline.workflow.ActorRole;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 高权限动作审计存储（技术方案 §15）。
 *
 * <p>同一命令重放不产生重复审计记录：{@code 工作流 + 动作 + 幂等键} 唯一。
 */
@Repository
public class AuditLogRepository {

    private final JdbcClient jdbcClient;

    public AuditLogRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public void append(AuditEntry entry) {
        jdbcClient.sql("""
                        INSERT INTO throughline.audit_log
                            (project_id, workflow_id, action, actor_id, actor_role, resource_version,
                             idempotency_key, occurred_at)
                        VALUES (:projectId, :workflowId, :action, :actorId, :actorRole, :resourceVersion,
                                :idempotencyKey, :occurredAt)
                        ON CONFLICT (workflow_id, action, idempotency_key) DO NOTHING
                        """)
                .param("projectId", entry.projectId())
                .param("workflowId", entry.workflowId())
                .param("action", entry.action())
                .param("actorId", entry.actorId())
                .param("actorRole", entry.actorRole().name())
                .param("resourceVersion", entry.resourceVersion())
                .param("idempotencyKey", entry.idempotencyKey())
                .param("occurredAt", SqlTime.of(entry.occurredAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> findByProject(String projectId) {
        return jdbcClient.sql("""
                        SELECT project_id, workflow_id, action, actor_id, actor_role, resource_version,
                               idempotency_key, occurred_at
                        FROM throughline.audit_log
                        WHERE project_id = :projectId
                        ORDER BY occurred_at, id
                        """)
                .param("projectId", projectId)
                .query((rs, rowNum) -> new AuditEntry(
                        rs.getString("project_id"),
                        rs.getObject("workflow_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("actor_id"),
                        ActorRole.valueOf(rs.getString("actor_role")),
                        rs.getString("resource_version"),
                        rs.getString("idempotency_key"),
                        rs.getTimestamp("occurred_at").toInstant()))
                .list();
    }
}
