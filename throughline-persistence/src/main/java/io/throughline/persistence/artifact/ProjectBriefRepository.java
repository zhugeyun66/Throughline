package io.throughline.persistence.artifact;

import io.throughline.application.context.ProjectBrief;
import io.throughline.persistence.support.SqlTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目原始需求存储：需求澄清的起点。
 */
@Repository
public class ProjectBriefRepository {

    private final JdbcClient jdbcClient;

    public ProjectBriefRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public void save(String projectId, ProjectBrief brief) {
        jdbcClient.sql("""
                        INSERT INTO throughline.project_brief (project_id, raw_requirement, created_at)
                        VALUES (:projectId, :rawRequirement, :createdAt)
                        ON CONFLICT (project_id) DO UPDATE SET raw_requirement = EXCLUDED.raw_requirement
                        """)
                .param("projectId", projectId)
                .param("rawRequirement", brief.rawRequirement())
                .param("createdAt", SqlTime.of(brief.createdAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<ProjectBrief> find(String projectId) {
        return jdbcClient.sql("""
                        SELECT raw_requirement, created_at
                        FROM throughline.project_brief
                        WHERE project_id = :projectId
                        """)
                .param("projectId", projectId)
                .query((rs, rowNum) -> new ProjectBrief(
                        projectId,
                        rs.getString("raw_requirement"),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }
}
