package io.throughline.persistence.artifact;

import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ContentHash;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求基线与条目存储：基线状态可变（候选 → 冻结 → 取代），条目按版本只追加（技术方案 §5.1、§7.2）。
 */
@Repository
public class RequirementBaselineRepository {

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public RequirementBaselineRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, RequirementBaseline baseline) {
        jdbcClient.sql("""
                        INSERT INTO throughline.requirement_baseline (project_id, version, status, sha256, created_at)
                        VALUES (:projectId, :version, :status, :sha256, :createdAt)
                        ON CONFLICT (project_id, version) DO UPDATE SET status = EXCLUDED.status
                        """)
                .param("projectId", projectId)
                .param("version", baseline.version().toString())
                .param("status", baseline.status().name())
                .param("sha256", baseline.sha256().hex())
                .param("createdAt", SqlTime.of(baseline.createdAt()))
                .update();

        for (RequirementItem item : baseline.items()) {
            jdbcClient.sql("""
                            INSERT INTO throughline.requirement_item
                                (project_id, baseline_version, item_id, kind, source, statement, acceptance,
                                 open_question, blocks_freeze)
                            VALUES (:projectId, :baselineVersion, :itemId, :kind, :source, :statement,
                                    CAST(:acceptance AS jsonb), :openQuestion, :blocksFreeze)
                            ON CONFLICT (project_id, baseline_version, item_id) DO NOTHING
                            """)
                    .param("projectId", projectId)
                    .param("baselineVersion", baseline.version().toString())
                    .param("itemId", item.itemId())
                    .param("kind", item.kind().name())
                    .param("source", item.source().name())
                    .param("statement", item.statement())
                    .param("acceptance", item.acceptance() == null ? null : jsonCodec.toJson(item.acceptance()))
                    .param("openQuestion", item.openQuestion())
                    .param("blocksFreeze", item.blocksFreeze())
                    .update();
        }
    }

    @Transactional(readOnly = true)
    public Optional<RequirementBaseline> find(String projectId, ArtifactVersion version) {
        Optional<BaselineHeader> header = jdbcClient.sql("""
                        SELECT status, sha256, created_at
                        FROM throughline.requirement_baseline
                        WHERE project_id = :projectId AND version = :version
                        """)
                .param("projectId", projectId)
                .param("version", version.toString())
                .query((rs, rowNum) -> new BaselineHeader(
                        RequirementBaseline.Status.valueOf(rs.getString("status")),
                        new ContentHash(rs.getString("sha256").trim()),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
        return header.map(value -> new RequirementBaseline(
                version, value.status(), findItems(projectId, version), value.sha256(), value.createdAt()));
    }

    @Transactional(readOnly = true)
    public List<RequirementItem> findItems(String projectId, ArtifactVersion version) {
        return jdbcClient.sql("""
                        SELECT item_id, kind, source, statement, acceptance, open_question, blocks_freeze
                        FROM throughline.requirement_item
                        WHERE project_id = :projectId AND baseline_version = :version
                        ORDER BY item_id
                        """)
                .param("projectId", projectId)
                .param("version", version.toString())
                .query((rs, rowNum) -> {
                    String acceptanceJson = rs.getString("acceptance");
                    RequirementItem.AcceptanceCriterion acceptance = acceptanceJson == null
                            ? null
                            : jsonCodec.fromJson(acceptanceJson, RequirementItem.AcceptanceCriterion.class);
                    return new RequirementItem(
                            rs.getString("item_id"),
                            RequirementItem.Kind.valueOf(rs.getString("kind")),
                            rs.getString("statement"),
                            RequirementItem.Source.valueOf(rs.getString("source")),
                            acceptance,
                            rs.getBoolean("open_question"),
                            rs.getBoolean("blocks_freeze"));
                })
                .list();
    }

    @Transactional(readOnly = true)
    public List<ArtifactVersion> findVersions(String projectId) {
        return jdbcClient.sql("""
                        SELECT version FROM throughline.requirement_baseline
                        WHERE project_id = :projectId ORDER BY created_at, version
                        """)
                .param("projectId", projectId)
                .query(String.class)
                .list()
                .stream()
                .map(ArtifactVersion::parse)
                .toList();
    }

    private record BaselineHeader(RequirementBaseline.Status status, ContentHash sha256, Instant createdAt) {
    }
}