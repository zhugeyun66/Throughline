package io.throughline.springai.knowledge;

import io.throughline.artifact.ContentHash;
import java.time.Instant;
import java.util.Objects;

/**
 * 知识文档：来源、版本、生效时间、密级、项目可见范围与审批状态齐备（技术方案 §10.2）。
 *
 * @param id             文档编号
 * @param projectScope   项目可见范围：具体项目编号，或 {@code *} 表示全局可见
 * @param title          标题
 * @param source         来源（制度/规范/历史案例等来源标识）
 * @param version        知识版本
 * @param docType        文档类型
 * @param classification 密级
 * @param approvalStatus 审批状态
 * @param effectiveFrom  生效时间，可为空
 * @param effectiveTo    失效时间，可为空
 * @param content        正文
 * @param contentSha256  正文哈希
 * @param indexVersion   最近一次索引版本；0 表示从未批准索引
 * @param createdAt      创建时间
 * @param updatedAt      更新时间
 */
public record KnowledgeDocument(
        String id,
        String projectScope,
        String title,
        String source,
        String version,
        String docType,
        KnowledgeClassification classification,
        KnowledgeApprovalStatus approvalStatus,
        Instant effectiveFrom,
        Instant effectiveTo,
        String content,
        ContentHash contentSha256,
        int indexVersion,
        Instant createdAt,
        Instant updatedAt) {

    public KnowledgeDocument {
        requireText(id, "id");
        requireText(projectScope, "projectScope");
        requireText(title, "title");
        requireText(source, "source");
        requireText(version, "version");
        requireText(docType, "docType");
        Objects.requireNonNull(classification, "classification");
        Objects.requireNonNull(approvalStatus, "approvalStatus");
        if (effectiveFrom != null && effectiveTo != null && !effectiveTo.isAfter(effectiveFrom)) {
            throw new IllegalArgumentException("effectiveTo 必须晚于 effectiveFrom");
        }
        requireText(content, "content");
        Objects.requireNonNull(contentSha256, "contentSha256");
        if (!ContentHash.of(content).equals(contentSha256)) {
            throw new IllegalArgumentException("contentSha256 与正文不一致");
        }
        if (indexVersion < 0) {
            throw new IllegalArgumentException("indexVersion 不能为负数");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /** 登记一份文档（索引版本为 0，等待审批后索引）。 */
    public static KnowledgeDocument register(
            String id,
            String projectScope,
            String title,
            String source,
            String version,
            String docType,
            KnowledgeClassification classification,
            KnowledgeApprovalStatus approvalStatus,
            Instant effectiveFrom,
            Instant effectiveTo,
            String content,
            Instant now) {
        Objects.requireNonNull(now, "now");
        return new KnowledgeDocument(
                id, projectScope, title, source, version, docType, classification, approvalStatus,
                effectiveFrom, effectiveTo, content, ContentHash.of(content), 0, now, now);
    }

    public boolean indexable() {
        return approvalStatus == KnowledgeApprovalStatus.APPROVED;
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
