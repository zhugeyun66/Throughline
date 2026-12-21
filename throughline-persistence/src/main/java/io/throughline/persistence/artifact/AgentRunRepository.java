package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.AgentRun;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agent 运行记录存储。一次运行对应一个幂等键（技术方案 §5.1、§11.1）。
 */
@Repository
public class AgentRunRepository {

    private static final TypeReference<Map<String, String>> INPUT_VERSIONS = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public AgentRunRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, AgentRun run) {
        jdbcClient.sql("""
                        INSERT INTO throughline.agent_run
                            (run_id, project_id, role, idempotency_key, input_versions, input_summary, output_summary,
                             status, error_code, error_message, input_tokens, output_tokens, cost, created_at,
                             started_at, finished_at)
                        VALUES (:runId, :projectId, :role, :idempotencyKey, CAST(:inputVersions AS jsonb),
                                :inputSummary, :outputSummary, :status, :errorCode, :errorMessage, :inputTokens,
                                :outputTokens, :cost, :createdAt, :startedAt, :finishedAt)
                        ON CONFLICT (run_id) DO UPDATE
                            SET status = EXCLUDED.status,
                                output_summary = EXCLUDED.output_summary,
                                error_code = EXCLUDED.error_code,
                                error_message = EXCLUDED.error_message,
                                input_tokens = EXCLUDED.input_tokens,
                                output_tokens = EXCLUDED.output_tokens,
                                cost = EXCLUDED.cost,
                                started_at = EXCLUDED.started_at,
                                finished_at = EXCLUDED.finished_at
                        """)
                .param("runId", run.runId())
                .param("projectId", projectId)
                .param("role", run.role().name())
                .param("idempotencyKey", run.idempotencyKey())
                .param("inputVersions", jsonCodec.toJson(run.inputVersions()))
                .param("inputSummary", run.inputSummary())
                .param("outputSummary", run.outputSummary())
                .param("status", run.status().name())
                .param("errorCode", run.errorCode())
                .param("errorMessage", run.errorMessage())
                .param("inputTokens", run.inputTokens())
                .param("outputTokens", run.outputTokens())
                .param("cost", run.cost())
                .param("createdAt", SqlTime.of(run.createdAt()))
                .param("startedAt", SqlTime.of(run.startedAt()))
                .param("finishedAt", SqlTime.of(run.finishedAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<AgentRun> find(UUID runId) {
        return jdbcClient.sql("""
                        SELECT run_id, role, idempotency_key, input_versions, input_summary, output_summary,
                               status, error_code, error_message, input_tokens, output_tokens, cost,
                               created_at, started_at, finished_at
                        FROM throughline.agent_run
                        WHERE run_id = :runId
                        """)
                .param("runId", runId)
                .query(this::map)
                .optional();
    }

    @Transactional(readOnly = true)
    public Optional<AgentRun> findByIdempotencyKey(String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT run_id, role, idempotency_key, input_versions, input_summary, output_summary,
                               status, error_code, error_message, input_tokens, output_tokens, cost,
                               created_at, started_at, finished_at
                        FROM throughline.agent_run
                        WHERE idempotency_key = :idempotencyKey
                        """)
                .param("idempotencyKey", idempotencyKey)
                .query(this::map)
                .optional();
    }

    private AgentRun map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp startedAt = rs.getTimestamp("started_at");
        Timestamp finishedAt = rs.getTimestamp("finished_at");
        return new AgentRun(
                rs.getObject("run_id", UUID.class),
                AgentRun.Role.valueOf(rs.getString("role")),
                rs.getString("idempotency_key"),
                jsonCodec.fromJson(rs.getString("input_versions"), INPUT_VERSIONS),
                rs.getString("input_summary"),
                rs.getString("output_summary"),
                AgentRun.Status.valueOf(rs.getString("status")),
                rs.getString("error_code"),
                rs.getString("error_message"),
                rs.getLong("input_tokens"),
                rs.getLong("output_tokens"),
                rs.getBigDecimal("cost"),
                rs.getTimestamp("created_at").toInstant(),
                startedAt == null ? null : startedAt.toInstant(),
                finishedAt == null ? null : finishedAt.toInstant());
    }
}
