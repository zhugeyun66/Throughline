package io.throughline.springai.knowledge;

/**
 * 知识密级：数值越大密级越高；调用方密级必须不低于文档密级才可见。
 */
public enum KnowledgeClassification {
    PUBLIC(0),
    INTERNAL(1),
    CONFIDENTIAL(2),
    RESTRICTED(3);

    private final int level;

    KnowledgeClassification(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    /** 当前调用方密级是否能查看该文档密级。 */
    public boolean visibleTo(KnowledgeClassification clearance) {
        return clearance != null && this.level <= clearance.level;
    }
}
