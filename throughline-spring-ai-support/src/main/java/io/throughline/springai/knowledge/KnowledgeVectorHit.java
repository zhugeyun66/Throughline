package io.throughline.springai.knowledge;

import java.util.Map;

/**
 * 向量检索命中结果（尚未经过权限、状态与版本过滤）。
 */
public record KnowledgeVectorHit(String vectorDocumentId, String text, Map<String, Object> metadata, double score) {

    public KnowledgeVectorHit {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
