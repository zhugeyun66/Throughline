package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ReviewFinding;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 评审问题存储。问题按 PRD 版本归档；状态与处置结果可更新，其余字段不变（技术方案 §7.6、§7.7）。
 */
@Repository
public class ReviewFindingRepository {

    private static final TypeReference<Set<String>> ID_SET = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public ReviewFindingRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, ArtifactVersion prdVersion, ReviewFinding finding) {
        jdbcClient.sql("""
                        INSERT INTO throughline.review_finding
                            (project_id, prd_version, finding_id, type, severity, status, description, prd_evidence,
                             suggestion, related_requirement_ids, resolution, created_at, updated_at)
                        VALUES (:projectId, :prdVersion, :findingId, :type, :severity, :status, :description,
                                :prdEvidence, :suggestion, CAST(:related AS jsonb), :resolution, :createdAt, :updatedAt)
                        ON CONFLICT (project_id, prd_version, finding_id) DO UPDATE
                            SET status = EXCLUDED.status,
                                resolution = EXCLUDED.resolution,
                                updated_at = EXCLUDED.updated_at
                        """)
                .param("projectId", projectId)
                .param("prdVersion", prdVersion.toString())
                .param("findingId", finding.findingId())
                .param("type", finding.type().name())
                .param("severity", finding.severity().name())
                .param("status", finding.status().name())
                .param("description", finding.description())
                .param("prdEvidence", finding.prdEvidence())
                .param("suggestion", finding.suggestion())
                .param("related", jsonCodec.toJson(finding.relatedRequirementIds()))
                .param("resolution", finding.resolution())
                .param("createdAt", SqlTime.of(finding.createdAt()))
                .param("updatedAt", SqlTime.of(finding.updatedAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public List<ReviewFinding> findByPrdVersion(String projectId, ArtifactVersion prdVersion) {
        return jdbcClient.sql("""
                        SELECT finding_id, type, severity, status, description, prd_evidence, suggestion,
                               related_requirement_ids, resolution, created_at, updated_at
                        FROM throughline.review_finding
                        WHERE project_id = :projectId AND prd_version = :prdVersion
                        ORDER BY created_at, finding_id
                        """)
                .param("projectId", projectId)
                .param("prdVersion", prdVersion.toString())
                .query(this::map)
                .list();
    }

    @Transactional(readOnly = true)
    public Optional<ReviewFinding> find(String projectId, ArtifactVersion prdVersion, String findingId) {
        return jdbcClient.sql("""
                        SELECT finding_id, type, severity, status, description, prd_evidence, suggestion,
                               related_requirement_ids, resolution, created_at, updated_at
                        FROM throughline.review_finding
                        WHERE project_id = :projectId AND prd_version = :prdVersion AND finding_id = :findingId
                        """)
                .param("projectId", projectId)
                .param("prdVersion", prdVersion.toString())
                .param("findingId", findingId)
                .query(this::map)
                .optional();
    }

    private ReviewFinding map(ResultSet rs, int rowNum) throws SQLException {
        return new ReviewFinding(
                rs.getString("finding_id"),
                ReviewFinding.Type.valueOf(rs.getString("type")),
                ReviewFinding.Severity.valueOf(rs.getString("severity")),
                jsonCodec.fromJson(rs.getString("related_requirement_ids"), ID_SET),
                rs.getString("prd_evidence"),
                rs.getString("description"),
                rs.getString("suggestion"),
                ReviewFinding.Status.valueOf(rs.getString("status")),
                rs.getString("resolution"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
