package io.throughline.springai.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.springai.config.AiProperties;
import io.throughline.springai.support.HashingEmbeddingModel;
import io.throughline.springai.support.InMemoryKnowledgeRepository;
import io.throughline.springai.support.RecordingObservationRecorder;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;

class KnowledgePipelineTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String LOGIN_TEXT = "账号登录失败连续五次后锁定账号十五分钟。登录超时需要提示并允许重试。";

    private InMemoryKnowledgeRepository repository;
    private KnowledgeVectorIndex index;
    private KnowledgeIngestionService ingestion;
    private KnowledgeRetrievalService retrieval;
    private RecordingObservationRecorder observations;
    private AiProperties.Rag rag;
    private final java.util.List<java.util.List<String>> deletedVectorIds = new java.util.ArrayList<>();

    @BeforeEach
    void setUp() {
        repository = new InMemoryKnowledgeRepository();
        VectorStore vectorStore = SimpleVectorStore.builder(new HashingEmbeddingModel(128)).build();
        KnowledgeVectorIndex delegate = new SpringAiVectorStoreKnowledgeIndex(vectorStore);
        index = new KnowledgeVectorIndex() {
            @Override
            public void index(List<KnowledgeVectorDocument> documents) {
                delegate.index(documents);
            }

            @Override
            public void delete(List<String> vectorDocumentIds) {
                deletedVectorIds.add(List.copyOf(vectorDocumentIds));
                delegate.delete(vectorDocumentIds);
            }

            @Override
            public List<KnowledgeVectorHit> search(String query, int topK, double similarityThreshold) {
                return delegate.search(query, topK, similarityThreshold);
            }
        };
        observations = new RecordingObservationRecorder();
        rag = new AiProperties.Rag(true, "simple", 3, 0.12, 80, 10, 10, 128);
        ingestion = new KnowledgeIngestionService(repository, index, CLOCK, rag);
        retrieval = new KnowledgeRetrievalService(repository, index, CLOCK, rag, observations);
    }

    @Test
    void approvedDocumentIsChunkedIndexedAndRetrievedWithCitationLocator() {
        KnowledgeDocument doc = approve("doc-1", "project-1", KnowledgeClassification.INTERNAL, LOGIN_TEXT, null, null);

        KnowledgeDocument stored = ingestion.ingest(doc);

        assertThat(stored.indexVersion()).isEqualTo(1);
        assertThat(stored.createdAt()).isEqualTo(NOW);
        List<KnowledgeChunk> chunks = repository.findChunks("doc-1", 1);
        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).citationId()).isEqualTo("K:doc-1:v1:1:0");
        assertThat(chunks.get(0).vectorDocumentId()).isEqualTo("doc-1#v1#0");

        List<KnowledgeReference> references = retrieval.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.INTERNAL, "登录失败锁定账号超时重试", 3));

        assertThat(references).hasSize(1);
        KnowledgeReference reference = references.get(0);
        assertThat(reference.citationId()).isEqualTo("K:doc-1:v1:1:0");
        assertThat(reference.documentId()).isEqualTo("doc-1");
        assertThat(reference.title()).isEqualTo("标题");
        assertThat(reference.source()).isEqualTo("source");
        assertThat(reference.docType()).isEqualTo("SPEC");
        assertThat(reference.documentVersion()).isEqualTo("v1");
        assertThat(reference.indexVersion()).isEqualTo(1);
        assertThat(reference.chunkIndex()).isZero();
        assertThat(reference.charStart()).isZero();
        assertThat(reference.charEnd()).isEqualTo(LOGIN_TEXT.length());
        assertThat(reference.content()).isEqualTo(LOGIN_TEXT);
        assertThat(reference.score()).isGreaterThan(0.12);
        assertThat(observations.knowledgeSearches).singleElement().satisfies(metric -> {
            assertThat(metric.success()).isTrue();
            assertThat(metric.hits()).isEqualTo(1);
        });

        List<KnowledgeReference> miss = retrieval.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.INTERNAL, "发票抬头打印格式说明", 3));
        assertThat(miss).isEmpty();
        assertThat(observations.knowledgeSearches.get(1).hits()).isZero();
    }

    @Test
    void unapprovedDocumentsAreSavedButNeverRetrievableAndRevocationCleansVectors() {
        KnowledgeDocument draft = new KnowledgeDocument(
                "doc-1", "project-1", "标题", "source", "v1", "SPEC", KnowledgeClassification.INTERNAL,
                KnowledgeApprovalStatus.DRAFT, null, null, LOGIN_TEXT, io.throughline.artifact.ContentHash.of(LOGIN_TEXT),
                0, NOW, NOW);
        ingestion.ingest(draft);
        assertThat(repository.find("doc-1")).isPresent();
        assertThat(repository.findChunks("doc-1", 0)).isEmpty();
        assertThat(search("登录失败锁定账号")).isEmpty();

        KnowledgeDocument approved = ingestion.ingest(approve("doc-1", "project-1", KnowledgeClassification.INTERNAL, LOGIN_TEXT, null, null));
        assertThat(approved.indexVersion()).isEqualTo(1);
        assertThat(search("登录失败锁定账号")).hasSize(1);

        KnowledgeDocument archived = new KnowledgeDocument(
                "doc-1", "project-1", "标题", "source", "v1", "SPEC", KnowledgeClassification.INTERNAL,
                KnowledgeApprovalStatus.ARCHIVED, null, null, LOGIN_TEXT, io.throughline.artifact.ContentHash.of(LOGIN_TEXT),
                0, NOW, NOW);
        KnowledgeDocument storedArchived = ingestion.ingest(archived);
        assertThat(storedArchived.indexVersion()).isEqualTo(1);
        assertThat(storedArchived.indexable()).isFalse();
        assertThat(repository.findChunks("doc-1", 1)).isEmpty();
        assertThat(search("登录失败锁定账号")).isEmpty();

        KnowledgeDocument reApproved = ingestion.ingest(approve("doc-1", "project-1", KnowledgeClassification.INTERNAL, LOGIN_TEXT, null, null));
        assertThat(reApproved.indexVersion()).isEqualTo(2);
        List<KnowledgeReference> references = search("登录失败锁定账号");
        assertThat(references).hasSize(1);
        assertThat(references.get(0).citationId()).isEqualTo("K:doc-1:v1:2:0");
    }

    @Test
    void retrievalFiltersByProjectClassificationAndEffectiveWindow() {
        ingestion.ingest(approve("doc-project-1", "project-1", KnowledgeClassification.INTERNAL, LOGIN_TEXT, null, null));
        ingestion.ingest(approve("doc-project-2", "project-2", KnowledgeClassification.INTERNAL, LOGIN_TEXT, null, null));
        ingestion.ingest(approve("doc-confidential", "project-1", KnowledgeClassification.CONFIDENTIAL, LOGIN_TEXT, null, null));
        ingestion.ingest(approve("doc-global", "*", KnowledgeClassification.PUBLIC, LOGIN_TEXT, null, null));
        ingestion.ingest(approve("doc-public", "project-1", KnowledgeClassification.PUBLIC, LOGIN_TEXT, null, null));
        ingestion.ingest(approve("doc-future", "project-1", KnowledgeClassification.PUBLIC, LOGIN_TEXT,
                NOW.plusSeconds(3600), null));
        ingestion.ingest(approve("doc-expired", "project-1", KnowledgeClassification.PUBLIC, LOGIN_TEXT,
                null, NOW.minusSeconds(1)));

        assertThat(ids(searchFor("project-1", KnowledgeClassification.INTERNAL)))
                .containsExactlyInAnyOrder("doc-project-1", "doc-global", "doc-public");
        assertThat(ids(searchFor("project-1", KnowledgeClassification.PUBLIC)))
                .containsExactlyInAnyOrder("doc-global", "doc-public");
        assertThat(ids(searchFor("project-1", KnowledgeClassification.CONFIDENTIAL)))
                .contains("doc-confidential", "doc-project-1", "doc-global", "doc-public");
        assertThat(ids(searchFor("project-2", KnowledgeClassification.INTERNAL)))
                .containsExactlyInAnyOrder("doc-project-2", "doc-global");
    }

    @Test
    void updatingContentIncrementsIndexVersionAndReplacesOldVectors() {
        ingestion.ingest(approve("doc-1", "project-1", KnowledgeClassification.PUBLIC, "点击蓝色按钮提交订单。", null, null));
        assertThat(search("点击蓝色按钮提交订单")).singleElement()
                .satisfies(reference -> assertThat(reference.citationId()).isEqualTo("K:doc-1:v1:1:0"));

        String updatedContent = "绿色横幅展示账单明细与金额。";
        KnowledgeDocument updated = ingestion.ingest(new KnowledgeDocument(
                "doc-1", "project-1", "标题", "source", "v2", "SPEC", KnowledgeClassification.PUBLIC,
                KnowledgeApprovalStatus.APPROVED, null, null, updatedContent,
                io.throughline.artifact.ContentHash.of(updatedContent), 0, NOW, NOW));
        assertThat(updated.indexVersion()).isEqualTo(2);
        assertThat(repository.findChunks("doc-1", 1)).isEmpty();
        List<KnowledgeReference> references = search("绿色横幅展示账单明细");
        assertThat(references).singleElement().satisfies(reference -> {
            assertThat(reference.citationId()).isEqualTo("K:doc-1:v2:2:0");
            assertThat(reference.indexVersion()).isEqualTo(2);
            assertThat(reference.documentVersion()).isEqualTo("v2");
        });
        assertThat(deletedVectorIds).contains(List.of("doc-1#v1#0"));
        assertThat(repository.allChunks()).extracting(KnowledgeChunk::citationId)
                .containsExactly("K:doc-1:v2:2:0");
    }

    @Test
    void retrievalFailureIsObservedAndWrapped() {
        KnowledgeVectorIndex failing = new KnowledgeVectorIndex() {
            @Override
            public void index(List<KnowledgeVectorDocument> documents) {
            }

            @Override
            public void delete(List<String> vectorDocumentIds) {
            }

            @Override
            public List<KnowledgeVectorHit> search(String query, int topK, double similarityThreshold) {
                throw new IllegalStateException("vector store down");
            }
        };
        KnowledgeRetrievalService failingService =
                new KnowledgeRetrievalService(repository, failing, CLOCK, rag, observations);

        assertThatThrownBy(() -> failingService.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.INTERNAL, "登录失败", 3)))
                .isInstanceOf(KnowledgeRetrievalException.class)
                .hasMessageContaining("知识检索失败");
        assertThat(observations.knowledgeSearches).singleElement().satisfies(metric -> {
            assertThat(metric.success()).isFalse();
            assertThat(metric.hits()).isZero();
        });
    }

    @Test
    void topKLimitsResultsAndOrderingIsByScoreDescending() {
        for (int i = 0; i < 4; i++) {
            ingestion.ingest(approve("doc-" + i, "project-1", KnowledgeClassification.PUBLIC,
                    LOGIN_TEXT + " 编号" + i, null, null));
        }
        List<KnowledgeReference> topOne = retrieval.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.PUBLIC, "登录失败锁定账号", 1));
        assertThat(topOne).hasSize(1);
        List<KnowledgeReference> all = retrieval.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.PUBLIC, "登录失败锁定账号", 4));
        assertThat(all).hasSize(4);
        assertThat(all).isSortedAccordingTo((left, right) -> Double.compare(right.score(), left.score()));
    }

    @Test
    void emptyVectorIndexReturnsEmptySearch() {
        KnowledgeRetrievalService empty = new KnowledgeRetrievalService(
                repository, KnowledgeVectorIndex.empty(), CLOCK, rag, observations);
        assertThat(empty.search(new KnowledgeSearchRequest(
                "project-1", KnowledgeClassification.PUBLIC, "任意查询", 3))).isEmpty();
        assertThat(observations.knowledgeSearches.get(0).success()).isTrue();
    }

    private List<KnowledgeReference> search(String query) {
        return retrieval.search(new KnowledgeSearchRequest("project-1", KnowledgeClassification.INTERNAL, query, 5));
    }

    private List<KnowledgeReference> searchFor(String projectId, KnowledgeClassification clearance) {
        return retrieval.search(new KnowledgeSearchRequest(projectId, clearance, "登录失败锁定账号超时重试", 10));
    }

    private static List<String> ids(List<KnowledgeReference> references) {
        return references.stream().map(KnowledgeReference::documentId).toList();
    }

    private static KnowledgeDocument approve(
            String id,
            String scope,
            KnowledgeClassification classification,
            String content,
            Instant effectiveFrom,
            Instant effectiveTo) {
        return new KnowledgeDocument(
                id, scope, "标题", "source", "v1", "SPEC", classification,
                KnowledgeApprovalStatus.APPROVED, effectiveFrom, effectiveTo, content,
                io.throughline.artifact.ContentHash.of(content), 0, NOW, NOW);
    }
}
