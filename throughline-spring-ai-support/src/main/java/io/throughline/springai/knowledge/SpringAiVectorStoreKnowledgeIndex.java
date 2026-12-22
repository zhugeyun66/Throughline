package io.throughline.springai.knowledge;

import java.util.List;
import java.util.Objects;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

/**
 * Spring AI {@link VectorStore} 适配：pgvector 与 SimpleVectorStore 共用同一条检索路径
 * （技术方案 §10.2）。
 */
public final class SpringAiVectorStoreKnowledgeIndex implements KnowledgeVectorIndex {

    private final VectorStore vectorStore;

    public SpringAiVectorStoreKnowledgeIndex(VectorStore vectorStore) {
        this.vectorStore = Objects.requireNonNull(vectorStore, "vectorStore");
    }

    @Override
    public void index(List<KnowledgeVectorDocument> documents) {
        Objects.requireNonNull(documents, "documents");
        if (documents.isEmpty()) {
            return;
        }
        List<Document> springDocuments = documents.stream()
                .map(document -> new Document(document.vectorDocumentId(), document.text(), document.metadata()))
                .toList();
        vectorStore.add(springDocuments);
    }

    @Override
    public void delete(List<String> vectorDocumentIds) {
        Objects.requireNonNull(vectorDocumentIds, "vectorDocumentIds");
        if (vectorDocumentIds.isEmpty()) {
            return;
        }
        vectorStore.delete(List.copyOf(vectorDocumentIds));
    }

    @Override
    public List<KnowledgeVectorHit> search(String query, int topK, double similarityThreshold) {
        if (query == null || query.isBlank() || topK < 1) {
            return List.of();
        }
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                .build();
        List<Document> documents = vectorStore.similaritySearch(request);
        if (documents == null) {
            return List.of();
        }
        return documents.stream()
                .map(document -> new KnowledgeVectorHit(
                        document.getId(),
                        document.getText(),
                        document.getMetadata(),
                        document.getScore() == null ? 0.0 : document.getScore()))
                .toList();
    }
}
