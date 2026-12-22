package io.throughline.springai.knowledge;

import io.throughline.springai.config.AiProperties;
import io.throughline.springai.observation.AiObservationRecorder;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 知识检索：向量召回 + 确定性权限/状态/生效期/索引版本过滤 + 引用编号（技术方案 §10.2）。
 *
 * <p>过滤在检索服务内完成，不依赖向量库的元数据过滤能力；无可靠命中时返回空列表，
 * 绝不用低相关片段补齐。
 */
public final class KnowledgeRetrievalService {

    private final KnowledgeRepository repository;
    private final KnowledgeVectorIndex vectorIndex;
    private final Clock clock;
    private final AiProperties.Rag rag;
    private final AiObservationRecorder observations;

    public KnowledgeRetrievalService(
            KnowledgeRepository repository,
            KnowledgeVectorIndex vectorIndex,
            Clock clock,
            AiProperties.Rag rag,
            AiObservationRecorder observations) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.vectorIndex = Objects.requireNonNull(vectorIndex, "vectorIndex");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.rag = Objects.requireNonNull(rag, "rag");
        this.observations = Objects.requireNonNull(observations, "observations");
    }

    /** 按项目、密级与生效期检索参考知识；无命中返回空列表。 */
    public List<KnowledgeReference> search(KnowledgeSearchRequest request) {
        Objects.requireNonNull(request, "request");
        long started = System.nanoTime();
        try {
            int candidateLimit = Math.min(200, Math.max(request.topK(), rag.maxCandidates()));
            List<KnowledgeVectorHit> hits =
                    vectorIndex.search(request.query(), candidateLimit, rag.similarityThreshold());
            Instant now = clock.instant();
            Map<String, KnowledgeDocument> documentCache = new HashMap<>();
            List<KnowledgeReference> references = new ArrayList<>();
            for (KnowledgeVectorHit hit : hits) {
                Object rawDocumentId = hit.metadata().get(KnowledgeMetadata.DOCUMENT_ID);
                if (!(rawDocumentId instanceof String documentId)) {
                    continue;
                }
                KnowledgeDocument document = documentCache.computeIfAbsent(
                        documentId, id -> repository.find(id).orElse(null));
                if (!isVisible(document, request, now)) {
                    continue;
                }
                Integer indexVersion = intValue(hit.metadata().get(KnowledgeMetadata.INDEX_VERSION));
                Integer chunkIndex = intValue(hit.metadata().get(KnowledgeMetadata.CHUNK_INDEX));
                Integer charStart = intValue(hit.metadata().get(KnowledgeMetadata.CHAR_START));
                Integer charEnd = intValue(hit.metadata().get(KnowledgeMetadata.CHAR_END));
                Object docVersion = hit.metadata().get(KnowledgeMetadata.DOC_VERSION);
                Object citationId = hit.metadata().get(KnowledgeMetadata.CITATION_ID);
                if (indexVersion == null || chunkIndex == null || charStart == null || charEnd == null
                        || indexVersion != document.indexVersion()
                        || !document.version().equals(docVersion)
                        || !(citationId instanceof String citation)) {
                    continue;
                }
                double score = Math.max(0.0, hit.score());
                if (score < rag.similarityThreshold()) {
                    continue;
                }
                references.add(new KnowledgeReference(
                        citation,
                        document.id(),
                        document.title(),
                        document.source(),
                        document.docType(),
                        document.version(),
                        indexVersion,
                        chunkIndex,
                        charStart,
                        charEnd,
                        document.classification(),
                        score,
                        hit.text()));
            }
            references.sort(Comparator.comparingDouble(KnowledgeReference::score).reversed()
                    .thenComparing(KnowledgeReference::citationId));
            List<KnowledgeReference> limited = references.size() > request.topK()
                    ? List.copyOf(references.subList(0, request.topK()))
                    : List.copyOf(references);
            observations.recordKnowledgeSearch(new AiObservationRecorder.KnowledgeSearchMetric(
                    System.nanoTime() - started, limited.size(), true));
            return limited;
        } catch (RuntimeException e) {
            observations.recordKnowledgeSearch(new AiObservationRecorder.KnowledgeSearchMetric(
                    System.nanoTime() - started, 0, false));
            if (e instanceof KnowledgeRetrievalException retrievalException) {
                throw retrievalException;
            }
            throw new KnowledgeRetrievalException("知识检索失败", e);
        }
    }

    private static boolean isVisible(KnowledgeDocument document, KnowledgeSearchRequest request, Instant now) {
        if (document == null || !document.indexable()) {
            return false;
        }
        if (!"*".equals(document.projectScope()) && !document.projectScope().equals(request.projectId())) {
            return false;
        }
        if (!document.classification().visibleTo(request.clearance())) {
            return false;
        }
        if (document.effectiveFrom() != null && now.isBefore(document.effectiveFrom())) {
            return false;
        }
        return document.effectiveTo() == null || !now.isAfter(document.effectiveTo());
    }

    private static Integer intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
