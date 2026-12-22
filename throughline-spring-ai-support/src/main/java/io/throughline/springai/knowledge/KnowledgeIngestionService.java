package io.throughline.springai.knowledge;

import io.throughline.artifact.ContentHash;
import io.throughline.springai.config.AiProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 知识 ETL：审批门禁 → 确定性切片 → 生成引用定位 → 写入向量索引并保留索引版本（技术方案 §10.2）。
 *
 * <p>只有 {@link KnowledgeApprovalStatus#APPROVED} 的文档进入索引；未批准文档会被保存但不可检索，
 * 若此前已索引还会清理旧向量。正文更新重新入库会递增索引版本，并替换旧切片与旧向量。
 */
public final class KnowledgeIngestionService {

    private final KnowledgeRepository repository;
    private final KnowledgeVectorIndex vectorIndex;
    private final Clock clock;
    private final AiProperties.Rag rag;

    public KnowledgeIngestionService(
            KnowledgeRepository repository, KnowledgeVectorIndex vectorIndex, Clock clock, AiProperties.Rag rag) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.vectorIndex = Objects.requireNonNull(vectorIndex, "vectorIndex");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.rag = Objects.requireNonNull(rag, "rag");
    }

    /**
     * 写入或重建一份知识文档。
     *
     * @return 保存后的文档（含新的索引版本）
     */
    public KnowledgeDocument ingest(KnowledgeDocument requested) {
        Objects.requireNonNull(requested, "requested");
        Instant now = clock.instant();
        KnowledgeDocument existing = repository.find(requested.id()).orElse(null);
        int lastIndex = existing == null ? 0 : existing.indexVersion();
        Instant createdAt = existing == null ? now : existing.createdAt();

        if (!requested.indexable()) {
            if (lastIndex > 0 && existing != null) {
                vectorIndex.delete(vectorDocumentIds(existing));
            }
            repository.deleteChunks(requested.id());
            KnowledgeDocument saved = copyDocument(requested, lastIndex, createdAt, now);
            repository.saveDocument(saved);
            return saved;
        }

        int newIndex = lastIndex + 1;
        List<KnowledgeChunker.TextSlice> slices =
                KnowledgeChunker.chunk(requested.content(), rag.chunkSize(), rag.chunkOverlap());
        List<KnowledgeChunk> chunks = new ArrayList<>();
        List<KnowledgeVectorDocument> vectors = new ArrayList<>();
        for (int chunkIndex = 0; chunkIndex < slices.size(); chunkIndex++) {
            KnowledgeChunker.TextSlice slice = slices.get(chunkIndex);
            String vectorDocumentId = KnowledgeChunk.vectorDocumentId(requested.id(), newIndex, chunkIndex);
            String citationId = KnowledgeChunk.citationId(requested.id(), requested.version(), newIndex, chunkIndex);
            KnowledgeChunk chunk = new KnowledgeChunk(
                    requested.id(),
                    newIndex,
                    chunkIndex,
                    vectorDocumentId,
                    citationId,
                    slice.charStart(),
                    slice.charEnd(),
                    slice.text(),
                    ContentHash.of(slice.text()));
            chunks.add(chunk);
            vectors.add(new KnowledgeVectorDocument(
                    vectorDocumentId,
                    slice.text(),
                    KnowledgeMetadata.of(citationId, requested, newIndex, chunkIndex, slice.charStart(), slice.charEnd())));
        }
        KnowledgeDocument saved = copyDocument(requested, newIndex, createdAt, now);
        vectorIndex.index(vectors);
        if (lastIndex > 0 && existing != null) {
            vectorIndex.delete(vectorDocumentIds(existing));
        }
        repository.saveDocument(saved);
        repository.replaceChunks(saved.id(), newIndex, chunks);
        return saved;
    }

    private List<String> vectorDocumentIds(KnowledgeDocument existing) {
        return repository.findChunks(existing.id(), existing.indexVersion()).stream()
                .map(KnowledgeChunk::vectorDocumentId)
                .toList();
    }

    private static KnowledgeDocument copyDocument(
            KnowledgeDocument requested, int indexVersion, Instant createdAt, Instant updatedAt) {
        return new KnowledgeDocument(
                requested.id(),
                requested.projectScope(),
                requested.title(),
                requested.source(),
                requested.version(),
                requested.docType(),
                requested.classification(),
                requested.approvalStatus(),
                requested.effectiveFrom(),
                requested.effectiveTo(),
                requested.content(),
                ContentHash.of(requested.content()),
                indexVersion,
                createdAt,
                updatedAt);
    }
}
