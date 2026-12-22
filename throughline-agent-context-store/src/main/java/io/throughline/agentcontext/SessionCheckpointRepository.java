package io.throughline.agentcontext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 检查点存储：只追加，幂等键唯一。
 */
@Repository
public class SessionCheckpointRepository {

    private final JdbcClient jdbcClient;

    public SessionCheckpointRepository(@Qualifier("agentContextJdbcClient") JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public boolean insertIfAbsent(SessionCheckpoint checkpoint) {
        int inserted = jdbcClient.sql("""
                        INSERT INTO agentscope_runtime.agent_checkpoint
                            (session_id, checkpoint_sequence, safe_sequence, summary_version, artifact_versions,
                             idempotency_key, created_at)
                        VALUES (:sessionId, :checkpointSequence, :safeSequence, :summaryVersion,
                                CAST(:artifactVersions AS jsonb), :idempotencyKey, :createdAt)
                        ON CONFLICT (session_id, idempotency_key) DO NOTHING
                        """)
                .param("sessionId", checkpoint.sessionId())
                .param("checkpointSequence", checkpoint.checkpointSequence())
                .param("safeSequence", checkpoint.safeSequence())
                .param("summaryVersion", checkpoint.summaryVersion())
                .param("artifactVersions", ContextJson.toJson(checkpoint.artifactVersions()))
                .param("idempotencyKey", checkpoint.idempotencyKey())
                .param("createdAt", ContextTimes.of(checkpoint.createdAt()))
                .update();
        return inserted == 1;
    }

    @Transactional(readOnly = true)
    public Optional<SessionCheckpoint> findByIdempotencyKey(String sessionId, String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_checkpoint
                        WHERE session_id = :sessionId AND idempotency_key = :idempotencyKey
                        """)
                .param("sessionId", sessionId)
                .param("idempotencyKey", idempotencyKey)
                .query(this::map)
                .optional();
    }

    @Transactional(readOnly = true)
    public Optional<SessionCheckpoint> findLatest(String sessionId) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_checkpoint
                        WHERE session_id = :sessionId
                        ORDER BY checkpoint_sequence DESC
                        LIMIT 1
                        """)
                .param("sessionId", sessionId)
                .query(this::map)
                .optional();
    }

    private SessionCheckpoint map(ResultSet rs, int rowNum) throws SQLException {
        return new SessionCheckpoint(
                rs.getString("session_id"),
                rs.getLong("checkpoint_sequence"),
                rs.getLong("safe_sequence"),
                rs.getString("summary_version"),
                ContextJson.toStringMap(rs.getString("artifact_versions")),
                rs.getString("idempotency_key"),
                rs.getTimestamp("created_at").toInstant());
    }
}
