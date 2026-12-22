package io.throughline.agentcontext;

/**
 * 上下文条目状态。
 */
public enum EntryStatus {

    /** 已追加，尚未与正式产物绑定。 */
    ACTIVE,

    /** 已与正式产物版本绑定，属于安全上下文。 */
    COMMITTED,

    /** 产物未提交时产生的孤立轮次，已作废，恢复时排除。 */
    ORPHANED
}
