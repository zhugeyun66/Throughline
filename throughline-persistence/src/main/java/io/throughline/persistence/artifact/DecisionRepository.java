package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.Decision;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import io.throughline.workflow.ActorRole;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户决策存储（技术方案 §5.1、§15）。
 */
@Repository
public class DecisionRepository {

    private static final TypeReference<Set<String>> ID_SET = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public DecisionRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, Decision decision) {
        jdbcClient.sql("""
                        INSERT INTO throughline.decision
                            (project_id, decision_id, type, summary, rationale, related_requirement_ids,
                             related_consultation_id, status, decided_by, decided_by_role, created_at, decided_at)
                        VALUES (:projectId, :decisionId, :type, :summary, :rationale, CAST(:related AS jsonb),
                                :relatedConsultationId, :status, :decidedBy, :decidedByRole, :createdAt, :decidedAt)
                        ON CONFLICT (project_id, decision_id) DO UPDATE
                            SET status = EXCLUDED.status,
                                decided_by = EXCLUDED.decided_by,
                                decided_by_role = EXCLUDED.decided_by_role,
                                decided_at = EXCLUDED.decided_at
                        """)
                .param("projectId", projectId)
                .param("decisionId", decision.decisionId())
                .param("type", decision.type().name())
                .param("summary", decision.summary())
                .param("rationale", decision.rationale())
                .param("related", jsonCodec.toJson(decision.relatedRequirementIds()))
                .param("relatedConsultationId", decision.relatedConsultationId())
                .param("status", decision.status().name())
                .param("decidedBy", decision.decidedBy())
                .param("decidedByRole", decision.decidedByRole() == null ? null : decision.decidedByRole().name())
                .param("createdAt", SqlTime.of(decision.createdAt()))
                .param("decidedAt", SqlTime.of(decision.decidedAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<Decision> find(String projectId, String decisionId) {
        return jdbcClient.sql("""
                        SELECT decision_id, type, summary, rationale, related_requirement_ids, related_consultation_id,
                               status, decided_by, decided_by_role, created_at, decided_at
                        FROM throughline.decision
                        WHERE project_id = :projectId AND decision_id = :decisionId
                        """)
                .param("projectId", projectId)
                .param("decisionId", decisionId)
                .query(this::map)
                .optional();
    }

    @Transactional(readOnly = true)
    public List<Decision> findPending(String projectId) {
        return jdbcClient.sql("""
                        SELECT decision_id, type, summary, rationale, related_requirement_ids, related_consultation_id,
                               status, decided_by, decided_by_role, created_at, decided_at
                        FROM throughline.decision
                        WHERE project_id = :projectId AND status = 'PENDING'
                        ORDER BY created_at, decision_id
                        """)
                .param("projectId", projectId)
                .query(this::map)
                .list();
    }

    /** 全部决策：验收条件判定需要已批准的未决事项接受记录。 */
    @Transactional(readOnly = true)
    public List<Decision> findAll(String projectId) {
        return jdbcClient.sql("""
                        SELECT decision_id, type, summary, rationale, related_requirement_ids, related_consultation_id,
                               status, decided_by, decided_by_role, created_at, decided_at
                        FROM throughline.decision
                        WHERE project_id = :projectId
                        ORDER BY created_at, decision_id
                        """)
                .param("projectId", projectId)
                .query(this::map)
                .list();
    }

    private Decision map(ResultSet rs, int rowNum) throws SQLException {
        String role = rs.getString("decided_by_role");
        Timestamp decidedAt = rs.getTimestamp("decided_at");
        return new Decision(
                rs.getString("decision_id"),
                Decision.Type.valueOf(rs.getString("type")),
                rs.getString("summary"),
                rs.getString("rationale"),
                jsonCodec.fromJson(rs.getString("related_requirement_ids"), ID_SET),
                rs.getString("related_consultation_id"),
                Decision.Status.valueOf(rs.getString("status")),
                rs.getString("decided_by"),
                role == null ? null : ActorRole.valueOf(role),
                rs.getTimestamp("created_at").toInstant(),
                decidedAt == null ? null : decidedAt.toInstant());
    }
}
