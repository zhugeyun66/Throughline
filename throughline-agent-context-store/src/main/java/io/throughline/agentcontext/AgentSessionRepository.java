package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会话元数据存储。
 */
@Repository
public class AgentSessionRepository {

    private final JdbcClient jdbcClient;

    public AgentSessionRepository(AgentContextJdbcClient holder) {
        this.jdbcClient = holder.client();
    }

    /** 创建会话；已存在时不覆盖并返回 false。 */
    @Transactional
    public boolean insertIfAbsent(AgentSession session) {
        int inserted = jdbcClient.sql("""
                        INSERT INTO agentscope_runtime.agent_session
                            (session_id, tenant_id, project_id, workflow_id, agent_role, purpose, role_spec_version,
                             input_versions, status, external_session_id, connector_type, last_sequence,
                             checkpoint_sequence, version, created_at, updated_at, closed_at, expires_at)
                        VALUES (:sessionId, :tenantId, :projectId, :workflowId, :agentRole, :purpose, :roleSpecVersion,
                                CAST(:inputVersions AS jsonb), :status, :externalSessionId, :connectorType, :lastSequence,
                                :checkpointSequence, :version, :createdAt, :updatedAt, :closedAt, :expiresAt)
                        ON CONFLICT (session_id) DO NOTHING
                        """)
                .param("sessionId", session.sessionId())
                .param("tenantId", session.tenantId())
                .param("projectId", session.projectId())
                .param("workflowId", session.workflowId())
                .param("agentRole", session.role().name())
                .param("purpose", session.purpose())
                .param("roleSpecVersion", session.roleSpecVersion())
                .param("inputVersions", ContextJson.toJson(session.inputVersions()))
                .param("status", session.status().name())
                .param("externalSessionId", session.externalSessionId())
                .param("connectorType", session.connectorType())
                .param("lastSequence", session.lastSequence())
                .param("checkpointSequence", session.checkpointSequence())
                .param("version", session.version())
                .param("createdAt", ContextTimes.of(session.createdAt()))
                .param("updatedAt", ContextTimes.of(session.updatedAt()))
                .param("closedAt", ContextTimes.of(session.closedAt()))
                .param("expiresAt", ContextTimes.of(session.expiresAt()))
                .update();
        return inserted == 1;
    }

    @Transactional(readOnly = true)
    public Optional<AgentSession> findById(String sessionId) {
        return jdbcClient.sql("SELECT * FROM agentscope_runtime.agent_session WHERE session_id = :sessionId")
                .param("sessionId", sessionId)
                .query(this::map)
                .optional();
    }

    @Transactional(readOnly = true)
    public List<AgentSession> findByProject(String projectId) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_session
                        WHERE project_id = :projectId
                        ORDER BY created_at, session_id
                        """)
                .param("projectId", projectId)
                .query(this::map)
                .list();
    }

    /**
     * 追加一条上下文：序号加一并推进乐观锁版本。
     *
     * @return 新序号；版本不匹配时返回空
     */
    @Transactional
    public Optional<Long> nextSequence(String sessionId, String projectId, long expectedVersion, Instant now) {
        return jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_session
                        SET last_sequence = last_sequence + 1, version = version + 1, updated_at = :now
                        WHERE session_id = :sessionId AND project_id = :projectId AND version = :expectedVersion
                        RETURNING last_sequence
                        """)
                .param("now", ContextTimes.of(now))
                .param("sessionId", sessionId)
                .param("projectId", projectId)
                .param("expectedVersion", expectedVersion)
                .query(Long.class)
                .optional();
    }

    /** 查找到期可归档会话：已关闭且超过保留期，或已超过 expires_at；均排除已归档会话。 */
    @Transactional(readOnly = true)
    public List<AgentSession> findArchivable(Instant closedBefore, Instant expiresBefore, int limit) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_session
                        WHERE status <> 'ARCHIVED'
                          AND ((closed_at IS NOT NULL AND closed_at <= :closedBefore)
                               OR (expires_at IS NOT NULL AND expires_at <= :expiresBefore))
                        ORDER BY updated_at, session_id
                        LIMIT :limit
                        """)
                .param("closedBefore", ContextTimes.of(closedBefore))
                .param("expiresBefore", ContextTimes.of(expiresBefore))
                .param("limit", limit)
                .query(this::map)
                .list();
    }

    @Transactional
    public void advanceCheckpoint(String sessionId, String projectId, long checkpointSequence, Instant now) {
        jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_session
                        SET checkpoint_sequence = :checkpointSequence, updated_at = :now
                        WHERE session_id = :sessionId AND project_id = :projectId
                        """)
                .param("checkpointSequence", checkpointSequence)
                .param("now", ContextTimes.of(now))
                .param("sessionId", sessionId)
                .param("projectId", projectId)
                .update();
    }

    @Transactional
    public void updateStatus(String sessionId, String projectId, SessionStatus status, Instant now) {
        jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_session
                        SET status = :status,
                            closed_at = CASE WHEN :status = 'CLOSED' THEN :now ELSE closed_at END,
                            updated_at = :now
                        WHERE session_id = :sessionId AND project_id = :projectId
                        """)
                .param("status", status.name())
                .param("now", ContextTimes.of(now))
                .param("sessionId", sessionId)
                .param("projectId", projectId)
                .update();
    }

    @Transactional
    public void bindExternalSession(
            String sessionId, String projectId, String externalSessionId, String connectorType, Instant now) {
        jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_session
                        SET external_session_id = :externalSessionId, connector_type = :connectorType, updated_at = :now
                        WHERE session_id = :sessionId AND project_id = :projectId
                        """)
                .param("externalSessionId", externalSessionId)
                .param("connectorType", connectorType)
                .param("now", ContextTimes.of(now))
                .param("sessionId", sessionId)
                .param("projectId", projectId)
                .update();
    }

    private AgentSession map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp closedAt = rs.getTimestamp("closed_at");
        Timestamp expiresAt = rs.getTimestamp("expires_at");
        return new AgentSession(
                rs.getString("session_id"),
                rs.getString("tenant_id"),
                rs.getString("project_id"),
                rs.getObject("workflow_id", UUID.class),
                AgentRun.Role.valueOf(rs.getString("agent_role")),
                rs.getString("purpose"),
                rs.getString("role_spec_version"),
                ContextJson.toStringMap(rs.getString("input_versions")),
                SessionStatus.valueOf(rs.getString("status")),
                rs.getString("external_session_id"),
                rs.getString("connector_type"),
                rs.getLong("last_sequence"),
                rs.getLong("checkpoint_sequence"),
                rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                closedAt == null ? null : closedAt.toInstant(),
                expiresAt == null ? null : expiresAt.toInstant());
    }
}
