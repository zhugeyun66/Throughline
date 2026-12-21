package io.throughline.artifact;

/**
 * 产物内容作者。单一产物写作者原则见技术方案 §2.3。
 */
public enum ArtifactAuthor {

    /** 用户确认或用户编辑的内容。 */
    USER,

    REQUIREMENT_ANALYST_AGENT,
    PRODUCT_DESIGN_ADVISOR_AGENT,
    PRD_AUTHOR_AGENT,
    PRD_REVIEWER_AGENT,
    PRODUCT_EXPERT_AGENT
}