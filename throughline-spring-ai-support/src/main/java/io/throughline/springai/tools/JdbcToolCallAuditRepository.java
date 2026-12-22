package io.throughline.springai.tools;

import java.sql.Timestamp;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 工具调用审计 JDBC 存储（表结构见 Flyway V5：{@code throughline.tool_call_audit}）。
 */
public final class JdbcToolCallAuditRepository implements ToolCallAuditRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcToolCallAuditRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate");
    }

    @Override
    public void record(ToolCallAudit audit) {
        Objects.requireNonNull(audit, "audit");
        jdbcTemplate.update("""
                        INSERT INTO throughline.tool_call_audit
                            (actor_id, actor_role, project_id, tool_name, arguments_digest, outcome, error_code,
                             latency_ms, called_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                audit.actorId(),
                audit.actorRole().name(),
                audit.projectId(),
                audit.toolName(),
                audit.argumentsDigest(),
                audit.outcome(),
                audit.errorCode(),
                audit.latencyMs(),
                Timestamp.from(audit.calledAt()));
    }
}
