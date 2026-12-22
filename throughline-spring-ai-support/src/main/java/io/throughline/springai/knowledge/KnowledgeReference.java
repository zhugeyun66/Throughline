package io.throughline.springai.knowledge;

import java.util.Objects;

/**
 * 一条带来源、版本与原文定位的参考知识（技术方案 §10.2）。
 */
public record KnowledgeReference(
        String citationId,
        String documentId,
        String title,
        String source,
        String docType,
        String documentVersion,
        int indexVersion,
        int chunkIndex,
        int charStart,
        int charEnd,
        KnowledgeClassification classification,
        double score,
        String content) {

    public KnowledgeReference {
        requireText(citationId, "citationId");
        requireText(documentId, "documentId");
        requireText(title, "title");
        requireText(source, "source");
        requireText(docType, "docType");
        requireText(documentVersion, "documentVersion");
        if (indexVersion < 1 || chunkIndex < 0 || charStart < 0 || charEnd <= charStart) {
            throw new IllegalArgumentException("知识引用定位信息非法");
        }
        Objects.requireNonNull(classification, "classification");
        if (Double.isNaN(score) || Double.isInfinite(score) || score < 0.0) {
            throw new IllegalArgumentException("score 必须为非负有限数");
        }
        requireText(content, "content");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
