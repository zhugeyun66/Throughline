package io.throughline.springai.knowledge;

import io.throughline.artifact.ContentHash;
import java.util.Objects;

/**
 * 已索引的知识切片及引用定位。
 */
public record KnowledgeChunk(
        String documentId,
        int indexVersion,
        int chunkIndex,
        String vectorDocumentId,
        String citationId,
        int charStart,
        int charEnd,
        String content,
        ContentHash contentSha256) {

    public KnowledgeChunk {
        requireText(documentId, "documentId");
        if (indexVersion < 1) {
            throw new IllegalArgumentException("indexVersion 必须 >= 1");
        }
        if (chunkIndex < 0) {
            throw new IllegalArgumentException("chunkIndex 不能为负数");
        }
        requireText(vectorDocumentId, "vectorDocumentId");
        requireText(citationId, "citationId");
        if (charStart < 0 || charEnd <= charStart) {
            throw new IllegalArgumentException("片段定位非法：" + charStart + "-" + charEnd);
        }
        requireText(content, "content");
        Objects.requireNonNull(contentSha256, "contentSha256");
        if (!ContentHash.of(content).equals(contentSha256)) {
            throw new IllegalArgumentException("contentSha256 与切片内容不一致");
        }
    }

    /** 生成稳定引用编号：{@code K:<documentId>:<docVersion>:<indexVersion>:<chunkIndex>}。 */
    public static String citationId(String documentId, String documentVersion, int indexVersion, int chunkIndex) {
        return "K:" + documentId + ":" + documentVersion + ":" + indexVersion + ":" + chunkIndex;
    }

    /** 生成向量库文档编号：{@code <documentId>#v<indexVersion>#<chunkIndex>}。 */
    public static String vectorDocumentId(String documentId, int indexVersion, int chunkIndex) {
        return documentId + "#v" + indexVersion + "#" + chunkIndex;
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
