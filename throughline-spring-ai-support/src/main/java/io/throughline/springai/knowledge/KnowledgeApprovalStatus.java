package io.throughline.springai.knowledge;

/**
 * 知识审批状态：只有 {@link #APPROVED} 的知识才会进入检索索引。
 */
public enum KnowledgeApprovalStatus {
    DRAFT,
    PENDING,
    APPROVED,
    REJECTED,
    ARCHIVED
}
