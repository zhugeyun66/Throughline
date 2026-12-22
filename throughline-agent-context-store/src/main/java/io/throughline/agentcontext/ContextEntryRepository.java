package io.throughline.agentcontext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 有序上下文条目存储：只追加，幂等键唯一。
 */
@Repository
public class ContextEntryRepository {

    /** 归档后载荷的占位内容。 */
    static final String REDACTED_PAYLOAD = "{\"archived\":true}";

    private final JdbcClient jdbcClient;

    public ContextEntryRepository(@Qualifier("agentContextJdbcClient") JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public void insert(ContextEntry entry) {
        jdbcClient.sql("""
                        INSERT INTO agentscope_runtime.agent_context_entry
                            (session_id, sequence, entry_type, payload, content_hash, idempotency_key, status,
                             artifact_version, created_at)
                        VALUES (:sessionId, :sequence, :entryType, :payload, :contentHash,
                                :idempotencyKey, :status, :artifactVersion, :createdAt)
                        """)
                .param("sessionId", entry.sessionId())
                .param("sequence", entry.sequence())
                .param("entryType", entry.type().name())
                .param("payload", entry.payload())
                .param("contentHash", entry.contentHash())
                .param("idempotencyKey", entry.idempotencyKey())
                .param("status", entry.status().name())
                .param("artifactVersion", entry.artifactVersion())
                .param("createdAt", ContextTimes.of(entry.createdAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<ContextEntry> findByIdempotencyKey(String sessionId, String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_context_entry
                        WHERE session_id = :sessionId AND idempotency_key = :idempotencyKey
                        """)
                .param("sessionId", sessionId)
                .param("idempotencyKey", idempotencyKey)
                .query(this::map)
                .optional();
    }

    /** 指定序号及之前的全部条目，按序号升序。 */
    @Transactional(readOnly = true)
    public List<ContextEntry> findUpTo(String sessionId, long upToSequence) {
        return jdbcClient.sql("""
                        SELECT * FROM agentscope_runtime.agent_context_entry
                        WHERE session_id = :sessionId AND sequence <= :upToSequence
                        ORDER BY sequence
                        """)
                .param("sessionId", sessionId)
                .param("upToSequence", upToSequence)
                .query(this::map)
                .list();
    }

    /** 把指定序号及之前的 ACTIVE 条目标记为已与正式产物绑定。 */
    @Transactional
    public int markCommitted(String sessionId, long upToSequence, String artifactVersion) {
        return jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_context_entry
                        SET status = 'COMMITTED', artifact_version = :artifactVersion
                        WHERE session_id = :sessionId AND sequence <= :upToSequence AND status = 'ACTIVE'
                        """)
                .param("artifactVersion", artifactVersion)
                .param("sessionId", sessionId)
                .param("upToSequence", upToSequence)
                .update();
    }

    /** 把安全检查点之后的 ACTIVE 条目标记为孤立作废。 */
    @Transactional
    public int markOrphanedAfter(String sessionId, long safeSequence) {
        return jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_context_entry
                        SET status = 'ORPHANED'
                        WHERE session_id = :sessionId AND sequence > :safeSequence AND status = 'ACTIVE'
                        """)
                .param("sessionId", sessionId)
                .param("safeSequence", safeSequence)
                .update();
    }

    /** 归档时清理敏感内容：载荷替换为占位摘要，保留序号、类型、哈希与时间等审计信息。 */
    @Transactional
    public int redactPayloads(String sessionId) {
        return jdbcClient.sql("""
                        UPDATE agentscope_runtime.agent_context_entry
                        SET payload = :payload, content_hash = :contentHash
                        WHERE session_id = :sessionId
                        """)
                .param("payload", REDACTED_PAYLOAD)
                .param("contentHash", io.throughline.artifact.ContentHash.of(REDACTED_PAYLOAD).hex())
                .param("sessionId", sessionId)
                .update();
    }

    private ContextEntry map(ResultSet rs, int rowNum) throws SQLException {
        return new ContextEntry(
                rs.getString("session_id"),
                rs.getLong("sequence"),
                EntryType.valueOf(rs.getString("entry_type")),
                rs.getString("payload"),
                rs.getString("content_hash").trim(),
                rs.getString("idempotency_key"),
                EntryStatus.valueOf(rs.getString("status")),
                rs.getString("artifact_version"),
                rs.getTimestamp("created_at").toInstant());
    }
}
