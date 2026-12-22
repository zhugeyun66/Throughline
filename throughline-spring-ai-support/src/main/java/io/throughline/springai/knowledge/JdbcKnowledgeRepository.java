package io.throughline.springai.knowledge;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 知识文档与切片的 JDBC 存储（表结构见 Flyway V5）。
 */
public class JdbcKnowledgeRepository implements KnowledgeRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcKnowledgeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate");
    }

    @Override
    public Optional<KnowledgeDocument> find(String documentId) {
        List<KnowledgeDocument> rows = jdbcTemplate.query(
                "SELECT * FROM throughline.knowledge_document WHERE id = ?", this::mapDocument, documentId);
        return rows.stream().findFirst();
    }

    @Override
    public List<KnowledgeDocument> findAll() {
        return jdbcTemplate.query(
                "SELECT * FROM throughline.knowledge_document ORDER BY id", this::mapDocument);
    }

    @Override
    public void saveDocument(KnowledgeDocument document) {
        Objects.requireNonNull(document, "document");
        jdbcTemplate.update("""
                        INSERT INTO throughline.knowledge_document
                            (id, project_scope, title, source, version, doc_type, classification, approval_status,
                             effective_from, effective_to, content_sha256, index_version, content, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            project_scope = EXCLUDED.project_scope,
                            title = EXCLUDED.title,
                            source = EXCLUDED.source,
                            version = EXCLUDED.version,
                            doc_type = EXCLUDED.doc_type,
                            classification = EXCLUDED.classification,
                            approval_status = EXCLUDED.approval_status,
                            effective_from = EXCLUDED.effective_from,
                            effective_to = EXCLUDED.effective_to,
                            content_sha256 = EXCLUDED.content_sha256,
                            index_version = EXCLUDED.index_version,
                            content = EXCLUDED.content,
                            updated_at = EXCLUDED.updated_at
                        """,
                document.id(),
                document.projectScope(),
                document.title(),
                document.source(),
                document.version(),
                document.docType(),
                document.classification().name(),
                document.approvalStatus().name(),
                toTimestamp(document.effectiveFrom()),
                toTimestamp(document.effectiveTo()),
                document.contentSha256().hex(),
                document.indexVersion(),
                document.content(),
                toTimestamp(document.createdAt()),
                toTimestamp(document.updatedAt()));
    }

    @Override
    @Transactional
    public void replaceChunks(String documentId, int indexVersion, List<KnowledgeChunk> chunks) {
        Objects.requireNonNull(chunks, "chunks");
        jdbcTemplate.update("DELETE FROM throughline.knowledge_chunk WHERE document_id = ?", documentId);
        for (KnowledgeChunk chunk : chunks) {
            if (chunk.indexVersion() != indexVersion) {
                throw new IllegalArgumentException("切片索引版本与目标版本不一致");
            }
            jdbcTemplate.update("""
                            INSERT INTO throughline.knowledge_chunk
                                (document_id, index_version, chunk_index, vector_document_id, citation_id,
                                 char_start, char_end, content, content_sha256, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                            """,
                    chunk.documentId(),
                    chunk.indexVersion(),
                    chunk.chunkIndex(),
                    chunk.vectorDocumentId(),
                    chunk.citationId(),
                    chunk.charStart(),
                    chunk.charEnd(),
                    chunk.content(),
                    chunk.contentSha256().hex());
        }
    }

    @Override
    public void deleteChunks(String documentId) {
        jdbcTemplate.update("DELETE FROM throughline.knowledge_chunk WHERE document_id = ?", documentId);
    }

    @Override
    public List<KnowledgeChunk> findChunks(String documentId, int indexVersion) {
        return jdbcTemplate.query("""
                        SELECT document_id, index_version, chunk_index, vector_document_id, citation_id,
                               char_start, char_end, content, content_sha256
                        FROM throughline.knowledge_chunk
                        WHERE document_id = ? AND index_version = ?
                        ORDER BY chunk_index
                        """,
                (rs, rowNum) -> new KnowledgeChunk(
                        rs.getString("document_id"),
                        rs.getInt("index_version"),
                        rs.getInt("chunk_index"),
                        rs.getString("vector_document_id"),
                        rs.getString("citation_id"),
                        rs.getInt("char_start"),
                        rs.getInt("char_end"),
                        rs.getString("content"),
                        io.throughline.artifact.ContentHash.of(rs.getString("content"))),
                documentId,
                indexVersion);
    }

    private KnowledgeDocument mapDocument(ResultSet rs, int rowNum) throws SQLException {
        String content = rs.getString("content");
        return new KnowledgeDocument(
                rs.getString("id"),
                rs.getString("project_scope"),
                rs.getString("title"),
                rs.getString("source"),
                rs.getString("version"),
                rs.getString("doc_type"),
                KnowledgeClassification.valueOf(rs.getString("classification")),
                KnowledgeApprovalStatus.valueOf(rs.getString("approval_status")),
                toInstant(rs.getTimestamp("effective_from")),
                toInstant(rs.getTimestamp("effective_to")),
                content,
                io.throughline.artifact.ContentHash.of(content),
                rs.getInt("index_version"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private static Timestamp toTimestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
