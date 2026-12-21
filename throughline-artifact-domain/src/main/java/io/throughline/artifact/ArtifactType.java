package io.throughline.artifact;

import java.util.Set;

/**
 * 正式产物类型。每类产物有独立版本线与允许的作者集合（技术方案 §2.3、§5.2）。
 */
public enum ArtifactType {

    /** 需求基线：REQ-vX.Y。候选稿由需求分析师起草，冻结版本由用户确认。 */
    REQUIREMENT_BASELINE("REQ", Set.of(ArtifactAuthor.REQUIREMENT_ANALYST_AGENT, ArtifactAuthor.USER)),

    /** PRD：PRD-vX.Y。WorkBuddy 是唯一作者。 */
    PRD("PRD", Set.of(ArtifactAuthor.PRD_AUTHOR_AGENT)),

    /** 评审报告：REV-vX.Y。评审员只写评审报告，不修改 PRD。 */
    REVIEW_REPORT("REV", Set.of(ArtifactAuthor.PRD_REVIEWER_AGENT)),

    /** 专家咨询备忘：EXP-vX.Y。产品需求专家只提交咨询备忘。 */
    EXPERT_MEMO("EXP", Set.of(ArtifactAuthor.PRODUCT_EXPERT_AGENT));

    private final String versionPrefix;
    private final Set<ArtifactAuthor> allowedAuthors;

    ArtifactType(String versionPrefix, Set<ArtifactAuthor> allowedAuthors) {
        this.versionPrefix = versionPrefix;
        this.allowedAuthors = Set.copyOf(allowedAuthors);
    }

    public String versionPrefix() {
        return versionPrefix;
    }

    /** 允许写入该类产物的作者集合。 */
    public Set<ArtifactAuthor> allowedAuthors() {
        return allowedAuthors;
    }

    public static ArtifactType byVersionPrefix(String prefix) {
        for (ArtifactType type : values()) {
            if (type.versionPrefix.equals(prefix)) {
                return type;
            }
        }
        throw new IllegalArgumentException("未知的版本前缀：" + prefix);
    }
}