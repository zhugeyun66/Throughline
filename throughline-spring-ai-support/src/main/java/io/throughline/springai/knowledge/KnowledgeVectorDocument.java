package io.throughline.springai.knowledge;

import java.util.Map;
import java.util.Objects;

/**
 * 待写入向量索引的文档。
 *
 * @param vectorDocumentId 向量库文档编号
 * @param text             切片正文
 * @param metadata         过滤与引用定位元数据
 */
public record KnowledgeVectorDocument(String vectorDocumentId, String text, Map<String, Object> metadata) {

    public KnowledgeVectorDocument {
        if (vectorDocumentId == null || vectorDocumentId.isBlank()) {
            throw new IllegalArgumentException("vectorDocumentId 不能为空");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text 不能为空");
        }
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
