package io.throughline.agentcontext;

/**
 * 会话生命周期状态。
 */
public enum SessionStatus {

    /** 进行中，可追加上下文。 */
    OPEN,

    /** 已关闭，不再追加；仍可按检查点恢复。 */
    CLOSED,

    /** 已归档，敏感内容已清理，只保留审计摘要；不可读写。 */
    ARCHIVED
}
