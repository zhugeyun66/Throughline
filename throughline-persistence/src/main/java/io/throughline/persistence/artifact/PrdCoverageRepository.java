package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.PrdCoverage;
import io.throughline.persistence.support.JsonCodec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PRD 需求覆盖关系存储：按 PRD 版本保存每条需求对应的章节键（技术方案 §5.3、§7.6）。
 */
@Repository
public class PrdCoverageRepository {

    private static final TypeReference<Set<String>> SECTION_KEYS = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public PrdCoverageRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, PrdCoverage coverage) {
        for (Map.Entry<String, Set<String>> entry : coverage.sectionsByRequirement().entrySet()) {
            jdbcClient.sql("""
                            INSERT INTO throughline.prd_coverage (project_id, prd_version, requirement_id, section_keys)
                            VALUES (:projectId, :prdVersion, :requirementId, CAST(:sectionKeys AS jsonb))
                            ON CONFLICT (project_id, prd_version, requirement_id)
                                DO UPDATE SET section_keys = EXCLUDED.section_keys
                            """)
                    .param("projectId", projectId)
                    .param("prdVersion", coverage.prdVersion().toString())
                    .param("requirementId", entry.getKey())
                    .param("sectionKeys", jsonCodec.toJson(entry.getValue()))
                    .update();
        }
    }

    @Transactional(readOnly = true)
    public Optional<PrdCoverage> find(String projectId, ArtifactVersion prdVersion) {
        List<Map.Entry<String, Set<String>>> rows = jdbcClient.sql("""
                        SELECT requirement_id, section_keys
                        FROM throughline.prd_coverage
                        WHERE project_id = :projectId AND prd_version = :prdVersion
                        ORDER BY requirement_id
                        """)
                .param("projectId", projectId)
                .param("prdVersion", prdVersion.toString())
                .query((rs, rowNum) -> Map.entry(
                        rs.getString("requirement_id"),
                        jsonCodec.fromJson(rs.getString("section_keys"), SECTION_KEYS)))
                .list();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Set<String>> sections = new LinkedHashMap<>();
        rows.forEach(row -> sections.put(row.getKey(), row.getValue()));
        return Optional.of(new PrdCoverage(prdVersion, sections));
    }
}
