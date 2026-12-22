package io.throughline.springai.knowledge;

import java.util.List;
import java.util.Objects;

/**
 * 知识向量索引端口：隔离 Spring AI VectorStore 与业务过滤逻辑。
 */
public interface KnowledgeVectorIndex {

    /** 写入（或覆盖）向量文档。 */
    void index(List<KnowledgeVectorDocument> documents);

    /** 按向量文档编号删除。 */
    void delete(List<String> vectorDocumentIds);

    /** 向量相似度检索，返回不超过 {@code topK} 的候选命中。 */
    List<KnowledgeVectorHit> search(String query, int topK, double similarityThreshold);

    /** 空实现：在 RAG 关闭时供测试或组合使用。 */
    static KnowledgeVectorIndex empty() {
        return new KnowledgeVectorIndex() {
            @Override
            public void index(List<KnowledgeVectorDocument> documents) {
                Objects.requireNonNull(documents, "documents");
            }

            @Override
            public void delete(List<String> vectorDocumentIds) {
                Objects.requireNonNull(vectorDocumentIds, "vectorDocumentIds");
            }

            @Override
            public List<KnowledgeVectorHit> search(String query, int topK, double similarityThreshold) {
                return List.of();
            }
        };
    }
}
