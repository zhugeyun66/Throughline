package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.Artifact;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ContentHash;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import io.throughline.persistence.workflow.ArtifactWrite;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产物与不可变修订的存储。修订只追加；同一产物同一版本只能存在一条（技术方案 §5.2）。
 */
@Repository
public class ArtifactRepository {

    private static final TypeReference<Map<String, String>> INPUT_VERSIONS = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public ArtifactRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    /** 追加修订；版本重复时抛出 {@link DuplicateArtifactRevisionException}。 */
    @Transactional
    public UUID append(ArtifactWrite write) {
        if (!appendIfAbsent(write)) {
            throw new DuplicateArtifactRevisionException(
                    "产物 " + write.type() + " 版本 " + write.version() + " 已存在");
        }
        return findRevision(write.projectId(), write.type(), write.version()).orElseThrow().id();
    }

    /** 幂等追加：版本已存在时不写入并返回 false，用于 Worker 重复消费。 */
    @Transactional
    public boolean appendIfAbsent(ArtifactWrite write) {
        UUID artifactId = ensureArtifact(write.projectId(), write.type());
        int inserted = jdbcClient.sql("""
                        INSERT INTO throughline.artifact_revision
                            (id, artifact_id, version, content, sha256, input_versions, author, change_reason, created_at)
                        VALUES (:id, :artifactId, :version, :content, :sha256, CAST(:inputVersions AS jsonb),
                                :author, :changeReason, :createdAt)
                        ON CONFLICT (artifact_id, version) DO NOTHING
                        """)
                .param("id", UUID.randomUUID())
                .param("artifactId", artifactId)
                .param("version", write.version().toString())
                .param("content", write.content())
                .param("sha256", ContentHash.of(write.content()).hex())
                .param("inputVersions", jsonCodec.toJson(write.inputVersions() == null ? Map.of() : write.inputVersions()))
                .param("author", write.author().name())
                .param("changeReason", write.changeReason())
                .param("createdAt", SqlTime.of(write.now()))
                .update();
        return inserted == 1;
    }

    @Transactional(readOnly = true)
    public Optional<ArtifactRevision> findRevision(String projectId, ArtifactType type, ArtifactVersion version) {
        return jdbcClient.sql("""
                        SELECT r.id, r.version, r.content, r.sha256, r.input_versions, r.author, r.change_reason, r.created_at
                        FROM throughline.artifact_revision r
                        JOIN throughline.artifact a ON a.id = r.artifact_id
                        WHERE a.project_id = :projectId AND a.type = :type AND r.version = :version
                        """)
                .param("projectId", projectId)
                .param("type", type.name())
                .param("version", version.toString())
                .query(mapRevision(type))
                .optional();
    }

    @Transactional(readOnly = true)
    public List<ArtifactRevision> findRevisions(String projectId, ArtifactType type) {
        return jdbcClient.sql("""
                        SELECT r.id, r.version, r.content, r.sha256, r.input_versions, r.author, r.change_reason, r.created_at
                        FROM throughline.artifact_revision r
                        JOIN throughline.artifact a ON a.id = r.artifact_id
                        WHERE a.project_id = :projectId AND a.type = :type
                        ORDER BY r.created_at, r.version
                        """)
                .param("projectId", projectId)
                .param("type", type.name())
                .query(mapRevision(type))
                .list();
    }

    /** 读取产物聚合（全部修订）。 */
    @Transactional(readOnly = true)
    public Optional<Artifact> findArtifact(String projectId, ArtifactType type) {
        Optional<UUID> artifactId = jdbcClient.sql("""
                        SELECT id FROM throughline.artifact WHERE project_id = :projectId AND type = :type
                        """)
                .param("projectId", projectId)
                .param("type", type.name())
                .query(UUID.class)
                .optional();
        return artifactId.map(id -> Artifact.rehydrate(id, projectId, type, findRevisions(projectId, type)));
    }

    private UUID ensureArtifact(String projectId, ArtifactType type) {
        UUID generated = UUID.randomUUID();
        jdbcClient.sql("""
                        INSERT INTO throughline.artifact (id, project_id, type)
                        VALUES (:id, :projectId, :type)
                        ON CONFLICT (project_id, type) DO NOTHING
                        """)
                .param("id", generated)
                .param("projectId", projectId)
                .param("type", type.name())
                .update();
        return jdbcClient.sql("SELECT id FROM throughline.artifact WHERE project_id = :projectId AND type = :type")
                .param("projectId", projectId)
                .param("type", type.name())
                .query(UUID.class)
                .single();
    }

    private RowMapper<ArtifactRevision> mapRevision(ArtifactType type) {
        return (rs, rowNum) -> new ArtifactRevision(
                rs.getObject("id", UUID.class),
                type,
                ArtifactVersion.parse(rs.getString("version")),
                rs.getString("content"),
                new ContentHash(rs.getString("sha256").trim()),
                jsonCodec.fromJson(rs.getString("input_versions"), INPUT_VERSIONS),
                ArtifactAuthor.valueOf(rs.getString("author")),
                rs.getString("change_reason"),
                rs.getTimestamp("created_at").toInstant());
    }
}